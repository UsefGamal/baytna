package com.baytna.app.data.prices

import com.baytna.domain.invest.EgxSymbols
import com.baytna.domain.invest.PriceMath
import com.baytna.domain.invest.StockPricing
import com.baytna.domain.money.CurrencyCode
import com.baytna.domain.time.CAIRO
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.math.BigDecimal
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant

/**
 * One fetched price: [rateMinor] EGP piastres for one unit of [currency]. For EGX keys ("EGX:COMI", see [EgxSymbols])
 * it is EGP per share × 1,000,000 instead (index points × 1,000,000 for the EGX30), like a holding's price.
 */
data class Quote(val currency: String, val rateMinor: Long, val source: String, val estimate: Boolean = false)

data class FetchResult(val quotes: Map<String, Quote>, val failed: List<String>)

fun interface PriceFetcher {
    suspend fun fetch(): FetchResult
}

object PriceDays {
    /** The Cairo calendar day of [ms], as yyyy-MM-dd. */
    fun of(ms: Long): String = Instant.ofEpochMilli(ms).atZone(CAIRO).toLocalDate().toString()
}

/** Source names, stored with each price and shown on the prices screen. */
object PriceSources {
    const val CURRENCY_API = "currency-api"
    const val FRANKFURTER_CBE = "frankfurter-cbe"
    const val GOLDPRICE_DEV = "goldprice.dev"
    const val XAUS = "xaus.com"
    const val YAHOO = "Yahoo Finance"

    val FX = listOf(CurrencyCode.USD, CurrencyCode.EUR, CurrencyCode.SAR).map { it.name }
    val GOLD = listOf(CurrencyCode.GOLD24, CurrencyCode.GOLD21, CurrencyCode.GOLD18).map { it.name }
    val ALL = FX + GOLD
}

/**
 * Reads each feed's JSON into prices. Every parser returns only the values it could read and checks them
 * ([PriceMath] rejects zero, negative and absurd values), so a changed or broken feed yields nothing rather than
 * a wrong number.
 */
object PriceFeeds {
    private fun decimal(v: Any?): BigDecimal? = v?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.toBigDecimalOrNull()

    /** fawazahmed0 currency-api `currencies/egp.json`: `{"date": "...", "egp": {"usd": 0.0210, ...}}` (units per pound). */
    fun currencyApi(json: String): Map<String, Long> {
        val egp = JSONObject(json).optJSONObject("egp") ?: return emptyMap()
        return PriceSources.FX.mapNotNull { code ->
            decimal(egp.opt(code.lowercase()))?.let(PriceMath::piastresFromInverse)?.let { code to it }
        }.toMap()
    }

    /** Frankfurter v2 `rates`: `[{"date": "...", "base": "EGP", "quote": "USD", "rate": 0.021}, ...]`, either direction. */
    fun frankfurter(json: String): Map<String, Long> {
        val rows = JSONArray(json)
        val out = mutableMapOf<String, Long>()
        for (i in 0 until rows.length()) {
            val r = rows.optJSONObject(i) ?: continue
            val base = r.optString("base").uppercase()
            val quote = r.optString("quote").uppercase()
            val rate = decimal(r.opt("rate")) ?: continue
            when {
                base == "EGP" && quote in PriceSources.FX -> PriceMath.piastresFromInverse(rate)?.let { out[quote] = it }
                quote == "EGP" && base in PriceSources.FX -> PriceMath.piastres(rate)?.let { out[base] = it }
            }
        }
        return out
    }

    /**
     * Yahoo Finance chart data (`v8/finance/chart/COMI.CA`): `chart.result[0].meta.regularMarketPrice`, or the last
     * close when that is missing. Returns the price × 1,000,000, or null. Stocks must be quoted in EGP.
     */
    fun yahooChart(json: String, requireEgp: Boolean = true): Long? {
        val result = JSONObject(json).optJSONObject("chart")?.optJSONArray("result")?.optJSONObject(0) ?: return null
        val meta = result.optJSONObject("meta") ?: return null
        if (requireEgp && !meta.optString("currency").equals("EGP", ignoreCase = true)) return null
        val price = decimal(meta.opt("regularMarketPrice"))?.takeIf { it.signum() > 0 }
            ?: result.optJSONObject("indicators")?.optJSONArray("quote")?.optJSONObject(0)?.optJSONArray("close")?.let { closes ->
                (closes.length() - 1 downTo 0).asSequence().mapNotNull { i -> if (closes.isNull(i)) null else decimal(closes.opt(i)) }.firstOrNull()
            }
        return price?.let(StockPricing::micro)
    }

