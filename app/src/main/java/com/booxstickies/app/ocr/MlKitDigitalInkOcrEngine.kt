package com.booxstickies.app.ocr

import com.booxstickies.app.canvas.NoteImageRenderer
import com.booxstickies.app.model.InkStroke
import com.booxstickies.app.model.StickyNote
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.vision.digitalink.DigitalInkRecognition
import com.google.mlkit.vision.digitalink.DigitalInkRecognitionModel
import com.google.mlkit.vision.digitalink.DigitalInkRecognitionModelIdentifier
import com.google.mlkit.vision.digitalink.DigitalInkRecognizerOptions
import com.google.mlkit.vision.digitalink.Ink
import com.google.mlkit.vision.digitalink.RecognitionContext
import com.google.mlkit.vision.digitalink.WritingArea
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * Free, 100% on-device handwriting OCR powered by Google ML Kit Digital Ink Recognition.
 *
 * Because this app captures raw stylus vector strokes `(x, y, timestamp)`, Digital Ink
 * Recognition achieves much higher handwriting accuracy than bitmap-based OCR engines,
 * requires zero API keys, and works fully offline once the ~20 MB language model is cached.
 */
class MlKitDigitalInkOcrEngine : NoteOcrEngine {

    override val engineName: String = "Google ML Kit Digital Ink (On-Device)"

    override suspend fun isModelReady(languageTag: String): Boolean = withContext(Dispatchers.IO) {
        val model = buildModel(languageTag) ?: return@withContext false
        runCatching {
            RemoteModelManager.getInstance().isModelDownloaded(model).await()
        }.getOrDefault(false)
    }

    override suspend fun downloadModel(languageTag: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val model = buildModel(languageTag)
                ?: throw IllegalArgumentException("Unsupported OCR language tag: $languageTag")
            val conditions = DownloadConditions.Builder().build()
            RemoteModelManager.getInstance().download(model, conditions).await()
            Unit
        }
    }

    override suspend fun recognizeNote(
        note: StickyNote,
        languageTag: String
    ): OcrBatchResult = withContext(Dispatchers.IO) {
        val template = note.template()
        val fieldMetricsById = NoteImageRenderer.computeFieldMetrics(template)
            .associateBy { it.field.id }

        val model = buildModel(languageTag)
            ?: return@withContext OcrBatchResult(
                textByField = emptyMap(),
                warningMessage = "Invalid OCR language tag '$languageTag'. Attached handwritten image only."
            )

        val remoteModelManager = RemoteModelManager.getInstance()
        val isDownloaded = runCatching {
            remoteModelManager.isModelDownloaded(model).await()
        }.getOrDefault(false)

        if (!isDownloaded) {
            // Attempt automatic download if device is online; degrade gracefully if offline.
            val downloadResult = downloadModel(languageTag)
            if (downloadResult.isFailure) {
                return@withContext OcrBatchResult(
                    textByField = emptyMap(),
                    warningMessage = "OCR model ($languageTag) not downloaded yet. Open Settings while online to download it; handwritten PNG is still attached."
                )
            }
        }

        val recognizer = DigitalInkRecognition.getClient(
            DigitalInkRecognizerOptions.builder(model).build()
        )

        try {
            val extracted = linkedMapOf<String, String>()
            for (field in template.fields) {
                val strokes = note.strokesByField[field.id].orEmpty()
                if (strokes.isEmpty()) {
                    extracted[field.id] = ""
                    continue
                }

                val metrics = fieldMetricsById[field.id]
                val areaWidth = metrics?.writableRect?.width() ?: 1360f
                val areaHeight = metrics?.writableRect?.height() ?: 320f

                val ink = buildMlKitInk(strokes, areaWidth, areaHeight)
                val context = RecognitionContext.builder()
                    .setWritingArea(WritingArea(areaWidth, areaHeight))
                    .setPreContext("")
                    .build()

                val recognizedText = runCatching {
                    val result = recognizer.recognize(ink, context).await()
                    result.candidates.firstOrNull()?.text?.trim().orEmpty()
                }.getOrDefault("")

                extracted[field.id] = recognizedText
            }
            OcrBatchResult(textByField = extracted)
        } finally {
            runCatching { recognizer.close() }
        }
    }

    private fun buildModel(languageTag: String): DigitalInkRecognitionModel? {
        val identifier = runCatching {
            DigitalInkRecognitionModelIdentifier.fromLanguageTag(languageTag.trim())
        }.getOrNull() ?: return null
        return DigitalInkRecognitionModel.builder(identifier).build()
    }

    private fun buildMlKitInk(
        strokes: List<InkStroke>,
        areaWidth: Float,
        areaHeight: Float
    ): Ink {
        val inkBuilder = Ink.builder()
        for (stroke in strokes) {
            if (stroke.points.isEmpty()) continue
            val strokeBuilder = Ink.Stroke.builder()
            for (point in stroke.points) {
                val px = point.x * areaWidth
                val py = point.y * areaHeight
                strokeBuilder.addPoint(Ink.Point.create(px, py, point.timestampMs))
            }
            inkBuilder.addStroke(strokeBuilder.build())
        }
        return inkBuilder.build()
    }
}
