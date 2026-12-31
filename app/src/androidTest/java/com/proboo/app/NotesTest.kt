package com.proboo.app

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.proboo.app.data.*
import com.proboo.app.ui.validNoteRoute
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.*
import androidx.lifecycle.SavedStateHandle
import com.proboo.app.ui.NoteEditorModel
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class NotesTest {
    @Test fun noteSearchPinTrashRestoreAndDateChanges() = runBlocking {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val db=Room.inMemoryDatabaseBuilder(context,ProDatabase::class.java).build()
        try {
            val dao=db.notes()
            val first=Note(title="Plan",body="100% ready",day="2028-02-29",updated=1)
            val second=Note(title="Other",body="a_b",updated=2)
            dao.put(first)
            dao.put(second)
            assertEquals(first.id,dao.list(query="%").first().single().id)
            assertEquals(second.id,dao.list(query="_").first().single().id)
            assertEquals(first.id,dao.list(query="PLAN").first().single().id)
            assertEquals(second.id,dao.latest().first().id)
            dao.pin(first.id,true)
            assertEquals(first.id,dao.latest().first().id)
            dao.purge(first.id)
            assertNotNull(dao.get(first.id))
            dao.trash(first.id,true)
            assertEquals(0,dao.calendar().first().size)
            assertEquals(first.id,dao.list(trash=true).first().single().id)
            assertFalse(dao.latest().any { it.id==first.id })
            dao.trash(first.id,false)
            assertTrue(dao.get(first.id)!!.pinned)
            dao.put(first.copy(day="2028-03-01"))
            assertEquals(0,dao.list(day=first.day).first().size)
            assertEquals(first.id,dao.list(day="2028-03-01").first().single().id)
            dao.trash(first.id,true)
            dao.purge(first.id)
            assertNull(dao.get(first.id))
        } finally {db.close()}
    }

    @Test fun longUnicodeNoteSurvivesClosingAndReopening() = runBlocking {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val name="notes-roundtrip-test"
        val note=Note(title="रोज़ 🩷",body="αβγ 你好\n".repeat(10000),day="2027-01-01")
        fun open()=Room.databaseBuilder(context,ProDatabase::class.java,name).build()
        try {
            open().let { db -> try { db.notes().put(note) } finally { db.close() } }
            open().let { db ->
                try {
                    assertEquals(note,db.notes().get(note.id))
                    assertEquals(160,db.notes().latest().first().preview.length)
                } finally {db.close()}
            }
            assertTrue(validNoteRoute("notes/id/${note.id}"))
            assertTrue(validNoteRoute("notes/new/2028-02-29"))
            assertFalse(validNoteRoute("notes/new/2027-02-29"))
        } finally { context.deleteDatabase(name) }
    }

    private fun editorTest(block: suspend (NoteEditorModel, NoteDao, SavedStateHandle) -> Unit) = runBlocking {
        val c=InstrumentationRegistry.getInstrumentation().targetContext
        val db=Room.inMemoryDatabaseBuilder(c,ProDatabase::class.java).build()
        try {
            val handle=SavedStateHandle()
            withContext(Dispatchers.Main) { withTimeout(15_000) { block(NoteEditorModel(handle), db.notes(), handle) } }
        } finally { db.close() }
    }

    @Test fun rapidEditsAndBackgroundSaveRestoreOnlyTheLatestVersion() = editorTest { editor,dao,state ->
        val note=Note(day="2028-02-29")
        editor.open(note)
        repeat(150) {
            editor.change(dao,note.copy(title="Research $it",body="A — $it",pinned=it%2==1))
        }
        editor.background(dao)
        while (editor.status!="Saved") delay(30)
        val copy=NoteEditorModel(SavedStateHandle(mapOf("editing" to state.get<String>("editing"))))
        copy.restore(dao)
        assertEquals("Research 149",copy.draft?.title)
        assertEquals("A — 149",copy.draft?.body)
        assertTrue(copy.draft!!.pinned)
        assertEquals("2028-02-29",copy.draft?.day)
        editor.finish(dao)
        while (editor.closing) delay(30)
        assertEquals(1,dao.latest().size)
        assertNull(state.get<String>("editing"))
    }

    @Test fun blankDraftAndClearingExistingTextNeverDeleteSavedContent() = editorTest { editor,dao,_ ->
        val note=Note()
        editor.open(note)
        editor.change(dao,note.copy(body="   "))
        editor.finish(dao)
        while(editor.closing) delay(30)
        assertTrue(dao.latest().isEmpty())
        val old=note.copy(body="Keep my previous version")
        dao.put(old)
        editor.open(old)
        editor.change(dao,note)
        assertTrue(editor.clearedExisting())
        assertFalse(editor.flush(dao))
        editor.open(null)
        assertEquals(old,dao.get(old.id))
    }

    @Test fun autosaveAndImmediateDoneKeepSeparateNotesAndRespectTrash() = editorTest { editor,dao,state ->
        val a=Note(title="A")
        val b=Note(title="B")
        editor.open(a.copy(title=""))
        editor.change(dao,a)
        while (editor.status!="Saved") delay(30)
        assertEquals("A",dao.get(a.id)?.title)
        editor.finish(dao)
        while(editor.closing) delay(30)
        editor.open(b.copy(title=""))
        editor.change(dao,b.copy(body="quick save"))
        editor.finish(dao)
        while(editor.closing) delay(30)
        assertEquals("quick save",dao.get(b.id)?.body)
        assertEquals(2,dao.latest().size)
        dao.trash(b.id,true)
        state["editing"]=b.id
        NoteEditorModel(state).let { it.restore(dao); assertNull(it.draft) }
        assertEquals(a.id,dao.latest().single().id)
    }
}
