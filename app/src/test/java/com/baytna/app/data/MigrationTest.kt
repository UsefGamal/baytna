package com.baytna.app.data

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.baytna.app.data.db.ALL_MIGRATIONS
import com.baytna.app.data.db.BaytnaDatabase
import com.baytna.app.data.repo.AccountSetup
import com.baytna.app.data.repo.BaytnaRepository
import com.baytna.app.data.repo.HouseholdSetup
import com.baytna.domain.model.AccountType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Upgrading from schema 1 keeps existing data and produces exactly the tables Room expects (Room validates every
 * table after a migration and throws on any mismatch). The version 1 file is made by dropping the Phase 4 tables.
 */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class MigrationTest {
    @Test fun upgradeFromVersion1KeepsDataAndAddsPlanningTables() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "migration-test.db"
        context.deleteDatabase(name)

        val v2 = Room.databaseBuilder(context, BaytnaDatabase::class.java, name).allowMainThreadQueries().build()
        BaytnaRepository(v2).createHousehold(HouseholdSetup("Home", "Yusuf", "Mariam", listOf(AccountSetup("Cash", AccountType.CASH, 1_00)), "en"))
        v2.openHelper.writableDatabase.apply {
            execSQL("DELETE FROM sync_outbox WHERE entityType = 'activity'")
            listOf("portfolio_history", "price_history", "asset_prices", "holdings", "receipts", "exchange_rates", "capture_drafts", "gameyas", "debt_payments", "debts", "activity_logs", "recurring_rules", "goal_contributions", "savings_goals").forEach { execSQL("DROP TABLE `$it`") }
            // Schemas 5, 14 and 15 added columns to households: rebuild the table without them.
            execSQL("PRAGMA foreign_keys=OFF")
            // Schema 16 added the account to budget_allocations.
            execSQL("DROP TABLE `budget_allocations`")
            execSQL("CREATE TABLE `budget_allocations` (`id` TEXT NOT NULL, `budgetId` TEXT NOT NULL, `categoryId` TEXT, `allocationType` TEXT NOT NULL, " +
                "`allocatedMinor` INTEGER NOT NULL, `rolloverMinor` INTEGER NOT NULL, `label` TEXT, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, " +
                "`version` INTEGER NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`budgetId`) REFERENCES `budgets`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE , " +
                "FOREIGN KEY(`categoryId`) REFERENCES `categories`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION )")
            execSQL("CREATE INDEX `index_budget_allocations_budgetId` ON `budget_allocations` (`budgetId`)")
            execSQL("CREATE INDEX `index_budget_allocations_categoryId` ON `budget_allocations` (`categoryId`)")
            execSQL("CREATE TABLE `households_old` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `currency` TEXT NOT NULL, " +
                "`locale` TEXT NOT NULL, `timezone` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, " +
                "`version` INTEGER NOT NULL, PRIMARY KEY(`id`))")
            execSQL("INSERT INTO `households_old` SELECT id, name, currency, locale, timezone, createdAt, updatedAt, version FROM `households`")
            execSQL("DROP TABLE `households`")
            execSQL("ALTER TABLE `households_old` RENAME TO `households`")
            version = 1
        }
        v2.close()

        val upgraded = Room.databaseBuilder(context, BaytnaDatabase::class.java, name)
            .addMigrations(*ALL_MIGRATIONS).allowMainThreadQueries().build()
        val repo = BaytnaRepository(upgraded)
        val snapshot = repo.observeSnapshot().first()!!
        assertEquals("Home", snapshot.household.name)
        assertEquals(1, snapshot.household.monthStartDay)
        assertEquals(null, snapshot.household.monthStartDates)
        assertEquals(false, snapshot.household.savingsPlan.isSet)
        assertEquals(2, snapshot.members.size)
        repo.saveGoal(snapshot.household.id, null, null, "Trip", 1_000_00, null, null)
        assertEquals(1, repo.observeGoals(snapshot.household.id).first().size)
        assertEquals(16, upgraded.openHelper.readableDatabase.version)
        upgraded.close()
        context.deleteDatabase(name)
    }
}
