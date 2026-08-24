package com.triptogether.feature.expense

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.triptogether.core.domain.model.Expense
import com.triptogether.core.domain.model.ExpenseCategory
import com.triptogether.core.domain.model.Share
import com.triptogether.core.domain.model.SplitMode
import com.triptogether.core.domain.money.ExpenseSplitter
import com.triptogether.core.domain.repository.AnalyticsLogger
import com.triptogether.core.domain.repository.AuthRepository
import com.triptogether.core.domain.repository.ExpenseRepository
import com.triptogether.core.domain.repository.TripRepository
import com.triptogether.core.ui.image.SlipCompressor
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import java.nio.ByteBuffer
import java.util.UUID
import javax.inject.Inject

// One handler per form field plus the slip lifecycle; splitting them across two ViewModels
// would mean two sources of truth for a single screen's state.
@Suppress("TooManyFunctions")
@HiltViewModel
class ExpenseEditorViewModel
    @Inject
    constructor(
        private val expenseRepository: ExpenseRepository,
        private val tripRepository: TripRepository,
        private val authRepository: AuthRepository,
        private val analytics: AnalyticsLogger,
        private val slipCompressor: SlipCompressor,
        savedStateHandle: SavedStateHandle,
    ) : ViewModel() {
        // Read the route arguments by key rather than through toRoute(): that decoder goes
        // through android.os.Bundle, which is not available in a JVM unit test. The keys are
        // ExpenseEditorRoute's property names, which is what navigation writes into the handle.
        private val tripId: String = checkNotNull(savedStateHandle["tripId"])
        private val expenseId: String? = savedStateHandle["expenseId"]

        /** Compressed JPEG bytes of every staged slip, keyed by SlipItem.id. Never in UI state. */
        private val stagedBytes = mutableMapOf<String, ByteArray>()

        private val _uiState = MutableStateFlow(ExpenseEditorUiState())
        val uiState: StateFlow<ExpenseEditorUiState> = _uiState.asStateFlow()

        private val _events = Channel<ExpenseEditorEvent>(Channel.BUFFERED)
        val events: Flow<ExpenseEditorEvent> = _events.receiveAsFlow()

        private var existing: Expense? = null
        private var myMemberId: String? = null

        init {
            viewModelScope.launch {
                // A failed listener (e.g. PERMISSION_DENIED) must not crash the scope or spin forever.
                runCatching { load() }.onFailure {
                    _uiState.update { state -> state.copy(isLoading = false) }
                    _events.send(ExpenseEditorEvent.Error(R.string.expense_editor_error))
                }
            }
        }

        private suspend fun load() {
            val members = tripRepository.observeMembers(tripId).first()
            val trip = tripRepository.observeTrip(tripId).filterNotNull().first()
            val userId = authRepository.observeAuthState().filterNotNull().first().id
            myMemberId = members.firstOrNull { it.userId == userId }?.id

            val expense =
                expenseId?.let { id ->
                    expenseRepository.observeExpenses(tripId).first().firstOrNull { it.id == id }
                }
            existing = expense

            val today = Clock.System.todayIn(TimeZone.currentSystemDefault())
            val defaultDate = if (today in trip.startDate..trip.endDate) today else trip.startDate

            _uiState.update {
                if (expense == null) {
                    it.copy(
                        isLoading = false,
                        paidByMemberId = myMemberId,
                        date = defaultDate,
                        time = null,
                        tripStart = trip.startDate,
                        rows = members.map { member -> MemberSplitRow(member = member) },
                    )
                } else {
                    it.copy(
                        isLoading = false,
                        title = expense.title,
                        category = expense.category,
                        totalInput = expense.totalAmount.format(),
                        paidByMemberId = expense.paidByMemberId,
                        date = expense.date,
                        time = expense.time,
                        tripStart = trip.startDate,
                        splitMode = expense.splitMode,
                        isExisting = true,
                        slips =
                            expense.slipUrls.map { url ->
                                SlipItem(id = url, model = url, status = SlipStatus.UPLOADED)
                            },
                        rows =
                            members.map { member ->
                                val share = expense.shares.firstOrNull { s -> s.memberId == member.id }
                                MemberSplitRow(
                                    member = member,
                                    selected = share != null,
                                    amountInput = share?.amount?.format() ?: "",
                                    weight = share?.weight ?: 1,
                                )
                            },
                    )
                }
            }
        }

        fun onTitleChange(value: String) = _uiState.update { it.copy(title = value) }

        fun onCategoryChange(value: ExpenseCategory) = _uiState.update { it.copy(category = value) }

        fun onTotalChange(value: String) = _uiState.update { it.copy(totalInput = value) }

        fun onPaidByChange(memberId: String) = _uiState.update { it.copy(paidByMemberId = memberId) }

        fun onDateChange(value: LocalDate) = _uiState.update { it.copy(date = value) }

        fun onTimeChange(value: LocalTime?) = _uiState.update { it.copy(time = value) }

        fun onSplitModeChange(mode: SplitMode) = _uiState.update { it.copy(splitMode = mode) }

        fun onMemberToggle(memberId: String) =
            _uiState.update { state ->
                state.copy(
                    rows =
                        state.rows.map { row ->
                            if (row.member.id == memberId) row.copy(selected = !row.selected) else row
                        },
                )
            }

        fun onAmountChange(
            memberId: String,
            value: String,
        ) = _uiState.update { state ->
            state.copy(
                rows =
                    state.rows.map { row ->
                        if (row.member.id == memberId) row.copy(amountInput = value) else row
                    },
            )
        }

        fun onWeightChange(
            memberId: String,
            delta: Int,
        ) = _uiState.update { state ->
            state.copy(
                rows =
                    state.rows.map { row ->
                        if (row.member.id == memberId) {
                            row.copy(weight = (row.weight + delta).coerceAtLeast(1))
                        } else {
                            row
                        }
                    },
            )
        }

        /** เกลี่ยส่วนที่เหลือ — split what is left of the total equally between unfilled members (docs/04 §2.2). */
        fun distributeRemainder() {
            val state = _uiState.value
            val total = state.total ?: return
            val entered = state.selectedRows.filter { it.enteredAmount != null }
            val unfilledIds = state.selectedRows.filter { it.enteredAmount == null }.map { it.member.id }
            if (unfilledIds.isEmpty()) return
            val result =
                runCatching {
                    ExpenseSplitter.distributeRemainder(
                        total = total,
                        enteredShares = entered.map { Share(it.member.id, it.enteredAmount!!) },
                        remainingMemberIds = unfilledIds,
                    )
                }.getOrNull() ?: return
            _uiState.update { s ->
                s.copy(
                    rows =
                        s.rows.map { row ->
                            val share = result.firstOrNull { it.memberId == row.member.id }
                            if (row.selected && share != null) row.copy(amountInput = share.amount.format()) else row
                        },
                )
            }
        }

        /** + ค่าบริการ 10% — scale every entered share and update the total to the new sum (docs/04 §2.2). */
        fun applyServiceCharge() {
            val state = _uiState.value
            val entered =
                state.selectedRows.mapNotNull { row ->
                    row.enteredAmount?.let { Share(row.member.id, it) }
                }
            if (entered.isEmpty()) return
            val (updated, newTotal) = ExpenseSplitter.applySurcharge(entered, SERVICE_CHARGE_BASIS_POINTS)
            _uiState.update { s ->
                s.copy(
                    totalInput = newTotal.format(),
                    rows =
                        s.rows.map { row ->
                            val share = updated.firstOrNull { it.memberId == row.member.id }
                            if (share != null) row.copy(amountInput = share.amount.format()) else row
                        },
                )
            }
        }

        fun onOpenCamera() = _uiState.update { it.copy(isCameraOpen = true) }

        fun onCloseCamera() = _uiState.update { it.copy(isCameraOpen = false) }

        /** Screen hands over the raw JPEG from CameraX; compression happens here. */
        fun onSlipCaptured(
            bytes: ByteArray,
            rotationDegrees: Int,
        ) = stage { slipCompressor.fromBytes(bytes, rotationDegrees) }

        /** Picked URIs are compressed immediately: their read grant dies with the process. */
        fun onSlipsPicked(uris: List<Uri>) {
            uris.take(MAX_SLIPS - _uiState.value.slips.size)
                .forEach { uri -> stage { slipCompressor.fromUri(uri) } }
        }

        private fun stage(compress: suspend () -> Result<ByteArray>) {
            viewModelScope.launch {
                _uiState.update { it.copy(isCompressing = true) }
                compress()
                    .onSuccess { bytes ->
                        val id = UUID.randomUUID().toString()
                        stagedBytes[id] = bytes
                        _uiState.update {
                            it.copy(
                                slips =
                                    it.slips +
                                        SlipItem(id, ByteBuffer.wrap(bytes), SlipStatus.STAGED),
                            )
                        }
                        // An existing bill has an id already, so there is nothing to wait for.
                        existing?.id?.takeIf { it.isNotBlank() }?.let { expenseId ->
                            uploadStaged(expenseId, listOf(id))
                        }
                    }
                    .onFailure { _events.send(ExpenseEditorEvent.Error(R.string.expense_editor_slip_read_error)) }
                _uiState.update { it.copy(isCompressing = false) }
            }
        }

        /** Retry one slip that failed to upload; only reachable once the bill has an id. */
        fun onSlipRetry(slipId: String) {
            val expenseId = existing?.id?.takeIf { it.isNotBlank() } ?: return
            if (!stagedBytes.containsKey(slipId)) return
            viewModelScope.launch { uploadStaged(expenseId, listOf(slipId)) }
        }

        /** Long-press delete (docs/03 §S09). A slip that never uploaded is purely local state. */
        fun onSlipRemove(slipId: String) {
            val slip = _uiState.value.slips.firstOrNull { it.id == slipId } ?: return
            _uiState.update { it.copy(slips = it.slips.filterNot { s -> s.id == slipId }) }
            if (slip.status != SlipStatus.UPLOADED) {
                stagedBytes.remove(slipId)
                return
            }
            val expenseId = existing?.id?.takeIf { it.isNotBlank() } ?: return
            viewModelScope.launch {
                expenseRepository.removeSlip(tripId, expenseId, slip.id)
                    .onFailure {
                        // Put the thumbnail back rather than lie about what the server holds.
                        _uiState.update { it.copy(slips = it.slips + slip) }
                        _events.send(ExpenseEditorEvent.Error(R.string.expense_editor_slip_delete_error))
                    }
            }
        }

        /** Uploads the named staged slips one at a time and returns how many failed. */
        private suspend fun uploadStaged(
            expenseId: String,
            slipIds: List<String>,
        ): Int {
            if (slipIds.isEmpty()) return 0
            markSlips(slipIds, SlipStatus.UPLOADING)
            var failed = 0
            for (slipId in slipIds) {
                val bytes = stagedBytes[slipId] ?: continue
                expenseRepository.uploadSlip(tripId, expenseId, bytes)
                    .onSuccess { url ->
                        stagedBytes.remove(slipId)
                        _uiState.update { state ->
                            state.copy(
                                slips =
                                    state.slips.map { slip ->
                                        if (slip.id == slipId) {
                                            SlipItem(url, url, SlipStatus.UPLOADED)
                                        } else {
                                            slip
                                        }
                                    },
                            )
                        }
                    }
                    .onFailure {
                        failed++
                        markSlips(listOf(slipId), SlipStatus.FAILED)
                    }
            }
            if (failed < slipIds.size) {
                analytics.log(
                    AnalyticsLogger.SLIP_UPLOADED,
                    mapOf("count" to (slipIds.size - failed).toString()),
                )
            }
            return failed
        }

        private fun markSlips(
            slipIds: List<String>,
            status: SlipStatus,
        ) = _uiState.update { state ->
            state.copy(
                slips = state.slips.map { if (it.id in slipIds) it.copy(status = status) else it },
            )
        }

        fun save() {
            val state = _uiState.value
            if (!state.canSave) return
            val total = state.total ?: return
            val shares = state.computedShares ?: return
            viewModelScope.launch {
                _uiState.update { it.copy(isSaving = true) }
                val expense =
                    Expense(
                        id = existing?.id ?: "",
                        title = state.title.trim(),
                        category = state.category,
                        totalAmount = total,
                        paidByMemberId = checkNotNull(state.paidByMemberId),
                        date = checkNotNull(state.date),
                        time = state.time,
                        splitMode = state.splitMode,
                        shares = shares,
                        // slipUrls is left at its default: the repository does not write that
                        // field, uploadSlip and removeSlip own it server-side.
                        note = existing?.note,
                        createdBy = existing?.createdBy ?: myMemberId.orEmpty(),
                    )
                // Money first — a photo must never be able to lose a bill.
                val expenseId =
                    expenseRepository.upsert(tripId, expense).getOrElse {
                        _uiState.update { s -> s.copy(isSaving = false) }
                        _events.send(ExpenseEditorEvent.Error(R.string.expense_editor_error))
                        return@launch
                    }
                analytics.log(
                    AnalyticsLogger.EXPENSE_SAVED,
                    mapOf("split_mode" to expense.splitMode.name),
                )
                // Adopt the id before uploading, so pressing save again after a slip failure
                // updates this bill instead of creating a duplicate.
                existing = expense.copy(id = expenseId)
                _uiState.update { it.copy(isExisting = true) }

                val pending = _uiState.value.slips.filter { it.status != SlipStatus.UPLOADED }
                val failed = uploadStaged(expenseId, pending.map { it.id })
                _uiState.update { it.copy(isSaving = false) }
                if (failed > 0) {
                    // The bill IS saved; stay open so the slips can be retried or dropped.
                    _events.send(ExpenseEditorEvent.Error(R.string.expense_editor_slip_upload_error))
                    return@launch
                }
                // Saved pops the back stack, which cancels viewModelScope — so it can only
                // fire once every upload has finished.
                _events.send(ExpenseEditorEvent.Saved)
            }
        }

        private companion object {
            /** 10% service charge expressed in integer basis points — no Double near money. */
            const val SERVICE_CHARGE_BASIS_POINTS = 1_000
        }
    }
