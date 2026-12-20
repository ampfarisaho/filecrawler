package za.ampfarisaho.filecrawler

/**
 * Computes one extra metadata value for a [FileEntry] during a crawl.
 *
 * Each provider owns a single [key] (e.g. `"sha256"`) and runs its op in [compute]; the
 * result is stored under that key in [FileEntry.metadata] before the entry is emitted.
 * Return `null` from [compute] to skip contributing for a given entry (e.g. for
 * directories or files the op doesn't apply to). If two providers in
 * [CrawlConfig.metadataProviders] share a key, the later one wins.
 *
 * Providers are invoked for every entry the crawler is about to emit (root and children,
 * files and directories) and run on the crawler's dispatcher, so blocking IO (checksum,
 * hash, reading EXIF, etc.) is fine. Throwing is non-fatal: the crawl continues and a
 * [CrawlEvent.Failed] is emitted for the offending entry; the entry is still emitted with
 * whatever metadata the other providers produced.
 */
interface MetadataProvider {
    val key: String
    suspend fun compute(file: FileEntry): String?

    companion object {
        inline fun of(
            key: String,
            crossinline compute: suspend (FileEntry) -> String?,
        ): MetadataProvider = object : MetadataProvider {
            override val key: String = key
            override suspend fun compute(file: FileEntry): String? = compute(file)
        }
    }
}
