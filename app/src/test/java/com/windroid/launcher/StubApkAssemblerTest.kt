package com.windroid.launcher

import com.android.apksig.ApkVerifier
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32
import java.util.zip.DeflaterOutputStream
import java.util.zip.ZipFile

/**
 * Builds a complete signed launcher APK from the real template produced by :stub.
 *
 * The output is kept at build/stub-test/stub-test.apk (or -Dwindroid.stubOut=...) so it can be
 * inspected with `aapt2 dump badging` and `apksigner verify`.
 */
class StubApkAssemblerTest {
    private val programId = "0123456789ab"
    private val label = "פנקס רשימות"

    private fun locate(property: String, vararg candidates: String): File? =
        (listOfNotNull(System.getProperty(property)) + candidates).map(::File).firstOrNull { it.isFile }

    private fun template() = locate(
        "windroid.stubTemplate",
        "build/generated/stubAssets/windroid/stub-template.apk",
        "app/build/generated/stubAssets/windroid/stub-template.apk",
    )

    private fun keystore() = locate(
        "windroid.stubKeystore",
        "src/main/assets/windroid/stub-signing.p12",
        "app/src/main/assets/windroid/stub-signing.p12",
    )!!

    /** Encodes a 192x192 RGBA PNG (a filled circle) without java.desktop, which unit tests lack. */
    private fun testIconPng(): ByteArray {
        val size = 192
        val raw = ByteArrayOutputStream()
        for (y in 0 until size) {
            raw.write(0) // filter: none
            for (x in 0 until size) {
                val inside = (x - 96) * (x - 96) + (y - 96) * (y - 96) <= 80 * 80
                raw.write(if (inside) byteArrayOf(-32, 64, 32, -1) else ByteArray(4))
            }
        }
        val idat = ByteArrayOutputStream().also { DeflaterOutputStream(it).use { z -> z.write(raw.toByteArray()) } }
        val png = ByteArrayOutputStream()
        png.write(byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10))
        fun chunk(type: String, data: ByteArray) {
            val typeBytes = type.toByteArray(Charsets.US_ASCII)
            png.write(ByteBuffer.allocate(4).putInt(data.size).array())
            png.write(typeBytes)
            png.write(data)
            val crc = CRC32().apply { update(typeBytes); update(data) }.value.toInt()
            png.write(ByteBuffer.allocate(4).putInt(crc).array())
        }
        chunk("IHDR", ByteBuffer.allocate(13).putInt(size).putInt(size).put(8).put(6).put(0).put(0).put(0).array())
        chunk("IDAT", idat.toByteArray())
        chunk("IEND", ByteArray(0))
        return png.toByteArray()
    }

    @Test
    fun packageNames() {
        assertEquals("com.windroid.app.p0123456789ab", StubApkAssembler.packageNameFor(programId))
        assertEquals(programId, StubApkAssembler.programIdFromStubPackage("com.windroid.app.p0123456789ab"))
        assertNull(StubApkAssembler.programIdFromStubPackage("com.windroid"))
        assertNull(StubApkAssembler.programIdFromStubPackage("com.windroid.app.pXYZ"))
        assertNull(StubApkAssembler.programIdFromStubPackage(StubApkAssembler.TEMPLATE_PACKAGE))
        for (bad in listOf("", "0123456789AB", "0123456789a", "0123456789abc", "g123456789ab")) {
            assertTrue(runCatching { StubApkAssembler.packageNameFor(bad) }.isFailure)
        }
    }

    @Test
    fun normalizesLabel() {
        assertEquals("Notepad", StubApkAssembler.normalizeLabel("  Notepad\n"))
        assertEquals(50, StubApkAssembler.normalizeLabel("a".repeat(80)).length)
        // Never splits a surrogate pair.
        val emoji = "🙂".repeat(60)
        assertEquals(50, StubApkAssembler.normalizeLabel(emoji).codePointCount(0, 100))
        assertTrue(runCatching { StubApkAssembler.normalizeLabel("   ") }.isFailure)
    }

    @Test
    fun buildsSignedAlignedApk() {
        val templateFile = template()
        assumeTrue("stub template not built (run :app:copyStubTemplate)", templateFile != null)
        val out = File(System.getProperty("windroid.stubOut") ?: "build/stub-test/stub-test.apk").absoluteFile
        out.parentFile.mkdirs()
        out.delete()

        val icon = testIconPng()
        keystore().inputStream().use { ks ->
            StubApkAssembler.build(templateFile!!.readBytes(), programId, "  $label  ", icon, ks, out, out.parentFile)
        }

        // Signature: v1 + v2, verified by apksig itself. Verifiers skip v1 when every supported
        // platform has v2 (minSdk >= 24), so check as if API 23 had to be supported too.
        val result = ApkVerifier.Builder(out).setMinCheckedPlatformVersion(23).build().verify()
        assertTrue("errors: ${result.errors}", result.isVerified)
        assertTrue(result.isVerifiedUsingV1Scheme)
        assertTrue(result.isVerifiedUsingV2Scheme)
        assertEquals(
            "CN=Windroid Program Launcher",
            result.signerCertificates.single().subjectX500Principal.name,
        )

        ZipFile(out).use { zip ->
            val names = zip.entries().toList().map { it.name }
            // Only our v1 signature files remain in META-INF; template metadata is dropped.
            assertEquals(
                setOf("META-INF/MANIFEST.MF", "META-INF/CERT.SF", "META-INF/CERT.RSA"),
                names.filter { it.startsWith("META-INF/") }.toSet(),
            )

            val manifest = zip.getInputStream(zip.getEntry("AndroidManifest.xml")).readBytes()
            val strings = AxmlStringRewriter.strings(manifest)
            assertTrue("com.windroid.app.p0123456789ab" in strings)
            assertTrue(label in strings)
            assertFalse(StubApkAssembler.TEMPLATE_PACKAGE in strings)
            assertFalse(StubApkAssembler.LABEL_PLACEHOLDER in strings)

            val pngs = names.filter { it.startsWith("res/") && it.endsWith(".png") }
            assertArrayEquals(icon, zip.getInputStream(zip.getEntry(pngs.single())).readBytes())
            assertEquals(java.util.zip.ZipEntry.STORED, zip.getEntry("resources.arsc").method)
        }

        // Every STORED entry's data must start on a 4-byte boundary (zipalign -c 4).
        val unaligned = storedDataOffsets(out.readBytes()).filterValues { it % 4 != 0L }
        assertTrue("unaligned: $unaligned", unaligned.isEmpty())
    }

    /** Maps STORED entry name -> absolute data offset, from the central directory. */
    private fun storedDataOffsets(apk: ByteArray): Map<String, Long> {
        val buf = ByteBuffer.wrap(apk).order(ByteOrder.LITTLE_ENDIAN)
        var eocd = apk.size - 22
        while (buf.getInt(eocd) != 0x06054b50) eocd--
        val count = buf.getShort(eocd + 10).toInt() and 0xFFFF
        var p = buf.getInt(eocd + 16)
        val result = LinkedHashMap<String, Long>()
        repeat(count) {
            val method = buf.getShort(p + 10).toInt()
            val nameLen = buf.getShort(p + 28).toInt() and 0xFFFF
            val extraLen = buf.getShort(p + 30).toInt() and 0xFFFF
            val commentLen = buf.getShort(p + 32).toInt() and 0xFFFF
            val lfh = buf.getInt(p + 42)
            val name = String(apk, p + 46, nameLen, Charsets.UTF_8)
            if (method == 0) {
                val lfhName = buf.getShort(lfh + 26).toInt() and 0xFFFF
                val lfhExtra = buf.getShort(lfh + 28).toInt() and 0xFFFF
                result[name] = (lfh + 30 + lfhName + lfhExtra).toLong()
            }
            p += 46 + nameLen + extraLen + commentLen
        }
        return result
    }
}
