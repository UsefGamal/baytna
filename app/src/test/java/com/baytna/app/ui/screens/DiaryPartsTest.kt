package com.baytna.app.ui.screens

import com.baytna.domain.model.LedgerEntry
import com.baytna.domain.model.TransactionType
import com.baytna.domain.money.Money
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiaryPartsTest {
    private fun entry(type: TransactionType, minor: Long, category: String? = "food", account: String = "bank") = LedgerEntry(
        id = "$type$minor", type = type, amount = Money(minor), accountId = account, categoryId = category, paidByUserId = "u", occurredAtEpochMs = 0)

    @Test
    fun `the first tap lights only that room and the last one lights them all`() {
        val food = toggleRoom(emptyList(), "food")
        assertEquals(listOf("food"), food)
        assertEquals(listOf("food", "car"), toggleRoom(food, "car"))
        assertEquals(emptyList<String>(), toggleRoom(food, "food"))
    }

    @Test
    fun `lit rooms choose the entries`() {
        val transfer = entry(TransactionType.TRANSFER, 100, category = null)
        val uncategorized = entry(TransactionType.EXPENSE, 100, category = null)
        assertTrue(transfer.inRooms(emptyList()))
        assertFalse(transfer.inRooms(listOf(NO_ROOM)))
        assertTrue(uncategorized.inRooms(listOf(NO_ROOM)))
        assertFalse(uncategorized.inRooms(listOf("food")))
        assertTrue(entry(TransactionType.EXPENSE, 100).inRooms(listOf("car", "food")))
    }

    @Test
    fun `the figure is spending without savings accounts, then income, then a count`() {
        val expense = entry(TransactionType.EXPENSE, 500)
        val income = entry(TransactionType.INCOME, 9_000, category = "salary")
        val transfer = entry(TransactionType.TRANSFER, 700, category = null)
        val fee = entry(TransactionType.EXPENSE, 50, account = "savings")
        val savings = setOf("savings")
        assertEquals(DiaryTotal.Spent(Money(400)), diaryTotal(listOf(expense, entry(TransactionType.REFUND, 100), income, transfer, fee), savings, 5))
        assertEquals(DiaryTotal.CameIn(Money(9_000)), diaryTotal(listOf(income, transfer), savings, 2))
        assertEquals(DiaryTotal.Entries(1), diaryTotal(listOf(transfer), savings, 1))
        assertEquals(DiaryTotal.Spent(Money.ZERO), diaryTotal(emptyList(), savings, 0))
        assertEquals(DiaryTotal.Entries(1), diaryTotal(listOf(expense.copy(deleted = true)), savings, 1))
    }
}
