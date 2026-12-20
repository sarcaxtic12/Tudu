package com.hyder.tudu.feature.menu

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.hyder.tudu.core.designsystem.AppTheme
import com.hyder.tudu.core.designsystem.PillAnimationPreset
import com.hyder.tudu.core.designsystem.TuduGroupedCard
import com.hyder.tudu.core.designsystem.TuduPill
import com.hyder.tudu.core.designsystem.TuduPillSize
import com.hyder.tudu.core.designsystem.TuduPillVariant
import com.hyder.tudu.core.designsystem.TuduTextField
import com.hyder.tudu.core.designsystem.matteSurface

/**
 * Menu Profile Screen (15_menu_profile):
 * - Sticky header: Back arrow, `Profile`, `Save` primary pill.
 * - Avatar card with `Change` pill launching platform compressed avatar picker.
 * - `Identity` card: Display name, Workspace handle (`monoSm`), Focus role.
 */
@Composable
fun MenuProfileScreen(
    state: MenuUiState,
    onSaveProfile: (displayName: String, workspaceHandle: String, focusRole: String) -> Unit,
    onPickAvatar: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AppTheme.colors
    val backState = rememberNavigationEventState(NavigationEventInfo.None)
    NavigationBackHandler(
        state = backState,
        isBackEnabled = true,
        onBackCompleted = onBack,
    )

    var displayNameDraft by remember { mutableStateOf(state.displayName) }
    var handleDraft by remember { mutableStateOf(state.workspaceHandle) }
    var roleDraft by remember { mutableStateOf(state.focusRole) }

    LaunchedEffect(state.displayName, state.workspaceHandle, state.focusRole) {
        if (displayNameDraft.isEmpty() && state.displayName.isNotEmpty()) {
            displayNameDraft = state.displayName
        }
        if (handleDraft.isEmpty() && state.workspaceHandle.isNotEmpty()) {
            handleDraft = state.workspaceHandle
        }
        if (roleDraft.isEmpty() && state.focusRole.isNotEmpty()) {
            roleDraft = state.focusRole
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.bgCanvas),
    ) {
        MenuSubScreenHeader(
            title = "Profile",
            onBack = onBack,
            trailing = {
                TuduPill(
                    onClick = {
                        onSaveProfile(displayNameDraft, handleDraft, roleDraft)
                        onBack()
                    },
                    size = TuduPillSize.MD,
                    variant = TuduPillVariant.PRIMARY,
                    label = "Save",
                    animationPreset = PillAnimationPreset.POP,
                )
            },
        )

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(
                start = AppTheme.spacing.pageHorizontal,
                end = AppTheme.spacing.pageHorizontal,
                top = 16.dp,
                bottom = 124.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            // Avatar Card
            item(key = "profile_avatar_card") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .matteSurface(
                            shape = AppTheme.shapes.card,
                            containerColor = colors.bgSurface1,
                            borderColor = colors.borderHairline,
                        )
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        MenuAvatarBox(
                            displayName = displayNameDraft.ifBlank { state.resolvedDisplayName },
                            avatarDataUri = state.avatarDataUri,
                            size = 56.dp,
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            BasicText(
                                text = displayNameDraft.trim().ifEmpty { state.resolvedDisplayName },
                                style = AppTheme.typography.titleMd.copy(color = colors.textPrimary),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val previewHandle = handleDraft.trim().let {
                                when {
                                    it.isEmpty() -> state.resolvedHandle
                                    it.startsWith("@") -> it
                                    else -> "@$it"
                                }
                            }
                            BasicText(
                                text = previewHandle,
                                style = AppTheme.typography.monoSm.copy(color = colors.textMuted),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    TuduPill(
                        onClick = onPickAvatar,
                        size = TuduPillSize.SM,
                        variant = TuduPillVariant.TONAL,
                        outlineColor = colors.borderOutline,
                        label = if (state.avatarPickingInProgress) "Loading..." else "Change",
                        enabled = !state.avatarPickingInProgress,
                    )
                }
            }

            // Identity Form Card
            item(key = "profile_identity_card") {
                TuduGroupedCard(sectionTitle = "Identity") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        BasicText(
                            text = "Display name",
                            style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
                        )
                        TuduTextField(
                            value = displayNameDraft,
                            onValueChange = { displayNameDraft = it },
                            placeholder = "Alex Chen",
                            singleLine = true,
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(colors.borderHairline),
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        BasicText(
                            text = "Workspace handle",
                            style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
                        )
                        TuduTextField(
                            value = handleDraft,
                            onValueChange = { handleDraft = it },
                            placeholder = "@alexchen",
                            singleLine = true,
                            tabularNumerals = true,
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(colors.borderHairline),
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        BasicText(
                            text = "Focus role",
                            style = AppTheme.typography.labelSm.copy(color = colors.textMuted),
                        )
                        TuduTextField(
                            value = roleDraft,
                            onValueChange = { roleDraft = it },
                            placeholder = "CS Undergrad · Fall Term",
                            singleLine = true,
                        )
                    }
                }
            }
        }
    }
}
