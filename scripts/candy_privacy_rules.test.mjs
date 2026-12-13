import assert from "node:assert/strict";
import fs from "node:fs";
import test from "node:test";
import vm from "node:vm";

const context = vm.createContext({
  URL,
  Set,
  Map,
  Uint8Array,
  TextDecoder,
  atob,
});
const source = fs.readFileSync(
  new URL("../app/src/gecko/assets/candy_privacy/rules.js", import.meta.url),
  "utf8",
);
vm.runInContext(source, context);
const rules = context.CandyPrivacyRules;
const encode = (value) => Buffer.from(value, "utf8").toString("base64url");

test("advanced request rules preserve anchors, separators, party, and allow precedence", () => {
  const asset = [
    "candy-advanced-filter:2",
    "# Rules: 3",
    `B\tN\ttracker.example\t${encode("|/ads/*^")}\tnews.example\t-\t3\t-`,
    `A\tN\ttracker.example\t${encode("|/ads/allowed.js|")}\tnews.example\t-\t3\t-`,
    `B\tP\t*\t${encode("*")}\t-\t-\t*\t-`,
  ].join("\n");
  const parsed = rules.parseAdvanced(asset);

  assert.equal(parsed.length, 2);
  assert.equal(
    rules.advancedDecision(parsed, "https://tracker.example/ads/file.js?x=1", "news.example"),
    "B",
  );
  assert.equal(
    rules.advancedDecision(parsed, "https://tracker.example/ads/allowed.js", "news.example"),
    "A",
  );
  assert.equal(rules.advancedDecision(parsed, "https://tracker.example/ads/file.js", null), null);
  assert.equal(rules.urlPatternMatches("/ads/a", "|/ads/^^"), false);
});

test("cosmetic payload is host scoped, respects pause, and includes dynamic and procedural rules", () => {
  const cosmeticAsset = [
    "candy-test-cosmetic:2",
    "# Hide rules: 2",
    "# Exception rules: 1",
    "# Generic hide exceptions: 0",
    `A\tnews.example\t-\t${encode(".allowed")}`,
    `H\tnews.example\t-\t${encode(".allowed")}`,
    `H\tnews.example\t-\t${encode(".scoped-ad")}`,
  ].join("\n");
  const proceduralAsset = [
    "candy-procedural-cosmetic:1",
    "# Rules: 1",
    `H\tnews.example\t${encode(".sponsor")}\t${encode("Sponsored")}\ti`,
  ].join("\n");
  const staticRules = {
    cosmetics: rules.parseCosmetic(cosmeticAsset, "candy-test-cosmetic:2"),
    procedural: rules.parseProcedural(proceduralAsset),
    candyDefaults: [],
  };
  const policy = {
    pageHost: "news.example",
    blockAds: true,
    hideConsent: false,
    cookieBannerRemovalDisabled: true,
    pausedHosts: [],
    cosmetics: [{ id: "dynamic", h: "news.example", s: ".personal-ad" }],
  };

  const payload = rules.cosmeticPayload(staticRules, policy, "cdn.news.example");
  assert.ok(payload.selectors.includes(".scoped-ad"));
  assert.ok(payload.selectors.includes(".personal-ad"));
  assert.ok(!payload.selectors.includes(".allowed"));
  assert.equal(payload.procedural.length, 1);
  const paused = rules.cosmeticPayload(
    staticRules,
    { ...policy, pausedHosts: ["news.example"] },
    "news.example",
  );
  assert.equal(paused.selectors.length, 0);
  assert.equal(paused.procedural.length, 0);
});

test("public suffix wildcard matching mirrors Candy host rules", () => {
  assert.equal(rules.hostPatternMatches("sub.direct-cloud.co.uk", "direct-cloud.*"), true);
  assert.equal(rules.hostPatternMatches("direct-cloud.invalid.example", "direct-cloud.*"), false);
  assert.equal(rules.registrableDomain("cdn.news.co.uk"), "news.co.uk");
});

