package com.triptogether.feature.expense

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.triptogether.core.domain.model.ExpenseCategory
import com.triptogether.core.domain.model.Member
import com.triptogether.core.domain.model.Money
import com.triptogether.core.domain.model.SplitMode
import com.triptogether.core.ui.theme.TripTogetherTheme
import kotlinx.coroutines.launch
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.toLocalDateTime
import java.time.format.DateTimeFormatter

/** S09 — the most important screen. All split maths comes from domain ExpenseSplitter; never recompute here. */
@Composable
fun ExpenseEditorScreen(
    onDone: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ExpenseEditorViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                ExpenseEditorEvent.Saved -> onDone()
                is ExpenseEditorEvent.Error ->
                    snackbarHostState.showSnackbar(context.getString(event.messageResId))
            }
        }
    }

    // The system photo picker needs no permission on any supported API level.
    val pickLauncher =
        rememberLauncherForActivityResult(
            ActivityResultContracts.PickMultipleVisualMedia(MAX_SLIPS),
        ) { uris -> if (uris.isNotEmpty()) viewModel.onSlipsPicked(uris) }

    // Ask for the camera when the user actually reaches for it, never on screen entry.
    // A denial degrades to the gallery instead of blocking the save (cf. MeetupScreen).
    val cameraPermissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                viewModel.onOpenCamera()
            } else {
                scope.launch {
                    snackbarHostState.showSnackbar(
                        context.getString(R.string.expense_editor_camera_denied),
                    )
                }
            }
        }

    val requestCamera = {
        val granted =
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        if (granted) viewModel.onOpenCamera() else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
    }

    ExpenseEditorContent(
        uiState = uiState,
        snackbarHostState = snackbarHostState,
        callbacks =
            ExpenseEditorCallbacks(
                onTitleChange = viewModel::onTitleChange,
                onCategoryChange = viewModel::onCategoryChange,
                onTotalChange = viewModel::onTotalChange,
                onPaidByChange = viewModel::onPaidByChange,
                onDateChange = viewModel::onDateChange,
                onTimeChange = viewModel::onTimeChange,
                onSplitModeChange = viewModel::onSplitModeChange,
                onMemberToggle = viewModel::onMemberToggle,
                onAmountChange = viewModel::onAmountChange,
                onWeightChange = viewModel::onWeightChange,
                onDistributeRemainder = viewModel::distributeRemainder,
                onApplyServiceCharge = viewModel::applyServiceCharge,
                onOpenCamera = requestCamera,
                onCloseCamera = viewModel::onCloseCamera,
                onPickSlips = { pickLauncher.launch(PickVisualMediaRequest(ImageOnly)) },
                onSlipCaptured = viewModel::onSlipCaptured,
                onSlipRemove = viewModel::onSlipRemove,
                onSlipRetry = viewModel::onSlipRetry,
                onSave = viewModel::save,
                onBack = onBack,
            ),
        modifier = modifier,
    )
}

