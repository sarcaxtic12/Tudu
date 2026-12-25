package com.hyder.tudu.app

import androidx.compose.runtime.Immutable

@Immutable
data class SharedDropdownState(
    val durationMinutes: Int? = null,
    val spendCategory: String? = null,
)
