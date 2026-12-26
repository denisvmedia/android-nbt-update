package dev.nbtupdate

/** A piece of a line. */
data class Span(val text: String, val bold: Boolean = false)

/** level: of a heading, 1 is the highest. */
data class Note(val kind: Kind, val spans: List<Span>, val level: Int = 0) {
    enum class Kind { Head, Point, Text }

    val text get() = spans.joinToString("") { it.text }
}

/** Sections about the installer for a computer, the thanks, and the list of commits. */
private val SKIPPED = listOf("install or update", "thank you", "every single commit")

/** What is new, out of the Markdown and HTML of a release's description. */
fun notes(markdown: String): List<Note> {
    val found = mutableListOf<Note>()
    var skipping = 0          // the level of the heading that is skipped with everything below it
    var open: Pair<Note.Kind, String>? = null
    var level = 0

    fun close() {
        open?.let { (kind, text) -> spans(text).takeIf { it.isNotEmpty() }?.let { found += Note(kind, it, if (kind == Note.Kind.Head) level else 0) } }
        open = null
    }

    fun add(kind: Note.Kind, text: String) {
        close()
        open = kind to text
    }

    val visible = markdown.replace("\r", "").replace(Regex("<details>.*?</details>", RegexOption.DOT_MATCHES_ALL), "")
        .replace(Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL), "")
    for (line in visible.lines()) {
        val text = line.trim()
        val heading = Regex("^(#+)\\s+(.*)").find(text)
        when {
            heading != null -> {
                close()
                val (marks, title) = heading.destructured
                if (skipping != 0 && marks.length > skipping) continue
                skipping = if (SKIPPED.any { title.contains(it, ignoreCase = true) }) marks.length else 0
                // Emoji in front of the title
                if (skipping == 0) add(Note.Kind.Head, title.trimStart { !it.isLetterOrDigit() })
                level = marks.length
            }
            // A warning counts wherever it stands
            text.startsWith(">") -> {
                val quoted = text.removePrefix(">").trim()
                val before = open
                if (quoted.isEmpty() || quoted.startsWith("[!")) close()
                else if (before?.first == Note.Kind.Text) open = before.copy(second = before.second + " " + quoted)
                else add(Note.Kind.Text, quoted)
            }
            skipping != 0 || text.isEmpty() -> close()
            text.startsWith("|") || text.startsWith("![") || text.matches(Regex("-{3,}")) -> close()
            text.startsWith("- ") || text.startsWith("* ") -> add(Note.Kind.Point, text.drop(2))
            else -> open?.let { (kind, before) -> open = kind to "$before $text" } ?: add(Note.Kind.Text, text)
        }
    }
    close()
    // A heading with nothing left under it
    return found.filterIndexed { index, note ->
        val next = found.getOrNull(index + 1)
        note.kind != Note.Kind.Head || next != null && (next.kind != Note.Kind.Head || next.level > note.level)
    }
}

/** Bold stays bold, a link becomes its text, code and tags lose their marks. */
private fun spans(line: String): List<Span> {
    val plain = line.replace(Regex("!\\[[^]]*]\\([^)]*\\)"), "").replace(Regex("\\[([^]]*)]\\([^)]*\\)"), "$1")
        .replace(Regex("<[^>]+>"), "").replace("`", "").replace(Regex("\\s+"), " ").trim()
    return plain.split("**").mapIndexed { index, text -> Span(text, bold = index % 2 == 1) }.filter { it.text.isNotEmpty() }
}
