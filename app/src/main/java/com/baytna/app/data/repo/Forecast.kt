package com.baytna.app.data.repo

import com.baytna.app.data.db.AccountEntity
import com.baytna.app.data.db.monthStarts
import com.baytna.app.ui.ExtrasState
import com.baytna.app.ui.PlanningState
import com.baytna.domain.finance.CashFlowCalculator
import com.baytna.domain.model.AccountType
import com.baytna.domain.model.TransactionType
import com.baytna.domain.money.Money
import com.baytna.domain.planning.BalanceForecast
import com.baytna.domain.planning.BalanceForecasts
import com.baytna.domain.planning.DebtDirection
import com.baytna.domain.planning.ForecastCard
import com.baytna.domain.planning.ForecastDebt
import com.baytna.domain.planning.ForecastGameya
import com.baytna.domain.planning.ForecastInput
import com.baytna.domain.planning.ForecastRule
import com.baytna.domain.planning.GameyaPlan
import com.baytna.domain.planning.Gameyas
import com.baytna.domain.planning.SavingsPlanMonth
import com.baytna.domain.time.Period
import com.baytna.domain.time.budgetMonthOf
import java.time.LocalDate

/** Everyday accounts in the household's currency. Savings accounts and credit cards have no forecast of their own. */
fun HouseholdSnapshot.forecastAccounts(): List<AccountEntity> = accounts.filter {
    it.isActive && it.currency == household.currency && it.type != AccountType.SAVINGS && it.type != AccountType.CREDIT_CARD
}

/**
 * The balance forecast of each account in [HouseholdSnapshot.forecastAccounts], and the one that pays what is not tied
 * to an account (gam'eyas, debts, savings, and cards never paid before).
 */
class HouseholdForecast(
    private val snapshot: HouseholdSnapshot,
    private val planning: PlanningState,
    extras: ExtrasState,
    private val today: LocalDate,
    /** The account picked on this phone; null or no longer usable = the one the salary goes into. */
    chosenAccountId: String?,
) {
    val accounts: List<AccountEntity> = snapshot.forecastAccounts()
    private val ids = accounts.map { it.id }.toSet()
    private val base = snapshot.household.currency

    // A rule's amount is in its account's currency, so rules on foreign accounts cannot be added to a base account.
    private val rules: List<ForecastRule> = planning.rules
        .filter { it.isActive && it.deletedAt == null && snapshot.accountsById[it.accountId]?.currency == base }
        .map {
            ForecastRule(
                it.name, it.type, Money(it.amountMinor), it.accountId, it.destinationAccountId, it.frequency, it.interval,
                LocalDate.parse(it.startDate), LocalDate.parse(it.nextDueDate), it.endDate?.let(LocalDate::parse),
            )
        }
    private val incomeRules = rules.filter { it.type == TransactionType.INCOME && it.accountId in ids }

    val nextSalary: LocalDate = BalanceForecasts.nextSalary(today, snapshot.household.monthStarts(), incomeRules)

    /** Null when there is no everyday account. */
    val mainAccountId: String? = chosenAccountId?.takeIf { it in ids }
        ?: incomeRules.maxByOrNull { it.amount.minor }?.accountId
        ?: snapshot.active.filter { it.type == TransactionType.INCOME && it.accountId in ids }.maxByOrNull { it.amountMinor }?.accountId
        ?: accounts.firstOrNull()?.id

    /** Net transfers into savings in the budget month in progress. */
    private val moved: Money = snapshot.household.monthStarts().let { starts ->
        CashFlowCalculator.savingsMovements(
            snapshot.ledgerIn(Period.month(budgetMonthOf(today, starts), starts)), snapshot.savingsAccountIds,
        ).net
    }

    private val input: ForecastInput? = mainAccountId?.let { main ->
        ForecastInput(
            rules = rules,
            cards = snapshot.accounts.filter { it.isActive && it.currency == base }.mapNotNull { card ->
                val status = snapshot.cardStatus(card, today) ?: return@mapNotNull null
                val lastPayment = snapshot.active
                    .filter { it.type == TransactionType.TRANSFER && it.destinationAccountId == card.id && it.accountId in ids }
                    .maxByOrNull { it.occurredAt }
                ForecastCard(card.id, card.name, status, card.paymentDueDay ?: return@mapNotNull null, card.statementDay, lastPayment?.accountId ?: main)
            },
            gameyas = extras.gameyas.filter { it.deletedAt == null && it.currency == base }.map {
                ForecastGameya(
                    it.name, GameyaPlan(LocalDate.parse(it.startDate), it.frequency, it.members, Money(it.contributionMinor), it.myTurn),
                    Gameyas.decodeRounds(it.paidRounds), it.payoutReceived,
                )
            },
            debts = extras.debts.filter { it.deletedAt == null && it.direction == DebtDirection.BORROWED && it.currency == base }.mapNotNull { d ->
                val due = d.dueDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return@mapNotNull null
                ForecastDebt(d.personName, extras.debtStatus(d, today).remaining, due)
            },
            savingsLeft = snapshot.household.savingsPlan.let { if (it.isSet) SavingsPlanMonth(it, moved, Money.ZERO).remaining else Money.ZERO },
            yearlyLeft = yearlyLeft(),
            savingsAccountIds = snapshot.savingsAccountIds,
            mainAccountId = main,
        )
    }

    fun of(accountId: String): BalanceForecast? {
        val i = input ?: return null
        if (accountId !in ids) return null
        return BalanceForecasts.build(accountId, snapshot.balances[accountId] ?: Money.ZERO, today, nextSalary, i)
    }

    /** What to keep for yearly costs this month. A cost whose yearly bill falls before the salary is counted as that bill. */
    private fun yearlyLeft(): Money {
        val billed = rules.filter { it.type == TransactionType.EXPENSE && it.nextDueDate.isBefore(nextSalary) }
        val billedIds = planning.yearlyCosts.filter { c -> billed.any { it.name.trim().equals(c.name.trim(), ignoreCase = true) } }
            .map { it.id }.toSet()
        return planning.yearlyPlan(today, snapshot.household.monthStarts()).toHold(snapshot.household.savingsPlan, moved, billedIds)
    }
}
