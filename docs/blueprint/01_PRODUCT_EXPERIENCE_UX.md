# Product Experience & UI/UX Blueprint v2.0

## 1. Experience goals
- The rider always understands: **Where am I? Where am I going? Where are my people? Is anyone in trouble? What should I do next?**
- Map remains the primary journey surface.
- Screens prioritize comprehension and safe interaction over decoration.
- Design and implementation proceed together; no feature is considered complete with only its happy-path backend.
- Avoid complex text entry while moving. Riding-mode interactions should be glanceable and large enough to use safely when stopped.

## 2. Navigation structure (initial)
- **Map / Ride** — primary home.
- **Groups** — create, join, invitations, membership, active ride entry.
- **Trips** — history, details, replay, saved/shared state.
- **Profile / Settings** — account, permissions, privacy, appearance, diagnostics.
- Communication and Safety surfaces are added when their phases are implemented; do not expose dead/inert navigation destinations.

Use a simple top-level navigation model. Active navigation should not be lost merely because the user visits another screen.

## 3. Screen inventory and responsibilities
### A. Map Home / Idle
Purpose: let the rider orient themselves and begin planning.
- Map occupies the majority of the screen.
- Search entry is visible at the top and remains usable with the keyboard open.
- Current-location/recenter control is always reachable.
- Show permission, GPS-disabled, stale-location, and network states unobtrusively but clearly.
- Do not show Pause/Resume/End Ride controls when there is no active ride.
- No active ride or navigation session is created by opening this screen.
- If an active ride exists, show a clear Continue Ride affordance without creating a duplicate ride.

### B. Destination Search
- Search results are anchored to the search field and remain visible above the keyboard or in a keyboard-safe sheet.
- Show loading, no results, provider/network error, and retry states.
- Debounce queries; cancel or ignore stale responses; avoid duplicate concurrent requests for the same query.
- Selecting a result creates/updates route preview only. It does not start a ride.
- Provide a clear way to dismiss results and return to map.

### C. Route Preview
- Show destination, distance, estimated duration when available, route geometry, and route alternatives only when genuinely returned by the routing provider.
- Route line must contrast with map content in light and dark themes.
- Distinguish selected route from alternatives by color, width, and/or pattern; do not rely on color alone.
- Vehicle/route preference selection must not start a ride.
- Primary CTA is **Start Navigation** (or the approved explicit ride-start CTA), with a clear statement of what will happen.
- Cancel/back discards preview state without creating a ride.

### D. Active Navigation
- Map remains visible and usable.
- Compact HUD shows next maneuver, distance to maneuver, destination/ETA, and route progress where supported.
- Controls: pause/resume navigation, recenter/follow, communication shortcuts when available, and End Ride.
- Controls appear only in the appropriate active state.
- Backing out of an overlay must not silently end the ride.
- End Ride requires deliberate action and appropriate confirmation; ends navigation and ride once, finalizes trip recording, and returns to a predictable state.
- Recover active navigation/ride after app backgrounding or screen navigation using authoritative persisted state.

### E. Group Details
- Clearly show members, invitation/join state, and whether a ride is active.
- If a ride is active, show **Continue Ride**, not Start Ride.
- Opening group/map/details must not create an active ride.
- Invitation code/token semantics, expiry, reuse, revocation, and rotation must be explicit in the product and backend rules.

### F. Trips History
- Clear list of completed trips, date, duration, distance, and state.
- Loading, empty, error, and offline/local-data states are distinct.
- Opening a trip displays a historical path and metrics without mutating the active ride or navigation state.

### G. Trip Detail / Share
- Private by default.
- Distinguish completed-trip sharing from planned-route sharing.
- Show audience, permissions, expiry, and revoke state.
- Never claim revocation removes copies already downloaded or captured by recipients.

### H. Permission and location education
- Before system location prompt, explain the value in plain language.
- Explain foreground vs background access only when the feature needs it, and request the least privilege needed at that moment.
- If denied, continue where possible and state what is unavailable.
- If permanently denied, offer a Settings route without repeatedly prompting.
- If device location services are off, explain why they are needed and provide a path to enable them.
- Prefer current location; use last-known location when appropriate and label it as stale/last known. If neither exists, keep map usable at a safe default region and provide a clear notice.

## 4. Design system baseline
Create semantic design tokens before feature UI:
- Colors: background, surface, elevated surface, primary, on-primary, text-primary, text-secondary, border, success, warning, error, info, live, stale, unavailable, route-selected, route-alternative.
- Typography: display, screen title, section title, body, supporting, label, button, navigation-maneuver.
- Spacing scale: 4/8/12/16/24/32 dp (extend only with a documented reason).
- Shape scale: small/medium/large/circular.
- Touch target: aim for at least 48dp on Android; critical riding actions should be larger and separated to avoid accidental taps.
- Elevation and overlays: preserve map readability; avoid dimming the entire map unless there is a clear modal reason.
- Iconography: use a consistent family and accessible labels.
- Motion: purposeful, short, interruptible; do not animate camera unexpectedly.
- Layout: handle keyboard, system bars, display cutouts, font scaling, and screen sizes.
- Color must not be the only signal for live/stale/error or route selection.

## 5. Light/dark theme
- Follow system appearance by default; allow an explicit user override later if product scope requires it.
- Use the same screen structure in both modes; change semantic tokens, map style, and contrast—not separate screen implementations.
- Test route line, rider markers, labels, buttons, sheets, keyboard, system bars, and map provider styling in both modes.
- If a provider has no suitable dark style, document fallback behavior rather than silently claiming full dark-mode support.

## 6. UI state contract
Each screen should render from explicit state, not infer domain state from visibility or navigation stack:
- Initial/loading
- Content/ready
- Empty
- Recoverable error
- Permission denied/restricted
- Location service disabled
- Offline/degraded
- Stale data
- Submitting/in progress
- Success/confirmed
- Cancelled
- Restoring previous session

## 7. Interaction contracts
- Opening map/search/route preview/vehicle selection never creates an active ride.
- Start action is idempotent and creates/activates the ride exactly once.
- Back and cancel have different documented semantics.
- Active ride state is restored from the riding domain, not a local screen flag.
- Recenter changes camera mode but does not restart location tracking.
- Manual camera gestures cancel automatic follow until recenter/follow is requested again.
- Loading indicators must correspond to real work; errors provide a recovery action.
- Never display inert controls or controls that imply a capability that is not implemented.

## 8. Accessibility and riding safety
- Strong contrast in daylight and night conditions.
- Large, well-separated critical controls.
- Support screen readers and meaningful content descriptions.
- Avoid requiring typing while moving; recommend interaction while stopped for complex tasks.
- Keep map overlays compact and prevent them from obscuring hazards or route geometry.
- No safety-critical action should rely on a color-only indicator.
