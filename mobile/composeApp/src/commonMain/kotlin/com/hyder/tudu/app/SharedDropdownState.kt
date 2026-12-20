package com.hyder.tudu.app

import androidx.compose.runtime.Immutable
import com.hyder.tudu.shared.TaskPriority

enum class ComposerMode {
    BASIC,
    ADVANCED,
}

@Immutable
data class SharedDropdownState(
    val priority: TaskPriority? = null,
    val durationMinutes: Int? = null,
    val spendCategory: String? = null,
    val composerMode: ComposerMode = ComposerMode.BASIC,
)
