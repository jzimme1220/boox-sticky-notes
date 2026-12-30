package com.booxstickies.app.export

import com.booxstickies.app.model.NoteTemplate
import com.booxstickies.app.model.StickyNote
import java.io.File

/**
 * Structured payload passed to any [NoteExporter] implementation.
 */
data class NoteExportPayload(
    val note: StickyNote,
    val template: NoteTemplate,
    val extractedFields: Map<String, String>,
    val renderedImageFile: File,
    val ocrWarning: String? = null
)

sealed class ExportResult {
    data object Success : ExportResult()
    data class Failure(
        val message: String,
        val isRetryable: Boolean = true
    ) : ExportResult()
}

/**
 * Pluggable export provider contract.
 *
 * V1 ships with [EmailExporter]. Future providers (e.g., Notion API, Webhook,
 * Todoist, Jira) can implement this interface and register in [ExporterRegistry]
 * without modifying the handwriting canvas, OCR pipeline, or background worker.
 */
interface NoteExporter {
    val id: String
    val displayName: String
    fun isConfigured(): Boolean
    suspend fun export(payload: NoteExportPayload): ExportResult
}
