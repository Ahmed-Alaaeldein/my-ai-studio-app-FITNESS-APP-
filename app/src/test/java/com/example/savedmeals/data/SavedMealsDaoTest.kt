package com.example.savedmeals.data

import android.app.Application
import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.diary.data.UserDatabase
import com.example.savedmeals.domain.SavedMealItemDraft
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class SavedMealsDaoTest {

    private lateinit var db: UserDatabase
    private lateinit var dao: SavedMealDao
    private lateinit var repo: DefaultSavedMealsRepository
    private val fixedClock: Clock = Clock.fixed(Instant.parse("2026-11-30T10:00:00Z"), ZoneOffset.UTC)

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, UserDatabase::class.java)
            .addCallback(UserDatabase.DB_CALLBACK)
            .allowMainThreadQueries()
            .build()
        dao = db.savedMealDao()
        repo = DefaultSavedMealsRepository(
            dao = dao,
            clock = fixedClock,
            ioDispatcher = Dispatchers.Unconfined
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun insertMealWithItemsAndQueryBack() = runBlocking {
        val meal = SavedMealEntity(name = "Morning Oats", createdAt = 1_000L, lastUsedAt = null)
        val items = listOf(
            SavedMealItemEntity(
                mealId = 0L,
                position = 0,
                foodId = "f1",
                foodName = "Rolled Oats",
                servingAmount = 1.0,
                servingLabel = "cup",
                grams = 80.0
            ),
            SavedMealItemEntity(
                mealId = 0L,
                position = 1,
                foodId = "f2",
                foodName = "Milk",
                servingAmount = 250.0,
                servingLabel = "ml",
                grams = 250.0
            )
        )

        val mealId = dao.insertMealWithItems(meal, items)
        val loaded = dao.getByIdWithItems(mealId)!!

        assertEquals("Morning Oats", loaded.meal.name)
        assertEquals(2, loaded.items.size)
        assertEquals("f1", loaded.items[0].foodId)
        assertEquals("f2", loaded.items[1].foodId)
        assertEquals(80.0, loaded.items[0].grams, 0.001)
    }

    @Test
    fun deleteMealCascadesSavedMealItems() = runBlocking {
        val result = repo.saveMeal(
            rawName = "Pre Workout",
            items = listOf(
                SavedMealItemDraft("f1", "Banana", 1.0, "medium", 118.0),
                SavedMealItemDraft("f2", "Espresso", 1.0, "shot", 30.0)
            )
        )
        val mealId = (result as SaveMealResult.Success).mealId

        dao.deleteById(mealId)

        assertNull(dao.getById(mealId))
        val remainingItems = db.openHelper.readableDatabase
            .query("SELECT COUNT(*) FROM saved_meal_items WHERE meal_id = $mealId")
            .use { c -> if (c.moveToFirst()) c.getInt(0) else -1 }
        assertEquals(0, remainingItems)
    }

    @Test
    fun duplicateNameNocaseThrowsConstraint() = runBlocking {
        dao.insertMeal(SavedMealEntity(name = "Lunch Bowl", createdAt = 100L))

        try {
            dao.insertMeal(SavedMealEntity(name = "lunch bowl", createdAt = 200L))
            fail("Expected SQLiteConstraintException for case-insensitive duplicate name")
        } catch (expected: SQLiteConstraintException) {
            assertTrue(expected.message?.isNotBlank() == true || expected.message == null)
        }

        val repoResult = repo.saveMeal(
            rawName = "  LUNCH BOWL ",
            items = listOf(SavedMealItemDraft("f1", "Rice", 1.0, "bowl", 200.0))
        )
        assertEquals(SaveMealResult.DuplicateName, repoResult)
    }

    @Test
    fun itemsInsertedOutOfOrderLoadSorted() = runBlocking {
        val mealId = dao.insertMeal(SavedMealEntity(name = "Ordered Test", createdAt = 500L))
        dao.insertItems(
            listOf(
                SavedMealItemEntity(
                    mealId = mealId,
                    position = 2,
                    foodId = "third",
                    foodName = "Honey",
                    servingAmount = 1.0,
                    servingLabel = "tbsp",
                    grams = 21.0
                ),
                SavedMealItemEntity(
                    mealId = mealId,
                    position = 0,
                    foodId = "first",
                    foodName = "Oats",
                    servingAmount = 1.0,
                    servingLabel = "cup",
                    grams = 80.0
                ),
                SavedMealItemEntity(
                    mealId = mealId,
                    position = 1,
                    foodId = "second",
                    foodName = "Yogurt",
                    servingAmount = 1.0,
                    servingLabel = "cup",
                    grams = 150.0
                )
            )
        )

        val singleLoaded = repo.getSavedMeal(mealId)!!
        assertEquals(listOf(0, 1, 2), singleLoaded.items.map { it.position })
        assertEquals(listOf("first", "second", "third"), singleLoaded.items.map { it.foodId })

        val flowLoaded = repo.observeSavedMeals().first().single()
        assertEquals(listOf(0, 1, 2), flowLoaded.items.map { it.position })
        assertEquals(listOf("first", "second", "third"), flowLoaded.items.map { it.foodId })
    }

    @Test
    fun newerUnusedSortsAboveOlderUsedThenName() = runBlocking {
        dao.insertMeal(SavedMealEntity(name = "Older Used", createdAt = 100L, lastUsedAt = 200L))
        dao.insertMeal(SavedMealEntity(name = "Newer Unused", createdAt = 300L, lastUsedAt = null))
        dao.insertMeal(SavedMealEntity(name = "Beta", createdAt = 150L, lastUsedAt = 200L))
        dao.insertMeal(SavedMealEntity(name = "alpha", createdAt = 160L, lastUsedAt = 200L))

        val orderedNames = dao.getAllWithItemsSync().map { it.meal.name }
        assertEquals(
            listOf("Newer Unused", "alpha", "Beta", "Older Used"),
            orderedNames
        )
    }

    @Test
    fun renameSucceedsAndConflictReturnsDuplicate() = runBlocking {
        val appleId = (repo.saveMeal(
            "apple",
            listOf(SavedMealItemDraft("f1", "Apple", 1.0, "whole", 180.0))
        ) as SaveMealResult.Success).mealId
        repo.saveMeal(
            "banana",
            listOf(SavedMealItemDraft("f2", "Banana", 1.0, "whole", 118.0))
        )

        assertEquals(RenameMealResult.Success, repo.renameMeal(appleId, "  Apple  "))
        assertEquals("Apple", dao.getById(appleId)?.name)

        assertEquals(RenameMealResult.DuplicateName, repo.renameMeal(appleId, "BANANA"))
        assertEquals("Apple", dao.getById(appleId)?.name)

        assertEquals(RenameMealResult.Success, repo.renameMeal(appleId, "Green Apple"))
        assertEquals("Green Apple", dao.getById(appleId)?.name)
    }
}
