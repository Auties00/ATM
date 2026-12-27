package it.atm.app.data.local

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipOutputStream

class ArtworkArchiveTest {
    @get:Rule val temp = TemporaryFolder()

    private fun zip(vararg entries: Pair<String, ByteArray>): ByteArray =
        ByteArrayOutputStream().also { bytes ->
            ZipOutputStream(bytes).use { zip ->
                entries.forEach { (name, content) ->
                    zip.putNextEntry(ZipEntry(name))
                    zip.write(content)
                }
            }
        }.toByteArray()

    private fun extract(
        archive: ByteArray,
        target: File = temp.newFolder(),
        isUsable: (ArtworkFile, File) -> Boolean = { _, _ -> true }
    ) = ArtworkArchive.extract(temp.newFile().apply { writeBytes(archive) }, target, isUsable)

    private val logo = "assets/flutter_assets/assets/images/atm_logo.png" to "logo".toByteArray()

    @Test
    fun `finds files in any folder and ignores the rest`() {
        val target = temp.newFolder()
        val found = extract(
            zip(
                logo,
                "DINPRO-BOLD.otf" to "bold".toByteArray(),
                "__MACOSX/._missing_avatar.png" to byteArrayOf(1),
                "../atm_logo_old.png" to byteArrayOf(1),
                "missing_avatar.svg" to byteArrayOf(1)
            ),
            target
        )
        assertEquals(setOf(ArtworkFile.LOGO, ArtworkFile.DIN_BOLD), found)
        assertEquals("logo", File(target, "LOGO").readText())
        assertEquals(setOf("LOGO", "DIN_BOLD"), target.list()?.toSet())
    }

    @Test
    fun `looks inside a bundle of APKs`() {
        val target = temp.newFolder()
        val bundle = zip("config.en.apk" to zip("a.txt" to byteArrayOf(1)), "base.apk" to zip(logo))
        assertEquals(setOf(ArtworkFile.LOGO), extract(bundle, target))
        assertEquals(listOf("LOGO"), target.list()?.toList())
    }

    @Test
    fun `leaves out unusable and oversized files`() {
        val target = temp.newFolder()
        val archive = zip(logo, "missing_avatar.png" to ByteArray(9 * 1024 * 1024))
        assertEquals(emptySet<ArtworkFile>(), extract(archive, target) { file, _ -> file != ArtworkFile.LOGO })
        assertEquals(emptyList<String>(), target.list()?.toList())
    }

    @Test
    fun `rejects a file that is not a zip`() {
        assertThrows(ZipException::class.java) { extract("not a zip".toByteArray()) }
    }
}
