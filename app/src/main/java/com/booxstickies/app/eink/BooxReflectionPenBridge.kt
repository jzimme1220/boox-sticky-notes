package com.booxstickies.app.eink

import android.graphics.Rect
import android.view.View

/**
 * Optional Onyx BOOX Pen SDK bridge resolved purely via reflection.
 *
 * When `com.onyx.android.sdk:onyxsdk-pen` and `onyxsdk-device` are uncommented in
 * `app/build.gradle.kts`, this bridge configures BOOX `TouchHelper` and `EpdController`
 * for direct hardware EPD ink rendering. All reflective calls are wrapped in `runCatching`
 * so any SDK version mismatch gracefully degrades without crashing.
 */
class BooxReflectionPenBridge : EInkPenBridge {

    override val backendName: String = "BOOX Native EPD Bridge (Onyx SDK)"
    override val isHardwareBooxMode: Boolean = true

    private var touchHelperInstance: Any? = null

    override fun attach(hostView: View) {
        runCatching {
            val touchHelperClass = Class.forName(TOUCH_HELPER_CLASS)
            val callbackClass = Class.forName(RAW_INPUT_CALLBACK_CLASS)
            val createMethod = touchHelperClass.getMethod(
                "create",
                View::class.java,
                callbackClass
            )
            // Attach without overriding standard MotionEvents by passing null callback if supported,
            // or rely on EpdController refresh optimization when TouchHelper requires a concrete subclass.
            touchHelperInstance = createMethod.invoke(null, hostView, null)
            setRawDrawingEnabled(true)
        }
    }

    override fun updateDrawingBounds(limitRect: Rect, excludeRects: List<Rect>) {
        val helper = touchHelperInstance ?: return
        runCatching {
            val method = helper.javaClass.getMethod(
                "setLimitRect",
                Rect::class.java,
                List::class.java
            )
            method.invoke(helper, limitRect, excludeRects)
        }
    }

    override fun setRawDrawingEnabled(enabled: Boolean) {
        val helper = touchHelperInstance ?: return
        runCatching {
            val openMethod = helper.javaClass.getMethod("openRawDrawing")
            val closeMethod = helper.javaClass.getMethod("closeRawDrawing")
            if (enabled) {
                openMethod.invoke(helper)
            } else {
                closeMethod.invoke(helper)
            }
        }
        runCatching {
            val setEnabledMethod = helper.javaClass.getMethod(
                "setRawDrawingEnabled",
                Boolean::class.javaPrimitiveType
            )
            setEnabledMethod.invoke(helper, enabled)
        }
    }

    override fun setStrokeWidth(widthPx: Float) {
        val helper = touchHelperInstance ?: return
        runCatching {
            val method = helper.javaClass.getMethod(
                "setStrokeWidth",
                Float::class.javaPrimitiveType
            )
            method.invoke(helper, widthPx)
        }
    }

    override fun requestCleanRefresh(hostView: View) {
        val refreshedViaEpd = runCatching {
            val epdClass = Class.forName(EPD_CONTROLLER_CLASS)
            val updateModeClass = Class.forName(UPDATE_MODE_CLASS)
            val gcMode = updateModeClass.enumConstants?.firstOrNull {
                it.toString() == "GC" || it.toString() == "GC4"
            }
            if (gcMode != null) {
                val refreshMethod = epdClass.getMethod(
                    "invalidate",
                    View::class.java,
                    updateModeClass
                )
                refreshMethod.invoke(null, hostView, gcMode)
                true
            } else {
                false
            }
        }.getOrDefault(false)

        if (!refreshedViaEpd) {
            hostView.invalidate()
        }
    }

    override fun detach() {
        val helper = touchHelperInstance
        touchHelperInstance = null
        if (helper != null) {
            runCatching {
                helper.javaClass.getMethod("closeRawDrawing").invoke(helper)
            }
        }
    }

    companion object {
        private const val TOUCH_HELPER_CLASS = "com.onyx.android.sdk.pen.TouchHelper"
        private const val RAW_INPUT_CALLBACK_CLASS = "com.onyx.android.sdk.pen.RawInputCallback"
        private const val EPD_CONTROLLER_CLASS = "com.onyx.android.sdk.api.device.epd.EpdController"
        private const val UPDATE_MODE_CLASS = "com.onyx.android.sdk.api.device.epd.UpdateMode"

        fun isBooxSdkAvailable(): Boolean {
            return runCatching {
                Class.forName(TOUCH_HELPER_CLASS)
                true
            }.getOrDefault(false)
        }
    }
}
