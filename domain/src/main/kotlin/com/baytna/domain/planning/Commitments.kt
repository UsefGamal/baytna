package com.baytna.domain.planning

import com.baytna.domain.time.Period
import java.time.LocalDate

/** Where one bill occurrence stands. PAID and SKIPPED are settled; the rest are still owed. */
enum class CommitmentStatus { PAID, SKIPPED, OVERDUE, DUE_TODAY, UPCOMING }

/** The schedule of one recurring bill, as stored. Dates are Cairo local dates. */
data class CommitmentRule(
    val id: String,
    val amountMinor: Long,
    val frequency: Frequency,
    val interval: Int,
    val startDate: LocalDate,
    /** The oldest occurrence not yet confirmed or skipped. */
    val nextDueDate: LocalDate,
    val isActive: Boolean,
    /** Last occurrence of an installment plan; null = no end. */
    val endDate: LocalDate? = null,
)

data class CommitmentOccurrence(val ruleId: String, val date: LocalDate, val amountMinor: Long, val status: CommitmentStatus) {
    val isOpen: Boolean get() = status == CommitmentStatus.OVERDUE || status == CommitmentStatus.DUE_TODAY || status == CommitmentStatus.UPCOMING
}

data class CommitmentsSummary(val occurrences: List<CommitmentOccurrence>) {
    val open: List<CommitmentOccurrence> get() = occurrences.filter { it.isOpen }
    val paidMinor: Long get() = occurrences.filter { it.status == CommitmentStatus.PAID }.sumOf { it.amountMinor }
    val remainingMinor: Long get() = open.sumOf { it.amountMinor }
    val paidCount: Int get() = occurrences.count { it.status == CommitmentStatus.PAID }
    val overdueCount: Int get() = occurrences.count { it.status == CommitmentStatus.OVERDUE }
    val isEmpty: Boolean get() = occurrences.isEmpty()
}

/**
 * Bills for one budget month, built from the recurring schedules (no separate engine). An occurrence is PAID when
 * its posted transaction exists ([paidAmount] returns the amount actually posted, which can differ for bills that
 * vary), SKIPPED when it is before the rule's next due date without a posting, and otherwise still owed. Paused
 * rules only show what was already settled. When [today] falls inside [period], occurrences left open from earlier
 * months are carried in as overdue, because they are still owed this month.
 */
object Commitments {
    private const val LIMIT_PER_RULE = 62

    fun forPeriod(
        rules: List<CommitmentRule>,
        period: Period,
        today: LocalDate,
        paidAmount: (ruleId: String, date: LocalDate) -> Long?,
    ): CommitmentsSummary {
        val carryOverdue = !today.isBefore(period.startDate) && !today.isAfter(period.endDateInclusive)
        val out = mutableListOf<CommitmentOccurrence>()
        for (r in rules) {
            val from = if (carryOverdue && r.isActive && r.nextDueDate.isBefore(period.startDate)) r.nextDueDate else period.startDate
            var d = Recurrence.onOrAfter(r.startDate, r.frequency, r.interval, from)
            var n = 0
            while (!d.isAfter(period.endDateInclusive) && (r.endDate == null || !d.isAfter(r.endDate)) && n < LIMIT_PER_RULE) {
                val paid = paidAmount(r.id, d)
                val status = when {
                    paid != null -> CommitmentStatus.PAID
                    d.isBefore(r.nextDueDate) -> CommitmentStatus.SKIPPED
                    !r.isActive -> null
                    d.isBefore(today) -> CommitmentStatus.OVERDUE
                    d == today -> CommitmentStatus.DUE_TODAY
                    else -> CommitmentStatus.UPCOMING
                }
                if (status != null) out += CommitmentOccurrence(r.id, d, paid ?: r.amountMinor, status)
                d = Recurrence.nextAfter(r.startDate, r.frequency, r.interval, d)
                n++
            }
        }
        return CommitmentsSummary(out.sortedWith(compareBy({ it.date }, { it.ruleId })))
    }
}
