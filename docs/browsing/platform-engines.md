# Platform engines

Candy keeps browser behavior and shared production Compose UI in Kotlin while treating browser engines,
native images, resources and effects as platform adapters.

```mermaid
flowchart TD
    K[shared Kotlin contracts] --> C[shared production Compose UI]
    C --> A[Android state, resources and effects adapter]
    C --> I[iOS state, images and effects adapter]
    A --> E{User-selected engine}
    E --> G[GeckoView sessions]
    E --> V[Android System WebView sessions]
    G --> X[Signed Firefox WebExtensions]
    V --> U[Validated Toppings and Candy privacy rules]
    I --> W[WKWebView sessions]
    W --> T[Validated WKUserScript Toppings]
```

## Implemented boundary

| Concern | Shared Kotlin | Android | iOS |
| --- | --- | --- | --- |
| Address resolution | `CandySharedFacade` and `BrowserUrlRules` | Existing Android URI policy remains authoritative at its engine edges | Consumed by `BrowserViewModel`, library and site preference adapters |
| Browser chrome behavior | Tabs, session commands/events, menu and gesture decisions; production main menu, Hero pager, Grid/List overview, overview bottom chrome, address-load rainbow and morph math | Calls the shared production composables with Android resources, images, haptics and blur effects | Calls the same composables from `CandyBrowserApp` with WebKit state and UIKit preview adapters |
| Settings core | Destination/router/home, common controls, Search provider catalog and URL routing, Appearance model/capability form, Tabs overview/dismiss controls, Browser translation-provider control and Toppings management | Supplies localized resources, chrome colors and persisted state; full Appearance form remains available | Persists Search/SearXNG, System/Light/Dark, UI motion, global page size, overview/dismiss and translation choices. Apple capabilities omit unsupported Appearance controls; `pageZoom` scales all page content. Toppings CRUD uses the validated runtime; unavailable backend settings stay disabled. |
| Web engine | No engine type crosses the boundary | `BrowserController` owns an engine port per tab; Settings selects GeckoView or Android System WebView for the next process | `BrowserViewModel` restores shared tab records and attaches the selected WebKit session on demand; one stable native viewport container avoids interop remounts on snapshot updates, and shared loading state includes content-rule readiness waits |
| Customization | `Topping` metadata, frame-scope policy and injection plans | GeckoView supplies Firefox WebExtensions plus scoped Toppings; System WebView supplies scoped Toppings and Candy privacy rules | Scoped `WKUserScript` in a named content world |
| Visual language | Shared production overview, Reader, library, Settings and semantic menu actions | Existing Candy Material theme, metrics, effects and resource resolution | Native Liquid Glass address/optional floating-menu chrome projects shared state; the default bottom sheet and menu-style editor reuse Android production Compose content. Shared screens use Apple colors, symbols, toggles, glass and segmented controls through presentation seams |

The executable iOS target started as a vertical slice. Menu and tab-overview parity now comes from moving
the existing Android production composables into `commonMain`, not rebuilding them for Apple. Android and
iOS compile and call the same main menu, Hero pager, Compact Grid/List and overview bottom chrome. Android,
WebKit, UIKit and resource types never enter `commonMain`; small adapters provide images, strings, effects
and engine actions. The exact acceptance surface and evidence are defined in
[`platform-feature-parity.md`](platform-feature-parity.md).

| iOS feature | Current common ownership | Native edge / remaining boundary |
| --- | --- | --- |
| Regular tab restore and pins | `BrowserSessionPersistenceRules` validates version, bounds, local ownership, pin state and safe selection | Protected atomic JSON stores regular URLs/titles; native back/forward history and previews are not restored; inactive restored tabs attach lazily |
| Private tabs | Shared creation and persistence exclusion | Native plus-button context menu; non-persistent WebKit data store; previews and desktop overrides stay in memory |
| Favorites and History | `BrowserLibraryController`, shared retention/mutation/filter rules, `BrowserLibraryScreen` and the shared `LibrarySearchBar` state/renderer contract | Atomic native record storage; Android compiles its Material search renderer in the app module; History currently shows the active profile; Android folder/import/reorder and Recall features remain richer |
| Reader offline library | `ReaderLibraryController`, `ReaderLibraryCodec`, extraction validation, budget eviction and original profile provenance; Android uses the same codec | Protected atomic text I/O; matching saved articles recover failed extraction and the shared library remains accessible |
| Reader speech | `ReaderSpeechRules` and common speech bridge | `AVSpeechSynthesizer` executes speech and reports ranges; private speech does not save Reader state |
| Desktop mode | Shared bounded host preference mutations; WebKit exact-host policy | `WKWebpagePreferences.preferredContentMode` applied per navigation; private overrides are tab-local; Android retains its public-suffix domain policy |
| Website permissions / uploads | Browser-private state stays outside Candy persistence; WebKit owns the platform permission decisions | Info.plist supplies camera/microphone/foreground-location purposes; default media prompting and Safari-style file/photo selection remain enabled without auto-grant delegates |
| Page JavaScript prompts | `BrowserWebPromptRules` sanitizer and typed contracts | Apple alert/confirm/text presenters; navigation, dismissal and session close cancel pending completions |
| Downloads | Android's filename sanitization, MIME extension and truncation rules are physically shared in `DownloadFileNameRules` | WebKit streams downloads to protected temporary storage, then Files exports a user-chosen copy; four transfers / 1 GiB per file, owner-bound cancellation, no private queue/history record |
| Snooze | Android production model/mutation/undo/due rules, calendar/DST policy, preset dialog and management list/card; active+snoozed persistence projection | Native custom date/time picker, foreground/launch/resume due orchestration and up to 60 OS-authorized reminders. Authorization denial leaves due restoration working; protected titles are excluded, stale reminders are removed and cold-launch notification taps wait for browser binding |
| Profile/tab management | Shared close-all-unpinned, move-to-profile and safe profile deletion, including pending Snooze ownership | Moving tabs retires their old engines. Isolated-store deletion waits for fallback viewport attachment; failures retain metadata. Source History/site preferences are removed, shared default-store data is retained, and profile reorder remains open |
| Profiles, previews and Trails | Shared profiles, overview geometry/motion, action menu and Trail reconciliation | Native favicon artwork and durable Trail state remain open |
| Address pill compaction and manual parking | Android production scroll decisions, dock placement, resistance, breakaway, snap and offset geometry are physically shared | WebKit scroll observation and SwiftUI gestures/rendering; global edge/height persistence contains no page data. Automatic control-occlusion parking remains Android-only. |

| Remaining iOS feature gap | Required work |
| --- | --- |
| Site Capsules | Shared model/navigation/editor extraction plus native persistence and platform launch integration |
| Snooze background limits | Up to 60 upcoming Apple reminders; foreground/launch tab restoration exists, while iOS undo and background execution remain open |
| Download queue | Foreground WebKit-to-Files export exists; persistent history/queue, background transfer and resume remain open |
| Advanced permissions and authentication | Basic WebKit permission prompts and file selection are available; Candy permission history/radar, custom per-origin controls and HTTP authentication presentation remain open |
| Per-site settings | Cookie banner removal controls, per-site zoom, safe area, popup policy and domain mute backends; desktop mode and global page size are connected |
| Advanced Settings and chrome | Unsupported destination bodies, automatic control-occlusion parking, manual tab/profile reorder and profile protection/wallpapers. Apple Appearance persists theme/UI motion/page size; website animation suppression, forced dark websites and custom palettes/effects remain Android-only. |
| Library and Trails | Android favorite folders/import/reorder, Recall/history tools and durable Candy Trail state |
| Platform-only capabilities | Firefox WebExtensions stay Gecko-only; Android widgets, Cast/PiP and other system integrations need separate Apple capability decisions |


