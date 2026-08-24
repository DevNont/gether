package com.triptogether.feature.expense

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import com.triptogether.core.domain.model.Expense
import com.triptogether.core.domain.model.Member
import com.triptogether.core.domain.model.Money
import com.triptogether.core.domain.model.Share
import com.triptogether.core.domain.model.SplitMode
import com.triptogether.core.domain.model.Trip
import com.triptogether.core.domain.model.User
import com.triptogether.core.domain.repository.AnalyticsLogger
import com.triptogether.core.domain.repository.AuthRepository
import com.triptogether.core.domain.repository.AuthUiHost
import com.triptogether.core.testing.FakeExpenseRepo
import com.triptogether.core.testing.FakeTripRepo
import com.triptogether.core.ui.image.SlipCompressor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ExpenseEditorViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val expenses = MutableStateFlow<List<Expense>>(emptyList())
    private val repo = FakeExpenseRepo(expenses)
    private val members = MutableStateFlow(listOf(Member(id = MEMBER_ID, userId = USER_ID, displayName = "สมชาย")))

    @BeforeEach
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    @Test
    @DisplayName("A new bill uploads its staged slips against the id upsert returned, not a blank id")
    fun newBillUploadsAgainstReturnedId() =
        runTest(dispatcher) {
            val viewModel = newBillEditor()
            viewModel.stageOneSlip()

            viewModel.save()
            runCurrent()

            assertEquals(1, repo.uploads.size)
            assertEquals("e-new", repo.uploads.single().second)
        }

    @Test
    @DisplayName("Saved fires only after every staged slip has finished uploading")
    fun savedFiresAfterUploads() =
        runTest(dispatcher) {
            val viewModel = newBillEditor()
            viewModel.stageOneSlip()
            viewModel.stageOneSlip()
            val events = viewModel.collectEvents(this)

            viewModel.save()
            runCurrent()

            assertEquals(2, repo.uploads.size)
            assertEquals(listOf(ExpenseEditorEvent.Saved), events)
        }

    @Test
    @DisplayName("A slip that fails to upload leaves the bill saved and the editor open")
    fun failedUploadKeepsEditorOpen() =
        runTest(dispatcher) {
            repo.failNextUploads = 1
            val viewModel = newBillEditor()
            viewModel.stageOneSlip()
            val events = viewModel.collectEvents(this)

            viewModel.save()
            runCurrent()

            assertEquals(1, repo.upserted.size)
            assertTrue(viewModel.uiState.value.isExisting)
            assertEquals(SlipStatus.FAILED, viewModel.uiState.value.slips.single().status)
            assertFalse(events.contains(ExpenseEditorEvent.Saved))
            assertEquals(
                listOf(R.string.expense_editor_slip_upload_error),
                events.filterIsInstance<ExpenseEditorEvent.Error>().map { it.messageResId },
            )
        }

    @Test
    @DisplayName("A save never sends slipUrls, so it cannot clobber a slip another device attached")
    fun saveNeverSendsSlipUrls() =
        runTest(dispatcher) {
            val viewModel = newBillEditor()
            viewModel.stageOneSlip()

            viewModel.save()
            runCurrent()

            assertTrue(repo.upserted.single().slipUrls.isEmpty())
        }

    @Test
    @DisplayName("Capturing a slip on an existing bill uploads immediately instead of waiting for save")
    fun existingBillUploadsImmediately() =
        runTest(dispatcher) {
            expenses.value = listOf(existingExpense)
            val viewModel = editor(expenseId = existingExpense.id)
            runCurrent()

            viewModel.stageOneSlip()

            assertEquals(1, repo.uploads.size)
            assertEquals(existingExpense.id, repo.uploads.single().second)
            assertTrue(repo.upserted.isEmpty())
        }

    @Test
    @DisplayName("Discarding a slip that never uploaded touches no repository")
    fun discardStagedSlipIsLocalOnly() =
        runTest(dispatcher) {
            val viewModel = newBillEditor()
            viewModel.stageOneSlip()

            viewModel.onSlipRemove(viewModel.uiState.value.slips.single().id)
            runCurrent()

            assertTrue(viewModel.uiState.value.slips.isEmpty())
            assertTrue(repo.removals.isEmpty())
        }

    @Test
    @DisplayName("A failed removeSlip restores the thumbnail it optimistically hid")
    fun failedRemoveRestoresThumbnail() =
        runTest(dispatcher) {
            repo.failRemoveSlip = true
            expenses.value = listOf(existingExpense.copy(slipUrls = listOf(SLIP_URL)))
            val viewModel = editor(expenseId = existingExpense.id)
            runCurrent()

            viewModel.onSlipRemove(SLIP_URL)
            runCurrent()

            assertEquals(listOf(SLIP_URL), viewModel.uiState.value.slips.map { it.id })
        }

    /** A loaded editor for a brand-new bill with every field the save path requires. */
    private fun TestScope.newBillEditor(): ExpenseEditorViewModel {
        val viewModel = editor()
        runCurrent()
        viewModel.onTitleChange("มื้อเย็น")
        viewModel.onTotalChange("100")
        viewModel.onPaidByChange(MEMBER_ID)
        viewModel.onDateChange(LocalDate(2026, 12, 5))
        return viewModel
    }

    private fun editor(expenseId: String? = null) =
        ExpenseEditorViewModel(
            expenseRepository = repo,
            tripRepository = FakeTripRepo(members, trip),
            authRepository = FakeAuthRepo,
            analytics = NoopAnalytics,
            slipCompressor = PassThroughCompressor,
            savedStateHandle = SavedStateHandle(mapOf("tripId" to TRIP_ID, "expenseId" to expenseId)),
        )

    private fun ExpenseEditorViewModel.stageOneSlip() {
        onSlipCaptured(byteArrayOf(1, 2, 3), 0)
        dispatcher.scheduler.runCurrent()
    }

    private fun ExpenseEditorViewModel.collectEvents(scope: TestScope): List<ExpenseEditorEvent> {
        val collected = mutableListOf<ExpenseEditorEvent>()
        scope.backgroundScope.launch { events.toList(collected) }
        scope.runCurrent()
        return collected
    }

    private companion object {
        const val TRIP_ID = "t1"
        const val MEMBER_ID = "m1"
        const val USER_ID = "u1"
        const val SLIP_URL = "https://x/slip.jpg"

        val trip =
            Trip(
                id = TRIP_ID,
                name = "เชียงใหม่",
                startDate = LocalDate(2026, 12, 1),
                endDate = LocalDate(2026, 12, 10),
                ownerId = USER_ID,
                inviteCode = "123456",
            )

        val existingExpense =
            Expense(
                id = "e1",
                title = "มื้อเที่ยง",
                totalAmount = Money(10_000),
                paidByMemberId = MEMBER_ID,
                date = LocalDate(2026, 12, 5),
                splitMode = SplitMode.EQUAL,
                shares = listOf(Share(MEMBER_ID, Money(10_000))),
                createdBy = MEMBER_ID,
            )
    }

    /** Compression is Android pixel work; here the bytes pass straight through. */
    private object PassThroughCompressor : SlipCompressor {
        override suspend fun fromBytes(
            bytes: ByteArray,
            rotationDegrees: Int,
        ): Result<ByteArray> = Result.success(bytes)

        override suspend fun fromUri(uri: Uri): Result<ByteArray> = Result.success(byteArrayOf())
    }

    private object NoopAnalytics : AnalyticsLogger {
        override fun log(
            event: String,
            params: Map<String, String>,
        ) = Unit
    }

    private object FakeAuthRepo : AuthRepository {
        override fun observeAuthState(): Flow<User?> = flowOf(User(id = USER_ID, displayName = "สมชาย"))

        override suspend fun signInWithLine(host: AuthUiHost): Result<User> = error("unused")

        override suspend fun signInWithGoogleIdToken(idToken: String): Result<User> = error("unused")

        override suspend fun signInAnonymously(displayName: String): Result<User> = error("unused")

        override suspend fun linkWithLine(host: AuthUiHost): Result<User> = error("unused")

        override suspend fun unlinkLine(): Result<User> = error("unused")

        override suspend fun signOut(): Result<Unit> = error("unused")
    }
}
