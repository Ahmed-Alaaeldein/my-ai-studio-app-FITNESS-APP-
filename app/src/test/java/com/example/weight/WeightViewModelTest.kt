package com.example.weight

import com.example.settings.data.ProfileSettings
import com.example.settings.domain.UnitConverters
import com.example.settings.domain.WeightUnit
import com.example.weight.data.WeightEntryEntity
import com.example.weight.data.WeightEntryRepository
import com.example.weight.domain.WeightChartRange
import com.example.weight.domain.WeightInputError
import com.example.weight.domain.WeightValidator
import com.example.weight.ui.WeightLogEvent
import com.example.weight.ui.WeightLogViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class)
class WeightViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private val fixedToday = LocalDate.of(2026, 11, 20)
    private val fixedClock: Clock = Clock.fixed(
        fixedToday.atStartOfDay(ZoneOffset.UTC).toInstant(),
        ZoneOffset.UTC
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `validation rejects empty and NaN and 3 decimals`() = runTest(testDispatcher) {
        val repo = FakeWeightRepository()
        val settings = FakeWeightAppSettings(ProfileSettings(weightUnit = WeightUnit.KG))
        val vm = WeightLogViewModel(repo, settings, fixedClock)
        val collectJob = backgroundScope.launch { vm.uiState.collect {} }

        vm.onWeightInputChanged("")
        vm.saveEntry()
        assertEquals(WeightInputError.EMPTY, vm.uiState.value.weightError)
        assertTrue(repo.currentEntries().isEmpty())

        vm.onWeightInputChanged("NaN")
        vm.saveEntry()
        assertEquals(WeightInputError.INVALID_NUMBER, vm.uiState.value.weightError)
        assertTrue(repo.currentEntries().isEmpty())

        vm.onWeightInputChanged("74.123")
        vm.saveEntry()
        assertEquals(WeightInputError.INVALID_NUMBER, vm.uiState.value.weightError)
        assertTrue(repo.currentEntries().isEmpty())

        vm.onWeightInputChanged("74.12")
        vm.saveEntry()
        assertNull(vm.uiState.value.weightError)
        assertEquals(1, repo.currentEntries().size)
        assertEquals(74.12, repo.currentEntries().first().weightKg, 0.0001)

        collectJob.cancel()
    }

    @Test
    fun `validation converts lb to kg and checks bounds`() = runTest(testDispatcher) {
        val repo = FakeWeightRepository()
        val settings = FakeWeightAppSettings(ProfileSettings(weightUnit = WeightUnit.LB))
        val vm = WeightLogViewModel(repo, settings, fixedClock)
        val collectJob = backgroundScope.launch { vm.uiState.collect {} }

        // Below 30 kg (~66.1 lb)
        vm.onWeightInputChanged("50")
        vm.saveEntry()
        assertEquals(WeightInputError.OUT_OF_RANGE, vm.uiState.value.weightError)
        assertTrue(repo.currentEntries().isEmpty())

        // Valid 165 lb -> kg
        vm.onWeightInputChanged("165")
        vm.saveEntry()
        assertNull(vm.uiState.value.weightError)
        assertEquals(1, repo.currentEntries().size)
        assertEquals(UnitConverters.lbToKg(165.0), repo.currentEntries().first().weightKg, 0.0001)

        collectJob.cancel()
    }

    @Test
    fun `note trims whitespace and caps at 120 chars`() = runTest(testDispatcher) {
        val repo = FakeWeightRepository()
        val settings = FakeWeightAppSettings(ProfileSettings(weightUnit = WeightUnit.KG))
        val vm = WeightLogViewModel(repo, settings, fixedClock)
        val collectJob = backgroundScope.launch { vm.uiState.collect {} }

        val oversized = "   " + "a".repeat(150) + "   "
        vm.onWeightInputChanged("75.0")
        vm.onNoteInputChanged(oversized)
        assertEquals(WeightValidator.MAX_NOTE_LENGTH, vm.uiState.value.noteInput.length)

        vm.saveEntry()
        val savedNote = repo.currentEntries().first().note
        assertNotNull(savedNote)
        assertEquals(WeightValidator.MAX_NOTE_LENGTH - 3, savedNote!!.length)

        // Blank note becomes null
        vm.onWeightInputChanged("75.2")
        vm.onNoteInputChanged("   ")
        vm.saveEntry()
        assertNull(repo.currentEntries().first().note)

        collectJob.cancel()
    }

    @Test
    fun `future date rejected and default is clock today`() = runTest(testDispatcher) {
        val repo = FakeWeightRepository()
        val settings = FakeWeightAppSettings(ProfileSettings(weightUnit = WeightUnit.KG))
        val vm = WeightLogViewModel(repo, settings, fixedClock)
        val collectJob = backgroundScope.launch { vm.uiState.collect {} }

        val todayEpoch = fixedToday.toEpochDay()
        assertEquals(todayEpoch, vm.uiState.value.selectedEpochDay)
        assertEquals(todayEpoch, vm.uiState.value.todayEpochDay)

        vm.onDateSelected(todayEpoch + 1L)
        assertEquals(WeightInputError.FUTURE_DATE, vm.uiState.value.dateError)

        vm.onWeightInputChanged("75.0")
        vm.saveEntry()
        assertTrue(repo.currentEntries().isEmpty())

        collectJob.cancel()
    }

    @Test
    fun `edit updates weight and note keeps same date`() = runTest(testDispatcher) {
        val originalDay = fixedToday.minusDays(3).toEpochDay()
        val repo = FakeWeightRepository(
            listOf(WeightEntryEntity(id = 10L, date = originalDay, weightKg = 76.0, note = "old"))
        )
        val settings = FakeWeightAppSettings(ProfileSettings(weightUnit = WeightUnit.KG))
        val vm = WeightLogViewModel(repo, settings, fixedClock)
        val collectJob = backgroundScope.launch { vm.uiState.collect {} }

        val original = repo.currentEntries().first()
        vm.startEditing(original)
        assertTrue(vm.uiState.value.isEditing)
        assertEquals("76", vm.uiState.value.weightInput)

        // Attempt to change date while editing is ignored
        vm.onDateSelected(fixedToday.toEpochDay())
        assertEquals(originalDay, vm.uiState.value.selectedEpochDay)

        vm.onWeightInputChanged("75.5")
        vm.onNoteInputChanged("updated")
        vm.saveEntry()

        assertFalse(vm.uiState.value.isEditing)
        val updated = repo.getById(10L)!!
        assertEquals(originalDay, updated.date)
        assertEquals(75.5, updated.weightKg, 0.0001)
        assertEquals("updated", updated.note)

        collectJob.cancel()
    }

    @Test
    fun `delete emits undo and restores if vacant`() = runTest(testDispatcher) {
        val day = fixedToday.minusDays(1).toEpochDay()
        val entry = WeightEntryEntity(id = 7L, date = day, weightKg = 74.0, note = "fasted")
        val repo = FakeWeightRepository(listOf(entry))
        val settings = FakeWeightAppSettings(ProfileSettings(weightUnit = WeightUnit.KG))
        val vm = WeightLogViewModel(repo, settings, fixedClock)
        val events = mutableListOf<WeightLogEvent>()
        val collectJob = backgroundScope.launch { vm.uiState.collect {} }
        val eventJob = backgroundScope.launch { vm.events.collect { events.add(it) } }

        vm.deleteEntry(entry)
        assertTrue(repo.currentEntries().isEmpty())
        val deleteEvent = events.filterIsInstance<WeightLogEvent.Deleted>().single()
        assertEquals(entry, deleteEvent.entry)

        vm.undoDelete(deleteEvent.entry)
        assertEquals(1, repo.currentEntries().size)
        assertEquals(74.0, repo.currentEntries().first().weightKg, 0.0001)
        assertTrue(events.any { it is WeightLogEvent.Restored })

        collectJob.cancel()
        eventJob.cancel()
    }

    @Test
    fun `undo dropped silently when date re logged`() = runTest(testDispatcher) {
        val day = fixedToday.toEpochDay()
        val oldEntry = WeightEntryEntity(id = 5L, date = day, weightKg = 75.0, note = "old")
        val repo = FakeWeightRepository(listOf(oldEntry))
        val settings = FakeWeightAppSettings(ProfileSettings(weightUnit = WeightUnit.KG))
        val vm = WeightLogViewModel(repo, settings, fixedClock)
        val events = mutableListOf<WeightLogEvent>()
        val collectJob = backgroundScope.launch { vm.uiState.collect {} }
        val eventJob = backgroundScope.launch { vm.events.collect { events.add(it) } }

        vm.deleteEntry(oldEntry)
        vm.onWeightInputChanged("73.5")
        vm.onNoteInputChanged("newer")
        vm.saveEntry()

        val eventsBeforeUndo = events.size
        vm.undoDelete(oldEntry)
        assertEquals(eventsBeforeUndo, events.size)
        assertEquals(1, repo.currentEntries().size)
        assertEquals(73.5, repo.currentEntries().first().weightKg, 0.0001)
        assertEquals("newer", repo.currentEntries().first().note)

        collectJob.cancel()
        eventJob.cancel()
    }

    @Test
    fun `range stays session only and defaults to 30d`() = runTest(testDispatcher) {
        val repo = FakeWeightRepository()
        val settings = FakeWeightAppSettings()
        val vm1 = WeightLogViewModel(repo, settings, fixedClock)
        val collect1 = backgroundScope.launch { vm1.uiState.collect {} }

        assertEquals(WeightChartRange.DAYS_30, vm1.uiState.value.selectedRange)
        vm1.onRangeSelected(WeightChartRange.ALL)
        assertEquals(WeightChartRange.ALL, vm1.uiState.value.selectedRange)
        collect1.cancel()

        // New VM session resets to 30d
        val vm2 = WeightLogViewModel(repo, settings, fixedClock)
        assertEquals(WeightChartRange.DAYS_30, vm2.uiState.value.selectedRange)
    }
}

