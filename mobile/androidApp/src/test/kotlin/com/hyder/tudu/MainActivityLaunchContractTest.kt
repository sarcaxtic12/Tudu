package com.hyder.tudu

import androidx.activity.ComponentActivity
import androidx.navigationevent.NavigationEventDispatcherOwner
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Regression guard for the Android cold-launch crash where `NavigationBackHandler`
 * threw `IllegalStateException: No NavigationEventDispatcher was provided via
 * LocalNavigationEventDispatcherOwner` because `androidx.activity` < 1.12 did not
 * implement [NavigationEventDispatcherOwner] on [ComponentActivity].
 */
class MainActivityLaunchContractTest {

    @Test
    fun mainActivityImplementsNavigationEventDispatcherOwner() {
        assertTrue(
            NavigationEventDispatcherOwner::class.java.isAssignableFrom(MainActivity::class.java),
            "MainActivity must implement NavigationEventDispatcherOwner so Compose " +
                "NavigationBackHandler receives LocalNavigationEventDispatcherOwner on first frame.",
        )
    }

    @Test
    fun componentActivityProvidesNavigationEventDispatcherOwnerContract() {
        assertTrue(
            NavigationEventDispatcherOwner::class.java.isAssignableFrom(ComponentActivity::class.java),
            "androidx.activity ComponentActivity must implement NavigationEventDispatcherOwner.",
        )
    }
}
