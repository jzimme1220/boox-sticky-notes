package com.booxstickies.app.eink

import android.graphics.Rect
import android.view.View

/**
 * Abstraction over hardware e-ink stylus acceleration (Onyx BOOX Pen SDK)
 * with a guaranteed standard Android Canvas fallback.
 */
interface EInkPenBridge {
    /** Human-readable name shown in Settings diagnostics. */
    val backendName: String

    /** True when hardware BOOX EPD raw-drawing acceleration is active. */
    val isHardwareBooxMode: Boolean

    fun attach(hostView: View)
    fun updateDrawingBounds(limitRect: Rect, excludeRects: List<Rect> = emptyList())
    fun setRawDrawingEnabled(enabled: Boolean)
    fun setStrokeWidth(widthPx: Float)
    fun requestCleanRefresh(hostView: View)
    fun detach()
}

object EInkPenBridgeFactory {
    fun create(): EInkPenBridge {
        return if (BooxReflectionPenBridge.isBooxSdkAvailable()) {
            BooxReflectionPenBridge()
        } else {
            StandardCanvasPenBridge()
        }
    }
}
