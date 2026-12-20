package za.ampfarisaho.filecrawler

import java.nio.file.FileSystems
import java.nio.file.Paths

fun interface Criteria {
    fun matches(file: FileEntry): Boolean

    companion object {
        fun endsWith(suffix: String, ignoreCase: Boolean = true) =
            Criteria { it.name.endsWith(suffix, ignoreCase) }

        fun startsWith(prefix: String, ignoreCase: Boolean = true) =
            Criteria { it.name.startsWith(prefix, ignoreCase) }

        fun contains(text: String, ignoreCase: Boolean = true) =
            Criteria { it.name.contains(text, ignoreCase) }

        fun extension(vararg exts: String, ignoreCase: Boolean = true) =
            Criteria { f -> exts.any { it.equals(f.extension, ignoreCase) } }

        fun mimeIs(vararg types: String) = Criteria { entry ->
            entry.mimeType?.let { m -> types.any { it.equals(m, ignoreCase = true) } } == true
        }

        fun mimePrefix(prefix: String) =
            Criteria { it.mimeType?.startsWith(prefix, ignoreCase = true) == true }

        fun sizeIn(min: Long = 0L, max: Long = Long.MAX_VALUE) =
            Criteria { it.size in min..max }

        fun modifiedIn(from: Long = 0L, to: Long = Long.MAX_VALUE) =
            Criteria { it.lastModified in from..to }

        val folder = Criteria { it.isDirectory }
        val fileOnly = Criteria { !it.isDirectory }
        val hidden = Criteria { it.name.startsWith(".") }

        fun regex(
            pattern: String,
            opts: Set<RegexOption> = setOf(RegexOption.IGNORE_CASE),
        ): Criteria {
            val regex = Regex(pattern, opts)
            return Criteria { regex.matches(it.name) }
        }

        fun glob(pattern: String): Criteria {
            val matcher = FileSystems.getDefault().getPathMatcher("glob:$pattern")
            return Criteria { matcher.matches(Paths.get(it.relativePath)) }
        }
    }
}

infix fun Criteria.and(other: Criteria): Criteria =
    Criteria { this.matches(it) && other.matches(it) }

infix fun Criteria.or(other: Criteria): Criteria =
    Criteria { this.matches(it) || other.matches(it) }

operator fun Criteria.not(): Criteria =
    Criteria { !this.matches(it) }
