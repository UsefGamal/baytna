package com.baytna.domain

import com.baytna.domain.crypto.HouseholdCrypto
import com.baytna.domain.crypto.HouseholdCrypto.KeyException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class HouseholdCryptoTest {
    private val key = HouseholdCrypto.newKey()
    private val ctx = HouseholdCrypto.rowContext("h1", "transaction", "t1")

    @Test fun sealAndOpenRoundTrip() {
        val json = """{"id":"t1","note":"Groceries – خضار","amount":12345}"""
        val sealed = HouseholdCrypto.seal(key, json, ctx)
        assertTrue(HouseholdCrypto.isSealed(sealed))
        assertFalse(sealed.contains("Groceries"))
        assertEquals(json, HouseholdCrypto.open(key, sealed, ctx))
        assertNotEquals("a fresh IV every time", sealed, HouseholdCrypto.seal(key, json, ctx))
    }

    @Test fun wrongKeyOrContextOrTamperFails() {
        val sealed = HouseholdCrypto.seal(key, "{}", ctx)
        assertThrows(KeyException::class.java) { HouseholdCrypto.open(HouseholdCrypto.newKey(), sealed, ctx) }
        assertThrows(KeyException::class.java) { HouseholdCrypto.open(key, sealed, HouseholdCrypto.rowContext("h1", "transaction", "t2")) }
        val flipped = sealed.dropLast(3) + (if (sealed[sealed.length - 3] == 'A') "B" else "A") + sealed.takeLast(2)
        assertThrows(KeyException::class.java) { HouseholdCrypto.open(key, flipped, ctx) }
        assertThrows(KeyException::class.java) { HouseholdCrypto.open(key, "{}", ctx) }
    }

    @Test fun keyCheckAcceptsOnlyTheRightKey() {
        val check = HouseholdCrypto.keyCheck(key, "h1")
        assertTrue(HouseholdCrypto.verifyKeyCheck(key, "h1", check))
        assertFalse(HouseholdCrypto.verifyKeyCheck(HouseholdCrypto.newKey(), "h1", check))
        assertFalse(HouseholdCrypto.verifyKeyCheck(key, "h2", check))
    }

    @Test fun inviteWrapNeedsTheCode() {
        val code = "ABCD1234EFGH5678JKMN"
        val wrapped = HouseholdCrypto.wrapForInvite(key, code)
        assertArrayEquals(key, HouseholdCrypto.unwrapFromInvite(wrapped, code))
        assertThrows(KeyException::class.java) { HouseholdCrypto.unwrapFromInvite(wrapped, "ABCD1234EFGH5678JKMP") }
    }

    @Test fun recoveryKeyRoundTripsAndForgivesTyping() {
        repeat(50) {
            val k = HouseholdCrypto.newKey()
            val r = HouseholdCrypto.toRecoveryKey(k)
            assertEquals(HouseholdCrypto.RECOVERY_LENGTH, r.length)
            assertArrayEquals(k, HouseholdCrypto.fromRecoveryKey(r))
            assertArrayEquals(k, HouseholdCrypto.fromRecoveryKey(HouseholdCrypto.formatRecoveryKey(r).lowercase()))
        }
        val zero = ByteArray(HouseholdCrypto.KEY_BYTES)
        assertArrayEquals(zero, HouseholdCrypto.fromRecoveryKey(HouseholdCrypto.toRecoveryKey(zero)))
        assertNull(HouseholdCrypto.fromRecoveryKey("short"))
        assertNull("more than 128 bits", HouseholdCrypto.fromRecoveryKey("Z".repeat(26)))
        assertNull("U is not in the alphabet", HouseholdCrypto.fromRecoveryKey("U".repeat(26)))
    }
}
