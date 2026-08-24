package com.triptogether.core.testing

import com.triptogether.core.domain.model.Expense
import com.triptogether.core.domain.model.Money
import com.triptogether.core.domain.repository.ExpenseRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.IOException

/**
 * In-memory [ExpenseRepository]: expenses come from the given state flow, writes succeed as
 * no-ops. Flip a `fail*` flag to drive a caller's error path, and read the recorded calls to
 * assert which expense id the slips were attached to.
 */
class FakeExpenseRepo(
    private val expenses: MutableStateFlow<List<Expense>> = MutableStateFlow(emptyList()),
) : ExpenseRepository {
    /** Id handed back when [upsert] receives a blank-id (new) expense. */
    var newExpenseId: String = "e-new"
    var failUpsert: Boolean = false

    /** How many of the next [uploadSlip] calls fail; the rest succeed. */
    var failNextUploads: Int = 0
    var failRemoveSlip: Boolean = false

    val upserted = mutableListOf<Expense>()

    /** tripId, expenseId and byte count of every successful upload, in call order. */
    val uploads = mutableListOf<Triple<String, String, Int>>()
    val removals = mutableListOf<Pair<String, String>>()

    override fun observeExpenses(tripId: String): Flow<List<Expense>> = expenses

    override suspend fun upsert(
        tripId: String,
        expense: Expense,
    ): Result<String> {
        if (failUpsert) return Result.failure(IllegalStateException("upsert failed"))
        upserted += expense
        return Result.success(expense.id.ifBlank { newExpenseId })
    }

    override suspend fun updateOwnShare(
        tripId: String,
        expenseId: String,
        memberId: String,
        amount: Money,
    ): Result<Unit> = Result.success(Unit)

    override suspend fun delete(
        tripId: String,
        expenseId: String,
    ): Result<Unit> = Result.success(Unit)

    override suspend fun uploadSlip(
        tripId: String,
        expenseId: String,
        bytes: ByteArray,
    ): Result<String> {
        if (failNextUploads > 0) {
            failNextUploads--
            return Result.failure(IOException("upload failed"))
        }
        uploads += Triple(tripId, expenseId, bytes.size)
        return Result.success("https://x/slip-${uploads.size}.jpg")
    }

    override suspend fun removeSlip(
        tripId: String,
        expenseId: String,
        url: String,
    ): Result<Unit> {
        if (failRemoveSlip) return Result.failure(IOException("remove failed"))
        removals += expenseId to url
        return Result.success(Unit)
    }
}
