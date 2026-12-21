/*
 * SPDX-FileCopyrightText: crDroid Android Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.biometrics

import android.app.ActivityManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.res.Resources
import android.content.res.ThemeEngine
import android.graphics.drawable.Drawable
import android.os.UserHandle
import android.provider.Settings
import android.util.Log
import org.json.JSONException
import org.json.JSONObject

/** Reads the cosmetic drawables selected by the theme store from their resource packages. */
object UdfpsThemes {
    const val SETTING = ThemeEngine.SETTINGS_THEME_ENGINE_DATA
    private const val ICON_CATEGORY = "android.theme.customization.udfps_icon"
    private const val ANIMATION_CATEGORY = "android.theme.customization.udfps_animation"
    private const val TAG = "UdfpsThemes"

    class Resource(val packageName: String, private val resources: Resources, private val id: Int) {
        fun loadDrawable(): Drawable? = try {
            resources.getDrawable(id, null)
        } catch (e: Resources.NotFoundException) {
            Log.w(TAG, "Unable to load UDFPS theme from $packageName", e)
            null
        }
    }

    @JvmStatic
    fun icon(context: Context): Resource? = find(context, ICON_CATEGORY, "udfps_icon")

    @JvmStatic
    fun animation(context: Context): Resource? = find(context, ANIMATION_CATEGORY, "udfps_animation")

    private fun find(context: Context, category: String, drawable: String): Resource? {
        val userId = ActivityManager.getCurrentUser()
        val config = Settings.Secure.getStringForUser(
            context.contentResolver, SETTING, userId,
        ) ?: return null
        val packageName = try {
            JSONObject(config).optJSONObject("categoryThemes")?.optString(category)
        } catch (_: JSONException) {
            return null
        }
        if (packageName.isNullOrEmpty()) return null

        return try {
            val userContext = if (context.userId == userId) context else
                context.createContextAsUser(UserHandle.of(userId), 0)
            val pm = userContext.packageManager
            val info = pm.getPackageInfo(packageName, 0)
            val app = info.applicationInfo ?: return null
            if (info.overlayTarget != context.packageName || info.overlayCategory != category ||
                !app.enabled || app.flags and ApplicationInfo.FLAG_HAS_CODE != 0
            ) {
                return null
            }
            val res = pm.getResourcesForApplication(packageName)
            val id = res.getIdentifier(drawable, "drawable", packageName)
            if (id != 0) Resource(packageName, res, id) else null
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }
    }
}
