package com.riderapp.app.feature.liveLocation.domain

import com.riderapp.app.core.common.Data
import com.riderapp.app.feature.location.FixRecency
import com.riderapp.app.feature.location.FixSource
import com.riderapp.app.feature.location.GeoPoint
import com.riderapp.app.feature.location.LocationError
import com.riderapp.app.feature.location.LocationFix
import com.riderapp.app.feature.location.LocationPrecision
import com.riderapp.app.feature.location.LocationProvider
import com.riderapp.app.feature.location.LocationResult
import com.riderapp.app.feature.location.LocationServicesStatus
import com.riderapp.app.feature.location.LocationStreamProvider
import com.riderapp.app.feature.location.PermissionStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Configurable [LocationProvider] fake for the share-session pre-checks. */
private class FakeLocationProvider(
    var permission: PermissionStatus = PermissionStatus.Granted(LocationPrecision.Precise),
    var services: LocationServicesStatus = LocationServicesStatus.Enabled,
) : LocationProvider {
    override suspend fun permissionStatus(): PermissionStatus = permission

    override suspend fun requestForegroundPermission(): PermissionStatus = permission

    override suspend fun servicesStatus(): LocationServicesStatus = services

    override suspend fun currentFix(): LocationResult = LocationResult.Failure(LocationError.NoFixAvailable)

    override suspend fun lastKnownFix(): LocationResult = LocationResult.Failure(LocationError.NoFixAvailable)
}

/** Fixed [LocationStreamProvider] fake: emits [items] then completes (or fails). */
private class FakeLocationStreamProvider(
    private val items: List<LocationResult>,
    private val failure: Throwable? = null,
) : LocationStreamProvider {
    override fun fixStream(): Flow<LocationResult> =
        if (failure != null) {
            flow { throw failure }
        } else {
            flowOf(*items.toTypedArray())
        }
}

/** Recording [LiveLocationRepository] fake. */
private class RecordingLiveLocationRepository(
    var publishResult: Result<Unit> = Result.success(Unit),
) : LiveLocationRepository {
    val published = mutableListOf<SharedRiderLocation>()
    var stopSharingCalls = 0
        private set

    override suspend fun publish(
        groupId: String,
        location: SharedRiderLocation,
    ): Result<Unit> {
        published += location
        return publishResult
    }

    override fun observe(
        groupId: String,
        rideStartedAtMillis: Long,
    ): Flow<Result<Data<List<SharedRiderLocation>>>> = flowOf(Result.success(Data(emptyList(), false)))

    override suspend fun stopSharing(groupId: String): Result<Unit> {
        stopSharingCalls++
        return Result.success(Unit)
    }
}

/**
 * Brick 7 [LiveShareSession] tests: typed pre-checks, policy-gated
 * publishing, and exactly-one-terminal-event semantics (D-042). Fakes only.
 */
class LiveShareSessionTest {
    private fun fix(
        lat: Double = 12.9716,
        lon: Double = 77.5946,
        timestampMillis: Long,
    ) = LocationResult.Success(
        LocationFix(
            point = GeoPoint(lat, lon),
            accuracyMeters = 5f,
            timestampMillis = timestampMillis,
            source = FixSource.Fused,
            recency = FixRecency.Current,
        ),
    )

    private fun session(
        permission: PermissionStatus = PermissionStatus.Granted(LocationPrecision.Precise),
        services: LocationServicesStatus = LocationServicesStatus.Enabled,
        stream: LocationStreamProvider,
        repository: RecordingLiveLocationRepository = RecordingLiveLocationRepository(),
    ): Pair<LiveShareSession, RecordingLiveLocationRepository> =
        LiveShareSession(
            locationProvider =
                FakeLocationProvider(
                    permission = permission,
                    services = services,
                ),
            streamProvider = stream,
            repository = repository,
        ) to repository

    @Test
    fun `missing permission fails typed before any stream subscription`() =
        runTest {
            val (session, repo) =
                session(
                    permission = PermissionStatus.Denied,
                    stream = FakeLocationStreamProvider(listOf(fix(timestampMillis = 0L))),
                )
            val events = session.share("g1", "u1", 1_000L).toList()
            assertEquals(1, events.size)
            val failed = assertIs<ShareEvent.Failed>(events.single())
            assertIs<LiveLocationError.PermissionDenied>(failed.error)
            assertTrue(repo.published.isEmpty(), "no publish may happen when permission is missing")
        }

    @Test
    fun `unsupported platform permission maps to PlatformUnavailable with the reason`() =
        runTest {
            val reason = "no location on this platform"
            val (session, _) =
                session(
                    permission = PermissionStatus.NotSupported(reason),
                    stream = FakeLocationStreamProvider(listOf(fix(timestampMillis = 0L))),
                )
            val events = session.share("g1", "u1", 1_000L).toList()
            val failed = assertIs<ShareEvent.Failed>(events.single())
            val error = assertIs<LiveLocationError.PlatformUnavailable>(failed.error)
            assertEquals(reason, error.reason)
        }

