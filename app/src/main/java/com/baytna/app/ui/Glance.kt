package com.baytna.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.baytna.app.R
import com.baytna.app.ui.theme.LocalFinanceColors

/** What a [StatusTag] says about the thing beside it. */
enum class Tone { GOOD, WARN, BAD, NEUTRAL }

@Composable
fun toneColor(tone: Tone): Color = when (tone) {
    Tone.GOOD -> MaterialTheme.colorScheme.primary
    Tone.WARN -> LocalFinanceColors.current.warning
    Tone.BAD -> LocalFinanceColors.current.expense
    Tone.NEUTRAL -> MaterialTheme.colorScheme.onSurfaceVariant
}

/** A small state label: an icon and a word, never color alone. Not tappable; use a chip for choices. */
@Composable
fun StatusTag(
    text: String,
    tone: Tone,
    modifier: Modifier = Modifier,
    icon: ImageVector? = when (tone) {
        Tone.GOOD -> Icons.Filled.CheckCircle
        Tone.WARN -> Icons.Filled.Warning
        Tone.BAD -> Icons.Filled.Error
        Tone.NEUTRAL -> null
    },
) {
    val scheme = MaterialTheme.colorScheme
    val (container, content) = when (tone) {
        Tone.GOOD -> scheme.primaryContainer to scheme.onPrimaryContainer
        Tone.WARN -> scheme.tertiaryContainer to scheme.onTertiaryContainer
        Tone.BAD -> LocalFinanceColors.current.expense.let { it.copy(alpha = 0.12f) to it }
        Tone.NEUTRAL -> scheme.surfaceContainerHigh to scheme.onSurfaceVariant
    }
    Row(
        modifier.clip(RoundedCornerShape(8.dp)).background(container).padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(14.dp), tint = content)
            Spacer(Modifier.width(4.dp))
        }
        Text(text, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = content,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The one large number of a card. Shrinks to fit instead of cutting digits off. */
@Composable
fun HeroAmount(text: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurface) {
    Text(text, modifier.fillMaxWidth(), color = color, style = MaterialTheme.typography.headlineLarge.copy(lineHeight = 1.4.em), fontWeight = FontWeight.Bold,
        maxLines = 1, autoSize = TextAutoSize.StepBased(minFontSize = 16.sp, maxFontSize = 32.sp))
}

/** A supporting figure under the large number: icon and label, then the value. */
@Composable
fun MiniFigure(icon: ImageVector, label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = 8.dp, vertical = 8.dp).semantics(mergeDescendants = true) {},
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(14.dp), tint = color)
            Spacer(Modifier.width(4.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = 12.sp))
        }
        Text(value, color = color, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
            maxLines = 1, autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 16.sp))
    }
}

/** An "i" beside a title that opens [content] in a [DetailsSheet]. For extra help only: warnings stay on the page. */
@Composable
fun InfoButton(title: String, content: @Composable ColumnScope.() -> Unit) {
    var open by remember { mutableStateOf(false) }
    IconButton(onClick = { open = true }) {
        Icon(Icons.Outlined.Info, stringResource(R.string.about_title, title), Modifier.size(20.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (open) DetailsSheet(title, onDismiss = { open = false }, content = content)
}

/** The second level of a card: how a figure is worked out, or what it means. Never opens another sheet. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailsSheet(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) { DetailsSheetBody(title, onDismiss, content) }
}

@Composable
internal fun DetailsSheetBody(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 20.dp).navigationBarsPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, stringResource(R.string.close)) }
        }
        Spacer(Modifier.height(4.dp))
        content()
    }
}
