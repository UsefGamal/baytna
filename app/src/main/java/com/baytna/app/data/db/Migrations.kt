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

val ALL_MIGRATIONS = arrayOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
