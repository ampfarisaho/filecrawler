package za.ampfarisaho.filecrawler

data class CrawlConfig(
    val recursive: Boolean = true,
    val includeHiddenFiles: Boolean = false,
    val includeRoot: Boolean = false,
    val maxDepth: Int = Int.MAX_VALUE,
    val criteria: Criteria? = null,
    val dirFilter: ((FileEntry) -> Boolean)? = null,
    val progressPolicy: ProgressPolicy = ProgressPolicy.EveryFiles(100),
    val sort: Sort? = null,
    val metadataProviders: List<MetadataProvider> = emptyList(),
) {
    enum class Sort { NAME_ASC, NAME_DESC, SIZE_ASC, SIZE_DESC, DATE_ASC, DATE_DESC }

    sealed interface ProgressPolicy {
        data class EveryFiles(val n: Int) : ProgressPolicy
        data class EveryMillis(val ms: Long) : ProgressPolicy
        object Never : ProgressPolicy
    }

    companion object {
        val DEFAULT = CrawlConfig()
        fun shallow() = DEFAULT.copy(recursive = false, maxDepth = 0)
    }
}
