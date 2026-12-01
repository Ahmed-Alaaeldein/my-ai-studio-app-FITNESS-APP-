package com.example.savedmeals.data

import android.database.sqlite.SQLiteConstraintException
import com.example.savedmeals.domain.SavedMealItemDraft
import com.example.savedmeals.domain.SavedMealItemsResult
import com.example.savedmeals.domain.SavedMealNameResult
import com.example.savedmeals.domain.SavedMealRules
import com.example.savedmeals.domain.withSortedItems
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.time.Clock

sealed class SaveMealResult {
    data class Success(val mealId: Long) : SaveMealResult()
    data object EmptyName : SaveMealResult()
    data object NameTooLong : SaveMealResult()
    data object DuplicateName : SaveMealResult()
    data object EmptyItems : SaveMealResult()
    data object TooManyItems : SaveMealResult()
}

sealed class RenameMealResult {
    data object Success : RenameMealResult()
    data object EmptyName : RenameMealResult()
    data object NameTooLong : RenameMealResult()
    data object DuplicateName : RenameMealResult()
    data object NotFound : RenameMealResult()
}

interface SavedMealsRepository {
    fun observeSavedMeals(): Flow<List<SavedMealWithItems>>
    suspend fun getSavedMeal(id: Long): SavedMealWithItems?
    suspend fun saveMeal(rawName: String, items: List<SavedMealItemDraft>): SaveMealResult
    suspend fun renameMeal(id: Long, rawNewName: String): RenameMealResult
    suspend fun deleteMeal(id: Long)
    suspend fun markMealUsed(id: Long)
}

class DefaultSavedMealsRepository(
    private val dao: SavedMealDao,
    private val clock: Clock = Clock.systemDefaultZone(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : SavedMealsRepository {

    override fun observeSavedMeals(): Flow<List<SavedMealWithItems>> {
        return dao.observeAllWithItems().map { list ->
            list.map { it.withSortedItems() }
        }
    }

    override suspend fun getSavedMeal(id: Long): SavedMealWithItems? {
        return withContext(ioDispatcher) {
            dao.getByIdWithItems(id)?.withSortedItems()
        }
    }

    override suspend fun saveMeal(rawName: String, items: List<SavedMealItemDraft>): SaveMealResult {
        return withContext(ioDispatcher) {
            when (SavedMealRules.validateItemCount(items.size)) {
                SavedMealItemsResult.Empty -> return@withContext SaveMealResult.EmptyItems
                SavedMealItemsResult.TooMany -> return@withContext SaveMealResult.TooManyItems
                SavedMealItemsResult.Valid -> Unit
            }

            val trimmedName = when (val nameResult = SavedMealRules.validateName(rawName)) {
                SavedMealNameResult.Empty -> return@withContext SaveMealResult.EmptyName
                SavedMealNameResult.TooLong -> return@withContext SaveMealResult.NameTooLong
                SavedMealNameResult.Duplicate -> return@withContext SaveMealResult.DuplicateName
                is SavedMealNameResult.Valid -> nameResult.trimmedName
            }

            val now = clock.millis()
            val meal = SavedMealEntity(
                name = trimmedName,
                createdAt = now,
                lastUsedAt = null
            )
            val orderedItems = SavedMealRules.buildOrderedItems(mealId = 0L, drafts = items)

            try {
                val id = dao.insertMealWithItems(meal, orderedItems)
                SaveMealResult.Success(id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: SQLiteConstraintException) {
                SaveMealResult.DuplicateName
            }
        }
    }

    override suspend fun renameMeal(id: Long, rawNewName: String): RenameMealResult {
        return withContext(ioDispatcher) {
            val existing = dao.getById(id) ?: return@withContext RenameMealResult.NotFound
            val existingNames = dao.getAllNames()
            val trimmedName = when (
                val validation = SavedMealRules.validateName(
                    rawName = rawNewName,
                    existingNames = existingNames,
                    currentName = existing.name
                )
            ) {
                SavedMealNameResult.Empty -> return@withContext RenameMealResult.EmptyName
                SavedMealNameResult.TooLong -> return@withContext RenameMealResult.NameTooLong
                SavedMealNameResult.Duplicate -> return@withContext RenameMealResult.DuplicateName
                is SavedMealNameResult.Valid -> validation.trimmedName
            }

            try {
                dao.updateName(id, trimmedName)
                RenameMealResult.Success
            } catch (e: CancellationException) {
                throw e
            } catch (e: SQLiteConstraintException) {
                RenameMealResult.DuplicateName
            }
        }
    }

    override suspend fun deleteMeal(id: Long) {
        withContext(ioDispatcher) {
            dao.deleteById(id)
        }
    }

    override suspend fun markMealUsed(id: Long) {
        withContext(ioDispatcher) {
            dao.updateLastUsedAt(id, clock.millis())
        }
    }
}
