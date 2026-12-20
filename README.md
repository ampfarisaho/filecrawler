# FileCrawler

A small Android library for walking a directory tree and streaming the results back
as a `Flow<CrawlEvent>`. It's built on Kotlin coroutines, works with both
`java.io.File` paths and SAF tree URIs, and tries to stay out of your way: filtering,
sorting, progress reporting and metadata enrichment are all opt-in.

The design goal is boring but useful. It's one API for "give me every file under this
tree, filtered like so, and tell me when you're done".

## Features

- Flow based streaming API; backpressure and cancellation come for free.
- Two built-in sources: `JavaIoFileSource` (classic `File`) and `SafFileSource`
  (Storage Access Framework tree URIs).
- Composable filters via `Criteria` (name, extension, mime, size, mtime, glob, regex,
  plus `and` / `or` / `not`).
- Configurable recursion depth, hidden-file handling, directory pruning, and sort
  order.
- Progress events either every N files or every N milliseconds.
- Pluggable `MetadataProvider`s for per-entry enrichment (hashes, EXIF, whatever you
  need) without re-walking the tree.
- `FileEntry` is `Parcelable`, so it crosses process/activity boundaries cleanly.

## Installing

In your app module `build.gradle.kts` (or `build.gradle`)

```kotlin
dependencies {
    implementation("com.github.ampfarisaho:filecrawler:1.0.0")
}
```

## Quick start

```kotlin
import za.ampfarisaho.filecrawler.*
import za.ampfarisaho.filecrawler.source.JavaIoFileSource
import java.io.File

val crawler = FileCrawler()
val source = JavaIoFileSource(File("/sdcard/Download"))

lifecycleScope.launch {
    crawler.crawl(source).collect { event ->
        when (event) {
            is CrawlEvent.FileFound -> println("found: ${event.file.relativePath}")
            is CrawlEvent.Progress -> println("scanned=${event.scanned} matched=${event.matched}")
            is CrawlEvent.Failed -> println("oopsie at ${event.file?.name}: ${event.cause}")
            is CrawlEvent.Completed -> println("done in ${event.durationMs} ms")
        }
    }
}
```

If you just want a list when the crawl is done, use the extension:

```kotlin
val (files, summary) = crawler.crawlToList(
    source,
    CrawlConfig(sort = CrawlConfig.Sort.NAME_ASC),
)
println("${files.size} files, ${summary?.totalSize} bytes")
```

## Core concepts

### `FileSource`

The thing that actually enumerates children. Pick the one that matches where your
files live:

```kotlin
// A plain filesystem directory you have read access to.
val fs = JavaIoFileSource(File(context.filesDir, "cache"))

// A SAF tree the user granted via ACTION_OPEN_DOCUMENT_TREE.
val saf = SafFileSource(context, DocumentFile.fromTreeUri(context, treeUri)!!)
```

You can implement `FileSource` yourself if you need to crawl something exotic
(a ZIP, a remote mount, an in-memory tree for tests). It's a three method
interface containing `root`, `listChildren`, and an optional `canRead`.

### `Criteria`

Predicates over `FileEntry`. Everything composes:

```kotlin
val audio = Criteria.mimePrefix("audio/") or Criteria.extension("mp3", "flac", "ogg")
val bigAndRecent = Criteria.sizeIn(min = 1_000_000) and
        Criteria.modifiedIn(from = System.currentTimeMillis() - 7 * 86_400_000)
val notHidden = !Criteria.hidden

val config = CrawlConfig(criteria = audio and bigAndRecent and notHidden)
```

Also available: `endsWith`, `startsWith`, `contains`, `mimeIs`, `folder`, `fileOnly`,
`regex`, `glob`.

### `CrawlConfig`

Everything you might want to tweak on a single crawl:

