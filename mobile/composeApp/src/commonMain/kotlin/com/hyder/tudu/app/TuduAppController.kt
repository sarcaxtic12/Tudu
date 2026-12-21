package com.hyder.tudu.app

import com.hyder.tudu.feature.focus.FocusViewModel
import com.hyder.tudu.feature.menu.MenuViewModel
import com.hyder.tudu.feature.spend.SpendViewModel
import com.hyder.tudu.feature.tasks.TasksViewModel
import com.hyder.tudu.shared.TaskPriority
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Process/controller-retained holder for [TasksViewModel], [FocusViewModel], [SpendViewModel],
 * and [MenuViewModel].
 * Survives Android Activity configuration changes (rotation, dark-mode toggle, split-screen resize)
 * and iOS root recompositions without losing an active Focus schedule/timer or orphaning the FGS.
 */
class TuduAppController(
    val dependencies: TuduAppDependencies,
    systemReducedMotion: Boolean = false,
    val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) {
    private val resolvedPreferencesStore = dependencies.preferencesStore ?: InMemoryPreferencesStore()

    val tasksViewModel: TasksViewModel = TasksViewModel(
        repository = dependencies.taskRepository,
        userSettingsRepository = dependencies.userSettingsRepository,
        preferencesStore = dependencies.preferencesStore,
        reminderBridge = dependencies.reminderBridge,
        archivePagerProvider = dependencies.taskArchivePagerFactory,
        scope = scope,
        clockUtcMs = dependencies.clockUtcMs,
        tzIanaProvider = dependencies.tzIanaProvider,
        initialCutoffHour = resolvedPreferencesStore.load().logicalDayCutoffHour,
    )

    val focusViewModel: FocusViewModel = FocusViewModel(
        focusRepository = dependencies.focusRepository,
        taskRepository = dependencies.taskRepository,
        userSettingsRepository = dependencies.userSettingsRepository,
        liveTimerBridge = dependencies.liveTimerBridge,
        preferencesStore = dependencies.preferencesStore,
        scope = scope,
        clockUtcMs = dependencies.clockUtcMs,
        tzIanaProvider = dependencies.tzIanaProvider,
    )

    val spendViewModel: SpendViewModel = SpendViewModel(
        scope = scope,
        repository = dependencies.spendRepository,
        preferencesStore = resolvedPreferencesStore,
        userSettingsRepository = dependencies.userSettingsRepository,
        workspaceSnapshotBridge = dependencies.workspaceSnapshotBridge,
        spendAlertsBridge = dependencies.spendAlertsBridge,
        archivePagerFactory = dependencies.transactionArchivePagerFactory,
        clockUtcMs = dependencies.clockUtcMs,
        tzIana = dependencies.tzIanaProvider(),
    )

    val menuViewModel: MenuViewModel = MenuViewModel(
        userSettingsRepository = dependencies.userSettingsRepository,
        preferencesStore = dependencies.preferencesStore,
        tokenStore = dependencies.tokenStore,
        endpointProvider = dependencies.endpointProvider,
        permissionsBridge = dependencies.permissionsBridge,
        syncTrigger = dependencies.syncTrigger,
        healthClientFactory = dependencies.healthClientFactory,
        serverControlBridge = dependencies.serverControlBridge,
        workspaceSnapshotBridge = dependencies.workspaceSnapshotBridge,
        avatarPickerBridge = dependencies.avatarPickerBridge,
        localDbSizeBytesProvider = dependencies.localDbSizeBytesProvider,
        appVersion = dependencies.appVersion,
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
            spendViewModel.applyPreferencesUpdate(snapshot)
        },
        spendRepository = dependencies.spendRepository,
        ingestSource = dependencies.ingestSource,
        csvFilePicker = dependencies.csvFilePicker,
        clockUtcMs = dependencies.clockUtcMs,
        tzIanaProvider = dependencies.tzIanaProvider,
    )

    private val _sharedDropdownState = MutableStateFlow(SharedDropdownState())
    val sharedDropdownState: StateFlow<SharedDropdownState> = _sharedDropdownState.asStateFlow()

    fun setSharedPriority(priority: TaskPriority?) {
        _sharedDropdownState.update { it.copy(priority = priority) }
    }

    fun setSharedDurationMinutes(durationMinutes: Int?) {
        _sharedDropdownState.update { it.copy(durationMinutes = durationMinutes) }
    }

    fun setSharedSpendCategory(category: String?) {
        _sharedDropdownState.update { it.copy(spendCategory = category) }
    }

    fun toggleComposerMode() {
        _sharedDropdownState.update { current ->
            val next = if (current.composerMode == ComposerMode.BASIC) {
                ComposerMode.ADVANCED
            } else {
                ComposerMode.BASIC
            }
            current.copy(composerMode = next)
        }
    }

    fun setComposerMode(mode: ComposerMode) {
        _sharedDropdownState.update { it.copy(composerMode = mode) }
    }

    /**
     * Resets dropdown selections back to `null` ("None") after saving while preserving
     * the user's preferred [ComposerMode].
     */
    fun resetComposerSelections() {
        _sharedDropdownState.update { current ->
            current.copy(
                priority = null,
                durationMinutes = null,
                spendCategory = null,
            )
        }
    }

    /**
     * Called when the foreground Activity resumes (refreshes logical day cutoff rollover,
     * resyncs active Focus timer against wall-clock elapsed time after Doze, refreshes Spend
     * logical day, requests NotificationListener rebind, and refreshes OS permissions).
     */
    fun onAppResumed() {
        tasksViewModel.refreshLogicalDay()
        focusViewModel.refreshLogicalDay()
        focusViewModel.resyncWallClockElapsed()
        spendViewModel.refreshLogicalDay()
        dependencies.ingestSource?.requestListenerRebind()
        menuViewModel.refreshPermissions()
        menuViewModel.refreshLocalDbSize()
    }

    /**
     * Called when the Activity moves to background: commits any pending 4-second Undo segment write
     * so completed Focus data is safely persisted even if the OS later kills the process.
     */
    fun onAppBackgrounded() {
        focusViewModel.flushPendingCommit()
    }
}
