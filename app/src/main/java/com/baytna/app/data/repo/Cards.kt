package com.baytna.app.data.repo

import com.baytna.app.data.db.AccountEntity
import com.baytna.app.data.db.RecurringRuleEntity
import com.baytna.domain.finance.CardCycle
import com.baytna.domain.finance.CardStatus
import com.baytna.domain.model.AccountType
import com.baytna.domain.model.TransactionType
import com.baytna.domain.money.Money
import com.baytna.domain.planning.Recurrence
import com.baytna.domain.time.CAIRO
import java.time.Instant
import java.time.LocalDate

/** Where [card] stands in its cycle, or null when it is not a credit card or has no payment due day. */
fun HouseholdSnapshot.cardStatus(card: AccountEntity, today: LocalDate): CardStatus? {
    if (card.type != AccountType.CREDIT_CARD) return null
    val dueDay = card.paymentDueDay ?: return null
    return CardCycle.status(
        cardId = card.id, opening = Money(card.openingBalanceMinor), entries = nativeLedger, today = today, zone = CAIRO,
        dueDay = dueDay, statementDay = card.statementDay, minPercent = card.minPaymentPercent,
        minFloor = card.minPaymentFloorMinor?.let { Money(it) },
        trackedSince = Instant.ofEpochMilli(card.createdAt).atZone(CAIRO).toLocalDate(),
    )
}

private fun RecurringRuleEntity.isLive() = deletedAt == null && isActive && type == TransactionType.EXPENSE

/** A subscription is a recurring expense with no end date; installment plans are the ones with an end date. */
val RecurringRuleEntity.isSubscription: Boolean get() = isLive() && endDate == null

val RecurringRuleEntity.isInstallment: Boolean get() =
    isLive() && endDate != null && !LocalDate.parse(nextDueDate).isAfter(LocalDate.parse(endDate))

/** What an installment plan still has to charge, from its next payment to its last. */
fun RecurringRuleEntity.installmentsLeft(): Money {
    val end = endDate ?: return Money.ZERO
    return CardCycle.installmentsLeft(LocalDate.parse(startDate), frequency, interval, LocalDate.parse(nextDueDate),
        LocalDate.parse(end), Money(amountMinor))
}

/** "Payment 6 of 12": the number of the next payment and the total. */
fun RecurringRuleEntity.installmentProgress(): Pair<Int, Int>? {
    val end = endDate ?: return null
    val start = LocalDate.parse(startDate)
    return Recurrence.occurrenceNumber(start, frequency, interval, LocalDate.parse(nextDueDate)) to
        Recurrence.occurrenceNumber(start, frequency, interval, LocalDate.parse(end))
}

/** The monthly cost of a subscription, for totals: weekly and yearly ones are converted. */
fun RecurringRuleEntity.monthlyMinor(): Long = Recurrence.monthlyEquivalentMinor(amountMinor, frequency, interval)