## Android engine selection

- Existing and new installs default to GeckoView. The Browser settings page can switch the whole
  Android app to System WebView; Candy checkpoints tab URLs, commits the choice and restarts into a
  fresh process so the inactive runtime does not remain in RAM.
- Gecko's address bar accepts `about:` destinations and enables `about:config` through the public
  GeckoView runtime setting. These are engine pages, not Candy settings or Firefox desktop UI.
  Gecko decides which page names exist in the bundled runtime. System WebView searches typed
  `about:` input and restores saved Gecko internal tabs as blank tabs after switching engines.
- The separately installed `systemwebview` distribution fixes the engine to Android System WebView,
  removes the engine selector and ships no GeckoView runtime, Gecko native libraries, Privacy host,
  or bundled Firefox extensions. It uses package `dev.sk2andy.materialbrowser.systemwebview` and a
  dedicated GitHub release/update asset. Standalone Glean also ships a library named `libxul.so`;
  the APK check distinguishes it from Gecko's library using Gecko's `XRE_InitChildProcess` export.
- Tabs, bookmarks, history, profiles and Candy settings remain shared. Cookies, logins, native
  back-forward lists and engine-owned session state intentionally stay separate.
- `AndroidBrowserEngineFactory` is the process-level seam. Concrete implementations live under
  `browser/gecko` and `browser/systemwebview`; a process creates sessions from exactly one factory.
- System WebView keeps Toppings, Candy filtering/cookie defaults, autoplay blocking, safe-area
  handling, navigation, downloads, uploads, prompts, profile isolation where AndroidX WebKit
  supports it, previews, Reader extraction, find, printing, media/fullscreen reporting and
  engine-local back-forward state. Firefox WebExtensions and their uBO filtering exist only in
  GeckoView mode.
- System WebView enables Payment Request when the installed provider exposes it, declares Android
  payment-app discovery intents, and appends Google's required token to its reduced user agent.
  Google Pay additionally depends on a recent WebView/Play Services and Google's app integration
  approval; enabling the API alone does not guarantee a live checkout. GeckoView does not expose
  AndroidX WebKit's Payment Request setting or native Google Pay handoff.
- System WebView adopts user-triggered native popup windows into the existing controller tab flow.
  The exact configured child retains `window.opener`, POST data and referrer; page-requested close
  removes only the currently adopted native session. Google SDK detection offers the existing
  site-scoped login compatibility consent for cookies and the embedded-browser user-agent markers.
- System WebView uses profile-scoped cookie managers for page loads, downloads and data deletion.
  Private tabs disable credential/autofill integration. Each Candy profile receives a fresh
  AndroidX WebKit profile for each private session. Closing the last private tab of that Candy
  profile retires the native profile immediately, even when another profile remains private.
  If WebKit retains a loaded profile, Candy requests scoped browsing-data deletion (or cookie
  and WebStorage removal on older providers) and retries profile deletion at startup.
- Both Android engines prevent video autoplay by default. Turning that policy off is an explicit
  user choice because autoplay can increase page CPU/GPU work and battery use.
- System WebView's autoplay observer acts only while a video actually has `autoplay` enabled.
  Clearing that attribute must preserve manually started playback; DOM insertion without autoplay
  must not introduce a Candy-owned pause. Trusted playback grants remain video-scoped and temporary.
  `scripts/video_autoplay_blocker.test.mjs` covers mutation handling; decoded playback, held 2× speed
  and comment-overlay input are exercised by `SystemWebViewVideoPlaybackInstrumentedTest`.
- WKWebView remains the fixed iOS adapter, making the product's three adapters GeckoView, Android
  System WebView and WKWebView while only Android presents an engine selector.

### HTTPS Only

| Contract | Owner / behavior |
| --- | --- |
| Modes | `HttpsOnlyMode`: All tabs (default), Private tabs only, Off; stable preference IDs `all_tabs`, `private_only`, `off` |
| Settings | Protection & Data, before encrypted DNS; selectable with GeckoView and disabled with an engine explanation under System WebView |
| Persistence | `BrowserSessionStore` saves the global mode; missing or unknown values fall back to All tabs. Candy app data archives include the preference automatically. |
| Runtime | Controller updates the Gecko runtime immediately; the runtime also reads the saved mode before the first navigation. |
| Scope | Private tabs only protects private sessions; All tabs protects regular and private sessions. Off allows HTTP. |
| Warning | Only Gecko's `ERROR_HTTPS_ONLY` returns the local `GeckoHttpsOnlyErrorPage` document, using translated resources and light/dark colors. Back, HTTPS retry and the explicit HTTP action under More options use the native failed navigation. The normal address bar stays in place; generic error feedback stays hidden for this failure kind. The observable tab retains the attempted HTTP URL. Regular warning snapshots add a validated Candy retry target beside Gecko's opaque state; restore keeps native history, then reapplies the protected upgrade with the current mode. Private warning state is never persisted. |
| Actions | Error-document navigations bypass Gecko's load-request delegate. The existing prompt delegate consumes reserved local Back/retry messages without displaying a dialog and checks the current failure/navigation generation. Back reads committed native history and skips Candy's internal bootstrap entries. Retry and browser reload (including appearance changes) replace the failed entry and bypass cache; if the mode changes while the warning is open, retry still requests HTTPS. |
| Privacy | The HTTP action calls Gecko's `document.reloadWithHttpsOnlyException()`; Gecko owns the origin-scoped session permission and separates regular/private contexts. Candy stores only the global mode, never private navigation or exceptions. Certificate failures never offer this action. |
| Native exclusions | Gecko exempts trustworthy loopback destinations (including `.localhost`) and applies its own local-network/onion policy. Candy preserves that engine policy. |
| Tests | `HttpsOnlyModeTest`, `GeckoHttpsOnlyErrorPageTest`, `GeckoBootstrapRecoveryRulesTest`, `GeckoNavigationFailureRulesTest`, `PageErrorFeedbackRulesTest`, `GeckoBrowserEngineAdapterTest`; native runtime/navigation/settings and store persistence in `GeckoHttpsOnlyRuntimeSettingsInstrumentedTest`, `GeckoHttpsOnlyNavigationInstrumentedTest`, `HttpsOnlySettingsInstrumentedTest`, `BrowserSessionStoreInstrumentedTest#httpsOnlyDefaultsToAllTabsAndPersistsEveryModeAcrossStoreInstances` |

### Anti-fingerprinting

- Anti-fingerprinting is always active for regular and private Android browsing. It has no profile
  store and does not persist a private-mode or per-site identifier.
- GeckoView uses Gecko's native fingerprinting protection in both regular and private sessions. The
  process-wide setting is applied while the runtime is created, before its first session navigates.
- System WebView reduces its HTTP and JavaScript user agent to Android's common reduced form, hiding
  the device model, exact Android release and Chrome build. At document start in every frame, a
  process-memory-only session seed and the page host partition bounded deterministic canvas readback
  noise; the same script buckets screen dimensions, standardizes color depth, CPU/memory/touch values
  and WebGL vendor strings, and removes model, architecture and OS-version values from high-entropy
  User Agent Client Hints exposed to JavaScript.
- System WebView has no public native equivalent to Gecko fingerprinting protection. Its defenses are
  best effort: font, audio, oversized-canvas and provider-internal surfaces remain engine-owned, and
  an old provider without document-start injection receives only user-agent reduction. Candy does
  not disable page JavaScript for this compatibility fallback.

### Animation suppression

On iOS, the Appearance animation switch controls Candy UI motion and combines with system Reduce
Motion. The document policies below are implemented by the Android engine adapters; iOS does not
yet inject website animation suppression.

