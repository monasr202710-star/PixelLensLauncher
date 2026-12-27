package com.pixellens.launcher.model

enum class AppLanguage(val code: String) {
    ENGLISH("en"),
    ARABIC("ar")
}

enum class AppFilter {
    ALL,
    USER,
    SYSTEM,
    FREQUENT
}

enum class MediaCategory {
    IMAGES,
    VIDEOS,
    AUDIO,
    DOCUMENTS,
    DOWNLOADS_APK
}

data class AppEntry(
    val packageName: String,
    val activityName: String,
    val label: String,
    val isSystemApp: Boolean,
    val versionName: String,
    val versionCode: Long,
    val apkSizeBytes: Long,
    val firstInstallTime: Long,
    val lastUpdateTime: Long,
    val requestedPermissions: List<String>,
    val sensitivePermissions: List<String>,
    val launchCount: Int = 0,
    val isPinnedToDock: Boolean = false
)

data class DeviceSpecs(
    val manufacturer: String,
    val model: String,
    val deviceName: String,
    val androidVersion: String,
    val sdkInt: Int,
    val securityPatch: String,
    val cpuAbi: String,
    val cpuCores: Int,
    val screenWidthPx: Int,
    val screenHeightPx: Int,
    val densityDpi: Int
)

data class StorageInfo(
    val totalBytes: Long,
    val usedBytes: Long,
    val freeBytes: Long
) {
    val usedFraction: Float
        get() = if (totalBytes > 0L) (usedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

data class MemoryInfoData(
    val totalBytes: Long,
    val usedBytes: Long,
    val availableBytes: Long,
    val isLowMemory: Boolean
) {
    val usedFraction: Float
        get() = if (totalBytes > 0L) (usedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

data class BatteryInfoData(
    val percent: Int,
    val isCharging: Boolean,
    val temperatureCelsius: Float,
    val voltageMv: Int,
    val healthLabel: String,
    val technology: String
)

data class MediaCategoryStats(
    val category: MediaCategory,
    val fileCount: Int,
    val totalBytes: Long
)

data class ScannedFile(
    val id: Long,
    val displayName: String,
    val sizeBytes: Long,
    val mimeType: String,
    val dateModifiedSec: Long,
    val category: MediaCategory,
    val contentUri: String
)

data class ContentScanResult(
    val hasMediaPermission: Boolean,
    val categories: List<MediaCategoryStats>,
    val largestFiles: List<ScannedFile>,
    val totalScannedBytes: Long,
    val totalScannedCount: Int,
    val scannedAtMillis: Long
)

data class LauncherUiState(
    val apps: List<AppEntry> = emptyList(),
    val dockApps: List<AppEntry> = emptyList(),
    val totalInstalledPackages: Int = 0,
    val searchQuery: String = "",
    val selectedFilter: AppFilter = AppFilter.ALL,
    val selectedApp: AppEntry? = null,
    val isDrawerOpen: Boolean = false,
    val isLoadingApps: Boolean = true,
    val isScanningDevice: Boolean = false,
    val hasMediaPermission: Boolean = false,
    val deviceSpecs: DeviceSpecs? = null,
    val storageInfo: StorageInfo? = null,
    val memoryInfo: MemoryInfoData? = null,
    val batteryInfo: BatteryInfoData? = null,
    val contentScan: ContentScanResult? = null,
    val language: AppLanguage = AppLanguage.ARABIC
)
