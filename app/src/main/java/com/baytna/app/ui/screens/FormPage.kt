package com.baytna.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.baytna.app.R
import com.baytna.app.ui.PageBar
import com.baytna.app.ui.house.Ph

/**
 * A long form as a full page: the fields scroll and Save stays in reach at the bottom. A screen shows it in place of its
 * own content (`if (editing) { SomeForm(...); return }`), so Back closes the form and not the screen.
 */
@Composable
internal fun FormPage(title: String, canSave: Boolean, onSave: () -> Unit, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    BackHandler(onBack = onClose)
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).imePadding()) {
        PageBar(title, onClose)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            content()
            Spacer(Modifier.height(8.dp))
        }
        Button(onClick = onSave, enabled = canSave, modifier = Modifier.fillMaxWidth().padding(16.dp).heightIn(min = 52.dp)) {
            Text(stringResource(R.string.save))
        }
    }
}

/**
 * The fields most entries leave alone. Closed, it says in [summary] what they hold now, so nothing is hidden by surprise.
 * [forceOpen] keeps it open while a field inside needs fixing.
 */
@Composable
internal fun MoreDetails(summary: String, forceOpen: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    val shown = open || forceOpen
    Row(
        Modifier.fillMaxWidth()
            .clickable(role = Role.Button, onClickLabel = stringResource(if (shown) R.string.details_hide else R.string.details_show)) { open = !shown }
            .heightIn(min = 48.dp).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Ph.SlidersHorizontal, null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.more_details), style = MaterialTheme.typography.titleSmall)
            if (!shown && summary.isNotBlank()) Muted(summary)
        }
        Icon(if (shown) Ph.CaretUp else Ph.CaretDown, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (shown) Column(verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
}
