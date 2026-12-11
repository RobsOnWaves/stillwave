package app.stillwave.audio

import android.net.Uri
import android.provider.OpenableColumns
import app.stillwave.StillwaveApp
import app.stillwave.data.MAX_MULTITRACK_DURATION_MS
import app.stillwave.data.Recording
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Copies the selected document into private storage so tracks survive revocation or deletion at source. */
internal object AudioImport {
    private const val MAX_BYTES = 512L * 1024 * 1024
    private const val RESERVE = 16L * 1024 * 1024

    suspend fun save(app: StillwaveApp, uri: Uri): Recording = withContext(Dispatchers.IO) {
        app.ready.await()
        val context = currentCoroutineContext()
        val resolver = app.contentResolver
        val title = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0)?.substringBeforeLast('.')?.trim()?.take(160) else null
        }?.takeIf { it.isNotBlank() } ?: "Imported audio"
        val id = UUID.randomUUID().toString()
        val directory = app.recordingsDir.apply { check(isDirectory || mkdirs()) { "Could not open recording storage" } }
        val original = File(directory, "$id.import-input")
        val decoded = File(directory, "$id.import-output")
        val destination = File(directory, "$id.wav")
        var saved = false
        try {
            val free = (directory.usableSpace - RESERVE).coerceAtMost(MAX_BYTES)
            check(free > 0) { "Not enough free storage" }
            val source = checkNotNull(resolver.openInputStream(uri)) { "Could not open the chosen file" }
            source.use { input ->
                FileOutputStream(original).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var size = 0L
                    while (true) {
                        context.ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        size += count
                        require(size <= free) { "File exceeds the available storage or size limit" }
                        output.write(buffer, 0, count)
                    }
                    output.fd.sync()
                }
            }
            val direct = runCatching { WavFile.info(original) }.getOrNull()
            val output = if (direct != null) original else {
                val limit = (directory.usableSpace - RESERVE).coerceAtMost(MAX_BYTES)
                check(limit > 0) { "Not enough free storage to decode audio" }
                AacFile.decodeImport(original, decoded, limit) { context.ensureActive() }
                decoded
            }
            val info = direct ?: WavFile.info(output)
            require(info.durationMs in 1..MAX_MULTITRACK_DURATION_MS) { "Audio must be non-empty and no longer than six hours" }
            val recording = Recording(id = id, title = title, createdAt = System.currentTimeMillis(),
                durationMs = info.durationMs, fileName = destination.name, sampleRate = info.rate,
                channels = info.channels, pcmEncoding = info.encoding.name)
            context.ensureActive()
            withContext(NonCancellable) {
                check(output.renameTo(destination)) { "Could not save imported audio" }
                app.repository.add(recording)
                saved = true
            }
            recording
        } finally {
            original.delete()
            decoded.delete()
            if (!saved) destination.delete()
        }
    }
}
