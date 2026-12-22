package com.hyder.tudu.app

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.hyder.tudu.core.designsystem.AppTheme
import com.hyder.tudu.core.designsystem.FloatingBottomNavBar
import com.hyder.tudu.core.designsystem.LocalGlassBackdropLayer
import com.hyder.tudu.core.designsystem.LocalTuduHaptics
import com.hyder.tudu.core.designsystem.PillAnimationPreset
import com.hyder.tudu.core.designsystem.TuduChip
import com.hyder.tudu.core.designsystem.TuduChipFlowRow
import com.hyder.tudu.core.designsystem.TuduChipStyle
import com.hyder.tudu.core.designsystem.TuduFloatingDialogModal
import com.hyder.tudu.core.designsystem.TuduFloatingSheetModal
import com.hyder.tudu.core.designsystem.TuduHapticFeedback
import com.hyder.tudu.core.designsystem.TuduPill
import com.hyder.tudu.core.designsystem.TuduPillSize
import com.hyder.tudu.core.designsystem.TuduPillVariant
import com.hyder.tudu.core.designsystem.TuduPullToRefreshBox
import com.hyder.tudu.core.designsystem.TuduTab
import com.hyder.tudu.core.designsystem.TuduTagChip
import com.hyder.tudu.core.designsystem.TuduTheme
import com.hyder.tudu.core.designsystem.liquidGlassSurface
import com.hyder.tudu.core.designsystem.rememberDockScrollCollapseState
import com.hyder.tudu.core.designsystem.resolveIsDarkTheme
import com.hyder.tudu.core.designsystem.tabular
import com.hyder.tudu.data.CORE_SPEND_CATEGORIES
import com.hyder.tudu.feature.focus.BlockEndDecisionSheet
import com.hyder.tudu.feature.focus.FocusScreen
import com.hyder.tudu.feature.menu.MenuAccountScreen
import com.hyder.tudu.feature.menu.MenuPreferencesScreen
import com.hyder.tudu.feature.menu.MenuProfileScreen
import com.hyder.tudu.feature.menu.MenuRoute
import com.hyder.tudu.feature.menu.MenuScreen
import com.hyder.tudu.feature.menu.MenuSelfHostedSetupScreen
import com.hyder.tudu.feature.menu.MenuServerControlsScreen
import com.hyder.tudu.feature.menu.MenuSettingsScreen
import com.hyder.tudu.feature.menu.MenuUpdatesScreen
import com.hyder.tudu.feature.settings.RawNotificationLogSheet
import com.hyder.tudu.feature.spend.BudgetCustomizationSheet
import com.hyder.tudu.feature.spend.MonthEndSettlementSheet
import com.hyder.tudu.feature.spend.PendingInboxSheet
import com.hyder.tudu.feature.spend.SpendComposerCard
import com.hyder.tudu.feature.spend.SpendComposerDraft
import com.hyder.tudu.feature.spend.SpendComposerExcludeFooterButton
import com.hyder.tudu.feature.spend.SpendLedgerScreen
import com.hyder.tudu.feature.spend.SpendPendingScreen
import com.hyder.tudu.feature.spend.SpendSettingsScreen
import com.hyder.tudu.feature.spend.SpendStatsScreen
import com.hyder.tudu.feature.spend.SpendSubTab
import com.hyder.tudu.feature.spend.SpendTopBar
import com.hyder.tudu.feature.spend.TransactionArchiveSheet
import com.hyder.tudu.feature.spend.TransactionDetailSheet
import com.hyder.tudu.feature.tasks.TaskArchiveSheet
import com.hyder.tudu.feature.tasks.TaskComposerCard
import com.hyder.tudu.feature.tasks.TaskComposerDueDateFooterButton
import com.hyder.tudu.feature.tasks.TaskTapOutcome
import com.hyder.tudu.feature.tasks.TasksScreen
import com.hyder.tudu.shared.AppHaptics
import com.hyder.tudu.shared.AppUpdateBridge
import com.hyder.tudu.shared.BlockEndAction
import com.hyder.tudu.shared.HapticCue
import com.hyder.tudu.shared.NoOpAppUpdateBridge
import com.hyder.tudu.shared.TaskPriority
import com.hyder.tudu.tactile.compose.glass.GlassClarity
import com.hyder.tudu.tactile.compose.glass.GlassRenderTier
import com.hyder.tudu.tactile.compose.glass.LocalLiquidGlassBackdropState
import com.hyder.tudu.tactile.compose.glass.createPlatformBlurRenderEffect
import com.hyder.tudu.tactile.compose.glass.liquidGlassBackdrop
import com.hyder.tudu.tactile.compose.glass.rememberLiquidGlassBackdropState
import com.hyder.tudu.tactile.compose.glass.resolveAdaptiveGlassBlurRadiusPx
import com.hyder.tudu.tactile.compose.motion.LocalTuduAnimationEngine
import com.hyder.tudu.tactile.compose.motion.toComposeSpec
import com.hyder.tudu.tactile.compose.overlay.LocalTuduModalOverlayHost
import com.hyder.tudu.tactile.compose.overlay.TuduModalOverlayHost
import com.hyder.tudu.tactile.compose.overlay.rememberTuduModalOverlayController
import com.hyder.tudu.tactile.haptics.NoOpTactileHapticsEngine
import com.hyder.tudu.tactile.haptics.TactileHapticsEngine
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

private class CachedBackdropBlurHolder(
    private val edgeTreatmentClamp: Boolean,
) {
    private var lastRadiusPx: Float = -1f
    private var cachedEffect: RenderEffect? = null

    fun get(radiusPx: Float): RenderEffect? {
        if (radiusPx <= 0.5f) {
            if (lastRadiusPx != 0f) {
                lastRadiusPx = 0f
                cachedEffect = null
            }
            return null
        }
        if (cachedEffect != null && abs(lastRadiusPx - radiusPx) < 0.5f) {
            return cachedEffect
        }
        lastRadiusPx = radiusPx
        cachedEffect = createPlatformBlurRenderEffect(
            blurRadiusPx = radiusPx,
            edgeTreatmentClamp = edgeTreatmentClamp,
        )
        return cachedEffect
    }
}

private enum class ActiveComposer {
    NONE,
    TASK,
    SPEND,
}

