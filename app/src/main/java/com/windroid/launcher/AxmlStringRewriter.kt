package com.windroid.launcher

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Rewrites strings inside a compiled (binary, "AXML") Android XML file such as the
 * AndroidManifest.xml of an APK.
 *
 * Every string an AXML document uses (element/attribute names, attribute values, namespaces)
 * lives in a single ResStringPool chunk and is referenced by index everywhere else. So
 * replacing a string only requires rebuilding that pool: indices stay the same, the string
 * offsets/data/chunk size are recomputed, and the enclosing XML chunk size is adjusted.
 *
 * Layout reference: frameworks/base/libs/androidfw/include/androidfw/ResourceTypes.h.
 */
object AxmlStringRewriter {
    private const val RES_STRING_POOL_TYPE = 0x0001
    private const val RES_XML_TYPE = 0x0003
    private const val CHUNK_HEADER_SIZE = 8
    private const val STRING_POOL_HEADER_SIZE = 28

    private const val SORTED_FLAG = 0x1
    private const val UTF8_FLAG = 0x100

    /**
     * Returns a copy of [axml] where every string-pool entry `s` for which [replace] returns a
     * non-null value is replaced by that value (`null` keeps the original string).
     *
     * @throws IllegalArgumentException if [axml] is not a well-formed binary XML document.
     */
    fun rewrite(axml: ByteArray, replace: (String) -> String?): ByteArray {
        val doc = parseDocument(axml)
        val original = doc.pool.strings
        val updated = original.map { replace(it) ?: it }
        if (updated == original) return axml.copyOf()

        val newPool = encodePool(doc.pool, updated)
        val out = ByteArrayOutputStream(axml.size + newPool.size - doc.pool.size)
        out.write(axml, 0, doc.pool.offset)
        out.write(newPool)
        val tailStart = doc.pool.offset + doc.pool.size
        out.write(axml, tailStart, doc.size - tailStart)
        val result = out.toByteArray()

        // Fix the total size of the enclosing RES_XML_TYPE chunk.
        ByteBuffer.wrap(result).order(ByteOrder.LITTLE_ENDIAN).putInt(4, result.size)
        return result
    }

    /** Decodes all strings of the document's string pool, in index order. */
    fun strings(axml: ByteArray): List<String> = parseDocument(axml).pool.strings

    // ---------------------------------------------------------------------------------------
    // Parsing
    // ---------------------------------------------------------------------------------------

    private class Document(val size: Int, val pool: StringPool)

    private class StringPool(
        /** Offset of the pool chunk inside the document. */
        val offset: Int,
        /** Size of the pool chunk in bytes. */
        val size: Int,
        /** Raw header bytes (headerSize bytes; may be larger than the 28-byte base header). */
        val header: ByteArray,
        val flags: Int,
        val strings: List<String>,
        /** Style offsets (relative to the style data), copied verbatim. */
        val styleOffsets: IntArray,
        /** Raw style data (from stylesStart to the end of the chunk), copied verbatim. */
        val styleData: ByteArray,
    ) {
        val isUtf8: Boolean get() = flags and UTF8_FLAG != 0
    }

    private fun parseDocument(axml: ByteArray): Document {
        require(axml.size >= CHUNK_HEADER_SIZE) { "AXML too short" }
        val buf = ByteBuffer.wrap(axml).order(ByteOrder.LITTLE_ENDIAN)
        val type = buf.getShort(0).toInt() and 0xFFFF
        val headerSize = buf.getShort(2).toInt() and 0xFFFF
        val size = buf.getInt(4)
        require(type == RES_XML_TYPE) { "Not a binary XML document (chunk type 0x%04x)".format(type) }
        require(headerSize >= CHUNK_HEADER_SIZE && headerSize <= axml.size) { "Bad XML header size $headerSize" }
        require(size >= headerSize && size <= axml.size) { "Bad XML chunk size $size (file ${axml.size})" }

        // Walk the child chunks until the string pool (normally the very first one).
        var pos = headerSize
        while (pos + CHUNK_HEADER_SIZE <= size) {
            val chunkType = buf.getShort(pos).toInt() and 0xFFFF
            val chunkSize = buf.getInt(pos + 4)
            require(chunkSize >= CHUNK_HEADER_SIZE && pos.toLong() + chunkSize <= size) {
                "Bad chunk size $chunkSize at offset $pos"
            }
            if (chunkType == RES_STRING_POOL_TYPE) {
                return Document(size, parsePool(buf, pos, chunkSize))
            }
            pos += chunkSize
        }
        throw IllegalArgumentException("No string pool in binary XML document")
    }

