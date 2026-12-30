package com.papercache.mobile

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.papercache.mobile.data.AppDatabase
import com.papercache.mobile.data.Note
import com.papercache.mobile.data.NoteRepository
import com.papercache.mobile.data.stamp
import com.papercache.mobile.sync.BundleCodec
import com.papercache.mobile.sync.ExchangeDecision
import com.papercache.mobile.sync.NoteBundleRepository
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DesktopRoundTripTest {
    @Test
    fun desktopFileThroughAndroidRoomAndBack() {
        // Only the hosted synthetic runner supplies this flag and exact input.
        assumeTrue(InstrumentationRegistry.getArguments().getString("papercacheRoundTrip") == "1")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val first = File(context.filesDir, "papercache-roundtrip-in.pc-note.json").inputStream().use(BundleCodec::read)
        assertEquals("desktop-phone.md", first.trace.head.path)
        assertEquals("# Desktop handoff\r\nCafé and योजना\n", first.body)
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            runBlocking {
                val dao = db.noteDao()
                val id = first.trace.head.noteId
                val revision = first.trace.head.revId
                val exchange = NoteBundleRepository(db, "dddddddd-dddd-4ddd-8ddd-dddddddddddd")
                val local = NoteRepository(dao)
                val other = Note(
                    noteId = "eeeeeeee-eeee-4eee-8eee-eeeeeeeeeeee",
                    path = "Desktop-phone.md",
                    content = "Do not overwrite this unrelated local note.",
                    mtime = 1,
                )
                dao.insert(other)
                assertEquals(ExchangeDecision.CONFLICT, exchange.preview(first))
                assertFalse(exchange.accept(first, revision, ExchangeDecision.ADD))
                assertNull(dao.get(id))
                assertEquals(other.content, dao.get(other.noteId)?.content)
                assertEquals(1, dao.renameIfFree(other.noteId, "Unrelated.md", 2))

                assertEquals(ExchangeDecision.ADD, exchange.preview(first))
                assertNull(dao.get(id))
                assertTrue(exchange.accept(first, revision, ExchangeDecision.ADD))
                assertEquals(first.body, dao.get(id)?.content)
                assertEquals(ExchangeDecision.SAME, exchange.preview(first))
                assertFalse(exchange.accept(first, revision, ExchangeDecision.ADD))

                val newText = "# Android handoff\r\nReopened 📚\n"
                assertTrue(local.saveActiveContent(id, newText, 3, requireNotNull(local.get(id)).stamp))
                assertEquals(ExchangeDecision.CONFLICT, exchange.preview(first))
                assertEquals(newText, dao.get(id)?.content)
                val result = exchange.export(id)
                val decoded = BundleCodec.parse(result)
                assertEquals(first.trace.vaultId, decoded.trace.vaultId)
                assertEquals(id, decoded.trace.head.noteId)
                assertEquals(revision, decoded.trace.revisions.first())
                assertEquals(2, decoded.trace.revisions.size)
                assertEquals(newText, decoded.body)
                assertEquals(ExchangeDecision.OLDER, exchange.preview(first))
                assertFalse(exchange.accept(first, revision, ExchangeDecision.FAST_FORWARD))
                assertEquals(newText, dao.get(id)?.content)
                assertEquals(other.content, dao.get(other.noteId)?.content)

                File(context.filesDir, "papercache-roundtrip-out.pc-note.json").writeText(result)
            }
        } finally {
            db.close()
        }
    }
}
