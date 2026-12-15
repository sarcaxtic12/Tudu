package com.hyder.tudu.app

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import com.hyder.tudu.core.designsystem.AppTheme
import com.hyder.tudu.core.designsystem.ConcentricLiquidGlassDock
import com.hyder.tudu.core.designsystem.DockDetent
import com.hyder.tudu.core.designsystem.TuduButton
import com.hyder.tudu.core.designsystem.TuduButtonStyle
import com.hyder.tudu.core.designsystem.TuduChip
import com.hyder.tudu.core.designsystem.TuduChipStyle
import com.hyder.tudu.core.designsystem.TuduMatteCard
import com.hyder.tudu.core.designsystem.TuduSegmentedSwitcher
import com.hyder.tudu.core.designsystem.TuduTab
import com.hyder.tudu.core.designsystem.TuduTheme
import com.hyder.tudu.core.designsystem.TuduTopUtilityBar
import com.hyder.tudu.core.designsystem.liquidGlassSurface
import com.hyder.tudu.core.designsystem.rememberDockScrollCollapseState
import com.hyder.tudu.core.designsystem.tabular
import com.hyder.tudu.feature.focus.BlockEndDecisionSheet
import com.hyder.tudu.feature.focus.FocusScreen
import com.hyder.tudu.feature.focus.FocusTimerDockTray
import com.hyder.tudu.feature.focus.FocusViewModel
import com.hyder.tudu.feature.settings.SettingsSheet
import com.hyder.tudu.feature.settings.SettingsViewModel
import com.hyder.tudu.feature.tasks.TaskArchiveSheet
import com.hyder.tudu.feature.tasks.TaskComposerTray
import com.hyder.tudu.feature.tasks.TasksScreen
import com.hyder.tudu.feature.tasks.TasksViewModel
import com.hyder.tudu.shared.BlockEndAction
import com.hyder.tudu.shared.HapticCue
import kotlinx.coroutines.delay

private enum class SpendMode(val label: String) {
    LEDGER("Ledger"),
    STATS("Stats"),
}

private enum class DockTrayMode {
    NONE,
    TASK_COMPOSER,
    TIMER_CONTROLS,
    SPEND_PLACEHOLDER,
}

