package com.pixellens.launcher.data

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.LruCache
import com.pixellens.launcher.model.AppEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class AppRepository(
    private val context: Context,
    private val preferences: LauncherPreferences
) {
    private val packageManager: PackageManager = context.packageManager

    // Cache decoded app icons for smooth 60fps scrolling in the App Drawer & Dock
    private val iconCache = object : LruCache<String, Bitmap>(
        (Runtime.getRuntime().maxMemory() / 1024 / 12).toInt().coerceIn(4096, 24576)
    ) {
        override fun sizeOf(key: String, bitmap: Bitmap): Int = bitmap.byteCount / 1024
    }

    suspend fun loadInstalledApps(): Pair<List<AppEntry>, Int> = withContext(Dispatchers.IO) {
        val launchIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.queryIntentActivities(
                launchIntent,
                PackageManager.ResolveInfoFlags.of(0)
            )
        } else {
            @Suppress("DEPRECATION")
            packageManager.queryIntentActivities(launchIntent, 0)
        }

        val allPackagesCount = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getInstalledPackages(PackageManager.PackageInfoFlags.of(0)).size
            } else {
                @Suppress("DEPRECATION")
                packageManager.getInstalledPackages(0).size
            }
        } catch (_: Exception) {
            resolveInfos.size
        }

        val launchCounts = preferences.getLaunchCounts()
        val pinnedSet = preferences.getPinnedDockPackages().toSet()

        val seenPackages = mutableSetOf<String>()
        val entries = mutableListOf<AppEntry>()

        for (info in resolveInfos) {
            val activityInfo = info.activityInfo ?: continue
            val pkgName = activityInfo.packageName ?: continue
            if (pkgName == context.packageName) continue
            if (!seenPackages.add(pkgName)) continue

            val label = try {
                info.loadLabel(packageManager)?.toString()?.takeIf { it.isNotBlank() } ?: pkgName
            } catch (_: Exception) {
                pkgName
            }

            val pkgInfo = getPackageInfoSafely(pkgName)
            val appInfo = pkgInfo?.applicationInfo ?: activityInfo.applicationInfo
            val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0

            val apkSize = try {
                val src = appInfo.sourceDir
                if (src != null) File(src).length() else 0L
            } catch (_: Exception) {
                0L
            }

            val requestedPerms = pkgInfo?.requestedPermissions?.toList() ?: emptyList()
            val sensitivePerms = requestedPerms.filter { it in SENSITIVE_PERMISSIONS }

            val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pkgInfo?.longVersionCode ?: 0L
            } else {
                @Suppress("DEPRECATION")
                (pkgInfo?.versionCode?.toLong() ?: 0L)
            }

            entries.add(
                AppEntry(
                    packageName = pkgName,
                    activityName = activityInfo.name ?: "",
                    label = label,
                    isSystemApp = isSystem,
                    versionName = pkgInfo?.versionName ?: "—",
                    versionCode = versionCode,
                    apkSizeBytes = apkSize,
                    firstInstallTime = pkgInfo?.firstInstallTime ?: 0L,
                    lastUpdateTime = pkgInfo?.lastUpdateTime ?: 0L,
                    requestedPermissions = requestedPerms,
                    sensitivePermissions = sensitivePerms,
                    launchCount = launchCounts[pkgName] ?: 0,
                    isPinnedToDock = pkgName in pinnedSet
                )
            )
        }

        entries.sortWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
        Pair(entries, allPackagesCount)
    }

    private fun getPackageInfoSafely(packageName: String): PackageInfo? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getPackageInfo(
                    packageName,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                packageManager.getPackageInfo(packageName, PackageManager.GET_PERMISSIONS)
            }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun getAppIconBitmap(packageName: String): Bitmap? = withContext(Dispatchers.IO) {
        iconCache.get(packageName)?.let { return@withContext it }
        try {
            val drawable = packageManager.getApplicationIcon(packageName)
            val bitmap = drawableToBitmap(drawable, ICON_SIZE_PX)
            iconCache.put(packageName, bitmap)
            bitmap
        } catch (_: Exception) {
            null
        }
    }

    private fun drawableToBitmap(drawable: Drawable, sizePx: Int): Bitmap {
        if (drawable is BitmapDrawable && drawable.bitmap != null) {
            val bmp = drawable.bitmap
            if (bmp.width == sizePx && bmp.height == sizePx) return bmp
            return Bitmap.createScaledBitmap(bmp, sizePx, sizePx, true)
        }
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        return bitmap
    }

    fun launchApp(entry: AppEntry): Boolean {
        return try {
            val intent = if (entry.activityName.isNotBlank()) {
                Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_LAUNCHER)
                    component = ComponentName(entry.packageName, entry.activityName)
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
                }
            } else {
                packageManager.getLaunchIntentForPackage(entry.packageName)
            }
            if (intent != null) {
                preferences.incrementLaunchCount(entry.packageName)
                context.startActivity(intent)
                true
            } else {
                false
            }
        } catch (_: Exception) {
            false
        }
    }

    fun openAppInfo(packageName: String) {
        try {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", packageName, null)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(intent)
        } catch (_: Exception) {
        }
    }

    fun uninstallApp(packageName: String) {
        try {
            val intent = Intent(Intent.ACTION_DELETE).apply {
                data = Uri.parse("package:$packageName")
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(intent)
        } catch (_: Exception) {
        }
    }

    fun resolveDefaultDockPackages(apps: List<AppEntry>): List<AppEntry> {
        val saved = preferences.getPinnedDockPackages()
        val byPkg = apps.associateBy { it.packageName }
        if (saved.isNotEmpty()) {
            val resolved = saved.mapNotNull { byPkg[it] }
            if (resolved.isNotEmpty()) return resolved.take(5)
        }
        // Smart Google Pixel defaults if nothing is pinned yet
        val pixelDefaults = listOf(
            "com.google.android.dialer",
            "com.android.dialer",
            "com.google.android.apps.messaging",
            "com.google.android.GoogleCamera",
            "com.android.chrome",
            "com.google.android.gm",
            "com.google.android.apps.photos",
            "com.android.settings"
        )
        val picked = mutableListOf<AppEntry>()
        for (pkg in pixelDefaults) {
            val match = byPkg[pkg]
            if (match != null && picked.none { it.packageName == match.packageName }) {
                picked.add(match)
            }
            if (picked.size == 4) break
        }
        if (picked.size < 4) {
            for (app in apps) {
                if (picked.none { it.packageName == app.packageName }) {
                    picked.add(app)
                }
                if (picked.size == 4) break
            }
        }
        return picked
    }

    fun openHomeSettings() {
        try {
            val intent = Intent(Settings.ACTION_HOME_SETTINGS).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(intent)
        } catch (_: Exception) {
            try {
                context.startActivity(Intent(Settings.ACTION_SETTINGS).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                })
            } catch (_: Exception) {
            }
        }
    }

    companion object {
        private const val ICON_SIZE_PX = 144

        val SENSITIVE_PERMISSIONS = setOf(
            "android.permission.CAMERA",
            "android.permission.RECORD_AUDIO",
            "android.permission.ACCESS_FINE_LOCATION",
            "android.permission.ACCESS_COARSE_LOCATION",
            "android.permission.ACCESS_BACKGROUND_LOCATION",
            "android.permission.READ_CONTACTS",
            "android.permission.READ_SMS",
            "android.permission.SEND_SMS",
            "android.permission.READ_CALL_LOG",
            "android.permission.CALL_PHONE",
            "android.permission.READ_MEDIA_IMAGES",
            "android.permission.READ_MEDIA_VIDEO",
            "android.permission.READ_EXTERNAL_STORAGE",
            "android.permission.MANAGE_EXTERNAL_STORAGE"
        )

        fun shortPermissionName(permission: String): String {
            return permission.substringAfterLast('.')
                .replace('_', ' ')
                .lowercase()
                .replaceFirstChar { it.uppercase() }
        }
    }
}
