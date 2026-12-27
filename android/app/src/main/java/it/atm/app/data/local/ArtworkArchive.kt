package it.atm.app.data.local

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipFile

/** Official files the pass page can use, named as they are in the official app. */
enum class ArtworkFile(val stem: String, val isFont: Boolean = false) {
    CARD_BACKGROUND("atm_card_digital_V2"),
    LOGO("atm_logo"),
    MISSING_AVATAR("missing_avatar"),
    CONTACTLESS_HOW_TO("atm_contactless_how_to"),
    QR_HOW_TO("atm_qr_code_how_to"),
    DIN_MEDIUM("DinPro-Medium", isFont = true),
    DIN_BOLD("DinPro-Bold", isFont = true),
    GENERAL_SANS_REGULAR("GeneralSans-Regular", isFont = true),
    GENERAL_SANS_MEDIUM("GeneralSans-Medium", isFont = true),
    GENERAL_SANS_SEMIBOLD("GeneralSans-Semibold", isFont = true);

    internal fun matches(entryName: String): Boolean {
        val name = entryName.substringAfterLast('/')
        return name.substringBeforeLast('.').equals(stem, ignoreCase = true) &&
            name.substringAfterLast('.', "").lowercase() in if (isFont) FONT_TYPES else IMAGE_TYPES
    }

    private companion object {
        val FONT_TYPES = setOf("otf", "ttf")
        val IMAGE_TYPES = setOf("png", "webp", "jpg", "jpeg")
    }
}

/** Finds [ArtworkFile]s in a zip, an APK, or a bundle of APKs such as .xapk and .apks. */
object ArtworkArchive {
    private const val MAX_FILE_BYTES = 8L * 1024 * 1024
    private const val MAX_APK_BYTES = 400L * 1024 * 1024

    /**
     * Copies the files that pass [isUsable] into [target], each named after its [ArtworkFile].
     * Throws [IOException] when [archive] is not a readable zip.
     */
    fun extract(
        archive: File,
        target: File,
        isUsable: (ArtworkFile, File) -> Boolean
    ): Set<ArtworkFile> = extract(archive, target, isUsable, searchInnerApks = true)

    private fun extract(
        archive: File,
        target: File,
        isUsable: (ArtworkFile, File) -> Boolean,
        searchInnerApks: Boolean
    ): Set<ArtworkFile> = ZipFile(archive).use { zip ->
        val entries = zip.entries().asSequence().filterNot { it.isDirectory }.toList()
        val found = ArtworkFile.entries.filterTo(mutableSetOf()) { artwork ->
            entries.filter { artwork.matches(it.name) }.any { entry ->
                val file = File(target, artwork.name)
                val isCopied = zip.getInputStream(entry).use { it.copyTo(file, MAX_FILE_BYTES) }
                (isCopied && isUsable(artwork, file)).also { if (!it) file.delete() }
            }
        }
        if (found.isNotEmpty() || !searchInnerApks) return@use found

        entries.filter { it.name.endsWith(".apk", ignoreCase = true) }
            // The artwork is in the base APK; the others only hold code or translations.
            .sortedByDescending { it.size }
            .firstNotNullOfOrNull { entry ->
                val apk = File(target, "inner.apk")
                try {
                    val isCopied = zip.getInputStream(entry).use { it.copyTo(apk, MAX_APK_BYTES) }
                    if (!isCopied) null
                    else extract(apk, target, isUsable, searchInnerApks = false).ifEmpty { null }
                } finally {
                    apk.delete()
                }
            }
            .orEmpty()
    }

    /** False when the stream is longer than [limit], whatever size the zip claims. */
    internal fun InputStream.copyTo(file: File, limit: Long): Boolean {
        file.outputStream().use { output ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            var total = 0L
            while (true) {
                val count = read(buffer)
                if (count < 0) return true
                total += count
                if (total > limit) return false
                output.write(buffer, 0, count)
            }
        }
    }
}
