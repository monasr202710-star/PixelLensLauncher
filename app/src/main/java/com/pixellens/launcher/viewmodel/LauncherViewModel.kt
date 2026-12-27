package com.pixellens.launcher.viewmodel

import android.app.Application
import android.graphics.Bitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pixellens.launcher.data.AppRepository
import com.pixellens.launcher.data.DeviceInspectorRepository
import com.pixellens.launcher.data.LauncherPreferences
import com.pixellens.launcher.model.AppEntry
import com.pixellens.launcher.model.AppFilter
import com.pixellens.launcher.model.AppLanguage
import com.pixellens.launcher.model.LauncherUiState
import com.pixellens.launcher.model.ScannedFile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class LauncherViewModel(application: Application) : AndroidViewModel(application) {
    private val preferences = LauncherPreferences(application)
    val appRepository = AppRepository(application, preferences)
    val inspectorRepository = DeviceInspectorRepository(application)

    private val _uiState = MutableStateFlow(
        LauncherUiState(
            language = preferences.getLanguage(),
            hasMediaPermission = inspectorRepository.hasMediaPermission()
        )
    )
    val uiState: StateFlow<LauncherUiState> = _uiState.asStateFlow()

    init {
        refreshAll()
    }

    fun refreshAll() {
        refreshApps()
        refreshSystemMetrics()
        scanDeviceContents()
    }

    fun refreshApps() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingApps = true) }
            val (apps, totalPkgs) = appRepository.loadInstalledApps()
            val dock = appRepository.resolveDefaultDockPackages(apps)
            val dockSet = dock.map { it.packageName }.toSet()
            val updatedApps = apps.map { it.copy(isPinnedToDock = it.packageName in dockSet) }
            _uiState.update {
                it.copy(
                    apps = updatedApps,
                    dockApps = dock,
                    totalInstalledPackages = totalPkgs,
                    isLoadingApps = false
                )
            }
        }
    }

    fun refreshSystemMetrics() {
        val specs = inspectorRepository.getDeviceSpecs()
        val storage = inspectorRepository.getStorageInfo()
        val memory = inspectorRepository.getMemoryInfo()
        val battery = inspectorRepository.getBatteryInfo()
        val hasPerm = inspectorRepository.hasMediaPermission()
        _uiState.update {
            it.copy(
                deviceSpecs = specs,
                storageInfo = storage,
                memoryInfo = memory,
                batteryInfo = battery,
                hasMediaPermission = hasPerm
            )
        }
    }

    fun scanDeviceContents() {
        viewModelScope.launch {
            val hasPerm = inspectorRepository.hasMediaPermission()
            _uiState.update { it.copy(isScanningDevice = true, hasMediaPermission = hasPerm) }
            refreshSystemMetrics()
            val result = inspectorRepository.scanDeviceContents()
            _uiState.update {
                it.copy(
                    contentScan = result,
                    hasMediaPermission = result.hasMediaPermission,
                    isScanningDevice = false
                )
            }
        }
    }

    fun onPermissionResult() {
        scanDeviceContents()
    }

    fun requiredMediaPermissions(): Array<String> = inspectorRepository.requiredMediaPermissions()

    suspend fun getAppIcon(packageName: String): Bitmap? = appRepository.getAppIconBitmap(packageName)

    fun setDrawerOpen(open: Boolean) {
        _uiState.update {
            it.copy(
                isDrawerOpen = open,
                searchQuery = if (!open) "" else it.searchQuery
            )
        }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun selectFilter(filter: AppFilter) {
        _uiState.update { it.copy(selectedFilter = filter) }
    }

    fun selectApp(app: AppEntry?) {
        _uiState.update { it.copy(selectedApp = app) }
    }

    fun launchApp(app: AppEntry) {
        val launched = appRepository.launchApp(app)
        if (launched) {
            _uiState.update { state ->
                val updated = state.apps.map {
                    if (it.packageName == app.packageName) it.copy(launchCount = it.launchCount + 1) else it
                }
                state.copy(
                    apps = updated,
                    isDrawerOpen = false,
                    selectedApp = null,
                    searchQuery = ""
                )
            }
        }
    }

    fun togglePinToDock(app: AppEntry) {
        val currentDock = _uiState.value.dockApps.map { it.packageName }.toMutableList()
        if (app.packageName in currentDock) {
            currentDock.remove(app.packageName)
        } else {
            if (currentDock.size >= 5) {
                currentDock.removeAt(0)
            }
            currentDock.add(app.packageName)
        }
        preferences.setPinnedDockPackages(currentDock)
        val dockSet = currentDock.toSet()
        _uiState.update { state ->
            val updatedApps = state.apps.map { it.copy(isPinnedToDock = it.packageName in dockSet) }
            val byPkg = updatedApps.associateBy { it.packageName }
            val updatedDock = currentDock.mapNotNull { byPkg[it] }
            val updatedSelected = state.selectedApp?.let { sel ->
                if (sel.packageName == app.packageName) sel.copy(isPinnedToDock = sel.packageName in dockSet) else sel
            }
            state.copy(
                apps = updatedApps,
                dockApps = updatedDock,
                selectedApp = updatedSelected
            )
        }
    }

    fun toggleLanguage() {
        val next = if (_uiState.value.language == AppLanguage.ARABIC) {
            AppLanguage.ENGLISH
        } else {
            AppLanguage.ARABIC
        }
        preferences.setLanguage(next)
        _uiState.update { it.copy(language = next) }
    }

    fun openAppInfo(packageName: String) {
        appRepository.openAppInfo(packageName)
        _uiState.update { it.copy(selectedApp = null) }
    }

    fun uninstallApp(packageName: String) {
        appRepository.uninstallApp(packageName)
        _uiState.update { it.copy(selectedApp = null) }
    }

    fun openHomeSettings() {
        appRepository.openHomeSettings()
    }

    fun openScannedFile(file: ScannedFile): Boolean {
        return inspectorRepository.openFile(file)
    }

    fun filteredApps(): List<AppEntry> {
        val state = _uiState.value
        val query = state.searchQuery.trim()
        val base = when (state.selectedFilter) {
            AppFilter.ALL -> state.apps
            AppFilter.USER -> state.apps.filter { !it.isSystemApp }
            AppFilter.SYSTEM -> state.apps.filter { it.isSystemApp }
            AppFilter.FREQUENT -> state.apps.sortedByDescending { it.launchCount }
        }
        if (query.isEmpty()) return base
        return base.filter {
            it.label.contains(query, ignoreCase = true) ||
                it.packageName.contains(query, ignoreCase = true)
        }
    }
}
