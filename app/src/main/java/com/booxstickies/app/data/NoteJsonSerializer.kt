package com.booxstickies.app.data

import com.booxstickies.app.model.ExportStatus
import com.booxstickies.app.model.InkPoint
import com.booxstickies.app.model.InkStroke
import com.booxstickies.app.model.StickyNote
import org.json.JSONArray
import org.json.JSONObject

/**
 * Lightweight, dependency-free JSON serializer for [StickyNote] records.
 */
object NoteJsonSerializer {

    fun toJson(note: StickyNote): String {
        val root = JSONObject()
        root.put("id", note.id)
        root.put("templateId", note.templateId)
        root.put("createdAtMs", note.createdAtMs)
        root.put("updatedAtMs", note.updatedAtMs)
        root.put("exportStatus", note.exportStatus.name)
        if (note.renderedImagePath != null) {
            root.put("renderedImagePath", note.renderedImagePath)
        }
        if (note.lastExportError != null) {
            root.put("lastExportError", note.lastExportError)
        }
        if (note.exportedAtMs != null) {
            root.put("exportedAtMs", note.exportedAtMs)
        }

        val ocrObj = JSONObject()
        note.ocrTextByField.forEach { (fieldId, text) ->
            ocrObj.put(fieldId, text)
        }
        root.put("ocrTextByField", ocrObj)

        val strokesObj = JSONObject()
        note.strokesByField.forEach { (fieldId, strokes) ->
            val strokeArray = JSONArray()
            strokes.forEach { stroke ->
                val strokeJson = JSONObject()
                strokeJson.put("id", stroke.id)
                strokeJson.put("fieldId", stroke.fieldId)
                strokeJson.put("baseWidthRatio", stroke.baseWidthRatio.toDouble())
                val pointsArray = JSONArray()
                stroke.points.forEach { pt ->
                    val ptArray = JSONArray()
                    ptArray.put(pt.x.toDouble())
                    ptArray.put(pt.y.toDouble())
                    ptArray.put(pt.timestampMs)
                    ptArray.put(pt.pressure.toDouble())
                    pointsArray.put(ptArray)
                }
                strokeJson.put("points", pointsArray)
                strokeArray.put(strokeJson)
            }
            strokesObj.put(fieldId, strokeArray)
        }
        root.put("strokesByField", strokesObj)

        return root.toString()
    }

    fun fromJson(json: String): StickyNote {
        val root = JSONObject(json)

        val ocrMap = mutableMapOf<String, String>()
        val ocrObj = root.optJSONObject("ocrTextByField")
        if (ocrObj != null) {
            val keys = ocrObj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                ocrMap[key] = ocrObj.optString(key, "")
            }
        }

        val strokesMap = mutableMapOf<String, List<InkStroke>>()
        val strokesObj = root.optJSONObject("strokesByField")
        if (strokesObj != null) {
            val fieldKeys = strokesObj.keys()
            while (fieldKeys.hasNext()) {
                val fieldId = fieldKeys.next()
                val strokeArray = strokesObj.optJSONArray(fieldId) ?: continue
                val strokes = ArrayList<InkStroke>(strokeArray.length())
                for (i in 0 until strokeArray.length()) {
                    val strokeJson = strokeArray.getJSONObject(i)
                    val pointsArray = strokeJson.optJSONArray("points") ?: JSONArray()
                    val points = ArrayList<InkPoint>(pointsArray.length())
                    for (j in 0 until pointsArray.length()) {
                        val pt = pointsArray.getJSONArray(j)
                        points.add(
                            InkPoint(
                                x = pt.getDouble(0).toFloat(),
                                y = pt.getDouble(1).toFloat(),
                                timestampMs = pt.getLong(2),
                                pressure = if (pt.length() > 3) pt.getDouble(3).toFloat() else 1.0f
                            )
                        )
                    }
                    strokes.add(
                        InkStroke(
                            id = strokeJson.optString("id", "s_$i"),
                            fieldId = strokeJson.optString("fieldId", fieldId),
                            points = points,
                            baseWidthRatio = strokeJson.optDouble("baseWidthRatio", 0.0032).toFloat()
                        )
                    )
                }
                strokesMap[fieldId] = strokes
            }
        }

        val statusName = root.optString("exportStatus", ExportStatus.DRAFT.name)
        val status = runCatching { ExportStatus.valueOf(statusName) }.getOrDefault(ExportStatus.DRAFT)

        return StickyNote(
            id = root.getString("id"),
            templateId = root.optString("templateId", "customer_task_v1"),
            createdAtMs = root.optLong("createdAtMs", System.currentTimeMillis()),
            updatedAtMs = root.optLong("updatedAtMs", System.currentTimeMillis()),
            strokesByField = strokesMap,
            ocrTextByField = ocrMap,
            renderedImagePath = root.optString("renderedImagePath", "").takeIf { it.isNotEmpty() },
            exportStatus = status,
            lastExportError = root.optString("lastExportError", "").takeIf { it.isNotEmpty() },
            exportedAtMs = if (root.has("exportedAtMs") && !root.isNull("exportedAtMs")) {
                root.getLong("exportedAtMs")
            } else {
                null
            }
        )
    }
}
