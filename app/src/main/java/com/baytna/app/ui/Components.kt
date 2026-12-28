package com.baytna.app.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.baytna.app.R
import com.baytna.app.data.db.TransactionEntity
import com.baytna.app.data.repo.HouseholdSnapshot
import com.baytna.app.data.repo.ValidationException
import com.baytna.app.data.repo.VersionConflictException
import com.baytna.app.ui.house.LitIcon
import com.baytna.app.ui.house.Ph
import com.baytna.app.ui.theme.LocalFinanceColors
import com.baytna.app.ui.theme.LocalHouseColors
import com.baytna.domain.finance.ValidationError
import com.baytna.domain.model.BudgetWarning
import com.baytna.domain.model.Ownership
import com.baytna.domain.model.TransactionType
import com.baytna.domain.money.Money
import com.baytna.domain.time.MonthStarts
import com.baytna.domain.time.Period
import java.time.YearMonth

/**
 * The shared budget-month selector used by Home, History, Budget and Insights. It always shows the household's own
 * reporting period (month start day), never a calendar month, and changing it on one page changes all four.
 */
@Composable
fun MonthSelector(month: YearMonth, onChange: (YearMonth) -> Unit, modifier: Modifier = Modifier, starts: MonthStarts = MonthStarts.CALENDAR) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onChange(month.minusMonths(1)) }) {
            Icon(Ph.CaretLeft, contentDescription = stringResource(R.string.previous_month))
        }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(Fmt.monthTitle(month, currentLocale()), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            val period = Period.month(month, starts)
            if (period != Period.month(month)) {
                // Named the same way as the Budget month setting, so the odd range explains itself.
                Text(stringResource(R.string.budget_month_label, Fmt.periodRange(period, currentLocale())),
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center)
            }
        }
        IconButton(onClick = { onChange(month.plusMonths(1)) }) {
            Icon(Ph.CaretRight, contentDescription = stringResource(R.string.next_month))
        }
    }
}

/** The top of a page inside the house: its wall, with the way back. The wall continues behind the status bar. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PageBar(title: String, onBack: () -> Unit, actions: @Composable RowScope.() -> Unit = {}) {
    val house = LocalHouseColors.current
    TopAppBar(
        title = { Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold,
            maxLines = 1, overflow = TextOverflow.Ellipsis, autoSize = TextAutoSize.StepBased(minFontSize = 14.sp, maxFontSize = 22.sp)) },
        navigationIcon = { IconButton(onClick = onBack) { Icon(Ph.ArrowLeft, stringResource(R.string.back)) } },
        actions = actions,
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = house.wall, scrolledContainerColor = house.wall, titleContentColor = house.onWall,
            navigationIconContentColor = house.onWall, actionIconContentColor = house.onWall,
        ),
    )
}

/** The colored top of a page that keeps the bottom bar: its title, then what chooses the page's period. */
@Composable
fun PageTop(
    title: String, color: Color, onColor: Color, modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {}, content: @Composable ColumnScope.() -> Unit,
) {
    CompositionLocalProvider(LocalContentColor provides onColor) {
        Column(modifier.fillMaxWidth().background(color).padding(start = 20.dp, end = 20.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                actions()
            }
            content()
        }
    }
}

/** Lets a page's colored top reach both edges of a list that pads its items by [side]. */
fun Modifier.bleed(side: Dp): Modifier = layout { measurable, constraints ->
    val extra = side.roundToPx()
    val placeable = measurable.measure(constraints.copy(minWidth = constraints.maxWidth + extra * 2, maxWidth = constraints.maxWidth + extra * 2))
    layout(constraints.maxWidth, placeable.height) { placeable.place(-extra, 0) }
}

/**
 * A section of a page: flat on the paper with a line under it, or a tinted card when [container] says it matters more
 * than its neighbours. [title] is a heading for screen readers; [icon] is decorative; [action] with
 * [onAction] adds a "See all"-style link at the end of the title row. [container] tints the whole card (alerts,
 * highlights, due soon).
 */
