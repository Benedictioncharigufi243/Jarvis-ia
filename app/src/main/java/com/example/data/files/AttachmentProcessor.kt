package com.example.data.files

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Xml
import com.example.data.model.AttachmentDraft
import com.example.data.model.ProcessedPart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.charset.Charset
import java.util.UUID
import java.util.zip.ZipInputStream

object AttachmentProcessor {
    const val MAX_ATTACHMENTS = 5
    const val MAX_SINGLE_FILE_BYTES = 10L * 1024L * 1024L
    const val MAX_TOTAL_ATTACHMENTS_BYTES = 20L * 1024L * 1024L
    private const val MAX_ZIP_ENTRIES = 12
    private const val MAX_ZIP_UNCOMPRESSED_BYTES = 15L * 1024L * 1024L
    private const val MAX_ZIP_PDFS = 4

    private val TEXT_EXTENSIONS = setOf(
        ".txt", ".md", ".markdown", ".csv", ".tsv", ".json", ".xml", ".html", ".htm",
        ".css", ".scss", ".js", ".jsx", ".mjs", ".cjs", ".ts", ".tsx", ".py", ".java",
        ".kt", ".kts", ".c", ".cpp", ".h", ".go", ".rs", ".rb", ".php", ".sql", ".yaml",
        ".yml", ".toml", ".ini", ".log", ".sh", ".bash", ".env",
    )

    private val IMAGE_MIME_BY_EXT = mapOf(
        ".png" to "image/png",
        ".jpg" to "image/jpeg",
        ".jpeg" to "image/jpeg",
        ".webp" to "image/webp",
        ".gif" to "image/gif",
    )

    suspend fun processPickedUris(
        context: Context,
        uris: List<Uri>,
        existingAttachments: List<AttachmentDraft>,
    ): Result<List<AttachmentDraft>> = withContext(Dispatchers.IO) {
        try {
            if (uris.isEmpty()) return@withContext Result.success(emptyList())
            if (existingAttachments.size + uris.size > MAX_ATTACHMENTS) {
                return@withContext Result.failure(
                    IllegalArgumentException("Maximum $MAX_ATTACHMENTS fichiers joints par message.")
                )
            }

            var runningBytes = existingAttachments.sumOf { it.sizeBytes }
            val resultList = mutableListOf<AttachmentDraft>()
            val resolver = context.contentResolver

            for (uri in uris) {
                val (rawName, reportedSize) = queryDisplayNameAndSize(context, uri)
                val name = sanitizeFileName(rawName)
                val mimeType = (resolver.getType(uri) ?: "").lowercase()

                if (reportedSize > MAX_SINGLE_FILE_BYTES) {
                    return@withContext Result.failure(
                        IllegalArgumentException("Le fichier \"$name\" dépasse la limite de 10 Mo.")
                    )
                }

                val bytes = resolver.openInputStream(uri)?.use { input ->
                    readBoundedBytes(input, MAX_SINGLE_FILE_BYTES)
                } ?: return@withContext Result.failure(
                    IllegalArgumentException("Impossible de lire \"$name\".")
                )

                if (bytes.isEmpty()) {
                    return@withContext Result.failure(
                        IllegalArgumentException("Le fichier \"$name\" est vide.")
                    )
                }

                val fileSize = bytes.size.toLong()
                runningBytes += fileSize
                if (runningBytes > MAX_TOTAL_ATTACHMENTS_BYTES) {
                    return@withContext Result.failure(
                        IllegalArgumentException("La taille totale des fichiers joints dépasse 20 Mo.")
                    )
                }

                val draft = buildAttachmentDraft(name, mimeType, bytes)
                    ?: return@withContext Result.failure(
                        IllegalArgumentException("Type de fichier non supporté pour \"$name\".")
                    )
                resultList.add(draft)
            }

            Result.success(resultList)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes < 1024L) return "$bytes o"
        if (bytes < 1024L * 1024L) return "${(bytes / 1024L).coerceAtLeast(1)} Ko"
        return String.format("%.1f Mo", bytes.toDouble() / (1024.0 * 1024.0))
    }