@Composable
fun TuduApp(
    controller: TuduAppController,
    haptics: AppHaptics? = controller.dependencies.haptics,
    supportsGlassBlur: Boolean = true,
    onResolvedDarkThemeChanged: (Boolean) -> Unit = {},
    tactileHaptics: TactileHapticsEngine = NoOpTactileHapticsEngine,
    @Suppress("UNUSED_PARAMETER") appUpdateBridge: AppUpdateBridge = NoOpAppUpdateBridge,
    resolveGlassRenderTier: @Composable (GlassClarity, Boolean) -> GlassRenderTier = { clarity, reduced ->
        if (reduced || clarity == GlassClarity.SOLID) {
            GlassRenderTier.STATIC_MATTE
        } else if (supportsGlassBlur) {
            GlassRenderTier.HIGH
        } else {
            GlassRenderTier.STATIC_MATTE
        }
    },
) {
    val tasksViewModel = controller.tasksViewModel
    val focusViewModel = controller.focusViewModel
    val spendViewModel = controller.spendViewModel
    val menuViewModel = controller.menuViewModel

    val tasksState by tasksViewModel.uiState.collectAsState()
    val focusState by focusViewModel.uiState.collectAsState()
    val spendState by spendViewModel.uiState.collectAsState()
    val menuState by menuViewModel.uiState.collectAsState()
    val sharedDropdownState by controller.sharedDropdownState.collectAsState()

    var selectedTab by remember { mutableStateOf(TuduTab.TASKS) }
    var activeComposer by remember { mutableStateOf(ActiveComposer.NONE) }
    var spendDraft by remember { mutableStateOf(SpendComposerDraft()) }

    val scrollCollapse = rememberDockScrollCollapseState()

    val systemDark = isSystemInDarkTheme()
    val resolvedDark = resolveIsDarkTheme(
        polarity = menuState.polarity,
        systemDark = systemDark,
    )
    var lastReportedDark by remember { mutableStateOf<Boolean?>(null) }
    SideEffect {
        if (lastReportedDark != resolvedDark) {
            lastReportedDark = resolvedDark
            onResolvedDarkThemeChanged(resolvedDark)
        }
    }

    val effectiveHaptics = if (menuState.hapticsAndChimes) haptics else null
    val effectiveTactileHaptics = if (menuState.hapticsAndChimes) tactileHaptics else NoOpTactileHapticsEngine
    val resolvedTier = resolveGlassRenderTier(menuState.glassClarity, menuState.reducedTransparency)

    val tuduHaptics = remember(effectiveHaptics) {
        object : TuduHapticFeedback {
            override fun lightTick() {
                effectiveHaptics?.perform(HapticCue.SEGMENT_TICK)
            }

            override fun crispClick() {
                effectiveHaptics?.perform(HapticCue.CONFIRM)
            }
        }
    }

    fun openNewTaskComposer() {
        tasksViewModel.openNewTaskComposer()
        activeComposer = ActiveComposer.TASK
    }

    fun openNewSpendComposer() {
        spendDraft = SpendComposerDraft(currencyCode = spendState.primaryCurrency.code)
        activeComposer = ActiveComposer.SPEND
    }

    fun submitActiveComposer() {
        when (activeComposer) {
            ActiveComposer.TASK -> {
                if (!tasksState.composerState.canSubmit) return
                effectiveHaptics?.perform(HapticCue.CONFIRM)
                tasksViewModel.saveComposerDraft { savedTask, scheduleIntoFocus ->
                    if (scheduleIntoFocus) {
                        focusViewModel.queueTask(savedTask)
                    }
                }
                controller.resetComposerSelections()
                activeComposer = ActiveComposer.NONE
            }

            ActiveComposer.SPEND -> {
                val minor = spendDraft.parsedMinor ?: return
                if (minor <= 0L) return
                val category = sharedDropdownState.spendCategory ?: "Other"
                val merchant = spendDraft.merchantInput.trim().ifEmpty { category }
                val selectedCardLast4 = menuState.paymentInstruments
                    .firstOrNull { it.id == spendDraft.paymentInstrumentId }
                    ?.last4
                val resolvedSource = when (spendDraft.accountLabel.trim().uppercase()) {
                    "CIBC" -> "CIBC"
                    "GOOGLE WALLET", "WALLET" -> "WALLET"
                    "CASH" -> "CASH"
                    else -> spendDraft.accountLabel.trim().ifEmpty { "MANUAL" }
                }
                effectiveHaptics?.perform(HapticCue.CONFIRM)
                spendViewModel.logQuickExpense(
                    merchantName = merchant,
                    amountMinor = minor,
                    category = category,
                    notes = spendDraft.notesInput.trim().takeIf { it.isNotEmpty() },
                    isExcludedLarge = spendDraft.excludeFromBudget,
                    currencyCode = spendDraft.currencyCode,
                    cardLast4 = selectedCardLast4,
                    source = resolvedSource,
                )
                spendDraft = SpendComposerDraft(currencyCode = spendState.primaryCurrency.code)
                controller.resetComposerSelections()
                activeComposer = ActiveComposer.NONE
            }

            ActiveComposer.NONE -> Unit
        }
    }

    // Auto-dismiss quiet status banners cleanly across all 4 tabs
    val activeBanner = tasksState.statusBanner
        ?: focusState.infoBanner
        ?: spendState.statusBanner
        ?: menuState.statusBanner
    LaunchedEffect(activeBanner) {
        if (activeBanner != null) {
            delay(2800L)
            tasksViewModel.dismissStatusBanner()
            focusViewModel.dismissInfoBanner()
            spendViewModel.dismissStatusBanner()
            menuViewModel.dismissStatusBanner()
        }
    }

    TuduTheme(
        polarity = menuState.polarity,
        highContrast = menuState.highContrast,
        reducedMotion = menuState.reducedMotion,
        reducedTransparency = menuState.reducedTransparency,
        supportsGlassBlur = supportsGlassBlur,
        glassClarity = menuState.glassClarity,
        glassRenderTier = resolvedTier,
        tactileHaptics = effectiveTactileHaptics,
    ) {
        val backdropState = rememberLiquidGlassBackdropState()
        val modalOverlayController = rememberTuduModalOverlayController()

        CompositionLocalProvider(
            LocalTuduHaptics provides tuduHaptics,
            LocalLiquidGlassBackdropState provides backdropState,
            LocalTuduModalOverlayHost provides modalOverlayController,
            LocalGlassBackdropLayer provides backdropState.layer,
        ) {
            val colors = AppTheme.colors
            val motion = AppTheme.motion
            val animationEngine = LocalTuduAnimationEngine.current
            val isComposerOpen = activeComposer != ActiveComposer.NONE
            val isOnMenuSubpage = selectedTab == TuduTab.MENU && menuState.currentRoute != MenuRoute.ROOT
            val isSubpageOpen = isOnMenuSubpage || spendState.isSpendSettingsOpen
            val hasBlockingOverlay = isComposerOpen || modalOverlayController.hasDimmedOverlay
            val currentHasBlockingOverlay by rememberUpdatedState(hasBlockingOverlay)
            val backdropScrollNotifier = remember(backdropState) {
                object : NestedScrollConnection {
                    override fun onPostScroll(
                        consumed: Offset,
                        available: Offset,
                        source: NestedScrollSource,
                    ): Offset {
                        if (consumed != Offset.Zero && !currentHasBlockingOverlay) {
                            backdropState.notifyContentChanged()
                        }
                        return Offset.Zero
                    }
                }
            }

            val pagerState = rememberPagerState(
                initialPage = selectedTab.ordinal,
                pageCount = { TuduTab.entries.size },
            )
            LaunchedEffect(selectedTab) {
                if (pagerState.currentPage != selectedTab.ordinal) {
                    pagerState.animateScrollToPage(selectedTab.ordinal)
                }
            }
            LaunchedEffect(pagerState.settledPage) {
                val settledTab = TuduTab.entries[pagerState.settledPage]
                if (selectedTab != settledTab) {
                    selectedTab = settledTab
                    scrollCollapse.expand()
                }
            }
            LaunchedEffect(pagerState, backdropState) {
                snapshotFlow { pagerState.currentPage + pagerState.currentPageOffsetFraction }
                    .collect { backdropState.notifyContentChanged() }
            }
            LaunchedEffect(spendState.isSpendSettingsOpen, spendState.tabMode, menuState.currentRoute, backdropState) {
                backdropState.notifyContentChanged()
            }

            val modalBlurTarget = AppTheme.spacing.modalBackdropBlurRadius
            val backdropBlurRadiusState = animateDpAsState(
                targetValue = if (hasBlockingOverlay && supportsGlassBlur && !menuState.reducedTransparency) {
                    modalBlurTarget
                } else {
                    0.dp
                },
                animationSpec = animationEngine.popups.scrimAlphaSpring.toComposeSpec(menuState.reducedMotion),
                label = "backdropBlurRadius",
            )
            val dockBlurRadiusState = animateDpAsState(
                targetValue = if (modalOverlayController.hasDimmedOverlay && supportsGlassBlur && !menuState.reducedTransparency) {
                    modalBlurTarget
                } else {
                    0.dp
                },
                animationSpec = animationEngine.popups.scrimAlphaSpring.toComposeSpec(menuState.reducedMotion),
                label = "dockBlurRadius",
            )
            val viewportBlurCache = remember { CachedBackdropBlurHolder(edgeTreatmentClamp = true) }
            val dockBlurCache = remember { CachedBackdropBlurHolder(edgeTreatmentClamp = false) }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colors.bgCanvas)
                    .nestedScroll(backdropScrollNotifier)
                    .nestedScroll(scrollCollapse.nestedScrollConnection),
            ) {
            // Active Tab Viewport & Full-Screen Subpages:
            // Draw-phase RenderEffect blur wraps OUTSIDE liquidGlassBackdrop so opening/closing
            // popups never recomposes TuduApp and never double-blurs inside the recorded backdrop layer,
            // while keeping live timers and modal-triggered list updates continuously refreshed.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val blurPx = resolveAdaptiveGlassBlurRadiusPx(
                            requestedBlurDp = backdropBlurRadiusState.value.value,
                            density = density,
                            tier = resolvedTier,
                        )
                        renderEffect = viewportBlurCache.get(blurPx)
                    }
                    .liquidGlassBackdrop(
                        state = backdropState,
                        canvasColor = colors.bgCanvas,
                    ),
            ) {
            TuduPullToRefreshBox(
                isRefreshing = menuState.syncInProgress,
                onRefresh = { menuViewModel.syncNow() },
                enabled = !hasBlockingOverlay && !isSubpageOpen,
                modifier = Modifier.fillMaxSize(),
            ) {
            HorizontalPager(
                state = pagerState,
                userScrollEnabled = !hasBlockingOverlay && !isSubpageOpen,
                modifier = Modifier.fillMaxSize(),
            ) { page ->
            when (TuduTab.entries[page]) {
                TuduTab.TASKS -> TasksScreen(
                    state = tasksState,
                    activeFocusTaskId = focusState.activeBlock?.taskId,
                    haptics = effectiveHaptics,
                    onToggleFilterMenu = { tasksViewModel.toggleFilterMenu() },
                    onCloseFilterMenu = { tasksViewModel.closeFilterMenu() },
                    onSelectPriorityFilter = { tasksViewModel.setPriorityFilter(it) },
                    onSelectTagFilter = { tasksViewModel.setTagFilter(it) },
                    onToggleShowCompleted = { tasksViewModel.toggleShowCompleted() },
                    onClearFilters = { tasksViewModel.clearFilters() },
                    onTaskRowClick = { task ->
                        val outcome = tasksViewModel.onTaskTapped(task)
                        if (outcome == TaskTapOutcome.OPEN_EDIT) {
                            activeComposer = ActiveComposer.TASK
                        }
                    },
                    onToggleCompleteTask = { tasksViewModel.toggleTaskCompleted(it) },
                    onToggleSubtask = { taskId, subId -> tasksViewModel.toggleSubtask(taskId, subId) },
                    onToggleYesterdayArchive = { tasksViewModel.toggleYesterdayArchiveExpanded() },
                    onOpenFullArchive = { tasksViewModel.openArchiveSheet() },
                    onQuickAddClick = { openNewTaskComposer() },
                )

                TuduTab.FOCUS -> FocusScreen(
                    state = focusState,
                    openTasksFromTab1 = tasksState.allOpenTasks,
                    haptics = effectiveHaptics,
                    sharedDropdownState = sharedDropdownState,
                    onSelectSharedDuration = { controller.setSharedDurationMinutes(it) },
                    onOpenSettings = {
                        effectiveHaptics?.perform(HapticCue.CONFIRM)
                        selectedTab = TuduTab.MENU
                        menuViewModel.openRoute(MenuRoute.PREFERENCES)
                    },
                    onToggleMode = { focusViewModel.toggleScheduleMode() },
                    onOpenWindowEditor = { focusViewModel.setShowWindowEditor(true) },
                    onCloseWindowEditor = { focusViewModel.setShowWindowEditor(false) },
                    onSaveWindow = { s, e, b -> focusViewModel.updateWorkWindow(s, e, b) },
                    onStartSession = { focusViewModel.startSessionOrNextBlock() },
                    onTogglePauseResume = { focusViewModel.togglePauseResume() },
                    onDoneEarly = { focusViewModel.completeActiveBlockEarly() },
                    onCompleteOvertimeBlock = {
                        focusViewModel.applyBlockEndAction(BlockEndAction.CompleteAndAdvance(skipNextBreak = false))
                    },
                    onExtend5m = { focusViewModel.extendActiveBlockBy(5) },
                    onResolveOverflow = { focusViewModel.resolveOverflow(it) },
                    onResolveLateStart = { focusViewModel.resolveLateStart(it) },
                    onResolveLongPause = { focusViewModel.resolveLongPause(it) },
                    onResolveEarlyCompletion = { focusViewModel.resolveEarlyCompletion(it) },
                    onEditBreak = { focusViewModel.setEditingBreakBlock(it) },
                    onOverrideBreak = { id, override -> focusViewModel.overrideBreak(id, override) },
                    onOpenBreakStepper = { focusViewModel.openBreakStepper(it) },
                    onCloseBreakStepper = { focusViewModel.closeBreakStepper() },
                    onSetBreakOverride = { slot, mins -> focusViewModel.setBreakOverride(slot, mins) },
                    onClearBreakOverride = { focusViewModel.clearBreakOverride(it) },
                    onEditWorkBlock = { focusViewModel.setEditingWorkBlock(it) },
                    onResizeWorkBlock = { id, mins -> focusViewModel.resizeRemainingBlock(id, mins) },
                    onMoveWorkBlock = { id, delta -> focusViewModel.moveUpcomingWorkBlock(id, delta) },
                    onOpenPullTasks = { focusViewModel.setShowPullTasksSheet(true) },
                    onClosePullTasks = { focusViewModel.setShowPullTasksSheet(false) },
                    onPullTask = { focusViewModel.queueTask(it) },
                    onPullAllPinned = { focusViewModel.pullTasksIntoSchedule(it) },
                    onConfirmCompleteLinkedTask = {
                        focusViewModel.confirmCompleteLinkedTask { taskId ->
                            tasksViewModel.completeTaskFromExternal(taskId)
                        }
                    },
                    onDismissLinkedTaskOffer = { focusViewModel.dismissLinkedTaskCompletionOffer() },
                    onOpenDailySummary = { focusViewModel.openDailySummary() },
                    onDismissDailySummary = { focusViewModel.dismissDailySummary() },
                )

                TuduTab.SPEND -> {
                    when (spendState.tabMode) {
                        SpendSubTab.LEDGER -> SpendLedgerScreen(
                            state = spendState,
                            haptics = effectiveHaptics,
                            onSelectTabMode = { mode ->
                                spendViewModel.setTabMode(mode)
                                if (mode != SpendSubTab.LEDGER && activeComposer == ActiveComposer.SPEND) {
                                    activeComposer = ActiveComposer.NONE
                                }
                            },
                            onSelectHorizon = { spendViewModel.setHorizon(it) },
                            onShiftMonth = { spendViewModel.shiftMonth(it) },
                            onOpenSettings = {
                                effectiveHaptics?.perform(HapticCue.CONFIRM)
                                spendViewModel.openSpendSettings()
                            },
                            onOpenBudgetSheet = { spendViewModel.openBudgetSheet() },
                            onRaiseBudgetToRecommended = { spendViewModel.raiseBudgetToRecommended() },
                            onLockBudgetForMonth = { spendViewModel.lockBudgetForMonth() },
                            onDismissOverrunPrompt = { spendViewModel.dismissOverrunPrompt() },
                            onOpenSettlementSheet = { spendViewModel.openSettlementSheet() },
                            onClearCategoryFilter = { spendViewModel.filterLedgerByCategory(null) },
                            onTransactionClick = { spendViewModel.openTransactionDetail(it) },
                            onToggleExcludedDrawer = { spendViewModel.toggleExcludedDrawer() },
                            onRestoreExcludedTransaction = {
                                spendViewModel.toggleExcludeTransaction(it.idBytes, false)
                            },
                            onOpenArchive = { spendViewModel.openArchiveSheet() },
                            onQuickLogClick = {
                                effectiveHaptics?.perform(HapticCue.GESTURE_THRESHOLD)
                                openNewSpendComposer()
                            },
                        )

                        SpendSubTab.PENDING -> SpendPendingScreen(
                            state = spendState,
                            haptics = effectiveHaptics,
                            onSelectTabMode = { spendViewModel.setTabMode(it) },
                            onShiftMonth = { spendViewModel.shiftMonth(it) },
                            onOpenSettings = {
                                effectiveHaptics?.perform(HapticCue.CONFIRM)
                                spendViewModel.openSpendSettings()
                            },
                            onApproveAll = { spendViewModel.approveAllPending() },
                            onRefresh = { spendViewModel.refreshInbox() },
                            onMergePair = { spendViewModel.mergeReviewPair(it) },
                            onKeepBothPair = { spendViewModel.keepBothReviewPair(it) },
                            onDismissPair = { spendViewModel.dismissReviewPair(it) },
                            onApproveItem = { idBytes, category, isExcludedLarge, saveRule ->
                                spendViewModel.approvePendingItem(idBytes, category, isExcludedLarge, saveRule)
                            },
                            onDismissItem = { idBytes -> spendViewModel.dismissPendingItem(idBytes) },
                        )

                        SpendSubTab.STATS -> Column(modifier = Modifier.fillMaxSize()) {
                            SpendTopBar(
                                tabMode = spendState.tabMode,
                                selectedMonthKey = spendState.selectedMonthKey,
                                pendingCount = spendState.pendingCount,
                                haptics = effectiveHaptics,
                                onSelectTabMode = { spendViewModel.setTabMode(it) },
                                onShiftMonth = { spendViewModel.shiftMonth(it) },
                                onOpenSettings = {
                                    effectiveHaptics?.perform(HapticCue.CONFIRM)
                                    spendViewModel.openSpendSettings()
                                },
                            )
                            SpendStatsScreen(
                                stats = spendState.statsResult,
                                monthKey = spendState.selectedMonthKey,
                                bankedSavingsYtdMinor = spendState.bankedSavingsYtdMinor,
                                includeExcluded = spendState.statsIncludeExcluded,
                                showLastMonthCurve = spendState.statsShowLastMonth,
                                showAllCategories = spendState.statsShowAllCategories,
                                isLoading = spendState.statsLoading,
                                currency = spendState.primaryCurrency,
                                showVirtualRoundUp = spendState.spendSettings.roundUpSpareChange,
                                virtualRoundUpMinor = spendState.virtualRoundUpMinor,
                                lastMonthCumulativeMinor = spendState.lastMonthCumulativeMinor,
                                onToggleIncludeExcluded = { spendViewModel.setStatsIncludeExcluded(it) },
                                onToggleShowLastMonth = { spendViewModel.toggleStatsLastMonth() },
                                onToggleShowAllCategories = { spendViewModel.toggleStatsShowAllCategories() },
                                onCategoryClick = { spendViewModel.filterLedgerByCategory(it) },
                                onMerchantClick = { spendViewModel.openStatsMerchantRuleEditor(it) },
                                onSettleMonthClick = if (spendState.showMonthEndSettlementPrompt && spendState.previousMonthKey != null) {
                                    { spendViewModel.openSettlementSheet() }
                                } else {
                                    null
                                },
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                            )
                        }
                    }
                }

                TuduTab.MENU -> AnimatedContent(
                    targetState = menuState.currentRoute,
                    transitionSpec = {
                        val pagesMotion = animationEngine.pages
                        val slideSpec = pagesMotion.navLensSpring.toComposeSpec<IntOffset>(menuState.reducedMotion)
                        val fadeSpec = pagesMotion.contentFadeSpring.toComposeSpec<Float>(menuState.reducedMotion)
                        val enteringSubpage = initialState == MenuRoute.ROOT && targetState != MenuRoute.ROOT
                        val returningToRoot = targetState == MenuRoute.ROOT && initialState != MenuRoute.ROOT
                        when {
                            enteringSubpage -> {
                                (slideInHorizontally(animationSpec = slideSpec) { width -> width / 3 } + fadeIn(animationSpec = fadeSpec)) togetherWith
                                    (slideOutHorizontally(animationSpec = slideSpec) { width -> -width / 4 } + fadeOut(animationSpec = fadeSpec))
                            }
                            returningToRoot -> {
                                (slideInHorizontally(animationSpec = slideSpec) { width -> -width / 4 } + fadeIn(animationSpec = fadeSpec)) togetherWith
                                    (slideOutHorizontally(animationSpec = slideSpec) { width -> width / 3 } + fadeOut(animationSpec = fadeSpec))
                            }
                            else -> {
                                fadeIn(animationSpec = fadeSpec) togetherWith fadeOut(animationSpec = fadeSpec)
                            }
                        }
                    },
                    label = "menuRouteTransition",
                ) { route ->
                    when (route) {
                        MenuRoute.ROOT -> MenuScreen(
                            state = menuState,
                            onOpenRoute = { menuViewModel.openRoute(it) },
                            onTriggerServerBackup = { menuViewModel.triggerServerBackup() },
                        )
                        MenuRoute.PROFILE -> MenuProfileScreen(
                            state = menuState,
                            onSaveProfile = { name, handle, role ->
                                menuViewModel.saveProfile(name, handle, role)
                            },
                            onPickAvatar = { menuViewModel.pickAvatar() },
                            onBack = { menuViewModel.navigateBack() },
                        )
                        MenuRoute.ACCOUNT -> MenuAccountScreen(
                            state = menuState,
                            onTriggerServerBackup = { menuViewModel.triggerServerBackup() },
                            onExportWorkspaceJson = { menuViewModel.exportWorkspaceSnapshotJson() },
                            onImportWorkspaceJson = { menuViewModel.importWorkspaceSnapshotJson() },
                            onClearCache = { menuViewModel.clearCache() },
                            onClearCompletedAndArchive = { syncTombstones ->
                                menuViewModel.clearCompletedAndArchive(syncTombstones)
                            },
                            onResetLocalWorkspace = { menuViewModel.resetLocalWorkspaceAndProfile() },
                            onRefreshDbSize = { menuViewModel.refreshLocalDbSize() },
                            onBack = { menuViewModel.navigateBack() },
                        )
                        MenuRoute.SELF_HOSTED_SETUP -> MenuSelfHostedSetupScreen(
                            state = menuState,
                            onServerUrlChange = { menuViewModel.onServerBaseUrlInput(it) },
                            onApiTokenChange = { menuViewModel.onApiTokenInput(it) },
                            onSaveCredentials = { menuViewModel.saveServerCredentials() },
                            onClearToken = { menuViewModel.clearStoredToken() },
                            onTestConnection = { menuViewModel.testConnectionHealth() },
                            onSyncNow = { menuViewModel.syncNow() },
                            onForceBootstrapResync = { menuViewModel.forceBootstrapResync() },
                            onBack = { menuViewModel.navigateBack() },
                        )
                        MenuRoute.SERVER_CONTROLS -> MenuServerControlsScreen(
                            state = menuState,
                            onRefresh = { menuViewModel.refreshServerHealth() },
                            onRefreshServerHealth = { silent -> menuViewModel.refreshServerHealth(silent = silent) },
                            onSetRefreshIntervalSeconds = { menuViewModel.setServerRefreshIntervalSeconds(it) },
                            onSetFanSpeed = { menuViewModel.setServerFanSpeed(it) },
                            onControlService = { unit, action -> menuViewModel.controlServerService(unit, action) },
                            onTriggerServerBackup = { menuViewModel.triggerServerBackup() },
                            onRestartTudu = { menuViewModel.restartTuduServer(it) },
                            onRebootServer = { menuViewModel.rebootHostServer(it) },
                            onShutdownServer = { menuViewModel.shutdownHostServer(it) },
                            onBack = { menuViewModel.navigateBack() },
                        )
                        MenuRoute.PREFERENCES -> MenuPreferencesScreen(
                            state = menuState,
                            onSelectReminderPreset = { menuViewModel.setDefaultReminderPreset(it) },
                            onToggleAutoOrderByPriority = { menuViewModel.setAutoOrderByPriority(it) },
                            onToggleArchiveYesterday = { menuViewModel.setArchiveYesterdayAtMidnight(it) },
                            onSelectCutoffHour = { menuViewModel.setLogicalDayCutoffHour(it) },
                            onAddBaseTag = { menuViewModel.addBaseTag(it) },
                            onRemoveBaseTag = { menuViewModel.removeBaseTag(it) },
                            onSelectScheduleMode = { menuViewModel.setDefaultSegmentationMode(it) },
                            onSelectWorkBlockMinutes = { menuViewModel.setDefaultWorkBlockMinutes(it) },
                            onSelectBreakIntervalMinutes = { menuViewModel.setDefaultBreakIntervalMinutes(it) },
                            onSelectLateStartGraceMinutes = { menuViewModel.setLateStartThreshold(it) },
                            onSelectLateStartDefaultAction = { menuViewModel.setLateStartDefaultAction(it) },
                            onBack = { menuViewModel.navigateBack() },
                        )
                        MenuRoute.SETTINGS -> MenuSettingsScreen(
                            state = menuState,
                            onSelectMenuStyle = { menuViewModel.setMenuStyle(it) },
                            onSelectPolarity = { menuViewModel.setPolarity(it) },
                            onSetGlassClarity = { menuViewModel.setGlassClarity(it) },
                            onToggleHighContrast = { menuViewModel.setHighContrast(it) },
                            onToggleReducedMotion = { menuViewModel.setReducedMotion(it) },
                            onToggleReducedTransparency = { menuViewModel.setReducedTransparency(it) },
                            onToggleHapticsAndChimes = { menuViewModel.setHapticsAndChimes(it) },
                            onToggleDockBadgeCounts = { menuViewModel.setDockBadgeCounts(it) },
                            onRefreshPermissions = { menuViewModel.refreshPermissions() },
                            onOpenNotificationAccess = { menuViewModel.openNotificationAccessSettings() },
                            onOpenExactAlarms = { menuViewModel.openExactAlarmSettings() },
                            onRequestNotifications = { menuViewModel.requestNotificationsPermission() },
                            onOpenBatteryOptimization = { menuViewModel.openBatteryOptimizationSettings() },
                            onCheckForUpdates = { menuViewModel.checkForUpdates(manual = true) },
                            onInstallUpdate = { menuViewModel.installAvailableUpdate(appUpdateBridge) },
                            onBack = { menuViewModel.navigateBack() },
                        )
                        MenuRoute.UPDATES -> MenuUpdatesScreen(
                            state = menuState,
                            onCheckForUpdates = { menuViewModel.checkForUpdates(manual = true) },
                            onInstallUpdate = { menuViewModel.installAvailableUpdate(appUpdateBridge) },
                            onBack = { menuViewModel.navigateBack() },
                        )
                    }
                }
            }
            }
            }

            // Dedicated Full-Screen Spend Settings Route (inside liquidGlassBackdrop so overlays blur Spend Settings live)
            val spendSettingsSlideSpec = animationEngine.pages.navLensSpring.toComposeSpec<IntOffset>(menuState.reducedMotion)
            val spendSettingsFadeSpec = animationEngine.pages.contentFadeSpring.toComposeSpec<Float>(menuState.reducedMotion)
            AnimatedVisibility(
                visible = spendState.isSpendSettingsOpen,
                enter = slideInHorizontally(animationSpec = spendSettingsSlideSpec) { width -> width / 3 } +
                    fadeIn(animationSpec = spendSettingsFadeSpec),
                exit = slideOutHorizontally(animationSpec = spendSettingsSlideSpec) { width -> width / 3 } +
                    fadeOut(animationSpec = spendSettingsFadeSpec),
                modifier = Modifier.fillMaxSize(),
            ) {
                SpendSettingsScreen(
                    config = spendState.spendSettings,
                    currentMonthlyBudgetMinor = spendState.monthlyBudgetMinor,
                    merchantRules = spendState.merchantRules,
                    paymentInstruments = menuState.paymentInstruments,
                    ignoreKeywords = menuState.ignoreKeywords,
                    csvImportInProgress = menuState.csvImportInProgress,
                    csvImportStatus = menuState.csvImportStatus,
                    onUpdateConfig = { transform ->
                        spendViewModel.updateSpendSettings(transform)
                    },
                    onOpenBudgetCustomization = { spendViewModel.openBudgetSheet() },
                    onImportCibcCsv = { menuViewModel.importCibcCsv() },
                    onOpenRawNotificationLog = { menuViewModel.openRawNotificationLog() },
                    onAddMerchantRule = { merchant, category ->
                        effectiveHaptics?.perform(HapticCue.CONFIRM)
                        spendViewModel.addOrUpdateMerchantRule(merchant, category)
                    },
                    onDeleteMerchantRule = { idBytes ->
                        effectiveHaptics?.perform(HapticCue.SEGMENT_TICK)
                        spendViewModel.deleteMerchantRule(idBytes)
                    },
                    onAddPaymentInstrument = { label, last4, kind ->
                        menuViewModel.addPaymentInstrument(label, last4, kind)
                    },
                    onRemovePaymentInstrument = { menuViewModel.removePaymentInstrument(it) },
                    onAddIgnoreKeyword = { menuViewModel.addIgnoreKeyword(it) },
                    onRemoveIgnoreKeyword = { menuViewModel.removeIgnoreKeyword(it) },
                    onExportCsv = {
                        effectiveHaptics?.perform(HapticCue.CONFIRM)
                        spendViewModel.exportLedgerCsv()
                    },
                    onExportJson = {
                        effectiveHaptics?.perform(HapticCue.CONFIRM)
                        spendViewModel.exportLedgerJson()
                    },
                    onResetLedger = { syncToServer ->
                        effectiveHaptics?.perform(HapticCue.REJECT)
                        spendViewModel.resetRolloverAndLedger(syncToServer)
                    },
                    onBack = { spendViewModel.closeSpendSettings() },
                )
            }
            }

            // Show FloatingActiveTimerMiniBar across Tasks, Spend, and Menu (hidden on Focus where Hero Card is shown)
            val visibleActiveTimerMiniBar = if (selectedTab == TuduTab.FOCUS) null else focusState.activeTimerMiniBar

            // Floating Non-Blocking 4-Second Undo Pill OR Quiet Status Pill above the floating navbar
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(
                        bottom = if (visibleActiveTimerMiniBar != null) 144.dp else 88.dp,
                        start = 16.dp,
                        end = 16.dp,
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val bannerSlideSpec = animationEngine.feedback.bannerSlideSpring.toComposeSpec<IntOffset>(menuState.reducedMotion)
                val bannerEnterFadeSpec = animationEngine.popups.enterFadeSpring.toComposeSpec<Float>(menuState.reducedMotion)
                val bannerExitFadeSpec = animationEngine.popups.exitFadeSpring.toComposeSpec<Float>(menuState.reducedMotion)
                AnimatedVisibility(
                    visible = focusState.undoDecision != null && !focusState.showBlockEndSheet,
                    enter = slideInVertically(animationSpec = bannerSlideSpec) { it / 2 } + fadeIn(animationSpec = bannerEnterFadeSpec),
                    exit = slideOutVertically(animationSpec = bannerSlideSpec) { it / 2 } + fadeOut(animationSpec = bannerExitFadeSpec),
                ) {
                    focusState.undoDecision?.let { undo ->
                        Row(
                            modifier = Modifier
                                .liquidGlassSurface(
                                    shape = AppTheme.shapes.pill,
                                    baseColor = colors.bgSurface2.copy(alpha = 0.90f),
                                    rimColor = colors.borderOutline,
                                    blurRadius = AppTheme.spacing.dockGlassBlurRadius,
                                    cornerRadius = 24.dp,
                                )
                                .padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            BasicText(
                                text = undo.label,
                                style = AppTheme.typography.labelMd.copy(color = colors.textPrimary),
                            )
                            TuduChip(
                                text = "Undo",
                                style = TuduChipStyle.PRIORITY_PIN,
                                onClick = {
                                    effectiveHaptics?.perform(HapticCue.SEGMENT_TICK)
                                    focusViewModel.undoLastDecision()
                                },
                            )
                        }
                    }
                }

                AnimatedVisibility(
                    visible = activeBanner != null && focusState.undoDecision == null,
                    enter = slideInVertically(animationSpec = bannerSlideSpec) { it / 2 } + fadeIn(animationSpec = bannerEnterFadeSpec),
                    exit = slideOutVertically(animationSpec = bannerSlideSpec) { it / 2 } + fadeOut(animationSpec = bannerExitFadeSpec),
                ) {
                    activeBanner?.let { banner ->
                        Box(
                            modifier = Modifier
                                .liquidGlassSurface(
                                    shape = AppTheme.shapes.pill,
                                    baseColor = colors.bgSurface2.copy(alpha = 0.90f),
                                    rimColor = colors.borderOutline,
                                    blurRadius = AppTheme.spacing.dockGlassBlurRadius,
                                    cornerRadius = 24.dp,
                                )
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            BasicText(
                                text = banner,
                                style = AppTheme.typography.labelMd.copy(color = colors.textPrimary),
                            )
                        }
                    }
                }
            }

            // Subtle frosted scrim behind the open composer card (tappable to dismiss)
            val composerScrimFadeSpec = if (motion.reducedMotion) snap() else motion.effectsFast
            AnimatedVisibility(
                visible = isComposerOpen,
                enter = fadeIn(animationSpec = composerScrimFadeSpec),
                exit = fadeOut(animationSpec = composerScrimFadeSpec),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(colors.bgOuter.copy(alpha = if (colors.isDark) 0.36f else 0.24f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { activeComposer = ActiveComposer.NONE },
                        ),
                )
            }

            // Floating Bottom Navigation Bar, Contextual +/X Pill, Active Timer Mini-Bar & Composer Card
            val canSubmitComposer = when (activeComposer) {
                ActiveComposer.TASK -> false // TaskComposerCard renders Add/Save in its top-right header
                ActiveComposer.SPEND -> false // SpendComposerCard renders Add in its top-right header
                ActiveComposer.NONE -> false
            }
            val submitLabel = when (activeComposer) {
                ActiveComposer.TASK -> if (tasksState.composerState.isEditing) "Save" else "Add"
                ActiveComposer.SPEND -> "Add"
                ActiveComposer.NONE -> "Add"
            }
            val composerIsFullHeight = when (activeComposer) {
                ActiveComposer.TASK -> tasksState.composerState.isFullHeight
                ActiveComposer.SPEND -> false
                ActiveComposer.NONE -> false
            }
            val composerFooterAction: (@Composable () -> Unit)? = when {
                activeComposer == ActiveComposer.TASK && !tasksState.composerState.isFullHeight -> {
                    {
                        TaskComposerDueDateFooterButton(
                            expanded = tasksState.composerState.isDueDateReminderExpanded,
                            onClick = { tasksViewModel.toggleDueDateReminderExpanded() },
                        )
                    }
                }
                activeComposer == ActiveComposer.SPEND -> {
                    {
                        SpendComposerExcludeFooterButton(
                            excluded = spendDraft.excludeFromBudget,
                            onClick = {
                                effectiveHaptics?.perform(HapticCue.SEGMENT_TICK)
                                spendDraft = spendDraft.copy(excludeFromBudget = !spendDraft.excludeFromBudget)
                            },
                        )
                    }
                }
                else -> null
            }

            val dockBadgeCountsMap = if (menuState.dockBadgeCounts) {
                val urgentTasksCount = tasksState.allOpenTasks.count { task ->
                    task.priority == TaskPriority.HIGH ||
                        (task.dueLocalDate != null && task.dueLocalDate < tasksState.todayLogicalDate)
                }
                buildMap {
                    if (urgentTasksCount > 0) put(TuduTab.TASKS, urgentTasksCount)
                    if (spendState.pendingCount > 0) put(TuduTab.SPEND, spendState.pendingCount)
                }
            } else {
                emptyMap()
            }

            val dockMotion = animationEngine.dockComposer
            val dockEnterSlideSpec = dockMotion.expandSpring.toComposeSpec<IntOffset>(menuState.reducedMotion)
            val dockExitSlideSpec = dockMotion.collapseSpring.toComposeSpec<IntOffset>(menuState.reducedMotion)
            val dockFadeSpec = dockMotion.fadeSpring.toComposeSpec<Float>(menuState.reducedMotion)
            val showFloatingDock = !(isSubpageOpen && !isComposerOpen)
            AnimatedVisibility(
                visible = showFloatingDock,
                enter = slideInVertically(animationSpec = dockEnterSlideSpec) { it } + fadeIn(animationSpec = dockFadeSpec),
                exit = slideOutVertically(animationSpec = dockExitSlideSpec) { it } + fadeOut(animationSpec = dockFadeSpec),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .graphicsLayer {
                        val blurPx = resolveAdaptiveGlassBlurRadiusPx(
                            requestedBlurDp = dockBlurRadiusState.value.value,
                            density = density,
                            tier = resolvedTier,
                        )
                        renderEffect = dockBlurCache.get(blurPx)
                    },
            ) {
                FloatingBottomNavBar(
                        selectedTab = selectedTab,
                        onSelectTab = { tab ->
                            selectedTab = tab
                            scrollCollapse.expand()
                            activeComposer = ActiveComposer.NONE
                        },
                        isComposerOpen = isComposerOpen,
                        showPrimaryAddAction = selectedTab == TuduTab.TASKS || selectedTab == TuduTab.SPEND,
                        badgeCounts = dockBadgeCountsMap,
                        canSubmitComposer = canSubmitComposer,
                        submitLabel = submitLabel,
                        composerIsFullHeight = composerIsFullHeight,
                        composerFooterAction = composerFooterAction,
                        onPrimaryActionClick = {
                            when (selectedTab) {
                                TuduTab.TASKS -> openNewTaskComposer()
                                TuduTab.SPEND -> openNewSpendComposer()
                                TuduTab.FOCUS, TuduTab.MENU -> Unit
                            }
                        },
                        onSubmitComposer = ::submitActiveComposer,
                        onCloseComposer = {
                            activeComposer = ActiveComposer.NONE
                        },
                        activeTimer = visibleActiveTimerMiniBar,
                        onToggleTimerPause = {
                            val wasPaused = focusState.activeTimerMiniBar?.isPaused == true
                            effectiveHaptics?.perform(if (wasPaused) HapticCue.TOGGLE_ON else HapticCue.TOGGLE_OFF)
                            focusViewModel.togglePauseResume()
                        },
                        onActiveTimerClick = {
                            activeComposer = ActiveComposer.NONE
                            selectedTab = TuduTab.FOCUS
                        },
                        pagerProgress = {
                            (pagerState.currentPage + pagerState.currentPageOffsetFraction)
                                .coerceIn(0f, (TuduTab.entries.size - 1).toFloat())
                        },
                        composerContent = when (activeComposer) {
                            ActiveComposer.TASK -> {
                                {
                                    TaskComposerCard(
                                        state = tasksState.composerState,
                                        availableTags = tasksState.availableTags,
                                        onUpdateState = { tasksViewModel.updateComposerState(it) },
                                        onToggleAdvancedMode = { tasksViewModel.toggleComposerAdvancedMode() },
                                        onSelectFocusDurationPreset = { tasksViewModel.selectFocusDurationPreset(it) },
                                        onUpdateFocusDurationCustom = { v, u -> tasksViewModel.updateFocusDurationCustom(v, u) },
                                        onAddSubtask = { tasksViewModel.addSubtaskToComposer() },
                                        onUpdateSubtask = { id, text -> tasksViewModel.updateSubtaskInComposer(id, text) },
                                        onRemoveSubtask = { id -> tasksViewModel.removeSubtaskFromComposer(id) },
                                        onToggleTag = { tag -> tasksViewModel.toggleTagOnComposer(tag) },
                                        onSetAddingTag = { adding -> tasksViewModel.setAddingTag(adding) },
                                        onUpdateNewTagDraft = { draft -> tasksViewModel.updateNewTagDraft(draft) },
                                        onConfirmCustomTag = { name -> tasksViewModel.addCustomTag(name) },
                                        onSubmit = ::submitActiveComposer,
                                        onDeleteTask = {
                                            effectiveHaptics?.perform(HapticCue.REJECT)
                                            tasksViewModel.deleteEditingTask()
                                            activeComposer = ActiveComposer.NONE
                                        },
                                        todayIso = tasksState.todayLogicalDate,
                                    )
                                }
                            }

                            ActiveComposer.SPEND -> {
                                {
                                    SpendComposerCard(
                                        draft = spendDraft,
                                        selectedCategory = sharedDropdownState.spendCategory,
                                        paymentInstruments = menuState.paymentInstruments,
                                        onSelectCategory = { controller.setSharedSpendCategory(it) },
                                        onDraftChange = { transform -> spendDraft = transform(spendDraft) },
                                        onSubmit = ::submitActiveComposer,
                                    )
                                }
                            }

                            ActiveComposer.NONE -> null
                        },
                    )
                }

            // Block-End Decision Sheet Overlay (automatically rises at 00:00 while overtime counts up)
            if (focusState.showBlockEndSheet) {
                focusState.activeBlock?.let { active ->
                    BlockEndDecisionSheet(
                        activeBlock = active,
                        nextBlock = focusState.nextBlockAfterActive,
                        nextWorkBlock = focusState.nextWorkBlockAfterActive,
                        remainingBreaksMinutes = focusState.remainingBreaksMinutes,
                        extendScheduleMode = focusState.extendScheduleMode,
                        onExtendScheduleModeChange = { focusViewModel.setExtendScheduleMode(it) },
                        onAction = { action ->
                            effectiveHaptics?.perform(HapticCue.CONFIRM)
                            focusViewModel.applyBlockEndAction(action)
                        },
                        blockOrdinal = focusState.activeWorkBlockOrdinal,
                        breakBankMinutes = focusState.breakBankMinutes,
                    )
                }
            }

            // Tab 1 Midnight Auto-Archive Sheet
            if (tasksState.showArchiveSheet) {
                TaskArchiveSheet(
                    localArchivedTasks = tasksState.archivedTasksLocal,
                    remoteItems = tasksState.remoteArchiveItems,
                    remoteHasMore = tasksState.remoteArchiveHasMore,
                    remoteLoading = tasksState.remoteArchiveLoading,
                    remoteOffline = tasksState.remoteArchiveOffline,
                    remoteError = tasksState.remoteArchiveError,
                    onLoadMoreRemote = { tasksViewModel.loadNextRemoteArchivePage() },
                    onClose = { tasksViewModel.closeArchiveSheet() },
                )
            }

            // Tab 3 Pending Inbox & Duplicate Review Sheet
            if (spendState.showInboxSheet) {
                PendingInboxSheet(
                    pendingCount = spendState.pendingCount,
                    reviewPairs = spendState.reviewPairs,
                    pendingItems = spendState.pendingItems,
                    onApproveAll = {
                        effectiveHaptics?.perform(HapticCue.CONFIRM)
                        spendViewModel.approveAllPending()
                    },
                    onRefresh = { spendViewModel.refreshInbox() },
                    onMergePair = {
                        effectiveHaptics?.perform(HapticCue.CONFIRM)
                        spendViewModel.mergeReviewPair(it)
                    },
                    onKeepBothPair = {
                        effectiveHaptics?.perform(HapticCue.SEGMENT_TICK)
                        spendViewModel.keepBothReviewPair(it)
                    },
                    onDismissPair = {
                        effectiveHaptics?.perform(HapticCue.SEGMENT_TICK)
                        spendViewModel.dismissReviewPair(it)
                    },
                    onApproveItem = { idBytes, category, isExcludedLarge, saveRule ->
                        effectiveHaptics?.perform(HapticCue.CONFIRM)
                        spendViewModel.approvePendingItem(idBytes, category, isExcludedLarge, saveRule)
                    },
                    onDismissItem = { idBytes ->
                        effectiveHaptics?.perform(HapticCue.SEGMENT_TICK)
                        spendViewModel.dismissPendingItem(idBytes)
                    },
                    onClose = { spendViewModel.closeInboxSheet() },
                )
            }

            // Tab 3 Transaction Detail & Multi-Category Splits Sheet
            spendState.selectedTransaction?.let { selectedTx ->
                val hasExistingRule = spendState.merchantRules.any { rule ->
                    rule.normalizedMerchant.equals(selectedTx.merchantName.trim(), ignoreCase = true)
                }
                TransactionDetailSheet(
                    item = selectedTx,
                    hasExistingMerchantRule = hasExistingRule,
                    onSaveEdits = { txIdBytes, merchantName, category, notes, isExcludedLarge, saveRule ->
                        effectiveHaptics?.perform(HapticCue.CONFIRM)
                        spendViewModel.saveTransactionEdits(
                            txIdBytes = txIdBytes,
                            merchantName = merchantName,
                            category = category,
                            notes = notes,
                            isExcludedLarge = isExcludedLarge,
                            saveMerchantRule = saveRule,
                        )
                    },
                    onSaveSplits = { txIdBytes, splits ->
                        effectiveHaptics?.perform(HapticCue.CONFIRM)
                        spendViewModel.saveTransactionSplits(txIdBytes, splits)
                    },
                    onUnmerge = { pairOrTxId ->
                        effectiveHaptics?.perform(HapticCue.SEGMENT_TICK)
                        spendViewModel.unmergeTransaction(pairOrTxId)
                    },
                    onDelete = { txIdBytes ->
                        effectiveHaptics?.perform(HapticCue.REJECT)
                        spendViewModel.deleteTransaction(txIdBytes)
                    },
                    onClose = { spendViewModel.closeTransactionDetail() },
                )
            }

            // Tab 3 Per-Month Budget Customization & Active Days Sheet
            if (spendState.showBudgetSheet) {
                BudgetCustomizationSheet(
                    monthKey = spendState.selectedMonthKey,
                    currentBudgetMinor = spendState.monthlyBudgetMinor,
                    currentActiveDaysMask = spendState.activeDaysMask,
                    currentModeWire = spendState.budgetModeWire,
                    isOverrun = spendState.isOverrun,
                    overrunMinor = spendState.overrunMinor,
                    recommendedBudgetMinor = spendState.recommendedBudgetMinor,
                    budgetLocked = spendState.budgetLocked,
                    onSave = { budgetMinor, activeDaysMask, modeWire ->
                        effectiveHaptics?.perform(HapticCue.CONFIRM)
                        spendViewModel.saveBudgetCustomization(budgetMinor, activeDaysMask, modeWire)
                    },
                    onRaiseToRecommended = {
                        effectiveHaptics?.perform(HapticCue.CONFIRM)
                        spendViewModel.raiseBudgetToRecommended()
                    },
                    onLockBudget = {
                        effectiveHaptics?.perform(HapticCue.SEGMENT_TICK)
                        spendViewModel.lockBudgetForMonth()
                    },
                    onClose = { spendViewModel.closeBudgetSheet() },
                )
            }

            // Tab 3 Month-End Settlement Sheet
            if (spendState.showSettlementSheet) {
                val settleMonthKey = spendState.previousMonthKey ?: spendState.selectedMonthKey
                val settleBudget = if (spendState.previousMonthKey != null) {
                    spendState.previousMonthBudgetMinor
                } else {
                    spendState.monthlyBudgetMinor
                }
                val settleOperatingSpend = if (spendState.previousMonthKey != null) {
                    spendState.previousMonthOperatingSpendMinor
                } else {
                    spendState.monthOperatingSpentMinor
                }
                val settleVariance = if (spendState.previousMonthKey != null) {
                    spendState.previousMonthNetVarianceMinor
                } else {
                    spendState.monthlyBudgetMinor - spendState.monthOperatingSpentMinor
                }
                MonthEndSettlementSheet(
                    monthKey = settleMonthKey,
                    budgetMinor = settleBudget,
                    operatingSpendMinor = settleOperatingSpend,
                    netVarianceMinor = settleVariance,
                    currentBankedYtdMinor = spendState.bankedSavingsYtdMinor,
                    onConfirmSettle = { rolloverMinor, bankedMinor ->
                        effectiveHaptics?.perform(HapticCue.CONFIRM)
                        spendViewModel.settleMonth(rolloverMinor, bankedMinor)
                    },
                    onClose = { spendViewModel.closeSettlementSheet() },
                )
            }

            // Tab 3 >90d Transaction Archive Sheet
            if (spendState.showArchiveSheet) {
                TransactionArchiveSheet(
                    archiveState = spendState.archiveState,
                    onLoadOlder = { spendViewModel.loadNextArchivePage() },
                    onClose = { spendViewModel.closeArchiveSheet() },
                )
            }

            // Tab 3 Quick Merchant Category Rule Editor Overlay (launched from Stats Top Merchants)
            spendState.selectedStatsMerchantForRuleEdit?.let { merchantName ->
                MerchantCategoryRuleEditorSheet(
                    merchantName = merchantName,
                    onSaveRule = { chosenCategory ->
                        effectiveHaptics?.perform(HapticCue.CONFIRM)
                        spendViewModel.saveMerchantCategoryRule(merchantName, chosenCategory)
                    },
                    onClose = { spendViewModel.openStatsMerchantRuleEditor(null) },
                )
            }

            // Raw Notification Capture Log Sheet
            if (menuState.showRawLogSheet) {
                RawNotificationLogSheet(
                    entries = menuState.rawLogEntries,
                    isLoading = menuState.rawLogLoading,
                    onRefresh = { menuViewModel.refreshRawNotificationLog() },
                    onFlushOutbox = { menuViewModel.flushNotificationOutbox() },
                    onClose = { menuViewModel.closeRawNotificationLog() },
                )
            }

            // In-App Update Available Modal
            val availableUpdate = menuState.availableUpdate
            if (availableUpdate != null &&
                !availableUpdate.version.isNullOrBlank() &&
                menuState.dismissedUpdateVersion != availableUpdate.version
            ) {
                TuduFloatingDialogModal(
                    onDismiss = { menuViewModel.dismissUpdatePrompt() },
                ) {
                    val isDownloading = menuState.updateDownloadProgress != null
                    val progressFraction = (menuState.updateDownloadProgress ?: 0f).coerceIn(0f, 1f)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            BasicText(
                                text = "Update available",
                                style = AppTheme.typography.headlineSm.copy(color = colors.textPrimary),
                            )
                            TuduChip(
                                text = "v${availableUpdate.version}",
                                style = TuduChipStyle.GLASS_PILL,
                            )
                        }

                        availableUpdate.notes?.trim()?.takeIf { it.isNotEmpty() }?.let { notes ->
                            BasicText(
                                text = notes,
                                style = AppTheme.typography.bodySm.copy(color = colors.textSecondary),
                            )
                        }

                        if (isDownloading) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    BasicText(
                                        text = "Downloading update…",
                                        style = AppTheme.typography.labelSm.copy(color = colors.textSecondary),
                                    )
                                    BasicText(
                                        text = "${(progressFraction * 100f).roundToInt()}%",
                                        style = AppTheme.typography.labelSm.tabular().copy(color = colors.textPrimary),
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(CircleShape)
                                        .background(colors.bgSurface2, CircleShape),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(progressFraction.coerceAtLeast(0.02f))
                                            .height(6.dp)
                                            .clip(CircleShape)
                                            .background(colors.primaryAction, CircleShape),
                                    )
                                }
                            }
                        }

                        menuState.updateError?.takeIf { it.isNotBlank() }?.let { err ->
                            BasicText(
                                text = err,
                                style = AppTheme.typography.bodySm.copy(color = colors.alertAccent),
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TuduPill(
                                onClick = { menuViewModel.dismissUpdatePrompt() },
                                size = TuduPillSize.MD,
                                variant = TuduPillVariant.GHOST,
                                label = "Later",
                            )
                            TuduPill(
                                onClick = { menuViewModel.installAvailableUpdate(appUpdateBridge) },
                                size = TuduPillSize.MD,
                                variant = TuduPillVariant.PRIMARY,
                                label = "Update now",
                                enabled = !isDownloading,
                            )
                        }
                }
            }

            // Root-scoped Modal Overlay Host (renders DatePicker, TimePicker & dialogs above viewport & dock)
            TuduModalOverlayHost(
                controller = modalOverlayController,
                modifier = Modifier.fillMaxSize(),
            )
            }
        }
    }
}

