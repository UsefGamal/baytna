package com.baytna.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.baytna.app.R
import com.baytna.app.data.db.CategoryEntity
import com.baytna.app.ui.CategoryIcons
import com.baytna.app.ui.currentLocale
import com.baytna.app.ui.displayName
import com.baytna.app.ui.house.CatMood
import com.baytna.app.ui.house.EmptyWindow
import com.baytna.app.ui.house.MishmishHead
import com.baytna.app.ui.house.Ph
import com.baytna.app.ui.house.PickWindow
import com.baytna.app.ui.theme.HouseTokens
import com.baytna.app.ui.theme.LocalHouseColors
import com.baytna.app.ui.typeLabel
import com.baytna.domain.finance.BudgetReport
import com.baytna.domain.model.TransactionType
import com.baytna.domain.money.Money
import java.text.DecimalFormatSymbols
import java.text.NumberFormat
import java.util.Locale

/** The pad's keys: a digit, '.' or [DELETE]. The amount is kept in plain digits whatever the language shows. */
internal const val DELETE = '<'
private const val MAX_WHOLE_DIGITS = 9

/** [text] after pressing [key]: at most nine whole digits and two decimals, and never a leading zero like "05". */
internal fun typeAmount(text: String, key: Char): String {
    if (key == DELETE) return text.dropLast(1)
    val point = text.indexOf('.')
    return when {
        key == '.' -> if (point >= 0) text else text.ifEmpty { "0" } + "."
        point >= 0 -> if (text.length - point > 2) text else text + key
        text == "0" -> key.toString()
        text.length >= MAX_WHOLE_DIGITS -> text
        else -> text + key
    }
}

/** The typed amount with the language's digits and grouping, keeping a point just typed: "1250." shows as "1,250.". */
internal fun shownAmount(text: String, locale: Locale): String {
    val whole = text.substringBefore('.').ifEmpty { "0" }.toLongOrNull() ?: return text
    val symbols = DecimalFormatSymbols.getInstance(locale)
    val number = NumberFormat.getIntegerInstance(locale).format(whole)
    if ('.' !in text) return number
    return number + symbols.decimalSeparator + text.substringAfter('.').map { symbols.zeroDigit + (it - '0') }.joinToString("")
}

/** What the limit covering this category and account keeps once [amount] is spent. Null without such a limit. */
internal fun leftAfter(report: BudgetReport, categoryId: String, accountId: String?, amount: Money): Money? {
    val lines = report.lines.filter { it.allocation.categoryId == categoryId }
    val line = lines.firstOrNull { it.allocation.accountId != null && it.allocation.accountId == accountId }
        ?: lines.firstOrNull { it.allocation.accountId == null } ?: return null
    return line.remaining - amount
}

/** Spending, income, refund or transfer, as words on the wall. */
@Composable
internal fun TypeTabs(type: TransactionType, onPick: (TransactionType) -> Unit) {
    val house = LocalHouseColors.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp).selectableGroup()) {
        TransactionType.entries.forEach { t ->
            val on = t == type
            Box(
                Modifier.weight(1f).height(48.dp).selectable(on, role = Role.RadioButton) { onPick(t) }.padding(horizontal = 3.dp, vertical = 6.dp)
                    .background(if (on) HouseTokens.Trim else house.wall, CircleShape).padding(horizontal = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(typeLabel(t), maxLines = 1, color = if (on) HouseTokens.Ink else house.onWall, style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
                    autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 14.sp))
            }
        }
    }
}

/** The amount being typed. Tapping it shows or hides the number pad. */
@Composable
internal fun BigAmount(text: String, symbol: String, wrong: Boolean, onClick: () -> Unit) {
    val house = LocalHouseColors.current
    val label = stringResource(R.string.amount)
    val pad = stringResource(R.string.add_number_pad)
    Row(
        Modifier.fillMaxWidth().clickable(onClickLabel = pad, onClick = onClick).padding(horizontal = 20.dp)
            .semantics(mergeDescendants = true) { contentDescription = label; liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.Center,
    ) {
        Text(shownAmount(text, currentLocale()), Modifier.weight(1f, fill = false).alignByBaseline(), maxLines = 1, softWrap = false,
            color = if (text.isEmpty()) house.onWall.copy(alpha = 0.75f) else house.onWall, fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.displayLarge, autoSize = TextAutoSize.StepBased(minFontSize = 26.sp, maxFontSize = 56.sp))
        Text(symbol, Modifier.alignByBaseline().padding(start = 8.dp), color = house.onWall, style = MaterialTheme.typography.titleMedium)
    }
    if (wrong) {
        Text(stringResource(R.string.add_amount_wrong), Modifier.padding(horizontal = 20.dp), color = house.onWall, style = MaterialTheme.typography.bodySmall)
    }
}

/** The categories as windows: the chosen one is lit. [onMore] adds a last window that shows the rest. */
@Composable
internal fun CategoryWindows(categories: List<CategoryEntity>, selected: String?, onMore: (() -> Unit)?, onPick: (String) -> Unit) {
    val house = LocalHouseColors.current
    Column(Modifier.padding(horizontal = 10.dp).selectableGroup()) {
        (if (onMore != null) categories + null else categories).chunked(4).forEach { floor ->
            Row(Modifier.fillMaxWidth()) {
                floor.forEach { c ->
                    val on = c != null && c.id == selected
                    val press = if (c != null) Modifier.selectable(on, role = Role.RadioButton) { onPick(c.id) }
                        else Modifier.clickable(role = Role.Button) { onMore?.invoke() }
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).then(press).padding(vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        if (c != null) PickWindow(CategoryIcons.of(c.icon), on, Modifier.width(54.dp))
                        else EmptyWindow(Ph.SquaresFour, house.onWall, Modifier.width(54.dp))
                        Text(c?.displayName() ?: stringResource(R.string.rooms_all), Modifier.padding(top = 3.dp), color = house.onWall,
                            style = MaterialTheme.typography.labelMedium, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, maxLines = 1,
                            autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 12.sp), overflow = TextOverflow.Ellipsis)
                    }
                }
                repeat(4 - floor.size) { Box(Modifier.weight(1f)) }
            }
        }
    }
}

