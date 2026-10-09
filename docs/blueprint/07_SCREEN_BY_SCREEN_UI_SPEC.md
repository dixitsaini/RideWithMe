# 7. Screen-by-screen UI/UX implementation specification

This is an implementation-oriented UI specification, not a claim that final high-fidelity visual designs have already been approved. Use the design system and low-fidelity layout guidance below as the baseline. Keep the UI map-first, calm, readable outdoors, and safe to use when stopped. Avoid tiny controls and dense text while riding.

## 7.1 Global app shell
- Primary destinations: Map/Ride, Groups, Trips, Profile/Settings.
- Do not show navigation destinations that are not implemented; no dead tabs or fake buttons.
- Keep current account, active group, active ride, and navigation session as distinct state concepts.
- Global surfaces: snackbars/toasts for transient feedback; confirmation dialog/bottom sheet for destructive actions; full-screen blocking state only when the user truly cannot continue.
- System back, toolbar back, close, and cancel must have consistent, separately tested behavior.
- Support light and dark themes from semantic tokens. Use high contrast for map labels and route lines in both themes.
- Support system font scaling, screen readers, content descriptions, focus order, and touch targets generally at least 48dp.
- UI must distinguish Loading, Empty, Error, Offline, Permission Required/Denied, Stale Data, and Success. Never represent stale location as live.

## 7.2 Design system starter
- Color roles, not hard-coded colors scattered across features: `background`, `surface`, `surfaceElevated`, `textPrimary`, `textSecondary`, `outline`, `primary`, `onPrimary`, `success`, `warning`, `error`, `routePrimary`, `routeAlternative`, `locationSelf`, `locationGroup`, `stale`.
- Typography roles: `display`, `headline`, `title`, `body`, `label`, `caption`; use hierarchy and avoid long copy on the map.
- Spacing scale: 4, 8, 12, 16, 24, 32 dp. Shape roles: small controls, cards/sheets, dialogs, pills.
- Buttons: primary for one dominant action; secondary for alternatives; destructive styling for ending/deleting; disabled state must explain missing prerequisites where practical.
- Map overlays must have a clear backing/scrim when required for contrast and must not obscure the rider, route, or essential controls.
- Components to establish early: PrimaryButton, SecondaryButton, IconButton, StatusChip, ErrorState, EmptyState, LoadingState, PermissionRationale, OfflineBanner, ConfirmationSheet, RiderAvatar/MarkerLegend, SectionHeader.

## 7.3 Screen specification
### A. Map / Ride home
Purpose: orient the rider and make the next safe action obvious.
Layout:
- Full-bleed map as the primary canvas.
- Top safe-area row: current group/ride context and a compact status/freshness indicator.
- Map controls in a predictable vertical cluster (recenter/follow, zoom if provider needs it, layers only if supported).
- Bottom action area adapts to state; do not permanently cover route or rider markers.
- Rider markers show identity and freshness/accuracy where relevant; stale/offline members must be visually distinct.
States:
- Initial/loading map; permission explanation; permission denied; GPS unavailable; locating; centered/live; user panned/free camera; offline map/data; map provider failure; group empty; group member locations loading; stale members; active ride restored.
Actions:
- Grant permission/open settings, retry location, recenter/follow, choose group, open group details, search destination, resume an existing ride.
Rules:
- Opening Map alone never creates a ride.
- Follow modes (FREE/FOLLOW_USER/FOLLOW_RIDE/FOLLOW_SELECTED_RIDER) must be visible/understandable and recoverable.
- Show last-updated/freshness, not a misleading “live” label, when data is stale.

### B. Groups list
Purpose: choose or manage the social context for a ride.
Layout:
- App bar with title and create/join action.
- Group cards show group name, member count, membership/active-ride status, and a clear entry action.
- Empty state explains create/join paths.
States: loading, empty, load error/retry, offline cached list, invitation pending/expired, membership changed, active ride in a group.
Actions: create group, join via supported invite/code/link, open group, accept/decline invitation, leave group with confirmation.
Rules: Groups own membership; never infer membership from cached UI alone when authorization must be revalidated.

### C. Create / Join Group
Purpose: make group membership explicit and recoverable.
Create fields: group name and only the settings supported by the backend contract.
Join: use the existing supported invite/code/link mechanism; do not invent one if the backend does not support it.
States: validation error, network failure, duplicate/invalid invite, expired invite, already member, success.
Actions: submit, cancel, retry. Prevent duplicate submissions and repeated membership mutations.

### D. Group details / members
Purpose: show who belongs to the group and whether they are available for the current ride.
Display: member list, roles if supported, current location freshness/availability, active ride status, invite/manage actions gated by permissions.
States: loading, empty, stale/offline, permission/authorization failure, membership changed during viewing.
Rules: Only show locations the current user is authorized to see. Never present old coordinates as current.

### E. Destination search
Purpose: find a destination without accidentally starting a ride.
Layout: search field, clear/cancel control, suggestion list, explicit loading/empty/error states, keyboard-safe layout and scrolling.
States: idle, typing, searching, results, no results, provider error, offline, location permission unavailable.
Actions: select result, clear, cancel/back.
Rules: Search and selecting a result must not create a ride. Do not cover the search field/results with the keyboard. No fabricated results.

