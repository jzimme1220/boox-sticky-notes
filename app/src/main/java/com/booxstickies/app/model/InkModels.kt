package com.booxstickies.app.model

/**
 * A single sampled stylus point stored in normalized [0f..1f] coordinates
 * relative to the owning [NoteField]'s writable bounds.
 */
data class InkPoint(
    val x: Float,
    val y: Float,
    val timestampMs: Long,
    val pressure: Float = 1.0f
)

/**
 * A single continuous pen-down to pen-up stylus stroke inside a specific [NoteField].
 */
data class InkStroke(
    val id: String,
    val fieldId: String,
    val points: List<InkPoint>,
    val baseWidthRatio: Float = 0.0032f
) {
    fun isEmpty(): Boolean = points.isEmpty()
}
