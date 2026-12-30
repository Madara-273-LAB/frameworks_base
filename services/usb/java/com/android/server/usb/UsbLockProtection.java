/*
 * SPDX-FileCopyrightText: 2026 Project Matrixx
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.server.usb;

import static android.hardware.usb.InternalUsbDataSignalDisableReason.USB_DISABLE_REASON_LOCK_SCREEN;

import android.annotation.SuppressLint;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.ContentObserver;
import android.hardware.usb.IUsbManagerInternal;
import android.hardware.usb.UsbManager;
import android.hardware.usb.UsbPort;
import android.hardware.usb.UsbPortStatus;
import android.os.Handler;
import android.os.HandlerExecutor;
import android.os.HandlerThread;
import android.os.RemoteException;
import android.os.SystemClock;
import android.os.SystemProperties;
import android.provider.Settings;
import android.util.Slog;

/**
 * Lets new USB connections only charge while the screen is locked, or all of them at any time.
 *
 * <p>Two barriers work together. The kernel refuses devices that are plugged into the phone, and
 * the port loses its data lines, so that a computer cannot see the phone. The data lines are left
 * alone while something is connected: a session that was open before the lock keeps working. Only
 * the permanent mode ends open sessions too.
 */
final class UsbLockProtection {
    private static final String TAG = "UsbLockProtection";

    private static final int MODE_OFF = 0;
    private static final int MODE_LOCKED = 1;
    private static final int MODE_ALWAYS = 2;

    // init passes the first property on to the kernel and reports back in the second one.
    private static final String PROP_DENY = "sys.usb.deny_new";
    private static final String PROP_DENY_APPLIED = "sys.usb.deny_new.applied";
    private static final long DENY_TIMEOUT_MS = 1000;

    // Loose cables drop the connection for a moment.
    private static final long UNPLUG_DELAY_MS = 5000;

    private final Context mContext;
    private final IUsbManagerInternal mUsbInternal;
    private final KeyguardManager mKeyguardManager;
    private final UsbManager mUsbManager;
    private final Handler mHandler;

    // Used on the handler thread only.
    private boolean mBlocking;
    private boolean mAlways;
    private boolean mDataDisabled;

    private final Runnable mUpdate = this::update;
    private final Runnable mDisableData = this::disableDataIfUnplugged;

    UsbLockProtection(Context context, IUsbManagerInternal usbInternal) {
        mContext = context;
        mUsbInternal = usbInternal;
        mKeyguardManager = context.getSystemService(KeyguardManager.class);
        mUsbManager = context.getSystemService(UsbManager.class);
        HandlerThread thread = new HandlerThread(TAG);
        thread.start();
        mHandler = new Handler(thread.getLooper());
    }

    @SuppressLint("AndroidFrameworkRequiresPermission")
    void start() {
        final ContentResolver resolver = mContext.getContentResolver();
        resolver.registerContentObserver(
                Settings.Global.getUriFor(Settings.Global.USB_LOCK_PROTECTION), false,
                new ContentObserver(mHandler) {
                    @Override
                    public void onChange(boolean selfChange) {
                        update();
                    }
                });
        mContext.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (mBlocking && !mDataDisabled) {
                    mHandler.removeCallbacks(mDisableData);
                    mHandler.postDelayed(mDisableData, UNPLUG_DELAY_MS);
                }
            }
        }, new IntentFilter(UsbManager.ACTION_USB_PORT_CHANGED), null, mHandler);
        mKeyguardManager.addKeyguardLockedStateListener(
                new HandlerExecutor(mHandler), locked -> update());
        mHandler.post(mUpdate);
    }

    private void update() {
        final int mode = Settings.Global.getInt(mContext.getContentResolver(),
                Settings.Global.USB_LOCK_PROTECTION, MODE_OFF);
        final boolean always = mode == MODE_ALWAYS;
        final boolean block = always || (mode == MODE_LOCKED
                && mKeyguardManager.isKeyguardLocked() && mKeyguardManager.isKeyguardSecure());
        if (block == mBlocking && always == mAlways) return;
        mBlocking = block;
        mAlways = always;
        mHandler.removeCallbacks(mDisableData);
        denyNewDevices(block);
        if (block) {
            disableDataIfUnplugged();
        } else if (mDataDisabled) {
            setDataEnabled(true);
        }
    }

    private void disableDataIfUnplugged() {
        if (mBlocking && !mDataDisabled && (mAlways || !isPortConnected())) {
            setDataEnabled(false);
        }
    }

    private void denyNewDevices(boolean deny) {
        final String value = deny ? "1" : "0";
        SystemProperties.set(PROP_DENY, value);
        // The gadget can only be bound again once the kernel accepts connections.
        final long end = SystemClock.uptimeMillis() + DENY_TIMEOUT_MS;
        while (!value.equals(SystemProperties.get(PROP_DENY_APPLIED))) {
            if (SystemClock.uptimeMillis() > end) {
                Slog.w(TAG, "No answer from init for " + PROP_DENY + "=" + value);
                return;
            }
            SystemClock.sleep(10);
        }
    }

    private boolean isPortConnected() {
        for (UsbPort port : mUsbManager.getPorts()) {
            final UsbPortStatus status = port.getStatus();
            if (status != null && status.isConnected()) return true;
        }
        return false;
    }

    private void setDataEnabled(boolean enabled) {
        try {
            final boolean done =
                    mUsbInternal.enableUsbDataSignal(enabled, USB_DISABLE_REASON_LOCK_SCREEN);
            Slog.i(TAG, "USB data " + (enabled ? "on" : "off") + (done ? "" : ": not changed"));
        } catch (RemoteException e) {
            Slog.e(TAG, "Could not change USB data", e);
        }
        // Even a failed request stays registered, so it has to be withdrawn at the next unlock.
        mDataDisabled = !enabled;
    }
}
