package com.baytna.app.data.db

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** Schema 2 (Phase 4, planning): savings goals and contributions, recurring rules, activity log. Adds tables only. */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        val noAction = "ON UPDATE NO ACTION ON DELETE NO ACTION"
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `savings_goals` (`id` TEXT NOT NULL, `householdId` TEXT NOT NULL, `name` TEXT NOT NULL, " +
                "`targetMinor` INTEGER NOT NULL, `currency` TEXT NOT NULL, `ownerUserId` TEXT, `targetDate` TEXT, `icon` TEXT NOT NULL, " +
                "`createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `version` INTEGER NOT NULL, `deletedAt` INTEGER, " +
                "PRIMARY KEY(`id`), FOREIGN KEY(`householdId`) REFERENCES `households`(`id`) $noAction)",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_savings_goals_householdId` ON `savings_goals` (`householdId`)")

        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `goal_contributions` (`id` TEXT NOT NULL, `householdId` TEXT NOT NULL, `goalId` TEXT NOT NULL, " +
                "`type` TEXT NOT NULL, `amountMinor` INTEGER NOT NULL, `memberId` TEXT NOT NULL, `note` TEXT NOT NULL, " +
                "`occurredAt` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `version` INTEGER NOT NULL, " +
                "`deletedAt` INTEGER, PRIMARY KEY(`id`), FOREIGN KEY(`goalId`) REFERENCES `savings_goals`(`id`) $noAction)",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_goal_contributions_goalId` ON `goal_contributions` (`goalId`)")

        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `recurring_rules` (`id` TEXT NOT NULL, `householdId` TEXT NOT NULL, `name` TEXT NOT NULL, " +
                "`type` TEXT NOT NULL, `amountMinor` INTEGER NOT NULL, `accountId` TEXT NOT NULL, `categoryId` TEXT, " +
                "`paidByUserId` TEXT NOT NULL, `ownership` TEXT NOT NULL, `personalOwnerUserId` TEXT, `frequency` TEXT NOT NULL, " +
                "`interval` INTEGER NOT NULL, `startDate` TEXT NOT NULL, `nextDueDate` TEXT NOT NULL, `isActive` INTEGER NOT NULL, " +
                "`createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `version` INTEGER NOT NULL, `deletedAt` INTEGER, " +
                "PRIMARY KEY(`id`), " +
                "FOREIGN KEY(`householdId`) REFERENCES `households`(`id`) $noAction, " +
                "FOREIGN KEY(`accountId`) REFERENCES `accounts`(`id`) $noAction, " +
                "FOREIGN KEY(`categoryId`) REFERENCES `categories`(`id`) $noAction)",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_recurring_rules_householdId` ON `recurring_rules` (`householdId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_recurring_rules_accountId` ON `recurring_rules` (`accountId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_recurring_rules_categoryId` ON `recurring_rules` (`categoryId`)")

        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `activity_logs` (`id` TEXT NOT NULL, `householdId` TEXT NOT NULL, `actorMemberId` TEXT, " +
                "`entityType` TEXT NOT NULL, `entityId` TEXT NOT NULL, `action` TEXT NOT NULL, `detail` TEXT, `amountMinor` INTEGER, " +
                "`label` TEXT, `createdAt` INTEGER NOT NULL, `version` INTEGER NOT NULL, " +
                "PRIMARY KEY(`id`), FOREIGN KEY(`householdId`) REFERENCES `households`(`id`) $noAction)",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_activity_logs_householdId_createdAt` ON `activity_logs` (`householdId`, `createdAt`)")
    }
}

/** Schema 3: recurring transfers between accounts. Adds one nullable column; existing rules stay income or expense. */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `recurring_rules` ADD COLUMN `destinationAccountId` TEXT")
    }
}

/** Schema 4: a savings goal can follow a Savings-type account. One nullable column; existing goals stay manual. */
val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `savings_goals` ADD COLUMN `linkedAccountId` TEXT")
    }
}

