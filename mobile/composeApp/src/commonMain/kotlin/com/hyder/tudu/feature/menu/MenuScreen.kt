package com.hyder.tudu.feature.menu

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.hyder.tudu.core.designsystem.AppTheme
import com.hyder.tudu.core.designsystem.PillAnimationPreset
import com.hyder.tudu.core.designsystem.TuduGroupedCard
import com.hyder.tudu.core.designsystem.TuduIcon
import com.hyder.tudu.core.designsystem.TuduIconGlyph
import com.hyder.tudu.core.designsystem.TuduPill
import com.hyder.tudu.core.designsystem.TuduPillSize
import com.hyder.tudu.core.designsystem.TuduPillVariant
import com.hyder.tudu.core.designsystem.TuduSettingsRow
import com.hyder.tudu.core.designsystem.matteSurface
import com.hyder.tudu.core.designsystem.tabular

/**
 * Menu Hub Root Screen (13_menu):
 * - Sticky header: `Menu` (`headlineLg`), version badge (`monoSm`), and `Backup` pill.
 * - Clickable Profile card with decoded avatar or initials monogram fallback.
 * - Directory (`Account`, `Preferences`, `Settings`) reacting dynamically to `state.menuStyle`.
 */
@Composable
fun MenuScreen(
    state: MenuUiState,
    onOpenRoute: (MenuRoute) -> Unit,
    onTriggerServerBackup: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AppTheme.colors

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.bgCanvas),
    ) {
        // Sticky Header
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.bgCanvas)
                .statusBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = AppTheme.spacing.pageHorizontal, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicText(
                    text = "Menu",
                    style = AppTheme.typography.headlineLg.copy(color = colors.textPrimary),
                )

                TuduPill(
                    onClick = onTriggerServerBackup,
                    size = TuduPillSize.MD,
                    variant = TuduPillVariant.GLASS,
                    leadingGlyph = TuduIconGlyph.DOWNLOAD,
                    label = if (state.backupInProgress) "Backing up..." else "Backup",
                    enabled = !state.backupInProgress,
                    animationPreset = PillAnimationPreset.POP,
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(colors.borderHairline),
            )
        }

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
            // Clickable Profile Card
            item(key = "menu_profile_card") {
                val interactionSource = remember { MutableInteractionSource() }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .matteSurface(
                            shape = AppTheme.shapes.card,
                            containerColor = colors.bgSurface1,
                            borderColor = colors.borderOutline,
                        )
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            role = Role.Button,
                            onClick = { onOpenRoute(MenuRoute.PROFILE) },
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
                            displayName = state.resolvedDisplayName,
                            avatarDataUri = state.avatarDataUri,
                            size = 48.dp,
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                BasicText(
                                    text = state.resolvedDisplayName,
                                    style = AppTheme.typography.titleMd.copy(color = colors.textPrimary),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(colors.sageContainer, CircleShape)
                                        .padding(horizontal = 8.dp, vertical = 2.dp),
                                ) {
                                    BasicText(
                                        text = "Profile",
                                        style = AppTheme.typography.labelSm.copy(color = colors.sagePositive),
                                    )
                                }
                            }
                            BasicText(
                                text = "${state.resolvedHandle} · Local-first workspace",
                                style = AppTheme.typography.monoSm.copy(color = colors.textMuted),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    TuduIcon(
                        glyph = TuduIconGlyph.CHEVRON_RIGHT,
                        tint = colors.textMuted,
                        size = 20.dp,
                    )
                }
            }

            // Directory reacting dynamically to MenuDensityStyle
            item(key = "menu_directory") {
                TuduGroupedCard(
                    densityStyle = state.menuStyle,
                    sectionTitle = "Menu",
                ) {
                    TuduSettingsRow(
                        title = "Account",
                        subtitle = "Local storage, backup & workspace reset",
                        leadingGlyph = TuduIconGlyph.USER,
                        densityStyle = state.menuStyle,
                        onClick = { onOpenRoute(MenuRoute.ACCOUNT) },
                        trailing = {
                            TuduIcon(
                                glyph = TuduIconGlyph.CHEVRON_RIGHT,
                                tint = colors.textMuted,
                                size = 18.dp,
                            )
                        },
                    )
                    TuduSettingsRow(
                        title = "Self-Hosted Setup",
                        subtitle = "Server URL, auth token & sync",
                        leadingGlyph = TuduIconGlyph.SYNC,
                        densityStyle = state.menuStyle,
                        showTopDivider = true,
                        onClick = { onOpenRoute(MenuRoute.SELF_HOSTED_SETUP) },
                        trailing = {
                            TuduIcon(
                                glyph = TuduIconGlyph.CHEVRON_RIGHT,
                                tint = colors.textMuted,
                                size = 18.dp,
                            )
                        },
                    )
                    if (state.isServerConnected) {
                        TuduSettingsRow(
                            title = "Server Controls",
                            subtitle = "Live telemetry, fan, services & power",
                            leadingGlyph = TuduIconGlyph.SLIDERS,
                            densityStyle = state.menuStyle,
                            showTopDivider = true,
                            onClick = { onOpenRoute(MenuRoute.SERVER_CONTROLS) },
                            trailing = {
                                TuduIcon(
                                    glyph = TuduIconGlyph.CHEVRON_RIGHT,
                                    tint = colors.textMuted,
                                    size = 18.dp,
                                )
                            },
                        )
                    }
                    TuduSettingsRow(
                        title = "Preferences",
                        subtitle = "Tasks reminders, priority & focus defaults",
                        leadingGlyph = TuduIconGlyph.TUNE,
                        densityStyle = state.menuStyle,
                        showTopDivider = true,
                        onClick = { onOpenRoute(MenuRoute.PREFERENCES) },
                        trailing = {
                            TuduIcon(
                                glyph = TuduIconGlyph.CHEVRON_RIGHT,
                                tint = colors.textMuted,
                                size = 18.dp,
                            )
                        },
                    )
                    TuduSettingsRow(
                        title = "Settings",
                        subtitle = "Menu style, surface theme & haptics",
                        leadingGlyph = TuduIconGlyph.SETTINGS,
                        densityStyle = state.menuStyle,
                        showTopDivider = true,
                        onClick = { onOpenRoute(MenuRoute.SETTINGS) },
                        trailing = {
                            TuduIcon(
                                glyph = TuduIconGlyph.CHEVRON_RIGHT,
                                tint = colors.textMuted,
                                size = 18.dp,
                            )
                        },
                    )
                    TuduSettingsRow(
                        title = "Check updates",
                        subtitle = if (state.availableUpdate != null) {
                            "Update v${state.availableUpdate.version} available · View changelog"
                        } else {
                            "Version ${state.appVersion} · Changelogs & downloads"
                        },
                        leadingGlyph = TuduIconGlyph.DOWNLOAD,
                        densityStyle = state.menuStyle,
                        showTopDivider = true,
                        onClick = { onOpenRoute(MenuRoute.UPDATES) },
                        trailing = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (state.availableUpdate != null) {
                                    Box(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(colors.slateContainer, CircleShape)
                                            .padding(horizontal = 8.dp, vertical = 2.dp),
                                    ) {
                                        BasicText(
                                            text = "New",
                                            style = AppTheme.typography.labelSm.copy(color = colors.slateFocus),
                                        )
                                    }
                                }
                                TuduIcon(
                                    glyph = TuduIconGlyph.CHEVRON_RIGHT,
                                    tint = colors.textMuted,
                                    size = 18.dp,
                                )
                            }
                        },
                    )
                }
            }

            // Centered subtle version footer
            item(key = "menu_version_footer") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        text = "Tudu ${state.appVersion}",
                        style = AppTheme.typography.monoSm.tabular().copy(color = colors.textMuted),
                    )
                }
            }
        }
    }
}

