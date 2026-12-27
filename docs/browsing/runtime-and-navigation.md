# Runtime and navigation

The compact Android address pill shows the selected tab’s favicon or its usual fallback beside the
address. It reuses the loaded icon and does not request another one.

## Ownership

| Layer | Responsibility | Entry points |
| --- | --- | --- |
| Activity | Android lifecycle, incoming intents, permission/file chooser launchers and root composition | [`MainActivity.kt`](../../app/src/main/java/dev/sk2andy/materialbrowser/MainActivity.kt) |
| Activity support | System PiP state, launcher-shortcut dispatch, userscript import, update prompt and appearance night mode | [`MainActivityPictureInPictureController.kt`](../../app/src/main/java/dev/sk2andy/materialbrowser/MainActivityPictureInPictureController.kt), [`LauncherShortcutIntentHandler.kt`](../../app/src/main/java/dev/sk2andy/materialbrowser/LauncherShortcutIntentHandler.kt), [`UserScriptImporter.kt`](../../app/src/main/java/dev/sk2andy/materialbrowser/UserScriptImporter.kt), [`AppUpdatePrompt.kt`](../../app/src/main/java/dev/sk2andy/materialbrowser/AppUpdatePrompt.kt), [`AppearanceNightMode.kt`](../../app/src/main/java/dev/sk2andy/materialbrowser/AppearanceNightMode.kt) |
| Controller | Gecko session creation, tab/profile state, navigation, persistence coordination, platform and fullscreen-video callbacks | [`BrowserController.kt`](../../app/src/main/java/dev/sk2andy/materialbrowser/browser/BrowserController.kt) |
| Platform engine adapters | Own GeckoView sessions/extensions on Android and WKWebView/Toppings on iOS | [`platform-engines.md`](platform-engines.md) |
| Compose root | Read controller state, own transient screen state and route browser surfaces | [`BrowserScreen.kt`](../../app/src/main/java/dev/sk2andy/materialbrowser/ui/BrowserScreen.kt) |
| Compose surfaces | Host engine/preview content, native page-error/offline presentation, address chrome, settings, modal surfaces and tab overview without owning browser state | [`BrowserViewport.kt`](../../app/src/main/java/dev/sk2andy/materialbrowser/ui/BrowserViewport.kt), [`PageErrorFeedback.kt`](../../app/src/main/java/dev/sk2andy/materialbrowser/ui/PageErrorFeedback.kt), [`BrowserAddressChrome.kt`](../../app/src/main/java/dev/sk2andy/materialbrowser/ui/BrowserAddressChrome.kt), [`BrowserSettingsOverlay.kt`](../../app/src/main/java/dev/sk2andy/materialbrowser/ui/BrowserSettingsOverlay.kt), [`BrowserModalSurfaces.kt`](../../app/src/main/java/dev/sk2andy/materialbrowser/ui/BrowserModalSurfaces.kt), [`BrowserTransientOverlays.kt`](../../app/src/main/java/dev/sk2andy/materialbrowser/ui/BrowserTransientOverlays.kt), [`TabOverview.kt`](../../app/src/main/java/dev/sk2andy/materialbrowser/ui/TabOverview.kt), [`FullscreenVideoOverlay.kt`](../../app/src/main/java/dev/sk2andy/materialbrowser/ui/FullscreenVideoOverlay.kt) |
| Policies | Resolve input, URLs, settings, media, file chooser and external routes | [`browser/`](../../app/src/main/java/dev/sk2andy/materialbrowser/browser/) |
| Shared Gecko / System WebView CSS safe-area protection | Persistent bounded CSS anchors, configurable mutation/interaction gates, native header fallback and status-bar backdrop; scroll cancels broad discovery | `GeckoSafeAreaSettings`, `candy_privacy/content_safe_area_prototype.js`, `content_safe_area_reddit.js` |
| Full immersive mode | Disables Candy CSS and native safe-area corrections, including display-cutout and forced fallback offsets; toggling refreshes existing pages and previews without reloading. Keyboard avoidance remains active. | `BrowserController` |
| System WebView safe-area bridge | Synchronous document-start configuration, renderer-top clamping and navigation/revision-validated native reports | `SystemWebViewSafeAreaScript`, `SystemWebViewBrowserEngineAdapter` |

- Initial Gecko loads wait for an attached, measured viewport. Readiness is checked on both layout
  and attachment, so a view measured before attachment loads without waiting for a keyboard resize.
  Replacing or canceling the pending load removes both observers; an address-bar replacement keeps
  the viewport requirement for its new target.
- A restored web tab waiting for its first viewport-bound load ignores initial `about:blank`
  navigation/location callbacks. Those engine placeholders cannot replace its saved URL and remove
  the page viewport before the queued load starts. Blank tabs, popups, explicit later blank
  navigation, failures and renderer termination keep their normal behavior.

## Gecko loading surfaces

| Surface | Background and lifetime | Owner |
| --- | --- | --- |
| New view before session binding | Opaque Gecko dark/light fallback follows the view context's night mode; set before the native surface can attach | `CandyGeckoViewSafeAreaBridge` |
| Session-bound view before first paint | Native cover and compositor clear color follow Gecko's effective website color scheme, including explicit overrides; Gecko clears the cover after its first paint | `CandyGeckoViewSafeAreaBridge`, Gecko compositor |
| Internal privacy bootstrap document | `color-scheme: light dark` gives the temporary extension document a theme-aware canvas while the real website waits for its privacy handshake | `candy_privacy/bootstrap.css` |
| Loaded website, reload and restored view | Keep direct `SurfaceView` rendering and Gecko-owned website colors; no persistent Candy page recoloring or loading overlay | `CandyGeckoEngineView`, Gecko compositor |

## Navigation paths

| Input | Path | Boundary |
| --- | --- | --- |
| External keyboard or mouse | `MainActivity` → `BrowserHardwareInputRules` → controller | Consume documented browser chords and auxiliary Back/Forward buttons; hand unmatched hardware keys to the selected engine unless browser chrome owns the IME; keep pointer wheels on normal Android dispatch and normalize only non-pointer vertical wheel reports before using the engine's relative-scroll fallback |
| Address text | `AddressSubmissionRules` → `AddressResolver` → controller | Unknown input becomes HTTPS host navigation or selected-engine search |
| Trusted Google AMP URL | `AutoDeAmpRules` → shared main-frame navigation listener → controller-owned replacement load | When the default-on setting is enabled, unwrap only `google.com`/`www.google.com` `/amp/[s/]…` viewer URLs and reversible one-label `*.cdn.ampproject.org` `/c[/s]/…` or `/v[/s]/…` document-cache URLs; deny the wrapper before posting one publisher load |
| Android intent | `IncomingBrowserIntent` → controller | Accept normalized HTTP(S) URLs from `ACTION_VIEW` data or the complete `EXTRA_TEXT` value of `ACTION_SEND` `text/plain` and `text/html` shares. Incoming URLs stay in Candy without automatically handing the initial URL or its redirects back to another app; a subsequent user tap can authorize a handoff. The optional external-link preview keeps a transient Gecko session outside the tab/session store until **Open in Candy** creates a regular tab in the chosen profile; when disabled, the immediate-tab path remains. Root Back returns to the calling app. |
| Explicit web address, URL suggestion or scanned URL | `AddressResolver` → `submitAddressFromAddressBar` → external-app handling | Offer direct HTTP(S) input to matching apps according to Automatic / Always ask, including a blank tab without an existing engine session. Search text stays in Candy. Missing handlers continue the normalized URL in the source tab once, with the same bounded redirect grant. A late start for the stopped source page does not cancel an address-bar app lookup; a newer engine request or changed source still does. Internal navigation, incoming links and immediately returned app links retain the browser-only submission path. |
| Explicit special-scheme address | `BrowserUriPolicy` → `ExternalAppLauncher` | Treat typed, pasted or scanned safe schemes as user-authorized app handoffs; keep internal schemes blocked |
| App link or special scheme | `ExternalNavigationPolicy` → `BrowserUriPolicy` → `ExternalAppLauncher` | Keep a tapped same-site HTTP(S) redirector in the engine so its server redirect can resolve; route documented `play.google.com/store/` links explicitly to Google Play with web fallback; offer other cross-site targets and the remaining bounded redirect chain, including new-window and external-preview navigation, to matching non-browser apps in Automatic mode or a direct default handler in Always ask mode; Automatic page-link handoffs open Android’s preferred handler directly, but show the chooser when no preferred handler exists, even for one matching app; explicit address submissions and Open in app retain their direct matching-app behavior; Always ask requires confirmation; stop a redirected handoff before Android opens and restore only the validated source history entry; reopen an immediately returned same-site web link in its source Candy tab or existing external preview instead of creating another navigation surface; keep unavailable links in the engine; allow safe main-frame special-scheme handoffs; block unsafe/internal schemes and handoffs from subframes; System WebView consumes app-only frame requests without launching apps or replacing the existing frame; in browser-only mode or after Android rejects an automatic app handoff, an app-only redirect without a valid web fallback closes a newly allocated WebView popup only before any history entry is committed, leaving its opener and real popup documents intact; explicitly cancelling an app-only confirmation prompt or confirming with no handler uses the same empty-popup cleanup, but a valid web fallback is preserved; the exact first native `about:blank` callback cannot strand an already-rejected empty child, even if it is delivered after cleanup is queued; when automatic lookup finds no app for the first ordinary HTTP redirect, WebView’s delayed initial blank callback cannot swallow the browser-only continuation |
| APK link or redirect | `ApkDownloadNavigationRules` → browser download pipeline | Route a tapped main-frame APK link and its authorized redirect chain directly to the selected download manager instead of rendering a blank engine page |
| Link Peek | `LinkPeekPreviewNavigationPolicy` → transient Gecko session | Keep only HTTP(S); do not hand off preview navigation |
| Site Capsule | `CapsuleIntentRules` → capsule runtime | Apply capsule-specific navigation boundary before normal routing |
| Desktop view | `DesktopSiteRules` / `DesktopNavigationRules` → controller → engine session | Store registrable domains per profile; coordinate Gecko's desktop user-agent and viewport mode with the target navigation |
| Always block pop-ups | `PopupSiteRules` → controller → Gecko navigation delegate | Reject popups for configured registrable opener domains; preserve transient popup/popunder quarantine and pending-window policy; persist regular settings per profile and keep private settings memory-only. Valid HTTP(S) popup targets leave pending state even for IP literals or localhost; URL acceptance uses `BrowserUriPolicy`, independently of filter-domain canonicalization. |
| Federated login | `FederatedLoginRules` → controller → Snackbar and `AlertDialog` | Detect only known cross-site identity SDK endpoints; change cookie, user-agent and popup policy only after explicit consent |
| CAPTCHA compatibility | `CaptchaCompatibilityRules` → controller → Snackbar and `AlertDialog` | Detect strict cross-site Cloudflare, Google reCAPTCHA, or hCaptcha endpoints; allow third-party cookies only after explicit consent |
| HTTP Basic authentication | `HttpAuthPromptRules` → `BrowserController` → `HttpAuthPromptDialog` | Prompt only for a selected, resumed tab when challenge host matches current top-level HTTP(S) host; keep credentials memory-only and warn on cleartext HTTP |
| Gecko downloads and uploads | `BrowserEngineDownloadRules` / `FileChooserRules` → controller → Android download/file presenters | Accept bounded HTTP(S) downloads and readable `content://` file results only; stage selected documents in app cache for GeckoView's path-based file prompt, cap staged content at 1 GiB, remove it when the session ends and clear orphaned files at next startup; reject stale session/navigation/activity results |
| Gecko permissions and prompts | `PermissionRequestRules` / `BrowserWebPromptRules` → controller → existing Candy dialogs and Android permission presenter | Preserve profile/private permission scope, deny stale prompts, and fail closed for unsupported sensitive prompt classes |
| Local userscript | `UserScriptRules` → Gecko Topping document-start bridge | Require an explicit HTTP(S) pattern, top frame and regular tab; apply full URL exclusions before source runs |
| Main-frame 404 | engine HTTP status → tab state → `PageErrorFeedbackRules` | Keep the navigation committed, preserve URL/title/history side effects, and cover the page with Candy's native not-found surface |
| Gecko unsuccessful page stop | `GeckoBrowserEngineSessionAdapter` → shared engine events | A failed stop without a failure description or kind updates loading state only; show a native error page only for concrete error details, including details arriving after the stop. Replacing a load must not synthesize a temporary unreachable-page error. |
| Offline page | failed main-frame navigation + `BrowserConnectivityMonitor` → controller → `PageErrorFeedbackRules` | Require Android's validated default internet capability, never cover an already loaded page merely because connectivity drops, auto-reload on reconnect only before the game starts, and preserve the game behind an explicit reload banner afterward |
| Gecko first-page history and Root Back | `GeckoBootstrapHistoryRules` → engine history and `RootTabBackRules` | The first app-owned page replaces its internal Privacy bootstrap entry. Back/Forward skips legacy bootstrap entries using unchanged native indices; snapshots containing any bootstrap entry are rejected. With no real previous page, Back returns to an active opener first, keeping pinned children. Without an opener, Back closes into overview or returns a last/pinned website to Candy home. Android receives Back only once that terminal tab is already home. Only the current session's exact origin and token may authorize a bootstrap navigation. |
| Gecko native new-window binding | `GeckoNativeSessionBindingRules`, `GeckoPrivacyHostRuntime`, Candy Privacy background | Authenticate the exact extension/session/token/challenge/revision through a denied internal `tabs.update`, without loading a document. The original HTTP request waits for that binding, preserving POST data, referrer and opener; timeout, tab removal and native disconnect cancel it. Route the informational initial URI through existing popup rules even when Gecko omits a child load-request callback. Native POST popups can report that same URI again as a current-window navigation with the original user gesture. |
| Gecko automatic popup app lookup | Gecko navigation response → controller app lookup → native new-session binding | Hold user-triggered HTTP(S) new-window requests while resolving external apps. With no handler, allow the original Gecko request so cross-site POST data, referrer and `window.opener` survive. Transfer any still-active bounded redirect grant to the child. Independently consume the exact child session and initial URL once, even when lookup outlasts the redirect grant or the child retains the user gesture; never repeat app lookup or extend grant expiry. Preserve this identity through the native window’s initial `about:blank` commit; clear it on a mismatching request, real-document commit, failure, explicit navigation and teardown. App handoff, Stop, session removal, replaced requests and stale completion deny the pending request exactly once. Same-tab requests and System WebView retain their existing routing. |
| Gecko identity popup routing | `FederatedLoginRules` → Gecko navigation request → native new-session binding | Keep user-triggered new-window navigation to known HTTPS Google identity endpoints in Gecko, including provider navigation inside an adopted native popup. External-app fallback would replace the child with a GET tab and lose `window.opener`. Existing popup rules still decide whether to admit the child; cookie compatibility remains separately consented. |
| Gecko page-requested window close | Gecko content delegate → session/adapter close-request listener → controller | Honor `window.close()` only for native popup tabs adopted from Gecko in this process. Post closure through the existing tab-removal path, recheck exact session identity, and return to a valid opener only when the closing popup was selected. Background closure preserves the foreground selection; manual/restored/recreated tabs receive no close grant. Clear listeners on close/crash and remove grants on session replacement, tab removal, snooze and controller destruction. |
| System WebView native popup adoption | System factory prepared-session slot → controller popup admission → `WebViewTransport` | Supply the exact configured child WebView instead of replaying its first URL in a new tab. Preserve opener, POST body and referrer; reject windows without a user gesture. First nonblank navigation uses Candy's popup filtering and existing pending-tab policy. The first user-driven HTTP(S) navigation uses the opener as the same-site app-handoff reference instead of the child's empty document; initial POST uses the native `onPageStarted` fallback. `onCloseWindow` uses the same exact-session controller close grant. Blob popups download through the opener and remove the transient child. |
| First Gecko web navigation | `GeckoViewBrowserSession` → Privacy bootstrap | For an ordinary regular tab with an HTTP(S) target not yet dispatched, retry a recoverable binding timeout once per session. The page request still waits for the full authenticated binding. A second timeout fails normally; private tabs, native popups, restored history and already dispatched navigations are unchanged. |
| Reload after an interrupted Gecko restore | `GeckoViewBrowserSession` → Privacy bootstrap | If a recoverable binding timeout discarded a pending history restore before the tab had a web document, manual Reload retries the validated saved web address and still waits for a new authenticated binding. A newer queued address wins. Do not retry the discarded opaque history or treat an HTTPS-only warning as an ordinary retry target. |
| Stop and reload before Gecko dispatch | Controller pending navigation → Gecko readiness queue | Stop cancels the user URL while preserving the Privacy bootstrap. Reload, including a refresh after an extension change, retries an address still awaiting policy using the exact latest target, a fresh policy acknowledgement and the original viewport requirement. Superseded callbacks and replaced sessions cannot dispatch the old target. Native reload still preserves POST, history and scroll semantics after dispatch. New navigation or session removal discards the stopped target. |
| Pull to refresh | `BrowserPullToRefreshLayout` → `BrowserPullGestureRules` / `BrowserPullToRefreshRules`; Gecko touch admission: `GeckoPullToRefreshRules` → `BrowserController.reload()` | Admit a downward-dominant gesture on a visible, idle web page at document top; Gecko additionally requires the touched scroll chain to be at its top and permit vertical overscroll without website-owned input; on `instagram.com`, `tiktok.com`, and YouTube watch and Shorts pages, require a start within 160 dp below the top safe inset; keep blank, obscured, Find-in-page, overview and video-only surfaces out of the gesture path |

