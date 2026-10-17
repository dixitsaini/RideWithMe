package com.riderapp.app.feature.trips.ui

import com.riderapp.app.core.logging.NoOpAppLogger
import com.riderapp.app.feature.destination.domain.TravelMode
import com.riderapp.app.feature.location.GeoPoint
import com.riderapp.app.feature.trips.domain.RecordedTrip
import com.riderapp.app.feature.trips.domain.TripError
import com.riderapp.app.feature.trips.domain.TripOutcome
import com.riderapp.app.feature.trips.domain.TripSample
import com.riderapp.app.feature.trips.domain.TripStore
import com.riderapp.app.feature.trips.domain.TripUseCases
import com.riderapp.app.feature.trips.export.TripExportContent
import com.riderapp.app.feature.trips.export.TripExportFormat
import com.riderapp.app.feature.trips.export.TripShareHandoff
import com.riderapp.app.feature.trips.export.TripShareOutcome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Brick 9: trip-history and trip-detail ViewModels. Invariants:
 * - Opening a screen only reads — it never creates a trip.
 * - An empty list is a real Loaded state, not an Error.
 * - A missing id resolves to NotFound, never a fabricated trip.
 * - A store failure surfaces the typed user message.
 */
class TripViewModelsTest {
    private class MemoryTripStore : TripStore {
        val saved = mutableListOf<RecordedTrip>()
        var failList = false
        var failGet = false
        var failUpdate = false
        var failDelete = false

        override suspend fun save(trip: RecordedTrip): Result<Unit> {
            saved += trip
            return Result.success(Unit)
        }

        override suspend fun list(limit: Int): Result<List<RecordedTrip>> =
            if (failList) Result.failure(TripError.StorageFailure(debugDetails = "test")) else Result.success(saved.take(limit))

        override suspend fun get(id: String): Result<RecordedTrip?> =
            if (failGet) {
                Result.failure(
                    TripError.StorageFailure(debugDetails = "test"),
                )
            } else {
                Result.success(saved.firstOrNull { it.id == id })
            }

        override suspend fun delete(id: String): Result<Boolean> {
            if (failDelete) return Result.failure(TripError.StorageFailure(debugDetails = "test"))
            return Result.success(saved.removeAll { it.id == id })
        }

        override suspend fun update(trip: RecordedTrip): Result<Boolean> {
            if (failUpdate) return Result.failure(TripError.StorageFailure(debugDetails = "test"))
            val index = saved.indexOfFirst { it.id == trip.id }
            if (index < 0) return Result.success(false)
            saved[index] = trip
            return Result.success(true)
        }
    }

    private val tripStore = MemoryTripStore()
    private val useCases = TripUseCases(tripStore, NoOpAppLogger)

    private fun trip(id: String) =
        RecordedTrip(
            id = id,
            originName = "Origin",
            destinationName = "Destination",
            travelMode = TravelMode.Drive,
            outcome = TripOutcome.Completed,
            startedAtMillis = 0L,
            endedAtMillis = 1_000L,
            durationSeconds = 1L,
            distanceMeters = 10.0,
            path = listOf(TripSample(GeoPoint(0.0, 0.0), 0L, 5f)),
            plannedDistanceMeters = null,
            plannedDurationSeconds = null,
        )

    private fun historyVm() = TripHistoryViewModel(useCases, NoOpAppLogger)

    /** Captures the requested share content so tests can assert privacy defaults. */
    private class RecordingTripShareHandoff : TripShareHandoff {
        val shared = mutableListOf<TripExportContent>()
        var outcome: TripShareOutcome = TripShareOutcome.Opened

        override suspend fun share(content: TripExportContent): TripShareOutcome {
            shared += content
            return outcome
        }
    }

    private fun detailVm(shareHandoff: TripShareHandoff = RecordingTripShareHandoff()) =
        TripDetailViewModel(useCases, shareHandoff, NoOpAppLogger)

    private fun vmTest(block: suspend TestScope.() -> Unit) =
        runTest {
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            try {
                block()
            } finally {
                Dispatchers.resetMain()
            }
        }

    // --- history --------------------------------------------------------------------------

