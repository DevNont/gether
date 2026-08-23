package com.triptogether.core.domain.money

import com.triptogether.core.domain.model.Expense
import com.triptogether.core.domain.model.Settlement

/**
 * US-07: the owner may remove a member only while no money record references them.
 * Dropping a member who paid a bill or carries a share would silently change every
 * other member's balance, so the repository refuses the removal instead.
 */
object MemberRecords {
    fun isReferenced(
        memberId: String,
        expenses: List<Expense>,
        settlements: List<Settlement>,
    ): Boolean =
        expenses.any { expense ->
            expense.paidByMemberId == memberId || expense.shares.any { it.memberId == memberId }
        } ||
            settlements.any { it.fromMemberId == memberId || it.toMemberId == memberId }
}