@Composable
fun TuduApp(
    dependencies: TuduAppDependencies,
    systemReducedMotion: Boolean = false,
    supportsGlassBlur: Boolean = true,
) {
    val scope = rememberCoroutineScope()
    val haptics = dependencies.haptics

    val tasksViewModel = remember(dependencies) {
        TasksViewModel(
            repository = dependencies.taskRepository,
            preferencesStore = dependencies.preferencesStore,
            reminderBridge = dependencies.reminderBridge,
            archivePagerProvider = dependencies.taskArchivePagerFactory,
            scope = scope,
            clockUtcMs = dependencies.clockUtcMs,
            tzIanaProvider = dependencies.tzIanaProvider,
            initialCutoffHour = dependencies.preferencesStore?.load()?.logicalDayCutoffHour ?: 4,
        )
    }

    val focusViewModel = remember(dependencies) {
        FocusViewModel(
            focusRepository = dependencies.focusRepository,
            taskRepository = dependencies.taskRepository,
            liveTimerBridge = dependencies.liveTimerBridge,
            preferencesStore = dependencies.preferencesStore,
            scope = scope,
            clockUtcMs = dependencies.clockUtcMs,
            tzIanaProvider = dependencies.tzIanaProvider,
        )
    }

    val settingsViewModel = remember(dependencies) {
        SettingsViewModel(
            preferencesStore = dependencies.preferencesStore,
            tokenStore = dependencies.tokenStore,
            endpointProvider = dependencies.endpointProvider,
            permissionsBridge = dependencies.permissionsBridge,
            syncTrigger = dependencies.syncTrigger,
            healthClientFactory = dependencies.healthClientFactory,
            scope = scope,
            systemReducedMotion = systemReducedMotion,
            onPreferencesApplied = { snapshot ->
                tasksViewModel.updateCutoffHour(snapshot.logicalDayCutoffHour)
                focusViewModel.applySettingsUpdate(
                    newCutoffHour = snapshot.logicalDayCutoffHour,
                    newLateStartThresholdMin = snapshot.lateStartSilentThresholdMinutes,
                    newLateStartDefaultAction = snapshot.lateStartDefaultAction,
                    newDefaultBreakMin = snapshot.defaultBreakMinutes,
                )
            },
        )
    }

    val tasksState by tasksViewModel.uiState.collectAsState()
    val focusState by focusViewModel.uiState.collectAsState()
    val settingsState by settingsViewModel.uiState.collectAsState()

    var selectedTab by remember { mutableStateOf(TuduTab.TASKS) }
    var spendMode by remember { mutableStateOf(SpendMode.LEDGER) }
    var dockDetent by remember { mutableStateOf(DockDetent.COLLAPSED) }
    var dockTrayMode by remember { mutableStateOf(DockTrayMode.NONE) }
    var showSettingsSheet by remember { mutableStateOf(false) }

    val scrollCollapse = rememberDockScrollCollapseState()

    // Auto-dismiss quiet status banners cleanly
    val activeBanner = tasksState.statusBanner ?: focusState.infoBanner
    LaunchedEffect(activeBanner) {
        if (activeBanner != null) {
            delay(2800L)
            tasksViewModel.dismissStatusBanner()
            focusViewModel.dismissInfoBanner()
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

                TuduTab.SPEND -> SpendPlaceholderScreen(
                    spendMode = spendMode,
                    onSpendModeChange = {
                        haptics?.perform(HapticCue.SEGMENT_TICK)
                        spendMode = it
                    },
                    onOpenSettings = {
                        haptics?.perform(HapticCue.CONFIRM)
                        showSettingsSheet = true
                    },
                )
            }

            // Floating Non-Blocking 4-Second Undo Pill OR Quiet Status Pill above the dock
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = if (focusState.activeTimerMiniBar != null) 204.dp else 148.dp, start = 16.dp, end = 16.dp),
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
                (selectedTab == TuduTab.SPEND && spendMode == SpendMode.LEDGER)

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
                            focusState.activeBlock != null -> DockTrayMode.TIMER_CONTROLS
                            else -> DockTrayMode.SPEND_PLACEHOLDER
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
                    TuduTab.SPEND -> if (spendMode == SpendMode.LEDGER) "Log CAD expense..." else null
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
                            dockTrayMode = DockTrayMode.SPEND_PLACEHOLDER
                            dockDetent = DockDetent.HALF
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
                                            if (active.status == com.hyder.tudu.shared.BlockStatus.OVERTIME) {
                                                focusViewModel.applyBlockEndAction(BlockEndAction.CompleteAndAdvance(skipNextBreak = false))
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
                            DockTrayMode.SPEND_PLACEHOLDER, DockTrayMode.NONE -> {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    BasicText(
                                        text = "Quick CAD Expense (Phase 4)",
                                        style = AppTheme.typography.titleLg.copy(color = colors.textPrimary),
                                    )
                                    BasicText(
                                        text = "Tab 3 Spend Ledger, Pending Inbox, and CIBC/Wallet capture ship in Phase 4.",
                                        style = AppTheme.typography.bodyMd.copy(color = colors.textSecondary),
                                    )
                                    TuduButton(
                                        text = "Close",
                                        style = TuduButtonStyle.SECONDARY_GLASS,
                                        onClick = {
                                            dockDetent = DockDetent.COLLAPSED
                                            dockTrayMode = DockTrayMode.NONE
                                        },
                                    )
                                }
                            }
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

            // Midnight Auto-Archive & Calibration Sheet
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
                    onServerUrlChange = { settingsViewModel.onServerBaseUrlInput(it) },
                    onApiTokenChange = { settingsViewModel.onApiTokenInput(it) },
                    onSaveCredentials = { settingsViewModel.saveServerCredentials() },
                    onClearToken = { settingsViewModel.clearStoredToken() },
                    onTestHealth = { settingsViewModel.testServerHealth() },
                    onSyncNow = { settingsViewModel.triggerManualSync() },
                    onRequestNotifications = { settingsViewModel.requestNotificationsPermission() },
                    onOpenExactAlarms = { settingsViewModel.openExactAlarmSettings() },
                    onOpenBatteryOptimization = { settingsViewModel.openBatteryOptimizationSettings() },
                    onOpenNotificationAccess = { settingsViewModel.openNotificationAccessSettings() },
                    onClose = { showSettingsSheet = false },
                )
            }
        }
    }
}

/**
 * Clean Phase 4 placeholder surface for Tab 3 (Spend).
 */
@Composable
private fun SpendPlaceholderScreen(
    spendMode: SpendMode,
    onSpendModeChange: (SpendMode) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val colors = AppTheme.colors
    Column(modifier = Modifier.fillMaxSize()) {
        TuduTopUtilityBar(
            title = "Spend",
            onSettingsClick = onOpenSettings,
            leadingContent = {
                TuduSegmentedSwitcher(
                    options = SpendMode.entries,
                    selectedOption = spendMode,
                    onSelect = onSpendModeChange,
                    labelFor = { it.label },
                    modifier = Modifier.fillMaxWidth(0.46f),
                )
            },
            trailingActions = {
                TuduChip(
                    text = "Phase 4",
                    style = TuduChipStyle.GLASS_PILL,
                    dotColor = colors.accentPrimary,
                )
            },
        )
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(
                start = AppTheme.spacing.pageHorizontal,
                end = AppTheme.spacing.pageHorizontal,
                top = 12.dp,
                bottom = 220.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                TuduMatteCard(containerColor = colors.bgSurface1) {
                    BasicText(
                        text = if (spendMode == SpendMode.LEDGER) "$0.00 CAD" else "Spend Stats Ready",
                        style = AppTheme.typography.displayLg.tabular().copy(color = colors.financeSafe),
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    BasicText(
                        text = "Integer-cent BudgetEngine & Room 3 90-day cache are active. Full Spend Ledger, Pending Inbox, CIBC/Wallet capture, and Stats ship in Phase 4.",
                        style = AppTheme.typography.bodyMd.copy(color = colors.textSecondary),
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TuduChip(text = "Safe", dotColor = colors.financeSafe)
                        TuduChip(text = "Warn", dotColor = colors.financeWarn)
                        TuduChip(text = "Over", dotColor = colors.financeOver)
                        TuduChip(text = "Banked", dotColor = colors.financeBanked)
                    }
                }
            }
        }
    }
}
