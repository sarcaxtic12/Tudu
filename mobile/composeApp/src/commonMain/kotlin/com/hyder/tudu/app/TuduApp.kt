package com.hyder.tudu.app

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.hyder.tudu.core.designsystem.AppTheme
import com.hyder.tudu.core.designsystem.ConcentricLiquidGlassDock
import com.hyder.tudu.core.designsystem.DockDetent
import com.hyder.tudu.core.designsystem.TuduButton
import com.hyder.tudu.core.designsystem.TuduButtonStyle
import com.hyder.tudu.core.designsystem.TuduChip
import com.hyder.tudu.core.designsystem.TuduChipStyle
import com.hyder.tudu.core.designsystem.TuduTab
import com.hyder.tudu.core.designsystem.TuduTheme
import com.hyder.tudu.core.designsystem.liquidGlassSurface
import com.hyder.tudu.core.designsystem.rememberDockScrollCollapseState
import com.hyder.tudu.data.CORE_SPEND_CATEGORIES
import com.hyder.tudu.feature.focus.BlockEndDecisionSheet
import com.hyder.tudu.feature.focus.FocusScreen
import com.hyder.tudu.feature.focus.FocusTimerDockTray
import com.hyder.tudu.feature.settings.RawNotificationLogSheet
import com.hyder.tudu.feature.settings.SettingsSheet
import com.hyder.tudu.feature.spend.BudgetCustomizationSheet
import com.hyder.tudu.feature.spend.MonthEndSettlementSheet
import com.hyder.tudu.feature.spend.PendingInboxSheet
import com.hyder.tudu.feature.spend.SpendComposerTray
import com.hyder.tudu.feature.spend.SpendLedgerScreen
import com.hyder.tudu.feature.spend.SpendStatsScreen
import com.hyder.tudu.feature.spend.SpendTabMode
import com.hyder.tudu.feature.spend.SpendTopBar
import com.hyder.tudu.feature.spend.TransactionArchiveSheet
import com.hyder.tudu.feature.spend.TransactionDetailSheet
import com.hyder.tudu.feature.tasks.TaskArchiveSheet
import com.hyder.tudu.feature.tasks.TaskComposerTray
import com.hyder.tudu.feature.tasks.TasksScreen
import com.hyder.tudu.shared.AppHaptics
import com.hyder.tudu.shared.BlockEndAction
import com.hyder.tudu.shared.BlockStatus
import com.hyder.tudu.shared.HapticCue
import kotlinx.coroutines.delay

private enum class DockTrayMode {
    NONE,
    TASK_COMPOSER,
    TIMER_CONTROLS,
    SPEND_COMPOSER,
}