test("Reddit consent policy exposes only the observed dialog selector", () => {
  const candyDefaults = rules.parseCandyDefaults(fs.readFileSync(
    new URL("../app/src/main/assets/candy_default_rules.txt", import.meta.url),
    "utf8",
  ));
  const payload = rules.cosmeticPayload(
    { cosmetics: [], procedural: [], candyDefaults },
    {
      pageHost: "www.reddit.com",
      blockAds: false,
      hideConsent: true,
      cookieBannerRemovalDisabled: false,
      pausedHosts: [],
      cosmetics: [],
    },
    "www.reddit.com",
  );

  assert.deepEqual(Array.from(payload.selectors), ["#data-protection-consent-dialog"]);
});

test("Candy cookie defaults parse before the Gecko privacy host becomes ready", () => {
  const readAsset = (name) => fs.readFileSync(
    new URL(`../app/src/main/assets/${name}`, import.meta.url),
    "utf8",
  );
  assert.equal(rules.parseCandyDefaults(readAsset("candy_default_rules.txt")).length, 49);
});

test("safe-area policy push has a bounded content-side race fallback", () => {
  const bridge = fs.readFileSync(
    new URL("../app/src/gecko/assets/candy_privacy/content_top_inset_bridge.js", import.meta.url),
    "utf8",
  );
  const background = fs.readFileSync(
    new URL("../app/src/gecko/assets/candy_privacy/background.js", import.meta.url),
    "utf8",
  );

  assert.match(background, /contentPolicyRetryDelaysMillis/);
  assert.match(background, /scheduleContentPolicy\(details\.tabId\)/);
  assert.match(background, /const currentPolicy = token && policiesByToken\.get\(token\)/);
  assert.match(background, /latestPolicyRevisionByToken/);
  assert.match(background, /message\.revision < latestRevision/);
  assert.match(bridge, /policyRetryDelaysMillis/);
  assert.match(bridge, /if \(policyReady\) return/);
  assert.match(bridge, /policyRetryIndex >= policyRetryDelaysMillis\.length/);
  assert.equal((bridge.match(/policyRetryIndex = 0;/g) || []).length, 1);
  assert.match(background, /ready: Boolean\(policy\)/);
  assert.match(background, /revision: Number\.isSafeInteger\(policy\?\.revision\)/);
  assert.match(bridge, /revision < state\.revision/);
  assert.match(background, /safeAreaLayoutQuietPeriodMillis/);
  assert.match(background, /safeAreaRequiredFailureCount/);
  assert.match(bridge, /safeAreaLayoutQuietPeriodMillis/);
  assert.match(bridge, /safeAreaRequiredFailureCount/);
  assert.match(bridge, /revision !== state\.revision/);
  assert.match(bridge, /revision,/);
  assert.match(background, /policy\.revision === message\.revision/);
  assert.doesNotMatch(bridge, /console\.(?:log|warn|error)/);
});

test("privacy host uses required MV2 web origins for document-start scripts", () => {
  const manifest = JSON.parse(fs.readFileSync(
    new URL("../app/src/gecko/assets/candy_privacy/manifest.json", import.meta.url),
    "utf8",
  ));

  assert.equal(manifest.manifest_version, 2);
  assert.ok(manifest.permissions.includes("<all_urls>"));
  assert.ok(manifest.permissions.includes("privacy"));
  assert.equal(manifest.host_permissions, undefined);
  assert.equal(manifest.content_scripts[0].all_frames, false);
  assert.deepEqual(
    manifest.content_scripts[0].js,
    ["web_text_operations.js", "web_text_bridge.js", "page_text.js", "form_drafts.js", "form_drafts_bridge.js", "force_page_zoom.js", "content_top_inset_bridge.js", "text_input_occlusion.js", "content_top_inset.js", "content_safe_area_reddit.js", "content_safe_area_prototype.js"],
  );
  assert.equal(manifest.content_scripts[1].all_frames, true);
});