## Invariants

- Keep activity-result registration and lifecycle ownership in `MainActivity`; focused activity helpers
  receive explicit callbacks and must not become independent lifecycle owners. Keep browser state in
  `BrowserController`, transient root UI state in `BrowserScreen`, and focused composables stateless
  except for their existing local presentation state.
- Keep the selected Gecko session active while the Activity remains started and visible behind a
  translucent system surface such as Android Sharesheet. Pause interaction-sensitive work on
  `onPause`, but mark Gecko inactive only after `onStop`; otherwise its `SurfaceView` drops the
  visible page frame during the system transition. System WebView still receives `onPause` and
  `onResume` with the Activity because those calls suspend and resume its renderer processing.
- Keep separate browser intent filters for untyped HTTP(S) links and HTTP(S) links carrying the
  `text/html` MIME type. Adding a MIME type to the untyped filter makes ordinary links ineligible.
- Register shares only for `ACTION_SEND` `text/plain` and `text/html`. Treat `EXTRA_TEXT` as the
  canonical literal payload for both types, require the complete value to normalize as one HTTP(S)
  URL within 32,768 characters, and never select a URL from prose, `EXTRA_HTML_TEXT`, or
  `ACTION_SEND_MULTIPLE`.
- Show GeckoView and System WebView fullscreen content with Candy's address, tab, find and status
  chrome hidden. Gecko keeps sensor rotation for its fullscreen lifetime. A confirmed landscape
  System WebView video requests landscape while its page is fullscreen; game and other non-video
  System WebView fullscreen follows Android's normal orientation and user rotation policy.
  A native custom-view callback reports page fullscreen only: unrelated active media does not
  become fullscreen. The media bridge identifies video fullscreen through DOM element ancestry.
  System WebView keeps its native `WebChromeClient` custom view instead of entering Gecko's media
  presentation path. Native fullscreen exits once through its callback; the original document's
  scroll offset is restored after the inline visual-state/frame fence. Navigation, a newer
  fullscreen view and session close invalidate that memory-only restoration.
  In-app mini-player placement restores
  normal browser chrome.
  Web-content fullscreen takes orientation priority over the tab overview portrait lock; exiting restores
  the current browser orientation, system-bar policy and soft-input adjustment. While system bars
  are hidden, keep the Activity at full height and let Compose IME insets move browser chrome above
  the keyboard; this avoids OEM `adjustResize` implementations leaving a black keyboard-sized area
  after the IME closes. Tab overview requests portrait only on compact screens; tablets and other
  `sw600dp` windows preserve their current orientation.
- Forward effective window insets directly to each attached Gecko display through
  `GeckoDisplay.windowInsetsChanged`; dispatching them to the child Android view does not reach
  GeckoView's root-only keyboard listener. Replay them after session/view attachment. Gecko owns
  focused-input scrolling. Reserve the keyboard's bottom inset in the inner GeckoView's native
  margins so its rendering surface and visual viewport shrink, including in full immersive mode
  while Candy's outer host remains full height. Combine keyboard and native safe-area bottom
  margins with their maximum; a Compose safe-drawing host already owns keyboard space.
  On Activity resume and window-focus restoration, reconcile the current root insets and request
  a fresh content traversal. A hidden-IME callback missed while stopped or behind another window
  must not leave the inner renderer cropped by the previous keyboard height. Ignore a nonzero IME
  bottom inset whenever the effective insets report the keyboard hidden; some app handoffs retain
  the stale height after dismissal.
  Address editing and Find in page retain chrome-owned
  IME suppression, so their keyboards do not resize the underlying website.
- System WebView 139 and later resize the visual viewport for the keyboard. Earlier providers
  use the same native keyboard margin as Gecko. On pause with the keyboard already dismissed,
  release the focused web editor so resuming the task does not reopen it while reading.
  On WebView 139 and later, when the window regains focus and the keyboard returns, check the
  resumed editor once at normal zoom. Center it only if the keyboard covers it and the entire
  field fits in the visible viewport.
- In Gecko, after rotation into landscape, keep the focused editor within the visible viewport
  at normal zoom. When a recentered short document regains its full viewport on dismissal,
  give the body one full-height layout frame to repaint the previously clipped content.
- When an address suggestion selects an existing Gecko tab, dismiss the address editor and
  keyboard before binding the destination session. Wait for the observed IME bottom inset to
  reach zero and the next rendering frame; a native surface rebound while the keyboard is
  still open can retain a keyboard-sized crop even after Android and DOM bounds recover.
  The pending handoff is memory-only and cancels on Back, a new address-editor generation,
  source-tab/profile/private-mode change or newly opened settings/tab overview.
  Revalidate the destination before selecting it; private
  tabs never contribute persisted preview content. System WebView keeps its existing immediate
  tab-selection path.
- Gecko presentation readiness follows physical SurfaceView creation/destruction, compositor
  composition and page paint. A temporary surface loss preserves pending presentation requests;
  releasing view ownership cancels them. Android ViewTreeObserver drawing is not a Gecko frame
  signal. Posted presentation callbacks revalidate the surface generation before releasing a tab
  handoff, and rearm after a newer surface or paint reset.
  A previously painted document remains eligible for presentation after temporary surface loss,
  whether paint resets before or after the surface is lost. Current-document paint history survives
  that reset until navigation or close. Its replacement surface must still
  deliver a new composite. Gecko 157 can omit another contentful-paint callback for that unchanged
  document; waiting for it would leave the departing screenshot permanently over a live page.
  Navigation and renderer termination discard the retained document proof. Initial pages, new
  documents and paint resets on a continuously visible surface still require contentful paint.
- A Gecko host captures its departing content on window-focus loss and keeps one short-lived
  bitmap only in RAM. If its surface is recreated, a native overlay retains that frame while the
  renderer stays attached and active. Current compositor/paint readiness releases the overlay.
  A decorative native resume frame also expires after two seconds over an attached, visible,
  valid surface when paint delivery stalls. This does not change engine readiness. Hidden-window
  expiry does not poll in the background; restored focus or a recreated surface rearms release.
  Surface/navigation generations cancel stale jobs, and view release removes them.
  A retained valid surface needs no new paint event. Navigation, renderer termination and view
  release clear the buffer and reject late captures; private frames never enter preview storage.
  Gecko paint reset alone preserves the departing frame because it can also occur on pause.
  Departing frames render at their captured physical pixel size with an identity image matrix;
  neither drawable density nor independent X/Y scaling may resize them. A renderer viewport-size
  change (including IME, orientation or window resizing) discards the frame and invalidates pending
  captures, even if the viewport later returns to its old dimensions. Captures whose bitmap size
  differs from the captured/current viewport are rejected. This prevents a keyboard-height frame
  from stretching over the full-height live page after file-picker return.
- Route untrusted URLs through existing normalizers. Do not add a second permissive parser.
- Keep Auto De-AMP browser-wide, persisted and enabled by default. Both GeckoView and System WebView
  enter the same main-frame listener. Rewrite only trusted Google viewer/cache document shapes whose
  publisher host can be validated without ambiguity; reject user info, custom ports, local/IP targets,
  irreversible cache-host hashes and nested wrappers. Preserve `/c` document-cache query and fragment
  data as publisher-owned; for Google and `/v` viewer URLs, strip known viewer-only query and fragment
  metadata while preserving the remaining publisher data. Deny the wrapper navigation, then
  post exactly one publisher load so the AMP URL never becomes an extra history entry. Cancel that
  posted replacement if the setting changes or a newer request reaches the same engine session, and
  deny a repeated no-gesture replacement to the same publisher within the bounded redirect-loop guard.
  New-window targets keep their existing popup policy.
- Before System WebView replaces an explicit destination, stop its active load. Gecko serializes a
  newer explicit load behind any accepted native history restore before replacing the previous
  document. In both engines, delayed privacy-policy callbacks apply only to their still-current
  request, so an older completion cannot replace a newer user destination.