    private fun parsePool(buf: ByteBuffer, start: Int, chunkSize: Int): StringPool {
        val headerSize = buf.getShort(start + 2).toInt() and 0xFFFF
        require(headerSize >= STRING_POOL_HEADER_SIZE && headerSize <= chunkSize) {
            "Bad string pool header size $headerSize"
        }
        val stringCount = buf.getInt(start + 8)
        val styleCount = buf.getInt(start + 12)
        val flags = buf.getInt(start + 16)
        val stringsStart = buf.getInt(start + 20)
        val stylesStart = buf.getInt(start + 24)
        require(stringCount >= 0 && styleCount >= 0) { "Negative string/style count" }
        val offsetsEnd = headerSize.toLong() + 4L * stringCount + 4L * styleCount
        require(offsetsEnd <= chunkSize) { "String pool offset arrays exceed chunk" }
        if (stringCount > 0) {
            require(stringsStart in offsetsEnd..chunkSize.toLong()) { "Bad stringsStart $stringsStart" }
        }
        if (styleCount > 0) {
            require(stylesStart in offsetsEnd..chunkSize.toLong() && stylesStart >= stringsStart) {
                "Bad stylesStart $stylesStart"
            }
        }
        val stringDataEnd = if (styleCount > 0) stylesStart else chunkSize

        val isUtf8 = flags and UTF8_FLAG != 0
        val strings = ArrayList<String>(stringCount)
        for (i in 0 until stringCount) {
            val rel = buf.getInt(start + headerSize + 4 * i)
            require(rel >= 0 && stringsStart.toLong() + rel < stringDataEnd) { "String $i offset out of range" }
            val abs = start + stringsStart + rel
            val end = start + stringDataEnd
            strings += if (isUtf8) decodeUtf8(buf, abs, end) else decodeUtf16(buf, abs, end)
        }

        val styleOffsets = IntArray(styleCount) { buf.getInt(start + headerSize + 4 * stringCount + 4 * it) }
        val styleData = if (styleCount > 0) {
            buf.array().copyOfRange(start + stylesStart, start + chunkSize)
        } else {
            ByteArray(0)
        }
        val header = buf.array().copyOfRange(start, start + headerSize)
        return StringPool(start, chunkSize, header, flags, strings, styleOffsets, styleData)
    }

    /** UTF-8 entry: utf16 length (1-2 bytes), utf8 byte length (1-2 bytes), bytes, NUL. */
    private fun decodeUtf8(buf: ByteBuffer, pos: Int, end: Int): String {
        var p = pos
        fun readLen(): Int {
            require(p < end) { "Truncated string length" }
            var len = buf.get(p++).toInt() and 0xFF
            if (len and 0x80 != 0) {
                require(p < end) { "Truncated string length" }
                len = ((len and 0x7F) shl 8) or (buf.get(p++).toInt() and 0xFF)
            }
            return len
        }
        readLen() // UTF-16 length; the byte length below is what matters for decoding
        val byteLen = readLen()
        require(p + byteLen <= end) { "String data exceeds pool" }
        // Absolute bulk ByteBuffer.get() needs API 34, so copy from the backing array.
        val bytes = buf.array().copyOfRange(p, p + byteLen)
        return String(bytes, Charsets.UTF_8)
    }

    /** UTF-16 entry: length in code units (1-2 u16), code units, NUL u16. */
    private fun decodeUtf16(buf: ByteBuffer, pos: Int, end: Int): String {
        var p = pos
        require(p + 2 <= end) { "Truncated string length" }
        var len = buf.getShort(p).toInt() and 0xFFFF
        p += 2
        if (len and 0x8000 != 0) {
            require(p + 2 <= end) { "Truncated string length" }
            len = ((len and 0x7FFF) shl 16) or (buf.getShort(p).toInt() and 0xFFFF)
            p += 2
        }
        require(p.toLong() + 2L * len <= end) { "String data exceeds pool" }
        val chars = CharArray(len) { buf.getChar(p + 2 * it) }
        return String(chars)
    }

    // ---------------------------------------------------------------------------------------
    // Encoding
    // ---------------------------------------------------------------------------------------

    private fun encodePool(pool: StringPool, strings: List<String>): ByteArray {
        val data = ByteArrayOutputStream()
        val offsets = IntArray(strings.size)
        strings.forEachIndexed { i, s ->
            offsets[i] = data.size()
            if (pool.isUtf8) encodeUtf8(s, data) else encodeUtf16(s, data)
        }
        while (data.size() % 4 != 0) data.write(0)

        val headerSize = pool.header.size
        val stringsStart = headerSize + 4 * strings.size + 4 * pool.styleOffsets.size
        val stylesStart = if (pool.styleOffsets.isNotEmpty()) stringsStart + data.size() else 0
        val total = stringsStart + data.size() + pool.styleData.size

        val out = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN)
        out.put(pool.header)
        out.putInt(4, total)
        out.putInt(8, strings.size)
        out.putInt(12, pool.styleOffsets.size)
        // The pool is no longer guaranteed to be sorted after replacing strings.
        out.putInt(16, pool.flags and SORTED_FLAG.inv())
        out.putInt(20, if (strings.isEmpty()) 0 else stringsStart)
        out.putInt(24, stylesStart)
        out.position(headerSize)
        offsets.forEach { out.putInt(it) }
        pool.styleOffsets.forEach { out.putInt(it) }
        out.put(data.toByteArray())
        out.put(pool.styleData)
        return out.array()
    }

    private fun encodeUtf8(s: String, out: ByteArrayOutputStream) {
        val bytes = s.toByteArray(Charsets.UTF_8)
        writeUtf8Len(s.length, out)
        writeUtf8Len(bytes.size, out)
        out.write(bytes)
        out.write(0)
    }

    private fun writeUtf8Len(len: Int, out: ByteArrayOutputStream) {
        require(len <= 0x7FFF) { "String too long for a UTF-8 string pool ($len)" }
        if (len > 0x7F) {
            out.write((len shr 8) or 0x80)
            out.write(len and 0xFF)
        } else {
            out.write(len)
        }
    }

    private fun encodeUtf16(s: String, out: ByteArrayOutputStream) {
        val len = s.length
        if (len > 0x7FFF) {
            writeU16((len shr 16) or 0x8000, out)
            writeU16(len and 0xFFFF, out)
        } else {
            writeU16(len, out)
        }
        for (c in s) writeU16(c.code, out)
        writeU16(0, out)
    }

    private fun writeU16(v: Int, out: ByteArrayOutputStream) {
        out.write(v and 0xFF)
        out.write((v shr 8) and 0xFF)
    }
}