/** Mishmish peeking over the sill with a word about this entry. */
@Composable
internal fun CatHint(text: String, happy: Boolean) {
    Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 16.dp, top = 6.dp), verticalAlignment = Alignment.Bottom) {
        MishmishHead(if (happy) CatMood.HAPPY else CatMood.LOOKING, Modifier.width(78.dp).offset(y = 6.dp))
        Text(
            text,
            Modifier.weight(1f).padding(start = 10.dp, bottom = 12.dp)
                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomEnd = 16.dp, bottomStart = 4.dp))
                .padding(horizontal = 14.dp, vertical = 9.dp).semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

/** Who paid: one pill per member, sharing the width while they fit. */
@Composable
internal fun PayerPills(members: List<Pair<String, String>>, selected: String, onPick: (String) -> Unit) {
    val label = stringResource(R.string.paid_by_label)
    val wide = members.size <= 2
    Row(
        Modifier.fillMaxWidth().then(if (wide) Modifier else Modifier.horizontalScroll(rememberScrollState())).selectableGroup()
            .semantics { contentDescription = label },
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        members.forEach { (id, name) ->
            val on = id == selected
            Row(
                (if (wide) Modifier.weight(1f) else Modifier).heightIn(min = 48.dp).clip(CircleShape)
                    .background(if (on) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surface)
                    .border(if (on) 2.dp else 1.dp, if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline, CircleShape)
                    .selectable(on, role = Role.RadioButton) { onPick(id) }.padding(start = 8.dp, end = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(32.dp).background(MaterialTheme.colorScheme.primary, CircleShape), contentAlignment = Alignment.Center) {
                    Text(name.take(1).uppercase(), color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                }
                Text(name, Modifier.padding(start = 10.dp), style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** A choice that already has an answer: it shows the answer, and tapping opens the others. */
@Composable
internal fun PickerButton(label: String, value: String, modifier: Modifier = Modifier, icon: ImageVector = Ph.CaretDown, onClick: () -> Unit) {
    Column(
        modifier.heightIn(min = 52.dp).clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 6.dp, vertical = 6.dp)
            .semantics(mergeDescendants = true) {},
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(value, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icon(icon, null, Modifier.padding(start = 4.dp).size(14.dp))
        }
    }
}

/** The number pad. Digits keep their phone order in Arabic too; long-pressing delete clears the amount. */
@Composable
internal fun NumberPad(onKey: (Char) -> Unit, onClear: () -> Unit) {
    val symbols = DecimalFormatSymbols.getInstance(currentLocale())
    val delete = stringResource(R.string.add_delete_digit)
    val clear = stringResource(R.string.add_clear_amount)
    val point = stringResource(R.string.add_point)
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            listOf("123", "456", "789", ".0$DELETE").forEach { row ->
                Row(Modifier.fillMaxWidth().height(48.dp)) {
                    row.forEach { key ->
                        val press = if (key == DELETE) Modifier.combinedClickable(role = Role.Button, onLongClickLabel = clear, onLongClick = onClear) { onKey(key) }
                            else Modifier.clickable(role = Role.Button) { onKey(key) }
                        Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(12.dp)).then(press), contentAlignment = Alignment.Center) {
                            when (key) {
                                DELETE -> Icon(Icons.AutoMirrored.Filled.Backspace, delete, Modifier.size(24.dp))
                                '.' -> Text(symbols.decimalSeparator.toString(), Modifier.semantics { contentDescription = point },
                                    style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                                else -> Text((symbols.zeroDigit + (key - '0')).toString(), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }
    }
}
