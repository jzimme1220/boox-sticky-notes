package com.booxstickies.app.data

import com.booxstickies.app.model.StickyNote
import kotlinx.coroutines.flow.Flow
import java.io.File

interface NoteRepository {
    fun observeNotes(): Flow<List<StickyNote>>
    suspend fun getAllNotes(): List<StickyNote>
    suspend fun getNoteById(noteId: String): StickyNote?
    suspend fun saveNote(note: StickyNote)
    suspend fun deleteNote(noteId: String)
    fun imageFileForNote(noteId: String): File
}
