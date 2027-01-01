package com.otaripper.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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

class ArbInspectorTest {
    private fun putLe16(b: ByteArray, off: Int, v: Int) {
        b[off] = (v and 0xff).toByte()
        b[off + 1] = ((v shr 8) and 0xff).toByte()
    }

    private fun putLe32(b: ByteArray, off: Int, v: Int) {
        b[off] = (v and 0xff).toByte()
        b[off + 1] = ((v shr 8) and 0xff).toByte()
        b[off + 2] = ((v shr 16) and 0xff).toByte()
        b[off + 3] = ((v shr 24) and 0xff).toByte()
    }

    private fun putLe64(b: ByteArray, off: Int, v: Long) {
        for (i in 0 until 8) b[off + i] = ((v shr (8 * i)) and 0xff).toByte()
    }

    private fun sampleElf(arb: Int, major: Int, minor: Int, version: Int = 8): ByteArray {
        val b = ByteArray(0x400)
        b[0] = 0x7f; b[1] = 'E'.code.toByte(); b[2] = 'L'.code.toByte(); b[3] = 'F'.code.toByte()
        b[4] = 2; b[5] = 1; b[6] = 1
        putLe64(b, 0x20, 64)
        putLe16(b, 0x36, 56)
        putLe16(b, 0x38, 1)
        putLe32(b, 64, 0)
        putLe64(b, 72, 0x100)
        putLe64(b, 96, 0x300)
        val hashStart = 0x100
        val headerOff = 4
        putLe32(b, hashStart + headerOff, version)
        putLe32(b, hashStart + headerOff + 16, 16)
        val headerSize = if (version >= 8) 56 else 40
        val record = hashStart + (headerOff - 4) + headerSize
        putLe32(b, record, major)
        putLe32(b, record + 4, minor)
        putLe32(b, record + 8, arb)
        putLe32(b, record + 12, 0)
        return b
    }

    @Test
    fun parsesHashTableV8Record() {
        val result = ArbInspector.parse(sampleElf(arb = 1, major = 4, minor = 0))
        assertEquals(ArbInspector.ArbMetadata(1, 4, 0), result)
    }

    @Test
    fun parsesLegacyHashTableRecord() {
        val result = ArbInspector.parse(sampleElf(arb = 0, major = 3, minor = 0, version = 7))
        assertEquals(ArbInspector.ArbMetadata(0, 3, 0), result)
    }

    @Test
    fun scansEmbeddedElf64AndSelectsHighestArb() {
        val buf = ByteArray(0x100 + 0x400 + 0x400)
        val first = sampleElf(arb = 0, major = 3, minor = 0)
        val second = sampleElf(arb = 2, major = 4, minor = 1)
        // Fake ELF32 wrapper at start is skipped, then two embedded ELF64 images are scanned.
        buf[0] = 0x7f; buf[1] = 'E'.code.toByte(); buf[2] = 'L'.code.toByte(); buf[3] = 'F'.code.toByte(); buf[4] = 1
        first.copyInto(buf, 0x100)
        second.copyInto(buf, 0x500)
        assertEquals(ArbInspector.ArbMetadata(2, 4, 1), ArbInspector.parse(buf))
    }

    @Test
    fun rejectsZeroMajorRecord() {
        assertNull(ArbInspector.parse(sampleElf(arb = 0, major = 0, minor = 0, version = 7)))
    }

    @Test
    fun normalizesCandidatePartitionNames() {
        assertEquals("xbl_config", ArbInspector.normalizedPartitionName("RADIO/xbl_config.img"))
        assertEquals("xbl_config", ArbInspector.normalizedPartitionName("RADIO/xbl_config.elf"))
        assertTrue(ArbInspector.isCandidatePartition("tz.img"))
        assertTrue(ArbInspector.isCandidatePartition("XBL_CONFIG.ELF"))
        assertFalse(ArbInspector.isCandidatePartition("boot.img"))
        assertEquals("tz", ArbInspector.partitionLabel("RADIO/TZ.IMG"))
    }
}

class Ak3SyncManagerTest {
    @Test
    fun normalizesRepositoryInputs() {
        assertEquals("WildKernels/OnePlus_KernelSU_SUSFS", Ak3SyncManager.normalizeRepo("https://github.com/WildKernels/OnePlus_KernelSU_SUSFS/releases"))
        assertEquals("owner/repo", Ak3SyncManager.normalizeRepo("owner/repo"))
        assertEquals("owner/repo", Ak3SyncManager.normalizeRepo("github.com/owner/repo.git"))
        assertNull(Ak3SyncManager.normalizeRepo("https://gitlab.com/owner/repo"))
        assertNull(Ak3SyncManager.normalizeRepo("not a repo"))
        assertNull(Ak3SyncManager.normalizeRepo("owner/../repo"))
    }

    @Test
    fun parsesGitHubSha256Digest() {
        val hex = "a".repeat(64)
        assertEquals(hex, Ak3SyncManager.parseDigest("sha256:$hex"))
        assertEquals(hex, Ak3SyncManager.parseDigest(hex.uppercase()))
        assertNull(Ak3SyncManager.parseDigest("sha256:short"))
        assertNull(Ak3SyncManager.parseDigest(null))
    }

    @Test
    fun sanitizesDownloadNames() {
        assertEquals("owner_repo_ak3.zip", Ak3SyncManager.safeFileName("owner_repo_ak3.zip"))
        assertFalse(Ak3SyncManager.safeFileName("../../evil name.zip").contains(".."))
        assertFalse(Ak3SyncManager.safeFileName("a/b\\c").contains("/"))
    }
}
