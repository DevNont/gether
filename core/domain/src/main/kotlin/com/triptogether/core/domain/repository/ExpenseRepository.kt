package com.triptogether.core.domain.repository

import com.triptogether.core.domain.model.Expense
import com.triptogether.core.domain.model.Money
import kotlinx.coroutines.flow.Flow

interface ExpenseRepository {
    fun observeExpenses(tripId: String): Flow<List<Expense>>

    /**
     * Creates or updates a bill and returns its document id, so the caller can attach slips
     * to a brand-new bill the moment the save returns.
     *
     * [Expense.slipUrls] is ignored: the array is server-owned and only [uploadSlip] and
     * [removeSlip] may change it, so a save can never clobber a slip another device just added.
     *
     * Rejects any expense whose shares do not sum to the total (see Expense.isBalanced).
     */
    suspend fun upsert(
        tripId: String,
        expense: Expense,
    ): Result<String>

    /**
     * ITEMIZED mode only: set just this member's own share and recompute the total
     * (= sum of all shares) atomically, without disturbing other members' shares.
     */
    suspend fun updateOwnShare(
        tripId: String,
        expenseId: String,
        memberId: String,
        amount: Money,
    ): Result<Unit>

    suspend fun delete(
        tripId: String,
        expenseId: String,
    ): Result<Unit>

    /** Uploads a payment slip photo and returns its download URL. */
    suspend fun uploadSlip(
        tripId: String,
        expenseId: String,
        bytes: ByteArray,
    ): Result<String>

    /**
     * Detaches one slip from the bill. The URL leaves slipUrls first, then the Storage object
     * is deleted best-effort: an orphaned blob costs a few KB and is invisible, whereas a
     * slipUrls entry pointing at a deleted object is a broken thumbnail on every device.
     */
    suspend fun removeSlip(
        tripId: String,
        expenseId: String,
        url: String,
    ): Result<Unit>
}
