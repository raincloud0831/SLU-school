package com.slu.campus.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.slu.campus.data.AppearanceConfig
import com.slu.campus.data.MainTab
import com.slu.campus.data.ThemeMode
import com.slu.campus.online.LifeCategory
import com.slu.campus.ui.components.AppUpdateDialog
import com.slu.campus.ui.components.CampusBackdrop
import com.slu.campus.ui.components.CampusBottomBar
import com.slu.campus.ui.components.CampusMotion
import com.slu.campus.ui.components.ElasticOverscrollFactory
import com.slu.campus.ui.components.LocalFloatingBarInset
import com.slu.campus.ui.components.LocalGlassPage
import com.slu.campus.ui.components.bottomBarGlassActive
import com.slu.campus.ui.components.recordPage
import com.slu.campus.ui.components.rememberGlassPage
import com.slu.campus.ui.screens.HomeScreen
import com.slu.campus.ui.screens.LifeScreen
import com.slu.campus.ui.screens.ProfileScreen
import com.slu.campus.ui.screens.TimetableScreen
import com.slu.campus.ui.theme.SLUCampusTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private data class NavSurface(
    val detail: DetailRoute?,
    val depth: Int,
)

private data class ThemeSnapshot(
    val themeMode: ThemeMode,
    val appearance: AppearanceConfig,
)