@Composable
fun TuduApp(
    controller: TuduAppController,
    haptics: AppHaptics? = controller.dependencies.haptics,
    supportsGlassBlur: Boolean = true,
) {
    val tasksViewModel = controller.tasksViewModel
    val focusViewModel = controller.focusViewModel
    val spendViewModel = controller.spendViewModel
    val settingsViewModel = controller.settingsViewModel
    val dependencies = controller.dependencies

    val tasksState by tasksViewModel.uiState.collectAsState()
    val focusState by focusViewModel.uiState.collectAsState()
    val spendState by spendViewModel.uiState.collectAsState()
    val settingsState by settingsViewModel.uiState.collectAsState()

    var selectedTab by remember { mutableStateOf(TuduTab.TASKS) }
    var dockDetent by remember { mutableStateOf(DockDetent.COLLAPSED) }
    var dockTrayMode by remember { mutableStateOf(DockTrayMode.NONE) }
    var showSettingsSheet by remember { mutableStateOf(false) }

    val scrollCollapse = rememberDockScrollCollapseState()

    // Auto-dismiss quiet status banners cleanly across all 3 tabs
    val activeBanner = tasksState.statusBanner ?: focusState.infoBanner ?: spendState.statusBanner
    LaunchedEffect(activeBanner) {
        if (activeBanner != null) {
            delay(2800L)
            tasksViewModel.dismissStatusBanner()
            focusViewModel.dismissInfoBanner()
            spendViewModel.dismissStatusBanner()
        }
    }

    TuduTheme(
        polarity = settingsState.polarity,
        highContrast = settingsState.highContrast,
        reducedMotion = settingsState.reducedMotion,
        reducedTransparency = settingsState.reducedTransparency,
        supportsGlassBlur = supportsGlassBlur,
    ) {
        val colors = AppTheme.colors

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.bgCanvas)
                .nestedScroll(scrollCollapse.nestedScrollConnection),
        ) {
            // Active Tab Viewport
            when (selectedTab) {
                TuduTab.TASKS -> TasksScreen(
                    state = tasksState,
                    haptics = haptics,
                    onOpenSettings = {
                        haptics?.perform(HapticCue.CONFIRM)
                        showSettingsSheet = true
                    },
                    onToggleFilterDrawer = { tasksViewModel.toggleFilterDrawer() },
                    onSelectPriorityFilter = { tasksViewModel.setPriorityFilter(it) },
                    onSelectTagFilter = { tasksViewModel.setTagFilter(it) },
                    onToggleOverdueFilter = { tasksViewModel.toggleOverdueFilter() },
                    onToggleShowCompletedToday = { tasksViewModel.toggleShowCompletedToday() },
                    onClearFilters = { tasksViewModel.clearFilters() },
                    onToggleShowAllPinned = { tasksViewModel.toggleShowAllPinned() },
                    onToggleExpandTask = { tasksViewModel.toggleTaskExpanded(it) },
                    onToggleCompleteTask = { tasksViewModel.toggleTaskCompleted(it) },
                    onToggleSubtask = { taskId, subId -> tasksViewModel.toggleSubtask(taskId, subId) },
                    onTogglePinTask = { tasksViewModel.togglePin(it) },
                    onMoveTask = { ids, id, delta -> tasksViewModel.moveTaskWithinSection(ids, id, delta) },
                    onEditTask = { task ->
                        tasksViewModel.openEditTaskComposer(task)
                        dockTrayMode = DockTrayMode.TASK_COMPOSER
                        dockDetent = DockDetent.FULL
                    },
                    onDeleteTask = { tasksViewModel.deleteTask(it) },
                    onStartFocusNow = { task ->
                        focusViewModel.startFocusOnTask(task)
                        selectedTab = TuduTab.FOCUS
                    },
                    onQueueInFocus = { task ->
                        focusViewModel.queueTask(task)
                    },
                    onOpenArchive = { tasksViewModel.openArchiveSheet() },
                    onQuickAddClick = {
                        tasksViewModel.openNewTaskComposer()
                        dockTrayMode = DockTrayMode.TASK_COMPOSER
                        dockDetent = DockDetent.HALF
                    },
                )

                TuduTab.FOCUS -> FocusScreen(
                    state = focusState,
                    openTasksFromTab1 = tasksState.allOpenTasks,
                    haptics = haptics,
                    onOpenSettings = {
                        haptics?.perform(HapticCue.CONFIRM)
                        showSettingsSheet = true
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
                    onResolveOverflow = { focusViewModel.resolveOverflow(it) },
                    onResolveLateStart = { focusViewModel.resolveLateStart(it) },
                    onResolveLongPause = { focusViewModel.resolveLongPause(it) },
                    onResolveEarlyCompletion = { focusViewModel.resolveEarlyCompletion(it) },
                    onEditBreak = { focusViewModel.setEditingBreakBlock(it) },
                    onOverrideBreak = { id, override -> focusViewModel.overrideBreak(id, override) },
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
                        SpendTabMode.LEDGER -> SpendLedgerScreen(
                            state = spendState,
                            haptics = haptics,
                            onSelectTabMode = { mode ->
                                spendViewModel.setTabMode(mode)
                                if (mode == SpendTabMode.STATS && dockTrayMode == DockTrayMode.SPEND_COMPOSER) {
                                    dockDetent = DockDetent.COLLAPSED
                                    dockTrayMode = DockTrayMode.NONE
                                }
                            },
                            onSelectHorizon = { spendViewModel.setHorizon(it) },
                            onShiftMonth = { spendViewModel.shiftMonth(it) },
                            onOpenInbox = { spendViewModel.openInboxSheet() },
                            onOpenSettings = {
                                haptics?.perform(HapticCue.CONFIRM)
                                showSettingsSheet = true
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
                                haptics?.perform(HapticCue.GESTURE_THRESHOLD)
                                dockTrayMode = DockTrayMode.SPEND_COMPOSER
                                dockDetent = DockDetent.HALF
                            },
                        )

                        SpendTabMode.STATS -> Column(modifier = Modifier.fillMaxSize()) {
                            SpendTopBar(
                                tabMode = spendState.tabMode,
                                selectedMonthKey = spendState.selectedMonthKey,
                                pendingCount = spendState.pendingCount,
                                haptics = haptics,
                                onSelectTabMode = { spendViewModel.setTabMode(it) },
                                onShiftMonth = { spendViewModel.shiftMonth(it) },
                                onOpenInbox = { spendViewModel.openInboxSheet() },
                                onOpenSettings = {
                                    haptics?.perform(HapticCue.CONFIRM)
                                    showSettingsSheet = true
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
            }

            // Floating Non-Blocking 4-Second Undo Pill OR Quiet Status Pill above the dock
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(
                        bottom = if (focusState.activeTimerMiniBar != null) 204.dp else 148.dp,
                        start = 16.dp,
                        end = 16.dp,
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AnimatedVisibility(
                    visible = focusState.undoDecision != null && !focusState.showBlockEndSheet,
                    enter = fadeIn(),
                    exit = fadeOut(),
                ) {
                    focusState.undoDecision?.let { undo ->
                        Row(
                            modifier = Modifier
                                .liquidGlassSurface(
                                    shape = AppTheme.shapes.pill,
                                    baseColor = colors.bgSurface2.copy(alpha = 0.92f),
                                    rimColor = colors.borderGlassRim,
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
                                    haptics?.perform(HapticCue.SEGMENT_TICK)
                                    focusViewModel.undoLastDecision()
                                },
                            )
                        }
                    }
                }

                AnimatedVisibility(
                    visible = activeBanner != null && focusState.undoDecision == null,
                    enter = fadeIn(),
                    exit = fadeOut(),
                ) {
                    activeBanner?.let { banner ->
                        Box(
                            modifier = Modifier
                                .clip(AppTheme.shapes.pill)
                                .background(colors.bgSurface2.copy(alpha = 0.92f), AppTheme.shapes.pill)
                                .border(1.dp, colors.borderGlassRim, AppTheme.shapes.pill)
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

            // Unified Bottom-Anchored Concentric Liquid Glass Dock (Across All Tabs)
            val hasExpandableTray = selectedTab == TuduTab.TASKS ||
                focusState.activeBlock != null ||
                (selectedTab == TuduTab.SPEND && spendState.tabMode == SpendTabMode.LEDGER)

            ConcentricLiquidGlassDock(
                selectedTab = selectedTab,
                onSelectTab = { tab ->
                    haptics?.perform(HapticCue.SEGMENT_TICK)
                    selectedTab = tab
                    scrollCollapse.expand()
                    if (dockDetent != DockDetent.COLLAPSED) {
                        dockDetent = DockDetent.COLLAPSED
                        dockTrayMode = DockTrayMode.NONE
                    }
                },
                modifier = Modifier.align(Alignment.BottomCenter),
                detent = dockDetent,
                onDetentChange = { next ->
                    if (next != DockDetent.COLLAPSED && dockTrayMode == DockTrayMode.NONE) {
                        dockTrayMode = when {
                            selectedTab == TuduTab.TASKS -> {
                                tasksViewModel.openNewTaskComposer()
                                DockTrayMode.TASK_COMPOSER
                            }
                            selectedTab == TuduTab.SPEND && spendState.tabMode == SpendTabMode.LEDGER -> {
                                DockTrayMode.SPEND_COMPOSER
                            }
                            focusState.activeBlock != null -> DockTrayMode.TIMER_CONTROLS
                            else -> DockTrayMode.NONE
                        }
                    }
                    dockDetent = next
                    if (next == DockDetent.COLLAPSED) {
                        dockTrayMode = DockTrayMode.NONE
                    }
                },
                scrollCollapseState = scrollCollapse,
                // Active timer tray shown across ALL tabs whenever a focus/break block is active, paused, or in overtime
                activeTimer = focusState.activeTimerMiniBar,
                onToggleTimerPause = {
                    val wasPaused = focusState.activeTimerMiniBar?.isPaused == true
                    haptics?.perform(if (wasPaused) HapticCue.TOGGLE_ON else HapticCue.TOGGLE_OFF)
                    focusViewModel.togglePauseResume()
                },
                onActiveTimerClick = {
                    if (selectedTab != TuduTab.FOCUS) {
                        selectedTab = TuduTab.FOCUS
                    } else if (focusState.activeBlock != null) {
                        dockTrayMode = DockTrayMode.TIMER_CONTROLS
                        dockDetent = DockDetent.HALF
                    }
                },
                onActiveTimerPullUp = {
                    if (focusState.activeBlock != null) {
                        dockTrayMode = DockTrayMode.TIMER_CONTROLS
                    }
                },
                quickAddPlaceholder = when (selectedTab) {
                    TuduTab.TASKS -> "Add task..."
                    TuduTab.SPEND -> if (spendState.tabMode == SpendTabMode.LEDGER) "Log CAD expense..." else null
                    TuduTab.FOCUS -> null
                },
                onQuickAddClick = {
                    haptics?.perform(HapticCue.GESTURE_THRESHOLD)
                    when (selectedTab) {
                        TuduTab.TASKS -> {
                            tasksViewModel.openNewTaskComposer()
                            dockTrayMode = DockTrayMode.TASK_COMPOSER
                            dockDetent = DockDetent.HALF
                        }
                        TuduTab.SPEND -> {
                            if (spendState.tabMode == SpendTabMode.LEDGER) {
                                dockTrayMode = DockTrayMode.SPEND_COMPOSER
                                dockDetent = DockDetent.HALF
                            }
                        }
                        TuduTab.FOCUS -> Unit
                    }
                },
                expandedTrayContent = if (hasExpandableTray) {
                    { currentDetent ->
                        when (dockTrayMode) {
                            DockTrayMode.TASK_COMPOSER -> TaskComposerTray(
                                draft = tasksState.composerDraft,
                                detent = currentDetent,
                                todayLogicalDate = tasksState.todayLogicalDate,
                                nowUtcProvider = dependencies.clockUtcMs,
                                onDraftChange = { tasksViewModel.updateComposerDraft(it) },
                                onExpandToFull = { dockDetent = DockDetent.FULL },
                                onSave = {
                                    haptics?.perform(HapticCue.CONFIRM)
                                    tasksViewModel.saveComposerDraft { savedTask, scheduleIntoFocus ->
                                        if (scheduleIntoFocus) {
                                            focusViewModel.queueTask(savedTask)
                                        }
                                    }
                                    dockDetent = DockDetent.COLLAPSED
                                    dockTrayMode = DockTrayMode.NONE
                                },
                                onCancel = {
                                    dockDetent = DockDetent.COLLAPSED
                                    dockTrayMode = DockTrayMode.NONE
                                },
                            )

                            DockTrayMode.TIMER_CONTROLS -> {
                                val active = focusState.activeBlock
                                if (active != null) {
                                    FocusTimerDockTray(
                                        activeBlock = active,
                                        onTogglePauseResume = { focusViewModel.togglePauseResume() },
                                        onExtend5m = {
                                            focusViewModel.applyBlockEndAction(
                                                BlockEndAction.Extend(5, focusState.extendScheduleMode),
                                            )
                                        },
                                        onDoneEarly = {
                                            if (active.status == BlockStatus.OVERTIME) {
                                                focusViewModel.applyBlockEndAction(
                                                    BlockEndAction.CompleteAndAdvance(skipNextBreak = false),
                                                )
                                            } else {
                                                focusViewModel.completeActiveBlockEarly()
                                            }
                                        },
                                        onJumpToFocus = { selectedTab = TuduTab.FOCUS },
                                        onClose = {
                                            dockDetent = DockDetent.COLLAPSED
                                            dockTrayMode = DockTrayMode.NONE
                                        },
                                    )
                                }
                            }

                            DockTrayMode.SPEND_COMPOSER -> SpendComposerTray(
                                detent = currentDetent,
                                onExpandToFull = { dockDetent = DockDetent.FULL },
                                onSubmit = { merchantName, amountMinor, category, notes, isExcludedLarge ->
                                    haptics?.perform(HapticCue.CONFIRM)
                                    spendViewModel.logQuickExpense(
                                        merchantName = merchantName,
                                        amountMinor = amountMinor,
                                        category = category,
                                        notes = notes,
                                        isExcludedLarge = isExcludedLarge,
                                    )
                                    dockDetent = DockDetent.COLLAPSED
                                    dockTrayMode = DockTrayMode.NONE
                                },
                                onCancel = {
                                    dockDetent = DockDetent.COLLAPSED
                                    dockTrayMode = DockTrayMode.NONE
                                },
                            )

                            DockTrayMode.NONE -> Unit
                        }
                    }
                } else {
                    null
                },
            )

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
                            haptics?.perform(HapticCue.CONFIRM)
                            focusViewModel.applyBlockEndAction(action)
                        },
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
                        haptics?.perform(HapticCue.CONFIRM)
                        spendViewModel.approveAllPending()
                    },
                    onRefresh = { spendViewModel.refreshInbox() },
                    onMergePair = {
                        haptics?.perform(HapticCue.CONFIRM)
                        spendViewModel.mergeReviewPair(it)
                    },
                    onKeepBothPair = {
                        haptics?.perform(HapticCue.SEGMENT_TICK)
                        spendViewModel.keepBothReviewPair(it)
                    },
                    onDismissPair = {
                        haptics?.perform(HapticCue.SEGMENT_TICK)
                        spendViewModel.dismissReviewPair(it)
                    },
                    onApproveItem = { idBytes, category, isExcludedLarge, saveRule ->
                        haptics?.perform(HapticCue.CONFIRM)
                        spendViewModel.approvePendingItem(idBytes, category, isExcludedLarge, saveRule)
                    },
                    onDismissItem = { idBytes ->
                        haptics?.perform(HapticCue.SEGMENT_TICK)
                        spendViewModel.dismissPendingItem(idBytes)
                    },
                    onClose = { spendViewModel.closeInboxSheet() },
                )
            }

            // Tab 3 Transaction Detail & Multi-Category Splits Sheet
            spendState.selectedTransaction?.let { selectedTx ->
                TransactionDetailSheet(
                    item = selectedTx,
                    onSaveEdits = { txIdBytes, merchantName, category, notes, isExcludedLarge, saveRule ->
                        haptics?.perform(HapticCue.CONFIRM)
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
                        haptics?.perform(HapticCue.CONFIRM)
                        spendViewModel.saveTransactionSplits(txIdBytes, splits)
                    },
                    onUnmerge = { pairOrTxId ->
                        haptics?.perform(HapticCue.SEGMENT_TICK)
                        spendViewModel.unmergeTransaction(pairOrTxId)
                    },
                    onDelete = { txIdBytes ->
                        haptics?.perform(HapticCue.REJECT)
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
                        haptics?.perform(HapticCue.CONFIRM)
                        spendViewModel.saveBudgetCustomization(budgetMinor, activeDaysMask, modeWire)
                    },
                    onRaiseToRecommended = {
                        haptics?.perform(HapticCue.CONFIRM)
                        spendViewModel.raiseBudgetToRecommended()
                    },
                    onLockBudget = {
                        haptics?.perform(HapticCue.SEGMENT_TICK)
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
                        haptics?.perform(HapticCue.CONFIRM)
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
                        haptics?.perform(HapticCue.CONFIRM)
                        spendViewModel.saveMerchantCategoryRule(merchantName, chosenCategory)
                    },
                    onClose = { spendViewModel.openStatsMerchantRuleEditor(null) },
                )
            }

            // Shared Settings Sheet
            if (showSettingsSheet) {
                SettingsSheet(
                    state = settingsState,
                    onRefreshPermissions = { settingsViewModel.refreshPermissions() },
                    onSelectPolarity = { settingsViewModel.setPolarity(it) },
                    onToggleHighContrast = { settingsViewModel.setHighContrast(it) },
                    onToggleReducedMotion = { settingsViewModel.setReducedMotion(it) },
                    onToggleReducedTransparency = { settingsViewModel.setReducedTransparency(it) },
                    onSelectCutoffHour = { settingsViewModel.setLogicalDayCutoffHour(it) },
                    onSelectLateStartThreshold = { settingsViewModel.setLateStartThreshold(it) },
                    onSelectLateStartDefaultAction = { settingsViewModel.setLateStartDefaultAction(it) },
                    onSelectDefaultBreak = { settingsViewModel.setDefaultBreakMinutes(it) },
                    onSelectDefaultBudgetMode = { settingsViewModel.setDefaultBudgetMode(it) },
                    onToggleDefaultActiveDay = { settingsViewModel.toggleDefaultActiveDay(it) },
                    onLargePurchaseThresholdInputChange = { settingsViewModel.onLargePurchaseThresholdInput(it) },
                    onSaveLargePurchaseThreshold = { settingsViewModel.setLargePurchaseThreshold(it) },
                    onAddIgnoreKeyword = { settingsViewModel.addIgnoreKeyword(it) },
                    onRemoveIgnoreKeyword = { settingsViewModel.removeIgnoreKeyword(it) },
                    onAddPaymentInstrument = { label, last4, kind ->
                        settingsViewModel.addPaymentInstrument(label, last4, kind)
                    },
                    onRemovePaymentInstrument = { settingsViewModel.removePaymentInstrument(it) },
                    onImportCibcCsv = { settingsViewModel.importCibcCsv() },
                    onOpenRawNotificationLog = { settingsViewModel.openRawNotificationLog() },
                    onServerUrlChange = { settingsViewModel.onServerBaseUrlInput(it) },
                    onApiTokenChange = { settingsViewModel.onApiTokenInput(it) },
                    onSaveCredentials = { settingsViewModel.saveServerCredentials() },
                    onClearToken = { settingsViewModel.clearStoredToken() },
                    onTestHealth = { settingsViewModel.testServerHealth() },
                    onSyncNow = { settingsViewModel.triggerManualSync() },
                    onOpenAppInfoSettings = { settingsViewModel.openAppInfoSettings() },
                    onRequestNotifications = { settingsViewModel.requestNotificationsPermission() },
                    onOpenExactAlarms = { settingsViewModel.openExactAlarmSettings() },
                    onOpenBatteryOptimization = { settingsViewModel.openBatteryOptimizationSettings() },
                    onOpenNotificationAccess = { settingsViewModel.openNotificationAccessSettings() },
                    onResetRedactedCount = { settingsViewModel.resetRedactedNotificationCount() },
                    onClose = { showSettingsSheet = false },
                )
            }

            // Raw Notification Capture Log Sheet (layers cleanly above SettingsSheet)
            if (settingsState.showRawLogSheet) {
                RawNotificationLogSheet(
                    entries = settingsState.rawLogEntries,
                    isLoading = settingsState.rawLogLoading,
                    onRefresh = { settingsViewModel.refreshRawNotificationLog() },
                    onFlushOutbox = { settingsViewModel.flushNotificationOutbox() },
                    onClose = { settingsViewModel.closeRawNotificationLog() },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MerchantCategoryRuleEditorSheet(
    merchantName: String,
    onSaveRule: (String) -> Unit,
    onClose: () -> Unit,
) {
    val colors = AppTheme.colors
    val backState = rememberNavigationEventState(NavigationEventInfo.None)
    NavigationBackHandler(
        state = backState,
        isBackEnabled = true,
        onBackCompleted = onClose,
    )

    var selectedCategory by remember(merchantName) { mutableStateOf(CORE_SPEND_CATEGORIES.first()) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bgOuter.copy(alpha = 0.72f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClose,
            ),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .liquidGlassSurface(
                    shape = AppTheme.shapes.sheetTop,
                    baseColor = colors.bgSurface1.copy(alpha = 0.96f),
                    rimColor = colors.borderGlassRim,
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .width(36.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(colors.textMuted.copy(alpha = 0.40f), CircleShape),
                )
            }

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
                TuduButton(
                    text = "Cancel",
                    style = TuduButtonStyle.GHOST,
                    onClick = onClose,
                )
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CORE_SPEND_CATEGORIES.forEach { category ->
                    val isSelected = selectedCategory == category
                    TuduChip(
                        text = category,
                        style = if (isSelected) TuduChipStyle.GLASS_PILL else TuduChipStyle.NEUTRAL,
                        onClick = { selectedCategory = category },
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            TuduButton(
                text = "Save Rule · $selectedCategory",
                style = TuduButtonStyle.PRIMARY_MONOCHROME,
                onClick = { onSaveRule(selectedCategory) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
