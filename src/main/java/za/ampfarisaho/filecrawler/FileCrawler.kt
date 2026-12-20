package za.ampfarisaho.filecrawler

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.toList
import za.ampfarisaho.filecrawler.source.FileSource
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.TimeSource

interface FileCrawler {
    fun crawl(source: FileSource, config: CrawlConfig = CrawlConfig.DEFAULT): Flow<CrawlEvent>

    companion object {
        operator fun invoke(
            dispatcher: CoroutineDispatcher = Dispatchers.IO,
            timeSource: TimeSource = TimeSource.Monotonic,
        ): FileCrawler = DefaultFileCrawler(dispatcher, timeSource)
    }
}

suspend fun FileCrawler.crawl(
    source: FileSource,
    config: CrawlConfig = CrawlConfig.DEFAULT,
    onEvent: suspend (CrawlEvent) -> Unit,
) {
    crawl(source, config).collect(onEvent)
}

suspend fun FileCrawler.crawlToList(
    source: FileSource,
    config: CrawlConfig = CrawlConfig.DEFAULT,
): Pair<List<FileEntry>, CrawlEvent.Completed?> {
    val files = mutableListOf<FileEntry>()
    var completed: CrawlEvent.Completed? = null
    crawl(source, config).toList().forEach {
        when (it) {
            is CrawlEvent.FileFound -> files += it.file
            is CrawlEvent.Completed -> completed = it
            is CrawlEvent.Failed, is CrawlEvent.Progress -> Unit
        }
    }
    val ordered = config.sort?.let { files.sortedBy(it) } ?: files
    return ordered to completed
}

private class DefaultFileCrawler(
    private val dispatcher: CoroutineDispatcher,
    private val timeSource: TimeSource,
) : FileCrawler {

    override fun crawl(source: FileSource, config: CrawlConfig): Flow<CrawlEvent> = flow {
        val start = timeSource.markNow()
        var scanned = 0
        var matched = 0
        var errors = 0
        var totalSize = 0L
        var lastEmit = start

        suspend fun maybeEmitProgress(currentDir: String) {
            val shouldEmit = when (val p = config.progressPolicy) {
                is CrawlConfig.ProgressPolicy.EveryFiles -> p.n > 0 && scanned % p.n == 0
                is CrawlConfig.ProgressPolicy.EveryMillis ->
                    lastEmit.elapsedNow().inWholeMilliseconds >= p.ms
                CrawlConfig.ProgressPolicy.Never -> false
            }
            if (shouldEmit) {
                lastEmit = timeSource.markNow()
                emit(CrawlEvent.Progress(scanned, matched, totalSize, currentDir, errors))
            }
        }

        suspend fun enrich(file: FileEntry): FileEntry {
            val providers = config.metadataProviders
            if (providers.isEmpty()) return file
            val merged = file.metadata.toMutableMap()
            var changed = false
            for (provider in providers) {
                try {
                    val value = provider.compute(file) ?: continue
                    if (merged[provider.key] != value) {
                        merged[provider.key] = value
                        changed = true
                    }
                } catch (c: CancellationException) {
                    throw c
                } catch (e: Exception) {
                    errors++
                    emit(CrawlEvent.Failed(file, e))
                }
            }
            return if (changed) file.copy(metadata = merged) else file
        }

        try {
            if (config.includeRoot && (config.criteria?.matches(source.root) ?: true)) {
                val enriched = enrich(source.root)
                matched++
                totalSize += enriched.size
                emit(CrawlEvent.FileFound(enriched))
            }

            val stack = ArrayDeque<Pair<FileEntry, Int>>()
            stack.addLast(source.root to 0)

            while (stack.isNotEmpty()) {
                currentCoroutineContext().ensureActive()
                val (dir, depth) = stack.removeLast()

                if (!source.canRead(dir)) {
                    errors++
                    emit(
                        CrawlEvent.Failed(
                            dir,
                            SecurityException("cannot read ${dir.absolutePath}")
                        )
                    )
                    continue
                }

                val children = try {
                    source.listChildren(dir)
                } catch (c: CancellationException) {
                    throw c
                } catch (e: Exception) {
                    errors++
                    emit(CrawlEvent.Failed(dir, e))
                    continue
                }

                for (child in children) {
                    currentCoroutineContext().ensureActive()

                    if (!config.includeHiddenFiles && child.name.startsWith(".")) continue

                    scanned++

                    if (config.criteria?.matches(child) ?: true) {
                        val enriched = enrich(child)
                        matched++
                        totalSize += enriched.size
                        emit(CrawlEvent.FileFound(enriched))
                    }

                    if (child.isDirectory && config.recursive && depth + 1 <= config.maxDepth) {
                        if (config.dirFilter?.invoke(child) != false) {
                            stack.addLast(child to depth + 1)
                        }
                    }

                    maybeEmitProgress(dir.relativePath)
                }
            }

            emit(
                CrawlEvent.Completed(
                    scanned, matched, totalSize, errors,
                    durationMs = start.elapsedNow().inWholeMilliseconds,
                )
            )
        } catch (c: CancellationException) {
            throw c
        } catch (e: Exception) {
            emit(CrawlEvent.Failed(null, e))
        }
    }.flowOn(dispatcher)
}

private fun List<FileEntry>.sortedBy(sort: CrawlConfig.Sort): List<FileEntry> = when (sort) {
    CrawlConfig.Sort.NAME_ASC -> sortedBy { it.name.lowercase() }
    CrawlConfig.Sort.NAME_DESC -> sortedByDescending { it.name.lowercase() }
    CrawlConfig.Sort.SIZE_ASC -> sortedBy { it.size }
    CrawlConfig.Sort.SIZE_DESC -> sortedByDescending { it.size }
    CrawlConfig.Sort.DATE_ASC -> sortedBy { it.lastModified }
    CrawlConfig.Sort.DATE_DESC -> sortedByDescending { it.lastModified }
}
