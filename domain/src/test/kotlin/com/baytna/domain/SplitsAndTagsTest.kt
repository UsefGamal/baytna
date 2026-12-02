package com.baytna.domain

import com.baytna.domain.model.SplitLine
import com.baytna.domain.model.Splits
import com.baytna.domain.model.Tags
import com.baytna.domain.money.Money
import com.baytna.domain.planning.Frequency
import com.baytna.domain.planning.Recurrence
import java.time.LocalDate
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue

class SplitsAndTagsTest {
    @Test fun splitsRoundTripAndMustAddUp() {
        val lines = listOf(SplitLine("a", Money(700)), SplitLine("b", Money(300)))
        assertEquals(lines, Splits.decode(Splits.encode(lines)))
        assertEquals(emptyList<Any>(), Splits.decode(""))
        assertTrue(Splits.isValid(Money(1000), lines))
        assertFalse(Splits.isValid(Money(999), lines))
        assertFalse(Splits.isValid(Money(1000), listOf(SplitLine("a", Money(1000)))))
        assertFalse(Splits.isValid(Money(1000), listOf(SplitLine("a", Money(500)), SplitLine("a", Money(500)))))
        assertFalse(Splits.isValid(Money(1000), listOf(SplitLine("a", Money(1100)), SplitLine("b", Money(-100)))))
    }

    @Test fun tagsAreTrimmedAndDeduplicated() {
        assertEquals(listOf("Ramadan", "Trip"), Tags.parse(" #Ramadan, ramadan ,Trip,, "))
        assertEquals(listOf("Ramadan", "Trip"), Tags.decode(Tags.encode(listOf("Ramadan", "Trip"))))
        assertEquals(emptyList<Any>(), Tags.decode(""))
    }

    @Test fun occurrenceNumberCountsInstallments() {
        val start = LocalDate.of(2026, 1, 31)
        assertEquals(1, Recurrence.occurrenceNumber(start, Frequency.MONTHLY, 1, start))
        assertEquals(12, Recurrence.occurrenceNumber(start, Frequency.MONTHLY, 1, Recurrence.occurrence(start, Frequency.MONTHLY, 1, 11)))
    }
}
