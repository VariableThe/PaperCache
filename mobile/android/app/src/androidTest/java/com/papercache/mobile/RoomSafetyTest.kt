package com.papercache.mobile

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.papercache.mobile.data.AppDatabase
import com.papercache.mobile.data.Note
import com.papercache.mobile.data.NoteRepository
import com.papercache.mobile.data.stamp
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RoomSafetyTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun oldSaveAndAStaleDeleteCannotAffectARestoredRow() {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            runBlocking {
                val dao = db.noteDao()
                dao.insert(Note("id", "synthetic.md", "earlier", 0))
                val one = NoteRepository(dao)
                val two = NoteRepository(dao)
                val staleEditor = one.get("id")!!.stamp
                assertTrue(two.softDelete("id", 1, staleEditor, "the latest unsaved draft"))
                val firstTrashEpoch = two.get("id")!!.writeEpoch
                assertTrue(two.restore("id", 2, firstTrashEpoch))
                assertFalse(one.saveActiveContent("id", "outdated", 3, staleEditor))
                assertFalse(one.hardDelete("id", firstTrashEpoch))
                assertEquals("the latest unsaved draft", two.get("id")?.content)

                val reopened = two.get("id")!!.stamp
                assertTrue(two.softDelete("id", 4, reopened, "a newer draft"))
                assertFalse(one.restore("id", 5, firstTrashEpoch))
                assertFalse(one.hardDelete("id", firstTrashEpoch))
                assertEquals("a newer draft", two.get("id")?.content)
                assertTrue(two.get("id")!!.deleted)
            }
        } finally {
            db.close()
        }
    }

    @Test
    fun migratingVersionOneKeepsExistingNotes() {
        val name = "test-" + java.util.UUID.randomUUID() + ".db"
        try {
            context.openOrCreateDatabase(name, 0, null).use { db ->
                db.execSQL("CREATE TABLE notes (noteId TEXT NOT NULL PRIMARY KEY, path TEXT NOT NULL, " +
                    "content TEXT NOT NULL, mtime INTEGER NOT NULL, deleted INTEGER NOT NULL, tags TEXT NOT NULL)")
                db.execSQL("INSERT INTO notes VALUES ('old-id','old.md','original',1,0,'')")
                db.version = 1
            }
            val migrated = Room.databaseBuilder(context, AppDatabase::class.java, name)
                .addMigrations(AppDatabase.MIGRATION_1_2, AppDatabase.MIGRATION_2_3, AppDatabase.MIGRATION_3_4).build()
            try {
                runBlocking {
                    val note = requireNotNull(migrated.noteDao().get("old-id"))
                    assertNull(migrated.exchangeDao().checkpoint(note.noteId))
                    assertEquals("original", note.content)
                    assertEquals(0L, note.writeEpoch)
                }
            } finally {
                migrated.close()
            }
        } finally {
            context.deleteDatabase(name)
        }
    }
}
