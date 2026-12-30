package com.booxstickies.app.export

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.booxstickies.app.BooxStickiesApp
import com.booxstickies.app.canvas.NoteImageRenderer
import com.booxstickies.app.model.ExportStatus
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Background WorkManager job that delivers a processed sticky note through the
 * active [NoteExporter] as soon as network connectivity is available.
 */
class NoteExportWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val noteId = inputData.getString(KEY_NOTE_ID) ?: return Result.failure()
        val app = applicationContext as BooxStickiesApp
        val repository = app.noteRepository
        val settings = app.settingsStore.load()
        val ocrEngine = app.ocrEngine
        val exporter = app.exporterRegistry.activeExporter()

        var note = repository.getNoteById(noteId) ?: return Result.failure()

        // Ensure rendered PNG exists (re-render if missing)
        val imageFile = note.renderedImagePath?.let(::File)?.takeIf { it.exists() }
            ?: NoteImageRenderer.renderToPng(note, repository.imageFileForNote(note.id))

        // If note was captured offline before the OCR model was downloaded, retry OCR now that we are online.
        var ocrWarning: String? = null
        if (note.hasAnyInk() && note.ocrTextByField.values.all { it.isBlank() }) {
            val ocrResult = ocrEngine.recognizeNote(note, settings.ocrLanguageTag)
            ocrWarning = ocrResult.warningMessage
            if (ocrResult.textByField.isNotEmpty()) {
                note = note.copy(
                    ocrTextByField = ocrResult.textByField,
                    renderedImagePath = imageFile.absolutePath,
                    updatedAtMs = System.currentTimeMillis()
                )
                repository.saveNote(note)
            }
        }

        val payload = NoteExportPayload(
            note = note,
            template = note.template(),
            extractedFields = note.ocrTextByField,
            renderedImageFile = imageFile,
            ocrWarning = ocrWarning
        )

        return when (val exportResult = exporter.export(payload)) {
            is ExportResult.Success -> {
                repository.saveNote(
                    note.copy(
                        renderedImagePath = imageFile.absolutePath,
                        exportStatus = ExportStatus.SENT,
                        lastExportError = null,
                        exportedAtMs = System.currentTimeMillis()
                    )
                )
                Result.success()
            }

            is ExportResult.Failure -> {
                val shouldRetry = exportResult.isRetryable && runAttemptCount < MAX_RETRIES
                repository.saveNote(
                    note.copy(
                        renderedImagePath = imageFile.absolutePath,
                        exportStatus = if (shouldRetry) ExportStatus.QUEUED else ExportStatus.FAILED,
                        lastExportError = exportResult.message
                    )
                )
                if (shouldRetry) Result.retry() else Result.failure()
            }
        }
    }

    companion object {
        const val KEY_NOTE_ID = "note_id"
        private const val MAX_RETRIES = 3

        fun enqueue(context: Context, noteId: String) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = OneTimeWorkRequestBuilder<NoteExportWorker>()
                .setInputData(Data.Builder().putString(KEY_NOTE_ID, noteId).build())
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()

            WorkManager.getInstance(context).enqueueUniqueWork(
                "export_note_$noteId",
                ExistingWorkPolicy.REPLACE,
                request
            )
        }
    }
}