- Appearance settings expose one default-on animation switch. Turning it off republishes a
  browser-wide, monotonic engine policy and reloads every open HTTP(S) tab, Link Peek, and external
  preview only after the engine confirms that the new document-start policy is ready.
- GeckoView registers user-origin CSS at `document_start` for every frame, including eligible
  inherited-origin descendants. System WebView installs the equivalent main-world script at
  document start and falls back to `onPageCommitVisible` on old providers. Both suppress CSS
  animations, transitions, view transitions, and smooth scrolling, and finish or cancel current Web
  Animations. Re-enabling unregisters the Gecko policy and reloads current documents so no injected
  user CSS survives.
- Candy UI motion and native content-inset transitions use the same setting. Candy deliberately does
  not disable `requestAnimationFrame`, timers, video, animated images, or canvas drawing because
  those primitives also drive required page behavior; sites implementing motion exclusively through
  those paths remain engine-owned.

### Privacy signals

- Protection settings expose independent **Do Not Track** and **Global Privacy Control** switches.
  Both default on and apply to regular and private browsing; private tabs do not create or persist a
  separate value. Changing either switch republishes the authenticated engine policy and reloads
  open HTTP(S) tabs so the next main document observes one coherent request/document policy.
- GeckoView's Candy Privacy host replaces any existing signal headers on every HTTP(S) request:
  enabled DNT sends `DNT: 1`, while enabled GPC sends `Sec-GPC: 1`. Before acknowledging the first
  authenticated policy, its persistent background registers literal, non-callable Navigator data
  descriptors at `document_start` for every frame. A browser-wide monotonic settings revision keeps
  concurrent tab policies from reinstalling stale values; existing documents still receive the live
  policy update before Candy reloads them.
- The Gecko registration requests both inherited `about:blank` matching and origin-fallback matching
  for eligible `about:`, `data:` and `blob:` descendants. If the running Firefox API rejects
  `matchOriginAsFallback`, Candy explicitly retries without that option. In that compatibility mode,
  opaque-origin descendants are not guaranteed the signals; Firefox also injects into an initially
  empty `about:blank` frame no earlier than `document_end`, despite a `document_start` request.
- Android System WebView exposes no supported hook for rewriting arbitrary subresource request
  headers. Candy supplies both headers on app-initiated main-frame loads and installs the matching
  Navigator values at document start in every frame. A live signal change performs one explicit
  same-URL header refresh; subsequent manual reloads and same-URL retries retain the current header
  set while using native reload semantics. Redirects, back/forward entries and engine-created
  subresources remain provider-owned; this is an explicit System WebView limitation. On an old
  provider without document-start injection, the JavaScript fallback runs only in the top frame at
  `onPageCommitVisible`, after page scripts may already have observed the provider's native values.
- DNT is advisory and sites may ignore it. GPC is a separate opt-out signal intended for legal
  sale/share requests; Candy does not claim that either signal alone blocks tracking.

### Encrypted DNS

- Protection settings expose process-wide DNS-over-HTTPS choices for GeckoView: Android system DNS,
  Cloudflare, Google, Quad9, or a validated custom HTTPS endpoint such as a profile-specific NextDNS
  URL. The selected policy applies equally to regular and private tabs; private navigation never
  persists separate resolver state.
- Every configured HTTPS resolver uses GeckoView's strict `TRR_MODE_ONLY`. Page name lookups do not
  silently fall back to native DNS when the resolver fails. Resolver-host bootstrap and Android
  network services remain platform-owned and can still use system DNS. Choosing **System default**
  explicitly selects `TRR_MODE_DISABLED` and restores native DNS resolution.
- Persisted resolver policy is sanitized and installed while Candy creates its single Gecko runtime,
  before the first session can navigate. A malformed persisted custom endpoint is reset to **System
  default**. Live changes update the runtime for later resolutions without reloading open pages;
  existing connections are not terminated.
- Android System WebView exposes no supported per-WebView DNS configuration API. Candy therefore
  keeps the encrypted-DNS control visible but disabled in that engine and explains that System
  WebView continues to use Android system DNS.

### WebRTC protection

The protection settings expose one process-wide WebRTC choice for regular and private browsing,
including normal tabs, Link Peek and external-link previews. The stored default is **Protect IP
addresses**; unknown stored values fail back to that protected mode.

| Choice | GeckoView | Android System WebView |
| --- | --- | --- |
| Expose IP address | Clears Candy's WebRTC overrides | Does not install a blocker |
| Hide local network IP | Uses only the default public interface (`default_public_interface_only`) | Blocks `RTCPeerConnection`, because WebView has no public ICE-routing policy |
| Disable non-proxied UDP | Selects `disable_non_proxied_udp`: TCP uses the public-facing interface; UDP requires support from a configured proxy | Blocks `RTCPeerConnection`, because WebView has no public ICE-routing policy |
| Protect IP addresses | Allows WebRTC only through a compatible proxy (`proxy_only`) | Blocks `RTCPeerConnection`, because WebView has no public proxy-only ICE policy |
| Disable WebRTC | Disables peer connections through Gecko's global privacy setting | Blocks `RTCPeerConnection` |

