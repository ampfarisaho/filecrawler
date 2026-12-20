package za.ampfarisaho.filecrawler

sealed interface CrawlEvent {
    data class FileFound(val file: FileEntry) : CrawlEvent

    data class Progress(
        val scanned: Int,
        val matched: Int,
        val totalSize: Long,
        val currentDir: String,
        val errors: Int,
    ) : CrawlEvent

    data class Failed(val file: FileEntry?, val cause: Throwable) : CrawlEvent

    data class Completed(
        val scanned: Int,
        val matched: Int,
        val totalSize: Long,
        val errors: Int,
        val durationMs: Long,
    ) : CrawlEvent
}
