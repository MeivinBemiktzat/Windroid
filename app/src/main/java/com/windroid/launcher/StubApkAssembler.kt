package com.windroid.launcher

import com.android.apksig.ApkSigner
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyStore
import java.security.PrivateKey
import java.security.cert.X509Certificate
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream

/**
 * Pure-JVM part of the launcher-stub pipeline (no Android types, so it is unit-testable):
 * template APK bytes in, signed per-program APK out.
 *
 * Steps: rewrite package name + label in the binary manifest, rename the resource-table
 * package, swap the launcher icon, drop the template's signature (META-INF), write an
 * aligned zip, and sign it (v1 + v2) with the stub signing key.
 */
object StubApkAssembler {
    /** applicationId of the :stub module (see stub/build.gradle). */
    const val TEMPLATE_PACKAGE = "com.windroid.app.ptemplate000000"

    /** Literal android:label of the template manifest, replaced by the program name. */
    const val LABEL_PLACEHOLDER = "WINDROID_STUB_LABEL_PLACEHOLDER"

    /** Prefix of every generated launcher package; the program id follows it. */
    const val STUB_PACKAGE_PREFIX = "com.windroid.app.p"

    const val MAX_LABEL_LENGTH = 50
    const val ICON_SIZE_PX = 192

    /*
     * The stub signing key is deliberately PUBLIC: it ships inside the Windroid APK, so anyone
     * can extract it. That is acceptable because a stub has no permissions, holds no data and
     * only forwards its own package name to Windroid; Windroid decides what to run. The key
     * only has to be stable so that a stub can be updated in place.
     */
    const val KEYSTORE_ALIAS = "windroid-stub"
    const val KEYSTORE_PASSWORD = "windroid-stub"
    private const val SIGNER_NAME = "CERT"
    private const val MIN_SDK_VERSION = 26

    private const val MANIFEST = "AndroidManifest.xml"
    private const val RESOURCES = "resources.arsc"
    private const val ALIGNMENT = 4

    private val PROGRAM_ID = Regex("^[0-9a-f]{12}$")

    /** Package name of the launcher stub for [programId] (12 lowercase hex characters). */
    fun packageNameFor(programId: String): String {
        require(PROGRAM_ID.matches(programId)) { "Invalid program id '$programId' (expected 12 lowercase hex chars)" }
        return STUB_PACKAGE_PREFIX + programId
    }

    /** Inverse of [packageNameFor]; null if [pkg] is not a launcher-stub package. */
    fun programIdFromStubPackage(pkg: String): String? {
        if (!pkg.startsWith(STUB_PACKAGE_PREFIX)) return null
        val id = pkg.substring(STUB_PACKAGE_PREFIX.length)
        return if (PROGRAM_ID.matches(id)) id else null
    }

    /** Trims, removes control characters and limits the label to [MAX_LABEL_LENGTH] code points. */
    fun normalizeLabel(label: String): String {
        val cleaned = label.map { if (Character.isISOControl(it)) ' ' else it }.joinToString("").trim()
        require(cleaned.isNotEmpty()) { "Label must not be blank" }
        val cps = cleaned.codePointCount(0, cleaned.length)
        if (cps <= MAX_LABEL_LENGTH) return cleaned
        return cleaned.substring(0, cleaned.offsetByCodePoints(0, MAX_LABEL_LENGTH)).trim()
    }

    /**
     * Builds and signs a launcher APK.
     *
     * @param template bytes of the template APK (assets/windroid/stub-template.apk)
     * @param iconPng a 192x192 PNG for the launcher icon, or null to keep the template icon
     * @param keystore the PKCS12 stub signing keystore (assets/windroid/stub-signing.p12)
     * @param workDir directory for the intermediate unsigned APK
     */
    fun build(
        template: ByteArray,
        programId: String,
        label: String,
        iconPng: ByteArray?,
        keystore: InputStream,
        out: File,
        workDir: File,
    ) {
        val unsigned = assembleUnsigned(template, packageNameFor(programId), label, iconPng)
        workDir.mkdirs()
        val tmp = File.createTempFile("stub-unsigned-", ".apk", workDir)
        try {
            tmp.writeBytes(unsigned)
            sign(tmp, out, keystore)
        } finally {
            tmp.delete()
        }
    }

    /** Produces the rewritten, aligned but unsigned APK. */
    fun assembleUnsigned(template: ByteArray, packageName: String, label: String, iconPng: ByteArray?): ByteArray {
        val newLabel = normalizeLabel(label)
        val entries = readEntries(template)
        require(entries.any { it.name == MANIFEST }) { "Template has no $MANIFEST" }
        val iconPath = if (iconPng != null) findIconPath(entries) else null

        val buffer = ByteArrayOutputStream(template.size + (iconPng?.size ?: 0))
        val zip = AlignedZipWriter(buffer)
        for (entry in entries) {
            if (entry.name.startsWith("META-INF/")) continue // old signature + build metadata
            val data = when (entry.name) {
                MANIFEST -> rewriteManifest(entry.data, packageName, newLabel)
                RESOURCES -> renameResourcePackage(entry.data, packageName)
                iconPath -> iconPng!!
                else -> entry.data
            }
            // resources.arsc must be stored and aligned (required for targetSdk >= 30, and
            // lets the platform mmap it); keep already-stored entries (PNGs) stored too.
            if (entry.name == RESOURCES || entry.stored) zip.addStored(entry.name, data, ALIGNMENT)
            else zip.addDeflated(entry.name, data)
        }
        zip.finish()
        return buffer.toByteArray()
    }

