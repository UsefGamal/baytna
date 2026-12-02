package com.baytna.app.data.sync

import com.baytna.app.data.db.SyncOutboxEntity
import com.baytna.domain.crypto.HouseholdCrypto

/** Where this phone keeps each household's encryption key. */
interface HouseholdKeys {
    fun get(householdId: String): ByteArray?
    fun put(householdId: String, key: ByteArray)
    fun remove(householdId: String)

    /** Whether this phone has finished re-uploading the household's older, unencrypted rows. */
    fun isMigrated(householdId: String): Boolean
    fun setMigrated(householdId: String)
}

/**
 * Seals every row payload on its way to the cloud and opens it on the way back, so the sync engine only ever sees
 * plain JSON and the cloud only ever stores ciphertext. Rows written before encryption was turned on are passed
 * through as they are until they are re-uploaded.
 */
class EncryptingBackend(private val inner: CloudBackend, private val keys: HouseholdKeys) : CloudBackend by inner {

    override suspend fun push(uid: String, op: SyncOutboxEntity, payload: String): PushResult {
        val key = keys.get(op.householdId) ?: throw CloudException(CloudError.KEY_NEEDED)
        val sealed = HouseholdCrypto.seal(key, payload, HouseholdCrypto.rowContext(op.householdId, op.entityType, op.entityId))
        return inner.push(uid, op, sealed)
    }

    override suspend fun pullSince(householdId: String, afterMs: Long?): List<RemoteRecord> =
        inner.pullSince(householdId, afterMs).map(::open)

    override suspend fun fetch(householdId: String, type: String, id: String): RemoteRecord? =
        inner.fetch(householdId, type, id)?.let(::open)

    private fun open(r: RemoteRecord): RemoteRecord {
        if (!HouseholdCrypto.isSealed(r.payload)) return r
        val key = keys.get(r.householdId) ?: throw CloudException(CloudError.KEY_NEEDED)
        val plain = try {
            HouseholdCrypto.open(key, r.payload, HouseholdCrypto.rowContext(r.householdId, r.type, r.id))
        } catch (e: HouseholdCrypto.KeyException) {
            throw CloudException(CloudError.WRONG_KEY, e)
        }
        return r.copy(payload = plain)
    }
}

/** In-memory keys, for tests. */
class MemoryHouseholdKeys : HouseholdKeys {
    private val keys = mutableMapOf<String, ByteArray>()
    private val migrated = mutableSetOf<String>()
    override fun get(householdId: String) = keys[householdId]
    override fun put(householdId: String, key: ByteArray) { keys[householdId] = key }
    override fun remove(householdId: String) { keys.remove(householdId); migrated.remove(householdId) }
    override fun isMigrated(householdId: String) = householdId in migrated
    override fun setMigrated(householdId: String) { migrated += householdId }
}
