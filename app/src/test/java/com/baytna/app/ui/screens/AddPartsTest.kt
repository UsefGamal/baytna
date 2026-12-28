package com.baytna.app.ui.screens

import com.baytna.domain.finance.Allocation
import com.baytna.domain.finance.BudgetMath
import com.baytna.domain.model.AllocationType
import com.baytna.domain.model.LedgerEntry
import com.baytna.domain.model.TransactionType
import com.baytna.domain.money.Money
import com.baytna.domain.money.MoneyParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Locale

class AddPartsTest {
    private fun typed(keys: String) = keys.fold("", ::typeAmount)

    @Test
    fun `the pad types an amount the parser accepts`() {
        assertEquals("850", typed("850"))
        assertEquals("12.75", typed("12.759"))
        assertEquals("0.5", typed(".5"))
        assertEquals("5", typed("05"))
        assertEquals("1.2", typed("1.2."))
        assertEquals("8", typed("85<"))
        assertEquals("", typed("8<<"))
        assertEquals("123456789", typed("1234567891"))
        assertEquals(Money(12_75), MoneyParser.parse(typed("12.75")))
        assertEquals(Money(12_00), MoneyParser.parse(typed("12.")))
    }

    @Test
    fun `the amount shows grouping and keeps what was just typed`() {
        assertEquals("0", shownAmount("", Locale.ENGLISH))
        assertEquals("1,250.", shownAmount("1250.", Locale.ENGLISH))
        assertEquals("1,250.05", shownAmount("1250.05", Locale.ENGLISH))
    }

    @Test
    fun `what a room keeps comes from the limit that covers the account`() {
        fun limit(minor: Long, account: String?) =
            Allocation("$account", AllocationType.CATEGORY_LIMIT, "food", Money(minor), accountId = account)
        val spent = LedgerEntry(id = "1", type = TransactionType.EXPENSE, amount = Money(100), accountId = "visa", categoryId = "food",
            paidByUserId = "u", occurredAtEpochMs = 0)
        val report = BudgetMath.report(Money(1_000), listOf(limit(300, "visa"), limit(500, null)), listOf(spent))
        assertEquals(Money(150), leftAfter(report, "food", "visa", Money(50)))
        assertEquals(Money(-100), leftAfter(report, "food", "bank", Money(600)))
        assertNull(leftAfter(report, "fun", "bank", Money(1)))
    }
}