test("WebRTC policies use fail-closed ordering and acknowledge verified settings", async () => {
  let nativeMessageListener;
  const operations = [];
  const postedNativeMessages = [];
  const setting = (name, defaultValue) => {
    let value = defaultValue;
    let controlled = false;
    return {
      set: async (details) => {
        operations.push(`${name}:set:${details.value}`);
        value = details.value;
        controlled = true;
      },
      clear: async () => {
        operations.push(`${name}:clear`);
        value = defaultValue;
        controlled = false;
      },
      get: async () => ({
        value,
        levelOfControl: controlled ?
          "controlled_by_this_extension" : "controllable_by_this_extension",
      }),
    };
  };
  const backgroundContext = vm.createContext({
    URL,
    Map,
    Set,
    Array,
    Promise,
    Number,
    String,
    Boolean,
    setTimeout,
    clearTimeout,
    CandyPrivacyRules: {},
    CandyPrivacySignals: { requestHeaders: (headers) => headers || [] },
    browser: {
      privacy: {
        network: {
          peerConnectionEnabled: setting("peer", true),
          webRTCIPHandlingPolicy: setting("ip", "default"),
        },
      },
      runtime: {
        getURL: (path) => path,
        connectNative: () => ({
          postMessage: (message) => postedNativeMessages.push(message),
          onMessage: { addListener: (listener) => { nativeMessageListener = listener; } },
          onDisconnect: { addListener: () => {} },
        }),
        onMessage: { addListener: () => {} },
      },
      tabs: {
        sendMessage: () => Promise.resolve(),
        onRemoved: { addListener: () => {} },
      },
      webRequest: {
        onBeforeRequest: { addListener: () => {} },
        onBeforeSendHeaders: { addListener: () => {} },
        onHeadersReceived: { addListener: () => {} },
        onErrorOccurred: { addListener: () => {} },
      },
    },
  });
  vm.runInContext(
    fs.readFileSync(
      new URL("../app/src/gecko/assets/candy_privacy/background.js", import.meta.url),
      "utf8",
    ),
    backgroundContext,
  );

  nativeMessageListener({
    type: "webrtc-policy",
    protocolVersion: 2,
    revision: 1,
    peerConnectionsEnabled: true,
    ipHandlingPolicy: "proxy_only",
  });
  await new Promise((resolve) => setImmediate(resolve));
  assert.deepEqual(operations, ["ip:set:proxy_only", "peer:clear"]);

  operations.length = 0;
  nativeMessageListener({
    type: "webrtc-policy",
    protocolVersion: 2,
    revision: 2,
    peerConnectionsEnabled: true,
    ipHandlingPolicy: "default_public_interface_only",
  });
  await new Promise((resolve) => setImmediate(resolve));
  assert.deepEqual(operations, ["ip:set:default_public_interface_only", "peer:clear"]);

  operations.length = 0;
  nativeMessageListener({
    type: "webrtc-policy",
    protocolVersion: 2,
    revision: 3,
    peerConnectionsEnabled: true,
    ipHandlingPolicy: "disable_non_proxied_udp",
  });
  await new Promise((resolve) => setImmediate(resolve));
  assert.deepEqual(operations, ["ip:set:disable_non_proxied_udp", "peer:clear"]);

  operations.length = 0;
  nativeMessageListener({
    type: "webrtc-policy",
    protocolVersion: 2,
    revision: 4,
    peerConnectionsEnabled: false,
    ipHandlingPolicy: null,
  });
  await new Promise((resolve) => setImmediate(resolve));
  assert.deepEqual(operations, ["peer:set:false", "ip:clear"]);

  operations.length = 0;
  nativeMessageListener({
    type: "webrtc-policy",
    protocolVersion: 2,
    revision: 5,
    peerConnectionsEnabled: true,
    ipHandlingPolicy: null,
  });
  await new Promise((resolve) => setImmediate(resolve));
  assert.deepEqual(operations, ["peer:clear", "ip:clear"]);
  assert.deepEqual(
    postedNativeMessages
      .filter((message) => message.type === "webrtc-policy-ready")
      .map((message) => message.revision),
    [1, 2, 3, 4, 5],
  );
});

