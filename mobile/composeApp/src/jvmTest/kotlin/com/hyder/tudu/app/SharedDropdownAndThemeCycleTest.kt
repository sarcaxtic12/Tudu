package com.hyder.tudu.app

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.hyder.tudu.core.designsystem.DarkCharcoalColors
import com.hyder.tudu.core.designsystem.LightPorcelainColors
import com.hyder.tudu.core.designsystem.ThemePolarity
import com.hyder.tudu.core.designsystem.resolveAppColors
import com.hyder.tudu.core.designsystem.resolveIsDarkTheme
import com.hyder.tudu.core.designsystem.resolveNavTabHeight
import com.hyder.tudu.data.FocusRepository
import com.hyder.tudu.data.SpendRepository
import com.hyder.tudu.data.TaskRepository
import com.hyder.tudu.data.local.IncrementalVacuumDriver
import com.hyder.tudu.data.local.RoomSyncLocalStore
import com.hyder.tudu.data.local.TuduDatabase
import com.hyder.tudu.feature.spend.SpendComposerDraft
import com.hyder.tudu.shared.Temporal
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import androidx.compose.ui.unit.dp
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SharedDropdownAndThemeCycleTest {

    private fun createController(): Triple<TuduAppController, TuduDatabase, File> {
        val dir = File(System.getProperty("java.io.tmpdir"), "tudu-phase3-shared-${System.nanoTime()}")
        dir.mkdirs()
        val dbFile = File(dir, "tudu_shared_state.db")
        val db = Room.databaseBuilder<TuduDatabase>(name = dbFile.absolutePath)
            .setDriver(IncrementalVacuumDriver(BundledSQLiteDriver()))
            .build()
        val localStore = RoomSyncLocalStore(db, defaultClientId = "test-client")
        val clock = { 1_797_300_000_000L } // 2026-12-14
        val deps = TuduAppDependencies(
            taskRepository = TaskRepository(db = db, localStore = localStore),
            focusRepository = FocusRepository(db = db, localStore = localStore),
            spendRepository = SpendRepository(db = db, localStore = localStore, clockUtcMs = clock),
            preferencesStore = InMemoryPreferencesStore(),
            clockUtcMs = clock,
            tzIanaProvider = { Temporal.DEFAULT_TZ_IANA },
        )
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val controller = TuduAppController(dependencies = deps, scope = scope)
        return Triple(controller, db, dir)
    }

    @Test
    fun sharedDropdownStateDefaultsToNone() {
        val state = SharedDropdownState()
        assertNull(state.durationMinutes)
        assertNull(state.spendCategory)
    }

    @Test
    fun controllerUpdatesSharedSelectionsAndResetsCleanly() {
        val (controller, db, dir) = createController()
        try {
            // Initial state defaults
            val initial = controller.sharedDropdownState.value
            assertNull(initial.durationMinutes)
            assertNull(initial.spendCategory)

            // Cross-tab dropdown updates
            controller.setSharedDurationMinutes(45)
            controller.setSharedSpendCategory("Groceries")

            val populated = controller.sharedDropdownState.value
            assertEquals(45, populated.durationMinutes)
            assertEquals("Groceries", populated.spendCategory)

            // Reset clears selections back to null ("None")
            controller.resetComposerSelections()
            val afterReset = controller.sharedDropdownState.value
            assertNull(afterReset.durationMinutes)
            assertNull(afterReset.spendCategory)
        } finally {
            runBlocking { controller.scope.coroutineContext[Job]?.cancelAndJoin() }
            db.close()
            dir.deleteRecursively()
        }
    }

    @Test
    fun resolvedDarkThemeCyclesCleanlyAcrossDarkLightDarkAndSystemTransitions() {
        val (controller, db, dir) = createController()
        try {
            val menuVm = controller.menuViewModel

            // 1. Dark
            menuVm.setPolarity(ThemePolarity.DARK)
            val dark1 = resolveIsDarkTheme(menuVm.uiState.value.polarity, systemDark = false)
            assertTrue(dark1)
            assertEquals(
                DarkCharcoalColors,
                resolveAppColors(menuVm.uiState.value.polarity, systemDark = false),
            )

            // 2. Light
            menuVm.setPolarity(ThemePolarity.LIGHT)
            val light = resolveIsDarkTheme(menuVm.uiState.value.polarity, systemDark = true)
            assertFalse(light)
            assertEquals(
                LightPorcelainColors,
                resolveAppColors(menuVm.uiState.value.polarity, systemDark = true),
            )

            // 3. Back to Dark (must not stick in Light)
            menuVm.setPolarity(ThemePolarity.DARK)
            val dark2 = resolveIsDarkTheme(menuVm.uiState.value.polarity, systemDark = false)
            assertTrue(dark2)
            assertEquals(
                DarkCharcoalColors,
                resolveAppColors(menuVm.uiState.value.polarity, systemDark = false),
            )

            // 4. System follows OS dark mode reactively
            menuVm.setPolarity(ThemePolarity.SYSTEM)
            assertTrue(resolveIsDarkTheme(menuVm.uiState.value.polarity, systemDark = true))
            assertFalse(resolveIsDarkTheme(menuVm.uiState.value.polarity, systemDark = false))
        } finally {
            runBlocking { controller.scope.coroutineContext[Job]?.cancelAndJoin() }
            db.close()
            dir.deleteRecursively()
        }
    }

    @Test
    fun spendComposerDraftValidatesPositiveIntegerMinorUnitsAndAllowsBlankMerchantFallback() {
        assertFalse(SpendComposerDraft().canSubmit)
        assertFalse(SpendComposerDraft(merchantInput = "Farm Boy", amountInput = "").canSubmit)
        assertFalse(SpendComposerDraft(merchantInput = "Farm Boy", amountInput = "0.00").canSubmit)
        assertFalse(SpendComposerDraft(merchantInput = "Farm Boy", amountInput = "12.345").canSubmit)

        // Blank merchant falls back to selected category in TuduApp, matching header Add pill
        assertTrue(SpendComposerDraft(merchantInput = "   ", amountInput = "12.50").canSubmit)

        val valid = SpendComposerDraft(merchantInput = "Farm Boy", amountInput = "24.75")
        assertTrue(valid.canSubmit)
        assertEquals(2475L, valid.parsedMinor)
    }

    @Test
    fun floatingNavTabHeightClearsMinimum48DpTouchTarget() {
        assertEquals(48.dp, resolveNavTabHeight(navHeight = 56.dp, internalPadding = 4.dp))
    }
}
