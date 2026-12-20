package za.ampfarisaho.filecrawler

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

@Parcelize
data class FileEntry(
    val absolutePath: String,
    // Opaque to the scanner as format depends on the FileSource (POSIX path, URI, etc.)
    val relativePath: String,
    val name: String,
    val mimeType: String?,
    val isDirectory: Boolean,
    val size: Long,
    val lastModified: Long,
    val isVirtual: Boolean = false,
    val metadata: Map<String, String> = emptyMap(),
) : Parcelable {
    val extension: String get() = name.substringAfterLast('.', "")
    val nameWithoutExtension: String get() = name.substringBeforeLast('.', name)
    val isHidden: Boolean get() = name.startsWith(".")
    val isFile: Boolean get() = !isDirectory
}
