package com.hyder.tudu.app

import com.hyder.tudu.feature.focus.FocusViewModel
import com.hyder.tudu.feature.settings.SettingsViewModel
import com.hyder.tudu.feature.spend.SpendViewModel
import com.hyder.tudu.feature.tasks.TasksViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Process/controller-retained holder for [TasksViewModel], [FocusViewModel], [SpendViewModel],
 * and [SettingsViewModel].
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
        archivePagerFactory = dependencies.transactionArchivePagerFactory,
        clockUtcMs = dependencies.clockUtcMs,
        tzIana = dependencies.tzIanaProvider(),
    )

    val settingsViewModel: SettingsViewModel = SettingsViewModel(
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
            spendViewModel.applyPreferencesUpdate(snapshot)
        },
        spendRepository = dependencies.spendRepository,
        ingestSource = dependencies.ingestSource,
        csvFilePicker = dependencies.csvFilePicker,
        tzIanaProvider = dependencies.tzIanaProvider,
    )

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
        settingsViewModel.refreshPermissions()
    }

    /**
     * Called when the Activity moves to background: commits any pending 4-second Undo segment write
     * so completed Focus data is safely persisted even if the OS later kills the process.
     */
    fun onAppBackgrounded() {
        focusViewModel.flushPendingCommit()
    }
}