/** Schema 5: the budget month start day moves from a per-phone setting to the household, so it syncs. */
val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `households` ADD COLUMN `monthStartDay` INTEGER NOT NULL DEFAULT 1")
    }
}

/**
 * Schema 6 (richer transactions): split lines and tags on transactions, credit card limit and due day on accounts,
 * an end date on recurring rules for installment plans. Nullable or defaulted columns only; skips any already there.
 */
val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        fun add(table: String, column: String, definition: String) {
            val exists = db.query("PRAGMA table_info(`$table`)").use { c ->
                val nameIndex = c.getColumnIndex("name")
                generateSequence { if (c.moveToNext()) c.getString(nameIndex) else null }.any { it == column }
            }
            if (!exists) db.execSQL("ALTER TABLE `$table` ADD COLUMN `$column` $definition")
        }
        add("transactions", "splits", "TEXT NOT NULL DEFAULT ''")
        add("transactions", "tags", "TEXT NOT NULL DEFAULT ''")
        add("accounts", "creditLimitMinor", "INTEGER")
        add("accounts", "paymentDueDay", "INTEGER")
        add("recurring_rules", "endDate", "TEXT")
    }
}

/**
 * Schema 7 (Phase 3): debts with people outside the household and their repayments, gam'eyas, and local-only drafts
 * from captured bank and wallet alerts. Adds tables only.
 */