Gecko applies and verifies its global WebExtension browser settings before the Privacy host releases
the first page navigation. The explicit IP-routing choices map to Mozilla's
[`privacy.network.webRTCIPHandlingPolicy`](https://developer.mozilla.org/en-US/docs/Mozilla/Add-ons/WebExtensions/API/privacy/network)
values. Policy transitions use fail-closed ordering: the requested IP policy is established before
peer connections are re-enabled, and peer connections are disabled before an obsolete IP override
is cleared. A setting controlled by another extension fails the Privacy host instead of claiming
protection.

System WebView installs the blocker in the page JavaScript world at document start for every frame,
before a page script can capture the constructor. Changing the mode installs or removes the handler
and reloads every factory-owned session. If an outdated WebView provider lacks document-start
injection, Candy disables page JavaScript while a protected mode is active rather than allowing an
unprotected connection. Adopted popup sessions install the same policy before native transport
binding; standalone download-capture WebViews keep JavaScript explicitly disabled.
Camera and microphone permissions remain separate and continue through Candy's permission policy.

## Gecko crash helper startup

The previously tested GeckoView `157.0.20260924084938` AAR always starts the crash-helper service.
`crashHandler(null)` and `MOZ_CRASHREPORTER_DISABLE` do not disable it. The native Android
`CrashReporter::OOPInit` deliberately bypasses the reporting-enabled check and always connects
to the helper. Skipping Java startup and returning invalid pipe descriptors crashes in native
IPC initialization; the compile-time no-reporter path is only safe with a matching native build.
Candy therefore adds no ineffective or unsafe setting to this SDK.

A cold-process experiment on a dedicated API 37 emulator confirmed the boundary: the pinned
Java-only gate with `{-1, -1}` crashed within about three seconds; unchanged helper startup
loaded regular/private documents and counted one helper process. The experimental gate was
removed. Supporting an optional helper requires a coordinated, tested native Gecko build.
See [the exact native startup](https://github.com/mozilla-firefox/firefox/blob/fdd757a2e09c9471cddf383e64e631e4ce178499/toolkit/crashreporter/nsExceptionHandler.cpp)
and [native Android IPC connector](https://github.com/mozilla-firefox/firefox/blob/fdd757a2e09c9471cddf383e64e631e4ce178499/toolkit/crashreporter/crash_helper_common/src/ipc_connector/unix.rs).

## Gecko cold start on Android

Use a dedicated emulator with an installed Candy debug build and Gecko selected. The T1/R1
regression check keeps the page alive for 120 seconds after its first JavaScript callback.

```sh
python3 scripts/check_gecko_cold_start.py "$ANDROID_SERIAL" --settle 120
```

The check force-stops Candy, opens a local HTTP page via Android VIEW and waits for two JavaScript
callbacks from Gecko. It verifies a stable app PID and checks Android crash and ANR events.
App data stays intact. For a build with a different application ID, pass `--package`.
Omit `--settle` for a five-second smoke check.

## Android Gecko and extension invariants

- `GeckoRuntimeOwner` creates exactly one `GeckoRuntime` for the app process. Sessions are cheap,
  independently closeable adapters around it.
- Release startup loads the generated history-cache preferences through Gecko's SnakeYAML 2.2
  parser. `proguard-rules.pro` preserves the class names of `TypeDescription` and
  `introspector.PropertySubstitute`: their logger initializers call `Class.getPackage().getName()`,
  which fails on Android when R8 moves them into the unnamed package. Their code remains eligible
  for shrinking and optimization; Gecko's existing consumer rules preserve the reflected config fields.
- Final Gecko session close clears Candy's public session delegates and session-local extension
  message delegates. Native Gecko objects may outlive close, so they must not retain the Candy
  session wrapper or its destroyed controller. Warm view release/rebinding keeps delegates intact.
- Removing an extension clears its action and tab delegates on every bound Gecko session before its inventory entry is forgotten. Later session cleanup must not depend on an already-removed extension ID.
- Deferred WebRTC policy readiness keeps only weak references to the original adapter snapshot. Live tabs stay owned by the factory; a missing ACK must not retain closed adapters/controllers. The native policy still must acknowledge before any reload.
- Candy reports every selected-tab transition through GeckoView's active-tab API. This keeps
  Firefox extension `tabs`, `webNavigation`, CSS injection and script injection scoped to the
  same tab that Candy's shared chrome presents.
- GeckoView `ScrollDelegate` events feed the pure,
  tab-scoped address-pill rule through a latest-value dispatcher. Its optimized mode starts at 30
  browser-chrome updates per second and steps down to 15 after sustained slow UI frames;
  fixed 120, 60, 30 and 15 Hz caps remain available in developer options. Only the selected
  tab's current renderer may update chrome;
  document-generation tags discard a callback queued before navigation, document top expands
  immediately, direction changes reset travel, and each tab retains its own
  compact state while background, replaced and closed sessions are ignored.
  API 34+ regression fixtures verify a real GeckoSession and the production controller-listener
  seam, including page scroll, Link Peek and tab/session replacement guards.
- Android keeps Candy's window, Gecko surface, and System WebView at the full edge-to-edge frame.
  Both engines use the [shared Candy Edge prototype](runtime-and-navigation.md#current-candy-edge-prototype)
  from `candy_privacy/content_safe_area_prototype.js` and `content_safe_area_reddit.js`.
  `GeckoViewInsetRules` enables native CSS safe-area delivery for both engine hosts. Gecko's
  content bridge and System WebView's synchronous `SystemWebViewSafeAreaScript` supply the same
  bounded CSS policy, developer settings and navigation/revision-validated reports. Neither normal
  engine installs the legacy `WebContentTopInsetScript` repair loop.
  The System WebView bridge bounds its policy CSS inset by the current layout/policy inset and
  clears it when a native top margin owns the edge. `SystemWebViewHost` clamps every Android
  `dispatchApplyWindowInsets` and `onApplyWindowInsets` delivery before provider code, preserving
  the native-margin, fullscreen and Compose safe-drawing exclusions across framework traversals.
  Body flow, fixed/sticky anchors, cover-page checks, Reddit component rules, semantic native
  top-header fallback and status-bar backdrops follow the shared prototype table. Ordinary scroll
  cancels broad discovery and does not start a new DOM scan; quiet checks use bounded cached
  fixed-header candidates.
  On cover pages, existing native `env(safe-area-inset-top)` protection remains authoritative;
  unsafe visible top content receives the missing CSS protection. `SystemWebViewSafeAreaRules`
  allows native CSS safe-area delivery only for a known WebView milestone of at least 144.
  Older or unrecognized providers receive zero renderer safe-area insets from the first dispatch;
  Candy's shared CSS still receives the actual layout/policy top inset. Legacy CSS protects only
  the top edge, so `SystemWebViewSafeAreaRules.withNativeCutoutMargins` reserves actual side/bottom
  cutout edges in native margins without reserving the navigation-bar bottom generally. Fullscreen
  and Compose safe-drawing hosts keep their existing ownership without extra margins. This avoids
  the WebView 133 stale-`env()` case when Force safe area removes a previously delivered cutout. Modern native
  delivery remains clamped to the current layout; no synthetic zero cutout is introduced.
  Android documents full `systemBars()` and `displayCutout()` delivery from WebView M144 in its
  [window-insets guide](https://developer.android.com/develop/ui/views/layout/webapps/understand-window-insets).
  Native header fallback and status-bar backdrop remain navigation-scoped and memory-only; backdrop
  paints only Candy's status-bar sibling. The shared **Edge-to-edge** developer controls tune CSS
  correction and mutation checks on both engines. Explicit native **Force safe area** and fullscreen
  exclusions remain available.
  Candy always keeps GeckoView's default `SurfaceView` backend so page frames go directly to
  Android's compositor. On Android 17 and newer, Frosted address chrome maps its measured rounded
  bounds to a native `SurfaceView` blur region. Android 13, 14, 15 and 16 keep the same translucent
  glass overlay without website blur. System WebView remains in the ordinary View hierarchy and
  therefore retains live Frosted blur on every supported version from Android 13 onward.
- The optional draggable scrollbar reads bounded document metrics from Candy's authenticated,
  top-frame Gecko content bridge; GeckoView's Android view scrollbar metrics describe only the
  compositor host and are not a document-height API. The same overlay writes absolute offsets through
  the selected engine-session port on Gecko and System WebView. Gecko converts the device-pixel
  target to CSS pixels using the same top-frame document metrics, so higher device density does
  not multiply the requested scroll. A touch on the visible grip keeps it active before drag slop;
  the fully faded grip does not intercept gestures on the page. Progress remains accessible.
  The scrollbar never replaces Gecko's existing pill-collapse
  `ScrollDelegate` ownership.
- The status-bar treatment is a small static native sibling above the Gecko content container. It is
  limited to the status-bar height plus an 8dp fade tail and never uses a live blur. Clear chrome does
  not create a full-screen `BlurTarget`. Gecko Frosted chrome also never wraps the page in one;
  System WebView uses that explicit backdrop source for browser chrome.
- Android builds launch the normal `MainActivity`, `BrowserScreen`, address bar,
  gestures, menus and tab overview. `BrowserController` binds a `GeckoSession` renderer to each tab.
  Gecko content-process crashes and Android low-memory kills are both terminal session events. Candy
  removes the unusable session and its view, then lets the selected tab recreate its renderer from
  the latest eligible native session state or persisted URL instead of leaving a white loading surface.
  Renderer ownership is recorded before attaching its Android view because `addView` may synchronously
  re-enter Compose. Attach, release and host-transfer transitions are serialized: same-host re-entry
  reuses the recorded view, while a competing host retries on the next UI turn instead of asking one
  `GeckoSession` to create a second bound `GeckoView`. A renderer owned by the fullscreen/PiP
  presentation survives normal-host disposal and is never duplicated into a concurrently composed
  host.
  The view-host revision and controller session map are engine-neutral. Android WebView construction,
  clients, script bridges and profile effects stay inside the System WebView adapter.
- Gecko tab cards use `GeckoView.capturePixels()` and feed the bounded bitmap through Candy's
  existing preview quality, navigation-generation, private-tab and persistence gates. The same
  preview map continues to back hero, grid and list cards; private snapshots are never stored.
- Gecko link and image long-presses enter Candy through `ContentDelegate.onContextMenu`, then cross
  the session adapter as a normalized engine-neutral content target. The controller accepts only
  the selected current session at the unchanged navigation generation while the Activity is started
  and resumed. Navigation and touch-cancellation generations are captured before posting the
  callback; delivery rejects callbacks invalidated by a Back gesture. Predictive Back start,
  window-focus loss, session deactivation and renderer detachment terminate an active Gecko touch
  stream with exactly one `ACTION_CANCEL`. Native cancellation also marks the stream before Gecko
  receives it, rejecting delayed context menus until a fresh touch begins. Every DOWN is observed
  independently of Gecko's handled result; Android can rewrite CANCEL's downTime, so cancellation
  uses the current view's observed stream rather than the rewritten event timestamp. This prevents a held
  OS Back gesture from opening Link Peek and Android's Home gesture from leaving Gecko's long-press
  timer alive in the background. Delegated system Back keeps its native animation. Normal taps, selection, context menus
  and scroll streams remain owned by Gecko. Link Peek, Reader, find and printing all use that Gecko
  session instead of a second renderer.
- Reader Studio extraction crosses the selected Gecko session through Candy's internal, session-bound
  WebExtension content-script bridge. Returned JSON still passes the shared Reader extraction bounds
  and stale tab, URL and session guards before reaching UI state.
- Back/forward capabilities remain authoritative for ordinary native history, whose cached snapshot
  may still contain only `about:blank` during cold navigation. Candy overrides native history indices
  only when internal privacy-bootstrap entries must be skipped; an ordinary stale snapshot must not
  turn a committed Back/Forward command into a no-op.
- GeckoView does not expose successful main-frame HTTP response codes through its session navigation
  delegate. Candy's authenticated internal Privacy WebExtension therefore forwards bounded
  `webRequest.onHeadersReceived` status messages for the bound main frame. Each response retains the
  request-time policy revision and navigation generation; the native host accepts only the current values
  and exact normalized page URL. HTTP 404 remains a committed navigation and
  drives the native Candy not-found surface; subresource responses never cross this path.
- External `ACTION_VIEW` previews use a transient Gecko session outside the normal tab/session maps.
  A session-id and generation guard rejects late navigation, find and lifecycle callbacks; the
  selected local profile supplies the Gecko context, and promotion reloads only the final normalized
  HTTP(S) URL into a regular tab. Preview history, desktop mode and find-in-page stay on that session,
  while external-app handoffs require the same bounded navigation grant as normal browsing.
- Gecko media uses GeckoView's native autoplay-permission and media-session delegates. The global
  autoplay blocker defaults on unless the user stored another choice, and is pushed to all live and
  new sessions; fullscreen-video state and commands stay
  bound to the exact selected session. Domain mute is applied to the current and every future native
  Gecko `MediaSession`; tab activity is not abused as an audio control. Existing audible and inaudible site permissions are updated
  through `StorageController` in their exact URI/context/private scope, read back, and only then
  reloaded. Private sessions never publish Android PiP or system media. Mozilla fixed the synchronous
  audible `play()` permission race in Gecko 154; the existing immediate-playback regression is enabled
  and passes on the pinned GeckoView 157. Keep the native permission contract.
- Gecko downloads, uploads, site permissions, HTTP authentication and web prompts cross focused,
  engine-neutral request models before reaching Candy UI or Android presenters. Every asynchronous
  result remains bound to its tab, Gecko session and navigation generation; selection, navigation,
  lifecycle exit or session replacement denies the pending request. File results accept only bounded
  readable `content://` URIs. Private permission decisions remain memory-only, and authentication
  credentials are neither stored nor logged.
- Pending privileged-browser approval, Gecko hides WebAuthn from page feature detection only on
  `https://login.microsoftonline.com/` and its matching frames to permit Entra sign-in alternatives.
  Other sites retain Gecko feature detection. System WebView still disables WebAuthn. Gecko retains its
  passkey provider integration through the resumed `MainActivity`. Candy accepts
  `RESULT_OK` even when the provider returns no `Intent`, but completes Gecko's pending result only
  after the host resumes with the initiating tab, Gecko session and navigation generation unchanged.
  The source tab is exempt from immediate background eviction for that round trip; a stale or destroyed
  host rejects the result, and private mode gains no new persistence path.
- In-page attachment/blob downloads consume GeckoView's one-shot `WebResponse` body directly; Candy
  never closes it and re-fetches the URL through Android DownloadManager. This preserves POST bodies,
  authentication, redirects and private-session context. Context-menu and WebExtension downloads keep
  their original request inside Gecko. `GeckoWebExecutor`
  preserves method, headers, body, cache/conservative request policy and Gecko download flags; private
  owners additionally force Gecko's private fetch flag. Candy streams the response to a pending
  MediaStore Downloads row, commits only a complete file and deletes partial rows on failure, cancel
  or owner-session close. No cookie value crosses the engine boundary. External-link previews retain
  the stricter one-shot APK navigation grant.
  GeckoView 155 does not expose a session-context ID on `GeckoWebExecutor`: extension requests retain
  the authentication headers Gecko supplied, but Candy cannot promise that a newly built context-menu
  GET will select a particular profile cookie jar. Candy neither exports cookies nor uses private APIs
  to pretend otherwise.
- GeckoView 155 prompt policy is explicit. Candy presents alert, confirm, text, before-unload, repost,
  file and host-auth prompts. Explicit image/video capture uses a scoped MediaStore URI and honors
  Gecko's front (`USER`) versus rear (`ENVIRONMENT`) camera hint; cancellation, navigation, tab changes
  and lifecycle loss delete the pending row. On Android 14 and newer, regular HTTPS login save/select uses
  Android Credential Manager without an app credential database. GeckoView also exposes native virtual
  Autofill nodes, including on Android 13 and older where origin-bound Credential Manager calls are unavailable. FedCM
  provider, account and privacy-policy prompts use the engine-neutral credential host and reject
  private, inactive, cross-origin or stale requests. Address/card autocomplete, HTML automatic
  popups and client certificates remain fail closed. Choice, color, date/time and folder
  prompts use Candy's identity-bound prompt surface. Prompt content scrolls within the available
  dialog height in portrait and landscape, keeping confirmation/cancel actions outside the scroll
  area. Choice sanitization accepts up to 1,000 options so complete country lists stay selectable.
  Web Share requires explicit Candy confirmation
  before Android's Sharesheet is launched. GeckoView exposes only a certificate alias confirmation,
  not a safe Android key-selection contract, so Candy never auto-selects or confirms a certificate;
  no prompt silently falls through a nullable Gecko delegate default.
- Cleartext HTTP password-manager access is an explicit, default-off GeckoView-only Developer
  option with a separate warning confirmation. A user must tap a login field before Candy can open the default Android password manager;
  it requires Android 14 or newer, and automatic filling and saving remain disabled. The option never expands FedCM, passkeys, private
  tabs, Link Peek or external-link previews. Android System WebView keeps Android Autofill enabled for
  supported secure pages, but its public API cannot mark selected HTTP origins as secure, so Candy
  shows the option disabled in that engine and recommends HTTPS or GeckoView.
- Main-frame navigation keeps Gecko's current/new target. User-activated `target=_blank` HTTP(S)
  loads enter a Candy-managed tab in the opener's exact profile/private context, while uBlock Origin
  owns filter-list popup and popunder blocking. GeckoView's unopened
  `NavigationDelegate.onNewSession` result is adopted into that Candy tab before Gecko opens it.
  Candy allows eligible new-window requests through to `onNewSession` so payment and sign-in
  popups retain their browser-managed connection to the opener. User-opened `about:blank`
  pre-opened windows can be adopted, then Gecko performs the first navigation; Candy does not
  start a duplicate load in the unopened session. Candy gives these initially blank windows up
  to 30 seconds to navigate before discarding the unused popup.
  The explicit per-site **Always block pop-ups** override remains Candy-owned. Normal Gecko tabs and
  external previews apply the same bounded external-app grant rules; unsafe/internal schemes,
  subframes and passive app redirects remain blocked.
  A user-tapped same-registrable-site redirector remains in Gecko rather than being mistaken for an
  external app link. Its short-lived navigation grant follows the real HTTP redirect, so only the
  resolved cross-site target is considered for a verified non-browser handoff.
- `AndroidBrowserEngineArchitectureTest` requires both runtime dependencies, rejects a compile-time
  engine flag and keeps Android WebView imports at the System WebView/userscript adapter edges.
- The existing tab residency limit now applies to Gecko sessions. Eviction persists eligible native
  session state, closes the renderer and retains the tab/preview/trail. Selection, media/PiP,
  permission/file/auth flows, preview capture and managed popup transitions protect their sessions.
- Clearing browsing data closes live tab, popup and preview renderers first, waits for Gecko's
  native clear-data completion, then clears Candy metadata. Profile deletion closes only that
  profile's sessions and uses `StorageController.clearDataForSessionContext(profileId)`; Gecko's
  context API reports dispatch only, with no completion callback. Profile moves invalidate old
  native snapshots so history from a different storage context is never restored.
- Android forwards renderer safe-area changes only for actual inset, attachment, session or size
  lifecycle events. Status-bar decoration stays in a static native overlay above GeckoView,
  outside the renderer and global-layout invalidation paths.
- Gecko Safe Browsing remains enabled. Candy's global third-party-cookie setting changes Gecko's
  runtime cookie behavior for both normal and private sessions. It uses `ACCEPT_FIRST_PARTY` while
  blocking is enabled. Because GeckoView 155 exposes no site-scoped override for that hard cookie
  policy, a confirmed SSO, CAPTCHA, or paused-site exception temporarily switches the shared runtime
  to `ACCEPT_ALL` before the matching main-frame load or native session restore starts. A queued load
  keeps that claim while the Activity is inactive, so bookmark results and unloaded tabs cannot begin
  under the stricter runtime default. Normal and private cookie modes are coordinated separately.
  Candy restores `ACCEPT_FIRST_PARTY` before cross-host main-frame navigation and when an inactive
  session finishes or cancels its pending navigation, loses the exception, or closes. Same-mode
  sibling sessions share Gecko's runtime setting and therefore see the temporary runtime setting too.
  Candy marks them inactive with Gecko's session lifecycle, but GeckoView does not document
  inactivity as a complete network suspension.
- Manual extension installation accepts only direct HTTPS URLs and delegates XPI parsing and Mozilla
  signature validation to GeckoView. The user must explicitly approve requested permissions;
  dismissal and lifecycle failure deny access. The URL field requests a URI keyboard with
  autocorrection and automatic capitalization disabled so typed package addresses remain unchanged.
- A user click on **Add to Firefox** on an official Mozilla add-on details page can open Candy's
  extension manager directly. The selected tab must be a regular Gecko tab, the visible page and
  Gecko's initiating origin must be HTTPS `addons.mozilla.org`, and the target must be an official
  HTTPS XPI file URL on that host. App-initiated loads, redirects and background/private contexts
  cannot use this shortcut. Gecko validates the package and asks for the same explicit permission
  approval as a pasted URL; Candy does not grant Mozilla's site a privileged add-on API.
- Android's Gecko runtime provisions two normal, deinstallable defaults through
  `WebExtensionController.install(..., INSTALLATION_METHOD_ONBOARDING)`. uBlock Origin `1.76.4`
  ships as the original Mozilla-signed AMO XPI, so a clean profile gets it without network access.
  `I still don't care about cookies` `1.1.9` ships the same way from its original Mozilla-signed AMO
  XPI. Both extensions therefore install on the first offline start. Their corresponding sources
  and licenses are pinned to Git commits `3cca944b4a4c5f3473d6cb7153e6fb99b5f7d1db` and
  `e763f24f79c5803774d28730649aef9aae3998ca`.
- Default permission approval exists only while Candy installs the exact catalog ID and version.
  Gecko still validates Mozilla's signature; bundled bytes must also match their pinned SHA-256.
  Fresh installs start with private-browsing access disabled. Default installation uses the normal
  signed extension profile without granting GeckoView-only native-messaging privileges.
- Provisioning upgrades older signed copies of bundled defaults in place. Gecko keeps the extension's
  storage and disabled state, and Candy passes the existing private-browsing choice to Gecko's install
  prompt. Candy leaves equal, newer, and unrecognized versions installed and defers permission
  expansions beyond audited no-prompt APIs to the manual update flow.
  A durable global marker records successful seeding.
  Only an explicit user uninstall creates a removal tombstone, which Candy persists before asking
  Gecko to uninstall. A provisioned-but-missing ID is retried because Gecko can report installation
  before its profile checkpoint reaches durable storage; an explicitly removed default still does
  not return on subsequent starts.
  This state contains only catalog IDs and no tab, URL, profile, or private-session data.
- uBlock Origin exclusively owns Gecko ad/tracker request and cosmetic filtering. Candy's native
  `ContentBlocker`, Candy Rules and popup/popunder filter lists remain WebKit-only. Gecko's internal
  host packages only the 4.9 KB Candy Cookie Defaults fallback alongside session-scoped Reader, PiP
  and compatibility-observation duties; it does not package or parse Candy ad-filter assets.
- Listing, enabling, disabling, updating, private-browsing opt-in and uninstalling use
  `WebExtensionController`. Built-in extensions cannot be mutated from Candy's manager.
- User-extension inventory and installation wait for the serialized Candy Topping and Privacy hosts
  to finish their own built-in registration. This prevents the internal-host startup writes from
  racing default provisioning or a profile extension install. Default provisioning then completes
  before user inventory/mutations. A failed internal-host initialization fails extension management
  instead of exposing a partially initialized Gecko registry.
- The existing manager's **Update** action calls GeckoView's signed AddonManager update path. Neither
  default manifest declares a custom `update_url`, so Gecko uses Mozilla's AMO update service by ID;
  new permissions still require the normal visible prompt. The pinned APK XPI is an initial seed,
  not a downgrade or forced update source.
- Installing, enabling, disabling, updating or uninstalling an extension reloads the selected
  non-blank Gecko page so navigation-driven scripts and styles cannot miss an already open tab.
  Changing only private-browsing access does not reload a regular page.
- Settings opens the extension manager as an overlay in the normal `MainActivity` and Candy chrome.
  The manager groups installed add-ons separately from live Firefox Add-ons search results. Search
  uses Mozilla's public Android add-on catalog and installs only its HTTPS XPI file through the
  same signed-install and permission-prompt path as a pasted URL. Catalog membership does not
  guarantee that an add-on runs in Candy; Android compatibility and the APIs exposed by Candy's
  GeckoView engine still apply, and Gecko's reported install failure category is shown when it
  rejects a package. Installed rows use GeckoView's extension icon; available rows use the AMO
  catalog icon from Mozilla hosts with a generic extension icon when unavailable. Icon downloads
  use the bounded image loader and do not request additional permissions. Rows and dividers share
  consistent inner horizontal spacing.
  Each installed extension with a valid options target exposes a Settings action beside its
  management controls. Gecko may resolve its options URL only after add-on startup. If the
  manager is still open on a regular tab, the readiness event updates the inventory without
  requiring a manual reload or reopening the overlay. Dismissing that overlay returns to Settings instead of exposing the browser
  tab. Selecting that action opens the extension's options page in a session-only Candy tab. That
  tab replaces the address bar with a top app bar containing Back and the extension name. Extension
  content starts below that bar and uses native side and bottom safe-area margins instead of
  edge-to-edge document insets. Back closes the tab directly before returning to its opener; its
  initial `about:blank` entry is never exposed. If the tab leaves the extension's exact
  `moz-extension://` origin, Candy immediately restores normal address chrome and browser-history
  Back behavior.
- Same-extension options links and user-opened extension windows remain Gecko-owned instead of
  entering Android's external-app routing. Candy reuses the exact extension-origin validator;
  foreign extension origins, credential-bearing targets and arbitrary schemes gain no internal
  navigation grant. New extension windows inherit the opener's profile/private context, extension
  chrome and session-only lifetime, including a blank window later navigated by the extension.
  Gecko may omit the gesture flag for an extension-page click. Same-origin or blank extension
  windows can open from a current options page without granting web pages that exception.
  Evicting an options renderer preserves its in-memory origin metadata. Reopening loads the current
  same-extension URL through the extension startup path after the selected viewport is ready;
  an options tab that navigated to HTTP(S) reloads that web URL normally. Options tabs and their
  native snapshots remain excluded from persistent browser sessions, history and sync.
- The main browser menu lists the browser/page actions Gecko publishes for the selected tab instead
  of linking to extension options. Selecting one delegates its tab-scoped action key to Gecko;
  actions with a popup render that extension-owned, page-specific UI inside Candy's bounded dialog.
  Private tabs only expose actions Gecko publishes for extensions with explicit private access.
- Extension management and inventory loading are rejected from private management contexts.
  Private access is a separate, explicit switch for an extension installed from a regular context.
  Settings-driven options clicks re-read Gecko's installed inventory instead of trusting displayed
  snapshot. The selected ID must still be installed and enabled, and its options URL must match that
  current extension's exact `moz-extension://` origin. The validated ID and URL stay paired through
  the browser-engine boundary.
- Firefox browser/page actions are translated to bounded `GeckoExtensionActionState` values and
  rendered as their own section in the tab overview's shared **More** menu. The section, including
  its heading, is absent when the selected tab has no visible extension actions. Session overrides
  inherit omitted default fields. Actions for a non-selected overview card are never borrowed from
  the selected Gecko session. Disabled actions, disabled extensions and extensions without an
  explicit private opt-in are absent or inert. Extension content never supplies an address bar,
  tab strip or other browser chrome.
- Action popups use a dedicated `GeckoSession` in the owner's exact profile/private context and a
  Candy modal surface. Native HTML selection uses the Candy choice dialog and is dismissed
  with its owning popup. Changing tabs, replacing/closing the owner session, disabling/uninstalling
  the extension or revoking private access closes both the modal and Gecko session. Options pages
  must use the installed extension's exact `moz-extension://` origin and open in a normal Candy tab,
  including manifests that request a separate options surface.
- `tabs.create`, `tabs.update` and `tabs.remove` cross Candy's tab model through GeckoView's
  `TabDelegate` and per-session `SessionTabDelegate`. New tabs inherit the source profile/private
  boundary. Candy accepts active, pinned, nonnegative/clamped index and HTTP(S)/same-extension URL
  fields. Candy has a memory-only per-tab mute host path, but GeckoView 155 rejects the Firefox
  `tabs.update.muted` and `pinned` fields in its extension schema before `SessionTabDelegate`, so
  extensions cannot reach it on this engine version. Container, discarded, reader,
  highlighted and auto-discard fields fail closed: Candy has no equivalent container, multi-select
  or auto-discard tab state. Update and close callbacks require the current tab/session generation.
- WebExtension `downloads.download` crosses GeckoView's public `DownloadDelegate`, fetches its exact
  `WebRequest` through `GeckoWebExecutor`, streams through Candy's scoped-storage writer and reports
  progress/completion/interruption through Gecko's public `DownloadInitData`. This delegate does not
  expose page cookies or private session data.

### Firefox WebExtension installation failures

Candy translates every public GeckoView 155 `WebExtension.InstallException` code at the Gecko
adapter boundary. The extension manager keeps these user-visible causes distinct:

| GeckoView failure | Candy guidance |
| --- | --- |
| Network | Check the connection and direct XPI address, then retry |
| Incorrect hash or corrupt package | Use an intact package from the expected source |
| File access | Check available device storage, then retry |
| Missing Mozilla signature | Use a Mozilla-signed XPI |
| Unexpected type, version or ID | Verify that the direct download matches the intended add-on |
| Disallowed install domain | Use a download source allowed by the extension publisher |
| Incompatible | The add-on does not declare compatibility with Candy's Android Firefox version |
| Unsupported add-on type | The Android Firefox engine cannot run that package type |
| Hard or soft blocklist | Mozilla blocked or flagged the extension |
| Enterprise-only | Candy cannot provide Firefox enterprise-policy installation |
| Cancelled | The user or Firefox cancelled the install |
| Postponed | Restart Candy so Firefox can continue the install |
| Unknown | Keep the generic action-failed fallback |

GeckoView reports a category and optional add-on metadata, not the name of a particular unsupported
Firefox API. Candy therefore does not claim that a missing API caused an incompatibility result.

### Firefox WebExtension capability matrix (GeckoView 155)

This table is a tested embedder contract, not a claim that arbitrary Firefox extensions are
compatible. APIs outside GeckoView's public surface remain unsupported even when Firefox Desktop
implements them.

| Extension surface | GeckoView 155 owner/API | Candy support | Evidence / boundary |
| --- | --- | --- | --- |
| `browserAction` / `action`, `pageAction` | `WebExtension.ActionDelegate` | Yes | Default and per-session action state; conditional section in Candy's tab **More** menu; bounded title/badge |
| Popup | `ActionDelegate.onOpenPopup` / `onTogglePopup` | Yes | Dedicated guarded `GeckoSession`; Candy modal; owner-switch cleanup |
| Options page | `WebExtension.TabDelegate.onOpenOptionsPage` | Yes | Exact installed `moz-extension` origin; normal Candy tab and chrome |
| `tabs.create` | `WebExtension.TabDelegate` | Supported subset | Active/background, pinned and nonnegative/clamped index; same profile/private context; container/discarded/reader fields rejected |
| `tabs.update`, `tabs.remove` | `WebExtension.SessionTabDelegate` | Supported subset | Active/update URL and close; current generation required; muted/pinned are rejected by GeckoView 155's Firefox schema before Candy, highlighted/autoDiscardable are rejected by Candy |
| `tabs` query/events | Gecko extension engine + `setTabActive` | Yes | Selected Candy session is Gecko's active tab |
| `webNavigation` | Gecko extension engine | Yes | Deterministic fixture observes public event namespace across real navigation |
| MV2 `tabs.executeScript` / `insertCSS` | Gecko extension engine | Yes | Fixture verifies page script and CSS application; MV3 availability remains manifest/API dependent |
| `storage.local` | Gecko extension engine/profile | Yes | Persists in Gecko extension storage; private availability still needs explicit extension opt-in |
| `runtime` extension messaging | Gecko extension engine | Yes | Background/content request-response fixture; native messaging only for privileged built-ins |
| `downloads.download` | `WebExtension.DownloadDelegate` + `GeckoWebExecutor` | Yes | Original method/header/body/cache/flags; MediaStore stream; progress, completion, failure and owner cancellation |
| Install/update/optional permission prompts | `WebExtensionController.PromptDelegate` | Yes | Explicit Candy prompt includes requested API, origin and data-collection permissions; technical/interaction data is granted only after that explicit acceptance, while automatic defaults never opt into it; dismissal, overlap or lifecycle loss denies |
| Enable/disable/update/uninstall/private access | `WebExtensionController` | Yes | Built-ins protected; inventory refresh and selected-page reload where needed |
| `windows` creation/update/removal | No GeckoView 155 public window delegate | No | Candy never synthesizes a second browser window or address bar |
| Arbitrary desktop-only/experimental APIs | No stable GeckoView 155 embedder contract | No claim | Failures remain extension/API-specific |

- The local full-debug fixture at `app/src/fullDebug/assets/candy_extension_fixture/` covers action,
  popup, options, `tabs` create/update/remove, active-tab query, `webNavigation`, script/CSS,
  `storage.local`, runtime messaging and the download delegate without network dependencies.
  `GeckoExtensionChromeInstrumentedTest` runs that fixture on a real API 34+ Gecko session.
- `GeckoExtensionRuntimeInstrumentedTest` installs a full-debug-only built-in WebExtension fixture,
  verifies that the normal extension inventory reports it, and exercises its content script across
  Google- and Reddit-shaped local navigation. It is not packaged in release variants. GeckoView 155
  treats built-ins as private-capable even after a false private-permission update, so private denial
  is instead asserted by the separate Candy Topping host test; user XPIs retain the explicit private
  opt-in and Mozilla-signature-checked install path.
- The same extension instrumentation suite also sends the official HTTPS uBlock Origin AMO package
  through `GeckoExtensionRepository`: Gecko owns signature validation and the permission prompt, and
  the result must appear enabled and non-built-in in the normal inventory. This network-backed check
  complements the deterministic local content-script fixture.
- `GeckoExtensionPersistencePhaseOneInstrumentedTest` installs Mozilla-signed Save Screenshot from
  AMO in a regular management context, verifies `temporary=false`, zero disabled flags, explicit
  private denial and both Gecko profile/startup-registry checkpoints, then persists only its ID for
  the second phase. GeckoView 155 acknowledges installation before its compressed startup registry
  is durably updated, so the phase deliberately keeps the same app process alive until that real
  checkpoint remains stable; terminating instrumentation immediately after the install callback can
  create a test-only orphan XPI. After an explicit app force-stop and cold `MainActivity` start,
  `GeckoExtensionPersistencePhaseTwoInstrumentedTest` creates a fresh runtime and must inventory the
  same enabled non-built-in ID without calling install or downloading an XPI. Do not use Android Test
  Orchestrator, `pm clear`, APK reinstall or test cleanup between these two phases.
- Candy's bundled MV3 Topping host is separate from user-installed Firefox extensions. It uses
  GeckoView 155 `browser.userScripts` registrations for the supported local JS/CSS subset, remains
  disabled in private browsing, and is hidden from the Firefox extension manager. Regular first
  navigation waits for its bounded initialization gate so cold-start `document-start` scripts are
  not missed.
- GeckoView `161.0.20261118180411` is pinned with Android SDK 37.2, AGP 9.4.0 and Gradle 9.6.0.
  `minSdk` remains 31 and `targetSdk` remains 36. Gecko upgrades stay coordinated toolchain changes,
  not floating dependency bumps.
  The 160 to 161 Omni upgrade retains the same compile SDK requirement and declared dependencies.
  Omni advertises the Glean native capability at 71.0.0 instead of 70.3.0; the existing Gradle
  capability selection still prefers the Omni AAR.
  The shipped AAR preserves the checked runtime, session, delegate and extension API signatures.
  Candy continues to dismiss Gecko credit-card save and selection prompts.
  The official AAR adds ANGLE libraries to its existing native ABIs;
  System WebView builds still use GeckoView only at compile time.
  The [155 to 157 upgrade audit](../audits/geckoview-157-upgrade.md) records API compatibility,
  transitive dependency changes, upstream fixes and device regression evidence.
  The [159 eMudhra audit](../audits/geckoview-159-emudhra.md) records bundled revocation evidence
  and the scope of the emulator check.
- GeckoView 160 validates the `Content-Disposition` filename before delivering an external response;
  Candy still applies its own download filename rules. See the [GeckoView API changelog](https://mozilla.github.io/geckoview/javadoc/mozilla-central/org/mozilla/geckoview/doc-files/CHANGELOG#v160-heading1).
- Browser commands clear Gecko data through a typed runtime seam. **Clear cache & reload** uses only
  `StorageController.ClearFlags.ALL_CACHES`; **Clear cookies & reload** uses only `COOKIES` and is
  deliberately labeled as affecting all Candy browser profiles because GeckoView 155 exposes no
  cookie-only per-session-context clear. A command succeeds only after Gecko's asynchronous clear
  result completes. Reload is skipped and reported as rejected if the tab, URL, navigation generation
  or engine session changed while that operation was pending.

## Remaining cross-platform slices

| Slice | Move to shared Kotlin | Keep native |
| --- | --- | --- |
| iOS page features | Prompt contracts and filename rules are shared; connect persistent download queue, upload and origin-scoped permission contracts next | WKDownload/Files export, WKNavigation/WKUIDelegate, document providers and system permission presenters |
| iOS profiles and persistence | Regular session, library, Reader codec and private-mode boundaries are shared; profile reorder and durable Trails remain | WKWebsiteDataStore containers and protected atomic I/O |
| iOS chrome orchestration | Reuse address, profile, reorder and overview state | WKWebView host, native image handles, haptics and Liquid Glass effects |
| Toppings | Keep metadata, grants, values and conformance fixtures shared | Gecko userScripts host or WebKit script/message APIs |
| Cross-platform regression | Reuse deterministic parity fixtures | Android Gecko instrumentation and iOS simulator UI tests |

On Android, the Toppings safety card shows the full guidance on its first visible
visit. Later visits start with operational details collapsed; the script-risk
warning and any unsupported-runtime message remain visible. Expanding the card
does not change script permissions or enable a Topping.

Do not model Firefox extensions as Toppings: their capability and permission contracts are
different. Both may share catalog metadata later, but execution remains engine-specific.

### Extension inventory failure and retry

The Firefox extension manager distinguishes a failed or timed-out inventory read from a
successfully loaded empty inventory. A failed refresh retains the last displayed inventory;
opening the manager in a private context still clears it. Inventory requests time out
at 15 seconds so a hung Gecko response does not leave the manager busy indefinitely. The reload
button requests current state again; it does not replay user installs, enable/disable operations or
removal. The existing default-extension provisioning policy may run while inventory becomes ready;
its separate retry boundary is described below.
Operation-specific feedback distinguishes inventory, options, enable, disable, update, removal
and private-access failures while retaining Gecko's detailed signed-XPI install errors. Feedback
never exposes raw exception text or recommends deleting app data. New messages are available in
English and German; other locales use the English fallback until translated. Persistent Gecko profile damage
and the reporter's nondeterministic crash are not repaired by inventory retry.

### Default-extension startup recovery

- An initial installed-extension inventory read can fail before Gecko's add-on controller is ready.
  `GeckoDefaultExtensionInventoryException` identifies only this pre-mutation boundary. Manager
  reads retry that startup step serially after a 30-second cooldown, at most three times per process.
  Every retry reads the actual installed inventory again before normal provisioning continues.
- Internal Privacy-host failure remains fail-closed. Catalog/factory errors and failures after
  provisioning may have mutated an extension are not automatically replayed. No recovery path
  clears app/profile data, disables extensions, or recreates the process-owned Gecko runtime.
- A manager read timeout does not cancel the shared initial startup task. Cancellation during a
  reader-triggered retry aborts that reader and leaves a terminal interruption error for later
  readers, rather than replaying an uncertain mutation or propagating stale cancellation.
- `GeckoDefaultExtensionProvisionerTest` covers inventory recovery/cooldown/bounds, privacy failure,
  post-mutation failure, cancellation, and a manager timeout while shared startup continues.