    /** goldprice.dev `carat?currency=EGP`: `{"currency": "EGP", "price_gram_24k": "6373.71", "price_gram_21k": ...}`. */
    fun goldpriceCarat(json: String): Map<String, Long> {
        val o = JSONObject(json)
        if (!o.optString("currency").equals("EGP", ignoreCase = true)) return emptyMap()
        return listOf(24, 21, 18).mapNotNull { k ->
            val code = PriceMath.goldCode(k) ?: return@mapNotNull null
            decimal(o.opt("price_gram_${k}k"))?.let(PriceMath::piastres)?.let { code to it }
        }.toMap()
    }

    /**
     * xaus.com `spot?unit=gram&currency=EGP`: `xau.price` is EGP per gram of pure gold when `xau.currency` is EGP.
     * Otherwise `per_gram_usd` is converted with [usdRateMinor]. 21K and 18K are worked out from 24K.
     */
    fun xausSpot(json: String, usdRateMinor: Long?): Map<String, Long> {
        val o = JSONObject(json)
        val xau = o.optJSONObject("xau")
        val inEgp = xau?.takeIf { it.optString("currency").equals("EGP", true) && it.optString("unit").equals("gram", true) }
            ?.let { decimal(it.opt("price")) }?.let(PriceMath::piastres)
        val fromUsd = if (usdRateMinor != null && usdRateMinor > 0) {
            decimal(o.opt("per_gram_usd"))?.multiply(BigDecimal.valueOf(usdRateMinor))?.movePointLeft(2)?.let(PriceMath::piastres)
        } else null
        val p24 = inEgp ?: fromUsd ?: return emptyMap()
        return listOf(24, 21, 18).mapNotNull { k -> PriceMath.goldCode(k)?.let { it to PriceMath.karatFrom24(p24, k) } }.toMap()
    }
}

/**
 * Fetches today's prices over HTTPS. Requests carry no household data. Dollar, euro and riyal: currency-api (two
 * mirrors), then Frankfurter's Central Bank of Egypt rates for anything still missing. Gold per gram: goldprice.dev,
 * then xaus.com. Gold is the world price in EGP, so it is marked as an estimate (shops add workmanship).
 */
class HttpPriceFetcher(private val goldpriceKey: String) : PriceFetcher {
    override suspend fun fetch(): FetchResult = withContext(Dispatchers.IO) {
        val quotes = mutableMapOf<String, Quote>()
        val failed = mutableListOf<String>()

        fun take(source: String, estimate: Boolean, values: Map<String, Long>) {
            values.forEach { (c, v) -> if (c !in quotes) quotes[c] = Quote(c, v, source, estimate) }
        }

        val fx = CURRENCY_API_URLS.firstNotNullOfOrNull { url -> read(url)?.let { runCatching { PriceFeeds.currencyApi(it) }.getOrNull() }?.takeIf { it.isNotEmpty() } }
        if (fx == null) failed += PriceSources.CURRENCY_API else take(PriceSources.CURRENCY_API, false, fx)
        if (PriceSources.FX.any { it !in quotes }) {
            val cbe = read(FRANKFURTER_URL)?.let { runCatching { PriceFeeds.frankfurter(it) }.getOrNull() }.orEmpty()
            if (cbe.isEmpty()) failed += PriceSources.FRANKFURTER_CBE else take(PriceSources.FRANKFURTER_CBE, false, cbe)
        }

        val headers = if (goldpriceKey.isBlank()) emptyMap() else mapOf("X-API-Key" to goldpriceKey)
        val gold = read(GOLDPRICE_URL, headers)?.let { runCatching { PriceFeeds.goldpriceCarat(it) }.getOrNull() }.orEmpty()
        if (gold.isEmpty()) failed += PriceSources.GOLDPRICE_DEV else take(PriceSources.GOLDPRICE_DEV, true, gold)
        if (PriceSources.GOLD.any { it !in quotes }) {
            val spot = read(XAUS_URL)?.let { runCatching { PriceFeeds.xausSpot(it, quotes[CurrencyCode.USD.name]?.rateMinor) }.getOrNull() }.orEmpty()
            if (spot.isEmpty()) failed += PriceSources.XAUS else take(PriceSources.XAUS, true, spot)
        }
        FetchResult(quotes, failed)
    }

