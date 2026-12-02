package com.baytna.app.data.repo

import androidx.room.withTransaction
import com.baytna.app.data.db.BaytnaDatabase
import com.baytna.app.data.db.DebtEntity
import com.baytna.app.data.db.DebtPaymentEntity
import com.baytna.app.data.db.GameyaEntity
import com.baytna.app.data.db.SyncOutboxEntity
import com.baytna.app.data.sync.Records
import com.baytna.domain.finance.ValidationError
import com.baytna.domain.money.CurrencyCode
import com.baytna.domain.money.Money
import com.baytna.domain.planning.DebtDirection
import com.baytna.domain.planning.Debts
import com.baytna.domain.planning.Frequency
import com.baytna.domain.planning.GameyaPlan
import com.baytna.domain.planning.Gameyas
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

fun GameyaEntity.plan() = GameyaPlan(LocalDate.parse(startDate), frequency, members, Money(contributionMinor), myTurn)

/**
 * Debts with people outside the household and gam'eyas. Synced like goals (soft deletes, versioned edits, activity
 * log) and, like goals, never touching account balances.
 */
class DebtRepository(private val db: BaytnaDatabase, private val repo: BaytnaRepository) {
    private val dao = db.debtDao()
    private val members = db.memberDao()

    fun observeDebts(householdId: String): Flow<List<DebtEntity>> = dao.observeDebts(householdId)
    fun observePayments(householdId: String): Flow<List<DebtPaymentEntity>> = dao.observePayments(householdId)
    fun observeGameyas(householdId: String): Flow<List<GameyaEntity>> = dao.observeGameyas(householdId)

    // ---------------------------------------------------------------- debts

    suspend fun saveDebt(
        householdId: String,
        id: String?,
        expectedVersion: Int?,
        personName: String,
        direction: DebtDirection,
        amount: Money,
        ownerUserId: String?,
        note: String,
        startDate: LocalDate,
        dueDate: LocalDate?,
    ): String = db.withTransaction {
        val errors = buildList<ValidationError> {
            if (personName.isBlank()) add(ValidationError.NAME_REQUIRED)
            if (!amount.isPositive) add(ValidationError.AMOUNT_NOT_POSITIVE)
            if (ownerUserId != null && members.get(ownerUserId)?.householdId != householdId) add(ValidationError.INVALID_REFERENCE)
        }
        if (errors.isNotEmpty()) throw ValidationException(errors)
        val t = repo.now()
        if (id == null) {
            val d = DebtEntity(repo.newId(), householdId, personName.trim(), direction, amount.minor, CurrencyCode.EGP.name,
                ownerUserId, note.trim(), startDate.toString(), dueDate?.toString(), t, t)
            dao.insertDebt(d)
            repo.enqueue(householdId, Records.DEBT, d.id, SyncOutboxEntity.OP_CREATE, Payloads.of(d), null)
            d.id
        } else {
            val d = dao.getDebt(id)?.takeIf { it.householdId == householdId && it.deletedAt == null }
                ?: throw ValidationException(listOf(ValidationError.INVALID_REFERENCE))
            repo.checkVersion(Records.DEBT, id, d.version, expectedVersion)
            val paid = dao.activePayments(id).sumOf { it.amountMinor }
            if (amount.minor < paid) throw ValidationException(listOf(ValidationError.PAYMENT_EXCEEDS_REMAINING))
            val u = d.copy(personName = personName.trim(), direction = direction, amountMinor = amount.minor, ownerUserId = ownerUserId,
                note = note.trim(), startDate = startDate.toString(), dueDate = dueDate?.toString(), updatedAt = t, version = d.version + 1)
            dao.updateDebt(u)
            repo.enqueue(householdId, Records.DEBT, id, SyncOutboxEntity.OP_UPDATE, Payloads.of(u), d.version)
            id
        }
    }

    suspend fun deleteDebt(id: String, expectedVersion: Int) = db.withTransaction {
        val d = dao.getDebt(id) ?: throw ValidationException(listOf(ValidationError.INVALID_REFERENCE))
        repo.checkVersion(Records.DEBT, id, d.version, expectedVersion)
        if (d.deletedAt != null) return@withTransaction
        val t = repo.now()
        val u = d.copy(deletedAt = t, updatedAt = t, version = d.version + 1)
        dao.updateDebt(u)
        repo.enqueue(d.householdId, Records.DEBT, id, SyncOutboxEntity.OP_DELETE, Payloads.of(u), d.version)
    }

    /** Records a repayment. It cannot be more than what is still owed. */
    suspend fun addPayment(debtId: String, amount: Money, memberId: String, note: String, occurredAt: Long): String = db.withTransaction {
        val d = dao.getDebt(debtId)?.takeIf { it.deletedAt == null } ?: throw ValidationException(listOf(ValidationError.INVALID_REFERENCE))
        if (!amount.isPositive) throw ValidationException(listOf(ValidationError.AMOUNT_NOT_POSITIVE))
        if (members.get(memberId)?.householdId != d.householdId) throw ValidationException(listOf(ValidationError.INVALID_REFERENCE))
        val paid = dao.activePayments(debtId).map { Money(it.amountMinor) }
        val remaining = Debts.status(Money(d.amountMinor), paid, null, LocalDate.now()).remaining
        if (amount.minor > remaining.minor) throw ValidationException(listOf(ValidationError.PAYMENT_EXCEEDS_REMAINING))
        val t = repo.now()
        val p = DebtPaymentEntity(repo.newId(), d.householdId, debtId, amount.minor, memberId, note.trim(), occurredAt, t, t)
        dao.insertPayment(p)
        repo.enqueue(d.householdId, Records.DEBT_PAYMENT, p.id, SyncOutboxEntity.OP_CREATE, Payloads.of(p), null)
        p.id
    }

