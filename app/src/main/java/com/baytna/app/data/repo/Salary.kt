package com.baytna.app.data.repo

import com.baytna.domain.finance.CashFlowCalculator
import com.baytna.domain.invest.PortfolioHistory
import com.baytna.domain.invest.PortfolioPoint
import com.baytna.domain.model.CategoryType
import com.baytna.domain.money.Money
import com.baytna.domain.planning.SalaryArrival
import com.baytna.domain.planning.SalaryChecklist
import com.baytna.domain.planning.SalaryDay
import com.baytna.domain.planning.SalaryStep
import com.baytna.domain.time.MonthStarts
import java.time.LocalDate

/**
 * The checklist for the newest salary, with each step read from the household's records; null when no recent salary is
 * recorded. [marked] holds the steps ticked by hand on this phone, as "month:step".
 */
fun HouseholdSnapshot.salaryChecklist(starts: MonthStarts, today: LocalDate, history: List<PortfolioPoint>, marked: Set<String>): SalaryChecklist? {
    val salaryCategories = categories.filter { it.systemKey == "salary" && it.type == CategoryType.INCOME }.map { it.id }.toSet()
    val arrival = SalaryDay.latest(spendableLedger, salaryCategories, starts, today) ?: return null
    return SalaryDay.checklist(
        arrival, starts, household.savingsPlan,
        moved = savedSince(arrival, starts),
        invested = investedSince(history, arrival, starts),
        marked = SalaryStep.entries.filter { "${arrival.month}:${it.name}" in marked }.toSet(),
    )
}

/** Net transfers into savings since this salary arrived. */
fun HouseholdSnapshot.savedSince(arrival: SalaryArrival, starts: MonthStarts): Money =
    CashFlowCalculator.savingsMovements(ledgerIn(SalaryDay.period(arrival, starts)), savingsAccountIds).net

/** Net money put into investments since this salary arrived; null while this phone has no portfolio history for it. */
fun investedSince(history: List<PortfolioPoint>, arrival: SalaryArrival, starts: MonthStarts): Money? =
    PortfolioHistory.waterfall(history, SalaryDay.period(arrival, starts))?.let { it.putIn - it.takenOut }