    @Test
    fun `empty history is a real Loaded state, not an error`() =
        vmTest {
            val vm = historyVm()
            vm.loadCore()
            val state = assertIs<TripHistoryUiState.Loaded>(vm.uiState.value)
            assertTrue(state.trips.isEmpty())
        }

    @Test
    fun `history lists saved trips newest-first as stored`() =
        vmTest {
            tripStore.saved += listOf(trip("older"), trip("newer"))
            val vm = historyVm()
            vm.loadCore()
            val state = assertIs<TripHistoryUiState.Loaded>(vm.uiState.value)
            assertEquals(listOf("older", "newer"), state.trips.map { it.id })
        }

    @Test
    fun `a store failure surfaces the typed user message`() =
        vmTest {
            tripStore.failList = true
            val vm = historyVm()
            vm.loadCore()
            val state = assertIs<TripHistoryUiState.Error>(vm.uiState.value)
            assertTrue(state.message.isNotBlank())
            // The typed message never contains coordinates or trip ids.
            assertTrue(!state.message.contains("0.0"), "error message must not embed coordinates")
        }

    @Test
    fun `repeated load is idempotent unless forced`() =
        vmTest {
            val vm = historyVm()
            vm.loadCore()
            // Second load without force is a no-op (state stays Loaded).
            vm.loadCore()
            assertIs<TripHistoryUiState.Loaded>(vm.uiState.value)
            // Force reload after a new trip appears.
            tripStore.saved += trip("fresh")
            vm.loadCore(force = true)
            val state = assertIs<TripHistoryUiState.Loaded>(vm.uiState.value)
            assertEquals(1, state.trips.size)
        }

    // --- detail ------------------------------------------------------------------------------

    @Test
    fun `detail loads a saved trip by id`() =
        vmTest {
            tripStore.saved += trip("found")
            val vm = detailVm()
            vm.loadCore("found")
            val state = assertIs<TripDetailUiState.Loaded>(vm.uiState.value)
            assertEquals("found", state.trip.id)
        }

    @Test
    fun `a missing id resolves to NotFound, never a fabricated trip`() =
        vmTest {
            val vm = detailVm()
            vm.loadCore("does-not-exist")
            assertIs<TripDetailUiState.NotFound>(vm.uiState.value)
        }

    @Test
    fun `a store failure on detail surfaces the typed user message`() =
        vmTest {
            tripStore.failGet = true
            val vm = detailVm()
            vm.loadCore("any")
            val state = assertIs<TripDetailUiState.Error>(vm.uiState.value)
            assertTrue(state.message.isNotBlank())
        }

    @Test
    fun `load with a blank id short-circuits to NotFound`() =
        vmTest {
            val vm = detailVm()
            vm.load("   ")
            advanceUntilIdle()
            assertIs<TripDetailUiState.NotFound>(vm.uiState.value)
        }

    // --- brick 10: archive filter / rename / archive / delete (history) -----------------------

    @Test
    fun `archived trips are hidden by default and shown only by the filter`() =
        vmTest {
            tripStore.saved += trip("archived-one").let { it.copy(archived = true) }
            tripStore.saved += trip("kept")
            val vm = historyVm()
            vm.loadCore()
            val loaded = assertIs<TripHistoryUiState.Loaded>(vm.uiState.value)
            assertEquals(2, loaded.trips.size, "the full list is still in memory")
            assertEquals(listOf("kept"), loaded.visibleTrips.map { it.id }, "archived rows stay out of the default list")
            assertEquals(1, loaded.archivedCount)

            vm.onToggleShowArchived()
            val filtered =
                assertIs<TripHistoryUiState.Loaded>(vm.uiState.value)
            assertTrue(filtered.showArchived)
            assertEquals(listOf("archived-one", "kept"), filtered.visibleTrips.map { it.id })
            assertNull(filtered.notice, "flipping the filter is not a mutation — no notice")

            vm.onToggleShowArchived()
            val back = assertIs<TripHistoryUiState.Loaded>(vm.uiState.value)
            assertFalse(back.showArchived)
            assertEquals(listOf("kept"), back.visibleTrips.map { it.id }, "the rider's filter is restored, archive kept intact")
        }