- Keep the external-app return marker memory-only and scoped to the tab opened by the latest accepted
  `ACTION_VIEW` or `ACTION_SEND`. Engine history consumes Back first. A root tab with an active opener
  closes and returns to that opener, including foreground/background tabs opened through Link Peek.
  A pinned root tab with an active opener selects that opener while keeping the pinned tab and its
  website intact. Only once the opener is absent do the Home/overview rules apply. A deletable root
  tab with another active-profile sibling closes
  into the tab overview. When the root tab is the active profile's last tab, or the selected root tab is
  pinned, first return its website to Candy home in the same tab, profile and private mode; retain its
  pin and close the engine session with Back/Forward capabilities cleared. Only Back from that blank
  home delegates to Android. Externally opened root tabs retain Back-to-caller priority. Tabs in other
  profiles do not become implicit Back targets.
- An accepted incoming link leaves Site Capsule presentation and closes Settings, the Firefox
  extension manager, extension action popup and other transient navigation surfaces. Cancel pending address-editor callbacks
  so an older preview capture cannot open an editor over the incoming page. Reusing a returned link in
  its original externally opened tab preserves that tab's Back-to-caller marker; if its source tab or
  preview is no longer current, continue through the ordinary incoming-link path.
- An external-app browser fallback keeps the original navigation target. New-window targets open a
  popup child under the existing opener/profile/private and popup policies without replacing the
  source tab. Retain the original bounded redirect grant without extending its lifetime; allow the
  first browser fallback load once, then route its subsequent redirects through the normal app-link
  policy. A fallback never grants app handoff to an unrequested incoming link.
- Keep external-link preview sessions, URLs, engine views, progress, and target-profile selection out of
  tab/session, history, Candy Trail, favicon, Gecko-session-state, and tab-preview persistence. Recreate
  the transient engine session when its target profile changes and reload the final normalized HTTP(S) URL
  when promoting it to a regular tab. Show the profile chooser only when multiple profiles exist.
  Preview loads still use the selected profile's cookies and
  DOM storage, so the feature is disposable UI rather than a private-browsing mode.
- Link Peek and external-link previews end loading on a terminal engine state change, including
  an unsuccessful Gecko stop without an error page. Gecko's initial `about:blank` and internal
  bootstrap cannot complete a pending web preview. Link Peek's completion callback waits for
  loading to end even if progress reaches 100 first,
  because custom workflows use that callback to begin Reader extraction.
- External-link previews show the existing page-error feedback and Retry action for navigation
  failures. If the renderer has terminated, retry opens the same validated page in the same unlocked
  profile with a fresh preview session and without reusing app-handoff grants. Gecko's HTTPS-only
  warning remains in the engine view. Changing profile or recreating the preview clears its old error.
- On every cold accepted `ACTION_VIEW` or `ACTION_SEND` launch, keep native chrome interactive while
  Gecko and registrable-domain initialization complete, whether external preview is enabled or not.
  Defer unrelated Cast, media-session, and release-note work from this launch path. If Gecko preparation
  fails, show terminal feedback and return to the caller instead of leaving an endless loader. There is
  no Android WebView startup or renderer fallback.
- Keep federated-login popup tabs session-ephemeral for their complete window lifetime. App
  backgrounding pauses their live Gecko session and resumes it on return, while tab/session, History,
  Recall, Candy Trail, Gecko-session-state, and preview persistence exclude them. Process death therefore
  restores the opener instead of an identity-provider page.
- In `Automatic` mode, use Android's direct non-browser default handler when one exists. Otherwise,
  search installed apps for a host-specific HTTP(S) handler off the UI thread. Open a sole matching
  app directly, or show Android's app chooser when several match; unavailable links continue in Candy.
  Also declare visibility for launchable apps: on Android 15 a real app using URI-relative filter
  groups (such as GitHub) can remain invisible to scheme-only web queries. Candidate selection still
  requires the requested URL to resolve to a host-specific handler; launcher visibility alone never
  authorizes a web handoff. Apps installed while Candy remains open are immediately eligible.
  Recheck the source after lookup
  and show handoff feedback only after Android accepts the external launch.
  Bind a regular-tab lookup to the exact engine session, document-start generation and main-frame
  request revision, while retaining selected-tab/profile/private-surface checks. A same-document
  History API URL update does not cancel the original tap or its browser fallback. A new document,
  newer main-frame request or explicit navigation/Stop command invalidates the lookup immediately.
  Track the latest lookup independently for each tab or external preview. An authorized redirect
  arriving from a background session cannot cancel the selected tab's lookup. Clear pending IDs
  on completion, explicit navigation/Stop, session removal, preview release and controller destruction.
  Link Peek and confirmation prompts keep their existing strict URL/generation snapshots.
- Honor Android's selection of Candy for incoming `ACTION_VIEW` and `ACTION_SEND` URLs. Neither
  the initial URL nor its automatic redirect chain receives an external-navigation grant; this prevents
  the calling app from returning the same link to Candy indefinitely. A subsequent user tap in the
  preview or regular tab follows the normal bounded external-navigation policy.
- Normalize an empty HTTP(S) path to `/` only at Android app lookup/start boundaries through
  `ExternalAppWebUrlRules`. Real app filters can require a slash (`https://github.com/`) and reject
  the equivalent slashless web address. Apply the same target to default resolution, installed-app
  scanning, explicit package launches and web-data `intent://` requests. Preserve raw query/fragment
  escaping and retain the original address in browser fallback, handoff and feedback state. App-owned
  routing can still return unsupported pages to a browser after Android accepts the launch.
- Launch external activities with `FLAG_ACTIVITY_NEW_TASK` even from an Activity so standard-mode
  app activities use their own task affinity rather than joining Candy's Recents entry. Rebuild
  `intent://` requests with only `ACTION_VIEW`, browsable data, and the requested external package;
  discard supplied components, selectors, extras, and flags. Valid HTTP(S) intent data can reach the
  named app before its validated browser fallback, with non-browser/default-handler requirements;
  Candy's own package and unsafe/internal schemes remain ineligible.
- Address-editor submissions, URL suggestions and QR scans use the explicit address-bar entry
  point. Only input classified as a direct HTTP(S) address receives an app lookup; a search provider's
  generated URL does not. Stop the previous engine load and cancel pending initial/privacy-ready
  loads before capturing the new lookup snapshot. Preserve Automatic / Always ask, private source
  identity, exact-session and stale-request guards. Browser fallbacks and immediately returned app links use the existing
  browser-only continuation, so a rejected or returned handoff cannot repeat its initial app lookup.
- Determine a regular tab's app-link source from the exact engine session's normalized current
  history entry before falling back to displayed tab state. An engine can report
  the target as started before its navigation request arrives; that optimistic target must not make
  a cross-site Google-to-GitHub tap look like same-site browsing. Apply the same source to redirect
  grants and app-link policy. Retain existing gesture, session, expiry and stale-completion checks.
- Offer user-tapped HTTP(S) links to matching non-browser apps in `Automatic` mode. Keep browsers out
  of the app chooser; unavailable app links continue in Candy. A same-registrable-site
  redirector such as a search result's intermediate URL also stays in that session; its bounded
  user-navigation grant remains available to the cross-site server redirect that follows.
- Persist the browser-wide external-app handling mode: `Automatic` (default), `Always ask`, or
  `Never`. Never keeps HTTP(S) links inside Candy without looking for another app, including
  Play Store web links, redirects, new tabs and preview navigation. Eligible intent URLs use a
  validated HTTP(S) fallback or web target; app-only URLs are not handed off. The explicit
  **Open in app** action remains available. Android links not passed to Candy are outside this policy.
  In ask mode, resolve HTTP(S) app-link availability without launching, show one current-source-bound
  confirmation, and never launch before confirmation. Cancellation leaves the source in place;
  links without a direct app handler continue in Candy without a misleading prompt.
  HTTP(S) handlers must declare an authority matching the target with a non-empty host suffix.
  A catch-all `host="*"` download or utility handler is not a site app, even when Android selects it
  as the default. Apply the same check to installed-app discovery and actual unscoped launches;
  an empty candidate list returns to Candy without retrying a generic handler. Domain-scoped
  wildcard handlers such as `*.spotify.com` remain eligible for matching subdomains.
  User-invoked **Open in app** actions remain already confirmed and use the same default-handler and
  matching-app selection as `Automatic`, including a chooser when several matching apps exist.
  Apply the same navigation policy
  before creating a `target=_blank` or `window.open` tab so app links cannot bypass the handoff path.
- Remember the normalized source URL before that redirect chain. After Android accepts a redirected
  app handoff, return the engine's deny decision before posting the Android launch, stop the redirect,
  and retry source recovery both before and after Activity resume. The normal path therefore never
  commits the intermediary. If an engine race already committed it, go Back only when the same session
  still exposes the exact source as its previous entry, then replace the restored entry to discard the
  forward `302 Moved` branch. This rare recovery can reload the source but never skips to an unrelated
  document. Keep one short-lived, memory-only record of the handed-off target and source surface.
  If the receiving app immediately returns the same registrable-site web link to Candy, consume that
  record once and continue in the source tab or existing preview instead of creating another preview.
- Route documented HTTPS `play.google.com/store/` links directly to `com.android.vending` even
  from `www.google.com` search results, where both hosts share the same registrable site. Require
  a user tap or its authorized redirect chain. Do not use generic app-link resolution flags. If
  Google Play is unavailable or rejects the launch, let the originating engine session continue
  the normalized HTTPS request as Candy's browser fallback.
- For a direct app handoff from a regular tab, Gecko may report navigation started before its
  request is denied and then report navigation failed. Use the current engine history entry as the
  source even when the source page still reports loading; prefer its tab snapshot when available.
  Restore that tab when the denied target fails. Ignore late state updates for that target so
  returning from the external app shows the original page.
- Carry user intent across script-driven handoffs with a short-lived, tab- and engine-session-bound grant
  after a tapped HTTP(S) navigation. The grant permits an HTTP redirect or special-scheme handoff,
  ends on page completion or error, and is consumed by the first accepted external launch attempt.
  A passive special-scheme redirect without this grant stays blocked and never reaches the engine.
- Treat a newly delivered accepted `ACTION_VIEW` or `ACTION_SEND` as the same bounded user
  intent for its initial redirect chain, with or without external preview. Preserve only its original
  expiry across Activity recreation; replacing, reloading, stopping, or navigating away from its
  engine session revokes it.
- Route only user-tapped main-frame APK links and their authorized redirects into downloads.
  Passive navigation, subframes, malformed URLs, and embedded credentials remain blocked from this
  shortcut. External previews retain one bounded, memory-only download grant for the exact active
  main-frame URL and its observed redirect chain until its first download, completion, error, or
  expiry, so a slow authorized redirect cannot lose user intent or authorize unrelated content.
  Server-declared APK downloads continue through Gecko's external-response listener, and requests with a
  sanitized `.apk` filename always use the Android package MIME type.
- Treat Gecko delegate callbacks as stale-capable: bind downloads, file selection, runtime/content/media
  permissions, authentication and web prompts to the exact session plus navigation generation.
  Navigation, tab replacement, backgrounding and destruction cancel pending delivery exactly once.
- Keep private tab state memory-only and skip remote suggestions for private input.
- Keep pull-to-refresh state transient and scoped to the selected engine view. Gecko scroll metrics stay
  enabled only for the selected tab, or for every tab when Candy's page scrollbar needs them, so both
  browser engines use the same top-of-document admission rule without background-tab scroll IPC.
  Missing metrics fail closed. Offset the native refresh indicator below the top safe-drawing inset so it
  stays clear of display cutouts. Normal navigation does not show the pull indicator, and the existing
  menu reload remains the accessible non-gesture action.
  For Gecko, document top alone is insufficient: a GitHub-style issue dialog can still have content
  above its own scroll position. Dispatch each touch-down once through GeckoView's
  `onTouchEventForDetailResult`, blocking parent interception until both its asynchronous hit-test
  and a downward Move permit the pull. Keep delivering normal events while the Down hit-test is
  pending, since Gecko only retains one delayed detail callback per touch block. Query a downward
  Move after Down permits the pull, since a touchmove listener may claim the drag. Gecko can ignore
  an early Move inside its own touch slop; in that case ask once more on a later Move.
  Keep the gesture with Gecko when the touched scroll chain can scroll upward, the website consumes
  the drag, or CSS disallows vertical overscroll. Lock the initial scroll-chain decision for the
  stream; reaching the container top requires a fresh touch-down before a pull can refresh. Ignore delayed
  answers after Up, Cancel, a second pointer, a replacement stream/session or view detachment.
  Subsequent events use normal Gecko delivery; do not allocate a detail result on every Move.
  Gecko also honors `overflow:hidden` on the root document: reaching an inner dialog's top does
  not override that page-level lock. Tests for a permitted refresh use an unlocked root and retain
  separate root-locked, nested-scrolled and content-owned controls.
  Canceling a native pull hides its transient indicator and clears its captured refresh callback.
  An already accepted refresh remains active until the normal loading completion; cancellation
  does not reset that indicator or change its safe-area offsets.
  This additional engine admission is Gecko-specific; System WebView retains its existing contract.
  Full-page pull admission is the default. Instagram, TikTok and YouTube watch/Shorts pages retain
  the 160 dp top start zone to protect video gestures. Match the canonical HTTP(S) host first, then
  YouTube's exact watch/Shorts path; ignore query text and lookalike hosts. Update the restriction
  with the selected page. A gesture keeps the start-zone decision made on touch-down.
