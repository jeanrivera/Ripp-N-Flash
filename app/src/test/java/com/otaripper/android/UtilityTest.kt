package com.otaripper.android

import org.junit.Assert.assertEquals
import org.junit.Test

class UtilityTest {
    @Test
    fun bytesToHexEncodesAllBytes() {
        val input = byteArrayOf(0x00, 0x01, 0x0f, 0x10, 0x7f, 0x80.toByte(), 0xff.toByte())
        assertEquals("00010f107f80ff", bytesToHex(input))
    }

    @Test
    fun sanitizeStripsAnsiSequences() {
        assertEquals("hello world", RootShell.sanitize("\u001B[31mhello\u001B[0m world"))
    }
}
