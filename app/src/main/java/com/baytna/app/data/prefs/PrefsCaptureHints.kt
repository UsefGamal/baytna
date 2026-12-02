package com.baytna.app.data.prefs

import android.content.Context
import com.baytna.app.data.repo.CaptureHints

/** [CaptureHints] in this phone's private preferences. Never synced or backed up. */
class PrefsCaptureHints(context: Context) : CaptureHints {
    private val prefs = context.getSharedPreferences("capture_hints", Context.MODE_PRIVATE)

    private fun accountKey(source: String, last4: String?) = "acct:$source:${last4.orEmpty()}"
    private fun categoryKey(counterparty: String) = "cat:${counterparty.trim().lowercase()}"

    override fun account(source: String, last4: String?): String? =
        prefs.getString(accountKey(source, last4), null) ?: prefs.getString(accountKey(source, null), null)

    override fun category(counterparty: String?): String? =
        counterparty?.takeIf { it.isNotBlank() }?.let { prefs.getString(categoryKey(it), null) }

    override fun remember(source: String, last4: String?, accountId: String, counterparty: String?, categoryId: String?) {
        prefs.edit().apply {
            putString(accountKey(source, last4), accountId)
            putString(accountKey(source, null), accountId)
            if (!counterparty.isNullOrBlank() && categoryId != null) putString(categoryKey(counterparty), categoryId)
        }.apply()
    }
}