val MIGRATION_6_7 = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        val noAction = "ON UPDATE NO ACTION ON DELETE NO ACTION"
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `debts` (`id` TEXT NOT NULL, `householdId` TEXT NOT NULL, `personName` TEXT NOT NULL, " +
                "`direction` TEXT NOT NULL, `amountMinor` INTEGER NOT NULL, `currency` TEXT NOT NULL, `ownerUserId` TEXT, " +
                "`note` TEXT NOT NULL, `startDate` TEXT NOT NULL, `dueDate` TEXT, `createdAt` INTEGER NOT NULL, " +
                "`updatedAt` INTEGER NOT NULL, `version` INTEGER NOT NULL, `deletedAt` INTEGER, PRIMARY KEY(`id`), " +
                "FOREIGN KEY(`householdId`) REFERENCES `households`(`id`) $noAction)",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_debts_householdId` ON `debts` (`householdId`)")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `debt_payments` (`id` TEXT NOT NULL, `householdId` TEXT NOT NULL, `debtId` TEXT NOT NULL, " +
                "`amountMinor` INTEGER NOT NULL, `memberId` TEXT NOT NULL, `note` TEXT NOT NULL, `occurredAt` INTEGER NOT NULL, " +
                "`createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `version` INTEGER NOT NULL, `deletedAt` INTEGER, " +
                "PRIMARY KEY(`id`), FOREIGN KEY(`debtId`) REFERENCES `debts`(`id`) $noAction)",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_debt_payments_debtId` ON `debt_payments` (`debtId`)")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `gameyas` (`id` TEXT NOT NULL, `householdId` TEXT NOT NULL, `name` TEXT NOT NULL, " +
                "`contributionMinor` INTEGER NOT NULL, `currency` TEXT NOT NULL, `members` INTEGER NOT NULL, `myTurn` INTEGER NOT NULL, " +
                "`frequency` TEXT NOT NULL, `startDate` TEXT NOT NULL, `paidRounds` TEXT NOT NULL, `payoutReceived` INTEGER NOT NULL, " +
                "`ownerUserId` TEXT, `note` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, " +
                "`version` INTEGER NOT NULL, `deletedAt` INTEGER, PRIMARY KEY(`id`), " +
                "FOREIGN KEY(`householdId`) REFERENCES `households`(`id`) $noAction)",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_gameyas_householdId` ON `gameyas` (`householdId`)")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `capture_drafts` (`id` TEXT NOT NULL, `householdId` TEXT NOT NULL, `source` TEXT NOT NULL, " +
                "`channel` TEXT NOT NULL, `direction` TEXT NOT NULL, `amountMinor` INTEGER NOT NULL, `currency` TEXT NOT NULL, " +
                "`counterparty` TEXT, `last4` TEXT, `rawText` TEXT, `receivedAt` INTEGER NOT NULL, `status` TEXT NOT NULL, " +
                "`transactionId` TEXT, `createdAt` INTEGER NOT NULL, PRIMARY KEY(`id`))",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_capture_drafts_householdId_status` ON `capture_drafts` (`householdId`, `status`)")
    }
}

/**
 * Schema 8 (Phase 4): multi-currency and receipts in one step. Transactions get their EGP value at entry time and,
 * for transfers between currencies, the amount that reached the destination; household exchange rates (synced);
 * receipt photos kept on this phone only.
 */
val MIGRATION_7_8 = object : Migration(7, 8) {
    override fun migrate(db: SupportSQLiteDatabase) {
        fun add(table: String, column: String, definition: String) {
            val exists = db.query("PRAGMA table_info(`$table`)").use { c ->
                val nameIndex = c.getColumnIndex("name")
                generateSequence { if (c.moveToNext()) c.getString(nameIndex) else null }.any { it == column }
            }
            if (!exists) db.execSQL("ALTER TABLE `$table` ADD COLUMN `$column` $definition")
        }
        add("transactions", "baseAmountMinor", "INTEGER")
        add("transactions", "destinationAmountMinor", "INTEGER")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `exchange_rates` (`id` TEXT NOT NULL, `householdId` TEXT NOT NULL, `currency` TEXT NOT NULL, " +
                "`rateMinor` INTEGER NOT NULL, `updatedBy` TEXT, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, " +
                "`version` INTEGER NOT NULL, PRIMARY KEY(`id`), " +
                "FOREIGN KEY(`householdId`) REFERENCES `households`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION)",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_exchange_rates_householdId` ON `exchange_rates` (`householdId`)")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `receipts` (`id` TEXT NOT NULL, `transactionId` TEXT NOT NULL, `fileName` TEXT NOT NULL, " +
                "`createdAt` INTEGER NOT NULL, PRIMARY KEY(`id`))",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_receipts_transactionId` ON `receipts` (`transactionId`)")
    }
}

/** Schema 9: credit card statement day and minimum payment rule. */
val MIGRATION_8_9 = object : Migration(8, 9) {
    override fun migrate(db: SupportSQLiteDatabase) {
        fun add(column: String, definition: String) {
            val exists = db.query("PRAGMA table_info(`accounts`)").use { c ->
                val nameIndex = c.getColumnIndex("name")
                generateSequence { if (c.moveToNext()) c.getString(nameIndex) else null }.any { it == column }
            }
            if (!exists) db.execSQL("ALTER TABLE `accounts` ADD COLUMN `$column` $definition")
        }
        add("statementDay", "INTEGER")
        add("minPaymentPercent", "INTEGER")
        add("minPaymentFloorMinor", "INTEGER")
    }
}

/** Schema 10: investments (certificates, funds, stocks, gold, foreign cash) kept in Savings accounts. */
val MIGRATION_9_10 = object : Migration(9, 10) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `holdings` (`id` TEXT NOT NULL, `householdId` TEXT NOT NULL, `accountId` TEXT NOT NULL, " +
                "`kind` TEXT NOT NULL, `name` TEXT NOT NULL, `currency` TEXT NOT NULL, `costMinor` INTEGER NOT NULL, " +
                "`principalMinor` INTEGER NOT NULL, `amountMinor` INTEGER NOT NULL, `unitsMicro` INTEGER NOT NULL, " +
                "`priceMicro` INTEGER, `priceUpdatedAt` INTEGER, `ownerUserId` TEXT, `note` TEXT NOT NULL, `bank` TEXT, " +
                "`rateBps` INTEGER, `rateType` TEXT, `startDate` TEXT, `termMonths` INTEGER, `payoutFrequency` TEXT, " +
                "`payoutAccountId` TEXT, `recurringRuleId` TEXT, `closedAt` INTEGER, `createdAt` INTEGER NOT NULL, " +
                "`updatedAt` INTEGER NOT NULL, `version` INTEGER NOT NULL, `deletedAt` INTEGER, PRIMARY KEY(`id`), " +
                "FOREIGN KEY(`householdId`) REFERENCES `households`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION)",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_holdings_householdId` ON `holdings` (`householdId`)")
    }
}

