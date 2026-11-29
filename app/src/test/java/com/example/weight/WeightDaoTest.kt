package com.example.weight

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.diary.data.UserDatabase
import com.example.weight.data.DefaultWeightEntryRepository
import com.example.weight.data.WeightEntryDao
import com.example.weight.data.WeightEntryEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class WeightDaoTest {

    private lateinit var db: UserDatabase
    private lateinit var dao: WeightEntryDao
    private lateinit var repository: DefaultWeightEntryRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, UserDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = db.weightEntryDao()
        repository = DefaultWeightEntryRepository(dao)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `upsert replaces entry on same date`() = runBlocking {
        val day = 20050L
        val firstId = dao.upsertByDate(
            WeightEntryEntity(
                date = day,
                weightKg = 76.4,
                note = "morning",
                createdAt = 1111L
            )
        )
        val secondId = dao.upsertByDate(
            WeightEntryEntity(
                date = day,
                weightKg = 75.8,
                note = "after run",
                createdAt = 9999L
            )
        )

        assertEquals(1, dao.countByDateSync(day))
        assertEquals(1, dao.countAllSync())
        assertEquals(firstId, secondId)

        val stored = dao.getByDateSync(day)
        assertNotNull(stored)
        assertEquals(firstId, stored!!.id)
        assertEquals(75.8, stored.weightKg, 0.0001)
        assertEquals("after run", stored.note)
        assertEquals(1111L, stored.createdAt)
    }

    @Test
    fun `upsert different dates inserts distinct rows`() = runBlocking {
        dao.upsertByDate(WeightEntryEntity(date = 20050L, weightKg = 76.0, createdAt = 100L))
        dao.upsertByDate(WeightEntryEntity(date = 20051L, weightKg = 75.7, createdAt = 200L))

        assertEquals(2, dao.countAllSync())
    }

    @Test
    fun `observeLatest returns highest epoch day`() = runBlocking {
        assertNull(dao.observeLatest().first())

        dao.upsertByDate(WeightEntryEntity(date = 20040L, weightKg = 78.0, createdAt = 1L))
        dao.upsertByDate(WeightEntryEntity(date = 20045L, weightKg = 77.2, createdAt = 2L))
        dao.upsertByDate(WeightEntryEntity(date = 20042L, weightKg = 77.6, createdAt = 3L))

        val latest = dao.observeLatest().first()
        assertNotNull(latest)
        assertEquals(20045L, latest!!.date)
        assertEquals(77.2, latest.weightKg, 0.0001)
    }

    @Test
    fun `observeAllAsc and observeAllDesc order dates`() = runBlocking {
        dao.upsertByDate(WeightEntryEntity(date = 20045L, weightKg = 77.2, createdAt = 2L))
        dao.upsertByDate(WeightEntryEntity(date = 20040L, weightKg = 78.0, createdAt = 1L))
        dao.upsertByDate(WeightEntryEntity(date = 20042L, weightKg = 77.6, createdAt = 3L))

        val asc = dao.observeAllAsc().first().map { it.date }
        val desc = dao.observeAllDesc().first().map { it.date }

        assertEquals(listOf(20040L, 20042L, 20045L), asc)
        assertEquals(listOf(20045L, 20042L, 20040L), desc)
    }

    @Test
    fun `deleteById removes target entry only`() = runBlocking {
        val id1 = dao.upsertByDate(WeightEntryEntity(date = 20050L, weightKg = 75.0, createdAt = 1L))
        val id2 = dao.upsertByDate(WeightEntryEntity(date = 20051L, weightKg = 74.8, createdAt = 2L))

        dao.deleteById(id1)

        assertNull(dao.getById(id1))
        assertNotNull(dao.getById(id2))
        assertEquals(1, dao.countAllSync())
    }

    @Test
    fun `restoreIfDateVacant skips when date occupied`() = runBlocking {
        val day = 20050L
        val original = WeightEntryEntity(id = 99L, date = day, weightKg = 75.0, note = "old", createdAt = 1L)

        assertTrue(repository.restoreIfDateVacant(original))
        assertEquals(1, dao.countByDateSync(day))

        dao.upsertByDate(WeightEntryEntity(date = day, weightKg = 74.2, note = "new", createdAt = 2L))
        val conflicting = WeightEntryEntity(id = 100L, date = day, weightKg = 79.9, note = "undo", createdAt = 1L)

        assertFalse(repository.restoreIfDateVacant(conflicting))
        val active = dao.getByDateSync(day)!!
        assertEquals(74.2, active.weightKg, 0.0001)
        assertEquals("new", active.note)
    }
}
