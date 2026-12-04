package tessera.check

import java.util.Locale

/** One rule break: where it is, which rule, what's wrong and how to fix it. */
data class Finding(
    val file: String,
    val line: Int,
    val column: Int,
    val rule: String,
    val message: String,
    val fix: String,
) {
    override fun toString() = "$file:$line:$column: [$rule] $message Fix: $fix"
}

/**
 * The Tessera style rules (see AGENTS.md), checked on Kotlin source text.
 *
 * A finding can be allowed where it's intentional, with a comment on the same or the previous line:
 * `// tessera-check: allow rounded-corners` (several rules separated by commas),
 * or for a whole file: `// tessera-check: allow-file hard-coded-color`.
 */
object Rules {
    const val HARD_CODED_COLOR = "hard-coded-color"
    const val ROUNDED_CORNERS = "rounded-corners"
    const val MATERIAL_COMPONENT = "material-component"
    const val TEXT_FONT = "text-font"
    const val TITLE_CASE = "title-case"

    val all = listOf(HARD_CODED_COLOR, ROUNDED_CORNERS, MATERIAL_COMPONENT, TEXT_FONT, TITLE_CASE)

    // Material components that look like Android, not Metro, and the Tessera piece to use instead.
    private val materialReplacements = mapOf(
        "Button" to "a TesseraAppBarButton, or a clickable Text",
        "TextButton" to "a clickable Text",
        "OutlinedButton" to "a clickable Text",
        "ElevatedButton" to "a clickable Text",
        "FilledTonalButton" to "a clickable Text",
        "IconButton" to "TesseraAppBarButton",
        "FloatingActionButton" to "TesseraAppBarButton in the page's appBar",
        "ExtendedFloatingActionButton" to "TesseraAppBarButton in the page's appBar",
        "Switch" to "TesseraToggleSwitch",
        "Checkbox" to "TesseraToggleSwitch",
        "RadioButton" to "TesseraListPickerPage",
        "TextField" to "TesseraTextField",
        "OutlinedTextField" to "TesseraTextField",
        "AlertDialog" to "TesseraMessageBox",
        "DropdownMenu" to "TesseraPickerField with TesseraListPickerPage",
        "ExposedDropdownMenuBox" to "TesseraPickerField with TesseraListPickerPage",
        "DatePicker" to "TesseraDatePickerPage",
        "DatePickerDialog" to "TesseraDatePickerPage",
        "TimePicker" to "TesseraTimePickerPage",
        "Scaffold" to "TesseraPage",
        "TopAppBar" to "TesseraPage (app title and page title)",
        "CenterAlignedTopAppBar" to "TesseraPage (app title and page title)",
        "LargeTopAppBar" to "TesseraPage (app title and page title)",
        "BottomAppBar" to "the appBar slot of TesseraPage",
        "NavigationBar" to "TesseraPivot",
        "TabRow" to "TesseraPivot",
        "ScrollableTabRow" to "TesseraPivot",
        "Card" to "a plain Box with TesseraTheme colours",
        "ElevatedCard" to "a plain Box with TesseraTheme colours",
        "OutlinedCard" to "a plain Box with TesseraTheme colours",
        "ModalBottomSheet" to "a full TesseraPage",
        "Snackbar" to "TesseraMessageBox",
    )