### F. Route preview
Purpose: let the rider inspect route choices before explicitly starting.
Display: origin/destination summary, route line, distance/duration when provided by routing provider, alternatives only when returned by provider, and a clear Start Navigation action.
States: loading route, route ready, no route, provider error, offline/unavailable, route stale/recalculation.
Actions: choose actual alternative, edit destination, cancel preview, explicitly start navigation.
Rules: Route preview is not an active ride. Do not invent route alternatives to fill the UI. Cancel clears the preview/navigation session but leaves any existing ride untouched.

### G. Active navigation
Purpose: provide glanceable guidance and group context while navigating.
Display: map and visible route; next maneuver/distance only if supported by routing data; destination/ETA only when reliable; group context; large Pause/Resume/End controls with appropriate confirmation.
States: starting, navigating, recalculating, paused, GPS lost, network lost, route provider failure, app backgrounded/restored, stale group positions, destination reached.
Actions: pause/resume, recenter, select group rider if supported, end navigation/ride with explicit semantics.
Rules: Never silently end an active ride on back. Navigation state and ride state are related but not identical; define transitions explicitly.

### H. Active ride recovery / Continue Ride
Purpose: restore an interrupted journey.
On app launch/resume, reconcile persisted ride/navigation state and show a clear continue/recover decision if required.
States: no active ride, active ride paused, active ride navigating, inconsistent local/backend state, permission revoked, stale location.
Actions: continue, resume location, cancel navigation only, end ride explicitly.
Rules: Opening the app/map must not duplicate rides or recordings. Restore authoritative state idempotently.

### I. End ride / trip saved
Purpose: safely finish and retain the journey.
Show a confirmation with the consequences, then a completion result with duration/distance only when available and valid.
States: confirmation, ending, network failure, local save pending, saved, partial data.
Rules: End Ride cancels active navigation, ends the active ride, saves/reconciles the trip, and returns to Groups per current agreed flow. Do not claim saved until persistence confirms it; handle retry/recovery.

### J. Trips history
Purpose: find previous rides.
Display: list/cards with date, route endpoints or summary, duration/distance if recorded, sync status.
States: loading, empty, offline local history, load error, pending sync.
Actions: open trip, retry sync, delete only if supported and confirmed.
Rules: local-first recording/history and recovery; privacy defaults apply to sharing.

### K. Trip detail / replay / sharing
Display: route/map when available, trip facts, recording/sync status, sharing controls only where implemented.
Sharing: private by default; expiry/revocation must be visible and enforceable if backend supports them.
States: partial recording, missing map data, offline, sync pending/failure, share expired/revoked.
Rules: Do not leak trip data through public links or logs; no success claim before backend/local persistence is confirmed.

### L. Profile / Settings
Sections: account/identity, appearance, location permissions, privacy/sharing, diagnostics and app information. Only include supported settings.
States: loading, signed out, auth failure, permission revoked.
Actions: sign out with clear impact, open system settings, switch theme, inspect non-sensitive diagnostics.
Rules: Never display tokens/secrets or raw GPS in diagnostic logs.

### M. Sign-in / identity
Purpose: authenticate through the selected existing identity provider.
UI: provider-specific action(s) only after repository/backend audit; explain permission/identity errors in plain language.
States: signed out, authenticating, success, cancelled, provider/network failure, expired session.
Rules: Do not invent providers or create a parallel identity system without approval. Verify Firebase/backend auth rules before reuse.

## 7.4 Mandatory ride/navigation transition rules
A. Back from idle map: no ride/session created.
B. Back after route preview: discard navigation preview/session only; no ride created.
C. Cancel navigation: clear route/session; any existing ride remains untouched.
D. End ride: cancel navigation, end the active ride, persist/reconcile trip, return to Groups.
E. Back during active navigation: never silently end ride; preserve/recover active ride/navigation state according to an explicit UX decision.
F. Close overlay: return to idle map; active ride remains untouched.
Core invariant: opening map/search/route preview/vehicle selection must never create an active ride. Explicit Start Navigation starts/activates exactly once.

## 7.5 Screen-state acceptance checklist
For every screen/flow, define and test:
- First load, loading, success, empty, recoverable error, retry.
- Offline behavior and cached/stale information labeling.
- Permission denied, revoked, and system settings return.
- App background/foreground and process death where relevant.
- Rapid taps/double submission and idempotency.
- Back, cancel, close, and destructive confirmation behavior.
- Small screen, keyboard overlap, font scaling, accessibility semantics.
- Light/dark themes, route/marker contrast, touch target size.
- Authorization changes and group membership changes.
- Analytics/diagnostics without sensitive payloads.

## 7.6 UI implementation rule
Each delivery brick must ship its corresponding UI and behavior together, including relevant states and tests. A mockup alone is not done; backend/domain code without the user-facing state is not done unless the brick explicitly targets a non-UI foundation.
