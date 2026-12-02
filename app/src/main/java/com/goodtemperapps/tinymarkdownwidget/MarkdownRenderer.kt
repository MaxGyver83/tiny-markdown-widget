package com.goodtemperapps.tinymarkdownwidget

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.text.SpannableString
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.LeadingMarginSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import android.text.style.UnderlineSpan
import org.commonmark.Extension
import org.commonmark.ext.gfm.strikethrough.Strikethrough
import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension
import org.commonmark.ext.gfm.tables.TableBlock
import org.commonmark.ext.gfm.tables.TableBody
import org.commonmark.ext.gfm.tables.TableCell
import org.commonmark.ext.gfm.tables.TableCell.Alignment
import org.commonmark.ext.gfm.tables.TableHead
import org.commonmark.ext.gfm.tables.TableRow
import org.commonmark.ext.gfm.tables.TablesExtension
import org.commonmark.ext.task.list.items.TaskListItemMarker
import org.commonmark.ext.task.list.items.TaskListItemsExtension
import org.commonmark.node.BlockQuote
import org.commonmark.node.BulletList
import org.commonmark.node.Code
import org.commonmark.node.Document
import org.commonmark.node.Emphasis
import org.commonmark.node.FencedCodeBlock
import org.commonmark.node.HardLineBreak
import org.commonmark.node.Heading
import org.commonmark.node.HtmlBlock
import org.commonmark.node.HtmlInline
import org.commonmark.node.Image
import org.commonmark.node.IndentedCodeBlock
import org.commonmark.node.Link
import org.commonmark.node.ListBlock
import org.commonmark.node.ListItem
import org.commonmark.node.Node
import org.commonmark.node.OrderedList
import org.commonmark.node.Paragraph
import org.commonmark.node.SoftLineBreak
import org.commonmark.node.StrongEmphasis
import org.commonmark.node.Text
import org.commonmark.node.ThematicBreak
import org.commonmark.parser.Parser

/** Text between quotes, or a quote whose content is again a list of blocks. */
sealed interface MarkdownBlock {
    class Text(val text: CharSequence) : MarkdownBlock
    class Quote(val blocks: List<MarkdownBlock>) : MarkdownBlock
    class Code(val text: CharSequence, val backgroundColor: Int) : MarkdownBlock
}

object MarkdownRenderer {
    private val parser: Parser = Parser.builder()
        .extensions(
            listOf<Extension>(
                TaskListItemsExtension.create(),
                StrikethroughExtension.create(),
                TablesExtension.create(),
            ),
        )
        .build()

    /**
     * Builds the styled text without rasterizing it. A [android.widget.TextView] in the launcher
     * measures it at the widget's real width, so paragraphs and lists wrap at the correct place
     * for any widget size. The text view must use the same size, padding and line spacing.
     */
    fun buildSpanned(
        context: Context,
        markdown: String,
        fontSizeSp: Float,
        textColor: Int,
        backgroundColor: Int,
    ): CharSequence {
        val metrics = context.resources.displayMetrics
        return SpanBuilder(
            textColor = textColor,
            backgroundColor = backgroundColor,
            density = metrics.density,
            scaledDensity = metrics.density * context.resources.configuration.fontScale,
            fontSizeSp = fontSizeSp,
            blockMode = false,
        ).build(markdown)
    }

    /**
     * Like [buildSpanned], but quotes stay separate so the widget can draw their bars on every
     * line. Text outside quotes is returned as one block per run without outer blank lines.
     */
    fun buildBlocks(
        context: Context,
        markdown: String,
        fontSizeSp: Float,
        textColor: Int,
        backgroundColor: Int,
    ): List<MarkdownBlock> {
        val metrics = context.resources.displayMetrics
        return SpanBuilder(
            textColor = textColor,
            backgroundColor = backgroundColor,
            density = metrics.density,
            scaledDensity = metrics.density * context.resources.configuration.fontScale,
            fontSizeSp = fontSizeSp,
            blockMode = true,
        ).buildBlocks(markdown)
    }

    fun mutedColor(textColor: Int, backgroundColor: Int): Int = blend(textColor, backgroundColor, 0.35f)

    private fun blend(foreground: Int, background: Int, amount: Float): Int {
        val r = blendChannel(Color.red(foreground), Color.red(background), amount)
        val g = blendChannel(Color.green(foreground), Color.green(background), amount)
        val b = blendChannel(Color.blue(foreground), Color.blue(background), amount)
        return Color.rgb(r, g, b)
    }

