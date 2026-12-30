package com.booxstickies.app.eink

import android.graphics.Rect
import android.os.Build
import android.view.View

/**
 * Zero-dependency low-latency fallback for standard Android displays and BOOX devices
 * running without the optional Onyx Pen SDK bundled.
 *
 * Pairs with [com.booxstickies.app.canvas.StructuredInkCanvasView]'s unbuffered dispatch,
 * historical event batching, and dirty-rect invalidation for crisp, fast stylus ink.
 */
class StandardCanvasPenBridge : EInkPenBridge {

    override val backendName: String
        get() = if (isBooxHardware()) {
            "Standard Low-Latency Canvas (BOOX device detected — optional Onyx SDK not bundled)"
        } else {
            "Standard Low-Latency Canvas"
        }

    override val isHardwareBooxMode: Boolean = false

    override fun attach(hostView: View) {
        // Ensure software/hardware layer stays crisp without e-ink-hostile animations
        hostView.isHapticFeedbackEnabled = false
    }

    override fun updateDrawingBounds(limitRect: Rect, excludeRects: List<Rect>) {
        // No-op: StructuredInkCanvasView clips drawing directly to each field rect.
    }

    override fun setRawDrawingEnabled(enabled: Boolean) {
        // No-op in standard Canvas mode.
    }

    override fun setStrokeWidth(widthPx: Float) {
        // Handled directly by StructuredInkCanvasView Paint.
    }

    override fun requestCleanRefresh(hostView: View) {
        hostView.invalidate()
    }

    override fun detach() {
        // No-op.
    }

    companion object {
        fun isBooxHardware(): Boolean {
            val brand = Build.BRAND.orEmpty()
            val manufacturer = Build.MANUFACTURER.orEmpty()
            return brand.contains("onyx", ignoreCase = true) ||
                brand.contains("boox", ignoreCase = true) ||
                manufacturer.contains("onyx", ignoreCase = true)
        }
    }
}
