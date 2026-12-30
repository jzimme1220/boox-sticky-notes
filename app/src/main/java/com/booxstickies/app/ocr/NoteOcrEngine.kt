package com.booxstickies.app.ocr

import com.booxstickies.app.model.StickyNote

data class OcrBatchResult(
    val textByField: Map<String, String>,
    val warningMessage: String? = null
)

/**
 * Clean OCR engine abstraction that operates dynamically across all fields
 * defined in a [StickyNote]'s [com.booxstickies.app.model.NoteTemplate].
 */
interface NoteOcrEngine {
    val engineName: String

    suspend fun isModelReady(languageTag: String): Boolean

    suspend fun downloadModel(languageTag: String): Result<Unit>

    suspend fun recognizeNote(note: StickyNote, languageTag: String): OcrBatchResult
}