    @Test
    fun `rename persists only the display name and keeps the confirmation`() =
        vmTest {
            tripStore.saved += trip("target")
            val vm = historyVm()
            vm.loadCore()
            vm.renameCore("target", "  Weekend ride ")
            val state = assertIs<TripHistoryUiState.Loaded>(vm.uiState.value)
            val renamed = state.trips.first { it.id == "target" }
            assertEquals("Weekend ride", renamed.displayName)
            assertFalse(renamed.archived, "rename must not archive anything")
            assertEquals("Trip renamed.", state.notice, "the reload carries the confirmation to the rider")
        }

    @Test
    fun `rename of a missing trip surfaces the not-found notice without a reload`() =
        vmTest {
            tripStore.saved += trip("other")
            val vm = historyVm()
            vm.loadCore()
            vm.renameCore("ghost", "Whatever")
            val state = assertIs<TripHistoryUiState.Loaded>(vm.uiState.value)
            assertEquals("That trip isn't on this device anymore.", state.notice)
        }

    @Test
    fun `rename failure surfaces the typed user message`() =
        vmTest {
            tripStore.failUpdate = true
            tripStore.saved += trip("target")
            val vm = historyVm()
            vm.loadCore()
            vm.renameCore("target", "Whatever")
            val state = assertIs<TripHistoryUiState.Loaded>(vm.uiState.value)
            val notice = assertNotNull(state.notice, "the failure message reaches the rider through the notice")
            assertTrue(notice.isNotBlank())
        }

    @Test
    fun `archive hides by default and unarchive restores with notices`() =
        vmTest {
            tripStore.saved += trip("target")
            val vm = historyVm()
            vm.loadCore()
            vm.archiveCore("target", archived = true)
            val reloaded = assertIs<TripHistoryUiState.Loaded>(vm.uiState.value)
            assertTrue(reloaded.trips.first { it.id == "target" }.archived)
            assertEquals("Trip archived.", reloaded.notice)
            assertFalse(reloaded.showArchived, "archive never flips the rider's filter")
            assertTrue(reloaded.visibleTrips.isEmpty(), "the just-archived row now hides by default")
            assertEquals(1, reloaded.archivedCount)

            vm.archiveCore("target", archived = false)
            val restored = assertIs<TripHistoryUiState.Loaded>(vm.uiState.value)
            assertFalse(restored.trips.first { it.id == "target" }.archived)
            assertEquals("Trip unarchived.", restored.notice)
            assertEquals(0, restored.archivedCount)
            assertEquals(listOf("target"), restored.visibleTrips.map { it.id })
        }

    @Test
    fun `archive of a missing trip surfaces the not-found notice`() =
        vmTest {
            tripStore.saved += trip("other")
            val vm = historyVm()
            vm.loadCore()
            vm.archiveCore("ghost", archived = true)
            val state = assertIs<TripHistoryUiState.Loaded>(vm.uiState.value)
            assertEquals("That trip isn't on this device anymore.", state.notice)
        }

    @Test
    fun `delete removes the trip and surfaces the confirmation`() =
        vmTest {
            tripStore.saved += trip("target")
            tripStore.saved += trip("kept")
            val vm = historyVm()
            vm.loadCore()
            vm.deleteCore("target")
            val state = assertIs<TripHistoryUiState.Loaded>(vm.uiState.value)
            assertEquals(listOf("kept"), state.trips.map { it.id })
            assertEquals("Trip deleted.", state.notice)
        }

    // --- brick 10: detail rename / archive / share / delete ----------------------------------

    @Test
    fun `detail rename persists and reloads with a notice`() =
        vmTest {
            tripStore.saved += trip("found")
            val vm = detailVm()
            vm.loadCore("found")
            vm.renameCore("  Rename applied")
            val state = assertIs<TripDetailUiState.Loaded>(vm.uiState.value)
            assertEquals("Rename applied", state.trip.displayName)
            assertEquals("Trip renamed.", state.notice)
        }

    @Test
    fun `detail archive reloads the trip with the notice`() =
        vmTest {
            tripStore.saved += trip("found")
            val vm = detailVm()
            vm.loadCore("found")
            vm.archiveCore(archived = true)
            val state = assertIs<TripDetailUiState.Loaded>(vm.uiState.value)
            assertTrue(state.trip.archived)
            assertEquals("Trip archived.", state.notice)
        }

