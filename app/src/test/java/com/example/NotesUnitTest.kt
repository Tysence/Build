package com.example

import com.example.data.local.DailyThoughtEntity
import com.example.data.local.NoteType
import com.example.data.local.UserNoteEntity
import com.example.ui.screens.notes.formatNoteTimeMinutes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NotesUnitTest {

    @Test
    fun noteType_parsesAllTypesAndDefaultsSafely() {
        assertEquals(NoteType.NOTE, NoteType.fromStored("NOTE"))
        assertEquals(NoteType.PLANNED, NoteType.fromStored("planned"))
        assertEquals(NoteType.COMPLETED, NoteType.fromStored("Completed"))
        assertEquals(NoteType.NOTE, NoteType.fromStored("unknown_value"))
    }

    @Test
    fun userNote_encodesAndDecodesPhotoPathsWithLimit() {
        val raw = listOf(
            "/data/note_1.jpg",
            "/data/note_2.jpg",
            "/data/note_2.jpg", // duplicate removed
            "/data/note_3.jpg",
            "/data/note_4.jpg",
            "/data/note_5.jpg"  // capped at MAX_PHOTOS_PER_NOTE (4)
        )
        val encoded = UserNoteEntity.encodePhotoPaths(raw)
        val note = UserNoteEntity(
            type = NoteType.PLANNED.name,
            content = "Morning walk by the coast",
            photoPathsEncoded = encoded,
            timeMinutesOfDay = 9 * 60 + 15,
            dateIso = "2026-12-06"
        )
        assertEquals(4, note.photoPaths().size)
        assertEquals("/data/note_1.jpg", note.photoPaths()[0])
        assertEquals("/data/note_4.jpg", note.photoPaths()[3])
        assertEquals(NoteType.PLANNED, note.noteType)
    }

    @Test
    fun dailyThought_keysBySpecificDateIso() {
        val dec5 = DailyThoughtEntity(dateIso = "2026-12-05", content = "Focus on one big thing.")
        val dec6 = DailyThoughtEntity(dateIso = "2026-12-06", content = "Rest well and recharge.")
        val byDate = listOf(dec5, dec6).associateBy { it.dateIso }

        assertEquals("Focus on one big thing.", byDate["2026-12-05"]?.content)
        assertEquals("Rest well and recharge.", byDate["2026-12-06"]?.content)
        assertTrue(byDate["2026-12-07"] == null)
    }

    @Test
    fun formatNoteTimeMinutes_formats12hAnd24hCleanly() {
        assertEquals("", formatNoteTimeMinutes(-1, is24Hour = false))
        assertEquals("00:05", formatNoteTimeMinutes(5, is24Hour = true))
        assertEquals("12:05 AM", formatNoteTimeMinutes(5, is24Hour = false))
        assertEquals("12:51 PM", formatNoteTimeMinutes(12 * 60 + 51, is24Hour = false))
        assertEquals("12:51", formatNoteTimeMinutes(12 * 60 + 51, is24Hour = true))
        assertEquals("9:30 PM", formatNoteTimeMinutes(21 * 60 + 30, is24Hour = false))
    }
}
