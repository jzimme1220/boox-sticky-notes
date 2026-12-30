package com.booxstickies.app.model

/**
 * Defines a single handwritten input region inside a [NoteTemplate].
 *
 * Canvas rendering, PNG export, OCR extraction, and email formatting all iterate
 * dynamically over [NoteTemplate.fields], allowing new note layouts to be added
 * later without changing the drawing or export pipelines.
 */
data class NoteField(
    val id: String,
    val label: String,
    val weight: Float,
    val hint: String = "",
    val multiline: Boolean = false,
    val showRuledLines: Boolean = false
)

/**
 * Schema defining the structure of a sticky note.
 */
data class NoteTemplate(
    val id: String,
    val name: String,
    val fields: List<NoteField>
) {
    init {
        require(fields.isNotEmpty()) { "NoteTemplate must define at least one field." }
        require(fields.all { it.weight > 0f }) { "All field weights must be positive." }
    }

    val totalWeight: Float
        get() = fields.sumOf { it.weight.toDouble() }.toFloat()

    fun fieldById(fieldId: String): NoteField? = fields.firstOrNull { it.id == fieldId }
}