@Composable
fun SectionCard(
    modifier: Modifier = Modifier,
    title: String? = null,
    icon: ImageVector? = null,
    action: String? = null,
    onAction: (() -> Unit)? = null,
    container: Color = MaterialTheme.colorScheme.surfaceContainer,
    /** What the card means, behind an "i" beside the title. Warnings never go here. */
    info: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val body: @Composable ColumnScope.() -> Unit = {
        if (title != null) {
            if (info == null) {
                SectionTitle(title, icon, action, onAction)
                Spacer(Modifier.height(8.dp))
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SectionTitle(title, icon, action, onAction, Modifier.weight(1f))
                    InfoButton(title, info)
                }
            }
        }
        content()
    }
    if (container == MaterialTheme.colorScheme.surfaceContainer) {
        Column(modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = 4.dp, vertical = 8.dp), content = body)
            Spacer(Modifier.height(8.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    } else {
        Card(modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = container)) {
            Column(Modifier.padding(16.dp), content = body)
        }
    }
}

/** A bold section title with an optional leading icon and a trailing "See all"-style link. */
@Composable
fun SectionTitle(title: String, icon: ImageVector? = null, action: String? = null, onAction: (() -> Unit)? = null, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(10.dp))
        }
        Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (action != null && onAction != null) LinkButton(action, onAction)
    }
}

/** "See all" with a direction-aware arrow, as a 48 dp text button. */
@Composable
fun LinkButton(text: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, contentPadding = PaddingValues(horizontal = 8.dp)) {
        Text(text, style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.width(2.dp))
        Icon(Ph.ArrowRight, null, Modifier.size(16.dp))
    }
}

/** A small rounded status label, such as "Not set up". */
@Composable
fun StatusPill(text: String, container: Color = MaterialTheme.colorScheme.tertiaryContainer,
               content: Color = MaterialTheme.colorScheme.onTertiaryContainer) {
    Text(text, Modifier.clip(RoundedCornerShape(50)).background(container).padding(horizontal = 10.dp, vertical = 4.dp),
        style = MaterialTheme.typography.labelMedium, color = content, maxLines = 1)
}

@Composable
fun EmptyState(text: String, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun warningColor(w: BudgetWarning): Color = when (w) {
    BudgetWarning.NONE -> MaterialTheme.colorScheme.primary
    BudgetWarning.AT_75 -> LocalFinanceColors.current.warning
    BudgetWarning.AT_90 -> LocalFinanceColors.current.warning
    BudgetWarning.OVER_100 -> LocalFinanceColors.current.expense
}

@Composable
fun warningLabel(w: BudgetWarning): String? = when (w) {
    BudgetWarning.NONE -> null
    BudgetWarning.AT_75 -> stringResource(R.string.budget_warn_75)
    BudgetWarning.AT_90 -> stringResource(R.string.budget_warn_90)
    BudgetWarning.OVER_100 -> stringResource(R.string.budget_warn_100)
}

@Composable
fun BudgetProgress(percent: Long, warning: BudgetWarning, modifier: Modifier = Modifier) {
    val label = warningLabel(warning)
    LinearProgressIndicator(
        progress = { (percent.coerceIn(0, 100)) / 100f },
        modifier = modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp))
            .semantics { contentDescription = (label ?: "") + " " + percent + "%" },
        color = warningColor(warning),
        trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        drawStopIndicator = {},
    )
}

@Composable
fun amountColor(type: TransactionType): Color = when (type) {
    TransactionType.INCOME, TransactionType.REFUND -> LocalFinanceColors.current.income
    TransactionType.EXPENSE -> LocalFinanceColors.current.expense
    TransactionType.TRANSFER -> LocalFinanceColors.current.transfer
}

/** Red below zero, green above, plain text at zero (a zero is neither a gain nor a loss). */
@Composable
fun netColor(net: Money): Color = when {
    net.isNegative -> LocalFinanceColors.current.expense
    net.isPositive -> LocalFinanceColors.current.income
    else -> MaterialTheme.colorScheme.onSurface
}

