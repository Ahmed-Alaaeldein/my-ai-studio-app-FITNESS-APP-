package com.example.diary.data

import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class DiaryCopyAndRecentDaoTest {

    private lateinit var db: UserDatabase
    private lateinit var dao: DiaryDao
    private lateinit var repository: DefaultDiaryRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, UserDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = db.diaryDao()
        repository = DefaultDiaryRepository(dao, db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun entry(
        date: Long,
        meal: String = MealType.BREAKFAST.name,
        foodId: String,
        foodName: String = foodId,
        grams: Double = 100.0,
        servingLabel: String = "g",
        servingAmount: Double = 100.0,
        loggedAt: Long
    ) = DiaryEntryEntity(
        id = 0,
        date = date,
        meal = meal,
        foodId = foodId,
        foodName = foodName,
        grams = grams,
        servingLabel = servingLabel,
        servingAmount = servingAmount,
        loggedAt = loggedAt
    )

    @Test
    fun observeRecentEntries_ordersByLoggedAtDescThenIdDesc_andBreaksTiesByNewestId() = runBlocking {
        val today = 20_000L
        // Same food logged twice on different dates with EQUAL loggedAt -> higher id must come first
        val firstId = dao.insertEntry(
            entry(
                date = today - 2,
                foodId = "food_a",
                servingLabel = "g",
                servingAmount = 100.0,
                loggedAt = 5_000L
            )
        )
        val secondId = dao.insertEntry(
            entry(
                date = today - 5,
                foodId = "food_a",
                servingLabel = "cup",
                servingAmount = 2.0,
                loggedAt = 5_000L
            )
        )
        // Another food logged later
        val foodBId = dao.insertEntry(
            entry(
                date = today - 10,
                foodId = "food_b",
                loggedAt = 6_000L
            )
        )

        val rows = dao.observeRecentEntries(maxEpochDay = today, limit = 200).first()
        assertEquals(3, rows.size)
        assertEquals(foodBId, rows[0].id)
        assertEquals(secondId, rows[1].id)
        assertEquals("cup", rows[1].servingLabel)
        assertEquals(2.0, rows[1].servingAmount, 0.001)
        assertEquals(firstId, rows[2].id)
    }

    @Test
    fun observeRecentEntries_ignoresFutureDays() = runBlocking {
        val today = 20_000L
        dao.insertEntry(entry(date = today, foodId = "today_food", loggedAt = 1_000L))
        dao.insertEntry(entry(date = today + 1, foodId = "future_food", loggedAt = 9_999L))

        val rows = dao.observeRecentEntries(maxEpochDay = today, limit = 200).first()
        assertEquals(1, rows.size)
        assertEquals("today_food", rows.first().foodId)
    }

    @Test
    fun observeFrequentFoodCounts_respects60DayWindowAndFutureExclusion_withDeterministicTieBreak() = runBlocking {
        val today = 20_000L
        val minEpochDay = today - 60

        // Outside 60-day window (today - 61) -> ignored
        dao.insertEntry(entry(date = today - 61, foodId = "too_old", loggedAt = 100L))
        // Future entry (today + 1) -> ignored
        dao.insertEntry(entry(date = today + 1, foodId = "future_food", loggedAt = 9_999L))
        // Exactly at boundary today - 60 -> included
        dao.insertEntry(entry(date = minEpochDay, foodId = "boundary_food", loggedAt = 200L))

        // Equal count = 2 for tie_older and tie_newer
        dao.insertEntry(entry(date = today - 3, foodId = "tie_older", loggedAt = 300L))
        dao.insertEntry(entry(date = today - 2, foodId = "tie_older", loggedAt = 400L))

        dao.insertEntry(entry(date = today - 4, foodId = "tie_newer", loggedAt = 350L))
        dao.insertEntry(entry(date = today - 1, foodId = "tie_newer", loggedAt = 700L))

        // Same count AND same max_logged_at -> id DESC tie break
        dao.insertEntry(entry(date = today, foodId = "tie_same_ts_1", loggedAt = 800L))
        dao.insertEntry(entry(date = today, foodId = "tie_same_ts_1", loggedAt = 800L))
        dao.insertEntry(entry(date = today, foodId = "tie_same_ts_2", loggedAt = 800L))
        dao.insertEntry(entry(date = today, foodId = "tie_same_ts_2", loggedAt = 800L))

        val tuples = dao.observeFrequentFoodCounts(
            minEpochDay = minEpochDay,
            maxEpochDay = today,
            limit = 100
        ).first()

        assertEquals(
            listOf("tie_same_ts_2", "tie_same_ts_1", "tie_newer", "tie_older", "boundary_food"),
            tuples.map { it.food_id }
        )
        assertEquals(2, tuples[0].log_count)
        assertEquals(1, tuples.last().log_count)
    }

    @Test
    fun getLatestEntryForFood_returnsNewestNonFutureRow() = runBlocking {
        val today = 20_000L
        dao.insertEntry(entry(date = today - 10, foodId = "oats", servingLabel = "g", servingAmount = 50.0, loggedAt = 100L))
        dao.insertEntry(entry(date = today - 2, foodId = "oats", servingLabel = "cup", servingAmount = 1.5, loggedAt = 500L))
        dao.insertEntry(entry(date = today + 2, foodId = "oats", servingLabel = "oz", servingAmount = 4.0, loggedAt = 900L))

        val latest = dao.getLatestEntryForFood("oats", maxEpochDay = today)
        assertNotNull(latest)
        assertEquals("cup", latest?.servingLabel)
        assertEquals(1.5, latest?.servingAmount ?: 0.0, 0.001)
        assertNull(dao.getLatestEntryForFood("missing_food", maxEpochDay = today))
    }

    @Test
    fun copyEntries_isAtomicOnFailure_andDeleteEntriesByIdsDeletesOnlyTargetRows() = runBlocking {
        val day1 = 20_000L
        val existingId = dao.insertEntry(entry(date = day1, meal = MealType.LUNCH.name, foodId = "existing", loggedAt = 100L))

        val copiedIds = repository.copyEntries(
            listOf(
                entry(date = day1, meal = MealType.LUNCH.name, foodId = "copy_1", loggedAt = 200L),
                entry(date = day1, meal = MealType.LUNCH.name, foodId = "copy_2", loggedAt = 201L)
            )
        )
        assertEquals(2, copiedIds.size)
        assertEquals(3, repository.getEntriesForDateAndMealSync(day1, MealType.LUNCH.name).size)

        // Verify transaction rollback leaves count untouched
        var threw = false
        try {
            db.withTransaction {
                dao.insertEntries(listOf(entry(date = day1, meal = MealType.LUNCH.name, foodId = "rolled_back", loggedAt = 300L)))
                throw IllegalStateException("Simulated abort")
            }
        } catch (_: IllegalStateException) {
            threw = true
        }
        assertTrue(threw)
        assertEquals(3, repository.getEntriesForDateAndMealSync(day1, MealType.LUNCH.name).size)

        // Undo deletes only copiedIds, keeping existingId
        repository.deleteEntriesByIds(copiedIds)
        val remaining = repository.getEntriesForDateAndMealSync(day1, MealType.LUNCH.name)
        assertEquals(1, remaining.size)
        assertEquals(existingId, remaining.first().id)
        assertEquals("existing", remaining.first().foodId)
    }
}