    private fun buildAttachmentDraft(
        name: String,
        mimeType: String,
        bytes: ByteArray,
    ): AttachmentDraft? {
        val ext = extensionOf(name)
        val id = "${name}_${bytes.size}_${UUID.randomUUID().toString().take(8)}"

        if (ext == ".zip" || mimeType == "application/zip" || mimeType == "application/x-zip-compressed") {
            val zipParts = processZipArchive(name, bytes)
            return AttachmentDraft(
                id = id,
                name = name,
                mimeType = "application/zip",
                sizeBytes = bytes.size.toLong(),
                parts = zipParts,
            )
        }

        if (ext == ".pdf" || mimeType == "application/pdf") {
            return AttachmentDraft(
                id = id,
                name = name,
                mimeType = "application/pdf",
                sizeBytes = bytes.size.toLong(),
                parts = listOf(
                    ProcessedPart.TextPart("[Document PDF joint : $name]"),
                    ProcessedPart.InlineBytesPart(bytes, "application/pdf"),
                ),
            )
        }

        if (ext == ".docx" || mimeType == "application/vnd.openxmlformats-officedocument.wordprocessingml.document") {
            val extracted = extractDocxText(bytes).take(40_000)
            return AttachmentDraft(
                id = id,
                name = name,
                mimeType = mimeType.ifEmpty { "application/vnd.openxmlformats-officedocument.wordprocessingml.document" },
                sizeBytes = bytes.size.toLong(),
                parts = listOf(
                    ProcessedPart.TextPart(
                        "[Document Word joint : $name]\n${extracted.ifEmpty { "(document vide)" }}"
                    )
                ),
            )
        }

        if (ext == ".doc" || mimeType == "application/msword") {
            val extracted = extractReadableLegacyDocText(bytes)
            val fallbackMsg = extracted.ifEmpty {
                "(Format .doc binaire ancien sans texte extractible — convertissez en .docx ou .pdf pour une lecture complète.)"
            }
            return AttachmentDraft(
                id = id,
                name = name,
                mimeType = "application/msword",
                sizeBytes = bytes.size.toLong(),
                parts = listOf(
                    ProcessedPart.TextPart("[Document Word .doc joint : $name]\n$fallbackMsg")
                ),
            )
        }

        if (mimeType.startsWith("image/") || ext in IMAGE_MIME_BY_EXT) {
            val resolvedMime = IMAGE_MIME_BY_EXT[ext]
                ?: if (mimeType.startsWith("image/")) mimeType else "image/png"
            val preview = decodeThumbnail(bytes)
            return AttachmentDraft(
                id = id,
                name = name,
                mimeType = resolvedMime,
                sizeBytes = bytes.size.toLong(),
                previewBitmap = preview,
                parts = listOf(
                    ProcessedPart.TextPart("[Image jointe : $name]"),
                    ProcessedPart.InlineBytesPart(bytes, resolvedMime),
                ),
            )
        }

        if (mimeType.startsWith("text/") || ext in TEXT_EXTENSIONS || bytes.size <= 2 * 1024 * 1024) {
            val text = bytes.toString(Charsets.UTF_8).replace("\u0000", "").trim().take(40_000)
            return AttachmentDraft(
                id = id,
                name = name,
                mimeType = mimeType.ifEmpty { "text/plain" },
                sizeBytes = bytes.size.toLong(),
                parts = listOf(
                    ProcessedPart.TextPart(
                        "[Fichier joint : $name]\n${text.ifEmpty { "(fichier vide)" }}"
                    )
                ),
            )
        }

        return null
    }

