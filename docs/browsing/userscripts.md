# Toppings (local userscripts)

Toppings are the cross-platform lightweight customization model. Android's Gecko runtime uses a
private bundled MV3 host extension; Android System WebView uses its isolated-world runtime.
The iOS runtime consumes the shared metadata and URL policy, resolves dependencies during explicit
imports and installs each script as a scoped `WKUserScript` in a named `WKContentWorld`. Android Gecko separately
supports Mozilla-signed Firefox WebExtensions. See [`platform-engines.md`](platform-engines.md) for
the engine boundary; WebExtensions and Toppings intentionally remain different capability models.
Firefox WebExtension action, popup, options, tab and download conformance is tracked in the
[GeckoView 155 capability matrix](platform-engines.md#firefox-webextension-capability-matrix-geckoview-155);
none of those privileged delegates are exposed to Toppings.

## Ownership

| Layer | Responsibility | Main code |
| --- | --- | --- |
| Model and policy | Parse bounded metadata, match HTTP(S) URLs, derive origin rules and build guarded injection sources | `browser/userscript/` |
| Persistence | Atomically store validated local source, bounded per-script GM values and the last valid catalog outside browser-session state | `data/UserScriptStore.kt`, `data/UserScriptValueStore.kt`, `data/ToppingCatalogStore.kt` |
| Runtime | Register isolated scripts in regular Gecko sessions through the bundled Candy host; iOS uses its platform WKContentWorld bridge | `browser/gecko/GeckoToppingHostRuntime.kt`, `browser/BrowserController.kt`, `iosApp/CandyIos/ToppingRuntime.swift` |
| UI and import | Manage local Toppings and explicitly install catalog entries | `ui/UserscriptManagementScreen.kt`, `ui/ToppingCatalogScreen.kt` |

## Greasy Fork installation

This experimental feature labels the installation dialog accordingly. Following a Greasy Fork
install link in a regular Android tab downloads its bounded HTTPS source
through the existing dependency client. Candy validates the source and shows its name, URL scopes,
grants, dependencies and source code before the user explicitly installs it. Unsupported metadata
or APIs are rejected. The installed Topping is shared by regular profiles and both Android engines;
private tabs cannot start an installation and never run Toppings. The existing dependency host and
redirect restrictions apply. Scripts are not updated automatically; an identical installed source
is re-enabled instead of duplicated. Install links are intercepted after a user gesture or from a Greasy Fork page, whose own
installation JavaScript may delay navigation until the gesture is no longer reported.
On first use, Greasy Fork may first display its own userscript-manager instructions; choosing its
option to continue with an existing manager proceeds to Candy's confirmation.

## Violentmonkey on Android Gecko

Install [Violentmonkey from Mozilla Add-ons](https://addons.mozilla.org/android/addon/violentmonkey/)
through **Settings → Firefox extensions** and review the permission request. The manager is
optional; Candy neither bundles it nor grants it permissions automatically. Existing Toppings
stay in Candy. Do not install the same script in both managers unless it should run twice.

In a selected regular Gecko tab, the browser action of the enabled, non-temporary, signed add-on
with the official GUID lets Greasy Fork links continue through normal browser navigation rather
than starting a competing Candy download. The same applies to delayed new-window requests.
Private tabs, previews, Site Capsules, WebView and missing/disabled managers get no new handoff.
Other HTTPS `.user.js` links already use normal navigation. Violentmonkey's own
[request listener](https://github.com/violentmonkey/violentmonkey/blob/master/src/background/utils/tab-redirector.js)
decides which links it recognizes and supplies its own confirmation. No URL is fetched, imported
or approved on its behalf. After Gecko verifies the requesting extension and its own origin,
its installer and dashboard open as session-only extension pages. A request to turn an ordinary
tab into the installer is refused so the manager can open a fresh tab instead.

This is not a GM privilege bridge or an assertion that every desktop Firefox API is available
on Android. System WebView and iOS continue to provide scoped Toppings, not WebExtensions.

## Discovery catalog

- **Toppings entdecken** fetches `catalog.json` only when that settings page opens. The public
  source is [`sk2andy/candy-browser-toppings`](https://github.com/sk2andy/candy-browser-toppings)
  on `main`, so reviewed additions do not require a Candy Browser release.
- A failed refresh falls back to the last atomically cached, valid manifest. Installed Toppings are
  local copies and keep working offline or after a catalog entry is removed.
- Enabling an uninstalled catalog entry downloads only its declared `toppings/<id>.user.js` file.
  Candy requires the fixed GitHub Raw HTTPS host, refuses redirects, wildcard hosts and broad
  all-sites scopes, then checks byte bounds, SHA-256, strict UTF-8, metadata, URL scopes and the
  normal userscript parser. Locally authored Toppings may still use bounded wildcard hosts.
- Catalog changes never execute or replace local source automatically. A different remote hash is
  shown as an explicit update; locally edited source is overwritten only by that update action.
- SHA-256 detects inconsistent transport or a manifest/source race. Repository maintainers and
  GitHub TLS remain the trust root, so `main` requires a reviewed PR and passing catalog CI.

## Supported contract

| Metadata | Behavior |
| --- | --- |
| `@name` | Required display name |
| `@match`, `@include` | At least one bounded HTTP(S) URL pattern is required |
| `@exclude` | Full-URL glob exclusions win over positive patterns |
| `@exclude-match` | Bounded HTTP(S) match-pattern exclusions also win, including over explicit-port `@include` |
| `@run-at document-start` | Runs before page JavaScript; the DOM may not exist yet |
| `@run-at document-end` | Runs once at `DOMContentLoaded`, or immediately if that event already passed |
| `@candy-frames top` | Runs only in the top-level document; this is the default when no frame metadata exists |
| `@candy-frames same-origin` | May also run in matching frames whose origin equals the top-level document origin |
| `@candy-frames all-matching` | May run in every frame whose own URL matches the Topping's URL declarations |
| `@noframes` | Standard-compatible alias for top-level-only execution; combining it with a broader `@candy-frames` value is rejected |
| `@grant none` | Accepted without privileged native APIs; Tampermonkey-compatible `GM_info`/`GM.info` metadata remains available |
| `@grant GM_info` or `GM.info` | Explicit metadata grant; metadata is also available with `none` |
| `@grant GM_addStyle` or `GM.addStyle` | Adds a style element to the matching document |
| Value grants | `GM_getValue`/`GM.getValue`, `GM_setValue`/`GM.setValue`, `GM_deleteValue`/`GM.deleteValue` and `GM_listValues`/`GM.listValues` enable bounded persistent JSON values isolated by script ID; legacy synchronous and `GM.*` Promise forms are available |
| Menu grants | `GM_registerMenuCommand`/`GM.registerMenuCommand` and unregister variants add document-bound actions to the browser menu; callbacks remain inside the script's isolated world |
| `GM_openInTab` / `GM.openInTab` | Opens a validated HTTP(S) URL in a regular foreground or background tab; Boolean `true` means background, Boolean `false` foreground, and object `active` controls focus directly; private sources and non-web schemes are rejected |
| `@require` | HTTPS JavaScript is fetched only during explicit import, install or update, bounded, optionally checked with a `#sha256=<hex>` fragment, stored locally and executed in metadata order before the main source |
| `@resource` | Bounded HTTPS binary data is bundled locally; `GM_getResourceText`/`GM.getResourceText` and `GM_getResourceURL`/`GM.getResourceUrl` expose it without page-load network access |
| `@updateURL`, `@downloadURL` | Accepted as inert metadata; Candy never updates scripts implicitly |

- Candy's v1 `@match` subset accepts HTTP(S) hosts without an explicit port and is registered for
  that scheme's default port. Use a bounded `@include https://host:8443/path/*` pattern when a
  non-default port is required.
- `@exclude-match` is distinct from a glob. Use `<all_urls>` or a web match pattern
  such as `*://*.example.com/account`. The latter excludes both the bare domain and subdomains
  on all ports, with or without a query string. A query in the pattern constrains the match;
  fragments on the URL are ignored. Invalid or unrepresentable negatives (explicit ports,
  `.tld`, fragments, malformed hosts or more than 64 declarations) are rejected, not dropped.
  This check runs in the native URL policy and the document guards of all three engines. The
  catalog verifier also reparses the source after validating its digest. Android and iOS
  retain older scripts with unrepresentable exclusions disabled for editing, not execution.
  Gecko refreshes registrations even for unchanged old sources.
- `@require` and `@resource` accept only allowlisted public HTTPS dependency hosts on the standard port, without
  credentials. At most three redirects are followed manually; every hop must independently remain
  HTTPS, allowlisted and publicly resolved. Localhost, IP literals, malformed integrity fragments, invalid UTF-8
  JavaScript and dependency payloads over the per-item or aggregate limits fail closed. Resolution
  occurs only during an explicit user action; normal page loads remain offline with respect to
  dependency hosts. `@connect` and unsupported grants remain rejected. Scripts receive only
  explicitly granted local APIs and no general cross-origin permission. Each runs in its own
  Candy-isolated JavaScript world with ordinary DOM access. The world-scoped native bridge accepts
  only bounded, grant-checked value mutations from an authorized matching document, merges them
  atomically across tabs and acknowledges the canonical persisted state. Page-world
  JavaScript and other Toppings cannot access it. Native event injection executes source directly,
  so page Content Security Policy cannot block a Topping as string eval.
- The declared frame scope is a maximum. Topping settings expose an independent user allowance;
  effective access is the narrower of both values, so a Topping cannot grant itself more access than
  the user allowed and the user cannot exceed its declaration. New installs start with the declared
  value. Existing v1/v2 persisted Toppings migrate to `top`, even when their source contains newly
  recognized frame metadata; edits and catalog updates preserve the existing restriction.
- Every eligible frame must independently match `@match` or `@include`, must match neither `@exclude` nor `@exclude-match`,
  and must use HTTP(S). `same-origin` additionally compares the frame origin with the top-level
  origin. `file:`, `content:`, `data:`, Link Peek previews and private tabs never run Toppings.
- A userscript can read and change matching page content and act through the signed-in page session.
  Import only trusted source. Source and collection bounds limit storage and startup cost, but cannot
  prevent trusted code from blocking or crashing a renderer.
- `top` keeps the previous injection behavior. Broader scopes add work only for matching enabled
  Toppings and eligible frames; each candidate runs a bounded local URL/scope guard before source.
  No remote lookup is added to navigation. Sites with many frames and heavy third-party Toppings can
  still consume more renderer CPU and memory, which is why the user allowance can narrow the scope.

## Lifecycle and boundaries

- GeckoView 155 installs or updates the fixed `candy-topping-host@sk2andy.dev` built-in extension,
  grants its optional `userScripts` permission and reconciles enabled persisted Toppings through a
  revisioned native-messaging port. The first regular navigation waits for a successful registration
  acknowledgement or a bounded initialization failure, preserving `document-start` on cold start.
- Gecko registrations use a dedicated `USER_SCRIPT` world, enable `allFrames` only for an effective
  non-`top` scope, and retain Candy's exact
  `@match`/`@include`/`@exclude` scopes and `document-start`/`document-end` timing. GeckoView 155 has
  no CSS member on `RegisteredUserScript`; CSS in this slice is supported through the local
  `GM_addStyle`/`GM.addStyle` bootstrap. `GM_info`/`GM.info` is also local.
- GeckoView 155 user-script worlds expose `runtime.sendMessage` and `runtime.connect`, but not
  `runtime.onMessage`. Value mutations use the former; menu callbacks use a world-validated port
  accepted through the host's `runtime.onUserScriptConnect`. The bridge binds Gecko's active tab to
  Candy's tab ID only when the host-provided active Candy ID and `sender.tab.active` agree.
  Value-only reconciliation changes the content-addressed registration ID but deliberately retains
  the world ID, so the current document can continue mutating values and invoking menu callbacks.
- GeckoView 155 can keep a built-in extension marked private-capable even after requesting the opposite.
  Therefore every registered script performs a fail-closed `private-check` over the dedicated
  user-script messaging channel before user source runs. The host handles only that bounded message,
  never appears in the Firefox extension manager and cannot be mutated through that manager.
- AndroidX WebKit frame/world event-injection support is required. Guard handlers are installed
  before all source handlers and before navigation, then removed on script mutation, renderer loss,
  WebView recreation and controller destruction.
- Native allowed-origin rules provide the first origin boundary; the isolated-world guard then
  checks the complete frame URL, exclusions and effective frame scope before executing source.
  Bridge and menu state is keyed by a native document identity, so equally named commands in two
  frames cannot target one another.
- Android Gecko catalog changes are guaranteed after the next app/runtime start. GeckoView 155 does
  not reliably expose a changed dynamic registration to an already-created session, even after the
  extension API acknowledges it; rebuilding live sessions without losing history remains a parity
  gap. On the Android WebView compatibility path, reloading applies the changed script immediately.
- Userscripts are global user configuration across regular profiles and survive clearing browsing
  data. GM values are removed when their script is deleted. Scripts and their GM values are never
  copied into private runtime or private persistence.
- Site Capsules use normal tab WebViews, so regular Capsule pages follow the same matching rules.
- iOS registers a distinct named `WKContentWorld` and `WKScriptMessageHandlerWithReply` for every
  Topping revision. The first statement asks native code to authorize the current frame URL and
  document identity;
  disabled, replaced, private, non-HTTP(S), mismatched and stale-revision scripts fail before
  `@require` or user source runs. Save, toggle and delete reconcile live controllers without removing
  Candy Blocking scripts. Old immutable `WKUserScript` registrations remain inert because their
  revision handler is removed; a matching current revision is never registered twice.
- iOS `@require` and `@resource` downloads use an ephemeral cache-free session only from the same
  allowlist as Android. Credentials, non-standard ports, IP literals, private/loopback DNS answers,
  more than three redirects, oversized payloads, invalid UTF-8 and SHA-256 mismatches fail closed.
  The resolved bytes are stored with the Topping and normal navigation performs no dependency
  network request. Persisted dependency bytes and integrity are revalidated before registration.
- iOS GM values use a bounded script-ID-partitioned `UserDefaults` store. The world bridge checks
  current grant, document identity, frame scope, current URL scope, revision and message rate before
  an atomic mutation,
  then replies with the canonical merged snapshot. Menu callbacks live only in the script world;
  native stores only IDs/captions and removes them on navigation. `GM_openInTab` accepts at most four
  credential-free HTTP(S) requests per ten seconds and never runs in private tabs.
- WebKit's reply bridge is asynchronous. iOS registers `document-start` at WebKit's earliest
  injection point, but the Topping payload resumes only after native authorization; unlike Gecko,
  WebKit cannot guarantee that this continuation beats every page-world start script.

## Verification

| Layer | Check |
| --- | --- |
| Parser, dependency URL/integrity rules, guarded sources and GM bridge protocol | `UserScriptParserTest`, `UserScriptDependencyResolverTest`, `UserScriptRulesTest`, `UserScriptInjectionTest`, `UserScriptApiTest`, `UserScriptBridgeContractTest` |
| Atomic persistence | `UserScriptStoreInstrumentedTest`, `UserScriptValueStoreInstrumentedTest` |
| Settings semantics and actions | `UserscriptManagementScreenInstrumentedTest` |
| Catalog schema, integrity and cache | `ToppingCatalogParserTest`, `ToppingVerifierTest`, `ToppingCatalogStoreInstrumentedTest` |
| Discovery semantics and actions | `ToppingCatalogScreenInstrumentedTest` |
| Greasy Fork URL, download and confirmation | `GreasyForkInstallTest`, `GreasyForkInstallDialogInstrumentedTest`, `BrowserControllerGreasyForkInstrumentedTest` |
| Violentmonkey identity, origin, handoff and fallback | `GeckoExtensionChromeRulesTest`, `BrowserControllerGreasyForkGeckoInstrumentedTest` |
| Live AMO package consent refusal (fresh emulator only) | `ViolentmonkeyConsentInstrumentedTest` with `-e checkViolentmonkeyAmo true`; this never approves installation |
| WebView URL/frame guard and document-scoped bridge lifecycle | `UserScriptInjectionTest`, `UserScriptApiTest`, `UserScriptBridgeContractTest` |
| Shared iOS metadata/grants/dependency and URL policy | `shared:ToppingRulesTest` |
| iOS record migration v1-v3 (retention, disabled state, edits and re-enable validation) | `iosApp/Tests/ToppingStoreMigrationTests.swift` with `ToppingStore.swift`, `ToppingFrameRules.swift` and the shared Kotlin/Native topping framework |
| iOS compiler and WebKit contract | `swiftc -typecheck` over `iosApp/CandyIos/*.swift`; `CandyIos` simulator build/smoke |
| GeckoView 155 host readiness, world validation, resolved `@require`/`@resource`, values, active-tab binding, menu callback, `GM_openInTab`, exclude and private rejection | `CandyToppingHostInstrumentedTest` on the dedicated API 34+ emulator |
