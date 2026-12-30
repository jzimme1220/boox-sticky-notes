package com.booxstickies.app.canvas

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import com.booxstickies.app.eink.EInkPenBridge
import com.booxstickies.app.eink.EInkPenBridgeFactory
import com.booxstickies.app.model.InkPoint
import com.booxstickies.app.model.InkStroke
import com.booxstickies.app.model.NoteField
import com.booxstickies.app.model.NoteTemplate
import com.booxstickies.app.model.NoteTemplates
import java.util.UUID
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * High-contrast, low-latency handwriting canvas dynamically laid out from a [NoteTemplate].
 *
 * Features tailored for BOOX e-ink tablets:
 * - Zero animations, pure black-on-white contrast, crisp field borders.
 * - Unbuffered touch dispatch + historical stylus point sampling for 240Hz+ Wacom EMR pens.
 * - Per-field stroke isolation (strokes stay bound to the field where pen-down occurred).
 * - Automatic stylus tail/button eraser + manual stroke eraser + Undo stack.
 * - Optional palm rejection (ignores finger touches while keeping stylus active).
 * - Optional BOOX Onyx EPD acceleration via [EInkPenBridge] with standard Canvas fallback.
 */
class StructuredInkCanvasView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    enum class ToolMode {
        PEN,
        ERASER
    }

    private data class FieldRegion(
        val field: NoteField,
        val boxRect: RectF,
        val headerRect: RectF,
        val writableRect: RectF
    )

    private sealed class UndoAction {
        data class StrokeAdded(val stroke: InkStroke) : UndoAction()
        data class StrokesErased(val strokes: List<InkStroke>) : UndoAction()
        data class ClearedAll(val snapshot: Map<String, List<InkStroke>>) : UndoAction()
    }

    var template: NoteTemplate = NoteTemplates.defaultTemplate()
        set(value) {
            field = value
            computeFieldRegions(width, height)
            rebuildBackingBitmap()
            invalidate()
        }

    var toolMode: ToolMode = ToolMode.PEN
        set(value) {
            field = value
            penBridge.setRawDrawingEnabled(value == ToolMode.PEN)
        }

    var stylusOnly: Boolean = false

    var onInkChangedListener: (() -> Unit)? = null

    val penBridge: EInkPenBridge = EInkPenBridgeFactory.create()

    private val strokesByField = linkedMapOf<String, MutableList<InkStroke>>()
    private val undoStack = ArrayDeque<UndoAction>()
    private val fieldRegions = mutableListOf<FieldRegion>()

    // Backing bitmap caches static template chrome + completed strokes for fast e-ink redraws
    private var backingBitmap: Bitmap? = null
    private var backingCanvas: Canvas? = null

    // Active stroke state during pen-down -> pen-up
    private var activeFieldRegion: FieldRegion? = null
    private val activePoints = mutableListOf<InkPoint>()
    private val activePath = Path()
    private var lastScreenX = 0f
    private var lastScreenY = 0f
    private var isErasingGesture = false
    private val erasedDuringGesture = mutableListOf<InkStroke>()

    private val density = resources.displayMetrics.density
    private val outerMarginPx = 10f * density
    private val headerHeightPx = 30f * density
    private val eraseRadiusPx = 20f * density
    private val defaultStrokeWidthPx = 2.6f * density

    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        style = Paint.Style.STROKE
        strokeWidth = 2.2f * density
    }

    private val headerFillPaint = Paint().apply {
        color = Color.rgb(240, 240, 240)
        style = Paint.Style.FILL
    }

    private val headerDividerPaint = Paint().apply {
        color = Color.BLACK
        style = Paint.Style.STROKE
        strokeWidth = 1.2f * density
    }

    private val ruledLinePaint = Paint().apply {
        color = Color.rgb(212, 212, 212)
        style = Paint.Style.STROKE
        strokeWidth = 1.0f * density
    }

    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        textSize = 13.5f * density
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }

    private val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(105, 105, 105)
        textSize = 12f * density
        typeface = Typeface.DEFAULT
        textAlign = Paint.Align.RIGHT
    }

    private val inkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        style = Paint.Style.STROKE
        strokeWidth = defaultStrokeWidthPx
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        style = Paint.Style.FILL
    }

    init {
        setBackgroundColor(Color.WHITE)
        isFocusable = true
        isFocusableInTouchMode = true
        isHapticFeedbackEnabled = false
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        penBridge.attach(this)
        penBridge.setStrokeWidth(defaultStrokeWidthPx)
    }

    override fun onDetachedFromWindow() {
        penBridge.detach()
        backingBitmap?.recycle()
        backingBitmap = null
        backingCanvas = null
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0 || h <= 0) return
        computeFieldRegions(w, h)
        penBridge.updateDrawingBounds(
            Rect(
                outerMarginPx.toInt(),
                outerMarginPx.toInt(),
                (w - outerMarginPx).toInt(),
                (h - outerMarginPx).toInt()
            )
        )
        rebuildBackingBitmap()
    }

    fun loadStrokes(existing: Map<String, List<InkStroke>>) {
        strokesByField.clear()
        undoStack.clear()
        existing.forEach { (fieldId, list) ->
            strokesByField[fieldId] = list.toMutableList()
        }
        rebuildBackingBitmap()
        invalidate()
    }

    fun exportStrokesByField(): Map<String, List<InkStroke>> {
        val result = linkedMapOf<String, List<InkStroke>>()
        template.fields.forEach { field ->
            val list = strokesByField[field.id].orEmpty()
            if (list.isNotEmpty()) {
                result[field.id] = list.toList()
            }
        }
        return result
    }

    fun hasAnyInk(): Boolean = strokesByField.values.any { it.isNotEmpty() }

    fun canUndo(): Boolean = undoStack.isNotEmpty()

    fun undoLastAction(): Boolean {
        val action = undoStack.removeLastOrNull() ?: return false
        when (action) {
            is UndoAction.StrokeAdded -> {
                strokesByField[action.stroke.fieldId]?.removeAll { it.id == action.stroke.id }
            }
            is UndoAction.StrokesErased -> {
                action.strokes.forEach { stroke ->
                    strokesByField.getOrPut(stroke.fieldId) { mutableListOf() }.add(stroke)
                }
            }
            is UndoAction.ClearedAll -> {
                strokesByField.clear()
                action.snapshot.forEach { (fieldId, list) ->
                    strokesByField[fieldId] = list.toMutableList()
                }
            }
        }
        rebuildBackingBitmap()
        penBridge.requestCleanRefresh(this)
        onInkChangedListener?.invoke()
        return true
    }

    fun clearAll() {
        if (!hasAnyInk()) return
        undoStack.addLast(UndoAction.ClearedAll(exportStrokesByField()))
        strokesByField.clear()
        rebuildBackingBitmap()
        penBridge.requestCleanRefresh(this)
        onInkChangedListener?.invoke()
    }

    fun setHardwareRawDrawingPaused(paused: Boolean) {
        penBridge.setRawDrawingEnabled(!paused && toolMode == ToolMode.PEN)
    }

    override fun onDraw(canvas: Canvas) {
        val bmp = backingBitmap
        if (bmp != null && !bmp.isRecycled) {
            canvas.drawBitmap(bmp, 0f, 0f, null)
        } else {
            canvas.drawColor(Color.WHITE)
            drawTemplateChrome(canvas)
            drawAllCompletedStrokes(canvas)
        }

        // Draw active in-progress stroke directly on top
        val activeRegion = activeFieldRegion
        if (activeRegion != null && activePoints.isNotEmpty()) {
            canvas.save()
            canvas.clipRect(activeRegion.writableRect)
            if (activePoints.size == 1) {
                val p = activePoints[0]
                val sx = denormX(p.x, activeRegion.writableRect)
                val sy = denormY(p.y, activeRegion.writableRect)
                canvas.drawCircle(sx, sy, defaultStrokeWidthPx * 0.55f, dotPaint)
            } else {
                canvas.drawPath(activePath, inkPaint)
            }
            canvas.restore()
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val toolType = event.getToolType(0)
        if (stylusOnly && toolType == MotionEvent.TOOL_TYPE_FINGER) {
            return false
        }

        val effectiveErasing = toolMode == ToolMode.ERASER ||
            toolType == MotionEvent.TOOL_TYPE_ERASER ||
            (event.buttonState and MotionEvent.BUTTON_STYLUS_PRIMARY) != 0

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                requestUnbufferedDispatch(event)
                parent?.requestDisallowInterceptTouchEvent(true)
                isErasingGesture = effectiveErasing
                if (isErasingGesture) {
                    erasedDuringGesture.clear()
                    eraseNear(event.x, event.y)
                } else {
                    beginStroke(event)
                }
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (isErasingGesture) {
                    for (i in 0 until event.historySize) {
                        eraseNear(event.getHistoricalX(i), event.getHistoricalY(i))
                    }
                    eraseNear(event.x, event.y)
                } else {
                    appendStrokePoints(event)
                }
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (isErasingGesture) {
                    if (erasedDuringGesture.isNotEmpty()) {
                        undoStack.addLast(UndoAction.StrokesErased(erasedDuringGesture.toList()))
                        erasedDuringGesture.clear()
                        onInkChangedListener?.invoke()
                    }
                } else {
                    finishStroke()
                }
                isErasingGesture = false
                parent?.requestDisallowInterceptTouchEvent(false)
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun beginStroke(event: MotionEvent) {
        val region = findRegionForPoint(event.x, event.y) ?: return
        activeFieldRegion = region
        activePoints.clear()
        activePath.reset()

        val clampedX = event.x.coerceIn(region.writableRect.left, region.writableRect.right)
        val clampedY = event.y.coerceIn(region.writableRect.top, region.writableRect.bottom)
        activePath.moveTo(clampedX, clampedY)
        lastScreenX = clampedX
        lastScreenY = clampedY

        activePoints.add(
            InkPoint(
                x = normX(clampedX, region.writableRect),
                y = normY(clampedY, region.writableRect),
                timestampMs = event.eventTime,
                pressure = event.pressure.coerceIn(0.2f, 1.5f)
            )
        )
        invalidateDirty(clampedX, clampedY, clampedX, clampedY)
    }

    private fun appendStrokePoints(event: MotionEvent) {
        val region = activeFieldRegion ?: return
        var minX = lastScreenX
        var maxX = lastScreenX
        var minY = lastScreenY
        var maxY = lastScreenY

        fun pushPoint(rawX: Float, rawY: Float, timeMs: Long, pressure: Float) {
            val cx = rawX.coerceIn(region.writableRect.left, region.writableRect.right)
            val cy = rawY.coerceIn(region.writableRect.top, region.writableRect.bottom)
            if (hypot(cx - lastScreenX, cy - lastScreenY) < 1.2f) return

            val midX = (lastScreenX + cx) * 0.5f
            val midY = (lastScreenY + cy) * 0.5f
            activePath.quadTo(lastScreenX, lastScreenY, midX, midY)

            minX = min(minX, min(cx, midX))
            maxX = max(maxX, max(cx, midX))
            minY = min(minY, min(cy, midY))
            maxY = max(maxY, max(cy, midY))

            lastScreenX = cx
            lastScreenY = cy
            activePoints.add(
                InkPoint(
                    x = normX(cx, region.writableRect),
                    y = normY(cy, region.writableRect),
                    timestampMs = timeMs,
                    pressure = pressure.coerceIn(0.2f, 1.5f)
                )
            )
        }

        for (i in 0 until event.historySize) {
            pushPoint(
                event.getHistoricalX(i),
                event.getHistoricalY(i),
                event.getHistoricalEventTime(i),
                event.getHistoricalPressure(i)
            )
        }
        pushPoint(event.x, event.y, event.eventTime, event.pressure)

        invalidateDirty(minX, minY, maxX, maxY)
    }

    private fun finishStroke() {
        val region = activeFieldRegion ?: return
        if (activePoints.isNotEmpty()) {
            val widthRatio = if (region.writableRect.width() > 0f) {
                defaultStrokeWidthPx / region.writableRect.width()
            } else {
                0.0032f
            }
            val wasEmpty = strokesByField[region.field.id].isNullOrEmpty()
            val stroke = InkStroke(
                id = UUID.randomUUID().toString(),
                fieldId = region.field.id,
                points = activePoints.toList(),
                baseWidthRatio = widthRatio
            )
            strokesByField.getOrPut(region.field.id) { mutableListOf() }.add(stroke)
            undoStack.addLast(UndoAction.StrokeAdded(stroke))

            if (wasEmpty) {
                // Redraw once to clear the field's hint label cleanly
                rebuildBackingBitmap()
            } else {
                backingCanvas?.let { canvas ->
                    drawSingleStroke(canvas, region, stroke)
                }
            }
            onInkChangedListener?.invoke()
        }

        activeFieldRegion = null
        activePoints.clear()
        activePath.reset()
        invalidate()
    }

    private fun eraseNear(screenX: Float, screenY: Float) {
        val region = findRegionForPoint(screenX, screenY) ?: return
        val fieldStrokes = strokesByField[region.field.id] ?: return
        if (fieldStrokes.isEmpty()) return

        val toRemove = fieldStrokes.filter { stroke ->
            strokeIntersectsCircle(stroke, region.writableRect, screenX, screenY, eraseRadiusPx)
        }

        if (toRemove.isNotEmpty()) {
            fieldStrokes.removeAll(toRemove)
            erasedDuringGesture.addAll(toRemove)
            rebuildBackingBitmap()
            invalidate(
                region.boxRect.left.toInt(),
                region.boxRect.top.toInt(),
                region.boxRect.right.toInt(),
                region.boxRect.bottom.toInt()
            )
        }
    }

    private fun strokeIntersectsCircle(
        stroke: InkStroke,
        rect: RectF,
        cx: Float,
        cy: Float,
        radius: Float
    ): Boolean {
        val rSq = radius * radius
        var prevX: Float? = null
        var prevY: Float? = null
        for (pt in stroke.points) {
            val sx = denormX(pt.x, rect)
            val sy = denormY(pt.y, rect)
            val dx = sx - cx
            val dy = sy - cy
            if (dx * dx + dy * dy <= rSq) return true
            if (prevX != null && prevY != null) {
                if (pointToSegmentDistanceSq(cx, cy, prevX, prevY, sx, sy) <= rSq) {
                    return true
                }
            }
            prevX = sx
            prevY = sy
        }
        return false
    }

    private fun pointToSegmentDistanceSq(
        px: Float,
        py: Float,
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float
    ): Float {
        val vx = x2 - x1
        val vy = y2 - y1
        val wx = px - x1
        val wy = py - y1
        val lenSq = vx * vx + vy * vy
        val t = if (lenSq <= 0.0001f) 0f else ((wx * vx + wy * vy) / lenSq).coerceIn(0f, 1f)
        val projX = x1 + t * vx
        val projY = y1 + t * vy
        val dx = px - projX
        val dy = py - projY
        return dx * dx + dy * dy
    }

    private fun computeFieldRegions(viewWidth: Int, viewHeight: Int) {
        fieldRegions.clear()
        if (viewWidth <= 0 || viewHeight <= 0) return

        val left = outerMarginPx
        val right = viewWidth - outerMarginPx
        val top = outerMarginPx
        val usableHeight = (viewHeight - outerMarginPx * 2f).coerceAtLeast(1f)
        val totalWeight = template.totalWeight

        var currentTop = top
        template.fields.forEachIndexed { index, field ->
            val boxHeight = if (index == template.fields.lastIndex) {
                (viewHeight - outerMarginPx) - currentTop
            } else {
                usableHeight * (field.weight / totalWeight)
            }
            val boxBottom = currentTop + boxHeight
            val boxRect = RectF(left, currentTop, right, boxBottom)
            val effectiveHeaderH = min(headerHeightPx, boxHeight * 0.35f)
            val headerRect = RectF(left, currentTop, right, currentTop + effectiveHeaderH)
            val writableRect = RectF(left, currentTop + effectiveHeaderH, right, boxBottom)

            fieldRegions.add(FieldRegion(field, boxRect, headerRect, writableRect))
            currentTop = boxBottom
        }
    }

    private fun rebuildBackingBitmap() {
        if (width <= 0 || height <= 0) return
        val existing = backingBitmap
        val bmp = if (existing != null && !existing.isRecycled &&
            existing.width == width && existing.height == height
        ) {
            existing
        } else {
            existing?.recycle()
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        }
        backingBitmap = bmp
        val canvas = Canvas(bmp)
        backingCanvas = canvas

        canvas.drawColor(Color.WHITE)
        drawTemplateChrome(canvas)
        drawAllCompletedStrokes(canvas)
    }

    private fun drawTemplateChrome(canvas: Canvas) {
        val labelPaddingX = 10f * density
        val ruledSpacingPx = 38f * density

        fieldRegions.forEach { region ->
            // Header fill + bottom line
            canvas.drawRect(region.headerRect, headerFillPaint)
            canvas.drawLine(
                region.headerRect.left,
                region.headerRect.bottom,
                region.headerRect.right,
                region.headerRect.bottom,
                headerDividerPaint
            )

            // Field title label
            val textBaseline = region.headerRect.centerY() -
                (labelPaint.descent() + labelPaint.ascent()) * 0.5f
            canvas.drawText(
                region.field.label,
                region.headerRect.left + labelPaddingX,
                textBaseline,
                labelPaint
            )

            // Subtle hint text on the right only while the box is blank
            val hasStrokes = !strokesByField[region.field.id].isNullOrEmpty()
            if (!hasStrokes && region.field.hint.isNotBlank()) {
                canvas.drawText(
                    region.field.hint,
                    region.headerRect.right - labelPaddingX,
                    textBaseline,
                    hintPaint
                )
            }

            // Optional faint ruled lines for large free-form notes fields
            if (region.field.showRuledLines) {
                var lineY = region.writableRect.top + ruledSpacingPx
                while (lineY < region.writableRect.bottom - 10f * density) {
                    canvas.drawLine(
                        region.writableRect.left + 8f * density,
                        lineY,
                        region.writableRect.right - 8f * density,
                        lineY,
                        ruledLinePaint
                    )
                    lineY += ruledSpacingPx
                }
            }

            // Crisp outer box border
            canvas.drawRect(region.boxRect, borderPaint)
        }
    }

    private fun drawAllCompletedStrokes(canvas: Canvas) {
        fieldRegions.forEach { region ->
            val strokes = strokesByField[region.field.id].orEmpty()
            if (strokes.isEmpty()) return@forEach
            canvas.save()
            canvas.clipRect(region.writableRect)
            strokes.forEach { stroke ->
                drawSingleStroke(canvas, region, stroke)
            }
            canvas.restore()
        }
    }

    private fun drawSingleStroke(canvas: Canvas, region: FieldRegion, stroke: InkStroke) {
        val pts = stroke.points
        if (pts.isEmpty()) return

        canvas.save()
        canvas.clipRect(region.writableRect)
        if (pts.size == 1) {
            val sx = denormX(pts[0].x, region.writableRect)
            val sy = denormY(pts[0].y, region.writableRect)
            canvas.drawCircle(sx, sy, defaultStrokeWidthPx * 0.55f, dotPaint)
        } else {
            val path = Path()
            var prevX = denormX(pts[0].x, region.writableRect)
            var prevY = denormY(pts[0].y, region.writableRect)
            path.moveTo(prevX, prevY)
            for (i in 1 until pts.size) {
                val cx = denormX(pts[i].x, region.writableRect)
                val cy = denormY(pts[i].y, region.writableRect)
                val midX = (prevX + cx) * 0.5f
                val midY = (prevY + cy) * 0.5f
                path.quadTo(prevX, prevY, midX, midY)
                prevX = cx
                prevY = cy
            }
            path.lineTo(prevX, prevY)
            canvas.drawPath(path, inkPaint)
        }
        canvas.restore()
    }

    private fun findRegionForPoint(x: Float, y: Float): FieldRegion? {
        return fieldRegions.firstOrNull { it.writableRect.contains(x, y) }
            ?: fieldRegions.firstOrNull { it.boxRect.contains(x, y) }
    }

    private fun invalidateDirty(minX: Float, minY: Float, maxX: Float, maxY: Float) {
        val pad = defaultStrokeWidthPx * 2f + 6f
        invalidate(
            (minX - pad).toInt(),
            (minY - pad).toInt(),
            (maxX + pad).toInt(),
            (maxY + pad).toInt()
        )
    }

    private fun normX(px: Float, rect: RectF): Float =
        if (rect.width() <= 0f) 0f else ((px - rect.left) / rect.width()).coerceIn(0f, 1f)

    private fun normY(py: Float, rect: RectF): Float =
        if (rect.height() <= 0f) 0f else ((py - rect.top) / rect.height()).coerceIn(0f, 1f)

    private fun denormX(nx: Float, rect: RectF): Float = rect.left + nx * rect.width()

    private fun denormY(ny: Float, rect: RectF): Float = rect.top + ny * rect.height()
}
