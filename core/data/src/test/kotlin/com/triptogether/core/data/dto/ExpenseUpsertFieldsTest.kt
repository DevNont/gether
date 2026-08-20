package com.triptogether.core.data.dto

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

class ExpenseUpsertFieldsTest {
    @Test
    @DisplayName("The upsert field mask covers every ExpenseDto field except slipUrls, which uploadSlip owns")
    fun maskCoversEveryFieldButSlipUrls() {
        val dtoFields =
            ExpenseDto::class.java.declaredFields
                .filterNot { it.isSynthetic }
                .map { it.name }
                .toSet()

        assertTrue("slipUrls" in dtoFields)
        // A field missing from the mask would silently never persist, so this must stay exact.
        assertEquals(dtoFields - "slipUrls", EXPENSE_UPSERT_FIELDS.toSet())
    }
}