    /** Signs [unsignedApk] with the stub key (v1 + v2 schemes) into [signedApk]. */
    fun sign(unsignedApk: File, signedApk: File, keystore: InputStream) {
        val password = KEYSTORE_PASSWORD.toCharArray()
        val ks = KeyStore.getInstance("PKCS12")
        keystore.use { ks.load(it, password) }
        val key = ks.getKey(KEYSTORE_ALIAS, password) as? PrivateKey
            ?: throw IllegalStateException("No private key '$KEYSTORE_ALIAS' in stub keystore")
        val cert = ks.getCertificate(KEYSTORE_ALIAS) as X509Certificate
        val signer = ApkSigner.SignerConfig.Builder(SIGNER_NAME, key, listOf(cert)).build()
        ApkSigner.Builder(listOf(signer))
            .setInputApk(unsignedApk)
            .setOutputApk(signedApk)
            .setMinSdkVersion(MIN_SDK_VERSION)
            .setV1SigningEnabled(true)
            .setV2SigningEnabled(true)
            .setV3SigningEnabled(false)
            .setCreatedBy("Windroid")
            .build()
            .sign()
    }

    // ---------------------------------------------------------------------------------------

    private class Entry(val name: String, val data: ByteArray, val stored: Boolean)

    private fun readEntries(apk: ByteArray): List<Entry> {
        val result = ArrayList<Entry>()
        ZipInputStream(ByteArrayInputStream(apk)).use { zin ->
            while (true) {
                val e = zin.nextEntry ?: break
                if (e.isDirectory) continue
                result += Entry(e.name, zin.readBytes(), e.method == ZipEntry.STORED)
            }
        }
        require(result.isNotEmpty()) { "Template APK is empty or not a zip" }
        return result
    }

    /**
     * The release build of :stub shortens resource paths (e.g. res/o-.png), so the icon path
     * is discovered rather than hard-coded: the template contains exactly one PNG.
     */
    private fun findIconPath(entries: List<Entry>): String {
        val pngs = entries.map { it.name }.filter { it.startsWith("res/") && it.endsWith(".png") }
        return pngs.singleOrNull()
            ?: pngs.singleOrNull { "ic_launcher" in it }
            ?: throw IllegalArgumentException("Cannot locate the launcher icon in template: $pngs")
    }

    private fun rewriteManifest(axml: ByteArray, packageName: String, label: String): ByteArray {
        require(TEMPLATE_PACKAGE in AxmlStringRewriter.strings(axml)) { "Template manifest lacks $TEMPLATE_PACKAGE" }
        val templatePrefix = "$TEMPLATE_PACKAGE."
        return AxmlStringRewriter.rewrite(axml) { s ->
            when {
                s == TEMPLATE_PACKAGE -> packageName
                s.startsWith(templatePrefix) -> "$packageName." + s.substring(templatePrefix.length)
                s == LABEL_PLACEHOLDER -> label
                else -> null
            }
        }
    }

