package com.baytna.app.data.sync

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.baytna.app.data.db.BaytnaDatabase
import com.baytna.app.data.repo.AccountSetup
import com.baytna.app.data.repo.BaytnaRepository
import com.baytna.app.data.repo.HouseholdSetup
import com.baytna.domain.crypto.HouseholdCrypto
import com.baytna.domain.model.AccountType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Three phones syncing an encrypted household: the cloud only ever holds ciphertext. */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class EncryptedSyncTest {
    private lateinit var cloud: FakeCloud
    private val dbs = mutableListOf<BaytnaDatabase>()

    private inner class Phone(val uid: String) {
        val keys = MemoryHouseholdKeys()
        val db: BaytnaDatabase = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), BaytnaDatabase::class.java)
            .allowMainThreadQueries().build().also { dbs += it }
        val repo = BaytnaRepository(db, actor = { null })
        val engine = SyncEngine(db, EncryptingBackend(cloud, keys))
    }

    @Before fun setUp() { cloud = FakeCloud() }
    @After fun tearDown() { dbs.forEach { it.close() } }

    @Test fun threeMembersShareThroughCiphertextOnly() = runTest {
        val a = Phone("alice")
        val me = a.repo.createHousehold(HouseholdSetup("Home Sweet", "Yusuf", "Mariam", listOf(AccountSetup("Cash wallet", AccountType.CASH, 1_000_00)), "en"))
        val s = a.repo.observeSnapshot().first()!!
        val hid = s.household.id
        val third = a.repo.addMember(hid, "Omar")
        val key = HouseholdCrypto.newKey()
        a.keys.put(hid, key)
        cloud.createHousehold("alice", hid, me)
        a.engine.sync("alice", hid)

        val stored = cloud.pullSince(hid, null)
        assertTrue(stored.isNotEmpty())
        assertTrue(stored.all { HouseholdCrypto.isSealed(it.payload) })
        assertFalse(stored.any { it.payload.contains("Cash wallet") || it.payload.contains("Omar") || it.payload.contains("Home Sweet") })

        // Two more members join; each gets the key from their own invite code.
        for ((uid, memberId) in listOf("bob" to s.members.first { it.displayName == "Mariam" }.id, "carol" to third)) {
            val code = InviteCodes.normalize(InviteCodes.generate())!!
            cloud.createInvite("alice", RemoteInvite(InviteCodes.hash(code), hid, memberId, Long.MAX_VALUE, false, null,
                HouseholdCrypto.wrapForInvite(key, code)))
            val p = Phone(uid)
            val wrapped = cloud.getInvite(InviteCodes.hash(code))!!.wrappedKey!!
            cloud.joinWithInvite(uid, InviteCodes.hash(code))
            assertEquals("the key leaves the cloud once used", null, cloud.getInvite(InviteCodes.hash(code))!!.wrappedKey)
            p.keys.put(hid, HouseholdCrypto.unwrapFromInvite(wrapped, code))
            p.engine.downloadHousehold(hid)
            val snap = p.repo.observeSnapshot().first()!!
            assertEquals(s.accounts.map { it.name }, snap.accounts.map { it.name })
            assertEquals(3, snap.members.size)
        }

        // A phone without the key cannot read anything.
        val stranger = Phone("bob")
        try {
            stranger.engine.downloadHousehold(hid)
            fail("expected KEY_NEEDED")
        } catch (e: CloudException) {
            assertEquals(CloudError.KEY_NEEDED, e.error)
        }
    }

    @Test fun legacyPlaintextRowsStillOpen() = runTest {
        val a = Phone("alice")
        a.repo.createHousehold(HouseholdSetup("Home", "Yusuf", "", listOf(AccountSetup("Cash", AccountType.CASH, 0)), "en"))
        val hid = a.repo.observeSnapshot().first()!!.household.id
        cloud.createHousehold("alice", hid, a.repo.observeSnapshot().first()!!.members.first().id)
        SyncEngine(a.db, cloud).sync("alice", hid) // an older app version, before encryption
        assertFalse(cloud.pullSince(hid, null).any { HouseholdCrypto.isSealed(it.payload) })
        val b = Phone("alice")
        b.engine.downloadHousehold(hid)
        assertEquals("Cash", b.repo.observeSnapshot().first()!!.accounts.single().name)
    }
}
