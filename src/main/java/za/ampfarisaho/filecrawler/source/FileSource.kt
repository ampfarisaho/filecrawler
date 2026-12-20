package za.ampfarisaho.filecrawler.source

import za.ampfarisaho.filecrawler.FileEntry

interface FileSource {
    val root: FileEntry
    fun listChildren(parent: FileEntry): Sequence<FileEntry>
    fun canRead(file: FileEntry): Boolean = true
}
