package com.riderapp.app.feature.trips.export

/*
 * Platform seam for the "local export through the OS share sheet" decision
 * (brick 10, D-045). The renderer of [TripExportContent] is pure; the
 * handoff is the one place that touches platform share UI.
 *
 * Provider independence: Android offers the system share sheet; platforms
 * without a wired share affordance bind [UnavailableTripShareHandoff] and
 * report an honest reason — never a faked success.
 */

/**
 * What the platform handoff actually knows. It never claims more than that:
 * "opened" means the share affordance was presented — picking the receiving
 * app (and keeping a copy) is the user's action on the OS surface.
 */
sealed interface TripShareOutcome {
    /**
     * The platform share affordance opened and will present [content] to the
     * user's chosen receiver.
     */
    data object Opened : TripShareOutcome

    /**
     * No share affordance on this platform (or no receiving app). [reason]
     * is a static, payload-free platform description safe to display and log.
     */
    data class Unavailable(
        val reason: String,
    ) : TripShareOutcome
}

/**
 * The single boundary that touches platform share UI (brick 10, D-045).
 *
 * Contracts:
 * - Device-local only: implementations never upload, never open a network
 *   connection, and never touch the trips store.
 * - Returns [TripShareOutcome.Opened] only when the share UI was actually
 *   presented; [TripShareOutcome.Unavailable] for honest platform gaps. It
 *   never reports a receiver's acceptance (the OS already shows that to the
 *   user).
 * - Structured cancellation must rethrow; other exceptions are caller-side
 *   typed failures (no coordinates ever leak through).
 */
interface TripShareHandoff {
    /**
     * Presents [content] through the platform share affordance.
     */
    suspend fun share(content: TripExportContent): TripShareOutcome
}

/**
 * Explicit "no share affordance wired on this platform" handoff — the honest
 * desktop/iOS binding until a real platform integration replaces it. The
 * reason is a static composition-root constant; it is safe to display.
 */
class UnavailableTripShareHandoff(
    private val reason: String,
) : TripShareHandoff {
    override suspend fun share(content: TripExportContent): TripShareOutcome = TripShareOutcome.Unavailable(reason)

    /** Log-safe: reason length only — never the reason text verbatim in logs. */
    override fun toString(): String = "UnavailableTripShareHandoff(reason=${reason.length} chars)"
}
