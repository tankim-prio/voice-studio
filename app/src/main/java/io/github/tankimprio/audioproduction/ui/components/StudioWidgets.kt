package io.github.tankimprio.audioproduction.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.tankimprio.audioproduction.R
import io.github.tankimprio.audioproduction.domain.project.WorkStatus
import io.github.tankimprio.audioproduction.ui.icons.StudioIcons
import io.github.tankimprio.audioproduction.ui.theme.CharacterColors
import io.github.tankimprio.audioproduction.ui.theme.CharacterInitialsText
import io.github.tankimprio.audioproduction.ui.theme.StudioTheme

/** Character avatar: initials in a circle (photos are optional and come later). */
@Composable
fun InitialsAvatar(initials: String, modifier: Modifier = Modifier, size: Int = 44, colorIndex: Int? = null) {
    // A character gets its own colour from its place in the project; other initials keep the theme colour.
    val fill = colorIndex?.let { CharacterColors[Math.floorMod(it, CharacterColors.size)] }
    Box(
        modifier = modifier
            .size(size.dp)
            .background(fill ?: MaterialTheme.colorScheme.primaryContainer, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            initials,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = if (fill != null) CharacterInitialsText else MaterialTheme.colorScheme.onPrimaryContainer,
            maxLines = 1,
        )
    }
}

/** Draft / In progress / Completed, shown as words (never colour alone). */
@Composable
fun StatusLabel(status: WorkStatus, modifier: Modifier = Modifier) {
    val (text, color) = when (status) {
        WorkStatus.DRAFT -> stringResource(R.string.status_draft) to MaterialTheme.colorScheme.onSurfaceVariant
        WorkStatus.IN_PROGRESS -> stringResource(R.string.status_in_progress) to StudioTheme.colors.warningText
        WorkStatus.COMPLETED -> stringResource(R.string.status_completed) to StudioTheme.colors.successText
    }
    Text(text, style = MaterialTheme.typography.labelMedium, color = color, modifier = modifier)
}

/** One entry of a three-dot menu. Destructive entries are red. */
data class MenuAction(
    val label: String,
    val icon: ImageVector,
    val destructive: Boolean = false,
    val onClick: () -> Unit,
)

@Composable
fun OverflowMenu(actions: List<MenuAction>, contentDescription: String) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(StudioIcons.More, contentDescription = contentDescription, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            actions.forEach { action ->
                val color = if (action.destructive) StudioTheme.colors.dangerText else MaterialTheme.colorScheme.onSurface
                DropdownMenuItem(
                    text = { Text(action.label, color = color) },
                    leadingIcon = { Icon(action.icon, contentDescription = null, tint = color) },
                    onClick = {
                        open = false
                        action.onClick()
                    },
                )
            }
        }
    }
}

/** Confirmation before deleting anything (blueprint: prevent accidental deletion). Delete is red. */
@Composable
fun ConfirmDeleteDialog(
    title: String,
    message: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    confirmText: String = stringResource(R.string.action_delete),
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(StudioIcons.Warning, contentDescription = null, tint = StudioTheme.colors.dangerText) },
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(confirmText, color = StudioTheme.colors.dangerText, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

/** Simple information dialog with one OK button. */
@Composable
fun InfoDialog(title: String, message: String, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_ok)) } },
    )
}

/** Bottom sheet that holds a small form; scrolls and stays above the keyboard. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FormSheet(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SectionTitle(title)
            content()
        }
    }
}

/** Text input with an optional error and a character counter. */
@Composable
fun StudioTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    error: String? = null,
    maxLength: Int? = null,
    singleLine: Boolean = true,
    minLines: Int = 1,
) {
    val supporting: (@Composable () -> Unit)? = when {
        error != null -> { { Text(error) } }
        maxLength != null -> { { Text("${value.length} / $maxLength") } }
        else -> null
    }
    OutlinedTextField(
        value = value,
        onValueChange = { new -> onValueChange(if (maxLength != null && new.length > maxLength) new.take(maxLength) else new) },
        label = { Text(label) },
        modifier = modifier.fillMaxWidth(),
        singleLine = singleLine,
        minLines = minLines,
        isError = error != null,
        supportingText = supporting,
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Sentences,
            imeAction = if (singleLine) ImeAction.Done else ImeAction.Default,
        ),
        shape = MaterialTheme.shapes.medium,
    )
}

/** A labelled group of chips where exactly one option is selected. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> SingleChoiceChips(
    label: String,
    options: List<T>,
    selected: T,
    optionLabel: @Composable (T) -> String,
    onSelect: (T) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            options.forEach { option ->
                StudioChip(text = optionLabel(option), selected = option == selected, onClick = { onSelect(option) })
            }
        }
    }
}

/** Chip with a check mark when selected (selection is not shown by colour alone). */
@Composable
fun StudioChip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val checkMark: (@Composable () -> Unit)? = if (selected) {
        { Icon(StudioIcons.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }
    } else {
        null
    }
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = checkMark,
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
            selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
        modifier = modifier,
    )
}

/** Up / down arrows for reordering; a disabled arrow at either end. */
@Composable
fun ReorderButtons(
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    itemName: String,
) {
    Row {
        IconButton(onClick = onMoveUp, enabled = canMoveUp) {
            Icon(StudioIcons.ArrowUp, contentDescription = stringResource(R.string.cd_move_up, itemName))
        }
        IconButton(onClick = onMoveDown, enabled = canMoveDown) {
            Icon(StudioIcons.ArrowDown, contentDescription = stringResource(R.string.cd_move_down, itemName))
        }
    }
}

/** Header row with a section title and an optional action on the right. */
@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        SectionTitle(title, Modifier.weight(1f))
        action?.invoke()
    }
}