```kotlin
CrawlConfig(
    recursive = true,
    includeHiddenFiles = false,
    includeRoot = false,
    maxDepth = 3,
    criteria = Criteria.extension("pdf"),
    dirFilter = { it.name != "Android" && it.name != "DCIM" },
    progressPolicy = CrawlConfig.ProgressPolicy.EveryMillis(250),
    sort = CrawlConfig.Sort.DATE_DESC,
)
```

A couple of things worth knowing:

- `dirFilter` runs before descending so use it to prune whole subtrees cheaply.
- `criteria` runs on every entry; filtering a subtree out still happens via
  `dirFilter`.
- `sort` is only applied by `crawlToList` (the streaming API emits in traversal
  order).
- `CrawlConfig.shallow()` is a shortcut for "just this directory, no recursion".

### `CrawlEvent`

The four cases you'll handle in `collect`:

- `FileFound(file)` - an entry matched the criteria.
- `Progress(scanned, matched, totalSize, currentDir, errors)` - heartbeats.
- `Failed(file, cause)` - a specific entry (or `null` for a top-level failure)
  blew up. Crawl continues.
- `Completed(scanned, matched, totalSize, errors, durationMs)` - the final
  summary, emitted once.

### `MetadataProvider`

Need SHA-256s? Image dimensions? Something read from the file bytes? Attach a
provider:

```kotlin
val sha256 = MetadataProvider.of("sha256") { entry ->
    if (entry.isDirectory) return@of null
    File(entry.absolutePath).inputStream().use { input ->
        val md = java.security.MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(8192)
        while (true) {
            val n = input.read(buf); if (n <= 0) break
            md.update(buf, 0, n)
        }
        md.digest().joinToString("") { "%02x".format(it) }
    }
}

crawler.crawl(source, CrawlConfig(metadataProviders = listOf(sha256))).collect { ev ->
    if (ev is CrawlEvent.FileFound) {
        println("${ev.file.name}: ${ev.file.metadata["sha256"]}")
    }
}
```

Providers run on the crawler's dispatcher (IO by default), so blocking work is
fine. Throwing is non-fatal and the entry is still emitted, you just get a
`CrawlEvent.Failed` alongside it.

## Recipes

### Cancellation

`crawl` returns a cold `Flow`, so standard coroutine cancellation applies. Cancel
the scope (or the collecting job) and the walk stops at the next `ensureActive`
check, and in practice this is within the next file.

```kotlin
val job = lifecycleScope.launch {
    crawler.crawl(source).collect { /* ... */ }
}
// later
job.cancel()
```

### Recently modified PDFs, shallowest match first

```kotlin
val config = CrawlConfig(
    criteria = Criteria.extension("pdf"),
    sort = CrawlConfig.Sort.DATE_DESC,
    maxDepth = 5,
)
val (recent, _) = crawler.crawlToList(source, config)
```

### All media, skipping heavy caches

```kotlin
val config = CrawlConfig(
    criteria = Criteria.mimePrefix("image/") or Criteria.mimePrefix("video/"),
    dirFilter = { it.name !in setOf(".thumbnails", "cache", "Trash") },
)
```

### Just this folder, no descent

```kotlin
crawler.crawl(source, CrawlConfig.shallow()).collect { /* ... */ }
```

### Custom dispatcher / test clock

```kotlin
val crawler = FileCrawler(dispatcher = Dispatchers.Default, timeSource = TimeSource.Monotonic)
```

Handy in tests where you want a `TestDispatcher` and a virtual time source.

## License

```
MIT License

Copyright (c) 2026 Ampfarisaho Maphangwa

Permission is hereby granted, free of charge, to any person obtaining a copy of this software
and associated documentation files (the “Software”), to deal in the Software without restriction,
including without limitation the rights to use, copy, modify, merge, publish, distribute,
sublicense, and/or sell copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all copies or
substantial portions of the Software.

THE SOFTWARE IS PROVIDED “AS IS”, WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT
NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND
NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM,
DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
```