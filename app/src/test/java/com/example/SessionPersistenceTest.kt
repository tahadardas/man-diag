package com.example

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.core.model.BatchFaultRow
import com.example.core.model.DiagnosticSessionRecord
import com.example.core.model.SessionLifecycle
import com.example.core.session.DiagnosticSessionCoordinator
import com.example.core.session.SessionStore
import com.example.data.local.ManDiagnosticDatabase
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

private class FakeStore : SessionStore {
    val saved = LinkedHashMap<String, DiagnosticSessionRecord>()
    var writes = 0
    override suspend fun latestDraft(truckId: String?) =
        saved.values.filter { it.isDraft && it.truckRecordId == truckId }.maxByOrNull { it.sessionDateMillis }
    override suspend fun saveIfNewer(record: DiagnosticSessionRecord): Boolean {
        val old = saved[record.id]
        if (old != null && (!old.isDraft || old.revision >= record.revision)) return false
        saved[record.id] = record
        writes++
        return true
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class SessionCoordinatorTest {

    private fun row(code: String) = BatchFaultRow(rowId = code, serial = 1, rawCode = code)

    @Test
    fun `autosave is debounced and an emptied table is persisted`() = runTest {
        val store = FakeStore()
        val c = DiagnosticSessionCoordinator(store, this, clock = { testScheduler.currentTime })
        repeat(20) { c.setRows(listOf(row("$it"))) }
        advanceUntilIdle()
        assertEquals(1, store.writes)
        c.setRows(emptyList())
        advanceUntilIdle()
        assertTrue(store.saved.values.single().faultsBefore.isEmpty())
    }

    @Test
    fun `switching trucks keeps each session bound to its truck`() = runTest {
        val store = FakeStore()
        val c = DiagnosticSessionCoordinator(store, this)
        c.switchTruck("A", "A")
        c.edit { it.copy(faultsBefore = listOf(row("1")), notes = "note A") }
        val a = c.session.value
        c.switchTruck("B", "B")
        assertTrue(c.session.value.faultsBefore.isEmpty())
        assertFalse(c.isCurrent(a))
        c.edit { it.copy(truckRecordId = "A") }
        c.setRows(listOf(row("2")))
        assertEquals("B", c.session.value.truckRecordId)
        c.switchTruck("A", "A")
        assertEquals(a.id, c.session.value.id)
        assertEquals("note A", c.session.value.notes)
        advanceUntilIdle()
    }

    @Test
    fun `commit keeps the final record and opens a new draft id`() = runTest {
        val store = FakeStore()
        val c = DiagnosticSessionCoordinator(store, this)
        c.setRows(listOf(row("1")))
        val committed = c.commit { it }!!
        assertNotEquals(committed.id, c.session.value.id)
        c.setRows(listOf(row("2")))
        advanceUntilIdle()
        assertEquals(SessionLifecycle.COMMITTED, store.saved.getValue(committed.id).lifecycle)
        assertEquals("1", store.saved.getValue(committed.id).faultsBefore.single().rawCode)
        assertFalse(store.saveIfNewer(committed.copy(isDraft = true, revision = 999)))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DatabaseMigrationTest {

    @Test
    fun `migrating version 1 keeps user data`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "migration.db"
        context.deleteDatabase(name)
        val schemaFile = listOf("schemas", "app/schemas").map { File("$it/com.example.data.local.ManDiagnosticDatabase/1.json") }.first { it.exists() }
        val schema = JSONObject(schemaFile.readText()).getJSONObject("database")
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context).name(name).callback(object : SupportSQLiteOpenHelper.Callback(1) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    val entities = schema.getJSONArray("entities")
                    for (i in 0 until entities.length()) {
                        val e = entities.getJSONObject(i)
                        val table = e.getString("tableName")
                        db.execSQL(e.getString("createSql").replace("\${TABLE_NAME}", table))
                        val indices = e.optJSONArray("indices") ?: continue
                        for (j in 0 until indices.length()) {
                            db.execSQL(indices.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", table))
                        }
                    }
                    val setup = schema.getJSONArray("setupQueries")
                    for (i in 0 until setup.length()) db.execSQL(setup.getString(i))
                }
                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            }).build()
        )
        helper.writableDatabase.execSQL(
            "INSERT INTO diagnostic_sessions VALUES ('s1', NULL, 'truck', 5, '[]', '[]', 'sym', '[]', '[]', '[]', '[]', NULL, 'tech', 'done', NULL, NULL, '[]', 0)"
        )
        helper.close()

        val db = Room.databaseBuilder(context, ManDiagnosticDatabase::class.java, name)
            .addMigrations(ManDiagnosticDatabase.MIGRATION_1_2).build()
        val session = runBlocking { db.dao().getSession("s1") }!!
        assertEquals("sym", session.symptomsText)
        assertEquals("COMMITTED", session.lifecycle)
        db.close()
    }
}