@Composable
fun CampusApp(
    viewModel: CampusViewModel = viewModel(),
    pendingNavTarget: String? = null,
    onNavTargetConsumed: () -> Unit = {},
) {
    // Only theme changes should recompose the MaterialTheme wrapper. Reading the whole UI state
    // here would re-run SLUCampusTheme and the backdrop on every tab switch / loading tick.
    val initialTheme = remember(viewModel) {
        viewModel.uiState.value.let { ThemeSnapshot(it.themeMode, it.appearance) }
    }
    val themeFlow = remember(viewModel) {
        viewModel.uiState
            .map { ThemeSnapshot(it.themeMode, it.appearance) }
            .distinctUntilChanged()
    }
    val theme by themeFlow.collectAsStateWithLifecycle(initialValue = initialTheme)
    val systemDark = isSystemInDarkTheme()
    val darkTheme = when (theme.themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val platform = LocalOverscrollFactory.current
    val overscroll = remember(platform) { platform?.let(::ElasticOverscrollFactory) }
    CompositionLocalProvider(LocalOverscrollFactory provides overscroll) {
        SLUCampusTheme(darkTheme = darkTheme, appearance = theme.appearance) {
            CampusAppShell(
                viewModel = viewModel,
                pendingNavTarget = pendingNavTarget,
                onNavTargetConsumed = onNavTargetConsumed,
            )
        }
    }
}

@Composable
private fun CampusAppShell(
    viewModel: CampusViewModel,
    pendingNavTarget: String?,
    onNavTargetConsumed: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(viewModel) {
        viewModel.messages.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }
    LaunchedEffect(pendingNavTarget) {
        if (!pendingNavTarget.isNullOrBlank()) {
            viewModel.handleNotificationTarget(pendingNavTarget)
            onNavTargetConsumed()
        }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    // One trigger for both overviews. Stop refreshing when another screen is visible.
    if (state.detail == null && (state.tab == MainTab.HOME || state.tab == MainTab.LIFE) &&
        state.qzxy.isLoggedIn && state.qzxy.devices.isNotEmpty()
    ) {
        LaunchedEffect(
            lifecycleOwner, state.tab, state.qzxy.session?.userId,
            state.qzxy.devices.map { it.statusKey }, state.qzxy.selectedDevices,
        ) {
            lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                viewModel.refreshBoundDeviceStatuses()
                if (state.qzxy.devices.any { it.category == LifeCategory.WASHER && !it.shouldUseBluetooth }) {
                    while (true) {
                        delay(60_000L)
                        viewModel.refreshVisibleWashers()
                    }
                }
            }
        }
    }
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.focusXqeCurrentWeek()
                viewModel.loadQzxyProjects()
                viewModel.onYktAppResumed()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(
        state.reminders,
        state.xqe.week,
        state.xqe.periodTimes,
        state.xqe.currentWeek,
        state.xqe.nextWeekCache,
    ) {
        viewModel.syncPeriodicFeatures()
    }

    BackHandler(enabled = state.detail != null) {
        viewModel.closeDetail()
    }
    BackHandler(enabled = state.detail == null && state.tab != MainTab.HOME) {
        viewModel.selectTab(MainTab.HOME)
    }

    CampusBackdrop(timetable = state.tab == MainTab.TIMETABLE && state.detail == null) {
        val navSurface = NavSurface(detail = state.detail, depth = state.detailDepth)
        AnimatedContent(
            targetState = navSurface,
            transitionSpec = {
                val forward = targetState.depth >= initialState.depth && targetState.detail != null
                CampusMotion.detailTransition(forward = forward)
            },
            contentKey = { it.detail ?: "main" },
            label = "detailNavigation",
        ) { surface ->
            val detail = surface.detail
            if (detail != null) {
                DetailHost(state = state, detail = detail, viewModel = viewModel)
            } else {
                MainScaffold(state = state, viewModel = viewModel)
            }
        }

        if (state.appUpdate.dialogVisible && state.appUpdate.info != null) {
            AppUpdateDialog(
                state = state.appUpdate,
                onDismiss = viewModel::dismissUpdateDialog,
                onIgnoreVersion = viewModel::ignoreCurrentUpdateVersion,
                onDownloadAndInstall = viewModel::downloadAndInstallUpdate,
                onCancelDownload = viewModel::cancelUpdateDownload,
                onOpenUrl = viewModel::openUpdateExternalUrl,
            )
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = if (state.detail == null) 88.dp else 18.dp),
        ) { data ->
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.inverseSurface,
                contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                shadowElevation = 6.dp,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.inversePrimary,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = data.visuals.message,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
}
}

@Composable
private fun MainScaffold(
    state: CampusUiState,
    viewModel: CampusViewModel,
) {
    val tabStateHolder = rememberSaveableStateHolder()
    val appearance = state.appearance
    val timetableHasBackground = state.tab == MainTab.TIMETABLE && (
        appearance.timetable.customBgImagePath != null ||
            (appearance.timetable.inheritGlobalBg && appearance.globalBgImagePath != null)
        )
    // Match CampusBottomBar's glass decision: content extends behind the floating bar while
    // the bar itself is a full global liquidGlassSurface shared with every other card.
    val glassBarActive = appearance.bottomBarGlassActive(timetableHasBackground)
    val page = rememberGlassPage(glassBarActive)
    Scaffold(
        containerColor = Color.Transparent,
        bottomBar = {
            CompositionLocalProvider(LocalGlassPage provides page) {
                CampusBottomBar(
                    selectedTab = state.tab,
                    onSelect = viewModel::selectTab,
                    floatingGlass = timetableHasBackground,
                )
            }
        },
    ) { innerPadding ->
        val layoutDirection = LocalLayoutDirection.current
        val viewport = if (!glassBarActive) innerPadding else PaddingValues(
            start = innerPadding.calculateStartPadding(layoutDirection),
            end = innerPadding.calculateEndPadding(layoutDirection),
            top = innerPadding.calculateTopPadding(),
        )
        val inset = if (!glassBarActive) 0.dp else innerPadding.calculateBottomPadding()
        CompositionLocalProvider(LocalFloatingBarInset provides inset) {
            AnimatedContent(
                targetState = state.tab,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(viewport)
                    .clipToBounds()
                    .recordPage(page),
                transitionSpec = {
                    val direction = if (targetState.ordinal >= initialState.ordinal) 1 else -1
                    CampusMotion.tabSlideTransition(direction)
                },
                contentKey = { it.name },
                label = "mainTabTransition",
            ) { tab ->
                tabStateHolder.SaveableStateProvider(tab.name) {
                    when (tab) {
                        MainTab.HOME -> HomeScreen(state = state, viewModel = viewModel)
                        MainTab.LIFE -> LifeScreen(state = state, viewModel = viewModel)
                        MainTab.TIMETABLE -> TimetableScreen(state = state, viewModel = viewModel)
                        MainTab.PROFILE -> ProfileScreen(state = state, viewModel = viewModel)
                    }
                }
            }
        }
    }
}
