package com.baytna.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.baytna.app.R
import com.baytna.app.ui.Fmt
import com.baytna.app.ui.HIDDEN_AMOUNT
import com.baytna.app.ui.LocalHideAmounts
import com.baytna.app.ui.RollingText
import com.baytna.app.ui.currentLocale
import com.baytna.app.ui.house.CatMood
import com.baytna.app.ui.house.MishmishHead
import com.baytna.app.ui.house.Ph
import com.baytna.app.ui.house.PickWindow
import com.baytna.app.ui.theme.HouseTokens
import com.baytna.app.ui.theme.LocalHouseColors
import com.baytna.domain.finance.CashFlowCalculator
import com.baytna.domain.model.LedgerEntry
import com.baytna.domain.model.TransactionType
import com.baytna.domain.money.Money
import java.time.YearMonth

/** Stands for "no category" among the lit rooms. */
internal const val NO_ROOM = ""

/** The lit rooms after tapping [id]. An empty list means every room is lit, so the first tap leaves only that room lit. */
internal fun toggleRoom(lit: List<String>, id: String): List<String> = if (id in lit) lit - id else lit + id

/** True when the entry belongs to a lit room. Transfers have no room, so they show only while every room is lit. */
internal fun LedgerEntry.inRooms(lit: List<String>): Boolean =
    lit.isEmpty() || (type != TransactionType.TRANSFER && (categoryId ?: NO_ROOM) in lit)

/** The one figure over the diary, always for exactly the entries listed below it. */
internal sealed interface DiaryTotal {
    data class Spent(val amount: Money) : DiaryTotal
    data class CameIn(val amount: Money) : DiaryTotal
    data class Entries(val count: Int) : DiaryTotal
}

/**
 * What the listed [entries] (in EGP) add up to: spending net of refunds, else income. Savings accounts are left out as
 * everywhere else, and transfers are neither, so a list of only those says how many entries it has: [listed].
 */
internal fun diaryTotal(entries: List<LedgerEntry>, savingsAccountIds: Set<String>, listed: Int): DiaryTotal {
    val sum = CashFlowCalculator.summarize(CashFlowCalculator.spendable(entries, savingsAccountIds))
    return when {
        sum.grossExpenses.isPositive || sum.refunds.isPositive || listed == 0 -> DiaryTotal.Spent(sum.expenses)
        sum.income.isPositive -> DiaryTotal.CameIn(sum.income)
        else -> DiaryTotal.Entries(listed)
    }
}

/** The sky over the diary: the month, search, and what the list adds up to. [room] is the name of the only lit room. */
@Composable
internal fun DiarySky(
    month: YearMonth, total: DiaryTotal, litCount: Int, room: String?, mood: CatMood,
    query: String?, onQuery: (String?) -> Unit, onMonth: () -> Unit, onBack: (() -> Unit)?, onInsights: (() -> Unit)?,
) {
    val house = LocalHouseColors.current
    CompositionLocalProvider(LocalContentColor provides house.onSky) {
        Column(Modifier.fillMaxWidth().background(house.sky)) {
            Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
                TextButton(onClick = onMonth, colors = ButtonDefaults.textButtonColors(contentColor = house.onSky)) {
                    Text(Fmt.monthTitle(month, currentLocale()), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Icon(Ph.CaretDown, stringResource(R.string.pick_month), Modifier.padding(start = 6.dp).size(16.dp))
                }
                Spacer(Modifier.weight(1f))
                if (onInsights != null) IconButton(onClick = onInsights) { Icon(Ph.ChartBar, stringResource(R.string.tab_insights), Modifier.size(26.dp)) }
                IconButton(onClick = { onQuery(if (query == null) "" else null) }) {
                    if (query == null) Icon(Ph.MagnifyingGlass, stringResource(R.string.diary_search), Modifier.size(26.dp))
                    else Icon(Icons.Filled.Close, stringResource(R.string.diary_search_close), Modifier.size(26.dp))
                }
            }
            if (query != null) SearchField(query, onQuery)
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp), verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f).padding(bottom = 12.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
                    val locale = currentLocale()
                    val number = when (total) {
                        is DiaryTotal.Entries -> Fmt.number(Money(total.count * 100L), locale)
                        is DiaryTotal.Spent -> if (LocalHideAmounts.current) HIDDEN_AMOUNT else Fmt.number(total.amount, locale)
                        is DiaryTotal.CameIn -> if (LocalHideAmounts.current) HIDDEN_AMOUNT else Fmt.number(total.amount, locale)
                    }
                    RollingText((total as? DiaryTotal.Spent)?.amount?.minor ?: 0L, number) { shown ->
                        Text(shown, maxLines = 1, softWrap = false, fontWeight = FontWeight.Bold,
                            autoSize = TextAutoSize.StepBased(minFontSize = 22.sp, maxFontSize = 44.sp),
                            style = MaterialTheme.typography.displayMedium.copy(lineHeight = 1.15.em))
                    }
                    val words = when (total) {
                        is DiaryTotal.Entries -> pluralStringResource(R.plurals.diary_entries, total.count)
                        is DiaryTotal.CameIn -> stringResource(R.string.diary_came_in)
                        is DiaryTotal.Spent -> when {
                            room != null -> stringResource(R.string.diary_spent_room, room)
                            litCount > 0 -> pluralStringResource(R.plurals.diary_spent_rooms, litCount, litCount)
                            else -> stringResource(R.string.diary_spent)
                        }
                    }
                    Text(words, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                }
                // The head rests on the sill below.
                MishmishHead(mood, Modifier.padding(start = 12.dp).width(92.dp))
            }
            Box(Modifier.fillMaxWidth().height(8.dp).background(HouseTokens.Trim))
        }
    }
}

@Composable
private fun SearchField(query: String, onQuery: (String) -> Unit) {
    val focus = remember { FocusRequester() }
    // Only a search just opened takes the keyboard, not one restored with its text.
    LaunchedEffect(Unit) { if (query.isEmpty()) focus.requestFocus() }
    val scheme = MaterialTheme.colorScheme
    OutlinedTextField(
        query, onQuery, Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 8.dp).focusRequester(focus),
        singleLine = true, shape = CircleShape,
        leadingIcon = { Icon(Ph.MagnifyingGlass, null, Modifier.size(22.dp)) },
        placeholder = { Text(stringResource(R.string.search_transactions), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = scheme.onSurface, unfocusedTextColor = scheme.onSurface,
            focusedContainerColor = scheme.surface, unfocusedContainerColor = scheme.surface,
            focusedBorderColor = scheme.onSurface, unfocusedBorderColor = scheme.outline,
        ),
    )
}

/** One window of the diary's wall. */
internal data class DiaryRoom(val id: String, val name: String, val icon: ImageVector)

/** The rooms with entries this month, side by side. A lit window is shown in the list, a shut one is left out. */
@Composable
internal fun DiaryWindows(rooms: List<DiaryRoom>, lit: List<String>, onToggle: (String) -> Unit) {
    val house = LocalHouseColors.current
    Row(
        Modifier.fillMaxWidth().background(house.wall).horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        rooms.forEach { room ->
            val picked = room.id in lit
            Column(
                Modifier.width(76.dp).clip(RoundedCornerShape(12.dp)).toggleable(picked, role = Role.Checkbox) { onToggle(room.id) }.padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                PickWindow(room.icon, picked || lit.isEmpty(), Modifier.width(52.dp), frame = HouseTokens.Trim)
                Text(room.name, Modifier.padding(top = 3.dp), color = house.onWall, style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (picked) FontWeight.Bold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 12.sp))
            }
        }
    }
}