@Composable
private fun MerchantCategoryRuleEditorSheet(
    merchantName: String,
    onSaveRule: (String) -> Unit,
    onClose: () -> Unit,
) {
    val colors = AppTheme.colors
    var selectedCategory by remember(merchantName) { mutableStateOf(CORE_SPEND_CATEGORIES.first()) }

    TuduFloatingSheetModal(
        onDismiss = onClose,
        maxHeightFraction = null,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                BasicText(
                    text = "Merchant Category Rule",
                    style = AppTheme.typography.headlineSm.copy(color = colors.textPrimary),
                )
                BasicText(
                    text = "Always classify $merchantName as:",
                    style = AppTheme.typography.bodySm.copy(color = colors.textSecondary),
                )
            }
            TuduPill(
                onClick = onClose,
                size = TuduPillSize.MD,
                variant = TuduPillVariant.GLASS,
                label = "Cancel",
                animationPreset = PillAnimationPreset.POP,
            )
        }

        TuduChipFlowRow {
            CORE_SPEND_CATEGORIES.forEach { category ->
                TuduTagChip(
                    label = category,
                    selected = selectedCategory == category,
                    onClick = { selectedCategory = category },
                )
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        TuduPill(
            onClick = { onSaveRule(selectedCategory) },
            size = TuduPillSize.LG,
            variant = TuduPillVariant.PRIMARY,
            label = "Save Rule · $selectedCategory",
            animationPreset = PillAnimationPreset.POP,
            fillWidth = true,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