    private fun blendChannel(a: Int, b: Int, amount: Float): Int =
        (a * (1f - amount) + b * amount).toInt().coerceIn(0, 255)

    private class SpanBuilder(
        private val textColor: Int,
        private val backgroundColor: Int,
        private val density: Float,
        scaledDensity: Float,
        fontSizeSp: Float,
        private val blockMode: Boolean,
    ) {
        private val out = SpannableStringBuilder()
        private var sink = mutableListOf<MarkdownBlock>()
        private val outerSinks = ArrayDeque<MutableList<MarkdownBlock>>()
        private var textStart = 0
        private val flags = Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        private val prefixPaint = Paint().apply {
            isAntiAlias = true
            textSize = fontSizeSp * scaledDensity
            typeface = Typeface.DEFAULT_BOLD
        }
        private val letterWidth = prefixPaint.measureText("x")

        fun build(markdown: String): SpannableStringBuilder {
            out.clear()
            out.append("") // make sure the builder is editable after clear()
            textStart = 0
            renderBlocks(parser.parse(markdown), tight = false, depth = 0)
            return out
        }

        fun buildBlocks(markdown: String): List<MarkdownBlock> {
            build(markdown)
            flushText()
            return sink
        }

        /** Moves the text written since the last flush into the current block list. */
        private fun flushText() {
            var start = textStart
            var end = out.length
            while (start < end && out[start] == '\n') start++
            while (end > start && out[end - 1] == '\n') end--
            if (end > start) sink.add(MarkdownBlock.Text(out.subSequence(start, end)))
            textStart = out.length
        }

        private fun renderQuote(node: Node, depth: Int) {
            flushText()
            outerSinks.addLast(sink)
            sink = mutableListOf()
            renderBlocks(node, tight = false, depth = depth + 1)
            flushText()
            val quote = MarkdownBlock.Quote(sink)
            sink = outerSinks.removeLast()
            sink.add(quote)
        }

        private fun renderBlocks(parent: Node, tight: Boolean, depth: Int) {
            var first = true
            var node = parent.firstChild
            while (node != null) {
                if (node !is TaskListItemMarker) {
                    if (!first) appendSeparator(if (tight) 1 else 2)
                    renderBlock(node, tight, depth)
                    first = false
                }
                node = node.next
            }
        }

        private fun renderBlock(node: Node, tight: Boolean, depth: Int) {
            when (node) {
                is Heading -> {
                    val start = out.length
                    renderInlines(node, depth)
                    val end = out.length
                    if (end > start) {
                        out.setSpan(StyleSpan(Typeface.BOLD), start, end, flags)
                        val scale = when (node.level) {
                            1 -> 1.5f
                            2 -> 1.3f
                            3 -> 1.15f
                            else -> 1.05f
                        }
                        out.setSpan(RelativeSizeSpan(scale), start, end, flags)
                    }
                }

                is Paragraph -> renderInlines(node, depth)

                is BulletList, is OrderedList -> renderList(node, depth)

                is BlockQuote -> if (blockMode) renderQuote(node, depth) else {
                    val start = out.length
                    out.append("│ ")
                    out.setSpan(ForegroundColorSpan(mutedColor()), start, out.length, flags)
                    renderBlocks(node, tight = false, depth = depth + 1)
                    val end = out.length
                    val quoteIndent = (8 * density).toInt()
                    indentParagraphs(start, end, quoteIndent, quoteIndent)
                }

                is FencedCodeBlock -> renderCode(node.literal)
                is IndentedCodeBlock -> renderCode(node.literal)
                is TableBlock -> renderTable(node, depth)
                is ThematicBreak -> out.append("────────")
                is HtmlBlock, is HtmlInline -> Unit // raw HTML is intentionally ignored
                else -> renderInlines(node, depth)
            }
        }

        private fun renderList(list: Node, depth: Int) {
            val startNumber = (list as? OrderedList)?.markerStartNumber ?: 1
            val tight = (list as? ListBlock)?.isTight ?: true
            var item = list.firstChild
            var index = 0
            while (item != null) {
                if (item is ListItem) {
                    if (index > 0) appendSeparator(if (tight) 1 else 2)
                    renderListItem(item, depth, list, startNumber + index, tight)
                    index++
                }
                item = item.next
            }
        }

        private fun renderListItem(
            item: ListItem,
            depth: Int,
            list: Node,
            number: Int,
            tight: Boolean,
        ) {
            val marker = item.firstChild as? TaskListItemMarker
            val prefix = when {
                marker != null && marker.isChecked -> "☑ "
                marker != null -> "☐ "
                list is OrderedList -> "$number. "
                else -> "• "
            }

            val start = out.length
            out.append(prefix)
            out.setSpan(StyleSpan(Typeface.BOLD), start, out.length, flags)
            out.setSpan(ForegroundColorSpan(mutedColor()), start, out.length, flags)

            renderBlocks(item, tight, depth + 1)

            val end = out.length
            // Top-level markers keep a small margin. Deeper levels start where the parent text
            // starts instead of adding another margin, so nesting does not drift far right.
            val margin = if (depth == 0) (letterWidth * 0.5f).toInt() else 0
            val hangingIndent = (margin + prefixPaint.measureText(prefix) + 2 * density).toInt()
            // Small outer margin; wrapped lines align with the item text just after the marker.
            // Nested lists and blockquotes add their own leading margins on top of this one.
            indentParagraphs(start, end, first = margin, rest = hangingIndent)
        }

        private data class Cell(val node: TableCell, val alignment: Alignment?, val width: Int, val header: Boolean)
        private data class Row(val cells: List<Cell>)

        /** Tables are drawn as aligned monospace text; Android TextViews have no table layout. */
        private fun renderTable(table: TableBlock, depth: Int) {
            val rows = mutableListOf<Row>()

            fun collectRows(parent: Node) {
                var node = parent.firstChild
                while (node != null) {
                    if (node is TableRow) {
                        val cells = mutableListOf<Cell>()
                        var child = node.firstChild
                        while (child != null) {
                            if (child is TableCell) {
                                cells.add(
                                    Cell(
                                        node = child,
                                        alignment = child.alignment,
                                        width = plainLength(child),
                                        header = child.isHeader,
                                    ),
                                )
                            }
                            child = child.next
                        }
                        rows.add(Row(cells))
                    } else {
                        collectRows(node)
                    }
                    node = node.next
                }
            }

            collectRows(table)
            if (rows.isEmpty()) return

            val widths = IntArray(rows.maxOf { it.cells.size })
            rows.forEach { row ->
                row.cells.forEachIndexed { index, cell ->
                    widths[index] = maxOf(widths[index], cell.width)
                }
            }

            val start = out.length
            rows.forEachIndexed { rowIndex, row ->
                if (rowIndex > 0) out.append('\n')
                if (rowIndex == 1) {
                    widths.forEachIndexed { index, width ->
                        if (index > 0) out.append(' ')
                        repeat(width.coerceAtLeast(1)) { out.append('-') }
                    }
                    out.append('\n')
                }
                row.cells.forEachIndexed { index, cell ->
                    if (index > 0) out.append(' ')
                    val padding = widths[index] - cell.width
                    val leftPadding = when (cell.alignment) {
                        Alignment.RIGHT -> padding
                        Alignment.CENTER -> padding / 2
                        else -> 0
                    }
                    repeat(leftPadding) { out.append(' ') }

                    val contentStart = out.length
                    renderInlines(cell.node, depth)
                    val contentEnd = out.length
                    if (cell.header && contentEnd > contentStart) {
                        out.setSpan(StyleSpan(Typeface.BOLD), contentStart, contentEnd, flags)
                    }

                    repeat(padding - leftPadding) { out.append(' ') }
                }
            }
            val end = out.length
            if (end > start) {
                out.setSpan(TypefaceSpan("monospace"), start, end, flags)
                val margin = letterWidth.toInt()
                indentParagraphs(start, end, margin, margin)
            }
        }

        private fun plainLength(node: Node): Int = when (node) {
            is Text -> node.literal.length
            is Code -> node.literal.length
            is SoftLineBreak, is HardLineBreak -> 1
            is Image -> 2 + childrenLength(node)
            else -> childrenLength(node)
        }

        private fun childrenLength(node: Node): Int {
            var total = 0
            var child = node.firstChild
            while (child != null) {
                total += plainLength(child)
                child = child.next
            }
            return total
        }

        private fun renderCode(literal: String) {
            if (blockMode) {
                renderCodeBlock(literal)
                return
            }
            val start = out.length
            out.append(literal.trimEnd('\n', '\r'))
            val end = out.length
            if (end > start) {
                out.setSpan(TypefaceSpan("monospace"), start, end, flags)
                out.setSpan(BackgroundColorSpan(codeBackground()), start, end, flags)
                val codeIndent = (8 * density).toInt()
                indentParagraphs(start, end, codeIndent, codeIndent)
            }
        }

        /** Code blocks become their own block so the widget can fill a rectangle behind them. */
        private fun renderCodeBlock(literal: String) {
            val text = literal.trimEnd('\n', '\r')
            if (text.isEmpty()) return
            flushText()
            val spanned = SpannableString(text)
            spanned.setSpan(TypefaceSpan("monospace"), 0, text.length, flags)
            sink.add(MarkdownBlock.Code(spanned, codeBackground()))
        }

        private fun renderInlines(parent: Node, depth: Int) {
            var node = parent.firstChild
            while (node != null) {
                when (node) {
                    is Text -> out.append(node.literal)
                    is SoftLineBreak, is HardLineBreak -> out.append('\n')
                    is StrongEmphasis -> renderStyled(node, StyleSpan(Typeface.BOLD), depth)
                    is Emphasis -> renderStyled(node, StyleSpan(Typeface.ITALIC), depth)
                    is Strikethrough -> renderStyled(node, StrikethroughSpan(), depth)
                    is Code -> {
                        val start = out.length
                        out.append(node.literal)
                        val end = out.length
                        out.setSpan(TypefaceSpan("monospace"), start, end, flags)
                        out.setSpan(BackgroundColorSpan(codeBackground()), start, end, flags)
                    }

                    is Link -> {
                        val start = out.length
                        renderInlines(node, depth)
                        val end = out.length
                        if (end > start) {
                            out.setSpan(UnderlineSpan(), start, end, flags)
                            out.setSpan(ForegroundColorSpan(linkColor()), start, end, flags)
                        }
                    }

                    is Image -> {
                        // Images are out of scope; display their alt text instead.
                        out.append('[')
                        renderInlines(node, depth)
                        out.append(']')
                    }

                    is HtmlInline -> Unit
                    else -> if (node.firstChild != null) renderInlines(node, depth)
                }
                node = node.next
            }
        }

        private fun renderStyled(node: Node, span: Any, depth: Int) {
            val start = out.length
            renderInlines(node, depth)
            val end = out.length
            if (end > start) out.setSpan(span, start, end, flags)
        }

        private fun appendSeparator(desired: Int) {
            var trailing = 0
            for (i in out.length - 1 downTo 0) {
                if (out[i] == '\n') trailing++ else break
            }
            repeat((desired - trailing).coerceAtLeast(0)) { out.append('\n') }
        }

        /**
         * Android applies paragraph spans only to complete paragraphs (text between two '\n').
         * Applying one span to a whole list item is ignored as soon as the item contains a soft
         * break or several paragraphs, which makes wrapped lines start at column 0.
         */
        private fun indentParagraphs(start: Int, end: Int, first: Int, rest: Int) {
            var paragraphStart = start
            var isFirst = true
            for (i in start until end) {
                if (out[i] != '\n') continue
                if (i > paragraphStart) {
                    val indent = if (isFirst) first else rest
                    out.setSpan(LeadingMarginSpan.Standard(indent, rest), paragraphStart, i, flags)
                }
                paragraphStart = i + 1
                isFirst = false
            }
            if (end > paragraphStart) {
                val indent = if (isFirst) first else rest
                out.setSpan(LeadingMarginSpan.Standard(indent, rest), paragraphStart, end, flags)
            }
        }

        private fun mutedColor(): Int = MarkdownRenderer.mutedColor(textColor, backgroundColor)

        private fun linkColor(): Int =
            if (isDark(backgroundColor)) Color.parseColor("#8AB4F8") else Color.parseColor("#1565C0")

        private fun codeBackground(): Int =
            if (isDark(backgroundColor)) {
                Color.argb(45, 255, 255, 255)
            } else {
                Color.argb(35, 0, 0, 0)
            }

        private fun isDark(color: Int): Boolean =
            Color.red(color) * 0.299f + Color.green(color) * 0.587f + Color.blue(color) * 0.114f < 128f
    }
}
