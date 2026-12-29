package dev.neo.autoflow.core

sealed interface MarkdownInline {
    data class Plain(val text: String) : MarkdownInline
    data class Bold(val children: List<MarkdownInline>) : MarkdownInline
    data class Italic(val children: List<MarkdownInline>) : MarkdownInline
    data class Strike(val children: List<MarkdownInline>) : MarkdownInline
    data class Code(val code: String) : MarkdownInline
    data class Link(val label: List<MarkdownInline>, val url: String) : MarkdownInline
}

sealed interface MarkdownBlock {
    data class Heading(val level: Int, val content: List<MarkdownInline>) : MarkdownBlock
    data class Paragraph(val content: List<MarkdownInline>) : MarkdownBlock
    data class BulletItem(val indent: Int, val content: List<MarkdownInline>) : MarkdownBlock
    data class OrderedItem(val indent: Int, val number: String, val content: List<MarkdownInline>) : MarkdownBlock
    data class TaskItem(val indent: Int, val checked: Boolean, val content: List<MarkdownInline>) : MarkdownBlock
    data class Blockquote(val lines: List<List<MarkdownInline>>) : MarkdownBlock
    data class CodeBlock(val language: String, val code: String) : MarkdownBlock
    data class Table(
        val headers: List<List<MarkdownInline>>,
        val rows: List<List<List<MarkdownInline>>>,
    ) : MarkdownBlock
    data object Divider : MarkdownBlock
}

