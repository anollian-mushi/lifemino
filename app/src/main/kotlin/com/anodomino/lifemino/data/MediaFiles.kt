package com.anodomino.lifemino.data

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.webkit.MimeTypeMap
import com.anodomino.lifemino.core.Crypto
import com.anodomino.lifemino.core.InputProblem
import java.io.File
import java.io.InputStream
import java.security.DigestInputStream
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Photos, videos and recordings, copied into the app and named after their content. */
class MediaFiles(private val context: Context) {
    val folder = File(context.filesDir, "media").apply { mkdirs() }
    private val incoming = File(context.cacheDir, "incoming").apply { mkdirs() }

    fun file(media: Media) = File(folder, media.fileName)

    /** Where the camera or the recorder may write. */
    fun newFile(extension: String) = File(incoming, "${newId()}.$extension")

    suspend fun add(uri: Uri, owner: String, ownerId: String): Media = withContext(Dispatchers.IO) {
        val mime = context.contentResolver.getType(uri) ?: MimeTypeMap.getSingleton()
            .getMimeTypeFromExtension(MimeTypeMap.getFileExtensionFromUrl(uri.toString()).lowercase()).orEmpty()
        val type = when { mime.startsWith("image/") -> Media.PHOTO; mime.startsWith("video/") -> Media.VIDEO; mime.startsWith("audio/") -> Media.AUDIO
            else -> throw InputProblem("Lifemino can keep photos, videos and recordings, but not this kind of file.") }
        val extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)?.takeIf { e -> e.all { it.isLetterOrDigit() } } ?: "bin"
        val input = context.contentResolver.openInputStream(uri) ?: throw InputProblem("This file could not be opened.")
        input.use { store(it, type, extension, owner, ownerId) }
    }

    /** A copy of the user's own PDF. */
    suspend fun addPdf(uri: Uri, bookId: String): Media = withContext(Dispatchers.IO) {
        val input = context.contentResolver.openInputStream(uri) ?: throw InputProblem("This file could not be opened.")
        input.use { store(it, Media.PDF, "pdf", Media.BOOK, bookId) }
    }

    suspend fun add(file: File, type: String, owner: String, ownerId: String): Media = withContext(Dispatchers.IO) {
        file.inputStream().use { store(it, type, file.extension, owner, ownerId) }.also { file.delete() }
    }

    private fun store(input: InputStream, type: String, extension: String, owner: String, ownerId: String): Media {
        val part = newFile("part")
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            part.outputStream().use { out -> DigestInputStream(input, digest).copyTo(out, 1 shl 16); out.fd.sync() }
            if (part.length() == 0L) throw InputProblem("This file is empty.")
            val media = Media(owner = owner, ownerId = ownerId, type = type, sha256 = Crypto.hex(digest.digest()), extension = extension,
                size = part.length(), durationMs = if (type == Media.PHOTO || type == Media.PDF) null else duration(part))
            val target = file(media)
            if (!target.exists() && !part.renameTo(target)) part.copyTo(target)
            return media
        } finally { part.delete() }
    }

    private fun duration(file: File): Long? = runCatching {
        val reader = MediaMetadataRetriever()
        try { reader.setDataSource(file.path); reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLong() } finally { reader.release() }
    }.getOrNull()

    /** Removes files that nothing refers to any more. Recent ones may belong to an entry being written. */
    fun clean(inUse: Set<String>, olderThanMillis: Long = 24 * 3600_000L) {
        val limit = System.currentTimeMillis() - olderThanMillis
        folder.listFiles().orEmpty().filter { it.name !in inUse && it.lastModified() < limit }.forEach { it.delete() }
        incoming.listFiles().orEmpty().filter { it.lastModified() < limit }.forEach { it.delete() }
    }
}
