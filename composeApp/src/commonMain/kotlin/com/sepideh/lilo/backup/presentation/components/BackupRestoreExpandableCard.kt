package com.sepideh.lilo.backup.presentation.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.sepideh.lilo.core.presentation.TextType
import com.sepideh.lilo.core.presentation.components.AppText
import com.sepideh.lilo.core.presentation.icons.LiloIcons
import com.sepideh.lilo.ui.theme.LiloExtendedTheme
import com.sepideh.lilo.ui.theme.LiloSize
import com.sepideh.lilo.ui.theme.LiloSpacing
import lilo.composeapp.generated.resources.*
import org.jetbrains.compose.resources.stringResource

private const val ExpansionDurationMillis = 300

@Composable
internal fun BackupRestoreExpandableCard(
    title: String,
    description: String,
    icon: ImageVector,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    val colors = LiloExtendedTheme.colors
    val expansionDescription = stringResource(
        if (expanded) Res.string.backup_card_expanded else Res.string.backup_card_collapsed,
    )
    val toggleLabel = stringResource(
        if (expanded) Res.string.backup_card_collapse else Res.string.backup_card_expand,
    )
    val rotation by animateFloatAsState(
        targetValue = if (expanded) -90f else 90f,
        animationSpec = tween(ExpansionDurationMillis),
        label = "backup-card-chevron",
    )
    // Chevron mirrors horizontally in RTL; reverse its rotation to keep down/up directions.
    val chevronRotation = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -rotation else rotation

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Column {
            Column(
                modifier = Modifier.fillMaxWidth()
                    .clickable(role = Role.Button, onClickLabel = toggleLabel, onClick = onToggle)
                    .semantics { stateDescription = expansionDescription }
                    .padding(LiloSpacing.Screen),
                verticalArrangement = Arrangement.spacedBy(LiloSpacing.Item),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().heightIn(min = LiloSize.TouchTarget),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(LiloSpacing.Item),
                ) {
                    Box(
                        modifier = Modifier.size(40.dp).background(colors.brand.copy(alpha = .07f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(icon, contentDescription = null, modifier = Modifier.size(23.dp), tint = colors.brand)
                    }
                    AppText(text = title, modifier = Modifier.weight(1f), textType = TextType.SectionTitle)
                    Icon(
                        imageVector = LiloIcons.Chevron,
                        contentDescription = null,
                        modifier = Modifier.size(LiloSize.SmallIcon).rotate(chevronRotation),
                        tint = colors.brand,
                    )
                }
                AppText(text = description, textType = TextType.Caption, color = colors.textSecondary)
            }
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(tween(ExpansionDurationMillis), expandFrom = Alignment.Top) +
                    fadeIn(tween(ExpansionDurationMillis)),
                exit = shrinkVertically(tween(ExpansionDurationMillis), shrinkTowards = Alignment.Top) +
                    fadeOut(tween(ExpansionDurationMillis)),
            ) {
                Column(Modifier.fillMaxWidth().padding(horizontal = LiloSpacing.Screen).padding(bottom = LiloSpacing.Screen)) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    // Keep a minimum area for empty sections while allowing populated sections to grow.
                    Column(
                        modifier = Modifier.fillMaxWidth().heightIn(min = LiloSpacing.Section * 2)
                            .padding(top = LiloSpacing.Item),
                        content = content,
                    )
                }
            }
        }
    }
}