    private fun read(url: String, headers: Map<String, String> = emptyMap()) = HttpGet.read(url, headers)

    companion object {
        val CURRENCY_API_URLS = listOf(
            "https://cdn.jsdelivr.net/npm/@fawazahmed0/currency-api@latest/v1/currencies/egp.min.json",
            "https://latest.currency-api.pages.dev/v1/currencies/egp.min.json",
        )
        const val FRANKFURTER_URL = "https://api.frankfurter.dev/v2/rates?base=EGP&quotes=USD,EUR,SAR&providers=cbe"
        const val GOLDPRICE_URL = "https://api.goldprice.dev/v1/carat?currency=EGP"
        const val XAUS_URL = "https://xaus.com/api/v1/spot?unit=gram&currency=EGP&compact=1"
    }
}

/** Small HTTPS GETs for the price feeds. */
internal object HttpGet {
    private const val MAX_BYTES = 512 * 1024

    /** The body of a 200 response, or null on any error. HTTPS only, small bodies only, short timeouts. */
    fun read(url: String, headers: Map<String, String> = emptyMap()): String? {
        if (!url.startsWith("https://")) return null
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 15_000
                instanceFollowRedirects = true
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "Baytna-Android")
                headers.forEach { (k, v) -> setRequestProperty(k, v) }
            }
            if (conn.responseCode != 200) return null
            conn.inputStream.use { input ->
                val bytes = input.readNBytesCompat(MAX_BYTES)
                if (bytes == null) null else String(bytes, Charsets.UTF_8)
            }
        } catch (e: IOException) {
            null
        } catch (e: RuntimeException) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    /** Reads at most [limit] bytes; null when the body is larger (no feed we use comes close). */
    private fun java.io.InputStream.readNBytesCompat(limit: Int): ByteArray? {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8192)
        while (true) {
            val n = read(buf)
            if (n < 0) break
            out.write(buf, 0, n)
            if (out.size() > limit) return null
        }
        return out.toByteArray()
    }
}

/** Fetches share prices for EGX tickers; [FetchResult.quotes] are keyed by [EgxSymbols.key], priced × 1,000,000. */
fun interface StockFetcher {
    suspend fun fetch(symbols: List<String>): FetchResult
}

/**
 * Daily EGX prices from Yahoo Finance's chart data (unofficial and unkeyed, so it can stop working; typed and screenshot
 * prices remain the fallback). One request per ticker, plus the EGX30 index. Requests carry only the ticker.
 */
class YahooStockFetcher : StockFetcher {
    override suspend fun fetch(symbols: List<String>): FetchResult = withContext(Dispatchers.IO) {
        val quotes = mutableMapOf<String, Quote>()
        for (symbol in symbols.distinct().take(MAX_SYMBOLS)) {
            val y = java.net.URLEncoder.encode(EgxSymbols.yahoo(symbol), "UTF-8")
            val price = HOSTS.firstNotNullOfOrNull { host ->
                HttpGet.read("https://$host/v8/finance/chart/$y?range=5d&interval=1d", BROWSER)
                    ?.let { runCatching { PriceFeeds.yahooChart(it, requireEgp = symbol != EgxSymbols.EGX30) }.getOrNull() }
            } ?: continue
            val key = EgxSymbols.key(symbol)
            quotes[key] = Quote(key, price, PriceSources.YAHOO)
        }
        FetchResult(quotes, if (quotes.isEmpty() && symbols.isNotEmpty()) listOf(PriceSources.YAHOO) else emptyList())
    }

    private companion object {
        val HOSTS = listOf("query1.finance.yahoo.com", "query2.finance.yahoo.com")
        // Yahoo turns away requests that do not look like a browser.
        val BROWSER = mapOf("User-Agent" to "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Mobile Safari/537.36")
        const val MAX_SYMBOLS = 40
    }
}
