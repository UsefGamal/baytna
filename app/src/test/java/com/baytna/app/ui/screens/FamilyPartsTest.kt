package com.baytna.app.ui.screens

import com.baytna.domain.model.AccountType
import com.baytna.domain.money.Money
import org.junit.Assert.assertEquals
import org.junit.Test

class FamilyPartsTest {
    @Test
    fun `a credit card shows what is owed without a minus`() {
        assertEquals(BalanceFact(Money(2_100), owed = true), balanceFact(AccountType.CREDIT_CARD, Money(-2_100)))
        assertEquals(BalanceFact(Money(300), owed = false), balanceFact(AccountType.CREDIT_CARD, Money(300)))
    }

    @Test
    fun `any other account keeps its sign`() {
        assertEquals(BalanceFact(Money(-50), owed = false), balanceFact(AccountType.BANK, Money(-50)))
        assertEquals(BalanceFact(Money.ZERO, owed = false), balanceFact(AccountType.CASH, Money.ZERO))
    }
}
