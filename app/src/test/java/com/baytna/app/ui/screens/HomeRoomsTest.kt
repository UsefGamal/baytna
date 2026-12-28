package com.baytna.app.ui.screens

import com.baytna.app.data.db.CategoryEntity
import com.baytna.domain.finance.Allocation
import com.baytna.domain.finance.BudgetMath
import com.baytna.domain.model.AllocationType
import com.baytna.domain.model.CategoryType
import com.baytna.domain.model.LedgerEntry
import com.baytna.domain.model.TransactionType
import com.baytna.domain.money.Money
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeRoomsTest {
    private fun category(i: Int, type: CategoryType = CategoryType.EXPENSE, active: Boolean = true) = CategoryEntity(
        id = "c$i", householdId = "h", parentId = null, name = "c$i", systemKey = null, icon = "other", color = 0, type = type,
        isSystem = false, isActive = active, sortOrder = i, createdAt = 0, updatedAt = 0,
    )

    private fun spend(category: String, minor: Long, account: String = "bank") = LedgerEntry(
        id = "$category-$minor-$account", type = TransactionType.EXPENSE, amount = Money(minor), accountId = account, categoryId = category,
        paidByUserId = "u", occurredAtEpochMs = 0,
    )

    private fun limit(category: String, minor: Long, account: String? = null) =
        Allocation("$category-$account", AllocationType.CATEGORY_LIMIT, category, Money(minor), accountId = account)

    @Test
    fun `without a budget only rooms with spending show, and none has a limit`() {
        val rooms = homeRooms((1..4).map { category(it) }, null, mapOf("c3" to Money(50), "c1" to Money(10)))
        assertEquals(listOf("c1", "c3"), rooms.map { it.category.id })
        assertTrue(rooms.all { it.limit == null && it.used == null && !it.over })
    }

    @Test
    fun `a new month without spending still shows the household's rooms, but no income or archived ones`() {
        val rooms = homeRooms(listOf(category(1), category(2, CategoryType.INCOME), category(3, active = false)), null, emptyMap())
        assertEquals(listOf("c1"), rooms.map { it.category.id })
    }

    @Test
    fun `limits for single accounts of one category add up in one window`() {
        val report = BudgetMath.report(Money(1_000), listOf(limit("c1", 300, "bank"), limit("c1", 200, "cash")),
            listOf(spend("c1", 100), spend("c1", 50, "cash")))
        val room = homeRooms(listOf(category(1)), report, mapOf("c1" to Money(150))).single()
        assertEquals(Money(500), room.limit)
        assertEquals(Money(350), room.left)
        assertEquals(0.3f, room.used!!, 0.001f)
        assertFalse(room.over)
    }

    @Test
    fun `at most seven rooms, over the limit first in, in the household's order`() {
        val categories = (1..10).map { category(it) }
        val report = BudgetMath.report(Money(100_000), (1..9).map { limit("c$it", 1_000L * it) }, listOf(spend("c1", 1_500), spend("c10", 20)))
        val rooms = homeRooms(categories, report, mapOf("c1" to Money(1_500), "c10" to Money(20)))
        assertEquals(listOf("c1", "c4", "c5", "c6", "c7", "c8", "c9"), rooms.map { it.category.id })
        assertTrue(rooms.first().over)
        assertNull(homeRooms(listOf(category(10)), report, mapOf("c10" to Money(20))).single().limit)
    }

    @Test
    fun `the amount per day follows the tighter of the balance and the budget`() {
        assertEquals(Money(265), perDay(Money(1_060), Money(5_482), 4))
        assertEquals(Money(100), perDay(Money(1_060), Money(100), 4))
        assertEquals(Money(265), perDay(Money(1_060), null, 4))
        assertNull(perDay(Money(-5), Money(100), 4))
    }

    @Test
    fun `rooms with money left help the one that is over`() {
        val carried = limit("c5", 100).copy(rollover = Money(900))
        val report = BudgetMath.report(
            Money(10_000), listOf(limit("c1", 500), limit("c2", 900), limit("c3", 400), limit("c4", 800, "visa"), carried, limit("c6", 50)),
            listOf(spend("c1", 800), spend("c2", 100), spend("c3", 250), spend("c6", 50)),
        )
        val (room, options) = helpers(report, "c1")!!
        assertEquals(Money(-300), room.remaining)
        // c4 is for one card only, c6 has nothing left, and c5 can give only this month's own limit.
        assertEquals(listOf("c2" to Money(300), "c3" to Money(150), "c5" to Money(100)), options.map { it.line.allocation.categoryId to it.amount })
        assertEquals(Money(500), options.first().keeps)
        assertNull(helpers(report, "c2"))
    }

    @Test
    fun `a category with a limit per account is changed line by line`() {
        val report = BudgetMath.report(Money(1_000), listOf(limit("c1", 100, "visa"), limit("c1", 100), limit("c2", 500)), listOf(spend("c1", 400, "visa")))
        assertNull(helpers(report, "c1"))
    }
}
