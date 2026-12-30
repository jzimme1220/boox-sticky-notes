package com.booxstickies.app.data

import android.content.Context
import com.booxstickies.app.model.StickyNote
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * File-backed repository storing each sticky note inside `filesDir/notes/<noteId>/`
 * with atomic writes (`note.json.tmp` -> `note.json`) and its exported `note.png`.
 */
class LocalFileNoteRepository(context: Context) : NoteRepository {

    private val notesRootDir: File = File(context.filesDir, "notes").apply { mkdirs() }
    private val mutex = Mutex()
    private val notesFlow = MutableStateFlow<List<StickyNote>>(emptyList())

    init {
        notesFlow.value = readAllFromDiskSorted()
    }

    override fun observeNotes(): Flow<List<StickyNote>> = notesFlow.asStateFlow()

    override suspend fun getAllNotes(): List<StickyNote> = withContext(Dispatchers.IO) {
        mutex.withLock {
            val loaded = readAllFromDiskSorted()
            notesFlow.value = loaded
            loaded
        }
    }

    override suspend fun getNoteById(noteId: String): StickyNote? = withContext(Dispatchers.IO) {
        mutex.withLock {
            readNoteFile(noteDir(noteId))
        }
    }

    override suspend fun saveNote(note: StickyNote) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val dir = noteDir(note.id).apply { mkdirs() }
            val tempFile = File(dir, "note.json.tmp")
            val targetFile = File(dir, "note.json")
            tempFile.writeText(NoteJsonSerializer.toJson(note), Charsets.UTF_8)
            if (!tempFile.renameTo(targetFile)) {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
            }
            notesFlow.value = readAllFromDiskSorted()
        }
    }

    override suspend fun deleteNote(noteId: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            noteDir(noteId).deleteRecursively()
            notesFlow.value = readAllFromDiskSorted()
        }
    }

    override fun imageFileForNote(noteId: String): File {
        val dir = noteDir(noteId).apply { mkdirs() }
        return File(dir, "note.png")
    }

    private fun noteDir(noteId: String): File = File(notesRootDir, noteId)

    private fun readAllFromDiskSorted(): List<StickyNote> {
        val dirs = notesRootDir.listFiles { file -> file.isDirectory } ?: return emptyList()
        return dirs
            .mapNotNull { readNoteFile(it) }
            .sortedByDescending { it.updatedAtMs }
    }

    private fun readNoteFile(dir: File): StickyNote? {
        val file = File(dir, "note.json")
        if (!file.exists()) return null
        return runCatching {
            NoteJsonSerializer.fromJson(file.readText(Charsets.UTF_8))
        }.getOrNull()
    }
}
