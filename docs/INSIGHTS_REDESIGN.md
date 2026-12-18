# Insights redesign (December 2026)

Source: Baytna Insights Redesign Pack (agent brief + mockup), 2026-12-15. The mockup's sample values are not used.

## Audit: what already existed

Most of the brief was already implemented in the domain layer (PRs #16, #18, #19, #20, #37, #38):

- `AdvancedInsightsCalculator.build` feeds Home and Insights from `HouseholdSnapshot.spendableLedger` (savings
  accounts removed). Transfers are excluded; refunds reduce expenses in categories, largest expenses and trend;
  deleted entries are ignored; money is `Long` piastres.
- Period = budget month (`Period.month(month, startDay)`, half-open, `Africa/Cairo`). Previous period = previous
  budget month; a missing month is not treated as a zero month (`TrendMonth.hasData`).
- Observations are deterministic rules with thresholds in `ObservationRules`, already ranked.
- Budget performance is hidden until the month has a budget with limits (`BudgetInsights.hasActiveBudget`).
- Savings goals, goal contributions, moved-to-savings transfers and zero-based allocations are separate figures.

## Mapping: existing section to new section

| Existing | New | Action |
|---|---|---|
| Month selector | Header: title, month, "Compared with", jump chips | Improve |
| Income vs expenses | Financial overview | Improve: income and expenses side by side, net cash flow box, "New" / "No previous activity" instead of a percent from zero |
| Worth noticing | What stands out | Improve: three up front, "Show N more" |
| Budget performance, Allocation | Budget (end of page, still conditional) | Move |
| 6-month trend + net chart + averages | Trend | Keep |
| Category trends + Spending by category | Spending by category | Merge into one section: amount, share, change, sort chips, top five + show all |
| Largest expenses | Largest expenses | Improve: top five + show all (was Top 5 / Top 10 chips) |
| Spending by who paid, Shared vs personal, Who paid by classification | Household breakdown | Merge into one section with three tabs |
| Savings goals | Savings goals (conditional) | Keep |

## Domain changes

- `Percent.distribute` (largest remainder) so category shares in the merged section add up to exactly 100%.
- `CategoryTrendRow.share`, filled by `AdvancedInsightsCalculator.categoryTrends`. Null when the month has no spending.
- No schema change and no migration.

## Theme

Fresh & calm palette added as a third choice in More > Appearance > Color theme (`AppPalette.FRESH`). Evergreen stays
the default. Swatches follow the pack; secondary text and expense red are a step deeper on light surfaces to keep
4.5:1 contrast (docs/UI_UX_RULES.md rule 6).

## Deferred

- Quarter, year and custom-range periods: every Insights figure, the trend and the comparisons are built per budget
  month, so other periods need a period model change across the domain. Not done here.
- "See all" for largest expenses expands in place (up to ten) instead of opening a sorted transaction list: the
  history screen has no date range or amount sort filter yet.
- Unusual-expense detection: no defensible baseline yet.
- Split transactions: not in the data model yet, so ranking rules for them are not needed.

# KPI and chart correction (December 2026)

Source: Baytna Insights KPI, Financial Semantics & Chart Redesign brief, 2026-12-18.

## KPI contract (all in `:domain`, integer piastres)

| Figure | Formula | Source |
|---|---|---|
| Income | Income entries in the budget month, savings accounts excluded | `CashFlowCalculator.summarize` |
| Expenses | Expenses minus refunds, savings accounts excluded | `CashFlowCalculator.summarize` |
| Net cash flow | Income - expenses (no transfers) | `CashFlowSummary.net` |
| Moved into savings | Transfers from a non-savings account into a Savings-type account | `CashFlowCalculator.savingsMovements` |
| Taken from savings | Transfers from a Savings-type account to a non-savings account | same |
| Net savings movement | Moved in - taken out | `SavingsMovement.net` |
| Remaining after expenses & savings | Net cash flow - net savings movement. Not a balance | `FinancialSummary.remainingAfterSavings` |
| Expense ratio, savings transfer rate, remaining ratio | Each / income, tenths of a percent, null unless income > 0, never capped | `FinancialSummary` |
| Top 5 expenses share | Net of linked refunds / net expenses | `AdvancedInsights.topExpensesTotal/Percent` |
| Goal progress | Cumulative recorded goal amount / target | `GoalMonth.saved/progressTenths/remaining` |
| Goal monthly activity | Only goal movement records dated in the month | `GoalMonth.contributed/withdrawn/movementsInMonth` |

## What changed

- "Available to spend" is retired from Insights; the figure is "Remaining after expenses & savings" with a note that
  it is not an account balance. Home still uses the old label (out of scope of this change).
- The 6-month chart shows income and expenses only. Savings transfers have their own "Savings account movements"
  chart with gross moved-in (solid) and taken-out (outlined) bars. Both charts and the net cash-flow bars share one
  selected month. Without a Savings-type account that chart says movements cannot be identified.
- Selected-month details list income, expenses, net cash flow, moved in, taken out, net savings movement, remaining
  and the three ratios.
- The category donut is replaced by one 100% stacked bar above the ranked list.
- Savings goals show cumulative progress (saved / target, percent, left) per goal; monthly contributions and
  withdrawals appear only when goal records exist in the month.

## Known limitations

- A goal's starting balance entered as a contribution record is, by the data, a contribution on that date. Nothing
  separates an opening balance from a real contribution.
- A linked goal follows transfers into its account from the goal's creation date, so the same transfer shows both as
  "Moved into savings" and as a goal contribution. They are separate figures and are never added together.
- Savings inflow/outflow drill-down to History is not added: History has no transfer-direction filter yet.
