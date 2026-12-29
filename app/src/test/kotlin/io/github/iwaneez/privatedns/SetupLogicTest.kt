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
    fun `steps follow the system settings in order`() {
        assertEquals(SetupStep.DEVELOPER_OPTIONS, currentSetupStep(false, false, false))
        assertEquals(SetupStep.WIRELESS_DEBUGGING, currentSetupStep(true, false, false))
        assertEquals(SetupStep.PAIRING_CODE, currentSetupStep(true, true, false))
    }

    @Test
    fun `an unreadable wireless debugging setting does not skip its step`() {
        assertEquals(SetupStep.WIRELESS_DEBUGGING, currentSetupStep(true, null, false))
    }

    @Test
    fun `an open pairing dialog proves the earlier steps`() {
        assertEquals(SetupStep.PAIRING_CODE, currentSetupStep(false, null, true))
        assertEquals(SetupStep.PAIRING_CODE, currentSetupStep(true, false, true))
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
