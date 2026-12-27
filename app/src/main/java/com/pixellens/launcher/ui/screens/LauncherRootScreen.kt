package com.pixellens.launcher.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import com.pixellens.launcher.model.LauncherUiState
import com.pixellens.launcher.viewmodel.LauncherViewModel
import kotlinx.coroutines.launch

@Composable
fun LauncherRootScreen(
    uiState: LauncherUiState,
    viewModel: LauncherViewModel,
    homeResetSignal: Int,
    onRequestMediaPermission: () -> Unit
) {
    // Page 0 = Home Screen (default), Page 1 = Device Inspector Dashboard
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { 2 })
    val scope = rememberCoroutineScope()

    LaunchedEffect(homeResetSignal) {
        if (homeResetSignal > 0) {
            viewModel.setDrawerOpen(false)
            viewModel.selectApp(null)
            pagerState.animateScrollToPage(0)
        }
    }

    // Back press closes drawer / inspector before exiting (standard launcher behavior)
    BackHandler(enabled = uiState.isDrawerOpen || pagerState.currentPage != 0) {
        if (uiState.isDrawerOpen) {
            viewModel.setDrawerOpen(false)
        } else if (pagerState.currentPage != 0) {
            scope.launch { pagerState.animateScrollToPage(0) }
        }
    }

    val filteredApps = remember(
        uiState.apps,
        uiState.searchQuery,
        uiState.selectedFilter
    ) {
        viewModel.filteredApps()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize()
        ) { page ->
            when (page) {
                0 -> HomeScreen(
                    uiState = uiState,
                    iconLoader = viewModel::getAppIcon,
                    onOpenDrawer = { viewModel.setDrawerOpen(true) },
                    onOpenInspector = {
                        viewModel.refreshSystemMetrics()
                        scope.launch { pagerState.animateScrollToPage(1) }
                    },
                    onLaunchApp = viewModel::launchApp,
                    onInspectApp = viewModel::selectApp,
                    onToggleLanguage = viewModel::toggleLanguage
                )
                1 -> InspectorScreen(
                    uiState = uiState,
                    iconLoader = viewModel::getAppIcon,
                    onRescan = viewModel::scanDeviceContents,
                    onRequestMediaPermission = onRequestMediaPermission,
                    onInspectApp = viewModel::selectApp,
                    onOpenFile = viewModel::openScannedFile,
                    onOpenHomeSettings = viewModel::openHomeSettings,
                    onToggleLanguage = viewModel::toggleLanguage
                )
            }
        }

        AnimatedVisibility(
            visible = uiState.isDrawerOpen,
            enter = slideInVertically(initialOffsetY = { it / 2 }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it / 2 }) + fadeOut()
        ) {
            AppDrawerSheet(
                apps = filteredApps,
                isLoading = uiState.isLoadingApps,
                searchQuery = uiState.searchQuery,
                selectedFilter = uiState.selectedFilter,
                iconLoader = viewModel::getAppIcon,
                onSearchChange = viewModel::updateSearchQuery,
                onSelectFilter = viewModel::selectFilter,
                onLaunchApp = viewModel::launchApp,
                onInspectApp = viewModel::selectApp,
                onClose = { viewModel.setDrawerOpen(false) }
            )
        }

        uiState.selectedApp?.let { selectedApp ->
            AppDetailsSheet(
                app = selectedApp,
                iconLoader = viewModel::getAppIcon,
                onDismiss = { viewModel.selectApp(null) },
                onLaunch = viewModel::launchApp,
                onToggleDockPin = viewModel::togglePinToDock,
                onOpenInfo = viewModel::openAppInfo,
                onUninstall = viewModel::uninstallApp
            )
        }
    }
}
