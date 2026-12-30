package com.booxstickies.app.export

import android.content.Context
import com.booxstickies.app.canvas.NoteImageRenderer
import com.booxstickies.app.data.NoteRepository
import com.booxstickies.app.data.SettingsStore
import com.booxstickies.app.model.ExportStatus
import com.booxstickies.app.model.StickyNote
import com.booxstickies.app.ocr.NoteOcrEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class PipelineOutcome(
    val note: StickyNote,
    val statusMessage: String
)

/**
 * Executes the zero-menu, one-click "Done" pipeline:
 * 1. Persist handwritten vector strokes.
 * 2. Render full structured canvas to a crisp PNG file.
 * 3. Run on-device OCR on every field defined by the note's [com.booxstickies.app.model.NoteTemplate].
 * 4. Queue immediate delivery via [NoteExportWorker] (and the active [NoteExporter]).
 */
class NoteProcessingPipeline(
    private val appContext: Context,
    private val repository: NoteRepository,
    private val settingsStore: SettingsStore,
    private val ocrEngine: NoteOcrEngine,
    private val exporterRegistry: ExporterRegistry
) {

    suspend fun processAndQueueExport(draftNote: StickyNote): PipelineOutcome =
        withContext(Dispatchers.Default) {
            val now = System.currentTimeMillis()
            var workingNote = draftNote.copy(
                updatedAtMs = now,
                exportStatus = ExportStatus.PROCESSING,
                lastExportError = null
            )
            repository.saveNote(workingNote)

            // 1. Export handwritten canvas as PNG
            val outputPng = repository.imageFileForNote(workingNote.id)
            NoteImageRenderer.renderToPng(workingNote, outputPng)

            // 2. Run on-device OCR across each field in the template
            val settings = settingsStore.load()
            val ocrResult = ocrEngine.recognizeNote(workingNote, settings.ocrLanguageTag)

            // 3. Determine whether exporter is configured and queue delivery
            val exporter = exporterRegistry.activeExporter()
            val configured = exporter.isConfigured()

            workingNote = workingNote.copy(
                ocrTextByField = ocrResult.textByField,
                renderedImagePath = outputPng.absolutePath,
                updatedAtMs = System.currentTimeMillis(),
                exportStatus = if (configured) ExportStatus.QUEUED else ExportStatus.FAILED,
                lastExportError = if (configured) {
                    ocrResult.warningMessage
                } else {
                    "Configure email credentials in Settings to send."
                }
            )
            repository.saveNote(workingNote)

            if (configured) {
                NoteExportWorker.enqueue(appContext, workingNote.id)
                PipelineOutcome(
                    note = workingNote,
                    statusMessage = if (ocrResult.warningMessage == null) {
                        "Saved, OCR complete — sending via ${exporter.displayName}"
                    } else {
                        "Saved & queued — OCR will run when model downloads"
                    }
                )
            } else {
                PipelineOutcome(
                    note = workingNote,
                    statusMessage = "Saved & OCR complete — configure Email in Settings to send"
                )
            }
        }

    suspend fun retryExport(noteId: String): Boolean {
        val note = repository.getNoteById(noteId) ?: return false
        val exporter = exporterRegistry.activeExporter()
        if (!exporter.isConfigured()) {
            repository.saveNote(
                note.copy(
                    exportStatus = ExportStatus.FAILED,
                    lastExportError = "Configure email credentials in Settings first."
                )
            )
            return false
        }
        repository.saveNote(
            note.copy(
                exportStatus = ExportStatus.QUEUED,
                lastExportError = null
            )
        )
        NoteExportWorker.enqueue(appContext, note.id)
        return true
    }
}
