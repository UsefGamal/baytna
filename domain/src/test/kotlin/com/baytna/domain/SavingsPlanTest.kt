package com.baytna.domain

import com.baytna.domain.finance.SavingsMovement
import com.baytna.domain.money.Money
import com.baytna.domain.planning.SavingsPlan
import com.baytna.domain.planning.SavingsPlanMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SavingsPlanTest {
    private fun month(movedIn: Long, takenOut: Long = 0, income: Long = 40_000_00, plan: SavingsPlan = SavingsPlan.of(10_000_00, 60)) =
        SavingsPlanMonth.of(plan, SavingsMovement(Money(movedIn), Money(takenOut)), Money(income))

    @Test fun percentageSplitsTheAmountExactly() {
        val p = SavingsPlan.of(10_000_00, 60)
        assertEquals(Money(6_000_00), p.toInvest)
        assertEquals(Money(4_000_00), p.toKeep)
        val odd = SavingsPlan.of(33_33, 35)
        assertEquals(Money(11_66), odd.toInvest)
        assertEquals(odd.monthly, odd.toInvest + odd.toKeep)
    }

    @Test fun outOfRangeValuesAreClamped() {
        assertEquals(100, SavingsPlan.of(1, 140).investPercent)
        assertEquals(0, SavingsPlan.of(1, -5).investPercent)
        assertFalse(SavingsPlan.of(-1, 50).isSet)
        assertFalse(month(0, plan = SavingsPlan.of(0, 50)).done)
    }

    @Test fun progressIsNetOfMoneyTakenBack() {
        val m = month(movedIn = 8_000_00, takenOut = 3_000_00)
        assertEquals(Money(5_000_00), m.remaining)
        assertEquals(50L, m.percent)
        assertEquals(25, m.shareOfIncome)
        assertNull(month(0, income = 0).shareOfIncome)
        assertEquals(0L, month(movedIn = 0, takenOut = 500_00).percent)
    }

    @Test fun showsHundredPercentOnlyWhenDone() {
        val almost = month(movedIn = 9_999_00)
        assertFalse(almost.done)
        assertEquals(99L, almost.percent)
        val over = month(movedIn = 12_000_00)
        assertTrue(over.done)
        assertEquals(100L, over.percent)
        assertEquals(Money.ZERO, over.remaining)
    }

    @Test fun holdsOnlyWhatIsAvailable() {
        val m = month(movedIn = 4_000_00)
        assertEquals(Money(6_000_00), m.held(Money(20_000_00)))
        assertEquals(Money(2_000_00), m.held(Money(2_000_00)))
        assertEquals(Money.ZERO, m.held(Money(-500_00)))
        assertEquals(Money.ZERO, month(movedIn = 10_000_00).held(Money(20_000_00)))
    }
}
