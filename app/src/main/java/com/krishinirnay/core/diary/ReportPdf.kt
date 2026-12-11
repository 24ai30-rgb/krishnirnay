package com.krishinirnay.core.diary

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.krishinirnay.core.network.sampleSize
import com.krishinirnay.core.photo.newSharedFile
import com.krishinirnay.core.photo.uriFor
import java.io.File
import kotlin.math.max

/** Draws a [SeasonReport] on A4 pages with Android's own PdfDocument. StaticLayout shapes Hindi and Marathi correctly. */
class ReportPdf(private val context: Context, private val photo: (String) -> File) {
    private val pdf = PdfDocument()
    private var page: PdfDocument.Page? = null
    private var number = 0
    private var y = 0f

    fun write(report: SeasonReport): Uri = try {
        newPage(report)
        text(report.title, 20f, bold = true)
        text(report.period, 12f)
        gap(8f)
        report.facts.forEach { (name, value) -> text("$name: $value", 11f) }
        gap(10f)
        report.totals.forEach { (name, value) -> text("$name: $value", 12f, bold = true) }
        gap(10f)
        report.lines.forEach { line -> entry(report, line) }
        finishPage(report)
        val file = newSharedFile(context, "krishinirnay_season_report.pdf")
        file.outputStream().use(pdf::writeTo)
        uriFor(context, file)
    } finally {
        pdf.close()
    }

    private fun entry(report: SeasonReport, line: ReportLine) {
        val body = listOfNotNull(line.detail.ifBlank { null }, line.place).joinToString("\n")
        val head = layout("${line.time}   ${line.title}", 11f, bold = true)
        val details = body.ifBlank { null }?.let { layout(it, 10f) }
        val picture = line.photo?.let(photo)?.takeIf { it.exists() }?.let(::small)
        val scale = picture?.let { minOf(PHOTO_WIDTH / it.width, PHOTO_HEIGHT / it.height) } ?: 0f
        val height = head.height + (details?.height ?: 0) + (picture?.let { it.height * scale + 4f } ?: 0f) + 8f
        if (y + height > BOTTOM) {
            finishPage(report)
            newPage(report)
        }
        draw(head)
        details?.let(::draw)
        picture?.let {
            val canvas = canvas()
            canvas.save()
            canvas.translate(MARGIN, y + 4f)
            canvas.scale(scale, scale)
            canvas.drawBitmap(it, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG))
            canvas.restore()
            y += it.height * scale + 4f
            it.recycle()
        }
        gap(8f)
    }

    private fun newPage(report: SeasonReport) {
        page = pdf.startPage(PdfDocument.PageInfo.Builder(WIDTH, HEIGHT, ++number).create())
        y = MARGIN
        if (report.demo) text("DEMO DATA", 12f, bold = true, color = Color.rgb(176, 0, 32))
    }

    private fun finishPage(report: SeasonReport) {
        val note = layout("${report.note}   $number", 8f, color = Color.DKGRAY)
        y = HEIGHT - 12f - note.height
        draw(note)
        pdf.finishPage(page)
    }

    private fun canvas(): Canvas = page!!.canvas

    private fun gap(size: Float) { y += size }

    private fun text(text: String, size: Float, bold: Boolean = false, color: Int = Color.BLACK) = draw(layout(text, size, bold, color))

    private fun draw(layout: StaticLayout) {
        val canvas = canvas()
        canvas.save()
        canvas.translate(MARGIN, y)
        layout.draw(canvas)
        canvas.restore()
        y += layout.height
    }

    private fun layout(text: String, size: Float, bold: Boolean = false, color: Int = Color.BLACK): StaticLayout {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = size; this.color = color; typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT }
        return StaticLayout.Builder.obtain(text, 0, text.length, paint, (WIDTH - 2 * MARGIN).toInt()).setAlignment(Layout.Alignment.ALIGN_NORMAL).build()
    }

    /** Small enough that a season of photos fits the memory of a 2 GB phone and the PDF can still be sent. */
    private fun small(file: File) = BitmapFactory.Options().run {
        inJustDecodeBounds = true
        BitmapFactory.decodeFile(file.path, this)
        inJustDecodeBounds = false
        inSampleSize = sampleSize(max(outWidth, outHeight), atLeast = 500)
        BitmapFactory.decodeFile(file.path, this)
    }

    private companion object {
        // A4 in points
        const val WIDTH = 595
        const val HEIGHT = 842
        const val MARGIN = 40f
        const val BOTTOM = HEIGHT - 50f
        const val PHOTO_WIDTH = 260f
        const val PHOTO_HEIGHT = 200f
    }
}