    private fun processZipArchive(zipName: String, zipBytes: ByteArray): List<ProcessedPart> {
        val parts = mutableListOf<ProcessedPart>()
        val manifest = mutableListOf<String>()
        var extractedBytes = 0L
        var processedEntries = 0
        var pdfCount = 0
        var totalEntries = 0

        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    val normalized = entry.name.replace('\\', '/')
                    val skip = normalized.startsWith("__MACOSX/") ||
                        normalized.contains("/__MACOSX/") ||
                        normalized.endsWith(".DS_Store") ||
                        normalized.contains("node_modules/") ||
                        normalized.contains(".git/")

                    if (!skip) {
                        totalEntries += 1
                        val safeEntryPath = normalized.replace("../", "")
                        if (processedEntries >= MAX_ZIP_ENTRIES) {
                            manifest.add("- $safeEntryPath (ignoré : limite de $MAX_ZIP_ENTRIES fichiers atteinte)")
                        } else {
                            val remaining = (MAX_ZIP_UNCOMPRESSED_BYTES - extractedBytes).coerceAtLeast(0L)
                            val innerBytes = readEntryBounded(zis, remaining)
                            if (innerBytes == null) {
                                manifest.add("- $safeEntryPath (ignoré : limite de taille décompressée atteinte)")
                            } else {
                                extractedBytes += innerBytes.size.toLong()
                                processedEntries += 1
                                val ext = extensionOf(safeEntryPath)
                                val sizeKb = (innerBytes.size / 1024).coerceAtLeast(1)

                                when {
                                    ext == ".pdf" -> {
                                        if (pdfCount < MAX_ZIP_PDFS && innerBytes.size <= 8 * 1024 * 1024) {
                                            pdfCount += 1
                                            parts.add(ProcessedPart.TextPart("[PDF extrait du ZIP \"$zipName\" : $safeEntryPath]"))
                                            parts.add(ProcessedPart.InlineBytesPart(innerBytes, "application/pdf"))
                                            manifest.add("- $safeEntryPath ($sizeKb Ko, PDF analysé)")
                                        } else {
                                            manifest.add("- $safeEntryPath ($sizeKb Ko, PDF non transmis : quota atteint)")
                                        }
                                    }
                                    ext == ".docx" -> {
                                        val docText = extractDocxText(innerBytes).take(25_000)
                                        parts.add(
                                            ProcessedPart.TextPart(
                                                "[Document Word extrait du ZIP \"$zipName\" : $safeEntryPath]\n${docText.ifEmpty { "(document vide)" }}"
                                            )
                                        )
                                        manifest.add("- $safeEntryPath ($sizeKb Ko, Word extrait)")
                                    }
                                    ext in IMAGE_MIME_BY_EXT && innerBytes.size <= 5 * 1024 * 1024 -> {
                                        val imgMime = IMAGE_MIME_BY_EXT[ext] ?: "image/png"
                                        parts.add(ProcessedPart.TextPart("[Image extraite du ZIP \"$zipName\" : $safeEntryPath]"))
                                        parts.add(ProcessedPart.InlineBytesPart(innerBytes, imgMime))
                                        manifest.add("- $safeEntryPath ($sizeKb Ko, image analysée)")
                                    }
                                    ext in TEXT_EXTENSIONS || innerBytes.size <= 64 * 1024 -> {
                                        val text = innerBytes.toString(Charsets.UTF_8)
                                            .replace("\u0000", "")
                                            .trim()
                                            .take(20_000)
                                        if (text.isNotEmpty()) {
                                            parts.add(
                                                ProcessedPart.TextPart(
                                                    "[Fichier extrait du ZIP \"$zipName\" : $safeEntryPath]\n$text"
                                                )
                                            )
                                            manifest.add("- $safeEntryPath ($sizeKb Ko, texte extrait)")
                                        } else {
                                            manifest.add("- $safeEntryPath ($sizeKb Ko, format binaire non textuel)")
                                        }
                                    }
                                    else -> {
                                        manifest.add("- $safeEntryPath ($sizeKb Ko, format binaire non textuel)")
                                    }
                                }
                            }
                        }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        val header = "Archive ZIP \"$zipName\" ($totalEntries fichier${if (totalEntries > 1) "s" else ""} détecté${if (totalEntries > 1) "s" else ""}) :"
        return listOf(ProcessedPart.TextPart((listOf(header) + manifest).joinToString("\n"))) + parts
    }

    private fun extractDocxText(docxBytes: ByteArray): String {
        return try {
            var documentXml: ByteArray? = null
            ZipInputStream(ByteArrayInputStream(docxBytes)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory && entry.name.equals("word/document.xml", ignoreCase = true)) {
                        documentXml = readEntryBounded(zis, 4L * 1024L * 1024L)
                        break
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
            val xmlBytes = documentXml ?: return ""
            val parser = Xml.newPullParser()
            parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")
            val sb = StringBuilder()
            var eventType = parser.eventType
            while (eventType != XmlPullParser.END_DOCUMENT) {
                when (eventType) {
                    XmlPullParser.START_TAG -> {
                        if (parser.name == "tab") sb.append('\t')
                        else if (parser.name == "br") sb.append('\n')
                    }
                    XmlPullParser.TEXT -> sb.append(parser.text)
                    XmlPullParser.END_TAG -> {
                        if (parser.name == "p") sb.append('\n')
                    }
                }
                eventType = parser.next()
            }
            sb.toString().replace(Regex("\n{3,}"), "\n\n").trim()
        } catch (_: Exception) {
            ""
        }
    }

    private fun extractReadableLegacyDocText(bytes: ByteArray): String {
        val decoded = String(bytes, Charset.forName("ISO-8859-1"))
        val regex = Regex("[A-Za-zÀ-ÿ0-9.,;:'\"!?()\\-\\s]{6,}")
        return regex.findAll(decoded)
            .map { it.value }
            .joinToString(" ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(30_000)
    }

    private fun decodeThumbnail(bytes: ByteArray): Bitmap? {
        return try {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            val maxDim = maxOf(opts.outWidth, opts.outHeight)
            val sample = if (maxDim > 512) (maxDim / 512).coerceAtLeast(1) else 1
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
        } catch (_: Exception) {
            null
        }
    }

    private fun readBoundedBytes(input: java.io.InputStream, maxBytes: Long): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0L
        while (true) {
            val read = input.read(buf)
            if (read <= 0) break
            total += read
            if (total > maxBytes) {
                throw IllegalArgumentException("Le fichier dépasse la limite de 10 Mo.")
            }
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }

    private fun readEntryBounded(zis: ZipInputStream, maxBytes: Long): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(4096)
        var total = 0L
        while (true) {
            val read = zis.read(buf)
            if (read <= 0) break
            total += read
            if (total > maxBytes) return null
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }

    private fun queryDisplayNameAndSize(context: Context, uri: Uri): Pair<String, Long> {
        var name = uri.lastPathSegment ?: "fichier"
        var size = -1L
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIdx >= 0) {
                    cursor.getString(nameIdx)?.let { name = it }
                }
                if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                    size = cursor.getLong(sizeIdx)
                }
            }
        }
        return name to size
    }

    private fun sanitizeFileName(raw: String): String {
        val base = raw.substringAfterLast('/').substringAfterLast('\\').trim()
        val cleaned = base.replace(Regex("[^\\w.\\- ()]"), "_").take(120)
        return cleaned.ifEmpty { "fichier" }
    }

    private fun extensionOf(name: String): String {
        val dot = name.lastIndexOf('.')
        return if (dot >= 0) name.substring(dot).lowercase() else ""
    }
}