    /**
     * Renames the package in resources.arsc (ResTable_package.name, a fixed char16[128]) so
     * it matches the manifest. Resources are resolved by id, so this is cosmetic but keeps
     * name-based lookups (Resources.getIdentifier) consistent.
     */
    private fun renameResourcePackage(arsc: ByteArray, packageName: String): ByteArray {
        val out = arsc.copyOf()
        val buf = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)
        if (out.size < 12 || buf.getShort(0).toInt() != 0x0002) return out
        var pos = buf.getShort(2).toInt() and 0xFFFF
        while (pos + 8 <= out.size) {
            val type = buf.getShort(pos).toInt() and 0xFFFF
            val size = buf.getInt(pos + 4)
            if (size < 8 || pos.toLong() + size > out.size) break
            if (type == 0x0200 && size >= 12 + 256) {
                val nameAt = pos + 12
                val chars = CharArray(128) { buf.getChar(nameAt + 2 * it) }
                val current = String(chars).substringBefore('\u0000')
                if (current == TEMPLATE_PACKAGE && packageName.length < 128) {
                    for (i in 0 until 128) buf.putChar(nameAt + 2 * i, packageName.getOrElse(i) { '\u0000' })
                }
            }
            pos += size
        }
        return out
    }

    /**
     * Minimal zip writer that 4-byte-aligns STORED entries like zipalign does, by padding the
     * local header's extra field (extra record id 0xd935, the one zipalign/apksig use).
     * Deflated data is compressed up front, so no data descriptors are needed.
     */
    private class AlignedZipWriter(private val out: OutputStream) {
        private class CentralRecord(
            val name: ByteArray, val flags: Int, val method: Int, val crc: Long,
            val compressedSize: Int, val size: Int, val offset: Int,
        )

        private val records = ArrayList<CentralRecord>()
        private var offset = 0

        fun addStored(name: String, data: ByteArray, alignment: Int) {
            val nameBytes = name.toByteArray(Charsets.UTF_8)
            // Extra record: id (2) + size (2) + alignment (2) + zero padding.
            val base = offset + LOCAL_HEADER_SIZE + nameBytes.size + 6
            val padding = (alignment - base % alignment) % alignment
            val extra = ByteBuffer.allocate(6 + padding).order(ByteOrder.LITTLE_ENDIAN)
                .putShort(ALIGNMENT_EXTRA_ID.toShort())
                .putShort((2 + padding).toShort())
                .putShort(alignment.toShort())
                .array()
            writeEntry(nameBytes, ZipEntry.STORED, data, data, extra)
        }

        fun addDeflated(name: String, data: ByteArray) {
            val deflater = Deflater(Deflater.BEST_COMPRESSION, true)
            val compressed = try {
                deflater.setInput(data)
                deflater.finish()
                val bos = ByteArrayOutputStream(data.size / 2 + 64)
                val chunk = ByteArray(8192)
                while (!deflater.finished()) bos.write(chunk, 0, deflater.deflate(chunk))
                bos.toByteArray()
            } finally {
                deflater.end()
            }
            writeEntry(name.toByteArray(Charsets.UTF_8), ZipEntry.DEFLATED, data, compressed, ByteArray(0))
        }

        private fun writeEntry(name: ByteArray, method: Int, data: ByteArray, payload: ByteArray, extra: ByteArray) {
            val crc = CRC32().apply { update(data) }.value
            val flags = if (name.any { it < 0 }) UTF8_NAME_FLAG else 0
            val header = ByteBuffer.allocate(LOCAL_HEADER_SIZE).order(ByteOrder.LITTLE_ENDIAN)
                .putInt(0x04034b50)
                .putShort(versionFor(method))
                .putShort(flags.toShort())
                .putShort(method.toShort())
                .putShort(DOS_TIME)
                .putShort(DOS_DATE)
                .putInt(crc.toInt())
                .putInt(payload.size)
                .putInt(data.size)
                .putShort(name.size.toShort())
                .putShort(extra.size.toShort())
                .array()
            records += CentralRecord(name, flags, method, crc, payload.size, data.size, offset)
            write(header)
            write(name)
            write(extra)
            write(payload)
        }

        fun finish() {
            val cdStart = offset
            for (r in records) {
                val cd = ByteBuffer.allocate(CENTRAL_HEADER_SIZE).order(ByteOrder.LITTLE_ENDIAN)
                    .putInt(0x02014b50)
                    .putShort(versionFor(r.method)) // version made by (MS-DOS)
                    .putShort(versionFor(r.method)) // version needed
                    .putShort(r.flags.toShort())
                    .putShort(r.method.toShort())
                    .putShort(DOS_TIME)
                    .putShort(DOS_DATE)
                    .putInt(r.crc.toInt())
                    .putInt(r.compressedSize)
                    .putInt(r.size)
                    .putShort(r.name.size.toShort())
                    .putShort(0) // extra length
                    .putShort(0) // comment length
                    .putShort(0) // disk number
                    .putShort(0) // internal attributes
                    .putInt(0) // external attributes
                    .putInt(r.offset)
                    .array()
                write(cd)
                write(r.name)
            }
            val cdSize = offset - cdStart
            val eocd = ByteBuffer.allocate(22).order(ByteOrder.LITTLE_ENDIAN)
                .putInt(0x06054b50)
                .putShort(0).putShort(0)
                .putShort(records.size.toShort()).putShort(records.size.toShort())
                .putInt(cdSize)
                .putInt(cdStart)
                .putShort(0)
                .array()
            write(eocd)
            out.flush()
        }

        private fun write(bytes: ByteArray) {
            out.write(bytes)
            offset += bytes.size
        }

        private fun versionFor(method: Int): Short = if (method == ZipEntry.DEFLATED) 20 else 10

        companion object {
            const val LOCAL_HEADER_SIZE = 30
            const val CENTRAL_HEADER_SIZE = 46
            const val ALIGNMENT_EXTRA_ID = 0xd935
            const val UTF8_NAME_FLAG = 0x0800

            // 1981-01-01 00:00:00, the fixed timestamp AGP uses for reproducible APKs.
            const val DOS_TIME: Short = 0
            const val DOS_DATE: Short = (((1981 - 1980) shl 9) or (1 shl 5) or 1).toShort()
        }
    }
}