    suspend fun deletePayment(id: String, expectedVersion: Int) = db.withTransaction {
        val p = dao.getPayment(id) ?: throw ValidationException(listOf(ValidationError.INVALID_REFERENCE))
        repo.checkVersion(Records.DEBT_PAYMENT, id, p.version, expectedVersion)
        if (p.deletedAt != null) return@withTransaction
        val t = repo.now()
        val u = p.copy(deletedAt = t, updatedAt = t, version = p.version + 1)
        dao.updatePayment(u)
        repo.enqueue(p.householdId, Records.DEBT_PAYMENT, id, SyncOutboxEntity.OP_DELETE, Payloads.of(u), p.version)
    }

    // ---------------------------------------------------------------- gam'eya

    suspend fun saveGameya(
        householdId: String,
        id: String?,
        expectedVersion: Int?,
        name: String,
        contribution: Money,
        memberCount: Int,
        myTurn: Int,
        frequency: Frequency,
        startDate: LocalDate,
        ownerUserId: String?,
        note: String,
    ): String = db.withTransaction {
        val plan = GameyaPlan(startDate, frequency, memberCount, contribution, myTurn)
        val errors = buildList<ValidationError> {
            if (name.isBlank()) add(ValidationError.NAME_REQUIRED)
            if (!contribution.isPositive) add(ValidationError.AMOUNT_NOT_POSITIVE)
            if (!Gameyas.isValid(plan) && contribution.isPositive) add(ValidationError.INVALID_GAMEYA)
            if (ownerUserId != null && members.get(ownerUserId)?.householdId != householdId) add(ValidationError.INVALID_REFERENCE)
        }
        if (errors.isNotEmpty()) throw ValidationException(errors)
        val t = repo.now()
        if (id == null) {
            val g = GameyaEntity(repo.newId(), householdId, name.trim(), contribution.minor, CurrencyCode.EGP.name, memberCount, myTurn,
                frequency, startDate.toString(), "", false, ownerUserId, note.trim(), t, t)
            dao.insertGameya(g)
            repo.enqueue(householdId, Records.GAMEYA, g.id, SyncOutboxEntity.OP_CREATE, Payloads.of(g), null)
            g.id
        } else {
            val g = dao.getGameya(id)?.takeIf { it.householdId == householdId && it.deletedAt == null }
                ?: throw ValidationException(listOf(ValidationError.INVALID_REFERENCE))
            repo.checkVersion(Records.GAMEYA, id, g.version, expectedVersion)
            val rounds = Gameyas.decodeRounds(g.paidRounds).filter { it <= memberCount }.toSet()
            val u = g.copy(name = name.trim(), contributionMinor = contribution.minor, members = memberCount, myTurn = myTurn,
                frequency = frequency, startDate = startDate.toString(), paidRounds = Gameyas.encodeRounds(rounds),
                ownerUserId = ownerUserId, note = note.trim(), updatedAt = t, version = g.version + 1)
            dao.updateGameya(u)
            repo.enqueue(householdId, Records.GAMEYA, id, SyncOutboxEntity.OP_UPDATE, Payloads.of(u), g.version)
            id
        }
    }

    /** Marks one round paid or not paid. */
    suspend fun setRoundPaid(id: String, expectedVersion: Int, round: Int, paid: Boolean) =
        updateGameya(id, expectedVersion) { g ->
            if (round !in 1..g.members) throw ValidationException(listOf(ValidationError.INVALID_GAMEYA))
            val rounds = Gameyas.decodeRounds(g.paidRounds).let { if (paid) it + round else it - round }
            g.copy(paidRounds = Gameyas.encodeRounds(rounds))
        }

    suspend fun setPayoutReceived(id: String, expectedVersion: Int, received: Boolean) =
        updateGameya(id, expectedVersion) { it.copy(payoutReceived = received) }

    suspend fun deleteGameya(id: String, expectedVersion: Int) = db.withTransaction {
        val g = dao.getGameya(id) ?: throw ValidationException(listOf(ValidationError.INVALID_REFERENCE))
        repo.checkVersion(Records.GAMEYA, id, g.version, expectedVersion)
        if (g.deletedAt != null) return@withTransaction
        val t = repo.now()
        val u = g.copy(deletedAt = t, updatedAt = t, version = g.version + 1)
        dao.updateGameya(u)
        repo.enqueue(g.householdId, Records.GAMEYA, id, SyncOutboxEntity.OP_DELETE, Payloads.of(u), g.version)
    }

    private suspend fun updateGameya(id: String, expectedVersion: Int, change: (GameyaEntity) -> GameyaEntity) = db.withTransaction {
        val g = dao.getGameya(id)?.takeIf { it.deletedAt == null } ?: throw ValidationException(listOf(ValidationError.INVALID_REFERENCE))
        repo.checkVersion(Records.GAMEYA, id, g.version, expectedVersion)
        val u = change(g).copy(updatedAt = repo.now(), version = g.version + 1)
        dao.updateGameya(u)
        repo.enqueue(g.householdId, Records.GAMEYA, id, SyncOutboxEntity.OP_UPDATE, Payloads.of(u), g.version)
    }

    // ---------------------------------------------------------------- reminders

    suspend fun activeDebts(householdId: String): List<Pair<DebtEntity, Money>> = dao.activeDebts(householdId).map { d ->
        d to Money(dao.activePayments(d.id).sumOf { it.amountMinor })
    }

    suspend fun activeGameyas(householdId: String): List<GameyaEntity> = dao.activeGameyas(householdId)
}
