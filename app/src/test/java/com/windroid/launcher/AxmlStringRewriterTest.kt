package com.windroid.launcher

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

class AxmlStringRewriterTest {
    private val template = StubApkAssembler.TEMPLATE_PACKAGE
    private val placeholder = StubApkAssembler.LABEL_PLACEHOLDER

    /** Real binary manifest compiled by aapt2 from the :stub module (UTF-16 string pool). */
    private fun stubManifest(): ByteArray =
        javaClass.classLoader!!.getResourceAsStream("stub-manifest.axml")!!.use { it.readBytes() }

    private fun rewriteStub(axml: ByteArray, pkg: String, label: String) = AxmlStringRewriter.rewrite(axml) {
        when (it) {
            template -> pkg
            placeholder -> label
            else -> null
        }
    }

    private fun assertXmlChunkSize(axml: ByteArray) {
        val buf = ByteBuffer.wrap(axml).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(0x0003, buf.getShort(0).toInt())
        assertEquals(axml.size, buf.getInt(4))
        // String pool chunk starts right after the 8-byte XML header and must be 4-aligned.
        assertEquals(0, buf.getInt(12) % 4)
    }

    @Test
    fun parsesTemplateManifest() {
        val strings = AxmlStringRewriter.strings(stubManifest())
        assertTrue(template in strings)
        assertTrue(placeholder in strings)
        assertTrue("com.windroid.stub.LaunchActivity" in strings)
        assertTrue("android.intent.category.LAUNCHER" in strings)
    }

    @Test
    fun rewritesPackageAndLabel() {
        val original = stubManifest()
        val before = AxmlStringRewriter.strings(original)
        for (label in listOf("Notepad", "פנקס רשימות", "A much longer program label ".repeat(10).trim())) {
            val out = rewriteStub(original, "com.windroid.app.p0123456789ab", label)
            assertXmlChunkSize(out)
            val after = AxmlStringRewriter.strings(out)
            assertEquals(before.size, after.size)
            before.forEachIndexed { i, s ->
                val expected = when (s) {
                    template -> "com.windroid.app.p0123456789ab"
                    placeholder -> label
                    else -> s
                }
                assertEquals("string $i", expected, after[i])
            }
            // Everything after the string pool is untouched.
            val poolSizeBefore = ByteBuffer.wrap(original).order(ByteOrder.LITTLE_ENDIAN).getInt(12)
            val poolSizeAfter = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN).getInt(12)
            assertArrayEquals(
                original.copyOfRange(8 + poolSizeBefore, original.size),
                out.copyOfRange(8 + poolSizeAfter, out.size),
            )
        }
    }

    @Test
    fun roundTripRestoresOriginalBytes() {
        val original = stubManifest()
        val changed = rewriteStub(original, "x", "פנקס רשימות")
        val restored = AxmlStringRewriter.rewrite(changed) {
            when (it) {
                "x" -> template
                "פנקס רשימות" -> placeholder
                else -> null
            }
        }
        assertArrayEquals(original, restored)
    }

    @Test
    fun noReplacementKeepsBytes() {
        val original = stubManifest()
        assertArrayEquals(original, AxmlStringRewriter.rewrite(original) { null })
    }

    @Test
    fun utf8PoolWithStylesIsPreserved() {
        val styleData = byteArrayOf(
            // span: name=0, firstChar=0, lastChar=1, then END (0xFFFFFFFF) + pool END marker
            0, 0, 0, 0, 0, 0, 0, 0, 1, 0, 0, 0,
            -1, -1, -1, -1, -1, -1, -1, -1,
        )
        val axml = syntheticAxml(listOf("b", "hello", "x".repeat(200)), styleData)
        assertEquals(listOf("b", "hello", "x".repeat(200)), AxmlStringRewriter.strings(axml))

        val out = AxmlStringRewriter.rewrite(axml) { if (it == "hello") "שלום, עולם 🙂" else null }
        assertXmlChunkSize(out)
        assertEquals(listOf("b", "שלום, עולם 🙂", "x".repeat(200)), AxmlStringRewriter.strings(out))

        val buf = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)
        val pool = 8
        assertEquals(1, buf.getInt(pool + 12)) // style count
        assertEquals(0x100, buf.getInt(pool + 16)) // UTF-8 flag kept
        val stylesStart = buf.getInt(pool + 24)
        assertEquals(0, stylesStart % 4)
        val poolSize = buf.getInt(pool + 4)
        assertArrayEquals(styleData, out.copyOfRange(pool + stylesStart, pool + poolSize))
        // Trailing chunk (fake end-namespace node) is kept verbatim.
        assertArrayEquals(axml.copyOfRange(axml.size - 16, axml.size), out.copyOfRange(out.size - 16, out.size))

        // Rewriting back yields the exact original bytes.
        val restored = AxmlStringRewriter.rewrite(out) { if (it == "שלום, עולם 🙂") "hello" else null }
        assertArrayEquals(axml, restored)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNonAxml() {
        AxmlStringRewriter.rewrite(ByteArray(64) { 7 }) { null }
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsTruncatedDocument() {
        val original = stubManifest()
        AxmlStringRewriter.strings(original.copyOf(100))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsCorruptStringOffset() {
        val bad = stubManifest()
        // First string offset (right after the 28-byte pool header at offset 8) -> huge.
        ByteBuffer.wrap(bad).order(ByteOrder.LITTLE_ENDIAN).putInt(8 + 28, 0x7FFF0000)
        AxmlStringRewriter.strings(bad)
    }

    /** Builds a minimal AXML: header + UTF-8 string pool with one style + one 16-byte chunk. */
    private fun syntheticAxml(strings: List<String>, styleData: ByteArray): ByteArray {
        val data = ByteArrayOutputStream()
        val offsets = strings.map { s ->
            val off = data.size()
            val bytes = s.toByteArray(Charsets.UTF_8)
            for (len in intArrayOf(s.length, bytes.size)) {
                if (len > 0x7F) { data.write((len shr 8) or 0x80); data.write(len and 0xFF) } else data.write(len)
            }
            data.write(bytes); data.write(0)
            off
        }
        while (data.size() % 4 != 0) data.write(0)
        val styleCount = 1
        val stringsStart = 28 + 4 * strings.size + 4 * styleCount
        val poolSize = stringsStart + data.size() + styleData.size
        val tail = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN)
            .putShort(0x0101).putShort(16).putInt(16).putInt(1).putInt(-1).array()
        val total = 8 + poolSize + tail.size
        return ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(0x0003); putShort(8); putInt(total)
            putShort(0x0001); putShort(28); putInt(poolSize)
            putInt(strings.size); putInt(styleCount); putInt(0x100)
            putInt(stringsStart); putInt(stringsStart + data.size())
            offsets.forEach { putInt(it) }
            putInt(0) // style 0 offset
            put(data.toByteArray()); put(styleData); put(tail)
        }.array()
    }
}
