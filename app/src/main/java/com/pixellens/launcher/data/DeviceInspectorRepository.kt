package com.pixellens.launcher.data

import android.Manifest
import android.app.ActivityManager
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import com.pixellens.launcher.model.BatteryInfoData
import com.pixellens.launcher.model.ContentScanResult
import com.pixellens.launcher.model.DeviceSpecs
import com.pixellens.launcher.model.MediaCategory
import com.pixellens.launcher.model.MediaCategoryStats
import com.pixellens.launcher.model.MemoryInfoData
import com.pixellens.launcher.model.ScannedFile
import com.pixellens.launcher.model.StorageInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

class DeviceInspectorRepository(private val context: Context) {

    fun requiredMediaPermissions(): Array<String> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_AUDIO
            )
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }

    fun hasMediaPermission(): Boolean {
        return requiredMediaPermissions().any { perm ->
            ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
        }
    }

    fun getDeviceSpecs(): DeviceSpecs {
        val dm = context.resources.displayMetrics
        val securityPatch = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Build.VERSION.SECURITY_PATCH ?: "—"
        } else {
            "—"
        }
        return DeviceSpecs(
            manufacturer = Build.MANUFACTURER.replaceFirstChar { it.uppercase() },
            model = Build.MODEL,
            deviceName = Build.DEVICE,
            androidVersion = Build.VERSION.RELEASE ?: "—",
            sdkInt = Build.VERSION.SDK_INT,
            securityPatch = securityPatch,
            cpuAbi = Build.SUPPORTED_ABIS.firstOrNull() ?: "—",
            cpuCores = Runtime.getRuntime().availableProcessors(),
            screenWidthPx = dm.widthPixels,
            screenHeightPx = dm.heightPixels,
            densityDpi = dm.densityDpi
        )
    }

    fun getStorageInfo(): StorageInfo {
        return try {
            val stat = StatFs(Environment.getDataDirectory().path)
            val total = stat.totalBytes
            val free = stat.availableBytes
            val used = (total - free).coerceAtLeast(0L)
            StorageInfo(totalBytes = total, usedBytes = used, freeBytes = free)
        } catch (_: Exception) {
            StorageInfo(0L, 0L, 0L)
        }
    }

    fun getMemoryInfo(): MemoryInfoData {
        return try {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val info = ActivityManager.MemoryInfo()
            am.getMemoryInfo(info)
            val total = info.totalMem
            val avail = info.availMem
            val used = (total - avail).coerceAtLeast(0L)
            MemoryInfoData(
                totalBytes = total,
                usedBytes = used,
                availableBytes = avail,
                isLowMemory = info.lowMemory
            )
        } catch (_: Exception) {
            MemoryInfoData(0L, 0L, 0L, false)
        }
    }

    fun getBatteryInfo(): BatteryInfoData {
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        val batteryIntent = context.registerReceiver(null, filter)
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val percent = if (level >= 0 && scale > 0) (level * 100f / scale).toInt().coerceIn(0, 100) else 0
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        val tempTenths = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        val voltage = batteryIntent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
        val tech = batteryIntent?.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY) ?: "Li-ion"
        val health = when (batteryIntent?.getIntExtra(BatteryManager.EXTRA_HEALTH, -1)) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheat"
            BatteryManager.BATTERY_HEALTH_DEAD -> "Dead"
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Over voltage"
            BatteryManager.BATTERY_HEALTH_COLD -> "Cold"
            else -> "Normal"
        }
        return BatteryInfoData(
            percent = percent,
            isCharging = isCharging,
            temperatureCelsius = tempTenths / 10f,
            voltageMv = voltage,
            healthLabel = health,
            technology = tech
        )
    }

    suspend fun scanDeviceContents(): ContentScanResult = withContext(Dispatchers.IO) {
        val granted = hasMediaPermission()
        val largest = mutableListOf<ScannedFile>()

        val imageStats = queryMediaCollection(
            uri = MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            category = MediaCategory.IMAGES,
            largestCollector = largest,
            enabled = hasSinglePermission(
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    Manifest.permission.READ_MEDIA_IMAGES
                } else Manifest.permission.READ_EXTERNAL_STORAGE
            )
        )
        val videoStats = queryMediaCollection(
            uri = MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            category = MediaCategory.VIDEOS,
            largestCollector = largest,
            enabled = hasSinglePermission(
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    Manifest.permission.READ_MEDIA_VIDEO
                } else Manifest.permission.READ_EXTERNAL_STORAGE
            )
        )
        val audioStats = queryMediaCollection(
            uri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            category = MediaCategory.AUDIO,
            largestCollector = largest,
            enabled = hasSinglePermission(
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    Manifest.permission.READ_MEDIA_AUDIO
                } else Manifest.permission.READ_EXTERNAL_STORAGE
            )
        )
        val (docStats, apkStats) = queryDocumentsAndApks(largestCollector = largest, enabled = granted)

        val categories = listOf(imageStats, videoStats, audioStats, docStats, apkStats)
        val totalBytes = categories.sumOf { it.totalBytes }
        val totalCount = categories.sumOf { it.fileCount }

        ContentScanResult(
            hasMediaPermission = granted,
            categories = categories,
            largestFiles = largest.sortedByDescending { it.sizeBytes }.take(12),
            totalScannedBytes = totalBytes,
            totalScannedCount = totalCount,
            scannedAtMillis = System.currentTimeMillis()
        )
    }

    private fun hasSinglePermission(permission: String): Boolean {
        return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }

    private fun queryMediaCollection(
        uri: Uri,
        category: MediaCategory,
        largestCollector: MutableList<ScannedFile>,
        enabled: Boolean
    ): MediaCategoryStats {
        if (!enabled) return MediaCategoryStats(category, 0, 0L)
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.DATE_MODIFIED
        )
        var count = 0
        var totalBytes = 0L
        try {
            context.contentResolver.query(
                uri,
                projection,
                null,
                null,
                "${MediaStore.MediaColumns.SIZE} DESC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val nameIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                val mimeIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
                val dateIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED)

                while (cursor.moveToNext()) {
                    val size = cursor.getLong(sizeIdx).coerceAtLeast(0L)
                    count++
                    totalBytes += size
                    if (size > 0L && largestCollector.size < 40) {
                        val id = cursor.getLong(idIdx)
                        val name = cursor.getString(nameIdx) ?: "file_$id"
                        val mime = cursor.getString(mimeIdx) ?: "*/*"
                        val dateSec = cursor.getLong(dateIdx)
                        val itemUri = ContentUris.withAppendedId(uri, id)
                        largestCollector.add(
                            ScannedFile(
                                id = id,
                                displayName = name,
                                sizeBytes = size,
                                mimeType = mime,
                                dateModifiedSec = dateSec,
                                category = category,
                                contentUri = itemUri.toString()
                            )
                        )
                    }
                }
            }
        } catch (_: Exception) {
        }
        return MediaCategoryStats(category, count, totalBytes)
    }

    private fun queryDocumentsAndApks(
        largestCollector: MutableList<ScannedFile>,
        enabled: Boolean
    ): Pair<MediaCategoryStats, MediaCategoryStats> {
        if (!enabled) {
            return Pair(
                MediaCategoryStats(MediaCategory.DOCUMENTS, 0, 0L),
                MediaCategoryStats(MediaCategory.DOWNLOADS_APK, 0, 0L)
            )
        }
        val filesUri = MediaStore.Files.getContentUri("external")
        val projection = arrayOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.Files.FileColumns.DISPLAY_NAME,
            MediaStore.Files.FileColumns.SIZE,
            MediaStore.Files.FileColumns.MIME_TYPE,
            MediaStore.Files.FileColumns.DATE_MODIFIED
        )
        var docCount = 0
        var docBytes = 0L
        var apkCount = 0
        var apkBytes = 0L

        try {
            context.contentResolver.query(
                filesUri,
                projection,
                null,
                null,
                "${MediaStore.Files.FileColumns.SIZE} DESC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
                val nameIdx = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.SIZE)
                val mimeIdx = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MIME_TYPE)
                val dateIdx = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DATE_MODIFIED)

                while (cursor.moveToNext()) {
                    val name = cursor.getString(nameIdx) ?: continue
                    val size = cursor.getLong(sizeIdx).coerceAtLeast(0L)
                    val mime = cursor.getString(mimeIdx) ?: ""
                    val lowerName = name.lowercase(Locale.US)
                    val category = when {
                        APK_ARCHIVE_EXTENSIONS.any { lowerName.endsWith(it) } ||
                            mime == "application/vnd.android.package-archive" ||
                            mime == "application/zip" -> MediaCategory.DOWNLOADS_APK

                        DOCUMENT_EXTENSIONS.any { lowerName.endsWith(it) } ||
                            mime.startsWith("text/") ||
                            mime == "application/pdf" -> MediaCategory.DOCUMENTS

                        else -> null
                    } ?: continue

                    if (category == MediaCategory.DOCUMENTS) {
                        docCount++
                        docBytes += size
                    } else {
                        apkCount++
                        apkBytes += size
                    }

                    if (size > 0L && largestCollector.size < 60) {
                        val id = cursor.getLong(idIdx)
                        val dateSec = cursor.getLong(dateIdx)
                        val itemUri = ContentUris.withAppendedId(filesUri, id)
                        largestCollector.add(
                            ScannedFile(
                                id = id,
                                displayName = name,
                                sizeBytes = size,
                                mimeType = if (mime.isNotBlank()) mime else "*/*",
                                dateModifiedSec = dateSec,
                                category = category,
                                contentUri = itemUri.toString()
                            )
                        )
                    }
                }
            }
        } catch (_: Exception) {
        }

        return Pair(
            MediaCategoryStats(MediaCategory.DOCUMENTS, docCount, docBytes),
            MediaCategoryStats(MediaCategory.DOWNLOADS_APK, apkCount, apkBytes)
        )
    }

    fun openFile(file: ScannedFile): Boolean {
        return try {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(Uri.parse(file.contentUri), file.mimeType.ifBlank { "*/*" })
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    companion object {
        private val DOCUMENT_EXTENSIONS = listOf(
            ".pdf", ".doc", ".docx", ".xls", ".xlsx", ".ppt", ".pptx", ".txt", ".csv", ".md", ".json"
        )
        private val APK_ARCHIVE_EXTENSIONS = listOf(
            ".apk", ".xapk", ".apks", ".zip", ".rar", ".7z", ".tar", ".gz"
        )

        fun formatBytes(bytes: Long): String {
            if (bytes <= 0L) return "0 B"
            val units = arrayOf("B", "KB", "MB", "GB", "TB")
            var value = bytes.toDouble()
            var unitIndex = 0
            while (value >= 1024.0 && unitIndex < units.lastIndex) {
                value /= 1024.0
                unitIndex++
            }
            return if (value >= 100 || unitIndex == 0) {
                String.format(Locale.US, "%.0f %s", value, units[unitIndex])
            } else {
                String.format(Locale.US, "%.1f %s", value, units[unitIndex])
            }
        }
    }
}