test("tabless Service Worker requests stay allowed while unbound tabs fail closed", async () => {
  let nativeMessageListener;
  let beforeRequestListener;
  let beforeSendHeadersListener;
  let runtimeMessageListener;
  const backgroundContext = vm.createContext({
    URL,
    Map,
    Set,
    Array,
    Promise,
    Number,
    String,
    Boolean,
    setTimeout,
    clearTimeout,
    CandyPrivacyRules: {
      parseCandyDefaults: () => [],
      hostMatches: () => false,
    },
    CandyPrivacySignals: {
      registrationCode: () => "",
      requestHeaders: (headers, policy) => policy.doNotTrackEnabled ?
        [...headers, { name: "DNT", value: "1" }] : headers,
    },
    fetch: async () => ({ ok: true, text: async () => "" }),
    browser: {
      runtime: {
        getURL: (path) => path,
        connectNative: () => ({
          postMessage: () => {},
          onMessage: { addListener: (listener) => { nativeMessageListener = listener; } },
          onDisconnect: { addListener: () => {} },
        }),
        onMessage: { addListener: (listener) => { runtimeMessageListener = listener; } },
      },
      tabs: {
        sendMessage: () => Promise.resolve(),
        onRemoved: { addListener: () => {} },
      },
      contentScripts: { register: async () => ({ unregister: async () => {} }) },
      webRequest: {
        onBeforeRequest: {
          addListener: (listener) => { beforeRequestListener = listener; },
        },
        onBeforeSendHeaders: {
          addListener: (listener) => { beforeSendHeadersListener = listener; },
        },
        onHeadersReceived: { addListener: () => {} },
        onErrorOccurred: { addListener: () => {} },
      },
    },
  });
  vm.runInContext(
    fs.readFileSync(
      new URL("../app/src/gecko/assets/candy_privacy/background.js", import.meta.url),
      "utf8",
    ),
    backgroundContext,
  );
  const workerRequests = [
    { type: "script", url: "https://push.example/service-worker.js" },
    { type: "script", url: "https://cmp.inmobi.com/worker-import.js" },
    { type: "xmlhttprequest", url: "https://cmp.inmobi.com/push-content" },
  ];
  const assertWorkerRequestsAllowed = () => {
    for (const request of workerRequests) {
      assert.equal(beforeRequestListener({ ...request, tabId: -1 }).cancel, undefined);
      assert.equal(beforeRequestListener({ ...request, tabId: 99 }).cancel, true);
    }
    assert.equal(beforeSendHeadersListener({
      tabId: -1,
      requestHeaders: [{ name: "Accept", value: "application/json" }],
    }).requestHeaders, undefined);
  };
  assertWorkerRequestsAllowed();

  nativeMessageListener({
    type: "policy",
    protocolVersion: 2,
    token: "tab-token",
    revision: 1,
    privacySignalRevision: 1,
    animationPolicyRevision: 1,
    animationsEnabled: true,
    doNotTrackEnabled: true,
    globalPrivacyControlEnabled: false,
    navigationGeneration: 0,
    hideConsent: true,
  });
  await new Promise((resolve) => setImmediate(resolve));
  await runtimeMessageListener({ type: "bind", token: "tab-token" }, { tab: { id: 7 } });
  assert.equal(beforeRequestListener({ ...workerRequests[1], tabId: 7 }).cancel, true);
  assert.deepEqual(JSON.parse(JSON.stringify(beforeSendHeadersListener({
    tabId: 7,
    requestHeaders: [],
  }).requestHeaders)), [{ name: "DNT", value: "1" }]);
  assertWorkerRequestsAllowed();
});

