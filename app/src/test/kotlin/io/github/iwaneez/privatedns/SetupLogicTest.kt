package io.github.iwaneez.privatedns

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SetupLogicTest {

    @Test
    fun `a plain six digit code is accepted`() {
        assertEquals(PairingCode("123456", null), PairingCode.parse("123456"))
        assertEquals(PairingCode("012345", null), PairingCode.parse("  012345\n"))
    }

    @Test
    fun `a port may follow the code`() {
        assertEquals(PairingCode("123456", 37215), PairingCode.parse("123456 37215"))
        assertEquals(PairingCode("123456", 37215), PairingCode.parse("123456:37215"))
    }

    @Test
    fun `anything else is not a code`() {
        assertNull(PairingCode.parse(null))
        assertNull(PairingCode.parse(""))
        assertNull(PairingCode.parse("12345"))
        assertNull(PairingCode.parse("1234567"))
        assertNull(PairingCode.parse("12a456"))
        assertNull(PairingCode.parse("123456 99999"))
    }

    @Test
    fun `a pasted code may be grouped`() {
        assertEquals(PairingCode("123456", null), PairingCode.parse("123 456"))
        assertEquals(PairingCode("123456", null), PairingCode.parse("123-456"))
        assertNull(PairingCode.parse("123 45"))
        assertNull(PairingCode.parse("123 4567"))
    }

    @Test
    fun `the next step skips everything that is already done`() {
        assertEquals(SetupStep.DEVELOPER_OPTIONS, nextSetupStep(false, false, true, false))
        assertEquals(SetupStep.WIRELESS_DEBUGGING, nextSetupStep(true, false, true, false))
        assertEquals(SetupStep.OPEN_PAIRING, nextSetupStep(true, true, true, false))
        assertEquals(SetupStep.ENTER_CODE, nextSetupStep(true, true, true, true))
    }

    @Test
    fun `wifi comes first only where wireless debugging still has to be switched on`() {
        assertEquals(SetupStep.CONNECT_WIFI, nextSetupStep(true, false, false, false))
        assertEquals(SetupStep.CONNECT_WIFI, nextSetupStep(true, null, false, false))
        assertEquals(SetupStep.DEVELOPER_OPTIONS, nextSetupStep(false, false, false, false))
        assertEquals(SetupStep.OPEN_PAIRING, nextSetupStep(true, true, false, false))
    }

    @Test
    fun `an unreadable wireless debugging setting asks for both it and the pairing`() {
        assertEquals(SetupStep.WIRELESS_AND_PAIRING, nextSetupStep(true, null, true, false))
    }

    @Test
    fun `an open pairing dialog proves the earlier steps`() {
        assertEquals(SetupStep.ENTER_CODE, nextSetupStep(false, null, false, true))
        assertEquals(SetupStep.ENTER_CODE, nextSetupStep(true, false, true, true))
    }

    @Test
    fun `hostnames are validated`() {
        assertTrue(PrivateDns.isValidHostname("dns.adguard-dns.com"))
        assertTrue(PrivateDns.isValidHostname("abc123.d.adguard-dns.com"))
        assertFalse(PrivateDns.isValidHostname(""))
        assertFalse(PrivateDns.isValidHostname("localhost"))
        assertFalse(PrivateDns.isValidHostname("https://dns.adguard-dns.com"))
        assertFalse(PrivateDns.isValidHostname("dns.adguard-dns.com/path"))
        assertFalse(PrivateDns.isValidHostname("-bad.example.com"))
        assertFalse(PrivateDns.isValidHostname("1.1.1.1"))
    }
}