@Composable
fun typeLabel(type: TransactionType): String = stringResource(
    when (type) {
        TransactionType.INCOME -> R.string.type_income
        TransactionType.EXPENSE -> R.string.type_expense
        TransactionType.TRANSFER -> R.string.type_transfer
        TransactionType.REFUND -> R.string.type_refund
    },
)

/** [counted] is the share of a split entry that the list around it counts, when that is not all of it.
 * A list of one category leaves its name out of the rows with [showCategory] off. */
@Composable
fun TransactionRow(
    tx: TransactionEntity,
    snapshot: HouseholdSnapshot,
    showDate: Boolean = false,
    horizontalPadding: Dp = 16.dp,
    counted: Money? = null,
    showCategory: Boolean = true,
    onClick: () -> Unit,
) {
    val category = tx.categoryId?.let { snapshot.categoriesById[it] }
    val account = snapshot.accountsById[tx.accountId]
    val destination = tx.destinationAccountId?.let { snapshot.accountsById[it] }
    val payer = snapshot.membersById[tx.paidByUserId]?.displayName ?: ""
    val ownerName = tx.personalOwnerUserId?.let { snapshot.membersById[it]?.displayName }
    val deleted = tx.deletedAt != null
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = horizontalPadding, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LitIcon(if (tx.type == TransactionType.TRANSFER) Ph.ArrowsLeftRight else CategoryIcons.of(category?.icon ?: "other"))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            // The note is what people remember an entry by, so it leads, and the category follows it below.
            val kind = category?.displayName() ?: typeLabel(tx.type)
            val transfer = tx.type == TransactionType.TRANSFER
            val noteLeads = !transfer && tx.note.isNotBlank()
            val title = when {
                transfer -> stringResource(R.string.transfer_from_to, account?.name ?: "", destination?.name ?: "")
                noteLeads -> tx.note
                else -> kind
            }
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            // One quiet line: what for, who, when, where and tags. It follows the screen's direction, so that a cut-off
            // line of Latin names loses its end and not its start in Arabic.
            val facts = listOfNotNull(
                if (noteLeads && showCategory) kind else null,
                payer.takeIf { it.isNotBlank() && snapshot.members.size > 1 },
                if (showDate) whenLabel(tx.occurredAt) else null,
                if (!transfer) account?.name else null,
                tx.note.takeIf { transfer && it.isNotBlank() },
            ) + com.baytna.domain.model.Tags.decode(tx.tags).map { "#$it" }
            val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl) TextDirection.Rtl else TextDirection.Ltr
            Text(facts.joinToString(" · "), style = MaterialTheme.typography.bodySmall.copy(textDirection = direction),
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        val sign = when (tx.type) {
            TransactionType.INCOME, TransactionType.REFUND -> Money(tx.amountMinor)
            TransactionType.EXPENSE -> Money(-tx.amountMinor)
            TransactionType.TRANSFER -> Money(tx.amountMinor)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                money(sign, signed = tx.type != TransactionType.TRANSFER, currency = tx.currency),
                // Spending is the ordinary case, so it stays in the text color; the minus sign says it.
                color = when {
                    deleted -> MaterialTheme.colorScheme.onSurfaceVariant
                    tx.type == TransactionType.EXPENSE -> MaterialTheme.colorScheme.onSurface
                    else -> amountColor(tx.type)
                },
                style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold,
            )
            // Foreign-currency rows also show what they counted as in EGP, or what reached the other account.
            val secondary = when {
                counted != null -> stringResource(R.string.diary_counted, money(counted, currency = tx.currency))
                tx.destinationAmountMinor != null && destination != null ->
                    "→ " + money(Money(tx.destinationAmountMinor), currency = destination.currency)
                tx.baseAmountMinor != null -> stringResource(R.string.approx_value, money(Money(tx.baseAmountMinor)))
                else -> null
            }
            if (secondary != null) {
                Text(secondary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            // What is out of the ordinary, under the amount where it does not push the names out.
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (deleted) StatusTag(stringResource(R.string.deleted_label), Tone.BAD, icon = Ph.Trash)
                if (tx.type != TransactionType.TRANSFER && tx.ownership == Ownership.PERSONAL) {
                    val other = ownerName.takeIf { tx.personalOwnerUserId != tx.paidByUserId }
                    StatusTag(other?.let { stringResource(R.string.personal_for, it) } ?: stringResource(R.string.personal), Tone.NEUTRAL,
                        icon = Ph.User)
                }
                if (com.baytna.domain.model.Splits.decode(tx.splits).size >= 2) {
                    StatusTag(stringResource(R.string.split_tag), Tone.NEUTRAL, icon = Ph.ArrowsSplit)
                }
            }
        }
    }
}