internal class FakeWeightRepository(
    initial: List<WeightEntryEntity> = emptyList()
) : WeightEntryRepository {
    private val entries = MutableStateFlow(initial)
    private var nextId = (initial.maxOfOrNull { it.id } ?: 0L) + 1L

    fun currentEntries(): List<WeightEntryEntity> = entries.value

    override fun observeLatest(): Flow<WeightEntryEntity?> =
        entries.map { list -> list.maxByOrNull { it.date } }

    override fun observeAllAsc(): Flow<List<WeightEntryEntity>> =
        entries.map { list -> list.sortedBy { it.date } }

    override fun observeAllDesc(): Flow<List<WeightEntryEntity>> =
        entries.map { list -> list.sortedByDescending { it.date } }

    override suspend fun getById(id: Long): WeightEntryEntity? =
        entries.value.firstOrNull { it.id == id }

    override suspend fun getByDate(epochDay: Long): WeightEntryEntity? =
        entries.value.firstOrNull { it.date == epochDay }

    override suspend fun getLatestSync(): WeightEntryEntity? =
        entries.value.maxByOrNull { it.date }

    override suspend fun upsertByDate(
        date: Long,
        weightKg: Double,
        note: String?,
        createdAt: Long
    ): Long {
        val existing = entries.value.firstOrNull { it.date == date }
        return if (existing != null) {
            val updated = existing.copy(weightKg = weightKg, note = note)
            entries.value = entries.value.map { if (it.id == existing.id) updated else it }
            existing.id
        } else {
            val id = nextId++
            entries.value = entries.value + WeightEntryEntity(
                id = id,
                date = date,
                weightKg = weightKg,
                note = note,
                createdAt = createdAt
            )
            id
        }
    }

    override suspend fun updateWeightAndNote(id: Long, weightKg: Double, note: String?): Boolean {
        val existing = entries.value.firstOrNull { it.id == id } ?: return false
        entries.value = entries.value.map {
            if (it.id == id) existing.copy(weightKg = weightKg, note = note) else it
        }
        return true
    }

    override suspend fun restoreIfDateVacant(entry: WeightEntryEntity): Boolean {
        if (entries.value.any { it.date == entry.date }) return false
        val id = nextId++
        entries.value = entries.value + entry.copy(id = id)
        return true
    }

    override suspend fun deleteById(id: Long) {
        entries.value = entries.value.filterNot { it.id == id }
    }
}
