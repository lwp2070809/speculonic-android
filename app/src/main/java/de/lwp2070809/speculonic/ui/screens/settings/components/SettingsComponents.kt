package de.lwp2070809.speculonic.ui.screens.settings.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import de.lwp2070809.speculonic.ui.components.BindTopBar
import de.lwp2070809.speculonic.ui.components.TopBarState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import de.lwp2070809.speculonic.ui.composition.LocalMiniPlayerBottomInset
import de.lwp2070809.speculonic.ui.screens.settings.SettingsConstants

@Composable
fun SettingsPageColumn(
    modifier: Modifier = Modifier,
    horizontalPadding: Dp = 0.dp,
    topPadding: Dp = SettingsConstants.PAGE_PADDING,
    content: @Composable ColumnScope.() -> Unit
) {
    val bottomPadding = SettingsConstants.PAGE_PADDING + LocalMiniPlayerBottomInset.current
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = horizontalPadding, end = horizontalPadding, top = topPadding, bottom = bottomPadding),
        content = content
    )
}

@Composable
fun SettingsSectionHeader(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.titleSmall,
    fontWeight: FontWeight? = null,
    padding: PaddingValues = PaddingValues(
        horizontal = SettingsConstants.PAGE_PADDING,
        vertical = SettingsConstants.SPACER_HEIGHT_MEDIUM
    )
) {
    Text(
        text = text,
        style = style,
        fontWeight = fontWeight,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(padding)
    )
}

@Composable
fun SettingsSwitchItem(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
    enabled: Boolean = true,
    isSubItem: Boolean = false
) {
    val itemModifier = modifier
        .then(if (isSubItem) Modifier.padding(start = SettingsConstants.SUB_ITEM_PADDING) else Modifier)
        .then(if (!enabled) Modifier.alpha(0.38f) else Modifier)
    ListItem(
        modifier = itemModifier,
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        supportingContent = description?.let { { Text(it) } },
        trailingContent = {
            Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
        }
    ) { Text(title) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> SettingsDropdown(
    label: String,
    selectedOption: T,
    options: List<Pair<T, String>>,
    onOptionSelected: (T) -> Unit,
    modifier: Modifier = Modifier,
    fallbackLabel: String = ""
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedText = options.find { it.first == selectedOption }?.second ?: fallbackLabel

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = !expanded },
        modifier = modifier.fillMaxWidth()
    ) {
        OutlinedTextField(
            value = selectedText,
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors(),
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, true)
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { (value, text) ->
                DropdownMenuItem(
                    text = { Text(text) },
                    onClick = {
                        onOptionSelected(value)
                        expanded = false
                    },
                    contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding
                )
            }
        }
    }
}

@Composable
fun BindSettingsTopBar(
    topBarState: TopBarState,
    title: String,
    actions: @Composable RowScope.() -> Unit = {},
    showSearch: Boolean = false,
    showBack: Boolean = true
) = BindTopBar(
    topBarState = topBarState,
    title = title,
    actions = actions,
    showSearch = showSearch,
    showBack = showBack
)
