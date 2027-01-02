package com.lectures.features.notes

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import com.lectures.core.storage.AttachmentStore
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Renders structured Markdown lecture notes into a clean, print-ready A4 PDF
 * supporting headings, styled callouts, shaded tables, fenced code blocks,
 * formatted math blocks, checklists, inline styling, EXIF-corrected embedded
 * whiteboard images, and consistent page headers/footers.
 */
object NotePdfExporter {

    private const val PAGE_WIDTH = 595 // A4 at 72 dpi
    private const val PAGE_HEIGHT = 842
    private const val MARGIN_H = 42f
    private const val MARGIN_TOP = 46f
    private const val MARGIN_BOTTOM = 44f
    private val USABLE_WIDTH = (PAGE_WIDTH - MARGIN_H * 2f).toInt()

    private val REGEX_PDF_INLINE_TOKEN = Regex(
        "(==([^=\\n]+)==)|(\\*\\*([^*\\n]+)\\*\\*)|(~~([^~\\n]+)~~)|(`([^`\\n]+)`)|(\\[\\[([^\\]|]+)(?:\\|([^\\]]+))?\\]\\])|(\\$(?!\\s)([^$\\n]+?)(?<!\\s)\\$)|(\\[([^\\]]+)\\]\\(([^)]+)\\))|((?<!\\*)\\*([^*\\n]+)\\*(?!\\*))"
    )

    fun renderToFile(
        context: Context,
        title: String,
        courseCode: String,
        content: String,
        outFile: File
    ): File {
        val heading = title.trim().ifBlank { "Lecture Note" }
        val blocks = MarkdownUtils.parseBlocks(content)
        val dateStamp = SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date())