/** Schema 11: automatic prices (synced), each phone's daily price history, and "use automatic price" on typed rates. */
val MIGRATION_10_11 = object : Migration(10, 11) {
    override fun migrate(db: SupportSQLiteDatabase) {
        val hasUseAuto = db.query("PRAGMA table_info(`exchange_rates`)").use { c ->
            val nameIndex = c.getColumnIndex("name")
            generateSequence { if (c.moveToNext()) c.getString(nameIndex) else null }.any { it == "useAuto" }
        }
        if (!hasUseAuto) db.execSQL("ALTER TABLE `exchange_rates` ADD COLUMN `useAuto` INTEGER NOT NULL DEFAULT 0")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `asset_prices` (`id` TEXT NOT NULL, `householdId` TEXT NOT NULL, `currency` TEXT NOT NULL, " +
                "`rateMinor` INTEGER NOT NULL, `source` TEXT NOT NULL, `estimate` INTEGER NOT NULL, `fetchedAt` INTEGER NOT NULL, " +
                "`heldRateMinor` INTEGER, `heldSource` TEXT, `updatedBy` TEXT, `createdAt` INTEGER NOT NULL, " +
                "`updatedAt` INTEGER NOT NULL, `version` INTEGER NOT NULL, PRIMARY KEY(`id`), " +
                "FOREIGN KEY(`householdId`) REFERENCES `households`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION)",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_asset_prices_householdId` ON `asset_prices` (`householdId`)")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `price_history` (`currency` TEXT NOT NULL, `day` TEXT NOT NULL, " +
                "`rateMinor` INTEGER NOT NULL, PRIMARY KEY(`currency`, `day`))",
        )
    }
}

/**
 * Schema 12 (investments phase 3): a stock's EGX ticker on holdings, and investment details on the local-only capture
 * drafts (certificate payouts and broker fills). Adds columns only.
 */
val MIGRATION_11_12 = object : Migration(11, 12) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `holdings` ADD COLUMN `symbol` TEXT")
        db.execSQL("ALTER TABLE `capture_drafts` ADD COLUMN `kind` TEXT NOT NULL DEFAULT 'TRANSACTION'")
        db.execSQL("ALTER TABLE `capture_drafts` ADD COLUMN `holdingId` TEXT")
        db.execSQL("ALTER TABLE `capture_drafts` ADD COLUMN `unitsMicro` INTEGER")
        db.execSQL("ALTER TABLE `capture_drafts` ADD COLUMN `priceMicro` INTEGER")
        db.execSQL("ALTER TABLE `capture_drafts` ADD COLUMN `symbol` TEXT")
    }
}

/** Schema 13: each phone's daily portfolio value and cost (local-only), for the net-worth waterfall. */
val MIGRATION_12_13 = object : Migration(12, 13) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `portfolio_history` (`householdId` TEXT NOT NULL, `day` TEXT NOT NULL, " +
                "`valueMinor` INTEGER NOT NULL, `costMinor` INTEGER NOT NULL, PRIMARY KEY(`householdId`, `day`))",
        )
    }
}

/** Schema 14: budget months with a start date of their own. */
val MIGRATION_13_14 = object : Migration(13, 14) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `households` ADD COLUMN `monthStartDates` TEXT")
    }
}

/** Schema 15: the household's monthly savings plan (amount, percentage to invest and target mix); it syncs. */
val MIGRATION_14_15 = object : Migration(14, 15) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `households` ADD COLUMN `monthlySavingsMinor` INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE `households` ADD COLUMN `investPercent` INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE `households` ADD COLUMN `investMix` TEXT")
    }
}

/** Schema 16: a category limit can be for one account. */
val MIGRATION_15_16 = object : Migration(15, 16) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `budget_allocations` ADD COLUMN `accountId` TEXT")
    }
}

val ALL_MIGRATIONS = arrayOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16)
