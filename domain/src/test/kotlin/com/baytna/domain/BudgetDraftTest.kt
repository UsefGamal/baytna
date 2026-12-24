package com.baytna.domain

import com.baytna.domain.finance.BudgetDraft
import com.baytna.domain.finance.DraftLimit
import com.baytna.domain.model.LedgerEntry
import com.baytna.domain.model.TransactionType.EXPENSE
import com.baytna.domain.model.TransactionType.INCOME
import com.baytna.domain.model.TransactionType.REFUND
import com.baytna.domain.model.TransactionType.TRANSFER
import com.baytna.domain.money.Money
import org.junit.Assert.assertEquals
import org.junit.Test

class BudgetDraftTest {
    private val usable = setOf("groceries", "transport", "clothes")
    private fun draft(vararg entries: LedgerEntry) = BudgetDraft.fromMonth(entries.toList(), setOf("save"), usable)

    @Test fun limitsAreNetSpendingLargestFirst() {
        val d = draft(
            entry(INCOME, 30_000_00, category = "salary"),
            entry(EXPENSE, 700_00, category = "transport"),
            entry(EXPENSE, 3_000_00), entry(EXPENSE, 1_000_50), entry(REFUND, 500_00),
            entry(EXPENSE, 200_00, category = "clothes"), entry(REFUND, 200_00, category = "clothes"),
            entry(EXPENSE, 9_000_00, deleted = true),
        )
        assertEquals(Money(30_000_00), d.income)
        assertEquals(listOf(DraftLimit("groceries", Money(3_500_50)), DraftLimit("transport", Money(700_00))), d.limits)
        assertEquals(Money.ZERO, d.leftOut)
    }

    @Test fun savingsAccountsOnlyCountAsMovedMoney() {
        val d = draft(
            entry(TRANSFER, 25_000_00, destination = "save"), entry(TRANSFER, 5_000_00, account = "save", destination = "cash"),
            entry(INCOME, 100_00, account = "save", category = "interest"), entry(EXPENSE, 50_00, account = "save"),
        )
        assertEquals(BudgetDraft(Money.ZERO, emptyList(), Money(20_000_00), Money.ZERO), d)
        assertEquals(Money.ZERO, draft(entry(TRANSFER, 1_00, account = "save", destination = "cash")).savings)
    }

    @Test fun spendingWithoutAUsableCategoryIsReported() {
        val d = draft(entry(EXPENSE, 40_00, category = null), entry(EXPENSE, 60_00, category = "archived"), entry(EXPENSE, 10_00))
        assertEquals(listOf(DraftLimit("groceries", Money(10_00))), d.limits)
        assertEquals(Money(100_00), d.leftOut)
    }

    @Test fun limitsCanBeSplitByAccount() {
        val entries = listOf(
            entry(EXPENSE, 300_00, account = "bank"), entry(EXPENSE, 100_00, account = "cash"), entry(EXPENSE, 20_00, account = "closed"),
            entry(EXPENSE, 50_00, account = "bank", category = null),
        )
        val d = BudgetDraft.fromMonth(entries, setOf("save"), usable, splitAccountIds = setOf("bank", "cash"))
        assertEquals(
            listOf(DraftLimit("groceries", Money(300_00), "bank"), DraftLimit("groceries", Money(100_00), "cash"), DraftLimit("groceries", Money(20_00))), d.limits,
        )
        assertEquals(Money(50_00), d.leftOut)
    }
}
