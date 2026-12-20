package za.ampfarisaho.filecrawler.source

import android.webkit.MimeTypeMap
import za.ampfarisaho.filecrawler.FileEntry
import java.io.File

class JavaIoFileSource(private val rootFile: File) : FileSource {
    override val root: FileEntry = rootFile.toFileEntry(rootFile)

    override fun listChildren(parent: FileEntry): Sequence<FileEntry> {
        val dir = File(parent.absolutePath)
        val children = dir.listFiles() ?: return emptySequence()
        return children.asSequence().map { it.toFileEntry(rootFile) }
    }

    override fun canRead(file: FileEntry): Boolean = File(file.absolutePath).canRead()
}

internal fun File.toFileEntry(rootPath: File): FileEntry {
    val relative = absolutePath.removePrefix(rootPath.absolutePath)
        .removePrefix("/")
        .ifEmpty { name }
    return FileEntry(
        absolutePath = absolutePath,
        relativePath = relative,
        name = name,
        mimeType = getMimeType(),
        isDirectory = isDirectory,
        size = if (isDirectory) 0L else length(),
        lastModified = lastModified(),
    )
}

internal fun File.getMimeType(): String? {
    val ext = extension.lowercase()
    return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
        ?: when (ext) {
            "json" -> "application/json"
            "xml" -> "application/xml"
            "log" -> "text/plain"
            "md" -> "text/markdown"
            else -> if (isDirectory) "inode/directory" else null
        }
}
