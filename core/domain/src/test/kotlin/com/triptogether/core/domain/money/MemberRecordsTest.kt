package com.triptogether.core.domain.money

import com.triptogether.core.domain.model.Expense
import com.triptogether.core.domain.model.Money
import com.triptogether.core.domain.model.Settlement
import com.triptogether.core.domain.model.Share
import com.triptogether.core.domain.model.SplitMode
import kotlinx.datetime.LocalDate
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** US-07: a member may only be removed while no money record references them. */
class MemberRecordsTest {
    private fun expense(
        paidBy: String,
        vararg shareIds: String,
    ) = Expense(
        id = "e1",
        title = "dinner",
        totalAmount = Money(shareIds.size * 100L),
        paidByMemberId = paidBy,
        date = LocalDate(2026, 12, 12),
        splitMode = SplitMode.EQUAL,
        shares = shareIds.map { Share(memberId = it, amount = Money(100)) },
        createdBy = "u1",
    )

    private fun settlement(
        from: String,
        to: String,
    ) = Settlement(id = "s1", fromMemberId = from, toMemberId = to, amount = Money(100), markedBy = "u1")

    @Test fun `no records - not referenced`() {
        assertFalse(MemberRecords.isReferenced("a", emptyList(), emptyList()))
    }

    @Test fun `records about other members - not referenced`() {
        assertFalse(
            MemberRecords.isReferenced(
                "z",
                expenses = listOf(expense("a", "a", "b")),
                settlements = listOf(settlement("b", "a")),
            ),
        )
    }

    @Test fun `payer of a bill - referenced`() {
        assertTrue(MemberRecords.isReferenced("a", listOf(expense("a", "b")), emptyList()))
    }

    @Test fun `share holder on a bill - referenced`() {
        assertTrue(MemberRecords.isReferenced("b", listOf(expense("a", "a", "b")), emptyList()))
    }

    @Test fun `sender of a settlement - referenced`() {
        assertTrue(MemberRecords.isReferenced("a", emptyList(), listOf(settlement("a", "b"))))
    }

    @Test fun `receiver of a settlement - referenced`() {
        assertTrue(MemberRecords.isReferenced("b", emptyList(), listOf(settlement("a", "b"))))
    }
}
