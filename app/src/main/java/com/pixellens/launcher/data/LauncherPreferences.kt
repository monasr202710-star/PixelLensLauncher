package com.pixellens.launcher.data

import android.content.Context
import com.pixellens.launcher.model.AppLanguage
import java.util.Locale

class LauncherPreferences(context: Context) {
    private val prefs = context.getSharedPreferences("pixellens_prefs", Context.MODE_PRIVATE)

    fun getPinnedDockPackages(): List<String> {
        val raw = prefs.getString(KEY_DOCK_PACKAGES, null) ?: return emptyList()
        return raw.split(",").filter { it.isNotBlank() }
    }

    fun setPinnedDockPackages(packages: List<String>) {
        prefs.edit().putString(KEY_DOCK_PACKAGES, packages.distinct().take(5).joinToString(",")).apply()
    }

    fun getLaunchCounts(): Map<String, Int> {
        val all = prefs.all
        val result = mutableMapOf<String, Int>()
        for ((key, value) in all) {
            if (key.startsWith(PREFIX_LAUNCH_COUNT) && value is Int) {
                result[key.removePrefix(PREFIX_LAUNCH_COUNT)] = value
            }
        }
        return result
    }

    fun incrementLaunchCount(packageName: String) {
        val key = "$PREFIX_LAUNCH_COUNT$packageName"
        val current = prefs.getInt(key, 0)
        prefs.edit().putInt(key, current + 1).apply()
    }

    fun getLanguage(): AppLanguage {
        val saved = prefs.getString(KEY_LANGUAGE, null)
        if (saved != null) {
            return if (saved == AppLanguage.ARABIC.code) AppLanguage.ARABIC else AppLanguage.ENGLISH
        }
        return if (Locale.getDefault().language.equals("ar", ignoreCase = true)) {
            AppLanguage.ARABIC
        } else {
            AppLanguage.ENGLISH
        }
    }

    fun setLanguage(language: AppLanguage) {
        prefs.edit().putString(KEY_LANGUAGE, language.code).apply()
    }

    companion object {
        private const val KEY_DOCK_PACKAGES = "dock_packages"
        private const val PREFIX_LAUNCH_COUNT = "launch_count_"
        private const val KEY_LANGUAGE = "app_language"
    }
}