        val doc = PdfDocument()
        try {
            val writer = PdfPageWriter(
                doc = doc,
                title = heading,
                courseCode = courseCode.trim(),
                dateStamp = dateStamp
            )
            writer.startFirstPage()

            if (blocks.isEmpty()) {
                writer.drawParagraph("No note content.", muted = true)
            } else {
                blocks.forEach { block ->
                    writer.renderBlock(context, block)
                }
            }

            writer.finishAndStampFooters()
            outFile.parentFile?.mkdirs()
            FileOutputStream(outFile).use { stream ->
                doc.writeTo(stream)
            }
        } finally {
            doc.close()
        }
        return outFile
    }

    internal fun buildInlineSpannable(raw: String, baseColor: Int): CharSequence {
        val builder = SpannableStringBuilder()
        var cursor = 0
        REGEX_PDF_INLINE_TOKEN.findAll(raw).forEach { m ->
            if (m.range.first > cursor) {
                builder.append(raw.substring(cursor, m.range.first))
            }
            val start = builder.length
            when {
                // ==highlight==
                m.groupValues[1].isNotEmpty() -> {
                    builder.append(m.groupValues[2])
                    builder.setSpan(BackgroundColorSpan(AndroidColor.rgb(254, 240, 138)), start, builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    builder.setSpan(ForegroundColorSpan(AndroidColor.rgb(113, 63, 18)), start, builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    builder.setSpan(StyleSpan(Typeface.BOLD), start, builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                // **bold**
                m.groupValues[3].isNotEmpty() -> {
                    builder.append(m.groupValues[4])
                    builder.setSpan(StyleSpan(Typeface.BOLD), start, builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                // ~~strike~~
                m.groupValues[5].isNotEmpty() -> {
                    builder.append(m.groupValues[6])
                    builder.setSpan(StrikethroughSpan(), start, builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    builder.setSpan(ForegroundColorSpan(AndroidColor.rgb(100, 116, 139)), start, builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                // `code`
                m.groupValues[7].isNotEmpty() -> {
                    builder.append(m.groupValues[8])
                    builder.setSpan(TypefaceSpan("monospace"), start, builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    builder.setSpan(BackgroundColorSpan(AndroidColor.rgb(241, 245, 249)), start, builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    builder.setSpan(ForegroundColorSpan(AndroidColor.rgb(3, 105, 161)), start, builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                // [[wikilink|alias]]
                m.groupValues[9].isNotEmpty() -> {
                    val label = m.groupValues[11].ifBlank { m.groupValues[10] }
                    builder.append(label)
                    builder.setSpan(ForegroundColorSpan(AndroidColor.rgb(37, 99, 235)), start, builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    builder.setSpan(StyleSpan(Typeface.BOLD), start, builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                // $math$
                m.groupValues[12].isNotEmpty() -> {
                    val formatted = MarkdownUtils.prettyFormatEquation(m.groupValues[13])
                    builder.append(formatted)
                    builder.setSpan(TypefaceSpan("serif"), start, builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    builder.setSpan(StyleSpan(Typeface.ITALIC), start, builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    builder.setSpan(ForegroundColorSpan(AndroidColor.rgb(29, 78, 216)), start, builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                // [label](url)
                m.groupValues[14].isNotEmpty() -> {
                    builder.append(m.groupValues[15])
                    builder.setSpan(ForegroundColorSpan(AndroidColor.rgb(37, 99, 235)), start, builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                // *italic*
                m.groupValues[17].isNotEmpty() -> {
                    builder.append(m.groupValues[18])
                    builder.setSpan(StyleSpan(Typeface.ITALIC), start, builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            }
            cursor = m.range.last + 1
        }
        if (cursor < raw.length) {
            builder.append(raw.substring(cursor))
        }
        if (builder.isEmpty() && baseColor != 0) return ""
        return builder
    }

    private class PdfPageWriter(
        private val doc: PdfDocument,
        private val title: String,
        private val courseCode: String,
        private val dateStamp: String
    ) {
        private var currentPage: PdfDocument.Page? = null
        private var canvas: Canvas? = null
        private var y = MARGIN_TOP
        private var pageNumber = 0

        private val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.rgb(15, 23, 42)
            textSize = 20f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        private val metaPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.rgb(100, 116, 139)
            textSize = 9.5f
        }
        private val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.rgb(30, 41, 59)
            textSize = 10.5f
        }
        private val mutedPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.rgb(100, 116, 139)
            textSize = 10f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.ITALIC)
        }
        private val codePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.rgb(15, 23, 42)
            textSize = 8.8f
            typeface = Typeface.MONOSPACE
        }
        private val mathPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.rgb(29, 78, 216)
            textSize = 12f
            typeface = Typeface.create(Typeface.SERIF, Typeface.ITALIC)
        }
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 0.8f
        }

        private val maxY = PAGE_HEIGHT - MARGIN_BOTTOM

        fun startFirstPage() {
            newPage()
            val c = canvas ?: return

            if (courseCode.isNotBlank()) {
                val badgeText = courseCode.uppercase(Locale.ROOT)
                val badgeW = metaPaint.measureText(badgeText) + 14f
                fillPaint.color = AndroidColor.rgb(219, 234, 254)
                c.drawRoundRect(RectF(MARGIN_H, y, MARGIN_H + badgeW, y + 16f), 4f, 4f, fillPaint)
                val badgePaint = TextPaint(metaPaint).apply {
                    color = AndroidColor.rgb(29, 78, 216)
                    textSize = 8.5f
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                }
                c.drawText(badgeText, MARGIN_H + 7f, y + 11.2f, badgePaint)
                c.drawText(dateStamp, MARGIN_H + badgeW + 10f, y + 11.2f, metaPaint)
                y += 22f
            } else {
                c.drawText(dateStamp, MARGIN_H, y + 10f, metaPaint)
                y += 16f
            }

            val titleLayout = StaticLayout.Builder
                .obtain(title, 0, title.length, titlePaint, USABLE_WIDTH)
                .setLineSpacing(2f, 1.08f)
                .setIncludePad(false)
                .build()
            drawLayout(titleLayout, MARGIN_H, y)
            y += titleLayout.height + 8f

            strokePaint.color = AndroidColor.rgb(203, 213, 225)
            c.drawLine(MARGIN_H, y, PAGE_WIDTH - MARGIN_H, y, strokePaint)
            y += 14f
        }

        private fun closeCurrentPage() {
            val page = currentPage ?: return
            val c = page.canvas
            strokePaint.color = AndroidColor.rgb(226, 232, 240)
            c.drawLine(MARGIN_H, (PAGE_HEIGHT - 30).toFloat(), PAGE_WIDTH - MARGIN_H, (PAGE_HEIGHT - 30).toFloat(), strokePaint)
            c.drawText("Lectures · Page $pageNumber", MARGIN_H, (PAGE_HEIGHT - 17).toFloat(), metaPaint)
            val dateW = metaPaint.measureText(dateStamp)
            c.drawText(dateStamp, PAGE_WIDTH - MARGIN_H - dateW, (PAGE_HEIGHT - 17).toFloat(), metaPaint)
            doc.finishPage(page)
            currentPage = null
            canvas = null
        }

        private fun newPage() {
            closeCurrentPage()
            pageNumber++
            val pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
            val page = doc.startPage(pageInfo)
            currentPage = page
            canvas = page.canvas
            y = MARGIN_TOP
            if (pageNumber > 1) {
                // Subtle continuation header
                val shortTitle = title.take(56)
                page.canvas.drawText(shortTitle, MARGIN_H, y - 16f, metaPaint)
                if (courseCode.isNotBlank()) {
                    val w = metaPaint.measureText(courseCode)
                    page.canvas.drawText(courseCode, PAGE_WIDTH - MARGIN_H - w, y - 16f, metaPaint)
                }
                strokePaint.color = AndroidColor.rgb(226, 232, 240)
                page.canvas.drawLine(MARGIN_H, y - 10f, PAGE_WIDTH - MARGIN_H, y - 10f, strokePaint)
            }
        }

        private fun ensureSpace(heightNeeded: Float) {
            if (y + heightNeeded > maxY && y > MARGIN_TOP + 20f) {
                newPage()
            }
        }

        private fun drawLayout(layout: StaticLayout, x: Float, top: Float) {
            val c = canvas ?: return
            c.save()
            c.translate(x, top)
            layout.draw(c)
            c.restore()
        }

        private fun drawPaginatedLayout(
            text: CharSequence,
            paint: TextPaint,
            x: Float,
            width: Int,
            spacingAdd: Float = 2.5f,
            spacingMult: Float = 1.15f,
            bottomGap: Float = 6f
        ) {
            if (text.isEmpty()) return
            val layout = StaticLayout.Builder
                .obtain(text, 0, text.length, paint, width.coerceAtLeast(40))
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(spacingAdd, spacingMult)
                .setIncludePad(false)
                .build()

            var lineIdx = 0
            while (lineIdx < layout.lineCount) {
                val startTop = layout.getLineTop(lineIdx)
                val available = maxY - y
                if (available < 18f) {
                    newPage()
                    continue
                }
                var endLine = lineIdx
                while (endLine < layout.lineCount) {
                    val sliceH = layout.getLineBottom(endLine) - startTop
                    if (sliceH > available && endLine > lineIdx) break
                    endLine++
                }
                val c = canvas ?: return
                val sliceBottom = layout.getLineBottom(endLine - 1)
                c.save()
                c.translate(x, y - startTop)
                c.clipRect(0, startTop, width, sliceBottom)
                layout.draw(c)
                c.restore()
                y += (sliceBottom - startTop)
                lineIdx = endLine
                if (lineIdx < layout.lineCount) {
                    newPage()
                }
            }
            y += bottomGap
        }

        fun drawParagraph(raw: String, muted: Boolean = false) {
            val paint = if (muted) mutedPaint else bodyPaint
            val span = if (muted) raw else buildInlineSpannable(raw, paint.color)
            drawPaginatedLayout(span, paint, MARGIN_H, USABLE_WIDTH, bottomGap = 6f)
        }

        fun renderBlock(context: Context, block: MarkdownBlock) {
            when (block) {
                is MarkdownBlock.EmptyLine -> {
                    y += 5f
                }
                is MarkdownBlock.Divider -> {
                    ensureSpace(16f)
                    y += 6f
                    strokePaint.color = AndroidColor.rgb(203, 213, 225)
                    canvas?.drawLine(MARGIN_H, y, PAGE_WIDTH - MARGIN_H, y, strokePaint)
                    y += 10f
                }
                is MarkdownBlock.Header -> {
                    val (size, topGap, color) = when (block.level) {
                        1 -> Triple(16.5f, 12f, AndroidColor.rgb(29, 78, 216))
                        2 -> Triple(14f, 10f, AndroidColor.rgb(15, 23, 42))
                        3 -> Triple(12.2f, 8f, AndroidColor.rgb(30, 41, 59))
                        else -> Triple(11f, 6f, AndroidColor.rgb(71, 85, 105))
                    }
                    y += topGap
                    ensureSpace(size + 18f)
                    val hPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                        this.color = color
                        textSize = size
                        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    }
                    drawPaginatedLayout(buildInlineSpannable(block.text, color), hPaint, MARGIN_H, USABLE_WIDTH, bottomGap = if (block.level == 1) 4f else 5f)
                    if (block.level == 1) {
                        strokePaint.color = AndroidColor.rgb(191, 219, 254)
                        canvas?.drawLine(MARGIN_H, y, PAGE_WIDTH - MARGIN_H, y, strokePaint)
                        y += 8f
                    }
                }
                is MarkdownBlock.Paragraph -> drawParagraph(block.text)
                is MarkdownBlock.BulletItem -> {
                    val indentPx = (block.indentLevel * 14f).coerceAtMost(70f)
                    val textX = MARGIN_H + indentPx + 12f
                    ensureSpace(16f)
                    fillPaint.color = AndroidColor.rgb(37, 99, 235)
                    canvas?.drawCircle(MARGIN_H + indentPx + 4f, y + 6.5f, 2f, fillPaint)
                    drawPaginatedLayout(
                        buildInlineSpannable(block.text, bodyPaint.color),
                        bodyPaint,
                        textX,
                        (USABLE_WIDTH - indentPx - 12f).toInt(),
                        bottomGap = 4f
                    )
                }
                is MarkdownBlock.NumberedItem -> {
                    val indentPx = (block.indentLevel * 14f).coerceAtMost(70f)
                    val numLabel = "${block.number}."
                    val numPaint = TextPaint(bodyPaint).apply {
                        color = AndroidColor.rgb(29, 78, 216)
                        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    }
                    ensureSpace(16f)
                    canvas?.drawText(numLabel, MARGIN_H + indentPx, y + 10.5f, numPaint)
                    drawPaginatedLayout(
                        buildInlineSpannable(block.text, bodyPaint.color),
                        bodyPaint,
                        MARGIN_H + indentPx + 18f,
                        (USABLE_WIDTH - indentPx - 18f).toInt(),
                        bottomGap = 4f
                    )
                }
                is MarkdownBlock.ChecklistItem -> {
                    ensureSpace(16f)
                    val boxTop = y + 1.5f
                    val boxRect = RectF(MARGIN_H, boxTop, MARGIN_H + 10f, boxTop + 10f)
                    if (block.isChecked) {
                        fillPaint.color = AndroidColor.rgb(37, 99, 235)
                        canvas?.drawRoundRect(boxRect, 2f, 2f, fillPaint)
                        strokePaint.color = AndroidColor.WHITE
                        strokePaint.strokeWidth = 1.4f
                        canvas?.drawLine(MARGIN_H + 2.2f, boxTop + 5.2f, MARGIN_H + 4.3f, boxTop + 7.6f, strokePaint)
                        canvas?.drawLine(MARGIN_H + 4.3f, boxTop + 7.6f, MARGIN_H + 8.0f, boxTop + 2.8f, strokePaint)
                        strokePaint.strokeWidth = 0.8f
                    } else {
                        strokePaint.color = AndroidColor.rgb(100, 116, 139)
                        canvas?.drawRoundRect(boxRect, 2f, 2f, strokePaint)
                    }
                    val itemText = buildInlineSpannable(block.text, bodyPaint.color)
                    val paintToUse = if (block.isChecked) {
                        TextPaint(bodyPaint).apply { color = AndroidColor.rgb(148, 163, 184) }
                    } else {
                        bodyPaint
                    }
                    drawPaginatedLayout(itemText, paintToUse, MARGIN_H + 16f, USABLE_WIDTH - 16, bottomGap = 4f)
                }
                is MarkdownBlock.BlockQuote -> {
                    val span = buildInlineSpannable(block.text, mutedPaint.color)
                    val layout = StaticLayout.Builder
                        .obtain(span, 0, span.length, mutedPaint, USABLE_WIDTH - 22)
                        .setLineSpacing(2f, 1.15f)
                        .setIncludePad(false)
                        .build()
                    val boxH = layout.height + 12f
                    ensureSpace(boxH + 8f)
                    fillPaint.color = AndroidColor.rgb(248, 250, 252)
                    canvas?.drawRoundRect(RectF(MARGIN_H, y, PAGE_WIDTH - MARGIN_H, y + boxH), 5f, 5f, fillPaint)
                    fillPaint.color = AndroidColor.rgb(37, 99, 235)
                    canvas?.drawRect(MARGIN_H, y, MARGIN_H + 3f, y + boxH, fillPaint)
                    drawLayout(layout, MARGIN_H + 12f, y + 6f)
                    y += boxH + 8f
                }
                is MarkdownBlock.Callout -> {
                    val (accent, bg) = calloutColors(block.type)
                    val headerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = accent
                        textSize = 10.5f
                        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    }
                    val bodySpan = buildInlineSpannable(block.content, bodyPaint.color)
                    val bodyLayout = if (block.content.isNotBlank()) {
                        StaticLayout.Builder
                            .obtain(bodySpan, 0, bodySpan.length, bodyPaint, USABLE_WIDTH - 26)
                            .setLineSpacing(2f, 1.14f)
                            .setIncludePad(false)
                            .build()
                    } else null
                    val boxH = 26f + (bodyLayout?.let { it.height + 6f } ?: 0f)
                    ensureSpace(boxH + 10f)
                    val rect = RectF(MARGIN_H, y, PAGE_WIDTH - MARGIN_H, y + boxH)
                    fillPaint.color = bg
                    canvas?.drawRoundRect(rect, 6f, 6f, fillPaint)
                    fillPaint.color = accent
                    canvas?.drawRect(MARGIN_H, y, MARGIN_H + 3.5f, y + boxH, fillPaint)
                    canvas?.drawText(block.title, MARGIN_H + 12f, y + 16f, headerPaint)
                    if (bodyLayout != null) {
                        drawLayout(bodyLayout, MARGIN_H + 12f, y + 24f)
                    }
                    y += boxH + 9f
                }
                is MarkdownBlock.CodeBlock -> {
                    val lang = block.language?.uppercase(Locale.ROOT)
                    val codeText = block.code.ifEmpty { " " }
                    val layout = StaticLayout.Builder
                        .obtain(codeText, 0, codeText.length, codePaint, USABLE_WIDTH - 24)
                        .setLineSpacing(1.5f, 1.12f)
                        .setIncludePad(false)
                        .build()
                    val headerH = if (lang != null) 14f else 0f
                    val boxH = layout.height + 16f + headerH
                    if (boxH <= maxY - MARGIN_TOP) {
                        ensureSpace(boxH + 8f)
                        fillPaint.color = AndroidColor.rgb(241, 245, 249)
                        val rect = RectF(MARGIN_H, y, PAGE_WIDTH - MARGIN_H, y + boxH)
                        canvas?.drawRoundRect(rect, 6f, 6f, fillPaint)
                        strokePaint.color = AndroidColor.rgb(203, 213, 225)
                        canvas?.drawRoundRect(rect, 6f, 6f, strokePaint)
                        if (lang != null) {
                            val lp = TextPaint(metaPaint).apply {
                                textSize = 7.5f
                                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                            }
                            canvas?.drawText(lang, MARGIN_H + 12f, y + 12f, lp)
                        }
                        drawLayout(layout, MARGIN_H + 12f, y + 8f + headerH)
                        y += boxH + 9f
                    } else {
                        drawPaginatedLayout(codeText, codePaint, MARGIN_H + 8f, USABLE_WIDTH - 16, bottomGap = 8f)
                    }
                }
                is MarkdownBlock.MathBlock -> {
                    val pretty = MarkdownUtils.prettyFormatEquation(block.formula)
                    val layout = StaticLayout.Builder
                        .obtain(pretty, 0, pretty.length, mathPaint, USABLE_WIDTH - 28)
                        .setAlignment(Layout.Alignment.ALIGN_CENTER)
                        .setLineSpacing(2f, 1.15f)
                        .setIncludePad(false)
                        .build()
                    val boxH = layout.height + 20f
                    ensureSpace(boxH + 8f)
                    val rect = RectF(MARGIN_H, y, PAGE_WIDTH - MARGIN_H, y + boxH)
                    fillPaint.color = AndroidColor.rgb(239, 246, 255)
                    canvas?.drawRoundRect(rect, 6f, 6f, fillPaint)
                    strokePaint.color = AndroidColor.rgb(191, 219, 254)
                    canvas?.drawRoundRect(rect, 6f, 6f, strokePaint)
                    drawLayout(layout, MARGIN_H + 14f, y + 10f)
                    y += boxH + 9f
                }
                is MarkdownBlock.Table -> renderTable(block)
                is MarkdownBlock.Image -> renderImage(context, block)
            }
        }

        private fun renderTable(block: MarkdownBlock.Table) {
            val colCount = block.headers.size.coerceAtLeast(1)
            val colW = USABLE_WIDTH.toFloat() / colCount
            val cellPad = 5f
            val cellInnerW = (colW - cellPad * 2f).toInt().coerceAtLeast(24)

            val hPaint = TextPaint(bodyPaint).apply {
                color = AndroidColor.rgb(29, 78, 216)
                textSize = 9.5f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val cPaint = TextPaint(bodyPaint).apply { textSize = 9.3f }

            fun measureRow(cells: List<String>, paint: TextPaint): Pair<List<StaticLayout>, Float> {
                val layouts = (0 until colCount).map { idx ->
                    val cellText = buildInlineSpannable(cells.getOrElse(idx) { "" }, paint.color)
                    StaticLayout.Builder
                        .obtain(cellText, 0, cellText.length, paint, cellInnerW)
                        .setIncludePad(false)
                        .build()
                }
                val maxH = (layouts.maxOfOrNull { it.height } ?: 12) + cellPad * 2f
                return layouts to maxH
            }

            val (headerLayouts, headerH) = measureRow(block.headers, hPaint)
            ensureSpace(headerH + 22f)
            fillPaint.color = AndroidColor.rgb(239, 246, 255)
            canvas?.drawRect(MARGIN_H, y, MARGIN_H + USABLE_WIDTH, y + headerH, fillPaint)
            strokePaint.color = AndroidColor.rgb(203, 213, 225)
            canvas?.drawRect(MARGIN_H, y, MARGIN_H + USABLE_WIDTH, y + headerH, strokePaint)
            headerLayouts.forEachIndexed { idx, layout ->
                drawLayout(layout, MARGIN_H + idx * colW + cellPad, y + cellPad)
            }
            y += headerH

            block.rows.forEachIndexed { rowIndex, row ->
                val (rowLayouts, rowH) = measureRow(row, cPaint)
                if (y + rowH > maxY) {
                    newPage()
                    // Re-draw header row on page break
                    fillPaint.color = AndroidColor.rgb(239, 246, 255)
                    canvas?.drawRect(MARGIN_H, y, MARGIN_H + USABLE_WIDTH, y + headerH, fillPaint)
                    strokePaint.color = AndroidColor.rgb(203, 213, 225)
                    canvas?.drawRect(MARGIN_H, y, MARGIN_H + USABLE_WIDTH, y + headerH, strokePaint)
                    headerLayouts.forEachIndexed { idx, layout ->
                        drawLayout(layout, MARGIN_H + idx * colW + cellPad, y + cellPad)
                    }
                    y += headerH
                }
                if (rowIndex % 2 == 1) {
                    fillPaint.color = AndroidColor.rgb(248, 250, 252)
                    canvas?.drawRect(MARGIN_H, y, MARGIN_H + USABLE_WIDTH, y + rowH, fillPaint)
                }
                strokePaint.color = AndroidColor.rgb(226, 232, 240)
                canvas?.drawRect(MARGIN_H, y, MARGIN_H + USABLE_WIDTH, y + rowH, strokePaint)
                rowLayouts.forEachIndexed { idx, layout ->
                    drawLayout(layout, MARGIN_H + idx * colW + cellPad, y + cellPad)
                }
                y += rowH
            }
            y += 9f
        }

        private fun renderImage(context: Context, block: MarkdownBlock.Image) {
            val file = AttachmentStore.resolveFile(context, block.path)
            val bitmap = file?.let { decodeExifCorrectedBitmap(it.absolutePath, maxEdge = 1200) }
            if (bitmap == null) {
                val label = block.alt.ifBlank { block.path.substringAfterLast('/') }
                drawParagraph("[Image: $label]", muted = true)
                return
            }
            try {
                val aspect = if (bitmap.width > 0) bitmap.height.toFloat() / bitmap.width.toFloat() else 0.6f
                val drawW = USABLE_WIDTH.toFloat()
                val drawH = (drawW * aspect).coerceAtMost(320f)
                val finalW = if (drawW * aspect > 320f && aspect > 0f) drawH / aspect else drawW
                val captionH = if (block.alt.isNotBlank()) 16f else 0f
                ensureSpace(drawH + captionH + 10f)
                val left = MARGIN_H + (USABLE_WIDTH - finalW) / 2f
                val dst = RectF(left, y, left + finalW, y + drawH)
                val src = Rect(0, 0, bitmap.width, bitmap.height)
                canvas?.drawBitmap(bitmap, src, dst, null)
                strokePaint.color = AndroidColor.rgb(226, 232, 240)
                canvas?.drawRect(dst, strokePaint)
                y += drawH + 4f
                if (block.alt.isNotBlank()) {
                    canvas?.drawText(block.alt.take(80), left, y + 10f, mutedPaint)
                    y += captionH
                }
                y += 8f
            } finally {
                bitmap.recycle()
            }
        }

        private fun calloutColors(type: CalloutType): Pair<Int, Int> = when (type) {
            CalloutType.NOTE -> AndroidColor.rgb(37, 99, 235) to AndroidColor.rgb(239, 246, 255)
            CalloutType.TIP -> AndroidColor.rgb(13, 148, 136) to AndroidColor.rgb(240, 253, 250)
            CalloutType.IMPORTANT -> AndroidColor.rgb(124, 58, 237) to AndroidColor.rgb(245, 243, 255)
            CalloutType.WARNING -> AndroidColor.rgb(217, 119, 6) to AndroidColor.rgb(255, 251, 235)
            CalloutType.DANGER -> AndroidColor.rgb(220, 38, 38) to AndroidColor.rgb(254, 242, 242)
            CalloutType.SUCCESS -> AndroidColor.rgb(22, 163, 74) to AndroidColor.rgb(240, 253, 244)
            CalloutType.INFO -> AndroidColor.rgb(2, 132, 199) to AndroidColor.rgb(240, 249, 255)
            CalloutType.QUESTION -> AndroidColor.rgb(202, 138, 4) to AndroidColor.rgb(254, 252, 232)
            CalloutType.EXAMPLE -> AndroidColor.rgb(79, 70, 229) to AndroidColor.rgb(238, 242, 255)
            CalloutType.QUOTE -> AndroidColor.rgb(71, 85, 105) to AndroidColor.rgb(248, 250, 252)
        }

        fun finishAndStampFooters() {
            closeCurrentPage()
        }
    }
}
