package com.baytna.app.data

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.baytna.app.data.db.BaytnaDatabase
import com.baytna.app.data.prices.FetchResult
import com.baytna.app.data.prices.PriceFeeds
import com.baytna.app.data.prices.Quote
import com.baytna.app.data.repo.AccountSetup
import com.baytna.app.data.repo.BaytnaRepository
import com.baytna.app.data.repo.HouseholdSetup
import com.baytna.app.data.repo.Payloads
import com.baytna.app.data.repo.PriceRepository
import com.baytna.app.data.repo.RefreshOutcome
import com.baytna.app.data.sync.Records
import com.baytna.domain.invest.PriceSource
import com.baytna.domain.model.AccountType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class PriceRepositoryTest {
    private lateinit var db: BaytnaDatabase
    private lateinit var repo: BaytnaRepository
    private var clock = 1_800_000_000_000L
    private var quotes = mapOf<String, Quote>()
    private var fetches = 0
    private lateinit var prices: PriceRepository

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), BaytnaDatabase::class.java)
            .allowMainThreadQueries().build()
        repo = BaytnaRepository(db, now = { clock })
        prices = PriceRepository(db, repo) { fetches++; FetchResult(quotes, emptyList()) }
    }

    @After fun tearDown() = db.close()

    private fun q(c: String, v: Long, s: String = "currency-api") = c to Quote(c, v, s)

    private suspend fun household(): String {
        repo.createHousehold(HouseholdSetup("Home", "Yusuf", "Mariam", listOf(AccountSetup("Bank", AccountType.BANK, 1_000_00)), "en"))
        return repo.observeSnapshot().first()!!.household.id
    }

    @Test fun storesSyncsAndSkipsWhileFresh() = runTest {
        household()
        quotes = mapOf(q("USD", 47_60), q("EUR", 51_20), q("SAR", 12_69), q("GOLD24", 6_373_71, "goldprice.dev"),
            q("GOLD21", 5_577_00, "goldprice.dev"), q("GOLD18", 4_780_28, "goldprice.dev"))
        assertEquals(RefreshOutcome.UPDATED, prices.refresh(force = false).outcome)
        val snapshot = repo.observeSnapshot().first()!!
        assertEquals(47_60L, snapshot.rates.rate("USD"))
        assertEquals(5_577_00L, snapshot.rates.rate("GOLD21"))
        val ops = db.outboxDao().getAll().filter { it.entityType == Records.PRICE }
        assertEquals(6, ops.size)
        val row = db.currencyDao().getAssetPrice("USD")!!
        assertEquals(row, Records.assetPrice(JSONObject(Payloads.of(row))))

        // Under 20 hours later nothing is fetched; a forced fetch always runs.
        clock += 19L * 60 * 60 * 1000
        assertEquals(RefreshOutcome.FRESH, prices.refresh(force = false).outcome)
        assertEquals(1, fetches)
        prices.refresh(force = true)
        assertEquals(2, fetches)
    }

    @Test fun typedPriceWinsUntilUseAutomatic() = runTest {
        val h = household()
        repo.setExchangeRate(h, "USD", 50_00)
        quotes = mapOf(q("USD", 47_60))
        prices.refresh(force = true)
        var snapshot = repo.observeSnapshot().first()!!
        assertEquals(50_00L, snapshot.rates.rate("USD"))
        assertEquals(PriceSource.MANUAL, snapshot.prices.first { it.currency == "USD" }.source)

        repo.useAutomaticPrice("USD")
        snapshot = repo.observeSnapshot().first()!!
        assertEquals(47_60L, snapshot.rates.rate("USD"))
        val rate = db.currencyDao().getRate("USD")!!
        assertTrue(rate.useAuto)
        assertEquals(rate, Records.rate(JSONObject(Payloads.of(rate))))

        // Typing again puts the typed price back in charge.
        repo.setExchangeRate(h, "USD", 50_00)
        assertEquals(50_00L, repo.observeSnapshot().first()!!.rates.rate("USD"))
    }

    @Test fun bigMovesWaitForConfirmation() = runTest {
        household()
        quotes = mapOf(q("USD", 47_60))
        prices.refresh(force = true)
        quotes = mapOf(q("USD", 70_00))
        val r = prices.refresh(force = true)
        assertEquals(1, r.held)
        var row = db.currencyDao().getAssetPrice("USD")!!
        assertEquals(47_60L, row.rateMinor)
        assertEquals(70_00L, row.heldRateMinor)
        assertEquals(47_60L, repo.observeSnapshot().first()!!.rates.rate("USD"))

        prices.acceptHeld("USD")
        row = db.currencyDao().getAssetPrice("USD")!!
        assertEquals(70_00L, row.rateMinor)
        assertNull(row.heldRateMinor)
    }

    @Test fun nothingFetchedKeepsTheOldPrices() = runTest {
        household()
        quotes = emptyMap()
        assertEquals(RefreshOutcome.FAILED, prices.refresh(force = true).outcome)
        assertTrue(db.currencyDao().assetPriceList(repo.observeSnapshot().first()!!.household.id).isEmpty())
    }

    @Test fun parsesEachFeed() {
        val fx = PriceFeeds.currencyApi("""{"date":"2026-12-20","egp":{"usd":0.021,"eur":0.0195,"sar":0.0787,"gbp":0.016}}""")
        assertEquals(mapOf("USD" to 47_62L, "EUR" to 51_28L, "SAR" to 12_71L), fx)
        assertEquals(emptyMap<String, Long>(), PriceFeeds.currencyApi("""{"date":"x"}"""))

        val cbe = PriceFeeds.frankfurter(
            """[{"date":"2026-12-20","base":"EGP","quote":"USD","rate":0.021},{"date":"2026-12-20","base":"USD","quote":"EGP","rate":47.5},{"date":"2026-12-20","base":"EGP","quote":"SAR","rate":0}]""",
        )
        // The last row in either direction wins; a zero rate is ignored.
        assertEquals(mapOf("USD" to 47_50L), cbe)

        val gold = PriceFeeds.goldpriceCarat(
            """{"currency":"EGP","timestamp":"2026-12-20T10:00:00Z","price_gram_24k":"6373.71","price_gram_22k":"5842.57","price_gram_21k":"5577.00","price_gram_18k":"4780.28","delayed_minutes":15}""",
        )
        assertEquals(mapOf("GOLD24" to 6_373_71L, "GOLD21" to 5_577_00L, "GOLD18" to 4_780_28L), gold)
        assertEquals(emptyMap<String, Long>(), PriceFeeds.goldpriceCarat("""{"currency":"USD","price_gram_24k":"130.1"}"""))

        val spot = PriceFeeds.xausSpot("""{"xau":{"price":6400.0,"currency":"EGP","unit":"gram"},"per_gram_usd":134.4}""", null)
        assertEquals(mapOf("GOLD24" to 6_400_00L, "GOLD21" to 5_600_00L, "GOLD18" to 4_800_00L), spot)
        val viaUsd = PriceFeeds.xausSpot("""{"xau":{"price":4180.0,"currency":"USD","unit":"troy_oz"},"per_gram_usd":134.4}""", 47_60)
        assertEquals(6_397_44L, viaUsd["GOLD24"])
        assertEquals(emptyMap<String, Long>(), PriceFeeds.xausSpot("""{"xau":{"price":4180.0,"currency":"USD","unit":"troy_oz"}}""", null))
    }

    @Test fun fetchesSharePricesOnlyForHeldTickers() = runTest {
        household()
        quotes = mapOf(q("USD", 47_60), q("EUR", 51_20), q("SAR", 12_69), q("GOLD24", 6_373_71, "goldprice.dev"),
            q("GOLD21", 5_577_00, "goldprice.dev"), q("GOLD18", 4_780_28, "goldprice.dev"))
        var asked = emptyList<String>()
        var held = listOf<String>()
        val withStocks = PriceRepository(
            db, repo,
            stocks = com.baytna.app.data.prices.StockFetcher { symbols ->
                asked = symbols
                FetchResult(symbols.associate { s -> "EGX:$s".let { it to Quote(it, 82_500_000, "Yahoo Finance") } }, emptyList())
            },
            tickers = { held },
        ) { fetches++; FetchResult(quotes, emptyList()) }

        withStocks.refresh(force = false)
        assertEquals(emptyList<String>(), asked) // no stocks, no share requests
        assertEquals(1, fetches)

        // A new ticker is fetched straight away, without fetching the fresh currency prices again.
        held = listOf("COMI")
        assertEquals(RefreshOutcome.UPDATED, withStocks.refresh(force = false).outcome)
        assertEquals(listOf("COMI", "^CASE30"), asked)
        assertEquals(1, fetches)
        assertEquals(82_500_000L, db.currencyDao().getAssetPrice("EGX:COMI")!!.rateMinor)
        // Share prices never appear among exchange rates.
        assertNull(repo.observeSnapshot().first()!!.prices.firstOrNull { it.currency.startsWith("EGX:") })
        assertEquals(RefreshOutcome.FRESH, withStocks.refresh(force = false).outcome)
    }
}