@Composable
internal fun MenuAvatarBox(
    displayName: String,
    avatarDataUri: String?,
    size: Dp = 48.dp,
    modifier: Modifier = Modifier,
) {
    val colors = AppTheme.colors
    val bitmap = remember(avatarDataUri) { decodeAvatarImageBitmap(avatarDataUri) }
    val shape = AppTheme.shapes.subRow

    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(colors.bgSurface2, shape)
            .border(1.dp, colors.borderOutline, shape),
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = "$displayName avatar",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            BasicText(
                text = computeProfileInitials(displayName),
                style = AppTheme.typography.titleMd.copy(color = colors.textPrimary),
            )
        }
    }
}

@Composable
internal fun MenuSubScreenHeader(
    title: String,
    onBack: () -> Unit,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val colors = AppTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.bgCanvas)
            .statusBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = AppTheme.spacing.pageHorizontal, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f),
            ) {
                TuduPill(
                    onClick = onBack,
                    size = TuduPillSize.MD,
                    variant = TuduPillVariant.GLASS,
                    leadingGlyph = TuduIconGlyph.ARROW_LEFT,
                    contentDescription = "Back to Menu",
                )
                BasicText(
                    text = title,
                    style = AppTheme.typography.headlineLg.copy(color = colors.textPrimary),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (trailing != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    content = trailing,
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(colors.borderHairline),
        )
    }
}
