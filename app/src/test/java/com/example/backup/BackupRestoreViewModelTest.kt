package com.example.backup

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import com.example.backup.data.BackupRestoreGateway
import com.example.backup.data.CancellationExceptionWithCleanup
import com.example.backup.domain.BackupErrorReason
import com.example.backup.domain.BackupOutcome
import com.example.backup.domain.BackupProgress
import com.example.backup.domain.BackupRestoreException
import com.example.backup.domain.BackupSummary
import com.example.backup.domain.StartupRestoreResult
import com.example.backup.ui.BackupRestoreViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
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
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class BackupRestoreViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var fakeGateway: FakeBackupRestoreGateway
    private lateinit var viewModelStore: ViewModelStore
    private lateinit var viewModel: BackupRestoreViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        fakeGateway = FakeBackupRestoreGateway()
        viewModelStore = ViewModelStore()
        @Suppress("UNCHECKED_CAST")
        val factory = object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return BackupRestoreViewModel(fakeGateway) as T
            }
        }
        viewModel = ViewModelProvider(viewModelStore, factory)[BackupRestoreViewModel::class.java]
    }

    @After
    fun tearDown() {
        // Cancel viewModelScope (init StateFlow collectors + activeJob) before resetting Main.
        viewModelStore.clear()
        Dispatchers.resetMain()
    }

    @Test
    fun `initial state reflects gateway lastBackupTimestampMs and hasUndoSafetyCopy`() = runTest(testDispatcher) {
        fakeGateway.lastBackupTimestampMs.value = 1732800000000L
        fakeGateway.hasUndoSafetyCopy.value = true
        advanceUntilIdle()

        assertEquals(1732800000000L, viewModel.uiState.value.lastBackupTimestampMs)
        assertTrue(viewModel.uiState.value.hasUndoSafetyCopy)
    }

    @Test
    fun `create document updates progress and emits BackupSuccess`() = runTest(testDispatcher) {
        val gate = CompletableDeferred<Unit>()
        fakeGateway.createGate = gate

        viewModel.onCreateDocumentResult(Uri.parse("content://docs/backup.fitbak"))
        testDispatcher.scheduler.runCurrent()

        assertTrue(viewModel.uiState.value.isBusy)
        gate.complete(Unit)
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isBusy)
        assertEquals(BackupOutcome.BackupSuccess("fitapp-backup.fitbak"), viewModel.uiState.value.lastOutcome)

        viewModel.dismissOutcome()
        assertEquals(BackupOutcome.Idle, viewModel.uiState.value.lastOutcome)
    }

    @Test
    fun `cancelling active backup cleans up and emits BackupCancelled`() = runTest(testDispatcher) {
        fakeGateway.createGate = CompletableDeferred() // stays suspended until cancelled

        viewModel.onCreateDocumentResult(Uri.parse("content://docs/cancel.fitbak"))
        testDispatcher.scheduler.runCurrent()
        assertTrue(viewModel.uiState.value.isBusy)

        viewModel.cancelActiveOperation()
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isBusy)
        assertEquals(BackupOutcome.BackupCancelled(cleanedUpPartialFile = true), viewModel.uiState.value.lastOutcome)
    }

    @Test
    fun `open document validates archive then confirm triggers staging and AppRestarter`() = runTest(testDispatcher) {
        viewModel.onOpenDocumentResult(Uri.parse("content://docs/restore.fitbak"))
        advanceUntilIdle()

        val pending = viewModel.uiState.value.pendingConfirmation
        assertNotNull(pending)
        assertEquals(5L, pending?.diaryEntriesCount)
        assertEquals(0, fakeGateway.restartCount)

        viewModel.confirmPendingRestore()
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.pendingConfirmation)
        assertEquals(1, fakeGateway.stageRestoreCount)
        assertEquals(1, fakeGateway.restartCount)
    }

    @Test
    fun `open document validation failure exposes typed BackupOutcome Failure`() = runTest(testDispatcher) {
        fakeGateway.validateException = BackupRestoreException(BackupErrorReason.WRONG_APP, "different app")

        viewModel.onOpenDocumentResult(Uri.parse("content://docs/other_app.fitbak"))
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.pendingConfirmation)
        val failure = viewModel.uiState.value.lastOutcome as BackupOutcome.Failure
        val causeChain = generateSequence(failure.cause) { it.cause }
            .joinToString(" -> ") { "${it::class.java.name}: ${it.message}" }
        assertEquals(
            "Unexpected Failure reason: detail=${failure.detail}, causeChain=[$causeChain]",
            BackupErrorReason.WRONG_APP,
            failure.reason
        )
    }

    @Test
    fun `undo flow shows confirm dialog then stages undo and calls AppRestarter`() = runTest(testDispatcher) {
        fakeGateway.hasUndoSafetyCopy.value = true
        advanceUntilIdle()

        viewModel.requestUndoConfirm()
        assertTrue(viewModel.uiState.value.showUndoConfirmDialog)

        viewModel.confirmUndoRestore()
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.showUndoConfirmDialog)
        assertEquals(1, fakeGateway.stageUndoCount)
        assertEquals(1, fakeGateway.restartCount)
    }

    @Test
    fun `clearUndoSafetyCopy clears safety copy and emits UndoCopyCleared`() = runTest(testDispatcher) {
        fakeGateway.hasUndoSafetyCopy.value = true
        advanceUntilIdle()

        viewModel.clearUndoSafetyCopy()
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.hasUndoSafetyCopy)
        assertEquals(BackupOutcome.UndoCopyCleared, viewModel.uiState.value.lastOutcome)
    }

    private class FakeBackupRestoreGateway : BackupRestoreGateway {
        override val lastBackupTimestampMs = MutableStateFlow(0L)
        override val hasUndoSafetyCopy = MutableStateFlow(false)

        var createGate: CompletableDeferred<Unit>? = null
        var validateException: Exception? = null
        var restartCount = 0
        var stageRestoreCount = 0
        var stageUndoCount = 0

        override fun suggestedBackupFileName(): String = "fitapp-backup-20261128-0630.fitbak"
        override fun resolveDisplayName(uri: Uri, fallbackName: String): String = "fitapp-backup.fitbak"
        override fun consumeStartupRestoreResult(): StartupRestoreResult? = null

        override suspend fun createBackup(
            uri: Uri,
            onProgress: (BackupProgress) -> Unit
        ): BackupOutcome {
            onProgress(BackupProgress.CreatingSnapshot)
            try {
                createGate?.await()
            } catch (ce: CancellationException) {
                throw CancellationExceptionWithCleanup(ce, cleanedUpPartialFile = true)
            }
            onProgress(BackupProgress.WritingArchive(100))
            return BackupOutcome.BackupSuccess("fitapp-backup.fitbak")
        }

        override suspend fun validateBackup(
            uri: Uri,
            displayName: String,
            onProgress: (BackupProgress) -> Unit
        ): BackupSummary {
            onProgress(BackupProgress.ReadingAndValidating)
            validateException?.let { throw it }
            return BackupSummary(
                fileName = displayName,
                createdUtc = "2026-11-28T06:30:00Z",
                appVersionName = "1.0",
                appVersionCode = 1,
                diaryEntriesCount = 5L,
                workoutSessionsCount = 2L,
                workoutSetsCount = 12L,
                routinesCount = 3L,
                customFoodsCount = 4L,
                userDbVersion = 3,
                customFoodsDbVersion = 3,
                stagedValidationId = "/tmp/fake"
            )
        }

        override suspend fun stageValidatedRestore(
            summary: BackupSummary,
            onProgress: (BackupProgress) -> Unit
        ) {
            onProgress(BackupProgress.CreatingSafetyCopy)
            onProgress(BackupProgress.StagingRestore)
            stageRestoreCount++
        }

        override suspend fun stageUndoRestore(onProgress: (BackupProgress) -> Unit) {
            onProgress(BackupProgress.PreparingUndo)
            stageUndoCount++
        }

        override suspend fun clearUndoSafetyCopy() {
            hasUndoSafetyCopy.value = false
        }

        override fun restartAfterStaging() {
            restartCount++
        }
    }
}