    private val colorPattern = Regex("""\bColor\.(White|Black|Gray|LightGray|DarkGray)\b|\bColor\(\s*0x[0-9A-Fa-f]+""")
    private val shapePattern = Regex("""\b(RoundedCornerShape|CircleShape|CutCornerShape)\b""")
    private val materialImport = Regex("""^\s*import\s+androidx\.compose\.material3?\.(\w+)\s*$""")
    private val textCall = Regex("""(?<![\w.])(Text|BasicText)\(""")
    private val appTitleArg = Regex("""\bappTitle\s*=\s*"([^"$\\]*)"""")
    private val titleArg = Regex("""\btitle\s*=\s*"([^"$\\]*)"""")
    private val titledCall = Regex("""Tessera\w*(Page|Pivot|MessageBox)""")
    private val titlesArg = Regex("""\btitles\s*=\s*listOf\(([^)]*)\)""")
    private val stringLiteral = Regex(""""([^"$\\]*)"""")
    private val allowLine = Regex("""tessera-check:\s*allow\s+([\w\-, ]+)""")
    private val allowFile = Regex("""tessera-check:\s*allow-file\s+([\w\-, ]+)""")

    fun check(path: String, source: String): List<Finding> {
        val lines = source.lines()
        val code = maskCommentsAndStrings(source)
        val codeLines = code.lines()
        val lineStarts = lineStarts(source)
        val fileAllowed = allowFile.findAll(source).flatMap { ruleList(it.groupValues[1]) }.toSet()

        val findings = mutableListOf<Finding>()
        fun report(offset: Int, rule: String, message: String, fix: String) {
            val line = lineStarts.indexOfLast { it <= offset }
            val allowed = fileAllowed + listOfNotNull(lines.getOrNull(line), lines.getOrNull(line - 1))
                .flatMap { l -> allowLine.findAll(l).flatMap { ruleList(it.groupValues[1]) } }
            if (rule !in allowed) findings += Finding(path, line + 1, offset - lineStarts[line] + 1, rule, message, fix)
        }

        codeLines.forEachIndexed { i, line ->
            val start = lineStarts[i]
            val isImport = line.trimStart().startsWith("import ")

            if (!isImport) {
                colorPattern.findAll(line).forEach {
                    report(start + it.range.first, HARD_CODED_COLOR,
                        "`${it.value.trim()}` is a hard-coded colour; it breaks the light theme and the user's accent.",
                        "use TesseraTheme.colors (textPrimary, textSecondary, textTertiary, textOnAccent on accent, background, chrome, control…).")
                }
                shapePattern.findAll(line).forEach {
                    report(start + it.range.first, ROUNDED_CORNERS,
                        "`${it.value}`: Metro is square; only the round app bar buttons are circles.",
                        "remove the shape, or add `// tessera-check: allow rounded-corners` if this is a Metro circle.")
                }
            }

            // Matched on the original line: the masked copy has the import path intact anyway.
            materialImport.find(lines[i])?.let { m ->
                val name = m.groupValues[1]
                materialReplacements[name]?.let { replacement ->
                    report(start + m.range.first, MATERIAL_COMPONENT,
                        "`$name` is a Material component and looks like Android, not Metro.",
                        "use $replacement.")
                }
            }

            // String contents are masked in `code`, so look for the argument names there and read the text from the original.
            if ("appTitle" in line) appTitleArg.findAll(lines[i]).forEach {
                val title = it.groupValues[1]
                if (title != title.uppercase(Locale.ROOT)) report(start + it.range.first, TITLE_CASE,
                    "App titles are uppercase: \"$title\".", "write \"${title.uppercase(Locale.ROOT)}\".")
            }
            if (Regex("""\btitle\s*=""").containsMatchIn(line)) titleArg.findAll(lines[i]).forEach {
                // Only screen titles; a `title` elsewhere (a notification's sender, say) can be anything.
                if (!titledCall.matches(enclosingCall(code, start + it.range.first).orEmpty())) return@forEach
                val title = it.groupValues[1]
                if (title != lowercaseTitle(title)) report(start + it.range.first, TITLE_CASE,
                    "Page and message titles are lowercase: \"$title\".", "write \"${lowercaseTitle(title)}\".")
            }
            if ("titles" in line) titlesArg.findAll(lines[i]).forEach { list ->
                stringLiteral.findAll(list.groupValues[1]).forEach {
                    val title = it.groupValues[1]
                    if (title != lowercaseTitle(title)) report(start + list.range.first, TITLE_CASE,
                        "Pivot titles are lowercase: \"$title\".", "write \"${lowercaseTitle(title)}\".")
                }
            }
        }

        textCall.findAll(code).forEach { call ->
            val open = call.range.last
            val close = matchingParen(code, open) ?: return@forEach
            val args = code.substring(open + 1, close)
            if (!Regex("""\b(fontFamily|style)\s*=""").containsMatchIn(args)) {
                report(call.range.first, TEXT_FONT,
                    "`${call.groupValues[1]}` without a font falls back to the system font, not Selawik.",
                    "add `fontFamily = TesseraFontFamily` or `style = TesseraTheme.typography.…`.")
            }
        }

        return findings.sortedWith(compareBy({ it.line }, { it.column }))
    }

    // Lowercase, but acronyms (whole words in capitals, like PIN, NFC or VPN) stay as they are, as in Windows Phone.
    private fun lowercaseTitle(title: String): String =
        Regex("""\p{L}+""").replace(title) { word ->
            if (word.value.length >= 2 && word.value.all { it.isUpperCase() }) word.value else word.value.lowercase(Locale.ROOT)
        }

    private fun ruleList(text: String) = text.split(',', ' ').map { it.trim() }.filter { it.isNotEmpty() }

    private fun lineStarts(source: String): List<Int> {
        val starts = mutableListOf(0)
        source.forEachIndexed { i, c -> if (c == '\n') starts += i + 1 }
        return starts
    }

    // The name of the call whose argument list contains [offset], e.g. `TesseraPage` for its `title = …`.
    private fun enclosingCall(code: String, offset: Int): String? {
        var depth = 0
        for (i in offset - 1 downTo 0) {
            when (code[i]) {
                ')' -> depth++
                '(' -> if (depth-- == 0) {
                    return Regex("""(\w+)\s*$""").find(code.substring(maxOf(0, i - 80), i))?.groupValues?.get(1)
                }
            }
        }
        return null
    }

    private fun matchingParen(code: String, open: Int): Int? {
        var depth = 0
        for (i in open until code.length) {
            when (code[i]) {
                '(' -> depth++
                ')' -> if (--depth == 0) return i
            }
        }
        return null
    }

    /**
     * Blanks out comments and the contents of string and char literals (keeping the quotes and
     * every newline), so code rules never match inside them and offsets stay the same.
     */
    fun maskCommentsAndStrings(source: String): String {
        val out = StringBuilder(source)
        var i = 0
        fun blank(from: Int, to: Int) {
            for (j in from until to.coerceAtMost(source.length)) if (out[j] != '\n') out[j] = ' '
        }
        while (i < source.length) {
            when {
                source.startsWith("//", i) -> {
                    val end = source.indexOf('\n', i).let { if (it < 0) source.length else it }
                    blank(i, end); i = end
                }
                source.startsWith("/*", i) -> {
                    val end = source.indexOf("*/", i + 2).let { if (it < 0) source.length else it + 2 }
                    blank(i, end); i = end
                }
                source.startsWith("\"\"\"", i) -> {
                    val end = source.indexOf("\"\"\"", i + 3).let { if (it < 0) source.length else it }
                    blank(i + 3, end); i = end + 3
                }
                source[i] == '"' -> {
                    var j = i + 1
                    while (j < source.length && source[j] != '"' && source[j] != '\n') j += if (source[j] == '\\') 2 else 1
                    blank(i + 1, j); i = j + 1
                }
                source[i] == '\'' -> {
                    var j = i + 1
                    while (j < source.length && source[j] != '\'' && source[j] != '\n') j += if (source[j] == '\\') 2 else 1
                    blank(i + 1, j); i = j + 1
                }
                else -> i++
            }
        }
        return out.toString()
    }
}