/** "Today, 10:30 AM", "Yesterday, 9:05 PM" or "25 Nov, 10:30 AM": one format for every transaction date with a time. */
@Composable
fun whenLabel(epochMs: Long): String {
    val locale = currentLocale()
    val at = java.time.Instant.ofEpochMilli(epochMs).atZone(com.baytna.domain.time.CAIRO)
    val time = at.format(java.time.format.DateTimeFormatter.ofLocalizedTime(java.time.format.FormatStyle.SHORT).withLocale(locale))
    val today = java.time.LocalDate.now(com.baytna.domain.time.CAIRO)
    return when (at.toLocalDate()) {
        today -> stringResource(R.string.today_at, time)
        today.minusDays(1) -> stringResource(R.string.yesterday_at, time)
        else -> at.format(Fmt.dateFormat("d MMM", locale)) + ", " + time
    }
}

fun errorMessage(context: Context, t: Throwable): String = when (t) {
    is VersionConflictException -> context.getString(R.string.error_conflict)
    is ValidationException -> t.errors.joinToString("\n") { context.getString(validationRes(it)) }
    else -> context.getString(R.string.error_generic, t.message ?: t.javaClass.simpleName)
}

fun validationRes(e: ValidationError): Int = when (e) {
    ValidationError.AMOUNT_NOT_POSITIVE -> R.string.err_amount
    ValidationError.ACCOUNT_REQUIRED -> R.string.err_account
    ValidationError.DESTINATION_REQUIRED -> R.string.err_destination
    ValidationError.SAME_SOURCE_AND_DESTINATION -> R.string.err_same_account
    ValidationError.DESTINATION_NOT_ALLOWED -> R.string.err_destination
    ValidationError.CATEGORY_REQUIRED -> R.string.err_category
    ValidationError.CATEGORY_TYPE_MISMATCH -> R.string.err_category
    ValidationError.CATEGORY_NOT_ALLOWED_FOR_TRANSFER -> R.string.err_category
    ValidationError.PERSONAL_OWNER_REQUIRED -> R.string.err_owner
    ValidationError.ORIGINAL_REQUIRED_FOR_REFUND -> R.string.err_refund_original
    ValidationError.ORIGINAL_NOT_EXPENSE -> R.string.err_refund_original
    ValidationError.REFUND_EXCEEDS_ORIGINAL -> R.string.err_refund_cap
    ValidationError.HAS_ACTIVE_REFUNDS -> R.string.err_has_refunds
    ValidationError.INVALID_REFERENCE -> R.string.err_reference
    ValidationError.NAME_REQUIRED -> R.string.err_name
    ValidationError.WITHDRAWAL_EXCEEDS_SAVED -> R.string.err_withdrawal
    ValidationError.GOAL_ACCOUNT_INVALID -> R.string.err_goal_account
    ValidationError.GOAL_FOLLOWS_ACCOUNT -> R.string.err_goal_follows_account
    ValidationError.INVALID_SPLIT -> R.string.err_invalid_split
    ValidationError.INVALID_GAMEYA -> R.string.err_gameya
    ValidationError.PAYMENT_EXCEEDS_REMAINING -> R.string.err_payment_exceeds
    ValidationError.MISSING_RATE -> R.string.err_missing_rate
}
