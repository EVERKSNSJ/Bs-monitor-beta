package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AltRoute
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.ClashAutoSwitchSettings
import com.example.data.model.ClashConnectionUiState
import com.example.data.model.ClashLastSwitchEvent
import com.example.data.model.ClashProxyGroup
import com.example.data.model.ClashSwitchRule
import com.example.data.model.ClashSwitchTarget
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalTelemetryColors

private val DEBOUNCE_OPTIONS = listOf(1 to "1×", 2 to "2×", 3 to "3×")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ClashMiSettingsCard(
    clashSettings: ClashAutoSwitchSettings,
    connectionState: ClashConnectionUiState,
    lastSwitchEvent: ClashLastSwitchEvent?,
    isTestingSwitch: Boolean,
    onUpdateEnabled: (Boolean) -> Unit,
    onSaveConnection: (String, String) -> Unit,
    onFetchGroups: (String, String) -> Unit,
    onUpdateDebounceCount: (Int) -> Unit,
    onUpdateCloseConnections: (Boolean) -> Unit,
    onUpdateSwitchNormalOnWifi: (Boolean) -> Unit,
    onAddOrUpdateRule: (ClashSwitchRule) -> Unit,
    onRemoveRule: (String) -> Unit,
    onTestSwitch: (ClashSwitchTarget) -> Unit,
    modifier: Modifier = Modifier,
) {
    val telemetry = LocalTelemetryColors.current
    var apiUrlInput by remember { mutableStateOf(clashSettings.apiUrl) }
    var secretInput by remember { mutableStateOf(clashSettings.secret) }
    var showSecret by remember { mutableStateOf(false) }
    var urlError by remember { mutableStateOf(false) }
    var showAddRuleDialog by remember { mutableStateOf(false) }

    LaunchedEffect(clashSettings.apiUrl) {
        apiUrlInput = clashSettings.apiUrl
        urlError = false
    }
    LaunchedEffect(clashSettings.secret) {
        secretInput = clashSettings.secret
    }

    val loadedGroups: List<ClashProxyGroup> = when (connectionState) {
        is ClashConnectionUiState.Connected -> connectionState.groups
        else -> emptyList()
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (clashSettings.enabled) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            } else {
                telemetry.cardBorder
            },
        ),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.AltRoute,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.clash_section_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Master Enable Switch
            ClashSwitchRow(
                title = stringResource(R.string.clash_enable_title),
                description = stringResource(R.string.clash_enable_desc),
                checked = clashSettings.enabled,
                onCheckedChange = onUpdateEnabled,
                switchTag = "clash_enabled_switch",
            )

            AnimatedVisibility(
                visible = clashSettings.enabled || clashSettings.rules.isNotEmpty() || connectionState !is ClashConnectionUiState.Idle,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically(),
            ) {
                Column {
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 12.dp),
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )

                    // External Controller URL
                    OutlinedTextField(
                        value = apiUrlInput,
                        onValueChange = {
                            apiUrlInput = it
                            urlError = false
                        },
                        label = { Text(stringResource(R.string.clash_api_url_label)) },
                        placeholder = { Text(stringResource(R.string.clash_api_url_hint)) },
                        singleLine = true,
                        isError = urlError,
                        supportingText = if (urlError) {
                            { Text(stringResource(R.string.clash_error_invalid_url)) }
                        } else {
                            null
                        },
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                        ),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("clash_api_url_input"),
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    // Optional Secret
                    OutlinedTextField(
                        value = secretInput,
                        onValueChange = { secretInput = it },
                        label = { Text(stringResource(R.string.clash_secret_label)) },
                        placeholder = { Text(stringResource(R.string.clash_secret_hint)) },
                        singleLine = true,
                        visualTransformation = if (showSecret) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        trailingIcon = {
                            IconButton(onClick = { showSecret = !showSecret }) {
                                Icon(
                                    imageVector = if (showSecret) {
                                        Icons.Rounded.VisibilityOff
                                    } else {
                                        Icons.Rounded.Visibility
                                    },
                                    contentDescription = stringResource(R.string.clash_secret_label),
                                )
                            }
                        },
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("clash_secret_input"),
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    // Connect & Fetch Selector Groups button
                    FilledTonalButton(
                        onClick = {
                            if (ClashAutoSwitchSettings.isValidApiUrl(apiUrlInput)) {
                                urlError = false
                                val normalized = ClashAutoSwitchSettings.normalizeApiUrl(apiUrlInput)
                                apiUrlInput = normalized
                                onSaveConnection(normalized, secretInput)
                                onFetchGroups(normalized, secretInput)
                            } else {
                                urlError = true
                            }
                        },
                        enabled = connectionState !is ClashConnectionUiState.Loading,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("clash_fetch_groups_button"),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        if (connectionState is ClashConnectionUiState.Loading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.clash_status_connecting))
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Link,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.clash_action_fetch_groups),
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }

                    // Connection Result Banner
                    when (connectionState) {
                        is ClashConnectionUiState.Connected -> {
                            Spacer(modifier = Modifier.height(8.dp))
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = telemetry.signalClearContainer,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        tint = telemetry.signalClear,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "${connectionState.coreVersion} · найдено Selector-групп: ${connectionState.groups.size}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = telemetry.signalClear,
                                    )
                                }
                            }
                        }
                        is ClashConnectionUiState.Error -> {
                            Spacer(modifier = Modifier.height(8.dp))
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = telemetry.signalOfflineContainer,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.Top,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ErrorOutline,
                                        contentDescription = null,
                                        tint = telemetry.signalOffline,
                                        modifier = Modifier
                                            .padding(top = 2.dp)
                                            .size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = connectionState.message,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = telemetry.signalOffline,
                                    )
                                }
                            }
                        }
                        else -> Unit
                    }

                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 12.dp),
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )

                    // Group Rules Section
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.clash_rules_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        TextButton(
                            onClick = { showAddRuleDialog = true },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("clash_add_rule_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(stringResource(R.string.clash_action_add_rule))
                        }
                    }

                    if (clashSettings.rules.isEmpty()) {
                        Text(
                            text = stringResource(R.string.clash_rules_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            clashSettings.rules.forEach { rule ->
                                ClashRuleRow(
                                    rule = rule,
                                    onDelete = { onRemoveRule(rule.groupName) },
                                )
                            }
                        }
                    }

                    // Manual Test Switch Buttons
                    if (clashSettings.rules.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = { onTestSwitch(ClashSwitchTarget.NORMAL) },
                                enabled = !isTestingSwitch,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("clash_test_normal_button"),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.clash_test_normal),
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            OutlinedButton(
                                onClick = { onTestSwitch(ClashSwitchTarget.WHITELIST) },
                                enabled = !isTestingSwitch,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("clash_test_bs_button"),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.clash_test_bs),
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    lastSwitchEvent?.let { event ->
                        Spacer(modifier = Modifier.height(8.dp))
                        val color = if (event.success) telemetry.signalClear else telemetry.signalOffline
                        Text(
                            text = "${event.summary} · ${formatTimeFull(event.timestampMs)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = color,
                        )
                    }

                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 12.dp),
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )

                    // Debounce threshold
                    Text(
                        text = stringResource(R.string.clash_debounce_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = stringResource(R.string.clash_debounce_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        DEBOUNCE_OPTIONS.forEach { (count, label) ->
                            FilterChip(
                                selected = clashSettings.debounceCount == count,
                                onClick = { onUpdateDebounceCount(count) },
                                label = { Text(label) },
                                modifier = Modifier.testTag("clash_debounce_chip_$count"),
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    ClashSwitchRow(
                        title = stringResource(R.string.clash_close_conn_title),
                        description = stringResource(R.string.clash_close_conn_desc),
                        checked = clashSettings.closeConnectionsOnSwitch,
                        onCheckedChange = onUpdateCloseConnections,
                        switchTag = "clash_close_conn_switch",
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    ClashSwitchRow(
                        title = stringResource(R.string.clash_wifi_normal_title),
                        description = stringResource(R.string.clash_wifi_normal_desc),
                        checked = clashSettings.switchToNormalOnWifi,
                        onCheckedChange = onUpdateSwitchNormalOnWifi,
                        switchTag = "clash_wifi_normal_switch",
                    )

                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 12.dp),
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )

                    // Setup Guide
                    Text(
                        text = stringResource(R.string.clash_guide_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.clash_guide_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    if (showAddRuleDialog) {
        AddClashRuleDialog(
            availableGroups = loadedGroups,
            onSave = { rule ->
                onAddOrUpdateRule(rule)
                showAddRuleDialog = false
            },
            onDismiss = { showAddRuleDialog = false },
        )
    }
}

@Composable
fun ClashMiLiveStatusCard(
    clashSettings: ClashAutoSwitchSettings,
    activeMode: ClashSwitchTarget?,
    lastEvent: ClashLastSwitchEvent?,
    isTestingSwitch: Boolean,
    onManualSwitch: (ClashSwitchTarget) -> Unit,
    modifier: Modifier = Modifier,
) {
    val telemetry = LocalTelemetryColors.current
    val (modeLabel, accent, bg) = when (activeMode) {
        ClashSwitchTarget.NORMAL -> Triple(
            stringResource(R.string.clash_mode_normal),
            telemetry.signalClear,
            telemetry.signalClearContainer,
        )
        ClashSwitchTarget.WHITELIST -> Triple(
            stringResource(R.string.clash_mode_bs),
            telemetry.signalBlocked,
            telemetry.signalBlockedContainer,
        )
        null -> Triple(
            stringResource(R.string.clash_mode_waiting),
            telemetry.signalStandby,
            telemetry.signalStandbyContainer,
        )
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("clash_live_status_card"),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.AltRoute,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.clash_live_card_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = bg,
                ) {
                    Text(
                        text = modeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = accent,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = lastEvent?.let {
                    "${it.summary} · ${formatTimeFull(it.timestampMs)}"
                } ?: "Настроено правил: ${clashSettings.rules.size} · антидребезг ${clashSettings.debounceCount}×",
                style = MaterialTheme.typography.bodySmall,
                color = if (lastEvent?.success == false) {
                    telemetry.signalOffline
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )

            if (clashSettings.rules.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilledTonalButton(
                        onClick = { onManualSwitch(ClashSwitchTarget.NORMAL) },
                        enabled = !isTestingSwitch,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("monitor_clash_normal_button"),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Sync,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.clash_mode_normal),
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    FilledTonalButton(
                        onClick = { onManualSwitch(ClashSwitchTarget.WHITELIST) },
                        enabled = !isTestingSwitch,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("monitor_clash_bs_button"),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AltRoute,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.clash_mode_bs),
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ClashRuleRow(
    rule: ClashSwitchRule,
    onDelete: () -> Unit,
) {
    val telemetry = LocalTelemetryColors.current
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, telemetry.cardBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = rule.groupName,
                    style = MaterialTheme.typography.titleSmall,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Нет БС → ${rule.normalProxy}",
                    style = MaterialTheme.typography.bodySmall,
                    color = telemetry.signalClear,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "Есть БС → ${rule.whitelistProxy}",
                    style = MaterialTheme.typography.bodySmall,
                    color = telemetry.signalBlocked,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier.testTag("clash_delete_rule_${rule.groupName}"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Удалить правило ${rule.groupName}",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddClashRuleDialog(
    availableGroups: List<ClashProxyGroup>,
    onSave: (ClashSwitchRule) -> Unit,
    onDismiss: () -> Unit,
) {
    var groupName by remember {
        mutableStateOf(availableGroups.firstOrNull()?.name.orEmpty())
    }
    val selectedGroup = remember(groupName, availableGroups) {
        availableGroups.firstOrNull { it.name == groupName }
    }
    val candidateNodes = selectedGroup?.all.orEmpty()

    var normalProxy by remember(selectedGroup) {
        mutableStateOf(selectedGroup?.current?.ifEmpty { candidateNodes.firstOrNull().orEmpty() }.orEmpty())
    }
    var whitelistProxy by remember(selectedGroup) {
        mutableStateOf(
            candidateNodes.firstOrNull { it != normalProxy } ?: candidateNodes.firstOrNull().orEmpty()
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.clash_dialog_add_title),
                style = MaterialTheme.typography.titleMedium,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (availableGroups.isNotEmpty()) {
                    DropdownOrEditableField(
                        label = stringResource(R.string.clash_field_group),
                        value = groupName,
                        options = availableGroups.map { it.name },
                        onValueChange = { groupName = it },
                        testTag = "clash_dialog_group_input",
                    )
                } else {
                    OutlinedTextField(
                        value = groupName,
                        onValueChange = { groupName = it },
                        label = { Text(stringResource(R.string.clash_field_group)) },
                        placeholder = { Text("Например: AI или YouTube") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("clash_dialog_group_input"),
                    )
                }

                if (candidateNodes.isNotEmpty()) {
                    DropdownOrEditableField(
                        label = stringResource(R.string.clash_field_normal_node),
                        value = normalProxy,
                        options = candidateNodes,
                        onValueChange = { normalProxy = it },
                        testTag = "clash_dialog_normal_input",
                    )
                    DropdownOrEditableField(
                        label = stringResource(R.string.clash_field_bs_node),
                        value = whitelistProxy,
                        options = candidateNodes,
                        onValueChange = { whitelistProxy = it },
                        testTag = "clash_dialog_bs_input",
                    )
                } else {
                    OutlinedTextField(
                        value = normalProxy,
                        onValueChange = { normalProxy = it },
                        label = { Text(stringResource(R.string.clash_field_normal_node)) },
                        placeholder = { Text("Имя узла для обычной сети") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("clash_dialog_normal_input"),
                    )
                    OutlinedTextField(
                        value = whitelistProxy,
                        onValueChange = { whitelistProxy = it },
                        label = { Text(stringResource(R.string.clash_field_bs_node)) },
                        placeholder = { Text("Имя узла для обхода БС") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("clash_dialog_bs_input"),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        ClashSwitchRule(
                            groupName = groupName.trim(),
                            normalProxy = normalProxy.trim(),
                            whitelistProxy = whitelistProxy.trim(),
                        )
                    )
                },
                enabled = groupName.isNotBlank() && normalProxy.isNotBlank() && whitelistProxy.isNotBlank(),
                modifier = Modifier.testTag("clash_dialog_save_button"),
            ) {
                Text(stringResource(R.string.clash_action_save_rule))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DropdownOrEditableField(
    label: String,
    value: String,
    options: List<String>,
    onValueChange: (String) -> Unit,
    testTag: String,
) {
    var expanded by remember { mutableStateOf(false) }

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = !expanded },
    ) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text(label) },
            singleLine = true,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .menuAnchor(MenuAnchorType.PrimaryEditable, enabled = true)
                .fillMaxWidth()
                .testTag(testTag),
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = option,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    onClick = {
                        onValueChange(option)
                        expanded = false
                    },
                )
            }
        }
    }
}

@Composable
private fun ClashSwitchRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    switchTag: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(switchTag),
        )
    }
}
