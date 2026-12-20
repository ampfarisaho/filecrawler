package za.ampfarisaho.filecrawler.source

import android.content.Context
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile
import za.ampfarisaho.filecrawler.FileEntry

class SafFileSource(
    private val context: Context,
    private val rootDoc: DocumentFile,
) : FileSource {

    override val root: FileEntry = rootDoc.toFileEntry(basePath = "")

    override fun listChildren(parent: FileEntry): Sequence<FileEntry> {
        val doc = DocumentFile.fromTreeUri(context, parent.absolutePath.toUri())
            ?: return emptySequence()
        val base = parent.relativePath.ifEmpty { "" }
        return doc.listFiles().asSequence().map { it.toFileEntry(base) }
    }

    override fun canRead(file: FileEntry): Boolean {
        val doc = DocumentFile.fromTreeUri(context, file.absolutePath.toUri())
        return doc?.canRead() == true
    }

    private fun DocumentFile.toFileEntry(basePath: String): FileEntry {
        val filename = name.orEmpty()
        val relativePath = if (basePath.isEmpty()) filename else "$basePath/$filename"
        return FileEntry(
            absolutePath = uri.toString(),
            relativePath = relativePath,
            name = filename,
            mimeType = type,
            isDirectory = isDirectory,
            size = if (isDirectory) 0L else length(),
            lastModified = lastModified(),
            isVirtual = isVirtual,
        )
    }
}
