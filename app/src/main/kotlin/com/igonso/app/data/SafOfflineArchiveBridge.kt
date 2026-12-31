package com.igonso.app.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class SafSyncReport(
    val exported: Int = 0,
    val skipped: Int = 0,
    val failed: Int = 0,
)

/**
 * Pure Android SDK SAF (`DocumentsContract`) bridge for custom offline archive directory:
 * - Creates `.nomedia` inside the selected user folder so Android MediaStore never exposes manga in Photos
 * - Incrementally syncs completed offline galleries as `.cbz` archives into the custom folder
 * - Restores `.cbz`/`.zip` archives from the custom folder back into the offline library (e.g., after reinstall)
 */
object SafOfflineArchiveBridge {

    fun formatReadableTreeLabel(treeUriString: String): String {
        if (treeUriString.isBlank()) return "默认应用目录"
        return runCatching {
            val uri = Uri.parse(treeUriString)
            val docId = DocumentsContract.getTreeDocumentId(uri)
            docId.substringAfter(':').ifBlank { docId }
        }.getOrDefault("自定义目录")
    }

    private fun listChildFiles(context: Context, treeUri: Uri): Map<String, Pair<Uri, Long>> {
        val resolver = context.contentResolver
        val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, treeDocId)
        val out = LinkedHashMap<String, Pair<Uri, Long>>()
        resolver.query(
            childrenUri,
            arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_SIZE,
            ),
            null,
            null,
            null,
        )?.use { cursor ->
            val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
            while (cursor.moveToNext()) {
                val docId = if (idIdx >= 0) cursor.getString(idIdx) else null
                val name = if (nameIdx >= 0) cursor.getString(nameIdx) else null
                val size = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx) else 0L
                if (!docId.isNullOrBlank() && !name.isNullOrBlank()) {
                    val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                    out[name] = docUri to size
                }
            }
        }
        return out
    }

    suspend fun ensureNomediaInTree(context: Context, treeUri: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val existing = listChildFiles(context, treeUri)
            if (".nomedia" in existing) return@runCatching true
            val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(
                treeUri,
                DocumentsContract.getTreeDocumentId(treeUri),
            )
            val created = DocumentsContract.createDocument(
                context.contentResolver,
                parentDocUri,
                "application/octet-stream",
                ".nomedia",
            )
            created != null
        }.getOrDefault(false)
    }

    suspend fun syncCompletedDownloadsToTree(
        context: Context,
        treeUri: Uri,
        downloadManager: IgonsoDownloadManager,
        onProgress: (done: Int, total: Int, currentTitle: String) -> Unit = { _, _, _ -> },
    ): SafSyncReport = withContext(Dispatchers.IO) {
        ensureNomediaInTree(context, treeUri)
        val completed = downloadManager.tasks.value.filter { it.status == DownloadStatus.COMPLETED && it.downloadedPages > 0 }
        if (completed.isEmpty()) return@withContext SafSyncReport()
        val existing = listChildFiles(context, treeUri)
        val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(
            treeUri,
            DocumentsContract.getTreeDocumentId(treeUri),
        )
        var exported = 0
        var skipped = 0
        var failed = 0
        completed.forEachIndexed { idx, task ->
            onProgress(idx, completed.size, task.title)
            val safeName = task.title.replace(Regex("[\\\\/:*?\"<>|]"), "_").take(48).ifBlank { "gallery_${task.gid}" }
            val fileName = "${safeName}_${task.gid}.cbz"
            val already = existing[fileName]
            if (already != null && already.second > 512L) {
                skipped++
                return@forEachIndexed
            }
            val ok = runCatching {
                val targetUri = already?.first ?: DocumentsContract.createDocument(
                    context.contentResolver,
                    parentDocUri,
                    "application/vnd.comicbook+zip",
                    fileName,
                ) ?: return@runCatching false
                val out = context.contentResolver.openOutputStream(targetUri, "wt") ?: return@runCatching false
                out.use { stream ->
                    downloadManager.exportToCbzStream(task.gid, stream)
                } > 0
            }.getOrDefault(false)
            if (ok) exported++ else failed++
        }
        onProgress(completed.size, completed.size, "")
        SafSyncReport(exported = exported, skipped = skipped, failed = failed)
    }

    suspend fun restoreCbzFromTree(
        context: Context,
        treeUri: Uri,
        downloadManager: IgonsoDownloadManager,
        onProgress: (done: Int, total: Int, fileName: String) -> Unit = { _, _, _ -> },
    ): SafSyncReport = withContext(Dispatchers.IO) {
        val children = listChildFiles(context, treeUri)
            .filter { (name, pair) ->
                val lower = name.lowercase()
                (lower.endsWith(".cbz") || lower.endsWith(".zip")) && pair.second > 256L
            }
            .toList()
        if (children.isEmpty()) return@withContext SafSyncReport()
        val existingTasks = downloadManager.tasks.value
        val existingGids = existingTasks.mapTo(HashSet()) { it.gid }
        val existingTitleKeys = existingTasks.flatMapTo(HashSet()) { task ->
            val sanitized = task.title.replace(Regex("[\\\\/:*?\"<>|]"), "_").take(48).trim().lowercase()
            listOf(task.title.trim().lowercase(), sanitized, "${sanitized}_${task.gid}")
        }
        val trailingGidRegex = Regex("""_(-?\d+)$""")
        var imported = 0
        var skipped = 0
        var failed = 0
        children.forEachIndexed { idx, (name, pair) ->
            onProgress(idx, children.size, name)
            val baseTitle = name.substringBeforeLast('.').trim()
            val lowerBase = baseTitle.lowercase()
            val strippedBase = trailingGidRegex.replace(baseTitle, "").trim().lowercase()
            val suffixGid = trailingGidRegex.find(baseTitle)?.groupValues?.get(1)?.toLongOrNull()
            if (lowerBase in existingTitleKeys ||
                strippedBase in existingTitleKeys ||
                (suffixGid != null && suffixGid in existingGids)
            ) {
                skipped++
                return@forEachIndexed
            }
            val ok = runCatching {
                val input = context.contentResolver.openInputStream(pair.first) ?: return@runCatching false
                input.use { stream ->
                    downloadManager.importLocalCbz(stream, name)
                }
                true
            }.getOrDefault(false)
            if (ok) imported++ else failed++
        }
        onProgress(children.size, children.size, "")
        SafSyncReport(exported = imported, skipped = skipped, failed = failed)
    }
}
