package com.booxstickies.app.canvas

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import com.booxstickies.app.model.InkStroke
import com.booxstickies.app.model.NoteField
import com.booxstickies.app.model.NoteTemplate
import com.booxstickies.app.model.StickyNote
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.min

/**
 * Renders any [StickyNote] and its [NoteTemplate] to a crisp, high-contrast PNG
 * suitable for email attachments and grid card thumbnails.
 */
object NoteImageRenderer {

    const val EXPORT_WIDTH_PX = 1440
    const val EXPORT_HEIGHT_PX = 1920

    private const val OUTER_MARGIN = 40f
    private const val FOOTER_HEIGHT = 48f
    private const val HEADER_HEIGHT = 68f

    data class FieldBoxMetrics(
        val field: NoteField,
        val boxRect: RectF,
        val headerRect: RectF,
        val writableRect: RectF
    )

    fun computeFieldMetrics(
        template: NoteTemplate,
        widthPx: Int = EXPORT_WIDTH_PX,
        heightPx: Int = EXPORT_HEIGHT_PX
    ): List<FieldBoxMetrics> {
        val left = OUTER_MARGIN
        val right = widthPx - OUTER_MARGIN
        val top = OUTER_MARGIN
        val usableHeight = (heightPx - OUTER_MARGIN * 2f - FOOTER_HEIGHT).coerceAtLeast(1f)
        val totalWeight = template.totalWeight

        val result = mutableListOf<FieldBoxMetrics>()
        var currentTop = top
        template.fields.forEachIndexed { index, field ->
            val boxHeight = if (index == template.fields.lastIndex) {
                (heightPx - OUTER_MARGIN - FOOTER_HEIGHT) - currentTop
            } else {
                usableHeight * (field.weight / totalWeight)
            }
            val boxBottom = currentTop + boxHeight
            val boxRect = RectF(left, currentTop, right, boxBottom)
            val effectiveHeaderH = min(HEADER_HEIGHT, boxHeight * 0.32f)
            val headerRect = RectF(left, currentTop, right, currentTop + effectiveHeaderH)
            val writableRect = RectF(left, currentTop + effectiveHeaderH, right, boxBottom)
            result.add(FieldBoxMetrics(field, boxRect, headerRect, writableRect))
            currentTop = boxBottom
        }
        return result
    }

    fun renderToPng(
        note: StickyNote,
        outputFile: File,
        widthPx: Int = EXPORT_WIDTH_PX,
        heightPx: Int = EXPORT_HEIGHT_PX
    ): File {
        val bitmap = renderBitmap(note, widthPx, heightPx)
        try {
            outputFile.parentFile?.mkdirs()
            val tempFile = File(outputFile.parentFile, "${outputFile.name}.tmp")
            FileOutputStream(tempFile).use { stream ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
                stream.flush()
            }
            if (!tempFile.renameTo(outputFile)) {
                tempFile.copyTo(outputFile, overwrite = true)
                tempFile.delete()
            }
            return outputFile
        } finally {
            bitmap.recycle()
        }
    }

    fun renderBitmap(
        note: StickyNote,
        widthPx: Int = EXPORT_WIDTH_PX,
        heightPx: Int = EXPORT_HEIGHT_PX
    ): Bitmap {
        val template = note.template()
        val metrics = computeFieldMetrics(template, widthPx, heightPx)
        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = 5f
        }
        val headerFillPaint = Paint().apply {
            color = Color.rgb(240, 240, 240)
            style = Paint.Style.FILL
        }
        val headerDividerPaint = Paint().apply {
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
        }
        val ruledLinePaint = Paint().apply {
            color = Color.rgb(218, 218, 218)
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 32f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(80, 80, 80)
            textSize = 24f
            typeface = Typeface.MONOSPACE
        }
        val inkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = 5.5f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.FILL
        }

        metrics.forEach { box ->
            canvas.drawRect(box.headerRect, headerFillPaint)
            canvas.drawLine(
                box.headerRect.left,
                box.headerRect.bottom,
                box.headerRect.right,
                box.headerRect.bottom,
                headerDividerPaint
            )

            val baseline = box.headerRect.centerY() -
                (labelPaint.descent() + labelPaint.ascent()) * 0.5f
            canvas.drawText(box.field.label, box.headerRect.left + 22f, baseline, labelPaint)

            if (box.field.showRuledLines) {
                var lineY = box.writableRect.top + 86f
                while (lineY < box.writableRect.bottom - 24f) {
                    canvas.drawLine(
                        box.writableRect.left + 20f,
                        lineY,
                        box.writableRect.right - 20f,
                        lineY,
                        ruledLinePaint
                    )
                    lineY += 86f
                }
            }

            // Render field strokes
            val strokes = note.strokesByField[box.field.id].orEmpty()
            if (strokes.isNotEmpty()) {
                canvas.save()
                canvas.clipRect(box.writableRect)
                strokes.forEach { stroke ->
                    drawStroke(canvas, box.writableRect, stroke, inkPaint, dotPaint)
                }
                canvas.restore()
            }

            canvas.drawRect(box.boxRect, borderPaint)
        }

        // Footer metadata
        val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
            .format(Date(note.updatedAtMs))
        canvas.drawText(
            "Boox Sticky Notes  |  ${template.name}  |  $timestamp",
            OUTER_MARGIN,
            heightPx - 18f,
            footerPaint
        )

        return bitmap
    }

    private fun drawStroke(
        canvas: Canvas,
        rect: RectF,
        stroke: InkStroke,
        inkPaint: Paint,
        dotPaint: Paint
    ) {
        val pts = stroke.points
        if (pts.isEmpty()) return

        val dynamicWidth = (stroke.baseWidthRatio * rect.width()).coerceIn(3.5f, 8.0f)
        inkPaint.strokeWidth = dynamicWidth

        if (pts.size == 1) {
            val sx = rect.left + pts[0].x * rect.width()
            val sy = rect.top + pts[0].y * rect.height()
            canvas.drawCircle(sx, sy, dynamicWidth * 0.55f, dotPaint)
            return
        }

        val path = Path()
        var prevX = rect.left + pts[0].x * rect.width()
        var prevY = rect.top + pts[0].y * rect.height()
        path.moveTo(prevX, prevY)
        for (i in 1 until pts.size) {
            val cx = rect.left + pts[i].x * rect.width()
            val cy = rect.top + pts[i].y * rect.height()
            val midX = (prevX + cx) * 0.5f
            val midY = (prevY + cy) * 0.5f
            path.quadTo(prevX, prevY, midX, midY)
            prevX = cx
            prevY = cy
        }
        path.lineTo(prevX, prevY)
        canvas.drawPath(path, inkPaint)
    }
}