object MarkdownParser {
    private val headingRegex = Regex("""^(#{1,6})\s+(.+?)\s*#*$""")
    private val dividerRegex = Regex("""^(\*{3,}|-{3,}|_{3,})$""")
    private val fenceOpenRegex = Regex("""^(`{3,}|~{3,})\s*([A-Za-z0-9_+-]*).*$""")
    private val taskRegex = Regex("""^(\s*)[-*+]\s+\[([ xX])]\s+(.+)$""")
    private val bulletRegex = Regex("""^(\s*)[-*+]\s+(.+)$""")
    private val orderedRegex = Regex("""^(\s*)(\d+)[.)]\s+(.+)$""")
    private val summaryRegex = Regex("""^<summary>(.*?)</summary>$""", RegexOption.IGNORE_CASE)
    private val htmlTagOnlyRegex = Regex("""^</?(?:details|div|p|span|center|br\s*/?)\b[^>]*>$""", RegexOption.IGNORE_CASE)
    private val htmlCommentRegex = Regex("""<!--.*?-->""", RegexOption.DOT_MATCHES_ALL)
    private val brTagRegex = Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE)
    private val tableSeparatorCellRegex = Regex("""^:?-{2,}:?$""")

    fun parse(raw: String): List<MarkdownBlock> {
        if (raw.isBlank()) return emptyList()
        val normalized = raw
            .replace("\r\n", "\n")
            .replace("\r", "\n")
            .replace(htmlCommentRegex, "")
        val lines = normalized.split('\n')
        val blocks = mutableListOf<MarkdownBlock>()
        var i = 0
        while (i < lines.size) {
            val rawLine = lines[i]
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty() || htmlTagOnlyRegex.matches(trimmed)) {
                i++
                continue
            }

            // <summary>Title</summary>
            summaryRegex.matchEntire(trimmed)?.let { match ->
                val title = match.groupValues[1].trim()
                if (title.isNotEmpty()) blocks += MarkdownBlock.Heading(4, parseInlines(title))
                i++
                continue
            }

            // Fenced code block
            fenceOpenRegex.matchEntire(trimmed)?.let { match ->
                val fence = match.groupValues[1]
                val lang = match.groupValues[2]
                val codeLines = mutableListOf<String>()
                i++
                while (i < lines.size && !lines[i].trim().startsWith(fence)) {
                    codeLines += lines[i]
                    i++
                }
                if (i < lines.size) i++
                blocks += MarkdownBlock.CodeBlock(lang, codeLines.joinToString("\n"))
                continue
            }

            // Horizontal divider
            if (dividerRegex.matches(trimmed)) {
                blocks += MarkdownBlock.Divider
                i++
                continue
            }

            // ATX Heading
            headingRegex.matchEntire(trimmed)?.let { match ->
                val level = match.groupValues[1].length
                val text = match.groupValues[2].trim()
                blocks += MarkdownBlock.Heading(level, parseInlines(text))
                i++
                continue
            }

            // Blockquote
            if (trimmed.startsWith('>')) {
                val quoteLines = mutableListOf<List<MarkdownInline>>()
                while (i < lines.size && lines[i].trim().startsWith('>')) {
                    val content = lines[i].trim().removePrefix(">").trim()
                    if (content.isNotEmpty()) {
                        quoteLines += parseInlines(content)
                    }
                    i++
                }
                if (quoteLines.isNotEmpty()) blocks += MarkdownBlock.Blockquote(quoteLines)
                continue
            }

            // Table (header + separator row)
            if (i + 1 < lines.size && trimmed.contains('|') && isTableSeparatorLine(lines[i + 1])) {
                val headerCells = splitTableRow(lines[i]).map(::parseInlines)
                i += 2
                val bodyRows = mutableListOf<List<List<MarkdownInline>>>()
                while (i < lines.size) {
                    val rowLine = lines[i].trim()
                    if (rowLine.isEmpty() || !rowLine.contains('|')) break
                    val cells = splitTableRow(rowLine)
                    val padded = List(headerCells.size) { col -> parseInlines(cells.getOrElse(col) { "" }) }
                    bodyRows += padded
                    i++
                }
                blocks += MarkdownBlock.Table(headerCells, bodyRows)
                continue
            }

            // Task list item
            taskRegex.matchEntire(rawLine)?.let { match ->
                val indent = match.groupValues[1].replace("\t", "  ").length / 2
                val checked = match.groupValues[2].equals("x", ignoreCase = true)
                blocks += MarkdownBlock.TaskItem(indent, checked, parseInlines(match.groupValues[3].trim()))
                i++
                continue
            }

            // Bullet list item
            bulletRegex.matchEntire(rawLine)?.let { match ->
                val indent = match.groupValues[1].replace("\t", "  ").length / 2
                blocks += MarkdownBlock.BulletItem(indent, parseInlines(match.groupValues[2].trim()))
                i++
                continue
            }

            // Ordered list item
            orderedRegex.matchEntire(rawLine)?.let { match ->
                val indent = match.groupValues[1].replace("\t", "  ").length / 2
                val num = match.groupValues[2]
                blocks += MarkdownBlock.OrderedItem(indent, num, parseInlines(match.groupValues[3].trim()))
                i++
                continue
            }

            // Paragraph (merge consecutive plain lines until blank or block starter)
            val paraParts = mutableListOf<String>()
            while (i < lines.size) {
                val current = lines[i]
                val curTrim = current.trim()
                if (
                    curTrim.isEmpty() ||
                    htmlTagOnlyRegex.matches(curTrim) ||
                    summaryRegex.matches(curTrim) ||
                    dividerRegex.matches(curTrim) ||
                    headingRegex.matches(curTrim) ||
                    fenceOpenRegex.matches(curTrim) ||
                    curTrim.startsWith('>') ||
                    taskRegex.matches(current) ||
                    bulletRegex.matches(current) ||
                    orderedRegex.matches(current) ||
                    (i + 1 < lines.size && curTrim.contains('|') && isTableSeparatorLine(lines[i + 1]))
                ) {
                    break
                }
                paraParts += curTrim.replace(brTagRegex, "\n")
                i++
            }
            if (paraParts.isNotEmpty()) {
                blocks += MarkdownBlock.Paragraph(parseInlines(paraParts.joinToString("\n")))
            }
        }
        return blocks
    }

    fun parseInlines(raw: String): List<MarkdownInline> {
        if (raw.isEmpty()) return emptyList()
        val text = raw.replace(brTagRegex, "\n")
        val out = mutableListOf<MarkdownInline>()
        val buf = StringBuilder()
        var i = 0

        fun flushPlain() {
            if (buf.isNotEmpty()) {
                out += MarkdownInline.Plain(buf.toString())
                buf.setLength(0)
            }
        }

        while (i < text.length) {
            val ch = text[i]

            // Escaped character
            if (ch == '\\' && i + 1 < text.length) {
                val next = text[i + 1]
                if (next in "\\`*_{}[]()#+-.!~|>") {
                    buf.append(next)
                    i += 2
                    continue
                }
            }

            // Inline code `...`
            if (ch == '`') {
                val end = text.indexOf('`', i + 1)
                if (end > i + 1) {
                    flushPlain()
                    out += MarkdownInline.Code(text.substring(i + 1, end))
                    i = end + 1
                    continue
                }
            }

            // Link [label](url)
            if (ch == '[') {
                val labelEnd = text.indexOf(']', i + 1)
                if (labelEnd > i + 1 && labelEnd + 1 < text.length && text[labelEnd + 1] == '(') {
                    val urlEnd = text.indexOf(')', labelEnd + 2)
                    if (urlEnd > labelEnd + 2) {
                        val labelRaw = text.substring(i + 1, labelEnd)
                        val url = text.substring(labelEnd + 2, urlEnd).trim()
                        if (isSafeLinkUrl(url)) {
                            flushPlain()
                            out += MarkdownInline.Link(parseInlines(labelRaw), url)
                            i = urlEnd + 1
                            continue
                        }
                    }
                }
            }

            // Bold **...** or __...__
            if ((ch == '*' || ch == '_') && i + 1 < text.length && text[i + 1] == ch) {
                val delim = if (ch == '*') "**" else "__"
                val end = text.indexOf(delim, i + 2)
                if (end > i + 2) {
                    flushPlain()
                    out += MarkdownInline.Bold(parseInlines(text.substring(i + 2, end)))
                    i = end + 2
                    continue
                }
            }

            // Strikethrough ~~...~~
            if (ch == '~' && i + 1 < text.length && text[i + 1] == '~') {
                val end = text.indexOf("~~", i + 2)
                if (end > i + 2) {
                    flushPlain()
                    out += MarkdownInline.Strike(parseInlines(text.substring(i + 2, end)))
                    i = end + 2
                    continue
                }
            }

            // Italic *...* or _..._ (avoid breaking snake_case words)
            if (ch == '*' || ch == '_') {
                val validOpen = if (ch == '_') {
                    val prev = text.getOrNull(i - 1)
                    prev == null || !prev.isLetterOrDigit()
                } else {
                    true
                }
                if (validOpen && i + 1 < text.length && !text[i + 1].isWhitespace()) {
                    var end = text.indexOf(ch, i + 1)
                    while (end > i + 1) {
                        val prevChar = text[end - 1]
                        val nextChar = text.getOrNull(end + 1)
                        val validClose = !prevChar.isWhitespace() &&
                            (ch != '_' || nextChar == null || !nextChar.isLetterOrDigit())
                        if (validClose) break
                        end = text.indexOf(ch, end + 1)
                    }
                    if (end > i + 1) {
                        flushPlain()
                        out += MarkdownInline.Italic(parseInlines(text.substring(i + 1, end)))
                        i = end + 1
                        continue
                    }
                }
            }

            buf.append(ch)
            i++
        }
        flushPlain()
        return out
    }

    private fun isSafeLinkUrl(url: String): Boolean =
        url.startsWith("https://", ignoreCase = true) || url.startsWith("http://", ignoreCase = true)

    private fun isTableSeparatorLine(line: String): Boolean {
        val trimmed = line.trim()
        if (!trimmed.contains('|')) return false
        val cells = splitTableRow(trimmed)
        return cells.isNotEmpty() && cells.all { tableSeparatorCellRegex.matches(it.trim()) }
    }

    private fun splitTableRow(line: String): List<String> =
        line.trim()
            .removePrefix("|")
            .removeSuffix("|")
            .split('|')
            .map { it.trim() }
}
