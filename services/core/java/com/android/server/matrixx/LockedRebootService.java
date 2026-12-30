/*
 * SPDX-FileCopyrightText: 2026 Project Matrixx
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.server.matrixx;

import android.annotation.SuppressLint;
import android.app.AlarmManager;
import android.app.KeyguardManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.ContentObserver;
import android.os.Handler;
import android.os.HandlerExecutor;
import android.os.HandlerThread;
import android.os.PowerManager;
import android.os.SystemClock;
import android.os.UserManager;
import android.provider.Settings;
import android.telecom.TelecomManager;
import android.util.Slog;

import com.android.server.SystemService;

import java.util.concurrent.TimeUnit;

/**
 * Restarts a phone that nobody has unlocked for the time picked by the user. The data is encrypted
 * again after that, until the screen lock is entered for the first time.
 */
public final class LockedRebootService extends SystemService {
    private static final String TAG = "LockedRebootService";
    private static final String ACTION_REBOOT = "com.android.server.matrixx.LOCKED_REBOOT";
    private static final long CALL_DELAY_MS = TimeUnit.MINUTES.toMillis(10);

    private AlarmManager mAlarmManager;
    private KeyguardManager mKeyguardManager;
    private Handler mHandler;
    private PendingIntent mAlarm;

    // Used on the handler thread only. The time of the lock in elapsed real time, 0 if unlocked.
    private long mLockedSince;

    public LockedRebootService(Context context) {
        super(context);
    }

    @Override
    public void onStart() {}

    @Override
    @SuppressLint("AndroidFrameworkRequiresPermission")
    public void onBootPhase(int phase) {
        if (phase != PHASE_BOOT_COMPLETED) return;
        final Context context = getContext();
        mAlarmManager = context.getSystemService(AlarmManager.class);
        mKeyguardManager = context.getSystemService(KeyguardManager.class);
        final HandlerThread thread = new HandlerThread(TAG);
        thread.start();
        mHandler = new Handler(thread.getLooper());
        mAlarm = PendingIntent.getBroadcast(context, 0,
                new Intent(ACTION_REBOOT).setPackage(context.getPackageName())
                        .addFlags(Intent.FLAG_RECEIVER_FOREGROUND),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        context.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent intent) {
                rebootIfLocked();
            }
        }, new IntentFilter(ACTION_REBOOT), null, mHandler, Context.RECEIVER_NOT_EXPORTED);
        context.getContentResolver().registerContentObserver(
                Settings.Global.getUriFor(Settings.Global.LOCKED_REBOOT_TIMEOUT), false,
                new ContentObserver(mHandler) {
                    @Override
                    public void onChange(boolean selfChange) {
                        schedule();
                    }
                });
        mKeyguardManager.addKeyguardLockedStateListener(
                new HandlerExecutor(mHandler), this::onLockedChanged);
        mHandler.post(() -> onLockedChanged(mKeyguardManager.isKeyguardLocked()));
    }

    private void onLockedChanged(boolean locked) {
        if (locked && mLockedSince != 0) return;
        mLockedSince = locked ? SystemClock.elapsedRealtime() : 0;
        schedule();
    }

    private void schedule() {
        mAlarmManager.cancel(mAlarm);
        final long timeout = getTimeout();
        if (timeout > 0 && mLockedSince != 0) {
            setAlarm(mLockedSince + timeout);
        }
    }

    private void setAlarm(long time) {
        mAlarmManager.setExactAndAllowWhileIdle(
                AlarmManager.ELAPSED_REALTIME_WAKEUP, time, mAlarm);
    }

    private long getTimeout() {
        return TimeUnit.MINUTES.toMillis(Settings.Global.getInt(getContext().getContentResolver(),
                Settings.Global.LOCKED_REBOOT_TIMEOUT, 0));
    }

    private void rebootIfLocked() {
        final long timeout = getTimeout();
        if (timeout <= 0 || mLockedSince == 0
                || SystemClock.elapsedRealtime() < mLockedSince + timeout
                || !mKeyguardManager.isKeyguardLocked() || !mKeyguardManager.isDeviceSecure()) {
            return;
        }
        // Nothing has been decrypted since the last start, another one would not protect more.
        if (!getContext().getSystemService(UserManager.class).isUserUnlocked()) return;
        final TelecomManager telecom = getContext().getSystemService(TelecomManager.class);
        if (telecom != null && telecom.isInCall()) {
            setAlarm(SystemClock.elapsedRealtime() + CALL_DELAY_MS);
            return;
        }
        Slog.i(TAG, "Locked for " + TimeUnit.MILLISECONDS.toMinutes(timeout) + " min, restarting");
        getContext().getSystemService(PowerManager.class).reboot(null);
    }
}