test("newer privacy policy wins while older cookie rules are still loading", async () => {
  let resolveCookieAsset;
  let nativeMessageListener;
  let beforeRequestListener;
  let beforeSendHeadersListener;
  let headersReceivedListener;
  let headersReceivedExtraInfoSpec;
  const runtimeMessageListeners = [];
  const postedNativeMessages = [];
  const privacyOrdering = [];
  const privacyRegistrationAttempts = [];
  const privacyRegistrations = [];
  const backgroundContext = vm.createContext({
    URL,
    Map,
    Set,
    Array,
    Promise,
    Number,
    String,
    Boolean,
    setTimeout,
    clearTimeout,
    CandyPrivacyRules: {
      parseCandyDefaults: () => [],
      hostMatches: () => false,
      cosmeticPayload: () => ({ selectors: [], procedural: [] }),
    },
    CandyPrivacySignals: {
      registrationCode: (_settings, revision) => `/* privacy revision ${revision} */`,
      requestHeaders: (headers, policy) => {
        const filtered = (headers || []).filter((header) =>
          !["dnt", "sec-gpc"].includes(header.name.toLowerCase()),
        );
        if (policy.doNotTrackEnabled) filtered.push({ name: "DNT", value: "1" });
        if (policy.globalPrivacyControlEnabled) {
          filtered.push({ name: "Sec-GPC", value: "1" });
        }
        return filtered;
      },
    },
    CandyAnimationPolicy: {
      registrationCode: (revision) => `/* animation revision ${revision} */`,
      stylesheet: "* { animation-duration: 0s !important; }",
    },
    fetch: () => new Promise((resolve) => { resolveCookieAsset = resolve; }),
    browser: {
      runtime: {
        getURL: (path) => path,
        connectNative: () => ({
          postMessage: (message) => {
            postedNativeMessages.push(message);
            if (message.type === "policy-ready") privacyOrdering.push("policy-ready");
          },
          onMessage: { addListener: (listener) => { nativeMessageListener = listener; } },
          onDisconnect: { addListener: () => {} },
        }),
        onMessage: { addListener: (listener) => runtimeMessageListeners.push(listener) },
      },
      tabs: {
        sendMessage: () => Promise.resolve(),
        onRemoved: { addListener: () => {} },
      },
      contentScripts: {
        register: async (options) => {
          privacyOrdering.push(
            options.matchOriginAsFallback === true ? "register-primary" : "register-fallback",
          );
          privacyRegistrationAttempts.push(options);
          if (
            privacyRegistrationAttempts.length === 1 &&
            options.matchOriginAsFallback === true
          ) {
            throw new Error("matchOriginAsFallback is unsupported");
          }
          const registration = {
            options,
            unregistered: false,
            unregister: async () => { registration.unregistered = true; },
          };
          privacyRegistrations.push(registration);
          return registration;
        },
      },
      webRequest: {
        onBeforeRequest: {
          addListener: (listener) => { beforeRequestListener = listener; },
        },
        onBeforeSendHeaders: {
          addListener: (listener) => { beforeSendHeadersListener = listener; },
        },
        onHeadersReceived: {
          addListener: (listener, _filter, extraInfoSpec) => {
            headersReceivedListener = listener;
            headersReceivedExtraInfoSpec = extraInfoSpec;
          },
        },
        onErrorOccurred: { addListener: () => {} },
      },
    },
  });
  vm.runInContext(
    fs.readFileSync(
      new URL("../app/src/gecko/assets/candy_privacy/background.js", import.meta.url),
      "utf8",
    ),
    backgroundContext,
  );
  assert.equal(headersReceivedExtraInfoSpec.join(","), "responseHeaders");

  const initialPolicy = {
    type: "policy",
    protocolVersion: 2,
    token: "tab-token",
    revision: 1,
    privacySignalRevision: 1,
    animationPolicyRevision: 1,
    animationsEnabled: true,
    doNotTrackEnabled: true,
    globalPrivacyControlEnabled: true,
    navigationGeneration: 0,
    hideConsent: true,
  };
  nativeMessageListener(initialPolicy);
  nativeMessageListener({
    ...initialPolicy,
    revision: 2,
    hideConsent: false,
    safeAreaLayoutQuietPeriodMillis: 5000,
    safeAreaRequiredFailureCount: 0,
  });
  const readyRevisions = (token) => postedNativeMessages
    .filter((message) => message.type === "policy-ready" && message.token === token)
    .map((message) => message.revision);
  nativeMessageListener({ ...initialPolicy, token: "waiting-tab", hideConsent: false });
  nativeMessageListener({ ...initialPolicy, token: "waiting-tab", revision: 2 });
  await new Promise((resolve) => setImmediate(resolve));
  assert.deepEqual(readyRevisions("waiting-tab"), []);
  resolveCookieAsset({ ok: true, text: () => Promise.resolve("") });
  await new Promise((resolve) => setImmediate(resolve));
  assert.deepEqual(readyRevisions("waiting-tab"), [2]);
  assert.deepEqual(readyRevisions("tab-token"), [2]);

  assert.equal(privacyRegistrations.length, 1);
  assert.equal(privacyRegistrationAttempts.length, 2);
  assert.equal(privacyRegistrationAttempts[0].matchOriginAsFallback, true);
  assert.equal(privacyRegistrations[0].options.runAt, "document_start");
  assert.equal(privacyRegistrations[0].options.allFrames, true);
  assert.equal(privacyRegistrations[0].options.matchAboutBlank, true);
  assert.equal(privacyRegistrations[0].options.matchOriginAsFallback, undefined);
  assert.ok(
    privacyOrdering.indexOf("register-fallback") < privacyOrdering.indexOf("policy-ready"),
  );

  const sendRuntimeMessage = async (message, sender) => {
    for (const listener of runtimeMessageListeners) {
      const result = listener(message, sender);
      if (result !== undefined) return result;
    }
    return undefined;
  };
  const bound = await sendRuntimeMessage(
    { type: "bind", token: "waiting-tab" },
    { tab: { id: 8 } },
  );
  assert.equal(bound.revision, 2);
  await sendRuntimeMessage(
    { type: "bind", token: "tab-token" },
    { tab: { id: 7 } },
  );
  beforeRequestListener({
    type: "main_frame",
    tabId: 7,
    requestId: "request-404",
    url: "https://example.com/missing",
  });
  headersReceivedListener({
    type: "xmlhttprequest",
    tabId: 7,
    requestId: "request-subresource",
    url: "https://example.com/missing-api",
    statusCode: 404,
    responseHeaders: [{ name: "cf-mitigated", value: "challenge" }],
  });
  assert.equal(
    postedNativeMessages.some((message) => message.type === "main-frame-response"),
    false,
  );
  headersReceivedListener({
    type: "main_frame",
    tabId: 7,
    requestId: "request-404",
    url: "https://example.com/missing",
    statusCode: 404,
    responseHeaders: [{ name: "CF-Mitigated", value: " Challenge " }],
  });
  assert.deepEqual(
    JSON.parse(JSON.stringify(
      postedNativeMessages.find((message) => message.type === "main-frame-response"),
    )),
    {
      type: "main-frame-response",
      protocolVersion: 2,
      token: "tab-token",
      revision: 2,
      navigationGeneration: 0,
      url: "https://example.com/missing",
      statusCode: 404,
      cloudflareChallenge: true,
    },
  );
  beforeRequestListener({
    type: "main_frame",
    tabId: 7,
    requestId: "request-not-challenge",
    url: "https://example.com/ok",
  });
  headersReceivedListener({
    type: "main_frame",
    tabId: 7,
    requestId: "request-not-challenge",
    url: "https://example.com/ok",
    statusCode: 200,
    responseHeaders: [{ name: "cf-mitigated", value: "not-a-challenge" }],
  });
  assert.equal(
    Object.hasOwn(
      postedNativeMessages.filter((message) => message.type === "main-frame-response").at(-1),
      "cloudflareChallenge",
    ),
    false,
  );
  const policy = await sendRuntimeMessage(
    { type: "content-policy-request" },
    { tab: { id: 7 } },
  );

  assert.equal(policy.revision, 2);
  assert.equal(policy.safeAreaLayoutQuietPeriodMillis, 800);
  assert.equal(policy.safeAreaRequiredFailureCount, 2);
  const fallbackCount = postedNativeMessages.filter(
    (message) => message.type === "safe-area-fallback",
  ).length;
  await sendRuntimeMessage(
    { type: "safe-area-fallback", navigationGeneration: 0, revision: 1 },
    { tab: { id: 7 }, frameId: 0, url: "https://example.com/ok" },
  );
  assert.equal(
    postedNativeMessages.filter((message) => message.type === "safe-area-fallback").length,
    fallbackCount,
  );
  await sendRuntimeMessage(
    { type: "safe-area-fallback", navigationGeneration: 0, revision: 2 },
    { tab: { id: 7 }, frameId: 0, url: "https://example.com/ok" },
  );
  assert.equal(
    postedNativeMessages.filter((message) => message.type === "safe-area-fallback").at(-1).revision,
    2,
  );
  const backdropCount = postedNativeMessages.filter(
    (message) => message.type === "status-bar-backdrop",
  ).length;
  await sendRuntimeMessage(
    { type: "status-bar-backdrop", navigationGeneration: 0, revision: 1, themeColor: "#ff4500" },
    { tab: { id: 7 }, frameId: 0, url: "https://example.com/ok" },
  );
  assert.equal(
    postedNativeMessages.filter((message) => message.type === "status-bar-backdrop").length,
    backdropCount,
  );
  await sendRuntimeMessage(
    { type: "status-bar-backdrop", navigationGeneration: 0, revision: 2, themeColor: "#ff4500" },
    { tab: { id: 7 }, frameId: 0, url: "https://example.com/ok" },
  );
  assert.equal(
    postedNativeMessages.filter((message) => message.type === "status-bar-backdrop").at(-1).themeColor,
    "#ff4500",
  );
  await sendRuntimeMessage(
    { type: "status-bar-backdrop", navigationGeneration: 0, revision: 2, themeColor: null },
    { tab: { id: 7 }, frameId: 0, url: "https://example.com/ok" },
  );
  assert.equal(
    postedNativeMessages.filter((message) => message.type === "status-bar-backdrop").at(-1).themeColor,
    null,
  );
  for (const [revision, pageHost, outgoingHost] of [
    [3, "github.com", "lidl.de"],
    [4, "example.com", "github.com"],
  ]) {
    nativeMessageListener({
      type: "policy", protocolVersion: 2, token: "tab-token", revision,
      privacySignalRevision: 1, animationPolicyRevision: 1, animationsEnabled: true,
      doNotTrackEnabled: true, globalPrivacyControlEnabled: true, hideConsent: false,
      navigationGeneration: revision, pageHost,
    });
    await new Promise((resolve) => setImmediate(resolve));
    const currentPolicy = await sendRuntimeMessage(
      { type: "content-policy-request" }, { tab: { id: 7 } },
    );
    assert.equal(currentPolicy.pageHost, pageHost);
    for (const type of ["safe-area-fallback", "status-bar-backdrop"]) {
      const count = () => postedNativeMessages.filter((message) => message.type === type).length;
      const before = count();
      const message = { type, revision, navigationGeneration: revision, themeColor: "#ffffff" };
      await sendRuntimeMessage(message, {
        tab: { id: 7 }, frameId: 0, url: `https://${outgoingHost}/`,
      });
      await sendRuntimeMessage(message, {
        tab: { id: 7 }, frameId: 1, url: `https://${pageHost}/`,
      });
      assert.equal(count(), before, "Outgoing domain and child frames cannot relatch fallback");
      await sendRuntimeMessage(message, {
        tab: { id: 7 }, frameId: 0, url: `https://${pageHost.toUpperCase()}./route`,
      });
      assert.equal(count(), before + 1, "Current normalized host remains eligible");
    }
  }
  assert.deepEqual(readyRevisions("tab-token"), [2, 3, 4]);

  nativeMessageListener({
    type: "policy",
    protocolVersion: 2,
    token: "new-signals",
    revision: 1,
    privacySignalRevision: 2,
    animationPolicyRevision: 1,
    animationsEnabled: true,
    doNotTrackEnabled: false,
    globalPrivacyControlEnabled: false,
    navigationGeneration: 0,
    hideConsent: false,
  });
  nativeMessageListener({
    type: "policy",
    protocolVersion: 2,
    token: "stale-signals",
    revision: 1,
    privacySignalRevision: 1,
    animationPolicyRevision: 1,
    animationsEnabled: true,
    doNotTrackEnabled: true,
    globalPrivacyControlEnabled: true,
    navigationGeneration: 0,
    hideConsent: false,
  });
  await new Promise((resolve) => setImmediate(resolve));
  await sendRuntimeMessage(
    { type: "bind", token: "stale-signals" },
    { tab: { id: 8 } },
  );
  const staleRequestResult = beforeSendHeadersListener({
    tabId: 8,
    requestHeaders: [{ name: "DNT", value: "0" }, { name: "Sec-GPC", value: "0" }],
  });
  assert.deepEqual(JSON.parse(JSON.stringify(staleRequestResult.requestHeaders)), []);
  assert.equal(privacyRegistrations.length, 2);
  assert.equal(privacyRegistrationAttempts.length, 3);
  assert.equal(privacyRegistrationAttempts[2].matchOriginAsFallback, undefined);
  assert.equal(privacyRegistrations[0].unregistered, true);
  assert.match(privacyRegistrations[1].options.js[0].code, /privacy revision 2/);

  nativeMessageListener({
    type: "policy",
    protocolVersion: 2,
    token: "animations-disabled",
    revision: 1,
    privacySignalRevision: 2,
    doNotTrackEnabled: false,
    globalPrivacyControlEnabled: false,
    animationPolicyRevision: 2,
    animationsEnabled: false,
    navigationGeneration: 0,
    hideConsent: false,
  });
  await new Promise((resolve) => setImmediate(resolve));
  await new Promise((resolve) => setImmediate(resolve));
  const animationRegistration = privacyRegistrations.at(-1);
  assert.equal(privacyRegistrations.length, 3);
  assert.equal(animationRegistration.options.cssOrigin, "user");
  assert.equal(animationRegistration.options.runAt, "document_start");
  assert.equal(animationRegistration.options.allFrames, true);
  assert.match(animationRegistration.options.js[0].code, /animation revision 2/);

  nativeMessageListener({
    type: "policy",
    protocolVersion: 2,
    token: "animations-enabled",
    revision: 1,
    privacySignalRevision: 2,
    doNotTrackEnabled: false,
    globalPrivacyControlEnabled: false,
    animationPolicyRevision: 3,
    animationsEnabled: true,
    navigationGeneration: 0,
    hideConsent: false,
  });
  await new Promise((resolve) => setImmediate(resolve));
  await new Promise((resolve) => setImmediate(resolve));
  assert.equal(animationRegistration.unregistered, true);
  assert.equal(privacyRegistrations.length, 3);
});