    @Test
    fun `detail delete reports close on success and failure keeps the screen up`() =
        vmTest {
            tripStore.saved += trip("found")
            val vm = detailVm()
            vm.loadCore("found")
            assertTrue(vm.deleteCore(), "a completed delete must let the screen close")

            val failingStore =
                MemoryTripStore().apply {
                    failDelete = true
                    saved += trip("found")
                }
            val failingVm =
                TripDetailViewModel(TripUseCases(failingStore, NoOpAppLogger), RecordingTripShareHandoff(), NoOpAppLogger)
            failingVm.loadCore("found")
            assertIs<TripDetailUiState.Loaded>(failingVm.uiState.value)
            assertFalse(failingVm.deleteCore(), "a storage failure keeps the screen open")
            val errorState = assertIs<TripDetailUiState.Loaded>(failingVm.uiState.value)
            val failureNotice = assertNotNull(errorState.notice, "the failure message reaches the rider through the notice")
            assertTrue(failureNotice.isNotBlank())
        }

    @Test
    fun `detail share requests the summary content by default`() =
        vmTest {
            val handoff = RecordingTripShareHandoff()
            tripStore.saved += trip("found").let { it.copy(displayName = "Track") }
            val vm = detailVm(handoff)
            vm.loadCore("found")
            vm.shareCore(TripExportFormat.Summary)
            advanceUntilIdle()
            assertEquals(1, handoff.shared.size, "exactly one share request toward the platform")
            val content = handoff.shared.single()
            assertEquals("text/plain", content.mimeType)
            assertFalse(content.containsPath, "the default summary is summary-only (D-045)")
            val state = assertIs<TripDetailUiState.Loaded>(vm.uiState.value)
            val notice = assertNotNull(state.notice, "the share must tell the rider the handoff is not revocable")
            assertTrue(notice.contains("can't be revoked remotely"))
        }

    @Test
    fun `detail share of gpx carries the full path only when chosen`() =
        vmTest {
            val handoff = RecordingTripShareHandoff()
            tripStore.saved += trip("found")
            val vm = detailVm(handoff)
            vm.loadCore("found")
            vm.shareCore(TripExportFormat.Gpx)
            advanceUntilIdle()
            val content = handoff.shared.single()
            assertTrue(content.containsPath, "GPX is the explicit opt-in to the recorded path")
        }

    @Test
    fun `detail share unavailability surfaces the platform reason through the notice`() =
        vmTest {
            val handoff =
                RecordingTripShareHandoff().apply {
                    outcome = TripShareOutcome.Unavailable("No app on this device accepted the share request.")
                }
            tripStore.saved += trip("found")
            val vm = detailVm(handoff)
            vm.loadCore("found")
            vm.shareCore(TripExportFormat.Summary)
            advanceUntilIdle()
            val state = assertIs<TripDetailUiState.Loaded>(vm.uiState.value)
            assertEquals("No app on this device accepted the share request.", state.notice)
        }

    @Test
    fun `detail share failure surfaces the generic message, never the reason`() =
        vmTest {
            tripStore.saved += trip("found")
            val vm =
                detailVm(
                    object : TripShareHandoff {
                        override suspend fun share(content: TripExportContent): TripShareOutcome {
                            error("platform blew up")
                        }
                    },
                )
            vm.loadCore("found")
            vm.shareCore(TripExportFormat.Summary)
            advanceUntilIdle()
            val state = assertIs<TripDetailUiState.Loaded>(vm.uiState.value)
            assertEquals("Something went wrong. Please try again.", state.notice)
        }

    @Test
    fun `share with nothing loaded is a no-op, not a fabricated success`() =
        vmTest {
            val handoff = RecordingTripShareHandoff()
            val vm = detailVm(handoff)
            vm.shareCore(TripExportFormat.Gpx)
            advanceUntilIdle()
            assertTrue(handoff.shared.isEmpty(), "no share request leaves the device")
            assertIs<TripDetailUiState.Loading>(vm.uiState.value)
        }
}