    @Test
    fun `disabled services fail typed before any stream subscription`() =
        runTest {
            val (session, repo) =
                session(
                    services = LocationServicesStatus.Disabled,
                    stream = FakeLocationStreamProvider(listOf(fix(timestampMillis = 0L))),
                )
            val events = session.share("g1", "u1", 1_000L).toList()
            val failed = assertIs<ShareEvent.Failed>(events.single())
            assertIs<LiveLocationError.ServicesDisabled>(failed.error)
            assertTrue(repo.published.isEmpty())
        }

    @Test
    fun `first accepted fix publishes and emits SessionStarted then Published then Stopped`() =
        runTest {
            val (session, repo) =
                session(
                    stream = FakeLocationStreamProvider(listOf(fix(timestampMillis = 5_000L))),
                )
            val events = session.share("g1", "u1", 1_000L).toList()
            assertEquals(
                listOf(
                    ShareEvent.SessionStarted,
                    ShareEvent.Published(repo.published.single()),
                    ShareEvent.Stopped,
                ),
                events,
            )
            assertEquals(1, repo.published.size)
            val published = repo.published.single()
            assertEquals("u1", published.uid)
            assertEquals(1_000L, published.rideStartedAtMillis)
        }

    @Test
    fun `fixes inside the rate floor without movement are gated out`() =
        runTest {
            val (session, repo) =
                session(
                    stream =
                        FakeLocationStreamProvider(
                            listOf(
                                fix(timestampMillis = 5_000L),
                                fix(timestampMillis = 6_000L), // 1 s later, same point
                            ),
                        ),
                )
            val events = session.share("g1", "u1", 1_000L).toList()
            assertEquals(1, repo.published.size, "only the first fix passes the rate floor")
            assertEquals(3, events.size) // SessionStarted, Published, Stopped
        }

    @Test
    fun `a movement-over-threshold fix after the floor publishes again`() =
        runTest {
            val (session, repo) =
                session(
                    stream =
                        FakeLocationStreamProvider(
                            listOf(
                                fix(timestampMillis = 5_000L),
                                fix(lat = 12.97187, timestampMillis = 11_000L), // ~30 m north
                            ),
                        ),
                )
            session.share("g1", "u1", 1_000L).toList()
            assertEquals(2, repo.published.size)
        }

    @Test
    fun `a stream failure maps to a typed Failed terminal event`() =
        runTest {
            val (session, repo) =
                session(
                    stream = FakeLocationStreamProvider(emptyList(), failure = RuntimeException("boom")),
                )
            val events = session.share("g1", "u1", 1_000L).toList()
            val failed = assertIs<ShareEvent.Failed>(events.single())
            assertIs<LiveLocationError.Unknown>(failed.error)
            assertTrue(repo.published.isEmpty())
        }

    @Test
    fun `an empty stream that completes with no items fails honestly`() =
        runTest {
            val (session, _) = session(stream = FakeLocationStreamProvider(emptyList()))
            val events = session.share("g1", "u1", 1_000L).toList()
            val failed = assertIs<ShareEvent.Failed>(events.single())
            assertIs<LiveLocationError.ProviderFailure>(failed.error)
        }

    @Test
    fun `stop requested mid-session terminates with Stopped after the in-flight publish`() =
        runTest {
            lateinit var session: LiveShareSession
            val publishedLocations = mutableListOf<SharedRiderLocation>()
            var publishCalls = 0
            val repo =
                object : LiveLocationRepository {
                    override suspend fun publish(
                        groupId: String,
                        location: SharedRiderLocation,
                    ): Result<Unit> {
                        publishCalls++
                        publishedLocations += location
                        // Flip the stop flag the session polls between items.
                        session.stop()
                        return Result.success(Unit)
                    }

                    override fun observe(
                        groupId: String,
                        rideStartedAtMillis: Long,
                    ): Flow<Result<Data<List<SharedRiderLocation>>>> = flowOf(Result.success(Data(emptyList(), false)))

                    override suspend fun stopSharing(groupId: String): Result<Unit> = Result.success(Unit)
                }
            session =
                LiveShareSession(
                    locationProvider = FakeLocationProvider(),
                    streamProvider =
                        FakeLocationStreamProvider(
                            listOf(
                                fix(timestampMillis = 5_000L),
                                fix(timestampMillis = 40_000L),
                            ),
                        ),
                    repository = repo,
                )
            val events = session.share("g1", "u1", 1_000L).toList()
            assertEquals(
                listOf(
                    ShareEvent.SessionStarted,
                    ShareEvent.Published(publishedLocations.single()),
                    ShareEvent.Stopped,
                ),
                events,
            )
            assertEquals(1, publishCalls, "the second fix must not publish after stop")
        }
}