- Treat Android connectivity as a process-local observable effect. A default network counts as online
  only with both `NET_CAPABILITY_INTERNET` and `NET_CAPABILITY_VALIDATED`; close the registered callback
  with `BrowserController`. Do not issue Candy-owned probe requests or replace an already usable page
  solely because the network disconnects. Show the offline surface after a main-frame transport failure.
  Offline Candy Circuit board, score, combo, moves and best score remain UI-local and memory-only.
  The deterministic 4×4 rotation puzzle gives a round twelve moves; a circuit scores only when at least
  four tiles form a cycle through reciprocal edge connections. Extra open or dangling branches do not
  invalidate that cycle. Scoring replaces every participating tile with a different randomized tile,
  rejects refills that already contain a closed cycle, and grants one capped nonlinear move reward per
  scoring turn: two moves for 4–7 tiles, three for 8–11, five for 12–15, and nine for all 16;
  consecutive scoring turns add up to three combo moves, with ten moves as the per-turn cap. A
  player may rebuild and score the same circuit positions again after refill. The UI resolves a scored
  turn as one input-locked sequence: rotate the closing
  tile, pulse and dissolve the closed circuit, then fly the randomized refill tiles in with a stable
  stagger; score and move semantics update from the reducer result without waiting for motion. Open the
  puzzle immediately with no intermediate play prompt. If connectivity
  returns, keep game state and morph the offline pill into a polite **Back online** banner. Its button
  plays the page exit motion before performing the only retry. Load the exact failed URL when the engine
  has no matching committed history entry; retain normal reload semantics when history already points at
  the target, including committed HTTP failures such as 404.
- Treat a main-frame HTTP 404 as a committed response, not a failed navigation. System WebView reports it
  from `onReceivedHttpError`; Gecko's authenticated internal Privacy WebExtension reports the main-frame
  response status because GeckoView's session delegate exposes transport errors but not HTTP response
  codes. Bind response messages to the request's policy revision and navigation generation. Reject
  non-HTTP(S), out-of-range, stale-policy, and URL-mismatched response messages. Subresource
  failures never replace page content. Clear status on every new navigation.
- Keep private desktop-view domains memory-only; persist regular domains per profile only.
- Desktop view must present one coherent desktop identity: desktop user-agent text, Linux desktop
  client hints, and a 980-CSS-pixel layout viewport. Rewrite mobile viewport sizing only for
  configured registrable domains, preserve unrelated directives such as `viewport-fit`, and restore
  page defaults through the required reload when desktop view is disabled.
- System WebView enables wide-viewport and overview loading in both mobile and desktop modes.
  Mobile pages retain their authored viewport width and scale; legacy pages without a viewport
  directive can fit their wide layout to the screen. Returning from desktop mode does not disable
  this mobile viewport support.
- Keep private always-block-popup domains memory-only; persist regular domains per profile only.
- Keep `CREDENTIAL_MANAGER_QUERY_CANDIDATE_CREDENTIALS` and `CREDENTIAL_MANAGER_SET_ORIGIN`
  declared for GeckoView's credential integration and Candy's password Credential Manager bridge.
  Pending privileged-browser approval, Gecko hides `PublicKeyCredential` at document start only on
  `https://login.microsoftonline.com/` and its matching frames so Entra can offer another sign-in method.
  Other sites keep Gecko's native WebAuthn feature detection; their credential provider can still
  reject Candy. System WebView continues to use `WEB_AUTHENTICATION_SUPPORT_NONE`.
  Password Autofill and FedCM integration remain enabled. Regular HTTPS Gecko views expose
  native virtual Autofill nodes; private views do not. Android 13 and older use native Autofill
  instead of Candy's password Credential Manager save/select calls, because those calls cannot bind
  the website origin on those Android versions. FedCM prompts are unaffected. Developer options provide a default-off
  **Password manager on HTTP sites** override only with GeckoView on Android 14 or newer. Enabling it requires
  an explicit cleartext-HTTP warning confirmation. Once enabled, an
  explicit tap on an HTTP login field may open the default Android password manager for login
  selection. It never enables automatic HTTP filling, HTTP login saving, FedCM, passkeys, private
  tabs, Link Peek or external-link previews. Android System WebView exposes no public API for this
  insecure-origin exception, so the same setting is visible but disabled and explains that HTTPS or
  GeckoView is required. Credential providers may still reject Candy or an HTTP origin independently.
  Login save/select and FedCM callbacks carry a tab, profile, session, origin and navigation identity
  and deny stale, private or cross-origin work.
  `MainActivity` binds Gecko's process-owned `GeckoRuntime.ActivityDelegate` to a lifecycle-scoped
  Activity Result launcher, retained for re-enabling WebAuthn after approval. A successful
  provider result may carry no `Intent` payload; Candy buffers it until the same Activity has resumed
  and the initiating tab, engine session and navigation generation are still current. While the provider
  owns the foreground, immediate background-retention policy protects that initiating tab. Destroying
  the Activity removes only its own delegate and rejects an unfinished request. Private tabs receive
  the same lifecycle protection without persisting credential or tab state. GeckoView 155's
  related-origin WebAuthn prompt remains on its default-deny path until Candy has a separately
  validated user-consent contract for cross-origin credential relationships.
  GeckoView 155 includes Mozilla's duplicate Credential Manager callback guard from bug 2008413;
  Candy still keeps each result bound to the exact Activity delegate and request generation.
  Candy stores no credential database and logs no credential values. Ship AndroidX Credential Manager
  in both distributions and its Google Password Manager fallback only in Full. Providers must
  separately trust Candy's package and release signing certificate in their privileged-browser
  allowlist. Provider storage is origin-scoped by Android, not partitioned by Candy profile.
- Handle HTTP authentication through Gecko's prompt delegate on the main thread. Keep entered
  credentials out of app storage and logs. Cancel a pending challenge when its tab, session,
  navigation, selection, or activity lifetime becomes stale. Validate the challenge against the
  current top-level origin; cleartext HTTP prompts warn that credentials can be exposed.
- Never register Topping handlers on private or Link Peek engine sessions. Topping source is global
  regular-browser configuration, not private session state.
- Apply desktop identity to the target Gecko session before controller-owned navigation or history
  traversal. Never replay a committed navigation or convert POST to GET. Reload matching open tabs
  only when the user explicitly changes the domain preference.
