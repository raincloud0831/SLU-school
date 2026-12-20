package com.slu.campus.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.slu.campus.data.MainTab
import com.slu.campus.data.AppearanceConfig
import com.slu.campus.data.ThemeMode
import com.slu.campus.ui.components.CampusBottomBar
import com.slu.campus.ui.components.CampusBackdropSurface
import com.slu.campus.ui.components.CampusMotion
import com.slu.campus.ui.screens.HomeScreen
import com.slu.campus.ui.screens.LifeScreen
import com.slu.campus.ui.screens.ProfileScreen
import com.slu.campus.ui.screens.TimetableScreen
import com.slu.campus.ui.theme.SLUCampusTheme
import kotlin.math.roundToInt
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

    SLUCampusTheme(darkTheme = darkTheme, appearance = theme.appearance) {
        CampusAppShell(
            viewModel = viewModel,
            pendingNavTarget = pendingNavTarget,
            onNavTargetConsumed = onNavTargetConsumed,
        )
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
            state.qzxy.washer.ownStatus,
            state.qzxy.hairdryer.order,
            state.xqe.week,
            state.xqe.periodTimes,
            state.xqe.currentWeek,
        ) {
            viewModel.syncPeriodicFeatures()
        }

        BackHandler(enabled = state.detail != null) {
            viewModel.closeDetail()
        }
        BackHandler(enabled = state.detail == null && state.tab != MainTab.HOME) {
            viewModel.selectTab(MainTab.HOME)
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
        ) {
            CampusBackdropSurface()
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
    val currentTab = state.tab
    val previousTab = remember { mutableStateOf(currentTab) }
    val enterDirection = remember(currentTab) {
        if (currentTab.ordinal >= previousTab.value.ordinal) 1 else -1
    }
    val tabSlideDistancePx = with(LocalDensity.current) { 16.dp.roundToPx() }
    SideEffect { previousTab.value = currentTab }
    val appearance = state.appearance
    val timetableHasBackground = state.tab == MainTab.TIMETABLE && (
        appearance.timetable.customBgImagePath != null ||
            (appearance.timetable.inheritGlobalBg && appearance.globalBgImagePath != null)
        )
    Scaffold(
        containerColor = Color.Transparent,
        bottomBar = {
            CampusBottomBar(
                selectedTab = state.tab,
                onSelect = viewModel::selectTab,
                floatingGlass = timetableHasBackground,
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .clipToBounds(),
        ) {
            // Only the destination tab is composed; the old tab is removed immediately instead
            // of rendering two heavy screens (lists + glass + backdrop) during a transition.
            // The entrance glide uses placement-only animation (no full-screen graphics layer or
            // alpha compositing), so the main thread is not asked to recompose or re-blend the
            // whole page on every frame. Combined with the non-debuggable release variant, this
            // keeps tab switching snappy even with a custom background and liquid glass.
            key(currentTab) {
                var entered by remember(currentTab) { mutableStateOf(false) }
                val enterProgress = animateFloatAsState(
                    targetValue = if (entered) 1f else 0f,
                    animationSpec = tween(durationMillis = 170, easing = CampusMotion.EaseOut),
                    label = "tabEnterProgress",
                )
                LaunchedEffect(currentTab) { entered = true }
                val direction = enterDirection
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .offset {
                            IntOffset(
                                ((1f - enterProgress.value) * direction * tabSlideDistancePx).roundToInt(),
                                0,
                            )
                        },
                ) {
                    tabStateHolder.SaveableStateProvider(currentTab.name) {
                        when (currentTab) {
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
}
