package com.baytna.app

import com.baytna.app.ui.Fmt
import com.baytna.domain.money.Money
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class FmtNumberTest {
    private fun whole(minor: Long, currency: String = "EGP") = Fmt.number(Money(minor), Locale.ENGLISH, currency = currency, whole = true)

    @Test fun `summaries round to the nearest pound`() {
        assertEquals("19,983", whole(19_983_33))
        assertEquals("9,667", whole(9_666_67))
        assertEquals("−9,667", whole(-9_666_67))
        assertEquals("40,000", whole(40_000_00))
    }

    @Test fun `amounts under a pound and other currencies keep their decimals`() {
        assertEquals("0.40", whole(40))
        assertEquals("2.55", whole(255, "GOLD21"))
    }

    @Test fun `details stay exact`() = assertEquals("19,983.33", Fmt.number(Money(19_983_33), Locale.ENGLISH))
}