/** Bundled callbacks keep the stateless composable's parameter list sane. */
data class ExpenseEditorCallbacks(
    val onTitleChange: (String) -> Unit,
    val onCategoryChange: (ExpenseCategory) -> Unit,
    val onTotalChange: (String) -> Unit,
    val onPaidByChange: (String) -> Unit,
    val onDateChange: (LocalDate) -> Unit,
    val onTimeChange: (LocalTime?) -> Unit,
    val onSplitModeChange: (SplitMode) -> Unit,
    val onMemberToggle: (String) -> Unit,
    val onAmountChange: (String, String) -> Unit,
    val onWeightChange: (String, Int) -> Unit,
    val onDistributeRemainder: () -> Unit,
    val onApplyServiceCharge: () -> Unit,
    val onOpenCamera: () -> Unit,
    val onCloseCamera: () -> Unit,
    val onPickSlips: () -> Unit,
    val onSlipCaptured: (ByteArray, Int) -> Unit,
    val onSlipRemove: (String) -> Unit,
    val onSlipRetry: (String) -> Unit,
    val onSave: () -> Unit,
    val onBack: () -> Unit,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ExpenseEditorContent(
    uiState: ExpenseEditorUiState,
    snackbarHostState: SnackbarHostState,
    callbacks: ExpenseEditorCallbacks,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxSize()) {
        EditorForm(uiState = uiState, snackbarHostState = snackbarHostState, callbacks = callbacks)
        if (uiState.isCameraOpen) {
            SlipCameraOverlay(
                onCaptured = callbacks.onSlipCaptured,
                onClose = callbacks.onCloseCamera,
                modifier = Modifier.fillMaxSize().testTag("camera_overlay"),
            )
        }
    }
    BackHandler(enabled = uiState.isCameraOpen, onBack = callbacks.onCloseCamera)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditorForm(
    uiState: ExpenseEditorUiState,
    snackbarHostState: SnackbarHostState,
    callbacks: ExpenseEditorCallbacks,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    val titleRes =
                        if (uiState.isExisting) {
                            R.string.expense_editor_title_edit
                        } else {
                            R.string.expense_editor_title_new
                        }
                    Text(stringResource(titleRes))
                },
                navigationIcon = {
                    IconButton(onClick = callbacks.onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.expense_back),
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        if (uiState.isLoading) {
            CircularProgressIndicator(modifier = Modifier.padding(innerPadding).padding(32.dp))
            return@Scaffold
        }
        Column(
            modifier =
                Modifier
                    .padding(innerPadding)
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            OutlinedTextField(
                value = uiState.title,
                onValueChange = callbacks.onTitleChange,
                label = { Text(stringResource(R.string.expense_editor_name)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("expense_title"),
            )
            CategoryPicker(selected = uiState.category, onSelect = callbacks.onCategoryChange)
            if (uiState.splitMode == SplitMode.ITEMIZED) {
                Text(
                    text =
                        stringResource(
                            R.string.expense_editor_total_auto,
                            (uiState.total ?: Money.ZERO).formatWithSymbol(),
                        ),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.fillMaxWidth().testTag("expense_total_auto"),
                )
            } else {
                OutlinedTextField(
                    value = uiState.totalInput,
                    onValueChange = callbacks.onTotalChange,
                    label = { Text(stringResource(R.string.expense_editor_total)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth().testTag("expense_total"),
                )
            }
            PaidByDropdown(
                rows = uiState.rows.map { it.member },
                selectedId = uiState.paidByMemberId,
                onSelect = callbacks.onPaidByChange,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DateField(
                    date = uiState.date,
                    onDateChange = callbacks.onDateChange,
                    modifier = Modifier.weight(1f),
                )
                TimeField(
                    time = uiState.time,
                    onTimeChange = callbacks.onTimeChange,
                    modifier = Modifier.weight(1f),
                )
            }
            if (uiState.isPrepaid) {
                Text(
                    text = stringResource(R.string.expense_editor_prepaid_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.tertiary,
                )
            }
            SplitModeSelector(selected = uiState.splitMode, onSelect = callbacks.onSplitModeChange)
            uiState.rows.forEach { row ->
                MemberRow(
                    row = row,
                    mode = uiState.splitMode,
                    computedAmount = uiState.computedAmountFor(row.member.id),
                    onToggle = { callbacks.onMemberToggle(row.member.id) },
                    onAmountChange = { callbacks.onAmountChange(row.member.id, it) },
                    onWeightChange = { callbacks.onWeightChange(row.member.id, it) },
                )
            }
            if (uiState.splitMode == SplitMode.EXACT) {
                ExactModeFooter(uiState = uiState, callbacks = callbacks)
            }
            SlipStrip(
                slips = uiState.slips,
                canAdd = uiState.canAddSlip,
                onCamera = callbacks.onOpenCamera,
                onGallery = callbacks.onPickSlips,
                onRemove = callbacks.onSlipRemove,
                onRetry = callbacks.onSlipRetry,
            )
            Button(
                onClick = callbacks.onSave,
                enabled = uiState.canSave,
                modifier = Modifier.fillMaxWidth().testTag("expense_save"),
            ) {
                if (uiState.isSaving) {
                    CircularProgressIndicator(modifier = Modifier.padding(4.dp))
                } else {
                    Text(stringResource(R.string.expense_editor_save))
                }
            }
        }
    }
}

@Composable
private fun CategoryPicker(
    selected: ExpenseCategory,
    onSelect: (ExpenseCategory) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyRow(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(ExpenseCategory.entries.size) { index ->
            val category = ExpenseCategory.entries[index]
            FilterChip(
                selected = selected == category,
                onClick = { onSelect(category) },
                label = { Text(stringResource(category.labelRes())) },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PaidByDropdown(
    rows: List<Member>,
    selectedId: String?,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedName = rows.firstOrNull { it.id == selectedId }?.displayName ?: ""
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it },
        modifier = modifier,
    ) {
        OutlinedTextField(
            value = selectedName,
            onValueChange = {},
            readOnly = true,
            label = { Text(stringResource(R.string.expense_editor_paid_by)) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier.menuAnchor(),
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            rows.forEach { member ->
                DropdownMenuItem(
                    text = { Text(member.displayName) },
                    onClick = {
                        onSelect(member.id)
                        expanded = false
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateField(
    date: LocalDate?,
    onDateChange: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showPicker by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { showPicker = true }, modifier = modifier) {
        Icon(imageVector = Icons.Default.DateRange, contentDescription = null)
        Text(
            text =
                date?.toJavaLocalDate()?.format(DateTimeFormatter.ofPattern("d MMM yy"))
                    ?: stringResource(R.string.expense_editor_date),
            modifier = Modifier.padding(start = 4.dp),
        )
    }
    if (showPicker) {
        // Open the picker at the date currently being edited, not at today.
        val pickerState =
            rememberDatePickerState(
                initialSelectedDateMillis = date?.atStartOfDayIn(TimeZone.UTC)?.toEpochMilliseconds(),
            )
        DatePickerDialog(
            onDismissRequest = { showPicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let { millis ->
                            onDateChange(
                                Instant.fromEpochMilliseconds(millis).toLocalDateTime(TimeZone.UTC).date,
                            )
                        }
                        showPicker = false
                    },
                ) {
                    Text(stringResource(R.string.expense_editor_date_ok))
                }
            },
            dismissButton = {
                TextButton(onClick = { showPicker = false }) {
                    Text(stringResource(R.string.expense_detail_cancel))
                }
            },
        ) {
            DatePicker(state = pickerState)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeField(
    time: LocalTime?,
    onTimeChange: (LocalTime?) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showPicker by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { showPicker = true }, modifier = modifier) {
        Icon(imageVector = Icons.Default.Schedule, contentDescription = null)
        Text(
            text = time?.let { formatExpenseTime(it) } ?: stringResource(R.string.expense_editor_time),
            modifier = Modifier.padding(start = 4.dp),
        )
    }
    if (showPicker) {
        val pickerState =
            rememberTimePickerState(
                initialHour = time?.hour ?: DEFAULT_PICKER_HOUR,
                initialMinute = time?.minute ?: 0,
                is24Hour = true,
            )
        AlertDialog(
            onDismissRequest = { showPicker = false },
            title = { Text(stringResource(R.string.expense_editor_time)) },
            text = { TimePicker(state = pickerState) },
            confirmButton = {
                TextButton(
                    onClick = {
                        onTimeChange(LocalTime(pickerState.hour, pickerState.minute))
                        showPicker = false
                    },
                ) {
                    Text(stringResource(R.string.expense_editor_date_ok))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        onTimeChange(null)
                        showPicker = false
                    },
                ) {
                    Text(stringResource(R.string.expense_editor_time_clear))
                }
            },
        )
    }
}

/**
 * Attached slips plus the two add tiles, in one scrollable row. Two tiles rather than a single
 * "+" with a chooser: the repo has no bottom-sheet precedent and a dialog for two options is
 * heavier than the choice deserves.
 */
@Composable
private fun SlipStrip(
    slips: List<SlipItem>,
    canAdd: Boolean,
    onCamera: () -> Unit,
    onGallery: () -> Unit,
    onRemove: (String) -> Unit,
    onRetry: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var pendingDelete by remember { mutableStateOf<String?>(null) }
    var viewing by remember { mutableStateOf<SlipItem?>(null) }
    Card(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(R.string.expense_editor_slips),
                style = MaterialTheme.typography.titleSmall,
            )
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.testTag("slip_strip"),
            ) {
                item {
                    AddSlipTile(
                        icon = Icons.Default.PhotoCamera,
                        label = stringResource(R.string.expense_editor_slip_add_camera),
                        enabled = canAdd,
                        onClick = onCamera,
                        modifier = Modifier.testTag("slip_add_camera"),
                    )
                }
                item {
                    AddSlipTile(
                        icon = Icons.Default.PhotoLibrary,
                        label = stringResource(R.string.expense_editor_slip_add_gallery),
                        enabled = canAdd,
                        onClick = onGallery,
                        modifier = Modifier.testTag("slip_add_gallery"),
                    )
                }
                items(slips, key = { it.id }) { slip ->
                    SlipThumbnail(
                        slip = slip,
                        onClick = {
                            if (slip.status == SlipStatus.FAILED) onRetry(slip.id) else viewing = slip
                        },
                        onLongClick = { pendingDelete = slip.id },
                        modifier = Modifier.testTag("slip_item_${slip.id}"),
                    )
                }
            }
            Text(
                text = stringResource(R.string.expense_editor_slip_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    pendingDelete?.let { id ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.expense_editor_slip_delete_title)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        onRemove(id)
                        pendingDelete = null
                    },
                    modifier = Modifier.testTag("slip_delete_confirm"),
                ) { Text(stringResource(R.string.expense_editor_slip_delete_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text(stringResource(R.string.expense_detail_cancel))
                }
            },
        )
    }
    viewing?.let { slip ->
        SlipViewerDialog(model = slip.model, onDismiss = { viewing = null })
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SlipThumbnail(
    slip: SlipItem,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier =
            modifier
                .size(SLIP_THUMBNAIL_DP.dp)
                .clip(RoundedCornerShape(8.dp))
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = onLongClick,
                    onLongClickLabel = stringResource(R.string.expense_editor_slip_delete_confirm),
                ),
    ) {
        AsyncImage(
            model =
                ImageRequest.Builder(LocalContext.current)
                    .data(slip.model)
                    // Coil keys a ByteBuffer by toString(), which encodes position/limit/capacity
                    // rather than content — two slips of equal length would share a thumbnail.
                    .memoryCacheKey(slip.id)
                    .diskCachePolicy(CachePolicy.DISABLED)
                    .build(),
            contentDescription = stringResource(R.string.expense_editor_slip_thumbnail),
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        when (slip.status) {
            SlipStatus.UPLOADING ->
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
            SlipStatus.FAILED ->
                Icon(
                    imageVector = Icons.Default.ErrorOutline,
                    contentDescription = stringResource(R.string.expense_editor_slip_failed),
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.align(Alignment.Center),
                )
            SlipStatus.STAGED, SlipStatus.UPLOADED -> Unit
        }
    }
}

@Composable
private fun AddSlipTile(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(8.dp),
        contentPadding = PaddingValues(4.dp),
        modifier = modifier.size(SLIP_THUMBNAIL_DP.dp),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(imageVector = icon, contentDescription = null)
            Text(text = label, style = MaterialTheme.typography.labelSmall)
        }
    }
}

private const val SLIP_THUMBNAIL_DP = 96

private const val DEFAULT_PICKER_HOUR = 9

internal fun formatExpenseTime(time: LocalTime): String =
    "${time.hour.toString().padStart(2, '0')}:${time.minute.toString().padStart(2, '0')}"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SplitModeSelector(
    selected: SplitMode,
    onSelect: (SplitMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    androidx.compose.material3.SingleChoiceSegmentedButtonRow(modifier = modifier.fillMaxWidth()) {
        SplitMode.entries.forEachIndexed { index, mode ->
            SegmentedButton(
                selected = selected == mode,
                onClick = { onSelect(mode) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = SplitMode.entries.size),
                modifier = Modifier.testTag("mode_${mode.name}"),
            ) {
                Text(stringResource(mode.labelRes()))
            }
        }
    }
}

@Composable
private fun MemberRow(
    row: MemberSplitRow,
    mode: SplitMode,
    computedAmount: Money?,
    onToggle: () -> Unit,
    onAmountChange: (String) -> Unit,
    onWeightChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = row.selected, onCheckedChange = { onToggle() })
        Text(
            text = row.member.displayName,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        if (!row.selected) return@Row
        when (mode) {
            SplitMode.EQUAL ->
                Text(
                    text = computedAmount?.formatWithSymbol() ?: "—",
                    style = MaterialTheme.typography.bodyMedium,
                )
            SplitMode.EXACT, SplitMode.ITEMIZED ->
                OutlinedTextField(
                    value = row.amountInput,
                    onValueChange = onAmountChange,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    placeholder = { Text("0.00") },
                    isError = row.isInvalid,
                    supportingText =
                        if (row.isInvalid) {
                            {
                                Text(
                                    text = stringResource(R.string.expense_amount_invalid),
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        } else {
                            null
                        },
                    modifier = Modifier.width(120.dp).testTag("amount_${row.member.id}"),
                )
            SplitMode.SHARES ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    IconButton(onClick = { onWeightChange(-1) }) {
                        Icon(
                            imageVector = Icons.Default.Remove,
                            contentDescription = stringResource(R.string.expense_editor_weight_down),
                        )
                    }
                    Text(text = row.weight.toString(), style = MaterialTheme.typography.titleMedium)
                    IconButton(onClick = { onWeightChange(1) }) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = stringResource(R.string.expense_editor_weight_up),
                        )
                    }
                    Text(
                        text = computedAmount?.formatWithSymbol() ?: "—",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.width(80.dp),
                    )
                }
        }
    }
}

/** The running delta bar plus the two helper buttons — docs/04 §2.2, never auto-corrects silently. */
@Composable
private fun ExactModeFooter(
    uiState: ExpenseEditorUiState,
    callbacks: ExpenseEditorCallbacks,
    modifier: Modifier = Modifier,
) {
    val delta = uiState.delta
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val (barColor, barText) =
            when {
                delta == null ->
                    MaterialTheme.colorScheme.surfaceVariant to
                        stringResource(R.string.expense_delta_enter_total)
                delta.isZero ->
                    MaterialTheme.colorScheme.primaryContainer to
                        stringResource(R.string.expense_delta_ok)
                delta.isNegative ->
                    MaterialTheme.colorScheme.errorContainer to
                        stringResource(R.string.expense_delta_missing, delta.abs().formatWithSymbol())
                else ->
                    MaterialTheme.colorScheme.errorContainer to
                        stringResource(R.string.expense_delta_over, delta.formatWithSymbol())
            }
        Text(
            text = barText,
            style = MaterialTheme.typography.titleSmall,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .background(barColor, RoundedCornerShape(8.dp))
                    .padding(12.dp)
                    .testTag("delta_bar"),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = callbacks.onDistributeRemainder,
                enabled = !uiState.everyoneEntered && uiState.total != null,
                modifier = Modifier.weight(1f).testTag("distribute_button"),
            ) {
                Text(stringResource(R.string.expense_distribute_remainder))
            }
            OutlinedButton(
                onClick = callbacks.onApplyServiceCharge,
                modifier = Modifier.weight(1f),
            ) {
                Text(stringResource(R.string.expense_service_charge))
            }
        }
    }
}

internal fun SplitMode.labelRes(): Int =
    when (this) {
        SplitMode.EQUAL -> R.string.expense_mode_equal
        SplitMode.EXACT -> R.string.expense_mode_exact
        SplitMode.SHARES -> R.string.expense_mode_shares
        SplitMode.ITEMIZED -> R.string.expense_mode_itemized
    }

@Preview(showBackground = true)
@Composable
private fun ExpenseEditorContentPreview() {
    val members =
        listOf(
            Member(id = "m1", userId = "u1", displayName = "สมชาย"),
            Member(id = "m2", userId = null, displayName = "น้องแมว"),
        )
    TripTogetherTheme {
        ExpenseEditorContent(
            uiState =
                ExpenseEditorUiState(
                    isLoading = false,
                    title = "มื้อเย็น",
                    totalInput = "1,850.00",
                    paidByMemberId = "m1",
                    date = LocalDate(2026, 12, 5),
                    splitMode = SplitMode.EXACT,
                    rows = members.map { MemberSplitRow(member = it) },
                ),
            snackbarHostState = SnackbarHostState(),
            callbacks =
                ExpenseEditorCallbacks(
                    onTitleChange = {},
                    onCategoryChange = {},
                    onTotalChange = {},
                    onPaidByChange = {},
                    onDateChange = {},
                    onTimeChange = {},
                    onSplitModeChange = {},
                    onMemberToggle = {},
                    onAmountChange = { _, _ -> },
                    onWeightChange = { _, _ -> },
                    onDistributeRemainder = {},
                    onApplyServiceCharge = {},
                    onOpenCamera = {},
                    onCloseCamera = {},
                    onPickSlips = {},
                    onSlipCaptured = { _, _ -> },
                    onSlipRemove = {},
                    onSlipRetry = {},
                    onSave = {},
                    onBack = {},
                ),
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun SlipStripEmptyPreview() {
    TripTogetherTheme {
        SlipStrip(
            slips = emptyList(),
            canAdd = true,
            onCamera = {},
            onGallery = {},
            onRemove = {},
            onRetry = {},
        )
    }
}

/** Remote images do not resolve in the IDE preview; this is here for the status chrome. */
@Preview(showBackground = true)
@Composable
private fun SlipStripPreview() {
    TripTogetherTheme {
        SlipStrip(
            slips =
                listOf(
                    SlipItem("s1", "https://example.invalid/a.jpg", SlipStatus.UPLOADED),
                    SlipItem("s2", "https://example.invalid/b.jpg", SlipStatus.UPLOADING),
                    SlipItem("s3", "https://example.invalid/c.jpg", SlipStatus.FAILED),
                ),
            canAdd = true,
            onCamera = {},
            onGallery = {},
            onRemove = {},
            onRetry = {},
        )
    }
}
