package com.otaripper.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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

class ImageInspectorTest {
    private fun putLe32(b: ByteArray, off: Int, v: Int) {
        b[off] = (v and 0xff).toByte()
        b[off + 1] = ((v shr 8) and 0xff).toByte()
        b[off + 2] = ((v shr 16) and 0xff).toByte()
        b[off + 3] = ((v shr 24) and 0xff).toByte()
    }

    private fun bootV4(kernelSize: Int, ramdiskSize: Int): ByteArray {
        val h = ByteArray(4096)
        "ANDROID!".toByteArray().copyInto(h, 0)
        putLe32(h, 8, kernelSize)
        putLe32(h, 12, ramdiskSize)
        putLe32(h, 16, 17 shl 25)
        putLe32(h, 40, 4)
        return h
    }

    @Test
    fun parsesBootHeaderV4() {
        val hdr = ImageInspector.parseHeader(bootV4(0x200000, 0x100000))!!
        assertEquals("ANDROID!", hdr.magic)
        assertEquals(4, hdr.headerVersion)
        assertEquals(0x200000L, hdr.kernelSize)
        assertEquals(0x100000L, hdr.ramdiskSize)
        assertEquals(false, hdr.isVendor)
    }

    @Test
    fun parsesVendorBootHeader() {
        val h = ByteArray(4096)
        "VNDRBOOT".toByteArray().copyInto(h, 0)
        putLe32(h, 8, 4)
        putLe32(h, 12, 4096)
        putLe32(h, 24, 0x1234)
        putLe32(h, 2096, 2128)
        val hdr = ImageInspector.parseHeader(h)!!
        assertEquals("VNDRBOOT", hdr.magic)
        assertEquals(true, hdr.isVendor)
        assertEquals(0x1234L, hdr.ramdiskSize)
        assertEquals(4096, hdr.pageSize)
        assertEquals(2128, hdr.headerSize)
    }

    @Test
    fun detectsCompressionAndBanner() {
        assertEquals("lz4_legacy", ImageInspector.detectCompression(byteArrayOf(0x02, 0x21, 0x4c, 0x18)))
        assertEquals("gzip", ImageInspector.detectCompression(byteArrayOf(0x1f, 0x8b.toByte())))
        val banner = "Linux version 6.1.174-gabc (builder@host) #1 SMP PREEMPT".toByteArray()
        assertEquals("6.1.174-gabc", ImageInspector.extractKernelVersionBanner(banner))
    }
}

class RootPatcherArtifactTest {
    @Test
    fun selectsOnlyAndroidAarch64KsudArtifacts() {
        assertTrue(RootPatcher.isKsudArtifact("ksud-aarch64-linux-android"))
        assertTrue(RootPatcher.isKsudArtifact("ksud-aarch64"))
        assertFalse(RootPatcher.isKsudArtifact("ksud-aarch64-apple-darwin"))
        assertFalse(RootPatcher.isKsudArtifact("ksud-aarch64-unknown-linux-musl"))
        assertFalse(RootPatcher.isKsudArtifact("ksud-x86_64-linux-android"))
        assertFalse(RootPatcher.isKsudArtifact("ksud-riscv64-linux-android"))
    }
}
