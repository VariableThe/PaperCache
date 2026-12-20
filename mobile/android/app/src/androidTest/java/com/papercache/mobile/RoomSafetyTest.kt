package com.papercache.mobile

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.papercache.mobile.data.AppDatabase
import com.papercache.mobile.data.Note
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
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
                val epoch = dao.get("id")!!.writeEpoch
                assertEquals(1, dao.softDelete("id", 1, "the latest unsaved draft"))
                assertEquals(1, dao.restoreIfFree("id", 2))
                assertEquals(0, dao.saveActiveContent("id", "outdated", 3, epoch))
                assertEquals(0, dao.hardDelete("id"))
                assertEquals("the latest unsaved draft", dao.get("id")?.content)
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
                .addMigrations(AppDatabase.MIGRATION_1_2).build()
            try {
                runBlocking {
                    val note = requireNotNull(migrated.noteDao().get("old-id"))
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