- Keep the engine view's measured frame stable at the full window while pages scroll.
  A selected Gecko tab's first navigation waits until its renderer view is attached, measured and
  has received the current native insets. This preserves author `initial-scale` viewport directives
  on the first load; background sessions and later navigations keep their existing load behavior.
  Both engines use `GeckoViewInsetRules` with native CSS safe-area delivery enabled and the
  [shared Candy Edge prototype](#current-candy-edge-prototype). Gecko's content bridge and
  System WebView's synchronous `SystemWebViewSafeAreaScript` install the same prototype and Reddit
  helper from `candy_privacy/`. System WebView no longer installs `WebContentTopInsetScript`.
  The shared prototype protects body flow and bounded fixed/sticky anchors, preserves existing
  cover-page protection, and reports native top-header fallback and status-bar backdrop with the
  current navigation generation and policy revision. The System WebView bridge bounds its CSS
  policy inset by the current layout's top inset and sets it to zero while a native top margin owns
  that edge. `SystemWebViewHost` clamps every Android `dispatchApplyWindowInsets` and
  `onApplyWindowInsets` delivery before provider code observes it. `SystemWebViewSafeAreaRules`
  enables native CSS safe-area delivery only for a known provider milestone of at least 144.
  Older or unrecognized providers receive zero renderer safe-area insets from their first delivery,
  while the shared CSS policy still receives the actual layout/policy top inset. Because that CSS
  protects only the top edge, `SystemWebViewSafeAreaRules.withNativeCutoutMargins` preserves actual
  side/bottom `displayCutout()` edges in native margins for those legacy providers; it does not add
  a general navigation-bar bottom margin. Fullscreen and Compose safe-drawing hosts retain their
  existing ownership and receive no extra margins. This avoids stale native `env()` values when Force safe area activates; WebView 133 can retain a previous cutout
  inset after the platform cutout becomes null. No synthetic zero cutout is introduced. Modern
  native `env()` values remain available subject to the same layout exclusions and authoritative
  where the page already keeps cover content below the safe area.
  Native top-header activation and removal set the final engine margin immediately, then ease the
  previous top edge into place with a temporary visual offset. The renderer receives its final
  viewport in one layout pass. Fullscreen, safe-drawing hosts, forced fallbacks and changed system
  insets always snap. The explicit per-site **Force safe area** override retains native margins.
  GeckoView always keeps its default SurfaceView backend so frames reach Android's compositor
  directly. Android 17 and newer apply Frosted blur through a rounded native SurfaceView region;
  Android 13 through 16 keep the translucent glass treatment without website blur.
  PiP, clipping and tab motion preserve the same browser host, GeckoView, surface, display and
  session. The static status-bar overlay remains outside the renderer and keeps system icons legible.
- Read page-scroll metrics through the engine port. The optional `BrowserScrollBar` observes them
  at up to 60 Hz without replacing the independently rate-limited pill-collapse scroll path and is absent in
  fullscreen/video-only mode. While held, its thumb follows the local drag position without
  waiting for the engine to report the new offset. System WebView disables its native vertical
  indicator via the view API. Gecko uses a removable USER-origin style on the top-level HTTP(S)
  viewport only while Candy's scrollbar setting is on. CSS cannot target only the root vertical
  indicator here, so any horizontal root indicator is also hidden; horizontal scrolling, nested
  scroll containers, and author declarations are untouched. Gecko's device-pixel-scaled document
  metrics update only the scrollbar;
  they never enter the renderer-coordinate pill-collapse direction reducer.
- The pill-collapse dispatcher defaults to optimized mode: 30 updates per second, stepping down to
  15 only after sustained slow UI frames measured while scrolling. Developer options
  can instead select fixed 120, 60, 30 or 15 Hz caps. The adaptive tier is session-only and is not persisted.
- Keep page touch streams and native fling physics in GeckoView. Compose parents must not cancel
  an active page gesture while arbitrating AndroidView input. No Chromium-specific reverse-fling
  workaround runs in the Gecko renderer. Android window-focus loss, engine deactivation and view
  detachment are terminal boundaries: if the platform omitted a final touch event, Candy sends one
  synthetic `ACTION_CANCEL` to Gecko before rejecting background content-menu callbacks.
- Add pure policy beside the owning package; leave `BrowserController` as integration wiring.

## Shared CSS safe-area controls

### Current Candy Edge prototype

Gecko's experimental host manifest and System WebView's document-start bridge select the same
`candy_privacy/content_safe_area_prototype.js` and `content_safe_area_reddit.js` assets. The larger
Gecko `content_safe_area.js` classifier remains in source but is not selected; both classifiers must
not run together. The legacy `WebContentTopInsetScript` is not installed by either normal engine.
This prototype is not a universal layout-compatibility guarantee.

| Engine boundary | Inset and lifecycle contract |
| --- | --- |
| GeckoView | Native safe-area values remain available through CSS `env(safe-area-inset-*)`; the content bridge provides the shared policy and validates native reports |
| System WebView | `SystemWebViewSafeAreaScript` synchronously provides normalized shared settings, navigation generation and revision. Its CSS policy top inset is bounded by the current layout/policy inset and cleared for a native top margin; fallback and backdrop reports return through the same native bridge. `SystemWebViewHost` clamps every `dispatchApplyWindowInsets` and `onApplyWindowInsets` delivery before provider code, so framework traversals cannot restore an inset already owned by native margins |
| Modern / older WebView | `SystemWebViewSafeAreaRules` gates native CSS delivery at a known WebView milestone of at least 144, matching Android's documented full `systemBars()` / `displayCutout()` support. Older or unrecognized versions receive zero renderer safe areas from the first dispatch while the shared CSS retains the actual layout/policy top inset. This prevents stale cutout `env()` values after Force safe area on WebView 133. Legacy CSS protects only the top, so actual side/bottom cutout edges retain native margins through `withNativeCutoutMargins`; navigation-bar bottom alone adds none. Fullscreen and safe-drawing hosts keep their existing ownership without extra margins. Modern cover pages preserve existing native `env()` protection; no synthetic zero cutout is used |
| Explicit keyboard content resize (System WebView) | With a modern provider, read the viewport meta declaration on visible HTTP(S) main-document commit and when the native input connection opens, so a page can opt in after first paint. For explicit `interactive-widget=resizes-content` in a normal browser host, reserve the visible IME height in the native WebView margin and consume that IME inset before provider dispatch. This resizes the layout viewport once instead of letting the visual viewport pan over a full-height app shell. Navigation resets the decision; dismissal restores the normal margin. Other documents and hosts, GeckoView, and legacy WebView handling are unchanged. Neither DOM mutations nor keyboard animation frames trigger reads. |
| Native exclusions | Fullscreen, Compose safe-drawing hosts, Link Peek and native fallback margins retain their existing duplicate-inset exclusions |

WebView's version-dependent native inset behavior is described in
[Android's window-insets documentation](https://developer.android.com/develop/ui/views/layout/webapps/understand-window-insets).

| Rule | Prototype behavior |
| --- | --- |
| Inset source | Existing native policy inset divided by device-pixel ratio, exposed as `--candy-safe-area-inset-top` |
| Automatic native top protection | After stylesheets are ready and the bounded body, header, selector and element corrections have completed, inspect at most the configured initial element budget for visible text rectangles and interactive controls intersecting the status-bar band. Wait for relevant `top` transitions, up to three seconds, before deciding. Hit-testing excludes covered content; backgrounds alone do not trigger a fallback. A root-absolute control on a non-cover page receives its CSS correction during normal discovery. Only content still unsafe after correction requests the animated native top margin. Check at document readiness/load, existing cover-layout rechecks and coalesced additions during the first three seconds after DOM readiness. Cover pages wait for native CSS `env()` delivery, or the existing three-second deadline, before making a session decision. Ordinary scrolled flow is excluded; fixed/sticky content remains eligible. The bounded scan is best-effort and does not inspect every shadow root or later DOM update. |
| `viewport-fit=cover` | Inspect visible fixed/sticky semantic headers, the first 64 body elements, and a short normal-flow chain. Preserve top positions and padding already at or beyond the native inset; apply missing body/header top protection when visible content enters the top safe band. Recheck relevant author DOM/style and viewport-meta changes, and watch native `env(safe-area-inset-top)` delivery for at most three seconds after configuration so late renderer insets cannot leave a duplicate offset. Skip predeclared selectors, CSS-source cloning and native top-header fallback on cover pages. Both engines retain native `env(safe-area-inset-*)` delivery where supported. Reddit's scoped component helper remains active. This top-edge geometric check cannot prove protection for every hidden or later-activated layout. |
| Cover recheck continuity | Read the author layout with Candy's stylesheets temporarily disabled and restore them in the same task. A changed DOM/class revision with an unchanged effective policy keeps existing stylesheet, rule and marker ownership; recheck newly needed body protection, semantic headers and status-bar backdrop without an asynchronous teardown/rebuild. Actual policy, inset, navigation-generation and active-protection changes retain the normal reset lifecycle. REWE reproduction and checks: [`../audits/issue-278-cover-header-jumping.md`](../audits/issue-278-cover-header-jumping.md) |
| Cover shell reveal | If a top-level normal-flow shell removes its HTML `hidden` attribute and exposes a semantic header in the status-bar band while CSS protection is inactive, run the existing cover classifier once per route in the same mutation task. Reuse its body-flow policy for the first revealed frame. Unrelated or deep reveals do not start a scan; modal, fixed, sticky and absolute content keeps its existing rules. No new observer, polling, or scroll work. |
| Cover body scroll lock | Within the existing changed-element setting and trusted-interaction window, a body class/style mutation classifies the body once per bounded mutation batch before the next paint. A newly fixed body receives the existing top-protection policy immediately, so its sticky header does not lose its visible inset while waiting for the debounced descendant worker. Body padding, negative-top preservation and author-safe child checks retain their existing rules. |
| Cover parser-time header | While the document is loading, body protection synchronously runs the existing bounded semantic-header classifier. SVG-first header flow still receives no body padding, but its sticky/fixed header is protected synchronously once the document's native policy is ready. Loading passes do not latch completed semantic discovery, so later parser content and CSS remain eligible. A loading body/header class or style change rechecks Cover protection immediately; settled documents retain the quiet-period worker. Native configuration must already be ready; this does not invent an inset before native delivery. |
| Normal page flow | A per-document stylesheet raises body top padding to at least the inset; larger initial padding is preserved |
| Gecko user-origin conflict | For non-cover pages, after body protection and at document readiness/load, Gecko checks the computed body padding immediately and at most three times over 1.5 seconds. A body border-box resize also rechecks the retained target at most once per 500 ms, after 300 ms of scroll quiet and only in a visible document; foregrounding starts a fresh bounded check. This includes later extension changes that alter body dimensions. If a stronger rule suppresses Candy's target, the privacy host inserts a narrowly scoped user-origin rule for the marked body using that target, including larger original padding. The native overlap check waits for the installation result before measuring the corrected body. Policy changes and body replacement restore the marker and inline variable and disconnect the observer. The check does not identify the extension or detect every later stylesheet change; it does not run a permanent polling loop. Cover pages retain their existing author-layout measurements and do not use this fallback. |
| Clipped viewport-height apps | During bounded DOM discovery on non-cover pages, a full-width normal-flow app with hidden/clipped overflow, viewport height and an inset-shifted top requests the existing native top fallback when a clipping ancestor ends at the viewport bottom. Inspect at most four ancestors and require reaching the body. The native margin replaces CSS padding so `100dvh` layouts, including the Škoda configurator's nested scroller and footer, fit the available viewport. Fitting percentage-height apps and ordinary scrolling documents retain CSS protection. |
| Semantic top header | Visible viewport-wide fixed/sticky headers receive the existing CSS top correction before a bounded content check can request a native margin. A `top` transition settles before the check; fixed headers can also be rechecked after meaningful scrolling. Reddit discovery prioritizes its known `reddit-header-small`, `reddit-header-large`, and `shreddit-header` hosts. When a native margin is needed, Candy paints the status-bar sibling with the active `theme-color`, then the resolved opaque header/page background, and selects contrasting status icons. The shared engine policy keeps appearance reporting active after native geometry replaces CSS protection, including remembered hosts. Theme metadata/media and mutations on the bounded top-paint anchor/ancestor chain refresh only color and icon contrast, without rediscovering safe-area geometry or polling. Navigation/revision checks isolate the result from other documents. |
| Status-bar backdrop for protected headers | During document/header discovery, a viewport-wide fixed or sticky semantic header anchored to the top safe inset and an opaque active `theme-color` request a solid status-bar backdrop. At most 24 cached header/ancestor styles are checked in one discovery pass; recent additions take priority, and Reddit's open component roots report structural header changes. Repeated class states are ignored; changed states and Cover layout changes are coalesced after 150 ms. Scrolling never requests backdrop work. The backdrop only paints Candy's status-bar sibling, covering the full top safe-drawing band when solid (including a taller display cutout); it does not alter the engine viewport, CSS inset, or native top margin. The report is revision/navigation-validated and cleared on navigation or tab removal. Theme metadata and media-query changes update or clear the color. Pages without a valid theme color keep the normal status-bar treatment. |
| Other fixed / sticky | Bounded per-element stylesheet rules apply `originalTop + inset` to discovered nonnegative finite resolved CSS-pixel tops. Negative tops retain author geometry by default; the developer **Add inset to negative top values** switch restores addition. Fixed boxes extending into the lower half of the viewport are excluded because CSSOM can resolve an undeclared top on a bottom-anchored box; no positioned-element padding or inline top is added |
| Native dialogs and nested sticky rows | A full-screen fixed HTML dialog gets its top offset and available height together on open. Closing releases both. Rows that stick inside a fixed dialog's scrollport retain their author offsets, including when a cloned selector would shift them a second time. |
| Unmarked panels | A trusted click or focus checks the active control through up to eight open shadow roots and three points along the top edge on the next frame. A trusted transform or translate transition during the interaction window can also reveal a fixed panel before hit testing reaches it. Opening panels must be tall, side-aligned and at least half the viewport wide. A panel inside the page header can receive its own correction. No scroll listener is needed. |
| Focused toolbar suggestions | A fixed child of a fixed toolbar can still be anchored to the viewport. If it covers the focused input and starts at the toolbar’s original bottom, align it with the corrected bottom. Check only a known, Candy-shifted toolbar on activation or a local change while waiting for suggestions, not on scroll. If a pressed suggestion blurs the field, keep it still through the click. Release on blur, detachment, fullscreen or policy reset. |
| Sliding checkbox menus | A trusted change to a checkbox with `aria-haspopup="true"` or `"menu"` checks up to four following siblings for a fixed, scrollable panel. Before a drawer slides into view, its first normal-flow control can already receive protection through panel padding. The drawer must span at least half the viewport width, less than the full width and at least 75% of the height. Account for a negative first-row margin without converting an existing scroll offset into extra padding. |
| Full-viewport fixed modal | A fixed box with top and bottom at zero and geometry covering the viewport may receive the top inset while retaining bottom zero. A fixed full-viewport overlay containing a full-viewport dialog instead gives its border-box content top padding and lifts bounded absolute buttons in its first header below the inset, leaving the overlay behind the status bar. This covers ReactModal-style portals whose dialog is absolutely positioned and centered with a transform. Narrow dialogs, scrims, and bottom-anchored navigation retain their geometry. At startup and after DOM insertion, bounded candidates with an inline full-viewport inset or modal/dialog hint bypass the click gate; they are checked in the cooperative worker. Tracked boxes are rechecked when their class, style, or content changes, so hidden modals and drawers release protection. Cover pages still preserve author padding or child content already below the safe area and recheck when a tracked modal disappears. A nameless full-screen overlay with unsafe child content may be indistinguishable from a modal; named scrims and backdrops without a full-viewport dialog child are excluded. |
| Side navigation drawers | Track up to eight tall fixed `aside`, `nav`, `[role=navigation]`, `.sidebar[data-expanded]` or inferred panels. Inspect at most 64 descendants for normal-flow controls in the status-bar band. Side-aligned menus keep their background and receive top padding, including while translated horizontally offscreen. Content-box panels also get a height limit to keep the last row visible. Expanded sidebars keep their bottom anchor and receive a top offset. Preserve existing safe padding and absolute or fixed controls. Changes to the panel, ancestors or contents coalesce into local checks at least 50 ms apart. A settled or cancelled transition can request one follow-up per change. Cover pages retain this discovery. Detachment, navigation and disabling clear the listeners and rules. |
| Predeclared selectors | Initial and event-driven CSS-source scans protect full selectors with literal `fixed`/`sticky` and a finite pixel `top` in the same CSS declaration block, even before any element matches that state. Split top/position declarations and competing inset declarations disqualify same-selector clones. Other scanned top/position/inset selectors become zero-specificity exclusions, so overlapping matches use the bounded DOM path and its resolved author styles instead of a clone that would override the real cascade. Ambiguous pseudo-element selectors retain authored geometry. Conflict exclusions share the 32-KiB selector-text budget. Negative declarations participate in same-selector source precedence but receive no protection rule unless the developer switch is on. Fixed selectors with a bottom anchor or inset shorthand require element geometry and stay on the bounded element path. |
| Selector ownership | Elements matching a protected selector do not receive a second element-level top addition. A refreshed known header receives its own author-top rule and a zero-specificity selector exclusion, so late selector builds cannot overwrite that correction. Body padding and unmatched element protection remain separate. Reddit keeps its scoped component ownership. |
| Removed-node ownership | Child-list removals sweep bounded ownership metadata even outside the interaction/discovery window. Disconnected rule owners, negative-top markers, candidates and stylesheet sources are released without style or rectangle reads. Reddit component layers and observers also release detached roots after the structural discovery budget is exhausted; a removed header must not root an obsolete SPA subtree. |
| Separate search bars | Initial discovery prioritizes search landmarks and search inputs over ordinary text fields in forms. It checks up to eight controls and at most 24 elements along their ancestor paths. A fixed bar at the top keeps its offset even when first shown during a scroll. This check alone never nominates the bar for a persistent theme-color backdrop. |
| Sliding headers | A known wide, fixed header at top zero uses the visible fraction of its height to scale its inset during a transform or translate transition. A reversal follows the new transition. Only that header is measured on animation frames. The native fallback check waits for a moving header or drawer to settle. Releasing a Candy offset finishes only the top transition caused by that release. |
| Known header top changes | Retain at most eight semantic or header-hinted candidates. Actual `class`, `style`, or `hidden` changes on a candidate or its ancestors mark affected headers without a trusted-click requirement. Repeated attribute states are ignored. A deduplicated queue rechecks up to the smaller of eight and the configured element batch limit, with at least 50 ms between passes; pending work survives scroll cancellation and does not delay other ready worker tasks. Each pass snapshots primitive author styles with both Candy top sheets disabled once, then replaces only changed top declarations. Positive tops use the current author top plus one inset; static, unresolved, bottom-anchored and hidden negative states release unneeded top protection. Detached candidates release owned markers and free cache slots. Disable, policy and navigation-generation resets clear the queue and overrides. The browser's synchronous style flush may exceed the cooperative time budget; the candidate count remains bounded. |
| Sticky-header feedback | If a known, viewport-wide sticky header repeatedly drops an offset provided by Candy at the same scroll position, hand top-inset ownership to the existing native fallback for that document. This breaks feedback from page-owned intersection sentinels. Uses the existing bounded header worker, adds no scroll observer or site rule, and keeps normal sticky transitions in CSS. |
| Header stylesheet / viewport signals | Stylesheet loads and observed source edits, additions or removals queue cached headers; resize/inset configuration uses the same cache or existing reset lifecycle. New/replaced headers use existing bounded discovery. No resource-response listener, network polling or additional DOM-wide observer is added. Product text changes, ordinary image loads and unrelated data responses do not request a header-top pass; an actual relevant DOM/style change still can. CSS-source discovery retains its existing independent limits. |
| Retained anchors | Outside the known-header path, existing rule identities are checked before reading computed style; normal nonnegative author inline resets retain the rule. With negative-top addition off, actual class changes, negative/unresolved inline tops and inline-top removal check up to 16 affected cached or selector-owned targets outside the interaction gate. Ancestor class changes include bounded cached descendants; newly inserted selector matches get a bounded depth-two check. Candy's two top stylesheets are disabled only during synchronous author-top reads. Negative targets release element-top protection and receive a zero-specificity selector exclusion; returning to a nonnegative top restores protection. Repeated unchanged states and ordinary scroll do not perform these reads. Unsupported/opaque CSS, unobserved layout changes and targets beyond these limits remain best-effort. Reddit's separate component rules retain their existing scoped behavior. |
| Amazon.in sticky toolbar states | On amazon.in and its subdomains, non-cover pages seed `:root .s-mobile-toolbar-sticky` with one inset top and the more specific `.s-mobile-toolbar-sticky.s-mobile-toolbar-offscreen` state with `top: 0px !important`. The hidden state retains the author’s `translateY(-100%)` behavior so no toolbar remainder enters the status-bar band. Both rules share the authored-negative-top exclusion, enable/inset/cleanup lifecycle and selector ownership; class switching uses CSS matching without new scroll callbacks or scans. The same shared rules run on Gecko and System WebView |
| DOM fullscreen | The fullscreen root and its descendants do not acquire per-element top-header rules. Entering fullscreen releases only their owned top declarations. On exit, the bounded former subtree is rechecked: inline players regain authored geometry, while still-fixed surfaces receive their original top plus one inset. Author inline styles and unrelated protections stay intact. |
| Other top values | Literal `auto` and unresolved values are not changed. Negative resolved CSS-pixel values are preserved by default; only explicit developer opt-in adds the inset. Nonnegative and above-inset tops remain included subject to the lower-half fixed-box guard. The switch defaults off, persists globally, resets with the shared defaults and rebuilds active protection when changed. |
| Initial discovery | Observe an existing root immediately. If the root is absent, check the parsed body and available semantic headers at the first animation frame or DOM readiness. Once native policy and page styles are ready, check semantic headers in the same task as initial configuration or DOM readiness. Parser insertions share a bounded DOM pass at readiness. Native overlap verification reads computed style only for boxes that intersect the top band. At most eight semantic candidates, 32 cached candidate/ancestor identities and eight fixed-header proofs are retained. |
| CSS transitions on inset changes | Compare the element's animations before and after a correction. Finish only new transitions on properties owned by Candy, preserving existing animations and horizontal drawer motion. Repeat this check around author-style measurements for tracked body, header and drawer rules so a moving value cannot be counted as extra page spacing. |
| Later discovery | DOM subtrees retain trusted click/drop gates. During the initial content-check window, newly added subtrees also receive bounded top correction before the native overlap check. Relevant semantic additions/class changes, trusted clicks and stylesheet loads also request the bounded semantic check, allowing late SPA hydration without a reload. Changes affecting cached headers use their local top queue instead of another semantic document query. CSS-source changes retain their separate queue without an interaction requirement. |
| Late interactive top banner | The existing bounded addition worker also remembers up to eight recently inserted semantic headers and rechecks their ancestor visibility changes. Without requiring a click, it protects a visible, viewport-wide top-fixed ancestor only when a visible interactive header control enters the top inset. Narrow panels, bottom-anchored surfaces, hidden banners and controls already below the inset retain their layout. Removing the banner releases its owned rule. |
| External-link previews | The transient session accepts current-generation native header and emergency top fallback reports, removes duplicate CSS correction, and applies the same native renderer inset ownership as regular tabs. New documents and same-document routes advance a separate navigation generation and restore any session-remembered host; stale reports cannot alter the replacement page. |
| Same-document routes | A same-document URL change while loading stays false starts a new safe-area generation even when the document remains alive. Candy clears the previous route's top-header report and status-bar backdrop, restores any session-remembered host, then republishes the policy. Once styles are available, the prototype reapplies body and semantic header geometry in the same task as the route change. It rechecks an unchanged `viewport-fit=cover` declaration and keeps the root inset available to component styles even when the page already protects its flow. During the next two seconds, ordinary element moves in the document or Reddit's observed open component roots can request at most three debounced cover rechecks; these are mutation-driven and never triggered by scrolling. Title-only state changes retain the current generation. |
| Foreground tab policy updates | Changing the selected tab toggles scroll-metrics reporting and advances the delivery revision. Revision-only updates retain the existing CSS layers, markers, discovery work and layout. Cached native header fallback and status-bar backdrop reports (including a clear) are replayed with current revision/navigation freshness. Navigation, inset, enable and actual safe-area settings changes still rebuild the affected protection. |
| Domain changes | Automatic native fallbacks retain the top margin and last reported header appearance in memory per host, profile and private mode. A reload or a return to the same host can reuse that appearance while the margin suppresses CSS discovery. Current page reports take precedence. Explicitly forced protection ignores the cached color. Private entries expire with the private session. A host change clears document reports and advances their generation. Keep the outgoing margin until Gecko paints the new page or WebView reports visible content. A completed Gecko navigation can also release the margin once content is presented. |
| Scroll | Only pages with active Candy safe-area protection register scroll listeners. Their handler pauses initial DOM work, cancels interaction-driven work and selector discovery, and advances a generation; non-cover pages may verify cached fixed-header candidates after at least 150 ms of quiet. Initial DOM corrections resume after scroll quiet; if a pending fallback check loses its initial selector scan, that bounded work is retried before the check runs. An already-pending semantic header check and dirty known-header top checks also survive; the latter retain their 50-ms rate limit. Cover pages already handling their own safe area have no scroll listener. The scroll handler itself performs no style, geometry or selector reads. |
| Viewport resize | CSS follows the viewport during a keyboard animation. The document and header recheck runs once after the configured mutation debounce period. Native policy changes apply immediately. |
| Settings | Existing enable, DOM mutation/interaction, batch and resize controls remain; CSS sources reuse worker batch/time limits with fixed prototype source limits; only post-load sources use the 500-ms cooldown |
| Native / privacy | The outer host remains full-window. Native top margins and renderer insets have one owner; automatic host decisions are memory-only and isolated by profile and private mode. Individual reports remain navigation- and revision-validated. |
| Reddit component exception | `content_safe_area_reddit.js` supplies scoped app-flow/header rules in the document and observed open component roots, including `reddit-header-small`, `reddit-header-large`, and `shreddit-header`. The search panel uses its exported `::part(panel)` for top padding. The small header and drawer use Reddit’s own top and height variables. All use the larger of `env(safe-area-inset-top)` and Candy’s inset. Scrolling requires no script measurements. |
| Arogga fixed-header spacer | On arogga.com and www.arogga.com, an empty direct-body spacer following the fixed full-width header reserves the same top inset only while Candy offsets that header on a cover page. Both changes use the existing stylesheet and ownership marker, without extra DOM reads, observers, or scroll work. |

This iteration uses persistent author-origin CSS with event-driven known-header refreshes. Each
document owns separate element and selector stylesheets and bounded element markers. Rules persist while that document and
their matching elements remain; disable/configuration changes remove the prototype's rules and
markers without restoring over the page's newer inline top or padding. Existing discovery gates
remain: an unrelated replacement element is not automatically protected merely because its
predecessor was protected. No 500-ms background DOM scan is introduced.

The selector experiment protects predeclared class-driven states: when scrolling adds a persistent
header class, the engine applies the matching CSS rule without a new Candy style/geometry measurement.
New elements matching an admitted selector also inherit protection without discovery. A simple
`#id.class` anchor can ignore a plain, normal `#id` static/auto default it necessarily outranks.
Conditional rules and other possible cascade conflicts still block clones. A separate logical
inset that can map to the physical top keeps the document on the original conservative policy. The initial
CSS scan and any bounded reconciliation alternate with element discovery in the same cooperative worker;
ordinary scroll does not initiate scanning or selector classification.

When a document-start script runs before the root exists, Candy waits until the first animation
frame or DOM readiness, whichever comes first, to attach the observer and check the parsed body.
This skips per-node callbacks during the initial parser burst. With a root already present,
Candy protects the body as soon as the active policy and body are available, subject to pending
stylesheets. Body protection created while loading has one
synchronous author-padding refresh when the DOM becomes interactive; only its own padding
declaration is temporarily removed for that read and immediately replaced with the greater of
author padding and the inset. This preserves larger author padding without a yielded unprotected
frame. It is not a guarantee against layout shifts caused by later author CSS or delayed native
policy delivery, and does not introduce recurring body measurements.

The CSS-source queue registers at most 128 stylesheet identities, visits at most 4,096 rules per
source version, and caps the configuration epoch at 65,536 rule visits, 4,096 source events and
131,072 cooperative CSS work steps. Unsupported entries consume these budgets. It admits at
most 256 distinct selectors, at most 2,048 characters per selector and 32,768 characters in the
combined ownership matcher, including conflict exclusions. Conflict collection is independent of
the smaller configured output-rule cap. A truncated conflict inventory cannot prove a clone safe,
so exhausted source/selector budgets withdraw selector clones while bounded DOM protection remains.
The configured total protection-rule cap also applies. Source top
importance is retained when choosing between eligible rules with exactly the same selector;
accepted protection declarations themselves are important. Element and selector rules share the
configured protection cap, with one slot reserved for body protection. Body protection is processed
before the initial CSS queue. Exhausted budgets or scroll cancellation can leave coverage partial;
only a pending initial overlap check retries a scan interrupted by scrolling.

Initial sources come from `document.styleSheets`; source insertions/removals, text changes and
`href`/`rel`/`media`/`disabled` attributes enqueue only the affected source. Link `load` events
capture newly available sheets. Sources recognized before full load are queued immediately;
initial discovery also shortens a previously delayed pending deadline. Post-load sources are
deduplicated and wait 500 ms from their first queued event; further changes do not indefinitely
postpone that deadline. There is no
periodic polling or background full-DOM repair. Changes arriving without CSS-source events do not
start this queue merely because a positioned element changes class while scrolling.

Captured source candidates are combined in current stylesheet order. A replacement selector sheet
is built with inactive media; only a completed replacement becomes active. Canceled staging work
does not remove the last committed protection. Source updates replace captured top values, never
read Candy-adjusted computed tops or repeatedly add the inset. Candy's own active/staging sources
are excluded from ingestion. The existing manual probe can export aggregate source counters only;
it does not trigger processing or add style/geometry reads.

Validated selector rules are also stored as the staging style element's text before activation.
Gecko rebuilds a style element's sheet after media-attribute changes or detach/rebind; empty text
would discard CSSOM-only insertions. Persisting canonical text retains the rules during this swap,
and committed rule references are refreshed. This adds bounded text preparation/parsing, not
scroll-driven work. Original Page Source remains distinct from the live injected style element.

Only plain loaded stylesheets and ordinary complete selector rules produce clones.
Grouping contexts (`@media`, `@supports`, `@layer`) and nontrivial sheet media are traversed only
for possible conflict selectors, without evaluating their conditions; nested rules consume the same
source/work budgets and at most 16 grouping levels. Unrelated passive selectors remain eligible.
Imports and keyframes remain unsupported. Unresolved CSS nesting marks the conflict inventory
incomplete. Split position/top declarations and non-pixel top expressions are recorded as conflicts;
they never produce their own protection clone.
Inaccessible cross-origin `cssRules` are skipped without fetching a second copy of page CSS.
Direct `insertRule`/`deleteRule`/`replace`/`replaceSync` edits without DOM source events, adopted
stylesheets and shadow-tree sources are not monitored; no page-world API hooks are installed.

The maintained known-site rule set contains an Amazon.de exception:
`:root #btf-sub-nav-top-navigation-bar.persistent-header` receives
`top: calc(0px + var(--candy-safe-area-inset-top)) !important` in the early owned layer.
Only amazon.de and its subdomains match. The rule protects the observed zero-top header as soon as
its class activates, regardless of external stylesheet accessibility or inline normal resets;
`:root` raises specificity above the observed author-important selector. It reserves one rule
slot, prevents duplicate element-top protection and follows the same enable/inset/cleanup lifecycle.
There is no extra observer, network request, scroll scan or separate per-site setting.
Source-discovery, opaque-CSS and LINK-race experiments are not included in this smaller follow-up.

Amazon.in and its subdomains seed a separate non-cover toolbar-state pair in the same shared
layer. `:root .s-mobile-toolbar-sticky` receives one inset top; the more specific
`:root .s-mobile-toolbar-sticky.s-mobile-toolbar-offscreen` receives `top: 0px !important`.
Amazon hides that toolbar with `translateY(-100%)`, so keeping an inset top while hidden would
leave an inset-sized remainder in the status-bar band. The hidden rule preserves the original
zero-top hiding anchor without changing the authored transform. Both declarations use the same
negative-top exclusion and prevent duplicate generic element-top protection. Gecko and System
WebView apply the class-state change through CSS matching; no extra scroll callback, observer or
scan is introduced. Cover pages retain their existing shared-policy exclusions.

For google.com/google.de and their subdomains, the observed absolute compact-menu container
`:root #navd` and expanded-search state `:root #tsf .A7Yvie.emcav` receive the same early important
zero-top-plus-inset rule. The menu rule moves its hamburger below the status bar without shifting
unrelated page flow. The stylesheet also exists before a later focus changes the search container
from static to fixed; browser selector matching supplies protection without a delayed Candy repair.
The rules reserve slots and skip duplicate element protection, using the same
enable/inset/cleanup lifecycle. Other Google layout variants are not inferred.

For reddit.com and its subdomains, `content_safe_area_reddit.js` owns one stylesheet per relevant
scope: document rules are restricted to `shreddit-app`; open app roots receive local rules and
open `reddit-header-small`, `reddit-header-large`, or `shreddit-header` roots receive host-relative
rules. The app gets its author `--page-y-padding` plus the greater of renderer and Candy inset as
top padding, rather than adding the inset later at `.main-container`. Fixed Reddit header variants
get inset top; each `.relative` variant subtracts the author page-padding reserve from its top
offset. Its internal `header` gets inset top padding
only while the host has `hidden-by-scroll`. Observed Reddit layouts put the target nodes in light
DOM despite owning additional open shadow roots, so document and shadow scopes remain distinct.
The app-level flow reserve also moves the normal-flow subreddit banner below the header;
no additional banner margin duplicates this reserve. A live r/pcmasterrace fixed-header layout
confirmed unchanged first-content position and a normally scrolling banner. A live home-page
relative-header variant with zero author page-padding retained the same safe header position.
Absolute banners and relative headers with nonzero author page-padding remain manual checks.

When an actual protected app exists, the prototype retains author body padding
without adding another Candy body inset, including before `.main-container` appears. If app coverage
disappears, general body-inset protection returns. Each handoff removes only Candy's body-padding
declaration before reading and
republishing in the same task; no cumulative inset is captured. Known Reddit header hosts also
skip generic element-top addition, and the helper's styles are excluded from CSS-source ingestion.

Initial/configuration, DOM-ready/load and custom-element-definition events synchronize only the
named components. Direct child-list observers on component roots and their immediate containers
coalesce structural changes; no attributes or feed-wide subtree observation is installed by the
helper. `hidden-by-scroll` uses ordinary selector matching, with no Candy scroll callback or
computed-style/geometry read. Limits are eight owned sheets, sixteen direct observers and 256
coalesced structural tasks per enable epoch; named selector queries are not an exhaustive DOM
budget proof. Closed roots, deeply nested unobserved replacements and roots attached without a
definition/structural event remain limitations. Disable removes only the helper's styles, observers
and pending task. There is no page-world `attachShadow` hook, polling or network request.

Same-block declarations
are candidates, not a general proof of the final cascade. Within the scanned source budget,
split declarations and overlapping selectors exclude ambiguous matches from cloned rules;
bounded element discovery uses their resolved author geometry. Unvisited conflicting states keep
their authored geometry until admitted by the existing discovery gates. Inline-important and other stronger
rules remain boundaries. Real Amazon CDN accessibility and product-state coverage require separate
manual verification, not inference from the synthetic class-switch regression.

The stylesheet uses `!important`, which overrides normal inline declarations, but author inline
`!important` and stronger competing author-important selectors can still win. This is not a
user-origin stylesheet or a universal cascade guarantee. Generic initial classification still happens
after content becomes available. Known state rules are seeded in advance of later state changes;
they do not guarantee protection before native inset configuration is ready on the first page paint.
Removing or editing the prototype's own stylesheet or markers is outside this persistence guarantee;
normal header style resets are the regression target. Responsive author top/padding changes remain
masked while the corresponding captured rule wins, until its source version is updated or protection
is disabled/reconfigured; element-level captures retain their existing ownership behavior.

`top` has the CSS initial value `auto`, not zero. CSSOM `getComputedStyle()` may return a resolved
used pixel value for a positioned visible box; the prototype filters the returned value, not author
stylesheet declarations. The bounded selector scan clones explicit declaration pairs only. It records
split declarations as conflicts instead of reconstructing their cascade or overriding them with a stale pair.

The lower-half guard leaves bottom-anchored fixed controls and taller bottom panels alone when
CSSOM resolves an undeclared `top` into pixels. It can also leave an explicitly top-anchored
control extending into that region alone; the existing bounded discovery cap still applies.
Candy's floating address bar remains a separate
overlay above the full-window engine view and can cover a site's bottom navigation.

Known limitations are intentionally left for manual testing: iframe contents, absolute descendants,
nested positioning/scrolling containers, full-height fixed panels, larger DOMs beyond the traversal
cap, and unsupported stylesheet changes affecting elements outside the admitted subtree. The prototype does not
run the old classifier's footprint verification or automatically infer when emergency fallback is
needed. Existing explicit/native fallback paths remain available; bounded semantic headers can
request native top fallback as described in the table above. Known-site rules remain scoped to the
listed hosts and layouts.

Manual feedback on the previous clamp-based prototype (2026-09-14):

| Sites / issue | Feedback / verification |
| --- | --- |
| Google, Wikipedia, GitHub, CNN, Hackernews, Reddit, eBay, Kleinanzeigen, taptap.io, amazon.de | No errors reported in the tested states; not a complete state-matrix acceptance claim |
| Vinted | Sticky `top: 0` header can still be missed at initial load: host 1.5.25 passed one dedicated API 35 Release swipe, but the broader-rule host 1.5.26 missed the header on its tested load. Arithmetic and focused Gecko tests pass; real-site initial-load reliability and exact cause remain unresolved |
| Load timing | Strong flicker from post-load CSS changes; explicitly deferred until after this header-rule fix |

### Existing classifier and controls

Developer options contain a shared **Edge-to-edge** section for Gecko and System WebView. Changes
are normalized, stored as global configuration without page/private state, and pushed to live
session policies. They tune the shared prototype's CSS corrections and mutation checks. Disabling
the layer removes its owned styles and observers; native CSS inset delivery and explicit/native
fallback remain available. The retained Gecko classifier below is not the active prototype.
The existing **Safe-area fallback** section and per-site **Force safe area** remain separate.

| Control | Default | Range / effect |
| --- | --- | --- |
| CSS protection | On | Disable one-time CSS classification and its observer, not native insets |
| Recheck added elements | On | Only bounded new subtrees |
| Recheck changed elements | On | Relevant class/style/visibility/open changes, including existing menus |
| Require user interaction | On | Click, typing or drop authorizes relevant updates; scrolling clears authorization |
| Recheck on resize | On | Viewport changes may reclassify; normal scroll does not |
| Interaction window | 1000 ms | 100–5000 ms, steps of 100 ms |
| Mutation debounce | 150 ms | 50–1000 ms, steps of 50 ms |
| Elements per batch | 16 | 4–64, steps of 4 |
| Cooperative batch target | 4 ms | 1–8 ms; a single native style/geometry query can overshoot |
| DOM classification cap | 512 elements | 64–2048, steps of 64; shared initial cap and cap per later subtree, not an exhaustive DOM safety proof |

Sticky eligibility uses the declared top anchor and containing-block path, not only the current
rectangle: a header initially below the viewport can still receive its CSS anchor before sticking.
An element simply being near the status bar is insufficient. Nested scrollers, transformed
containing blocks, tall panels and otherwise unsupported layouts require bounded overlap validation
before the retained emergency fallback. No scroll event starts discovery; quiet validation reads only
the bounded candidates cached by load, mutation or interaction discovery.

## TLS trust channels

| Build | Application ID | Trust anchors | Release asset |
| --- | --- | --- | --- |
| Standard | `dev.sk2andy.materialbrowser` | Gecko built-in roots for page/engine requests; Android system roots for Android networking | `CandyBrowser-v<version>-release.apk` |
| System WebView | `dev.sk2andy.materialbrowser.systemwebview` | Android system roots for page and app networking | `CandyBrowser-v<version>-systemwebview-release.apk` |
| User CA | `dev.sk2andy.materialbrowser.ca` | Standard roots plus user-installed Android CA roots | `CandyBrowser-v<version>-ca-release.apk` |

- The build channel controls trust for both networking stacks: Android Network Security Config
  controls Android requests; `GeckoRuntimeSettingsFactory` passes `BuildConfig.TRUST_USER_CERTIFICATES`
  to Gecko's `enterpriseRootsEnabled`. Gecko owns a separate root store, so the XML configuration
  alone is insufficient. Broader trust requires installing the explicitly labeled User CA APK.
- Separate application IDs isolate app data and allow all channels to stay installed. Update
  selection preserves the installed channel and rejects a release that contains only the other
  channel's asset.
- The System WebView channel is fixed to Android's installed WebView provider and contains no
  GeckoView runtime or Firefox extensions.
- User CA trust applies to all app HTTPS connections, not only rendered pages or a selected profile.
  The settings warning must remain visible in User CA builds.
- Gecko validates certificate chains; Candy does not bypass certificate errors. Only errors bound
  to the current main-frame session/navigation may become page-level errors. User-CA support imports
  roots through Gecko's native setting, not a certificate-error exception.
- API contract: [Gecko trust architecture](https://firefox-source-docs.mozilla.org/mobile/android/geckoview/contributor/geckoview-architecture.html)
  and [enterpriseRootsEnabled](https://mozilla.github.io/geckoview/javadoc/mozilla-central/org/mozilla/geckoview/GeckoRuntimeSettings.Builder.html#enterpriseRootsEnabled(boolean)).

## Domain compatibility overrides

| Override | Runtime behavior |
| --- | --- |
| Force vertical scrolling | Removes vertical page scroll locks without changing horizontal overflow |
| Force page zooming | Gecko and System WebView remove viewport `user-scalable`, minimum-scale and maximum-scale restrictions for the selected host while preserving other viewport directives |
| Force safe area | Keeps the Gecko renderer inside native safe-area margins and ignores `viewport-fit=cover` for that host |
| Federated-login compatibility | Allows third-party cookies for the exact site host, removes embedded-browser user-agent markers, and permits user-initiated popups only to recognized identity-provider authentication paths |
| CAPTCHA compatibility | Allows third-party cookies for the exact site host without changing the user agent or popup policy |

- Compatibility overrides match the exact current host. Regular tabs persist them per profile;
  private tabs keep them in memory for that tab only.
- System WebView observes requests to the known compatibility hosts and offers the existing scoped
  login prompt for recognized Google SDK endpoints. Only login consent removes the embedded-browser
  user-agent markers; CAPTCHA consent and site pause do not. Native children inherit consent while
  blank or on the exact HTTPS Google Accounts host, including account-chooser redirects. Leaving
  that host restores ordinary policy. User-agent updates wait for an in-flight navigation to finish
  because changing WebView's user agent mid-load can restart a native POST or redirect.
- GeckoView 155 exposes `ACCEPT_FIRST_PARTY` only as a runtime-wide hard policy and provides no
  public site-scoped override for it. Candy therefore keeps that strict mode by default, then uses
  `ACCEPT_ALL` only while a selected session has a confirmed, exact-current-host SSO, CAPTCHA, or
  paused-site exception. Normal and private modes are coordinated separately. The coordinator
  restores strict mode before cross-host main-frame navigation and as soon as that session becomes
  inactive, loses the exception, or closes. Gecko's runtime is shared, so inactive same-mode sibling
  sessions technically share the temporary setting. Candy marks them inactive through Gecko's
  session lifecycle, but GeckoView does not guarantee that inactivity stops every background network
  actor.
- Changing an override reloads affected pages. Document-start scripts handle direct navigation and
  commit-visible fallbacks cover redirects whose final host was not known before navigation.
- A detected Google Identity Services SDK first produces a dismissible Snackbar. **Options** opens
  a centered Material 3 dialog; detection alone never changes browser policy. A tab grant is
  memory-only. A profile grant is persisted for the exact host and applies to matching regular tabs.
  Private tabs never expose or persist the profile grant. Privacy X-Ray shows the resulting cookie
  policy and provides a host-scoped action to revoke the grant.
- A main-frame HTTPS response carrying the exact case-insensitive `cf-mitigated: challenge` signal
  enters the same Snackbar-to-dialog consent flow as embedded CAPTCHA clients. A tab-scoped grant is
  memory-only for the exact current tab and page host, then reloads; the profile choice remains an
  explicit persistent decision. An external-link preview carrying this signal moves into a normal
  tab first so the same consent flow owns the exception. Embedded Cloudflare Turnstile, Google
  reCAPTCHA/Enterprise, and hCaptcha clients keep this consent flow. Their detection requires HTTPS
  plus a recognized provider host and path; lookalike,
  first-party, malformed, and generic vendor requests do not receive compatibility.
  CAPTCHA grants affect only third-party-cookie policy. They never enable federated-login user-agent
  or popup compatibility.
- Federated-login popup exceptions require all three conditions: a user gesture, an active grant on
  the opener site, and a recognized HTTPS provider authentication path. The compatibility identity
  used for the provider user agent is removed when the popup leaves the provider. Its separate
  session-ephemeral identity remains until the popup closes. Other cross-site popups continue through
  the normal popup blocker.

## Web media, fullscreen and picture-in-picture

Agent implementation, security and debugging guide:
[`picture-in-picture.md`](picture-in-picture.md).

| Transition | Behavior |
| --- | --- |
| HTML media appears or starts | Gecko's native `MediaSession.Delegate` publishes playback, position and bounded element metadata for the exact Gecko session |
| Experimental Candy Player detects inline video | The trusted content host reports a bounded top-frame candidate. The persisted Candy Player mode decides whether a button opens fullscreen, offers inline and fullscreen presentation, website fullscreen is replaced automatically, or detection starts Candy Player automatically |
| Web page enters or exits fullscreen | `ContentDelegate.onFullScreen` owns the DOM-fullscreen lifecycle; media fullscreen metadata independently identifies the video and its dimensions |
| User selects another regular tab | The current eligible video may move into the draggable in-app mini-player; this is the only presentation path that reparents GeckoView |
| App leaves the foreground | The active eligible regular video is pinned in its original browser viewport before Activity PiP. The GeckoView, SurfaceView backend, GeckoDisplay and GeckoSession are not replaced or reparented |
| Android confirms PiP mode | The exact owning session receives one `CompositorController.onPipModeChanged` notification; preparation never pre-arms Gecko with an unconfirmed state |
| System media control is used | The app-owned Android `MediaSession` sends play, pause, stop or seek through Gecko's active native media session |
| Audible audio continues in background | A `mediaPlayback` foreground service owns the visible media notification while the Activity-owned Gecko session remains alive |
| PiP expands back into the app | Android expands the unchanged browser-hosted Gecko surface through a centered source rectangle matching Gecko's reported video aspect ratio; normal chrome returns after the expanded layout is ready, and an acknowledged inline Candy Player remains active in its original page box |
| Fullscreen closes | Candy requests `GeckoSession.exitFullScreen()` and restores normal chrome without stopping unrelated media |
| Media ends, page navigates, crashes, closes, snoozes or is destroyed | Gecko session identity invalidates the endpoint; view, notification and session cleanup is idempotent |

- Gecko fullscreen, media fullscreen and playback callbacks are independent and may arrive in any
  order. Candy merges only callbacks from the current native media-session identity; stale ad/player
  sessions cannot overwrite the active YouTube state.
- Media metadata, presentation state and mini-player position are memory-only and never persisted.
- The experimental Candy Player mode persists and defaults to the inline-and-fullscreen button
  mode. The other enabled modes open fullscreen through a button, replace website fullscreen, or
  start Candy Player when a video is detected. Off removes Candy launchers and controls, cancels
  pending opens and restores website/native controls without pausing playback; website fullscreen
  remains available. Absent, unknown and legacy preference values retain the existing button default.
  Only top-frame HTML video in GeckoView is supported; cross-origin embeds remain unsupported.
- Candy Player's backward and forward double-tap distances persist independently under
  Settings → Player, alongside the player mode and video-autoplay preference. Each accepts
  5, 10, 15, 20, 30 or 60 seconds and defaults to 10; unsupported values use
  the default independently. Runtime policy refresh applies both values to an existing player.
- Candy Player provides direct Android picture-in-picture from a recognized inline video; users do
  not need to enter fullscreen first.
- Repeated lifecycle callbacks for one PiP transition are idempotent. They do not switch the GeckoView
  backend, release its display, reparent its view or resend the same Gecko PiP state.
- PiP source bounds and Android aspect ratio use Gecko's video dimensions, fall back to 16:9 for
  invalid metadata and clamp extreme media ratios to Android's supported range.
- Private media may be detected transiently for local lifecycle correctness, but never becomes an
  in-app mini-player, Android PiP, system media session or notification.
- System PiP renders the video-only Gecko browser viewport. Onboarding,
  splash, update UI and Candy controls stay outside the PiP surface.
- Compatibility is best effort for HTML5 media. DRM restrictions, canvas-only rendering,
  deliberately hostile players and site-specific visibility policies can still prevent control or
  continued playback.

## Google Cast

Implementation, privacy and compatibility guide: [`google-cast.md`](google-cast.md).

Direct HTTP(S) MP4, WebM, HLS and DASH sources from the selected regular tab can be loaded into
Google's Default Media Receiver. The Cast SDK owns device discovery and selection; Candy owns the
post-connection mini-controller. Private tabs never create Cast candidates. Authenticated, DRM,
blob and MSE playback remains best effort or unsupported because the receiver cannot inherit
WebView request state.

## Verification

| Change | Check |
| --- | --- |
| Input/URL policy | Matching JVM rule test |
| WebView settings or callbacks | Focused browser instrumented test |
| Native 404/offline pages and Candy Circuit | `CandyCircuitRulesTest`, `PageErrorFeedbackRulesTest`, `BrowserConnectivityRulesTest`, `GeckoMainFrameResponseRulesTest`, `PageErrorFeedbackInstrumentedTest`, and engine-specific main-frame 404 coverage |
| Federated login | `FederatedLoginRulesTest`, `FederatedLoginPromptInstrumentedTest`, `BrowserSessionStoreInstrumentedTest`, and popup-blocker regression tests |
| CAPTCHA compatibility | `CaptchaCompatibilityRulesTest`, `CaptchaCompatibilityPromptInstrumentedTest`, `BrowserControllerCaptchaCompatibilityInstrumentedTest`, and `BrowserSessionStoreInstrumentedTest` |
| Gecko password Autofill, opt-in HTTP login selection, Credential Manager and browser-origin manifest contract | `CredentialPromptRulesTest`, `DeveloperOptionsSettingsPageInstrumentedTest` and `GeckoCredentialsInstrumentedTest` on API 34+ |
| WebView touch-stream ownership | `BrowserScrollInstrumentedTest#browserWebViewRetainsTouchStreamFromInterceptingParent` plus `#fullBrowserWindowKeepsWebViewTouchStreamsComplete` on API 34+ |
| WebView reverse-flick momentum | `BrowserMomentumRecoveryRulesTest` plus `BrowserScrollInstrumentedTest#busyLongPageKeepsEveryRapidAlternatingFlick` on the affected WebView version |
| Draggable page scrollbar | `BrowserScrollBarRulesTest`, `CandyPrivacyHostContractTest`, `BrowserScrollBarInstrumentedTest`, and `GeckoBottomBarScrollInstrumentedTest#realGeckoScrollbarPortReadsAndMovesLongDocument` on API 34+ |
| Pull to refresh | `BrowserPullGestureRulesTest`, `BrowserPullToRefreshRulesTest`, `GeckoPullToRefreshRulesTest`, `BrowserPullToRefreshLayoutInstrumentedTest`, and real-engine `GeckoPullToRefreshInstrumentedTest` on an API 34+ emulator; the latter uses a local GitHub-shaped dialog, not an authenticated live GitHub page |
| Android web-content fullscreen chrome | `FullscreenVideoRulesTest` plus `FullscreenVideoChromeInstrumentedTest` in the Full and System WebView builds on a dedicated API 34+ emulator |
| Edge-to-edge window, safe web viewport, focused search, and representative site layouts | `SystemWebViewEdgeToEdgeInstrumentedTest` and `GeckoEdgeToEdgeInstrumentedTest` run deterministic layout profiles derived from YouTube, Google, ESPN, NYTimes, CNN, Reddit, Facebook, IKEA, GitHub, Discord, Instagram, TapTap, Vimeo, Wikipedia, Stack Overflow, and DuckDuckGo on API 34+; the TapTap profile asserts safety immediately in the scroll task so delayed post-scroll repair cannot mask a jumping sticky header; live sites remain manual/nightly smoke targets rather than merge gates |
| Gecko media, fullscreen and PiP policy | `GeckoMediaRulesTest`, `FullscreenVideoRulesTest`, `GeckoBrowserEngineAdapterTest` and `GeckoPictureInPictureInstrumentedTest` on a dedicated API 34+ emulator |
| Long background/resume page continuity | `GeckoContentPresentationGateTest` and `BrowserPageResumeInstrumentedTest` on a dedicated API 34+ emulator; repeated 31-second intervals, real input/rendered pixels, scroll/history, no reload, regular/private Gecko and System WebView |
| Android intent routing | `IncomingBrowserIntentInstrumentedTest`, `ExternalAppLauncherInstrumentedTest`, and `MainActivityIncomingNavigationInstrumentedTest` for cold/warm incoming links, initial redirects, and subsequent tapped handoffs |
| Distribution and TLS channels | `./gradlew testFullDebugUnitTest testFossDebugUnitTest testFullUserCaDebugUnitTest assembleFullDebug assembleFossDebug assembleFullUserCaDebug`, then `python3 scripts/test_network_security_apks.py` |


## External-app return and website exceptions

| Contract | Behavior / owner |
| --- | --- |
| Accepted app handoff | Only `ExternalLaunchResult.Launched` offers **Opened in app → Open in Candy**; an unresolved lookup, unsupported app or unconfirmed Android chooser does not claim success |
| Return action | The exact safe HTTP(S) target opens in the original tab/private context or external-link preview; no external launch lookup for this return |
| Follow-up | **Do you want to always open this site in Candy?** offers visible **Yes** and **Cancel**; cancel changes no saved preference |
| Scope | One registrable website, including all subdomains and paths, across all profiles; `ExternalAppSiteRules` reuses `SiteDomainRules` and the public-suffix boundary |
| Routing | Saved exceptions override both Automatically and Always ask for HTTP(S) links and app intents with a safe web target; explicit **Open in app** remains available |
| Lifetime | The initial **Opened in app** offer uses Material3’s Long timeout (including its accessibility adjustment), starting when the Snackbar is presented while Candy is resumed; backgrounding suspends the offer until return. The separate **Yes** / **Cancel** confirmation is untimed. Token and tab/profile/session checks reject stale actions; new explicit navigation or tab selection dismisses the previous offer |
| Private mode | Existing global exceptions apply. New private confirmations stay in memory for the private session, clear with private data, and never enter preferences or archives |
| Storage | `BrowserSessionStore` stores at most 64 normalized sorted website domains in global `external_app_site_exceptions`; no paths or private targets are saved |
| Settings | Browser → Links & apps → Open links in apps contains the existing global mode, individual exception reset and confirmed reset-all; reset restores the chosen global mode |
| Presentation | `ExternalAppFeedbackSnackbar` owns lifecycle-aware feedback; `ExternalAppLinksSettingsPage` and shared `ExternalApps` artwork use existing Material theme mapping |
| Tests | `ExternalAppSiteRulesTest`, focused `BrowserSessionStoreInstrumentedTest` / `BrowserControllerGeckoViewBindingInstrumentedTest`, `ExternalAppFeedbackSnackbarInstrumentedTest`, `ExternalAppLinksSettingsPageInstrumentedTest` |


| Verification (2026-10-21) | Result |
| --- | --- |
| Full / Foss JVM suites | 2,067 tests each; shared Android JVM suite: 342 tests |
| Controlled Android API 35 tests | 54 distinct passing cases across controller/store, Snackbar, settings navigation and header artwork; failed fixture setups were corrected and their four cases passed on rerun |
| Visual coverage | All three palettes × Light/Dark/AMOLED for all headers; external-app page at 320 dp / 200% text; Snackbar confirmation at 100/200% text in Light/Dark |
| Launch boundary | Controller tests use recording app-launch contexts and fake engine sessions for deterministic handoff/source checks; header and navigation tests render real Compose screens |

### App-link confirmation identity

For regular tabs, pending app confirmation is bound to the source session, profile, document and navigation request, not its transient displayed URL. Recovering the original page after a deliberately blocked target fails must not invalidate the pending confirmation. A genuine new navigation or tab/profile change still invalidates it. Preview confirmations retain their preview generation and URL checks.

## Home button

In Browser settings → Home and new tabs, use **Open internal start page in current tab**
to return to Candy’s internal start page in the active tab. This resets that tab’s engine
back/forward history but preserves its identity and private status. With the option off,
Home reuses or opens a normal start tab as before. A custom Home URL already opens in the
current tab. New-tab and startup behavior are unchanged.
