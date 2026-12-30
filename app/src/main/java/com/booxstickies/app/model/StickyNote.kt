package com.booxstickies.app.model

import java.util.UUID

enum class ExportStatus {
    DRAFT,
    PROCESSING,
    QUEUED,
    SENT,
    FAILED
}

/**
 * Persistent sticky note entity combining template metadata, raw vector strokes
 * grouped by [NoteField.id], extracted OCR text per field, and export state.
 */
data class StickyNote(
    val id: String = UUID.randomUUID().toString(),
    val templateId: String = NoteTemplates.defaultTemplate().id,
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = createdAtMs,
    val strokesByField: Map<String, List<InkStroke>> = emptyMap(),
    val ocrTextByField: Map<String, String> = emptyMap(),
    val renderedImagePath: String? = null,
    val exportStatus: ExportStatus = ExportStatus.DRAFT,
    val lastExportError: String? = null,
    val exportedAtMs: Long? = null
) {
    fun template(): NoteTemplate = NoteTemplates.byId(templateId)

    fun hasAnyInk(): Boolean = strokesByField.values.any { strokes -> strokes.any { !it.isEmpty() } }

    fun primaryHeadline(): String {
        val template = template()
        val firstNonEmpty = template.fields
            .mapNotNull { field -> ocrTextByField[field.id]?.trim()?.takeIf { it.isNotEmpty() } }
            .firstOrNull()
        return firstNonEmpty ?: "Handwritten Note"
    }

    fun secondarySubtitle(): String {
        val template = template()
        val values = template.fields
            .mapNotNull { field -> ocrTextByField[field.id]?.trim()?.takeIf { it.isNotEmpty() } }
        return if (values.size >= 2) values[1] else ""
    }
}
