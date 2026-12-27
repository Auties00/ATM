package it.atm.app.data.local

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Typeface
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.AndroidFont
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontLoadingStrategy
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import dagger.hilt.android.qualifiers.ApplicationContext
import it.atm.app.data.local.ArtworkArchive.copyTo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** Imported look of the pass page. Anything missing falls back to the app's own design. */
data class PassArtwork(
    val cardBackground: ImageBitmap? = null,
    val logo: ImageBitmap? = null,
    val missingAvatar: ImageBitmap? = null,
    val contactlessHowTo: File? = null,
    val qrHowTo: File? = null,
    val headingFont: FontFamily = FontFamily.Default,
    val bodyFont: FontFamily = FontFamily.Default,
    val fileCount: Int = 0
)

/**
 * A font that is already in memory. Compose opens file fonts only when it first draws them, and
 * crashes if the file was removed in the meantime.
 */
private class LoadedFont(
    private val typeface: Typeface,
    override val weight: FontWeight
) : AndroidFont(FontLoadingStrategy.Blocking, Loader, FontVariation.Settings()) {
    override val style = FontStyle.Normal

    private object Loader : TypefaceLoader {
        override fun loadBlocking(context: Context, font: AndroidFont) =
            (font as LoadedFont).typeface

        override suspend fun awaitLoad(context: Context, font: AndroidFont) =
            loadBlocking(context, font)
    }
}

/** An import that failed for a reason worth showing to the user. */
class ArtworkImportException(message: String) : IOException(message)

/**
 * Keeps the official artwork and fonts the user imported. They are not ours to distribute, so the
 * app ships without them.
 */
@Singleton
class PassArtworkStore @Inject constructor(@ApplicationContext private val context: Context) {
    private val directory = File(context.filesDir, "pass_artwork")
    private val mutex = Mutex()

    private val _artwork = MutableStateFlow(PassArtwork())
    val artwork: StateFlow<PassArtwork> = _artwork.asStateFlow()

    init {
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            mutex.withLock { _artwork.value = load() }
        }
    }

    /**
     * Adds the artwork found in the archive at [uri] and returns how many files that was. Files
     * imported earlier stay unless the archive has a newer copy.
     */
    suspend fun import(uri: Uri): Int = withContext(Dispatchers.IO) {
        mutex.withLock {
            val work = File(context.cacheDir, "artwork_import")
            try {
                work.deleteRecursively()
                val staging = File(work, "files").apply { mkdirs() }
                val archive = File(work, "archive.zip")
                val isCopied = context.contentResolver.openInputStream(uri)
                    ?.use { it.copyTo(archive, MAX_ARCHIVE_BYTES) }
                    ?: throw ArtworkImportException("Could not open the selected file")
                if (!isCopied) throw ArtworkImportException("The selected file is too large")

                val found = ArtworkArchive.extract(archive, staging, ::isUsable)
                directory.mkdirs()
                found.forEach { artwork ->
                    if (!File(staging, artwork.name).renameTo(fileOf(artwork))) {
                        throw IOException("Could not save the artwork")
                    }
                }
                found.size
            } finally {
                work.deleteRecursively()
                _artwork.value = load()
            }
        }
    }

    suspend fun remove() = withContext(Dispatchers.IO) {
        mutex.withLock {
            directory.deleteRecursively()
            _artwork.value = PassArtwork()
        }
    }

    private fun fileOf(artwork: ArtworkFile) = File(directory, artwork.name)

    private fun isUsable(artwork: ArtworkFile, file: File): Boolean =
        if (artwork.isFont) loadTypeface(file) != null else decode(file) != null

    private fun loadTypeface(file: File): Typeface? =
        try {
            Typeface.Builder(file).build()
        } catch (_: RuntimeException) {
            null
        }

    private fun load(): PassArtwork {
        val files = ArtworkFile.entries.associateWith(::fileOf).filterValues { it.isFile }
        fun image(artwork: ArtworkFile) = files[artwork]?.let(::decode)
        fun family(vararg fonts: Pair<ArtworkFile, FontWeight>): FontFamily {
            val available = fonts.mapNotNull { (artwork, weight) ->
                files[artwork]?.let(::loadTypeface)?.let { LoadedFont(it, weight) }
            }
            return if (available.isEmpty()) FontFamily.Default else FontFamily(available)
        }
        return PassArtwork(
            cardBackground = image(ArtworkFile.CARD_BACKGROUND),
            logo = image(ArtworkFile.LOGO),
            missingAvatar = image(ArtworkFile.MISSING_AVATAR),
            contactlessHowTo = files[ArtworkFile.CONTACTLESS_HOW_TO],
            qrHowTo = files[ArtworkFile.QR_HOW_TO],
            headingFont = family(
                ArtworkFile.DIN_MEDIUM to FontWeight.Medium,
                ArtworkFile.DIN_BOLD to FontWeight.Bold
            ),
            bodyFont = family(
                ArtworkFile.GENERAL_SANS_REGULAR to FontWeight.Normal,
                ArtworkFile.GENERAL_SANS_MEDIUM to FontWeight.Medium,
                ArtworkFile.GENERAL_SANS_SEMIBOLD to FontWeight.SemiBold
            ),
            fileCount = files.size
        )
    }

    /** Null when the file is not an image. Large ones are scaled down to about the screen width. */
    private fun decode(file: File): ImageBitmap? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, options)
        if (options.outWidth <= 0 || options.outHeight <= 0) return null
        val longestSide = maxOf(options.outWidth, options.outHeight)
        options.inSampleSize = 1
        while (longestSide / options.inSampleSize > MAX_IMAGE_SIDE) options.inSampleSize *= 2
        options.inJustDecodeBounds = false
        return BitmapFactory.decodeFile(file.path, options)?.asImageBitmap()
    }

    private companion object {
        const val MAX_ARCHIVE_BYTES = 600L * 1024 * 1024
        const val MAX_IMAGE_SIDE = 2048
    }
}
