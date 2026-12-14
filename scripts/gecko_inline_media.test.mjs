import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { test } from "node:test";
import vm from "node:vm";

const asset = (name) => readFileSync(
  new URL(`../app/src/gecko/assets/candy_privacy/${name}`, import.meta.url),
  "utf8",
);

function candidateHarness() {
  const posted = [];
  const context = vm.createContext({
    inlineVideosByTab: new Map(),
    tokenByTab: new Map([[7, "token"]]),
    policiesByToken: new Map([[
      "token",
      { revision: 3, navigationGeneration: 2, inlineMediaPlayerEnabled: true, inlineMediaPlayerMode: "button_fullscreen" },
    ]]),
    nativePort: { postMessage: (message) => posted.push(message) },
    PROTOCOL_VERSION: 2,
    inlineVideoGestureHapticPhases: new Set([
      "rubberband-start",
      "rubberband-stop",
      "confirm",
    ]),
  });
  const source = asset("background.js")
    .split("function publishInlineVideoState(tabId) {")[1]
    .split("function scheduleContentPolicy(tabId) {")[0];
  vm.runInContext(`function publishInlineVideoState(tabId) {${source}`, context);
  return { context, posted };
}

const candidate = {
  type: "inline-video-state",
  revision: 3,
  navigationGeneration: 2,
  active: true,
  playing: true,
  presented: false,
  videoWidth: 1280,
  videoHeight: 720,
  area: 921600,
  documentNonce: "a".repeat(32),
  elementNonce: "b".repeat(32),
};

test("content policy uses inline mode when extension policy is missing or invalid", () => {
  const context = vm.createContext({
    boundedSafeAreaInteger: (_value, _minimum, _maximum, fallback) => fallback,
  });
  const source = asset("background.js")
    .split("function contentPolicy(policy) {")[1]
    .split("function publishContentPolicy(token, policy) {")[0];
  vm.runInContext(`function contentPolicy(policy) {${source}`, context);

  assert.equal(
    context.contentPolicy().inlineMediaPlayerMode,
    "button_inline_and_fullscreen",
  );
  assert.equal(
    context.contentPolicy({ inlineMediaPlayerMode: "future-mode" }).inlineMediaPlayerMode,
    "button_inline_and_fullscreen",
  );
  assert.equal(
    context.contentPolicy({ inlineMediaPlayerMode: "button_fullscreen" }).inlineMediaPlayerMode,
    "button_fullscreen",
  );
});

test("disabled extension policy survives sanitization and rejects stale open requests", () => {
  const context = vm.createContext({
    boundedSafeAreaInteger: (_value, _minimum, _maximum, fallback) => fallback,
  });
  const source = asset("background.js").split("function contentPolicy(policy) {")[1]
    .split("function publishContentPolicy(token, policy) {")[0];
  vm.runInContext(`function contentPolicy(policy) {${source}`, context);
  const policy = context.contentPolicy({ inlineMediaPlayerEnabled: true, inlineMediaPlayerMode: "disabled" });
  assert.equal(policy.inlineMediaPlayerMode, "disabled");
  assert.equal(policy.inlineMediaPlayerEnabled, false);
  const h = candidateHarness();
  h.context.updateInlineVideoState(candidate, { tab: { id: 7 }, frameId: 0 });
  h.context.policiesByToken.get("token").inlineMediaPlayerMode = "disabled";
  assert.equal(h.context.requestInlineVideoOpen({ ...candidate, mode: "disabled", expected: true }, { tab: { id: 7 }, frameId: 0 }), false);
});

test("inline candidate accepts only bounded top-frame video state", () => {
  const harness = candidateHarness();
  harness.context.updateInlineVideoState(candidate, { tab: { id: 7 }, frameId: 4 });
  assert.equal(harness.posted.length, 0);

  harness.context.updateInlineVideoState(candidate, { tab: { id: 7 }, frameId: 0 });
  assert.equal(harness.posted.length, 1);
  assert.deepEqual(
    JSON.parse(JSON.stringify(harness.posted[0])),
    {
      type: "inline-video-state",
      protocolVersion: 2,
      token: "token",
      revision: 3,
      navigationGeneration: 2,
      active: true,
      playing: true,
      presented: false,
      videoWidth: 1280,
      videoHeight: 720,
      documentNonce: "a".repeat(32),
      elementNonce: "b".repeat(32),
    },
  );

  harness.context.updateInlineVideoState(
    { ...candidate, active: false, videoWidth: 0, videoHeight: 0, area: 0 },
    { tab: { id: 7 }, frameId: 0 },
  );
  assert.equal(harness.posted[1].active, false);
});

test("inline candidate rejects malformed identity and dimensions", () => {
  for (const invalid of [
    { ...candidate, videoWidth: 16385 },
    { ...candidate, videoHeight: -1 },
    { ...candidate, area: Number.MAX_SAFE_INTEGER + 1 },
    { ...candidate, area: 4095 },
    { ...candidate, documentNonce: "author-data" },
    { ...candidate, elementNonce: "c".repeat(31) },
  ]) {
    const harness = candidateHarness();
    harness.context.updateInlineVideoState(invalid, { tab: { id: 7 }, frameId: 0 });
    assert.equal(harness.posted.length, 0);
  }
});

test("inline candidate rejects stale policy identity", () => {
  for (const stale of [
    { ...candidate, revision: 2 },
    { ...candidate, navigationGeneration: 1 },
  ]) {
    const harness = candidateHarness();
    harness.context.updateInlineVideoState(stale, { tab: { id: 7 }, frameId: 0 });
    assert.equal(harness.posted.length, 0);
  }
});

test("disabled inline player rejects and clears candidates", () => {
  const harness = candidateHarness();
  harness.context.updateInlineVideoState(candidate, { tab: { id: 7 }, frameId: 0 });
  harness.context.policiesByToken.get("token").inlineMediaPlayerEnabled = false;
  harness.context.updateInlineVideoState(candidate, { tab: { id: 7 }, frameId: 0 });

  assert.equal(harness.posted.length, 2);
  assert.equal(harness.posted[1].active, false);
});

test("inline open request requires top frame current policy and exact candidate", () => {
  const harness = candidateHarness();
  const sender = { tab: { id: 7 }, frameId: 0 };
  harness.context.updateInlineVideoState(candidate, sender);
  const request = {
    type: "inline-video-open-request",
    mode: "button_fullscreen",
    revision: 3,
    navigationGeneration: 2,
    documentNonce: candidate.documentNonce,
    elementNonce: candidate.elementNonce,
  };

  assert.equal(harness.context.requestInlineVideoOpen(request, sender), true);
  assert.deepEqual(
    JSON.parse(JSON.stringify(harness.posted[1])),
    {
      type: "inline-video-open-request",
      protocolVersion: 2,
      token: "token",
      revision: 3,
      navigationGeneration: 2,
      documentNonce: candidate.documentNonce,
      elementNonce: candidate.elementNonce,
      mode: "button_fullscreen",
      expected: true,
    },
  );
  assert.equal(
    harness.context.requestInlineVideoOpen({ ...request, expected: false }, sender),
    true,
  );
  assert.equal(harness.posted[2].expected, false);
  assert.equal(harness.posted[2].mode, undefined);

  for (const [invalid, invalidSender] of [
    [{ ...request, revision: 2 }, sender],
    [{ ...request, navigationGeneration: 1 }, sender],
    [{ ...request, elementNonce: "c".repeat(32) }, sender],
    [{ ...request, mode: "automatic" }, sender],
    [{ ...request, mode: undefined }, sender],
    [request, { tab: { id: 7 }, frameId: 2 }],
  ]) {
    assert.equal(harness.context.requestInlineVideoOpen(invalid, invalidSender), false);
  }
  assert.equal(harness.posted.length, 3);
});

function queuedInlineOpenHarness() {
  const background = candidateHarness();
  const sender = { tab: { id: 7 }, frameId: 0 };
  const policy = background.context.policiesByToken.get("token");
  policy.inlineMediaPlayerMode = "button_fullscreen";
  background.context.boundedSafeAreaInteger = (_value, _min, _max, fallback) => fallback;
  const backgroundSource = asset("background.js");
  vm.runInContext(
    `function contentPolicy(policy) {${backgroundSource
      .split("function contentPolicy(policy) {")[1]
      .split("function boundedSafeAreaInteger")[0]}`,
    background.context,
  );
  vm.runInContext(
    `function receiveOpen(message, sender) {
      if (message.type === "inline-video-open-request") {${backgroundSource
        .split('if (message.type === "inline-video-open-request") {')[1]
        .split('if (message.type === "inline-video-gesture-haptic")')[0]}
    }`,
    background.context,
  );
  const pending = [];
  const sent = [];
  const video = { isConnected: true };
  let currentVideo = video;
  let now = 0;
  const state = {
    inlineMediaPlayerEnabled: true,
    inlineMediaPlayerMode: "button_fullscreen",
    inlineOpenRequestKey: null,
    inlineOpenRequestTimer: null,
    inlineMediaPolicyRevision: 3,
    inlineMediaNavigationGeneration: 2,
  };
  const content = vm.createContext({
    candyPictureInPicturePlayback: state,
    candyInlineVideoDocumentNonce: candidate.documentNonce,
    candyInlineVideoElementNonce: () => candidate.elementNonce,
    candyInlineVideoForIdentity: () => currentVideo,
    currentCandyPictureInPictureVideo: () => currentVideo,
    candyVideoPresentationExpected: () => false,
    isCandyInlineVideoCandidate: (value) => value === currentVideo && value.isConnected,
    clearCandyInlineVideoOpenRequest: () => { state.inlineOpenRequestKey = null; },
    updateCandyInlineMediaPlayerPolicy: (updated) => {
      state.inlineMediaPlayerEnabled = updated.inlineMediaPlayerEnabled;
      state.inlineMediaPlayerMode = updated.inlineMediaPlayerMode;
      state.inlineMediaPolicyRevision = updated.revision;
      state.inlineMediaNavigationGeneration = updated.navigationGeneration;
    },
    reportCandyInlineVideoState: async () => {
      background.context.updateInlineVideoState({
        ...candidate,
        revision: state.inlineMediaPolicyRevision,
        navigationGeneration: state.inlineMediaNavigationGeneration,
      }, sender);
    },
    browser: {
      runtime: {
        sendMessage: (message) => {
          sent.push(message);
          return new Promise((resolve) => pending.push({ message, resolve }));
        },
      },
    },
    setTimeout: () => 1,
    performance: { now: () => now },
  });
  const contentSource = asset("content.js")
    .split("async function requestCandyInlineVideoOpen(video, enterFullscreen = false) {")[1]
    .split("async function requestCandyInlineVideoClose")[0];
  vm.runInContext(
    `async function requestCandyInlineVideoOpen(video, enterFullscreen = false) {${contentSource}`,
    content,
  );
  return {
    background,
    content,
    video,
    policy,
    state,
    sent,
    advanceTime: (elapsed) => { now += elapsed; },
    replaceVideo: () => { currentVideo = { isConnected: true }; },
    async deliver() {
      await new Promise((resolve) => setImmediate(resolve));
      const next = pending.shift();
      assert.ok(next, "Expected queued inline open request");
      next.resolve(await background.context.receiveOpen(next.message, sender));
      await new Promise((resolve) => setImmediate(resolve));
    },
    nativeOpens() {
      return background.posted.filter((message) => message.type === "inline-video-open-request");
    },
  };
}

function queuedInlineCloseHarness() {
  const h = queuedInlineOpenHarness();
  let cleared = 0;
  let reports = 0;
  Object.assign(h.state, { inlinePresentationExpected: true, presentedVideo: h.video, inlineControlsHost: {} });
  h.content.location = { href: "https://m.youtube.com/watch?v=close-policy-race" };
  h.content.document = { fullscreenElement: null };
  h.content.clearCandyInlineVideoPresentation = () => {
    cleared += 1;
    h.state.inlinePresentationExpected = false;
    h.state.presentedVideo = null;
  };
  const report = h.content.reportCandyInlineVideoState;
  h.content.reportCandyInlineVideoState = (video) => { reports += 1; return report(video); };
  const source = asset("content.js");
  const start = source.indexOf("async function requestCandyInlineVideoClose(video) {");
  const end = source.indexOf("\nfunction ", start + 1);
  vm.runInContext(source.slice(start, end), h.content);
  return { ...h, cleared: () => cleared, reports: () => reports };
}

test("queued close refreshes its exact candidate before forwarding current policy", async () => {
  const h = queuedInlineCloseHarness();
  const closed = h.content.requestCandyInlineVideoClose(h.video);
  await h.deliver();
  assert.equal(await closed, true);
  assert.equal(h.nativeOpens().length, 1);
  assert.equal(h.nativeOpens()[0].expected, false);
  assert.equal(h.nativeOpens()[0].mode, undefined);
  assert.equal(h.sent[0].mode, "button_fullscreen");
  assert.equal(h.cleared(), 1);
  assert.equal(h.reports(), 2);
});

test("queued close retries newer compatible policy only after a fresh exact candidate report", async () => {
  const h = queuedInlineCloseHarness();
  const closed = h.content.requestCandyInlineVideoClose(h.video);
  await new Promise((resolve) => setImmediate(resolve));
  assert.equal(h.sent[0].revision, 3);
  h.policy.revision = 4;
  await h.deliver();
  assert.equal(h.sent.length, 2);
  assert.equal(h.sent[1].revision, 4);
  await h.deliver();
  assert.equal(await closed, true);
  assert.equal(h.nativeOpens().length, 1);
  assert.equal(h.nativeOpens()[0].revision, 4);
  assert.equal(h.nativeOpens()[0].expected, false);
  assert.equal(h.cleared(), 1);
  assert.equal(h.reports(), 3);
});

for (const [reason, change] of [
  ["policy navigation", (h) => { h.policy.navigationGeneration = 3; }],
  ["policy mode", (h) => { h.policy.inlineMediaPlayerMode = "automatic"; }],
  ["disabled policy", (h) => { h.policy.inlineMediaPlayerEnabled = false; }],
  ["background candidate", (h) => {
    h.background.context.inlineVideosByTab.get(7).get(0).elementNonce = "c".repeat(32);
  }],
  ["video replacement", (h) => { h.state.presentedVideo = {}; }],
  ["same-video presentation replacement", (h) => { h.state.inlineControlsHost = {}; }],
  ["content navigation", (h) => { h.state.inlineMediaNavigationGeneration = 3; }],
  ["content mode", (h) => { h.state.inlineMediaPlayerMode = "automatic"; }],
  ["expired intent", (h) => { h.advanceTime(3000); }],
]) {
  test(`queued close cannot retry changed ${reason}`, async () => {
    const h = queuedInlineCloseHarness();
    const closed = h.content.requestCandyInlineVideoClose(h.video);
    await new Promise((resolve) => setImmediate(resolve));
    h.policy.revision = 4;
    change(h);
    await h.deliver();
    assert.equal(await closed, false);
    assert.equal(h.sent.length, 1);
    assert.equal(h.nativeOpens().length, 0);
    assert.equal(h.cleared(), 0);
  });
}

test("queued close retries only once across repeated policy publications", async () => {
  const h = queuedInlineCloseHarness();
  const closed = h.content.requestCandyInlineVideoClose(h.video);
  await new Promise((resolve) => setImmediate(resolve));
  h.policy.revision = 4;
  await h.deliver();
  h.policy.revision = 5;
  await h.deliver();
  assert.equal(await closed, false);
  assert.equal(h.sent.length, 2);
  assert.equal(h.nativeOpens().length, 0);
  assert.equal(h.cleared(), 0);
});

test("background close retry policy rejects missing mode nonces and non-top frames", () => {
  const h = queuedInlineCloseHarness();
  const sender = { tab: { id: 7 }, frameId: 0 };
  h.background.context.updateInlineVideoState(candidate, sender);
  h.policy.revision = 4;
  const close = { ...candidate, type: "inline-video-open-request", mode: "button_fullscreen", expected: false };
  assert.equal(h.background.context.inlineVideoOpenResponse(close, sender).retryPolicy.revision, 4);
  for (const [invalid, invalidSender] of [
    [{ ...close, mode: undefined }, sender],
    [{ ...close, documentNonce: "c".repeat(32) }, sender],
    [{ ...close, elementNonce: "c".repeat(32) }, sender],
    [close, { ...sender, frameId: 1 }],
    [{ ...close, revision: 5 }, sender],
  ]) {
    assert.deepEqual(
      JSON.parse(JSON.stringify(h.background.context.inlineVideoOpenResponse(invalid, invalidSender))),
      { forwarded: false },
    );
  }
});

test("queued inline open retries an inset policy revision for the same video and mode", async () => {
  const harness = queuedInlineOpenHarness();
  const opened = harness.content.requestCandyInlineVideoOpen(harness.video);
  await new Promise((resolve) => setImmediate(resolve));
  assert.equal(harness.sent[0].revision, 3);
  harness.policy.revision = 4;
  await harness.deliver();
  assert.equal(harness.sent.length, 2);
  assert.equal(harness.sent[1].revision, 4);
  await harness.deliver();

  assert.equal(await opened, true);
  assert.equal(harness.nativeOpens().length, 1);
  assert.equal(harness.nativeOpens()[0].revision, 4);
  assert.equal(harness.nativeOpens()[0].documentNonce, candidate.documentNonce);
  assert.equal(harness.nativeOpens()[0].elementNonce, candidate.elementNonce);
});

for (const [name, change] of [
  ["navigation", (harness) => { harness.policy.navigationGeneration = 3; }],
  ["content navigation", (harness) => { harness.state.inlineMediaNavigationGeneration = 3; }],
  ["disabled mode", (harness) => { harness.policy.inlineMediaPlayerEnabled = false; }],
  ["different mode", (harness) => { harness.policy.inlineMediaPlayerMode = "automatic"; }],
  ["background candidate", (harness) => {
    harness.background.context.inlineVideosByTab.get(7).get(0).elementNonce = "c".repeat(32);
  }],
  ["content candidate", (harness) => { harness.replaceVideo(); }],
  ["expired intent", (harness) => { harness.advanceTime(3000); }],
]) {
  test(`queued inline open does not retry changed ${name}`, async () => {
    const harness = queuedInlineOpenHarness();
    const opened = harness.content.requestCandyInlineVideoOpen(harness.video);
    await new Promise((resolve) => setImmediate(resolve));
    harness.policy.revision = 4;
    change(harness);
    await harness.deliver();

    assert.equal(await opened, false);
    assert.equal(harness.sent.length, 1);
    assert.equal(harness.nativeOpens().length, 0);
  });
}

test("queued inline open keeps a newer matching policy already applied to content", async () => {
  const harness = queuedInlineOpenHarness();
  const opened = harness.content.requestCandyInlineVideoOpen(harness.video);
  await new Promise((resolve) => setImmediate(resolve));
  harness.policy.revision = 4;
  harness.state.inlineMediaPolicyRevision = 4;
  await harness.deliver();
  await harness.deliver();

  assert.equal(await opened, true);
  assert.equal(harness.nativeOpens().length, 1);
  assert.equal(harness.nativeOpens()[0].revision, 4);
});

test("queued inline open retries at most once across repeated policy changes", async () => {
  const harness = queuedInlineOpenHarness();
  const opened = harness.content.requestCandyInlineVideoOpen(harness.video);
  await new Promise((resolve) => setImmediate(resolve));
  harness.policy.revision = 4;
  await harness.deliver();
  assert.equal(harness.sent.length, 2);
  harness.policy.revision = 5;
  await harness.deliver();

  assert.equal(await opened, false);
  assert.equal(harness.sent.length, 2);
  assert.equal(harness.nativeOpens().length, 0);
});

test("queued automatic open stops when playback pauses before a policy retry", async () => {
  const harness = queuedInlineOpenHarness();
  harness.policy.inlineMediaPlayerMode = "automatic";
  harness.state.inlineMediaPlayerMode = "automatic";
  harness.video.paused = false;
  const opened = harness.content.requestCandyInlineVideoOpen(harness.video);
  await new Promise((resolve) => setImmediate(resolve));
  assert.equal(harness.sent.length, 1);

  harness.policy.revision = 4;
  harness.video.paused = true;
  await harness.deliver();

  assert.equal(await opened, false);
  assert.equal(harness.sent.length, 1);
  assert.equal(harness.nativeOpens().length, 0);
});

test("automatic inline opening waits for playback and a decoded video frame", async () => {
  const video = {
    isConnected: true,
    readyState: 0,
    videoWidth: 0,
    videoHeight: 0,
    clientWidth: 400,
    clientHeight: 225,
    duration: 537,
    currentTime: 0,
    paused: true,
    ended: false,
  };
  const opened = [];
  const reports = [];
  const context = vm.createContext({
    candyPictureInPicturePlayback: {
      inlineMediaPlayerEnabled: true,
      inlineMediaPlayerMode: "automatic",
      inlinePresentationExpected: false,
      inlineOpenRequestKey: null,
      inlineMediaPolicyRevision: 3,
      inlineMediaNavigationGeneration: 2,
      presentedVideo: null,
    },
    candyInlineVideoDocumentNonce: candidate.documentNonce,
    candyInlineVideoElementNonce: () => candidate.elementNonce,
    candyInlineMediaPlayerStartsAutomatically: () => true,
    candyVideoPresentationExpected: () => false,
    isCandyInlineVideoCandidate: (value) => value === video,
    currentCandyPictureInPictureVideo: () => video,
    updateCandyInlineVideoAction: () => {},
    updateCandyInlineVideoControlsOverlay: () => {},
    candyInlineVideoControlsVisibilityLabel: () => "controls",
    requestCandyInlineVideoOpen: (value) => { opened.push(value); },
    browser: { runtime: { sendMessage: (message) => {
      reports.push(message);
      return Promise.resolve();
    } } },
  });
  const source = asset("content.js")
    .split("function reportCandyInlineVideoState(preferredVideo = null) {")[1]
    .split("function clearCandyInlineVideoState() {")[0];
  vm.runInContext(`function reportCandyInlineVideoState(preferredVideo = null) {${source}`, context);

  await context.reportCandyInlineVideoState();
  assert.equal(reports.at(-1).active, true);
  assert.equal(opened.length, 0, "thumbnail-only video must not open Candy controls");

  video.readyState = 1;
  video.videoWidth = 1280;
  video.videoHeight = 720;
  await context.reportCandyInlineVideoState();
  assert.equal(opened.length, 0, "metadata and intrinsic dimensions are not a decoded frame");

  video.readyState = 2;
  video.videoWidth = 0;
  await context.reportCandyInlineVideoState();
  assert.equal(opened.length, 0, "current data without intrinsic video width must not open");

  video.videoWidth = 1280;
  await context.reportCandyInlineVideoState();
  assert.equal(opened.length, 0, "preloaded paused YouTube video must keep its site thumbnail");

  video.paused = false;
  await context.reportCandyInlineVideoState();
  assert.deepEqual(opened, [video]);

  context.candyPictureInPicturePlayback.inlinePresentationExpected = true;
  context.candyPictureInPicturePlayback.presentedVideo = video;
  video.paused = true;
  await context.reportCandyInlineVideoState();
  assert.equal(reports.at(-1).presented, true, "pausing an open Candy player keeps it presented");
  assert.deepEqual(opened, [video]);
  assert.match(asset("content.js"), /"loadeddata"/);
});

test("acknowledged inline reporting survives transient fullscreen clipping", async () => {
  const video = {
    isConnected: true,
    ended: false,
    paused: false,
    videoWidth: 1280,
    videoHeight: 720,
    clientWidth: 400,
    clientHeight: 225,
  };
  const reports = [];
  const context = vm.createContext({
    candyPictureInPicturePlayback: {
      inlineMediaPlayerEnabled: true,
      inlinePresentationExpected: true,
      presentedVideo: video,
    },
    candyInlineVideoDocumentNonce: candidate.documentNonce,
    candyInlineVideoElementNonce: () => candidate.elementNonce,
    isCandyInlineVideoCandidate: () => false,
    currentCandyPictureInPictureVideo: () => null,
    updateCandyInlineVideoAction: () => {},
    updateCandyInlineVideoControlsOverlay: () => {},
    candyInlineMediaPlayerStartsAutomatically: () => false,
    browser: { runtime: { sendMessage: (message) => {
      reports.push(message);
      return Promise.resolve();
    } } },
  });
  const source = asset("content.js")
    .split("function reportCandyInlineVideoState(preferredVideo = null) {")[1]
    .split("function clearCandyInlineVideoState() {")[0];
  vm.runInContext(`function reportCandyInlineVideoState(preferredVideo = null) {${source}`, context);

  await context.reportCandyInlineVideoState();
  assert.equal(reports.at(-1).active, true);
  assert.equal(reports.at(-1).presented, true);
  assert.equal(reports.at(-1).elementNonce, candidate.elementNonce);
  video.ended = true;
  await context.reportCandyInlineVideoState();
  assert.equal(reports.at(-1).active, false, "ended video relinquishes presentation");
  video.ended = false;
  video.isConnected = false;
  await context.reportCandyInlineVideoState();
  assert.equal(reports.at(-1).presented, false, "detached video relinquishes presentation");
});

test("inline gesture haptics require exact presented top-frame video identity", () => {
  const harness = candidateHarness();
  const sender = { tab: { id: 7 }, frameId: 0 };
  const presented = { ...candidate, presented: true };
  harness.context.updateInlineVideoState(presented, sender);
  const request = {
    type: "inline-video-gesture-haptic",
    revision: 3,
    navigationGeneration: 2,
    documentNonce: candidate.documentNonce,
    elementNonce: candidate.elementNonce,
    phase: "rubberband-start",
  };

  assert.equal(harness.context.forwardInlineVideoGestureHaptic(request, sender), true);
  assert.deepEqual(
    JSON.parse(JSON.stringify(harness.posted[1])),
    {
      type: "inline-video-gesture-haptic",
      protocolVersion: 2,
      token: "token",
      revision: 3,
      navigationGeneration: 2,
      documentNonce: candidate.documentNonce,
      elementNonce: candidate.elementNonce,
      phase: "rubberband-start",
    },
  );

  for (const [invalid, invalidSender] of [
    [{ ...request, revision: 2 }, sender],
    [{ ...request, navigationGeneration: 1 }, sender],
    [{ ...request, elementNonce: "c".repeat(32) }, sender],
    [{ ...request, phase: "raw-pointer-delta" }, sender],
    [request, { tab: { id: 7 }, frameId: 2 }],
  ]) {
    assert.equal(harness.context.forwardInlineVideoGestureHaptic(invalid, invalidSender), false);
  }
  harness.context.updateInlineVideoState(candidate, sender);
  assert.equal(harness.context.forwardInlineVideoGestureHaptic(request, sender), false);
  assert.equal(harness.posted.length, 3);
});

test("picture in picture preparation stays bound to current policy and video identity", async () => {
  const nativeMessages = [];
  const contentMessages = [];
  const identity = {
    documentNonce: "a".repeat(32),
    elementNonce: "b".repeat(32),
  };
  const context = vm.createContext({
    policiesByToken: new Map([[
      "token",
      { revision: 3, navigationGeneration: 2 },
    ]]),
    tokenByTab: new Map([[7, "token"]]),
    nativePort: { postMessage: (message) => nativeMessages.push(message) },
    browser: {
      tabs: {
        sendMessage: (tabId, message, options) => {
          contentMessages.push({ tabId, message, options });
          return Promise.resolve({
            prepared: true,
            ...identity,
            videoLeft: 0,
            videoTop: 0,
            videoRight: 400,
            videoBottom: 225,
            viewportWidth: 400,
            viewportHeight: 225,
          });
        },
      },
    },
    PROTOCOL_VERSION: 2,
  });
  const source = asset("background.js")
    .split("function updatePictureInPicturePlayback(message) {")[1]
    .split("function updateInlineVideoPresentation(message) {")[0];
  vm.runInContext(`function updatePictureInPicturePlayback(message) {${source}`, context);
  const request = {
    token: "token",
    revision: 3,
    navigationGeneration: 2,
    requestId: 17,
    expected: true,
    ...identity,
  };

  context.updatePictureInPicturePlayback(request);
  await new Promise((resolve) => setImmediate(resolve));

  assert.equal(contentMessages.length, 1);
  assert.deepEqual(
    JSON.parse(JSON.stringify(contentMessages[0].options)),
    { frameId: 0 },
  );
  assert.equal(contentMessages[0].message.requestId, 17);
  assert.equal(nativeMessages.length, 1);
  assert.equal(nativeMessages[0].type, "picture-in-picture-playback-result");
  assert.equal(nativeMessages[0].prepared, true);
  context.updatePictureInPicturePlayback({ ...request, navigationGeneration: 1 });
  context.updatePictureInPicturePlayback({ ...request, elementNonce: "invalid" });
  await new Promise((resolve) => setImmediate(resolve));
  assert.equal(contentMessages.length, 1);
  assert.equal(nativeMessages.length, 1);

  context.updatePictureInPicturePlayback({
    token: "token",
    revision: 3,
    navigationGeneration: 2,
    requestId: 18,
    expected: false,
  });
  await new Promise((resolve) => setImmediate(resolve));
  assert.equal(contentMessages.length, 2);
  assert.equal(contentMessages[1].message.expected, false);
  assert.equal(contentMessages[1].message.documentNonce, undefined);
  assert.equal(nativeMessages.length, 2);
  assert.equal(nativeMessages[1].requestId, 18);
  assert.equal(nativeMessages[1].prepared, true);
});

test("repeated enabled policy reconciles inline state with new navigation identity", () => {
  let reports = 0;
  const context = vm.createContext({
    candyPictureInPicturePlayback: {
      candidates: new Set(),
      inlineMediaPlayerEnabled: false,
      inlineMediaPlayerMode: "button_fullscreen",
      inlineOpenRequestTimer: null,
      inlineOpenRequestKey: null,
      inlinePresentationExpected: false,
      inlineMediaPolicyRevision: 0,
      inlineMediaNavigationGeneration: 0,
      inlineMediaPlayerActionLabel: "Open in Candy Player",
      inlineMediaPlayerPlayLabel: "Play",
      inlineMediaPlayerPauseLabel: "Pause",
      inlineMediaPlayerSeekLabel: "Seek",
      presentedVideo: null,
      inlineStateFrame: null,
      inlineStateObserver: null,
    },
    self: {},
    top: null,
    document: {},
    MutationObserver: class {
      disconnect() {}
      observe() {}
    },
    requestAnimationFrame: (callback) => {
      callback();
      return null;
    },
    cancelAnimationFrame: () => {},
    setTimeout: (callback) => callback(),
    rememberCandyPictureInPictureVideos: () => {},
    updateCandyFullscreenVideoLayout: () => {},
    reportCandyInlineVideoState: () => { reports += 1; },
    clearCandyPictureInPicturePresentation: () => {},
    clearCandyInlineVideoState: () => {},
    removeCandyInlineVideoAction: () => {},
    removeCandyInlineVideoControlsOverlay: () => {},
    resetCandyInlineVideoControlsVisibility: () => {},
    updateCandyInlineVideoControlsOverlay: () => {},
    candyInlineVideoControlsVisibilityLabel: () => "controls",
    clearCandyInlineVideoOpenRequest: () => {},
    CANDY_INLINE_MEDIA_PLAYER_MODES: new Set([
      "button_fullscreen",
      "button_inline_and_fullscreen",
      "always_for_fullscreen",
      "automatic",
    ]),
  });
  context.top = context.self;
  const source = asset("content.js")
    .split("function scheduleCandyInlineVideoStateReport() {")[1]
    .split("function scheduleCandyPictureInPictureAlignment() {")[0];
  vm.runInContext(`function scheduleCandyInlineVideoStateReport() {${source}`, context);

  context.updateCandyInlineMediaPlayerEnabled(true, "button_fullscreen", 3, 2);
  context.updateCandyInlineMediaPlayerEnabled(true, "automatic", 4, 3);

  assert.equal(context.candyPictureInPicturePlayback.inlineMediaPolicyRevision, 4);
  assert.equal(context.candyPictureInPicturePlayback.inlineMediaNavigationGeneration, 3);
  assert.ok(reports >= 2);
});

test("inline presentation pins the clicked video across competing playback", () => {
  const clicked = { isConnected: true, visible: true, ended: false };
  const competing = { isConnected: true, visible: true, ended: false };
  const context = vm.createContext({
    candyPictureInPicturePlayback: {
      inlinePresentationExpected: true,
      presentedVideo: clicked,
    },
    isCandyInlineVideoCandidate: (video) => video?.isConnected && video.visible,
    currentCandyPictureInPictureVideo: () => competing,
  });
  const source = asset("content.js")
    .split("function candyPictureInPictureVideoToPresent(preferredVideo = null) {")[1]
    .split("function presentCandyPictureInPictureVideo(preferredVideo = null) {")[0];
  vm.runInContext(
    `function candyPictureInPictureVideoToPresent(preferredVideo = null) {${source}`,
    context,
  );

  assert.equal(context.candyPictureInPictureVideoToPresent(), clicked);
  clicked.visible = false;
  assert.equal(context.candyPictureInPictureVideoToPresent(), clicked,
    "fullscreen resize must retain the acknowledged video despite temporary clipping");
  clicked.ended = true;
  assert.equal(context.candyPictureInPictureVideoToPresent(), null);
  clicked.ended = false;
  clicked.isConnected = false;
  assert.equal(context.candyPictureInPictureVideoToPresent(), null);
  context.candyPictureInPicturePlayback.inlinePresentationExpected = false;
  assert.equal(context.candyPictureInPictureVideoToPresent(), competing);
});

test("expressive progress path stays bounded and becomes wobbly", () => {
  const context = vm.createContext({});
  const source = asset("content.js")
    .split("function candyWobblyProgressPath(value) {")[1]
    .split("function candyInlineVideoSitePlayer(video) {")[0];
  vm.runInContext(`function candyWobblyProgressPath(value) {${source}`, context);

  assert.equal(context.candyWobblyProgressPath(-20), "M 0 16");
  assert.equal(context.candyWobblyProgressPath(0), "M 0 16");
  assert.match(context.candyWobblyProgressPath(500), /^M 0 16 C /);
  assert.match(context.candyWobblyProgressPath(500), /500\.00 /);
  assert.match(context.candyWobblyProgressPath(500), /1[2-9]\.\d{2}/);
  assert.match(context.candyWobblyProgressPath(5_000), /1000\.00 /);
});

test("inline fullscreen swipe stays sticky before a bounded upward threshold", () => {
  const context = vm.createContext({
    CANDY_INLINE_FULLSCREEN_GESTURE_MIN_THRESHOLD_PX: 48,
    CANDY_INLINE_FULLSCREEN_GESTURE_MAX_THRESHOLD_PX: 96,
    CANDY_INLINE_FULLSCREEN_GESTURE_THRESHOLD_FRACTION: 0.13,
    CANDY_INLINE_FULLSCREEN_GESTURE_STICKY_FRACTION: 0.18,
  });
  const source = asset("content.js")
    .split("function candyInlineFullscreenGestureDirection(deltaX, deltaY, touchSlop) {")[1]
    .split("function candyInlineMediaPlayerShowsButton() {")[0];
  vm.runInContext(
    `function candyInlineFullscreenGestureDirection(deltaX, deltaY, touchSlop) {${source}`,
    context,
  );

  assert.equal(context.candyInlineFullscreenGestureDirection(0, -4, 10), "pending");
  assert.equal(context.candyInlineFullscreenGestureDirection(20, -20, 10), "rejected");
  assert.equal(context.candyInlineFullscreenGestureDirection(0, 20, 10), "rejected");
  assert.equal(context.candyInlineFullscreenGestureDirection(2, -20, 10), "up");

  const below = context.candyInlineFullscreenGestureUpdate(40, 400);
  const committed = context.candyInlineFullscreenGestureUpdate(52, 400);
  assert.equal(below.threshold, 52);
  assert.equal(below.shouldCommit, false);
  assert.ok(below.offset < 52 * 0.18);
  assert.equal(committed.shouldCommit, true);
  assert.equal(committed.offset, 52 * 0.18);
  assert.equal(context.candyInlineFullscreenGestureUpdate(500, 10_000).threshold, 96);
  assert.equal(context.candyInlineFullscreenGestureUpdate(10, 0).shouldCommit, false);

  const pointerUpSource = asset("content.js")
    .split('fullscreenGesture.addEventListener("pointerup", (event) => {')[1]
    .split('fullscreenGesture.addEventListener("pointercancel"')[0];
  assert.ok(
    pointerUpSource.indexOf("requestCandyInlineVideoFullscreen(video)") <
      pointerUpSource.indexOf('reportCandyInlineVideoGestureHaptic(video, "confirm")'),
    "fullscreen request must stay ahead of asynchronous bridge work in trusted pointerup",
  );
  assert.ok(
    pointerUpSource.indexOf('reportCandyInlineVideoGestureHaptic(video, "rubberband-stop")') <
      pointerUpSource.indexOf('reportCandyInlineVideoGestureHaptic(video, "confirm")'),
    "rubberband vibration must stop before fullscreen confirmation",
  );
});

test("inline fullscreen drag moves video and controls together and restores styles", () => {
  const properties = new Map([["transform", { value: "scale(1)", priority: "" }]]);
  const video = {
    isConnected: true,
    getBoundingClientRect: () => {
      const transform = properties.get("transform")?.value || "";
      const deltaY = Number(transform.match(/translate3d\(0, (-?[\d.]+)px/)?.[1] || 0);
      return { left: 0, right: 400, top: 100 + deltaY, bottom: 300 + deltaY };
    },
    style: {
      getPropertyValue: (name) => properties.get(name)?.value || "",
      getPropertyPriority: (name) => properties.get(name)?.priority || "",
      setProperty: (name, value, priority) => properties.set(name, { value, priority }),
      removeProperty: (name) => properties.delete(name),
    },
  };
  const hostProperties = new Map();
  const host = {
    isConnected: true,
    dataset: {},
    style: {
      setProperty: (name, value) => hostProperties.set(name, value),
    },
  };
  const context = vm.createContext({ Number });
  const source = asset("content.js")
    .split("function setCandyInlineFullscreenGestureOffset(gesture, host, offset) {")[1]
    .split("function removeCandyInlineVideoControlsOverlay() {")[0];
  vm.runInContext(
    `function setCandyInlineFullscreenGestureOffset(gesture, host, offset) {${source}`,
    context,
  );
  context.innerWidth = 400;
  context.innerHeight = 800;
  context.CANDY_INLINE_VIDEO_ACTION_SIZE_PX = 56;
  context.CANDY_INLINE_VIDEO_CONTROLS_HEIGHT_PX = 88;
  context.rememberCandyInlineVideoStableOrigin = () => {};
  context.setCandyInlineActionStyle = (element, name, value) => {
    element.style.setProperty(name, value);
  };
  const positionSource = asset("content.js")
    .split("function positionCandyInlineVideoControls(video, host) {")[1]
    .split("function createCandyInlineVideoControlsOverlay(video) {")[0];
  vm.runInContext(`function positionCandyInlineVideoControls(video, host) {${positionSource}`, context);

  const gesture = {
    video,
    baseTransform: "matrix(1, 0, 0, 1, 0, 0)",
    originalTransform: video.style.getPropertyValue("transform"),
    originalTransformPriority: video.style.getPropertyPriority("transform"),
  };
  context.setCandyInlineFullscreenGestureOffset(gesture, host, 9.36);
  assert.equal(
    properties.get("transform").value,
    "translate3d(0, -9.36px, 0) matrix(1, 0, 0, 1, 0, 0)",
  );
  assert.equal(hostProperties.get("transform"), "translate3d(0, -9.36px, 0)");
  assert.equal(host.dataset.fullscreenGestureOffset, "9.36");
  assert.equal(video.getBoundingClientRect().top, 90.64);
  context.positionCandyInlineVideoControls(video, host);
  assert.equal(hostProperties.get("top"), "100px");

  context.clearCandyInlineFullscreenGestureOffset(gesture, host);
  assert.equal(properties.get("transform").value, "scale(1)");
  assert.equal(hostProperties.get("transform"), "none");
  assert.equal(host.dataset.fullscreenGestureOffset, undefined);
  context.positionCandyInlineVideoControls(video, host);
  assert.equal(hostProperties.get("top"), "100px");
});

for (const rememberBeforeDrag of [true, false]) {
  test(`first swipe fullscreen return restores unshifted video and controls (snapshot=${rememberBeforeDrag})`, () => {
    const videoProperties = new Map();
    const videoAttributes = new Set();
    const hostProperties = new Map();
    const frames = [];
    const bounds = (top, height = 225) => ({
      left: 0, right: 400, top, bottom: top + height, width: 400, height,
    });
    const player = {
      isConnected: true,
      parentElement: null,
      offsetWidth: 400,
      offsetHeight: 225,
      getBoundingClientRect: () => bounds(100),
      style: { setProperty: () => {}, removeProperty: () => {} },
      setAttribute: () => {},
      removeAttribute: () => {},
      requestFullscreen: () => {
        context.document.fullscreenElement = player;
        return Promise.resolve();
      },
    };
    const video = {
      isConnected: true,
      offsetWidth: 400,
      offsetHeight: 225,
      getBoundingClientRect: () => {
        const transform = videoProperties.get("transform") || "";
        const drag = Number(transform.match(/translate3d\(0, (-?[\d.]+)px/)?.[1] || 0);
        const originY = videoAttributes.has("data-candy-inline-video-origin") ?
          Number.parseFloat(videoProperties.get("--candy-inline-video-origin-y") || "0") : 0;
        return bounds(100 + drag + originY);
      },
      style: {
        getPropertyValue: (name) => videoProperties.get(name) || "",
        getPropertyPriority: () => "",
        setProperty: (name, value) => videoProperties.set(name, value),
        removeProperty: (name) => videoProperties.delete(name),
      },
      setAttribute: (name) => videoAttributes.add(name),
      removeAttribute: (name) => videoAttributes.delete(name),
    };
    const host = {
      isConnected: true,
      dataset: {},
      style: { setProperty: (name, value) => hostProperties.set(name, value) },
    };
    const context = vm.createContext({
      video, host,
      candyPictureInPicturePlayback: {
        inlineMediaPlayerEnabled: true,
        inlinePresentationExpected: true,
        presentedVideo: video,
        inlineControlsHost: host,
        inlineFullscreenOrigin: null,
        inlineStableOrigin: null,
        inlineStateFrame: null,
        candidates: new Set([video]),
        expected: false,
      },
      candyUsesBackgroundVideoVisibilityFix: true,
      candyInlineVideoSitePlayer: () => player,
      CANDY_INLINE_VIDEO_FULLSCREEN_ORIGIN_ATTRIBUTE: "data-candy-inline-video-fullscreen-origin",
      CANDY_INLINE_VIDEO_FULLSCREEN_ORIGIN_TOP: "--candy-inline-video-fullscreen-origin-top",
      CANDY_INLINE_VIDEO_FULLSCREEN_ORIGIN_LEFT: "--candy-inline-video-fullscreen-origin-left",
      CANDY_INLINE_VIDEO_FULLSCREEN_ORIGIN_STYLE_ATTRIBUTE: "data-candy-inline-video-fullscreen-origin-style",
      CANDY_INLINE_VIDEO_ORIGIN_ATTRIBUTE: "data-candy-inline-video-origin",
      CANDY_INLINE_VIDEO_ORIGIN_X: "--candy-inline-video-origin-x",
      CANDY_INLINE_VIDEO_ORIGIN_Y: "--candy-inline-video-origin-y",
      CANDY_INLINE_VIDEO_ORIGIN_SCALE_X: "--candy-inline-video-origin-scale-x",
      CANDY_INLINE_VIDEO_ORIGIN_SCALE_Y: "--candy-inline-video-origin-scale-y",
      CANDY_INLINE_VIDEO_ACTION_SIZE_PX: 56,
      CANDY_INLINE_VIDEO_CONTROLS_HEIGHT_PX: 88,
      document: {
        fullscreenElement: null,
        documentElement: { appendChild: () => {} },
        createElement: () => ({ setAttribute: () => {}, remove: () => {} }),
      },
      getComputedStyle: () => ({ top: "0px", left: "0px" }),
      innerWidth: 400, innerHeight: 800, scrollX: 0, scrollY: 0,
      location: { href: "https://m.youtube.com/watch?v=first-swipe" },
      requestAnimationFrame: (callback) => { frames.push(callback); return frames.length; },
      cancelAnimationFrame: () => {},
      clearTimeout: () => {},
      setCandyInlineActionStyle: (element, name, value) => element.style.setProperty(name, value),
      candyInlineVideoTapIsEligible: () => false,
      cancelPendingTap: () => {},
      rememberCandyPictureInPictureVideos: () => {},
      reportCandyInlineVideoGestureHaptic: () => {},
      updateFullscreenGesture: () => ({ update: { shouldCommit: true }, thresholdChanged: false }),
    });
    const source = asset("content.js");
    const load = (start, end) => vm.runInContext(
      start + source.split(start)[1].split(end)[0], context,
    );
    load("function rememberCandyInlineVideoStableOrigin(video) {", "function clearCandyInlineVideoSiteControls() {");
    load("function setCandyInlineFullscreenGestureOffset(gesture, host, offset) {", "function removeCandyInlineVideoControlsOverlay() {");
    load("function positionCandyInlineVideoControls(video, host) {", "function createCandyInlineVideoControlsOverlay(video) {");
    load("function clearCandyInlineVideoFullscreenOrigin() {", "function reportCandyInlineVideoGestureHaptic(video, phase) {");
    load("function scheduleCandyInlineVideoStateReport() {", "function stopCandyInlineVideoStateObservation() {");
    load("const finishFullscreenGesture = (stopHaptic = true) => {", "  const updateFullscreenGesture = ");
    const pointerUp = source.split('fullscreenGesture.addEventListener("pointerup", (event) => {')[1]
      .split('  }, { passive: false });')[0];
    vm.runInContext(`function pointerUp(event) {${pointerUp}}`, context);
    context.reportCandyInlineVideoState = () => context.positionCandyInlineVideoControls(video, host);
    context.activeFullscreenGesture = {
      video, baseTransform: "", originalTransform: "", originalTransformPriority: "",
      rubberbandActive: false,
    };
    if (rememberBeforeDrag) context.positionCandyInlineVideoControls(video, host);
    context.setCandyInlineFullscreenGestureOffset(context.activeFullscreenGesture, host, 85);
    if (rememberBeforeDrag) {
      // The inline layout observer sees the gesture's video.style mutation before pointerup.
      context.scheduleCandyInlineVideoStateReport();
      frames.shift()();
    }
    assert.equal(video.getBoundingClientRect().top, 15);

    context.pointerUp({ isTrusted: true });
    context.document.fullscreenElement = null;
    context.reconcileCandyInlineVideoFullscreenOrigin();
    context.positionCandyInlineVideoControls(video, host);

    assert.equal(context.candyPictureInPicturePlayback.inlineFullscreenOrigin.videoBounds.top, 100);
    assert.deepEqual(video.getBoundingClientRect(), bounds(100));
    assert.equal(hostProperties.get("top"), "100px");
    assert.equal(hostProperties.get("height"), "225px");
    assert.equal(Number.parseFloat(hostProperties.get("top")) +
      Number.parseFloat(hostProperties.get("height")), 325);
    assert.equal(videoProperties.has("transform"), false);
  });
}

test("picture in picture suppresses and restores native video controls", () => {
  const context = vm.createContext({
    candyPictureInPictureOriginalControls: new WeakMap(),
  });
  const source = asset("content.js")
    .split("function updateCandyPictureInPictureVideoControls(video, expected) {")[1]
    .split("function clearCandyPictureInPictureVideoPresentation(video) {")[0];
  vm.runInContext(
    `function updateCandyPictureInPictureVideoControls(video, expected) {${source}`,
    context,
  );
  const video = { controls: true };

  context.updateCandyPictureInPictureVideoControls(video, true);
  assert.equal(video.controls, false);
  video.controls = true;
  context.updateCandyPictureInPictureVideoControls(video, true);
  assert.equal(video.controls, false);
  context.updateCandyPictureInPictureVideoControls(video, false);
  assert.equal(video.controls, true);

  video.controls = false;
  context.updateCandyPictureInPictureVideoControls(video, true);
  context.updateCandyPictureInPictureVideoControls(video, false);
  assert.equal(video.controls, false);
});

test("picture in picture cleanup removes offsets from every marked video", () => {
  const removedAttributes = [];
  const removedProperties = [];
  const staleVideo = {
    removeAttribute: (name) => removedAttributes.push(["stale", name]),
    style: {
      removeProperty: (name) => removedProperties.push(["stale", name]),
    },
  };
  const currentVideo = {
    removeAttribute: (name) => removedAttributes.push(["current", name]),
    style: {
      removeProperty: (name) => removedProperties.push(["current", name]),
    },
  };
  const context = vm.createContext({
    candyPictureInPicturePlayback: {
      alignmentFrame: null,
      alignmentMonitorFrame: null,
      layoutObserver: null,
      resizeObserver: null,
      pictureInPictureAncestors: [{
        removeAttribute: (name) => removedAttributes.push(["ancestor", name]),
      }],
      inlinePresentationExpected: true,
      presentedVideo: currentVideo,
    },
    CANDY_PICTURE_IN_PICTURE_ROOT_ATTRIBUTE: "data-candy-picture-in-picture",
    CANDY_PICTURE_IN_PICTURE_VIDEO_ATTRIBUTE: "data-candy-picture-in-picture-video",
    CANDY_PICTURE_IN_PICTURE_ANCESTOR_ATTRIBUTE: "data-candy-picture-in-picture-ancestor",
    CANDY_PICTURE_IN_PICTURE_STYLE_ATTRIBUTE: "data-candy-picture-in-picture-style",
    CANDY_PICTURE_IN_PICTURE_OFFSET_X: "--candy-picture-in-picture-offset-x",
    CANDY_PICTURE_IN_PICTURE_OFFSET_Y: "--candy-picture-in-picture-offset-y",
    clearCandyPictureInPictureVideoPresentation: (video) => {
      video?.removeAttribute("data-candy-picture-in-picture-video");
      video?.style.removeProperty("--candy-picture-in-picture-offset-x");
      video?.style.removeProperty("--candy-picture-in-picture-offset-y");
    },
    cancelAnimationFrame: () => {},
    document: {
      documentElement: { removeAttribute: () => {} },
      querySelectorAll: () => [staleVideo],
      querySelector: () => null,
    },
  });
  const source = asset("content.js")
    .split("function clearCandyPictureInPicturePresentation() {")[1]
    .split("function clearCandyInlineVideoPresentation() {")[0];
  vm.runInContext(
    `function clearCandyPictureInPicturePresentation() {${source}`,
    context,
  );

  context.clearCandyPictureInPicturePresentation();

  assert.deepEqual(
    JSON.parse(JSON.stringify(removedAttributes)),
    [
      ["ancestor", "data-candy-picture-in-picture-ancestor"],
      ["stale", "data-candy-picture-in-picture-video"],
      ["current", "data-candy-picture-in-picture-video"],
    ],
  );
  assert.equal(removedProperties.length, 4);
});

test("PiP ancestor ownership survives repeated presentation and follows reparenting", () => {
  const ancestorAttribute = "data-candy-picture-in-picture-ancestor";
  const rootAttribute = "data-candy-picture-in-picture";
  const videoAttribute = "data-candy-picture-in-picture-video";
  const styleAttribute = "data-candy-picture-in-picture-style";
  const mutations = [];
  const elements = [];
  const element = (name, parentElement = null, siteStyle = {}) => {
    const attributes = new Set();
    const properties = new Map();
    const node = {
      name, parentElement, siteStyle, isConnected: true,
      attributes,
      style: {
        setProperty: (key, value) => properties.set(key, value),
        getPropertyValue: (key) => properties.get(key) || "",
        removeProperty: (key) => properties.delete(key),
      },
      setAttribute(key) {
        attributes.add(key);
        if (key === ancestorAttribute) mutations.push([name, "set"]);
      },
      removeAttribute(key) {
        attributes.delete(key);
        if (key === ancestorAttribute) mutations.push([name, "remove"]);
      },
      hasAttribute: (key) => attributes.has(key),
      appendChild(child) { child.parentElement = node; },
      remove() { node.isConnected = false; node.parentElement = null; },
    };
    elements.push(node);
    return node;
  };
  const root = element("html");
  const body = element("body", root);
  const outer = element("outer", body);
  const player = element("player", outer, { transform: "translateY(80px)", overflowY: "hidden" });
  const video = element("video", player);
  video.controls = true;
  const styles = [];
  const state = {
    expected: true, inlinePresentationExpected: true, presentedVideo: video,
    pictureInPictureAncestors: [], alignmentFrame: null, alignmentMonitorFrame: null,
  };
  class Observer { observe() {} disconnect() {} }
  const context = vm.createContext({
    candyPictureInPicturePlayback: state,
    candyPictureInPictureOriginalControls: new WeakMap(),
    candyUsesBackgroundVideoVisibilityFix: true,
    CANDY_PICTURE_IN_PICTURE_ANCESTOR_ATTRIBUTE: ancestorAttribute,
    CANDY_PICTURE_IN_PICTURE_ROOT_ATTRIBUTE: rootAttribute,
    CANDY_PICTURE_IN_PICTURE_VIDEO_ATTRIBUTE: videoAttribute,
    CANDY_PICTURE_IN_PICTURE_STYLE_ATTRIBUTE: styleAttribute,
    CANDY_INLINE_VIDEO_CONTROLS_ATTRIBUTE: "data-candy-inline-video-controls",
    CANDY_PICTURE_IN_PICTURE_OFFSET_X: "--candy-picture-in-picture-offset-x",
    CANDY_PICTURE_IN_PICTURE_OFFSET_Y: "--candy-picture-in-picture-offset-y",
    MutationObserver: Observer, ResizeObserver: Observer,
    candyPictureInPictureVideoToPresent: () => video,
    alignCandyPictureInPictureVideo: () => {},
    scheduleCandyPictureInPictureAlignment: () => {},
    cancelAnimationFrame: () => {},
    getComputedStyle(node) {
      const protectedAncestor = root.hasAttribute(rootAttribute) &&
        styles.some((style) => style.isConnected) && node.hasAttribute(ancestorAttribute);
      return {
        transform: "none", translate: "none", scale: "none", filter: "none",
        perspective: "none", clipPath: "none", mask: "none", contain: "none",
        overflowX: "visible", overflowY: "visible",
        ...(protectedAncestor ? {} : node.siteStyle),
      };
    },
    document: {
      documentElement: root, body,
      createElement() { const style = element("style"); styles.push(style); return style; },
      querySelector: () => styles.find((style) => style.isConnected) || null,
      querySelectorAll: () => elements.filter((node) => node.hasAttribute(videoAttribute)),
    },
  });
  const source = asset("content.js");
  const controlsAndCleanup = source
    .split("function updateCandyPictureInPictureVideoControls(video, expected) {")[1]
    .split("function clearCandyInlineVideoPresentation() {")[0];
  vm.runInContext(
    `function updateCandyPictureInPictureVideoControls(video, expected) {${controlsAndCleanup}`,
    context,
  );
  const presentation = source
    .split("function presentCandyPictureInPictureVideo(preferredVideo = null) {")[1]
    .split("function rememberCandyPictureInPictureVideos() {")[0];
  vm.runInContext(
    `function presentCandyPictureInPictureVideo(preferredVideo = null) {${presentation}`,
    context,
  );

  context.presentCandyPictureInPictureVideo(video);
  for (let call = 0; call < 5; call += 1) {
    context.presentCandyPictureInPictureVideo(video);
    assert.equal(player.hasAttribute(ancestorAttribute), true,
      "Candy's own computed styles must not revoke ancestor protection");
  }
  assert.deepEqual(mutations, [["player", "set"]]);
  assert.equal(styles.length, 1);

  outer.siteStyle = { overflowY: "hidden" };
  context.presentCandyPictureInPictureVideo(video);
  assert.equal(outer.hasAttribute(ancestorAttribute), true);
  assert.deepEqual(mutations, [["player", "set"], ["outer", "set"]]);

  const replacement = element("replacement", body, { contain: "paint" });
  video.parentElement = replacement;
  context.presentCandyPictureInPictureVideo(video);
  assert.equal(player.hasAttribute(ancestorAttribute), false);
  assert.equal(outer.hasAttribute(ancestorAttribute), false);
  assert.equal(replacement.hasAttribute(ancestorAttribute), true);
  assert.deepEqual(mutations.slice(2), [
    ["player", "remove"], ["outer", "remove"], ["replacement", "set"],
  ]);

  video.style.setProperty("--candy-picture-in-picture-offset-y", "-80px");
  context.clearCandyPictureInPicturePresentation();
  assert.equal(replacement.hasAttribute(ancestorAttribute), false);
  assert.equal(root.hasAttribute(rootAttribute), false);
  assert.equal(video.hasAttribute(videoAttribute), false);
  assert.equal(video.style.getPropertyValue("--candy-picture-in-picture-offset-y"), "");
  assert.equal(video.controls, true);
  assert.equal(styles[0].isConnected, false);
  assert.equal(state.pictureInPictureAncestors.length, 0);
});

test("picture in picture restoration acknowledges after two rendered frames", async () => {
  const { context, renderFrame } = restorationHarness();
  let completed = false;
  const restoration = context.prepareCandyPictureInPicturePlayback({ expected: false })
    .then((result) => {
      completed = true;
      return result;
    });
  assert.equal(completed, false);
  await renderFrame();
  assert.equal(completed, false);
  await renderFrame();
  assert.equal((await restoration).prepared, true);
});

function restorationHarness() {
  const frames = new Map();
  const timers = new Map();
  const overlayBounds = [];
  let nextCallbackId = 0;
  let clock = 0;
  let siteTop = 100;
  let siteWidth = 400;
  const element = () => {
    const attributes = new Set();
    const properties = new Map();
    return {
      isConnected: true,
      parentElement: null,
      offsetWidth: 400,
      offsetHeight: 225,
      setAttribute: (name) => attributes.add(name),
      removeAttribute: (name) => attributes.delete(name),
      hasAttribute: (name) => attributes.has(name),
      style: {
        setProperty: (name, value) => properties.set(name, value),
        removeProperty: (name) => properties.delete(name),
        getPropertyValue: (name) => properties.get(name) || "",
      },
      remove: () => {},
    };
  };
  const player = element();
  const video = element();
  const root = element();
  const pipStyle = element();
  let pipStyleRemoved = false;
  pipStyle.remove = () => { pipStyleRemoved = true; };
  player.getBoundingClientRect = () => ({
    left: 0,
    top: siteTop + (player.hasAttribute("data-candy-inline-video-fullscreen-origin") ?
      Number.parseFloat(player.style.getPropertyValue("--candy-inline-video-fullscreen-origin-top")) : 0),
    width: siteWidth,
    height: 225,
  });
  video.getBoundingClientRect = () => {
    const bounds = player.getBoundingClientRect();
    return { ...bounds, right: bounds.left + bounds.width, bottom: bounds.top + bounds.height };
  };
  const host = element();
  host.getBoundingClientRect = () => video.getBoundingClientRect();
  const playback = {
    generation: 4,
    expected: false,
    inlinePresentationExpected: true,
    inlineMediaNavigationGeneration: 2,
    presentedVideo: video,
    inlineFullscreenOrigin: null,
    inlineControlsHost: host,
    inlineControlsVideo: video,
    alignmentFrame: null,
    alignmentMonitorFrame: null,
    pictureInPictureAncestors: [],
  };
  const context = vm.createContext({
    candyPictureInPicturePlayback: playback,
    candyPictureInPictureOriginalControls: new WeakMap(),
    candyInlineVideoDocumentNonce: candidate.documentNonce,
    candyInlineVideoElementNonces: new WeakMap([[video, candidate.elementNonce]]),
    candyUsesBackgroundVideoVisibilityFix: true,
    document: {
      fullscreenElement: null,
      documentElement: Object.assign(root, { appendChild: () => {} }),
      createElement: element,
      querySelectorAll: () => [video],
      querySelector: () => pipStyleRemoved ? null : pipStyle,
    },
    getComputedStyle: () => ({ top: "0px", left: "0px" }),
    innerWidth: 400, innerHeight: 800, scrollX: 0, scrollY: 0,
    location: { href: "https://m.youtube.com/watch?v=restore-readiness" },
    performance: { now: () => clock },
    requestAnimationFrame: (callback) => {
      frames.set(++nextCallbackId, callback);
      return nextCallbackId;
    },
    cancelAnimationFrame: (id) => frames.delete(id),
    setTimeout: (callback, delay) => {
      timers.set(++nextCallbackId, { callback, deadline: clock + delay });
      return nextCallbackId;
    },
    clearTimeout: (id) => timers.delete(id),
    updateCandyInlineVideoControlsOverlay: (currentVideo) => {
      assert.equal(currentVideo, video);
      overlayBounds.push(currentVideo.getBoundingClientRect());
    },
  });
  const source = asset("content.js");
  const load = (start, end) => vm.runInContext(
    start + source.split(start)[1].split(end)[0], context,
  );
  load("const CANDY_PICTURE_IN_PICTURE_ROOT_ATTRIBUTE =", "const CANDY_INLINE_MEDIA_PLAYER_MODES =");
  load("function updateCandyPictureInPictureVideoControls(video, expected) {", "function clearCandyInlineVideoPresentation() {");
  load("function clearCandyInlineVideoFullscreenOrigin() {", "function requestCandyInlineVideoFullscreen(video) {");
  load("function updateCandyPictureInPicturePlayback(expected) {", "function updateCandyInlineVideoPresentation(message) {");
  const renderFrame = async () => {
    clock += 16;
    const callbacks = Array.from(frames.values());
    frames.clear();
    callbacks.forEach((callback) => callback(clock));
    await new Promise((resolve) => setImmediate(resolve));
  };
  return {
    context, playback, player, video, root, frames, timers, renderFrame, overlayBounds, host,
    pipStyleRemoved: () => pipStyleRemoved,
    setLayout: (top, width) => { siteTop = top; siteWidth = width; },
    advanceClock: (value) => { clock = value; },
  };
}

test("PiP restoration waits for matching origin geometry and two stable frames", async () => {
  const { context, playback, player, video, root, renderFrame, overlayBounds,
    pipStyleRemoved, setLayout, advanceClock } = restorationHarness();
  context.preserveCandyInlineVideoFullscreenOrigin(video, player);
  const origin = playback.inlineFullscreenOrigin;
  playback.expected = true;
  context.updateCandyInlineVideoFullscreenOriginVisibility();
  root.setAttribute("data-candy-picture-in-picture");
  video.setAttribute("data-candy-picture-in-picture-video");
  setLayout(50, 320);
  let result;
  context.prepareCandyPictureInPicturePlayback({
    expected: false,
    documentNonce: candidate.documentNonce,
    elementNonce: candidate.elementNonce,
  }).then((value) => { result = value; });
  assert.equal(playback.generation, 5);
  assert.equal(pipStyleRemoved(), true);
  assert.equal(root.hasAttribute("data-candy-picture-in-picture"), false);
  assert.equal(video.hasAttribute("data-candy-picture-in-picture-video"), false);
  await renderFrame();
  await renderFrame();
  assert.equal(context.candyInlineVideoOriginLayoutMatches(origin), false);
  assert.equal(video.getBoundingClientRect().top, 50);
  assert.equal(result, undefined, "two frames must not acknowledge mismatching origin geometry");

  advanceClock(1_000);
  setLayout(50, 400);
  await renderFrame();
  assert.equal(video.getBoundingClientRect().top, 100);
  assert.equal(result, undefined, "one matching frame must not acknowledge restored geometry");
  await renderFrame();
  assert.equal(result?.prepared, true);
  assert.equal(overlayBounds.at(-1).top, origin.videoBounds.top);
  assert.equal(overlayBounds.at(-1).height, origin.videoBounds.height);
  assert.equal(playback.presentedVideo, video);
  assert.equal(playback.inlineFullscreenOrigin, origin);
  assert.equal(playback.inlineMediaNavigationGeneration, 2);
  assert.equal(playback.generation, 5);
});

test("PiP restoration preserves DOM fullscreen without applying the inline snapshot", async () => {
  const { context, playback, player, video, setLayout, renderFrame } = restorationHarness();
  context.preserveCandyInlineVideoFullscreenOrigin(video, player);
  playback.expected = true;
  context.document.fullscreenElement = player;
  setLayout(0, 800);
  const restoration = context.prepareCandyPictureInPicturePlayback({ expected: false });
  await renderFrame();
  await renderFrame();
  assert.equal((await restoration).prepared, true);
  assert.equal(video.getBoundingClientRect().top, 0);
});

test("direct fullscreen exit cannot acknowledge while DOM fullscreen remains active", async () => {
  const { context, player, video, setLayout, renderFrame } = restorationHarness();
  context.preserveCandyInlineVideoFullscreenOrigin(video, player);
  context.document.fullscreenElement = player;
  setLayout(0, 800);
  let result;
  context.prepareCandyPictureInPicturePlayback({ expected: false })
    .then((value) => { result = value; });

  await renderFrame();
  await renderFrame();
  assert.equal(result, undefined, "direct return must wait for DOM fullscreen to exit");

  context.document.fullscreenElement = null;
  setLayout(100, 400);
  await renderFrame();
  await renderFrame();
  assert.equal(result?.prepared, true);
  assert.equal(video.getBoundingClientRect().top, 100);
});

for (const surface of ["video", "controls"]) {
  test(`PiP restoration waits for the actual ${surface} rectangle after player layout matches`, async () => {
    const { context, player, video, host, renderFrame } = restorationHarness();
    context.preserveCandyInlineVideoFullscreenOrigin(video, player);
    const target = surface === "video" ? video : host;
    const originalBounds = target.getBoundingClientRect;
    target.getBoundingClientRect = () => {
      const bounds = originalBounds();
      return { ...bounds, top: bounds.top - 30, bottom: bounds.bottom - 30 };
    };
    let result;
    context.prepareCandyPictureInPicturePlayback({ expected: false })
      .then((value) => { result = value; });
    await renderFrame();
    await renderFrame();
    assert.equal(context.candyInlineVideoOriginLayoutMatches(
      context.candyPictureInPicturePlayback.inlineFullscreenOrigin,
    ), true);
    assert.equal(result, undefined);
    target.getBoundingClientRect = originalBounds;
    await renderFrame();
    assert.equal(result, undefined);
    await renderFrame();
    assert.equal(result?.prepared, true);
  });
}

for (const [reason, change] of [
  ["navigation generation", ({ playback }) => { playback.inlineMediaNavigationGeneration++; }],
  ["document URL", ({ context }) => { context.location.href += "&next=1"; }],
  ["video replacement", ({ playback }) => { playback.presentedVideo = {}; }],
  ["video detachment", ({ video }) => { video.isConnected = false; }],
  ["new PiP entry", ({ playback }) => { playback.expected = true; playback.generation++; }],
  ["superseding restore", ({ playback }) => { playback.generation++; }],
  ["closed inline presentation", ({ playback }) => { playback.inlinePresentationExpected = false; }],
]) {
  test(`PiP restoration cancels on ${reason}`, async () => {
    const harness = restorationHarness();
    const restoration = harness.context.prepareCandyPictureInPicturePlayback({ expected: false });
    await harness.renderFrame();
    change(harness);
    await harness.renderFrame();
    assert.equal((await restoration).prepared, false);
    assert.equal(harness.timers.size, 0);
  });
}

test("PiP restoration times out without animation frames and cancels its own work", async () => {
  const { context, frames, timers, advanceClock } = restorationHarness();
  const restoration = context.prepareCandyPictureInPicturePlayback({ expected: false });
  assert.equal(frames.size, 1);
  advanceClock(2_000);
  for (const timer of Array.from(timers.values())) {
    if (timer.deadline <= 2_000) timer.callback();
  }
  assert.equal((await restoration).prepared, false);
  assert.equal(frames.size, 0);
  assert.equal(timers.size, 0);
});

test("PiP restoration cannot succeed when a late frame runs before the timeout task", async () => {
  const { context, renderFrame, advanceClock } = restorationHarness();
  const restoration = context.prepareCandyPictureInPicturePlayback({ expected: false });
  await renderFrame();
  advanceClock(2_000);
  await renderFrame();
  assert.equal((await restoration).prepared, false);
});

test("PiP restoration requires consecutive stable frames after a second layout shift", async () => {
  const { context, renderFrame, setLayout } = restorationHarness();
  let result;
  context.prepareCandyPictureInPicturePlayback({ expected: false })
    .then((value) => { result = value; });
  await renderFrame();
  setLayout(130, 400);
  await renderFrame();
  assert.equal(result, undefined);
  await renderFrame();
  assert.equal(result?.prepared, true);
});

test("PiP return keeps original player box through a delayed parent shift", () => {
  const properties = new Map();
  const videoProperties = new Map();
  const videoAttributes = new Set();
  const frames = [];
  const timeouts = [];
  const attributes = new Set();
  let siteTop = 100;
  let siteWidth = 400;
  let videoLocalTop = 0;
  let clock = 0;
  const player = {
    isConnected: true,
    offsetWidth: 400,
    offsetHeight: 225,
    style: {
      setProperty: (name, value) => properties.set(name, value),
      removeProperty: (name) => properties.delete(name),
    },
    setAttribute: (name) => attributes.add(name),
    removeAttribute: (name) => attributes.delete(name),
    getBoundingClientRect: () => ({
      left: 0,
      top: siteTop + (attributes.has("data-candy-inline-video-fullscreen-origin") ?
        Number.parseFloat(properties.get("--candy-inline-video-fullscreen-origin-top") || "0") :
        0),
      width: siteWidth,
      height: 225,
    }),
  };
  const video = {
    isConnected: true,
    offsetWidth: 400,
    offsetHeight: 225,
    style: {
      setProperty: (name, value) => videoProperties.set(name, value),
      removeProperty: (name) => videoProperties.delete(name),
    },
    setAttribute: (name) => videoAttributes.add(name),
    removeAttribute: (name) => videoAttributes.delete(name),
    getBoundingClientRect: () => ({
      left: videoAttributes.has("data-candy-inline-video-origin") ?
        Number.parseFloat(videoProperties.get("--candy-inline-video-origin-x") || "0") : 0,
      top: player.getBoundingClientRect().top + videoLocalTop +
        (videoAttributes.has("data-candy-inline-video-origin") ?
          Number.parseFloat(videoProperties.get("--candy-inline-video-origin-y") || "0") : 0),
      width: 400 * (videoAttributes.has("data-candy-inline-video-origin") ?
        Number(videoProperties.get("--candy-inline-video-origin-scale-x") || 1) : 1),
      height: 225 * (videoAttributes.has("data-candy-inline-video-origin") ?
        Number(videoProperties.get("--candy-inline-video-origin-scale-y") || 1) : 1),
    }),
  };
  const context = vm.createContext({
    candyPictureInPicturePlayback: { inlineFullscreenOrigin: null, expected: false },
    candyUsesBackgroundVideoVisibilityFix: true,
    CANDY_INLINE_VIDEO_FULLSCREEN_ORIGIN_ATTRIBUTE: "data-candy-inline-video-fullscreen-origin",
    CANDY_INLINE_VIDEO_FULLSCREEN_ORIGIN_TOP: "--candy-inline-video-fullscreen-origin-top",
    CANDY_INLINE_VIDEO_FULLSCREEN_ORIGIN_LEFT: "--candy-inline-video-fullscreen-origin-left",
    CANDY_INLINE_VIDEO_FULLSCREEN_ORIGIN_STYLE_ATTRIBUTE:
      "data-candy-inline-video-fullscreen-origin-style",
    CANDY_INLINE_VIDEO_ORIGIN_ATTRIBUTE: "data-candy-inline-video-origin",
    CANDY_INLINE_VIDEO_ORIGIN_X: "--candy-inline-video-origin-x",
    CANDY_INLINE_VIDEO_ORIGIN_Y: "--candy-inline-video-origin-y",
    CANDY_INLINE_VIDEO_ORIGIN_SCALE_X: "--candy-inline-video-origin-scale-x",
    CANDY_INLINE_VIDEO_ORIGIN_SCALE_Y: "--candy-inline-video-origin-scale-y",
    document: {
      fullscreenElement: null,
      documentElement: { appendChild: () => {} },
      createElement: () => ({ setAttribute: () => {}, remove: () => {} }),
    },
    getComputedStyle: () => ({ top: "0px", left: "0px" }),
    innerWidth: 400,
    innerHeight: 800,
    scrollX: 0,
    scrollY: 0,
    location: { href: "https://m.youtube.com/watch?v=test" },
    performance: { now: () => clock },
    requestAnimationFrame: (callback) => { frames.push(callback); return frames.length; },
    cancelAnimationFrame: () => {},
    setTimeout: (callback) => { timeouts.push(callback); return timeouts.length; },
    clearTimeout: () => {},
  });
  const source = asset("content.js")
    .split("function clearCandyInlineVideoFullscreenOrigin() {")[1]
    .split("function requestCandyInlineVideoFullscreen(video) {")[0];
  vm.runInContext(`function clearCandyInlineVideoFullscreenOrigin() {${source}`, context);
  context.preserveCandyInlineVideoFullscreenOrigin(video, player);
  assert.equal(player.getBoundingClientRect().top, 100);
  assert.equal(attributes.has("data-candy-inline-video-fullscreen-origin"), true);
  context.candyPictureInPicturePlayback.expected = true;
  context.updateCandyInlineVideoFullscreenOriginVisibility();
  assert.equal(attributes.has("data-candy-inline-video-fullscreen-origin"), false);
  siteTop = 150;
  context.preserveCandyInlineVideoFullscreenOrigin(video, player);
  assert.equal(context.candyPictureInPicturePlayback.inlineFullscreenOrigin.bounds.top, 100);
  context.restoreCandyInlineVideoFullscreenOrigin();
  assert.equal(player.getBoundingClientRect().top, 150);

  context.candyPictureInPicturePlayback.expected = false;
  context.restoreCandyInlineVideoFullscreenOrigin();
  assert.equal(attributes.has("data-candy-inline-video-fullscreen-origin"), true);
  assert.equal(player.getBoundingClientRect().top, 100);
  const alreadyAlignedTop = properties.get("--candy-inline-video-fullscreen-origin-top");
  frames.shift()();
  assert.equal(properties.get("--candy-inline-video-fullscreen-origin-top"), alreadyAlignedTop);
  clock = 1_200;
  siteTop = 185;
  frames.shift()();
  assert.equal(player.getBoundingClientRect().top, 100);
  assert.equal(properties.get("--candy-inline-video-fullscreen-origin-top"), "-85px");
  assert.equal(video.getBoundingClientRect().top, 100);

  videoLocalTop = 40;
  frames.shift()();
  assert.equal(video.getBoundingClientRect().top, 100);
  assert.equal(videoProperties.get("--candy-inline-video-origin-y"), "-40px");

  context.scrollY = 40;
  siteTop = 145;
  frames.shift()();
  assert.equal(player.getBoundingClientRect().top, 60);
  context.preserveCandyInlineVideoFullscreenOrigin(video, player);
  assert.equal(context.candyPictureInPicturePlayback.inlineFullscreenOrigin.bounds.top, 100);
  siteTop = 200;
  context.restoreCandyInlineVideoFullscreenOrigin();
  assert.equal(player.getBoundingClientRect().top, 60);
  context.document.fullscreenElement = {};
  context.updateCandyInlineVideoFullscreenOriginVisibility();
  assert.equal(attributes.has("data-candy-inline-video-fullscreen-origin"), false);
  context.document.fullscreenElement = null;
  context.restoreCandyInlineVideoFullscreenOrigin();
  assert.equal(attributes.has("data-candy-inline-video-fullscreen-origin"), true);

  siteWidth = 320;
  context.reconcileCandyInlineVideoFullscreenOrigin();
  timeouts.shift()();
  assert.equal(context.candyPictureInPicturePlayback.inlineFullscreenOrigin, null);

  context.clearCandyInlineVideoFullscreenOrigin();
  assert.equal(properties.has("--candy-inline-video-fullscreen-origin-top"), false);
  assert.equal(attributes.has("data-candy-inline-video-fullscreen-origin"), false);
});

test("origin completion reconciles a late interpolated ancestor transform", () => {
  const playerProperties = new Map([["transform", "translateY(12px)"]]);
  const videoProperties = new Map();
  const playerAttributes = new Set();
  const videoAttributes = new Set();
  const frames = [];
  const mutationObservers = [];
  const documentListeners = [];
  let siteTop = 100;
  let clock = 0;
  const ancestor = {
    getBoundingClientRect: () => ({ left: 0, top: 0, width: 400, height: 225 }),
    parentElement: null,
  };
  const player = {
    isConnected: true,
    parentElement: ancestor,
    offsetWidth: 400,
    offsetHeight: 225,
    style: {
      setProperty: (name, value) => playerProperties.set(name, value),
      removeProperty: (name) => playerProperties.delete(name),
      getPropertyValue: (name) => playerProperties.get(name) || "",
    },
    setAttribute: (name) => playerAttributes.add(name),
    removeAttribute: (name) => playerAttributes.delete(name),
    getBoundingClientRect: () => ({
      left: 0,
      top: siteTop + (playerAttributes.has("data-candy-inline-video-fullscreen-origin") ?
        Number.parseFloat(playerProperties.get("--candy-inline-video-fullscreen-origin-top") || "0") :
        0),
      width: 400,
      height: 225,
    }),
  };
  const video = {
    isConnected: true,
    offsetWidth: 400,
    offsetHeight: 225,
    style: {
      setProperty: (name, value) => videoProperties.set(name, value),
      removeProperty: (name) => videoProperties.delete(name),
    },
    setAttribute: (name) => videoAttributes.add(name),
    removeAttribute: (name) => videoAttributes.delete(name),
    getBoundingClientRect: () => ({
      left: 0,
      top: player.getBoundingClientRect().top,
      width: 400,
      height: 225,
    }),
  };
  const context = vm.createContext({
    candyPictureInPicturePlayback: { inlineFullscreenOrigin: null, expected: false },
    candyUsesBackgroundVideoVisibilityFix: true,
    CANDY_INLINE_VIDEO_FULLSCREEN_ORIGIN_ATTRIBUTE: "data-candy-inline-video-fullscreen-origin",
    CANDY_INLINE_VIDEO_FULLSCREEN_ORIGIN_TOP: "--candy-inline-video-fullscreen-origin-top",
    CANDY_INLINE_VIDEO_FULLSCREEN_ORIGIN_LEFT: "--candy-inline-video-fullscreen-origin-left",
    CANDY_INLINE_VIDEO_FULLSCREEN_ORIGIN_STYLE_ATTRIBUTE:
      "data-candy-inline-video-fullscreen-origin-style",
    CANDY_INLINE_VIDEO_ORIGIN_ATTRIBUTE: "data-candy-inline-video-origin",
    CANDY_INLINE_VIDEO_ORIGIN_X: "--candy-inline-video-origin-x",
    CANDY_INLINE_VIDEO_ORIGIN_Y: "--candy-inline-video-origin-y",
    CANDY_INLINE_VIDEO_ORIGIN_SCALE_X: "--candy-inline-video-origin-scale-x",
    CANDY_INLINE_VIDEO_ORIGIN_SCALE_Y: "--candy-inline-video-origin-scale-y",
    document: {
      fullscreenElement: null,
      documentElement: { appendChild: () => {} },
      createElement: () => ({ setAttribute: () => {}, remove: () => {} }),
      addEventListener: (type, listener) => documentListeners.push({ type, listener }),
    },
    getComputedStyle: () => ({ top: "0px", left: "0px" }),
    innerWidth: 400,
    innerHeight: 800,
    scrollX: 0,
    scrollY: 0,
    location: { href: "https://m.youtube.com/watch?v=test" },
    performance: { now: () => clock },
    requestAnimationFrame: (callback) => { frames.push(callback); return frames.length; },
    cancelAnimationFrame: () => {},
    setTimeout: () => 1,
    clearTimeout: () => {},
    ResizeObserver: class {
      disconnect() {}
      observe() {}
    },
    scheduleCandyPictureInPictureAlignment: () => {},
    scheduleCandyInlineVideoStateReport: () => {},
    MutationObserver: class {
      constructor(callback) {
        this.callback = callback;
        this.observed = [];
        this.disconnected = false;
        mutationObservers.push(this);
      }

      observe(target, options) {
        this.observed.push({ target, options });
      }

      disconnect() {
        this.disconnected = true;
      }
    },
  });
  const source = asset("content.js")
    .split("function clearCandyInlineVideoFullscreenOrigin() {")[1]
    .split("function requestCandyInlineVideoFullscreen(video) {")[0];
  vm.runInContext(
    `function clearCandyInlineVideoFullscreenOrigin() {${source}`,
    context,
  );
  const completionSource = asset("content.js")
    .split('document.addEventListener("transitionend", scheduleCandyPictureInPictureAlignment, true);')[1]
    .split('window.addEventListener("visibilitychange", (event) => {')[0];
  vm.runInContext(completionSource, context);

  context.preserveCandyInlineVideoFullscreenOrigin(video, player);
  const observer = mutationObservers[0];
  assert.ok(observer);
  assert.ok(observer.observed.every(({ target }) => target !== player));

  clock = 6_501;
  siteTop = 132;
  observer.callback([{ target: ancestor, attributeName: "style" }]);
  assert.equal(frames.length, 1);
  frames.shift()();
  assert.equal(player.getBoundingClientRect().top, 100);
  assert.equal(playerProperties.get("transform"), "translateY(12px)");

  siteTop = 164;
  documentListeners
    .filter(({ type }) => type === "transitionend")
    .forEach(({ listener }) => listener({ target: ancestor }));
  assert.equal(frames.length, 1);
  frames.shift()();
  assert.equal(player.getBoundingClientRect().top, 100);
  assert.equal(frames.length, 0);

  context.clearCandyInlineVideoFullscreenOrigin();
  assert.equal(observer.disconnected, true);
});

test("first PiP expected message captures origin before video-only layout", () => {
  const calls = [];
  const video = { isConnected: true };
  const player = { isConnected: true };
  const context = vm.createContext({
    candyPictureInPicturePlayback: {
      expected: false,
      inlinePresentationExpected: true,
      presentedVideo: video,
      generation: 0,
    },
    candyInlineVideoSitePlayer: () => player,
    preserveCandyInlineVideoFullscreenOrigin: () => calls.push("capture"),
    updateCandyInlineVideoFullscreenOriginVisibility: () => calls.push("hide-origin"),
    removeCandyInlineVideoControlsOverlay: () => {},
    resetCandyInlineVideoControlsVisibility: () => {},
    rememberCandyPictureInPictureVideos: () => {},
    presentCandyPictureInPictureVideo: () => calls.push("video-only"),
    monitorCandyPictureInPictureAlignment: () => {},
    scheduleCandyPictureInPicturePlayback: () => {},
  });
  const source = asset("content.js")
    .split("function updateCandyPictureInPicturePlayback(expected) {")[1]
    .split("function nextCandyAnimationFrame() {")[0];
  vm.runInContext(`function updateCandyPictureInPicturePlayback(expected) {${source}`, context);

  context.updateCandyPictureInPicturePlayback(true);
  context.updateCandyPictureInPicturePlayback(true);
  assert.deepEqual(calls, ["capture", "hide-origin", "video-only", "hide-origin", "video-only"]);
});

test("fullscreen button keeps its origin through first presentation and PiP return", () => {
  const video = { isConnected: true, controls: true, parentElement: null };
  const otherVideo = { isConnected: true, controls: true, parentElement: null };
  const player = { isConnected: true };
  const origin = { video, player };
  const stableOrigin = { video, player };
  const context = vm.createContext({
    candyPictureInPicturePlayback: {
      expected: false,
      generation: 0,
      inlineControlsObserver: null,
      inlinePresentationResizeObserver: null,
      inlinePresentationLayoutObserver: null,
      inlinePresentationExpected: false,
      inlineFullscreenOrigin: null,
      inlineStableOrigin: null,
      presentedVideo: null,
    },
    candyInlineVideoOriginalControls: new WeakMap(),
    MutationObserver: class {
      disconnect() {}
      observe() {}
    },
    ResizeObserver: class {
      disconnect() {}
      observe() {}
    },
    isCandyInlineVideoCandidate: (candidate) => candidate === video || candidate === otherVideo,
    clearCandyInlineVideoOpenRequest: () => {},
    clearCandyInlineVideoControls: () => {},
    clearCandyInlineVideoFullscreenOrigin: () => {
      context.candyPictureInPicturePlayback.inlineFullscreenOrigin = null;
    },
    scheduleCandyInlineVideoStateReport: () => {},
    suppressCandyInlineVideoSiteControls: () => {},
    createCandyInlineVideoControlsOverlay: () => {},
    reportCandyInlineVideoState: () => {},
    candyInlineVideoSitePlayer: () => player,
    preserveCandyInlineVideoFullscreenOrigin: (candidate, sitePlayer) => {
      assert.equal(candidate, video);
      assert.equal(sitePlayer, player);
      if (!context.candyPictureInPicturePlayback.inlineFullscreenOrigin) {
        context.candyPictureInPicturePlayback.inlineFullscreenOrigin = origin;
      }
      if (!context.candyPictureInPicturePlayback.inlineStableOrigin) {
        context.candyPictureInPicturePlayback.inlineStableOrigin = stableOrigin;
      }
    },
    clearCandyPictureInPicturePresentation: () => {},
    restoreCandyInlineVideoFullscreenOrigin: () => {},
    updateCandyInlineVideoControlsOverlay: () => {},
    updateCandyInlineVideoFullscreenOriginVisibility: () => {},
    updateCandyFullscreenVideoLayout: () => {},
    removeCandyInlineVideoControlsOverlay: () => {},
    resetCandyInlineVideoControlsVisibility: () => {},
    rememberCandyPictureInPictureVideos: () => {},
    presentCandyPictureInPictureVideo: () => {},
    monitorCandyPictureInPictureAlignment: () => {},
    scheduleCandyPictureInPicturePlayback: () => {},
  });
  const presentSource = asset("content.js")
    .split("function presentCandyInlineVideo(video) {")[1]
    .split("function isCandyInlineVideoCandidate(video) {")[0];
  const pictureInPictureSource = asset("content.js")
    .split("function updateCandyPictureInPicturePlayback(expected) {")[1]
    .split("function nextCandyAnimationFrame() {")[0];
  vm.runInContext(
    `function presentCandyInlineVideo(video) {${presentSource}` +
      `function updateCandyPictureInPicturePlayback(expected) {${pictureInPictureSource}`,
    context,
  );

  context.preserveCandyInlineVideoFullscreenOrigin(video, player);
  assert.equal(context.presentCandyInlineVideo(video), true);
  assert.equal(context.candyPictureInPicturePlayback.inlineFullscreenOrigin, origin);
  assert.equal(context.candyPictureInPicturePlayback.inlineStableOrigin, stableOrigin);

  context.updateCandyPictureInPicturePlayback(true);
  context.updateCandyPictureInPicturePlayback(false);
  assert.equal(context.candyPictureInPicturePlayback.inlineFullscreenOrigin, origin);
  assert.equal(context.candyPictureInPicturePlayback.inlineStableOrigin, stableOrigin);

  assert.equal(context.presentCandyInlineVideo(otherVideo), true);
  assert.equal(context.candyPictureInPicturePlayback.inlineFullscreenOrigin, null);
  assert.equal(context.candyPictureInPicturePlayback.inlineStableOrigin, null);
});

test("inline video remembers its visible box before PiP host resize", () => {
  let top = 100;
  const player = {
    getBoundingClientRect: () => ({ left: 0, top, width: 400, height: 225 }),
    parentElement: null,
  };
  const video = {
    getBoundingClientRect: () => ({ left: 0, top, width: 400, height: 225 }),
  };
  const context = vm.createContext({
    candyPictureInPicturePlayback: {
      inlinePresentationExpected: true,
      presentedVideo: video,
      expected: false,
      inlineFullscreenOrigin: null,
      inlineStableOrigin: null,
    },
    candyInlineVideoSitePlayer: () => player,
    document: { fullscreenElement: null },
    getComputedStyle: () => ({ top: "0px", left: "0px" }),
    location: { href: "https://m.youtube.com/watch?v=test" },
    innerWidth: 400,
    innerHeight: 800,
    scrollX: 0,
    scrollY: 0,
  });
  const source = asset("content.js")
    .split("function rememberCandyInlineVideoStableOrigin(video) {")[1]
    .split("function clearCandyInlineVideoSiteControls() {")[0];
  vm.runInContext(`function rememberCandyInlineVideoStableOrigin(video) {${source}`, context);

  context.rememberCandyInlineVideoStableOrigin(video);
  const initial = context.candyPictureInPicturePlayback.inlineStableOrigin;
  assert.deepEqual(
    [initial.videoBounds.left, initial.videoBounds.top,
      initial.videoBounds.width, initial.videoBounds.height],
    [0, 100, 400, 225],
  );
  context.innerHeight = 400;
  top = 180;
  context.rememberCandyInlineVideoStableOrigin(video);
  assert.equal(context.candyPictureInPicturePlayback.inlineStableOrigin, initial);
});

test("PiP aligns a video inside a scaled YouTube player", () => {
  const properties = new Map();
  const scale = 0.75;
  const video = {
    isConnected: true,
    offsetWidth: 400,
    offsetHeight: 225,
    style: { setProperty: (name, value) => properties.set(name, value) },
    getBoundingClientRect: () => ({
      left: 50 + scale * Number.parseFloat(
        properties.get("--candy-picture-in-picture-offset-x") || "0",
      ),
      top: 100 + scale * Number.parseFloat(
        properties.get("--candy-picture-in-picture-offset-y") || "0",
      ),
      width: 400 * scale,
      height: 225 * scale,
    }),
  };
  const context = vm.createContext({
    candyPictureInPicturePlayback: { expected: true, presentedVideo: video },
    CANDY_PICTURE_IN_PICTURE_OFFSET_X: "--candy-picture-in-picture-offset-x",
    CANDY_PICTURE_IN_PICTURE_OFFSET_Y: "--candy-picture-in-picture-offset-y",
  });
  const source = asset("content.js")
    .split("function alignCandyPictureInPictureVideo(video) {")[1]
    .split("function scheduleCandyPictureInPictureAlignment() {")[0];
  vm.runInContext(`function alignCandyPictureInPictureVideo(video) {${source}`, context);

  context.alignCandyPictureInPictureVideo(video);
  assert.ok(Math.abs(video.getBoundingClientRect().left) < 0.5);
  assert.ok(Math.abs(video.getBoundingClientRect().top) < 0.5);
});

// Run the production shadow-overlay listeners with a minimal DOM backed by Node EventTarget.
// Geometry/observers are platform fakes; gesture classification, visibility, policy updates,
// presentation lifetime and every event listener below are the real content.js functions.
function inlineControlsHarness({ fullscreen = false, paused = true, textTracks } = {}) {
  class Element extends EventTarget {
    constructor(tagName) {
      super();
      this.tagName = tagName;
      this.children = [];
      this.dataset = {};
      this.attributes = new Map();
      this.properties = new Map();
      this.style = {
        setProperty: (key, value) => this.properties.set(key, value),
        getPropertyValue: (key) => this.properties.get(key) || "",
        getPropertyPriority: () => "",
        removeProperty: (key) => this.properties.delete(key),
      };
      this.hidden = false;
      this.inert = false;
    }
    get isConnected() { return this === document.documentElement || Boolean(this.parentElement?.isConnected); }
    setAttribute(key, value) { this.attributes.set(key, String(value)); }
    getAttribute(key) { return this.attributes.get(key) ?? null; }
    removeAttribute(key) { this.attributes.delete(key); }
    append(...children) { children.forEach((child) => this.appendChild(child)); }
    replaceChildren(...children) {
      this.children.slice().forEach((child) => child.remove());
      this.append(...children);
    }
    appendChild(child) { child.remove(); child.parentElement = this; this.children.push(child); }
    remove() {
      if (this.parentElement) {
        this.parentElement.children = this.parentElement.children.filter((child) => child !== this);
      }
      this.parentElement = null;
    }
    attachShadow() { this.testShadow = new Element("shadow-root"); this.append(this.testShadow); return this.testShadow; }
    contains(element) { return element === this || this.children.some((child) => child.contains(element)); }
    getBoundingClientRect() { return { left: 0, top: 100, right: 400, bottom: 325, width: 400, height: 225 }; }
    setPointerCapture() {}
    focus() {}
    closest() { return null; }
    querySelector(selector) {
      const className = selector.slice(1);
      for (const child of this.children) {
        if (child.className?.split(" ").includes(className)) return child;
        const found = child.querySelector(selector);
        if (found) return found;
      }
      return null;
    }
  }
  const document = new EventTarget();
  document.documentElement = new Element("html");
  document.createElement = (tag) => new Element(tag);
  document.createElementNS = (_namespace, tag) => new Element(tag);
  const video = new Element("video");
  Object.assign(video, { paused, textTracks, ended: false, currentTime: 20, duration: 100, controls: true,
    seekable: { length: 1, start: () => 0, end: () => 100 } });
  const playbackCommands = [];
  video.play = () => { playbackCommands.push("play"); video.paused = false; video.dispatchEvent(new Event("play")); return Promise.resolve(); };
  video.pause = () => { playbackCommands.push("pause"); video.paused = true; video.dispatchEvent(new Event("pause")); };
  document.documentElement.append(video);
  document.fullscreenElement = fullscreen ? document.documentElement : null;
  let now = 1_000;
  const requests = [];
  const timers = new Map();
  let timerId = 0;
  const advance = (millis) => {
    now += millis;
    for (const [id, timer] of timers) {
      if (timer.at <= now) { timers.delete(id); timer.callback(); }
    }
  };
  const state = {
    candidates: new Set(),
    expected: false,
    inlineMediaPlayerEnabled: true,
    inlineMediaPlayerMode: "button_inline_and_fullscreen",
    candidates: new Set([video]),
    inlinePresentationExpected: true,
    presentedVideo: video,
    inlineControlsVisible: true,
    inlineControlsLastTouchToggleAt: -Infinity,
    inlineOpenRequest: { identity: "pending-existing-request" },
  };
  const labels = {
    inlineMediaPlayerActionLabel: "Open in Candy Player",
    inlineMediaPlayerPlayLabel: "Play",
    inlineMediaPlayerPauseLabel: "Pause",
    inlineMediaPlayerSeekLabel: "Seek",
    inlineMediaPlayerSeekBackwardLabel: "Seek backward {seconds} seconds",
    inlineMediaPlayerSeekForwardLabel: "Seek forward {seconds} seconds",
    inlineMediaPlayerEnterFullscreenLabel: "Enter fullscreen",
    inlineMediaPlayerExitFullscreenLabel: "Exit fullscreen",
    inlineMediaPlayerCloseLabel: "Close Candy Player",
    inlineMediaPlayerShowControlsLabel: "Show controls",
    inlineMediaPlayerHideControlsLabel: "Hide controls",
    inlineMediaPlayerCaptionsLabel: "Subtitles",
    inlineMediaPlayerCaptionsOffLabel: "Off",
  };
  Object.assign(state, labels);
  class Observer { observe() {} disconnect() {} }
  const frame = {};
  const context = vm.createContext({
    document, performance: { now: () => now }, self: frame, top: frame,
    URL, location: { origin: "https://watch.example.com" },
    browser: { runtime: { sendMessage: (message) => { requests.push(message); return Promise.resolve(); } } },
    candyInlineVideoDocumentNonce: "a".repeat(32),
    candyInlineVideoElementNonce: () => "b".repeat(32),
    boundedSafeAreaInteger: (_value, _minimum, _maximum, fallback) => fallback,
    innerWidth: 400, innerHeight: 800,
    getComputedStyle: () => ({ transform: "none" }),
    setTimeout: (callback, delay) => { timers.set(++timerId, { callback, at: now + delay }); return timerId; },
    clearTimeout: (id) => timers.delete(id),
    MutationObserver: Observer, ResizeObserver: Observer,
    candyPictureInPicturePlayback: state,
    candyInlineVideoOriginalControls: new WeakMap(),
    CANDY_INLINE_MEDIA_PLAYER_MODES: new Set([
      "disabled", "button_fullscreen", "button_inline_and_fullscreen", "always_for_fullscreen", "automatic",
    ]),
    CANDY_INLINE_VIDEO_CONTROLS_HEIGHT_PX: 88,
    CANDY_INLINE_VIDEO_CONTROLS_ATTRIBUTE: "data-candy-inline-controls",
    CANDY_INLINE_VIDEO_ACTION_SIZE_PX: 56,
    CANDY_INLINE_CONTROLS_TAP_MAX_DURATION_MS: 350,
    CANDY_INLINE_CONTROLS_DOUBLE_TAP_INTERVAL_MS: 300,
    CANDY_INLINE_CONTROLS_DOUBLE_TAP_DISTANCE_PX: 48,
    CANDY_INLINE_FULLSCREEN_GESTURE_TOUCH_SLOP_PX: 10,
    CANDY_INLINE_FULLSCREEN_GESTURE_MIN_THRESHOLD_PX: 48,
    CANDY_INLINE_FULLSCREEN_GESTURE_MAX_THRESHOLD_PX: 96,
    CANDY_INLINE_FULLSCREEN_GESTURE_THRESHOLD_FRACTION: 0.13,
    setCandyInlineActionStyle: (element, key, value) => element.style.setProperty(key, value),
    CANDY_INLINE_FULLSCREEN_GESTURE_STICKY_FRACTION: 0.18,
    rememberCandyInlineVideoStableOrigin: () => {},
    reportCandyInlineVideoGestureHaptic: () => {},
    requestCandyInlineVideoFullscreen: () => { requests.push("fullscreen"); return Promise.resolve(); },
    requestCandyInlineVideoClose: () => requests.push("close"),
    clearCandyInlineVideoOpenRequest: () => { state.inlineOpenRequest = null; },
    removeCandyInlineVideoAction: () => {},
    suppressCandyInlineVideoSiteControls: () => {},
    clearCandyInlineVideoSiteControls: () => {},
    clearCandyInlineVideoFullscreenOrigin: () => {},
    clearCandyInlineVideoState: () => {},
    clearCandyPictureInPicturePresentation: () => {},
    startCandyInlineVideoStateObservation: () => {},
    stopCandyInlineVideoStateObservation: () => {},
    reconcileCandyInlineVideoState: () => {},
    scheduleCandyInlineVideoStateReport: () => {},
    reportCandyInlineVideoState: () => {},
    isCandyInlineVideoCandidate: (element) => element?.isConnected,
  });
  const source = asset("content.js");
  for (const name of [
    "candyInlineFullscreenGestureDirection", "candyInlineFullscreenGestureUpdate",
    "candyInlineVideoCloseIsHiddenForMode", "candyInlineVideoCloseIsHidden",
    "candyInlineVideoPointerTime", "candyInlineVideoTapIsEligible", "candyInlineVideoControlsVisibilityLabel",
    "normalizedCandyInlineVideoSeekSeconds",
    "candyInlineVideoSeekDirection", "candyInlineVideoDoubleTapMatches", "candyInlineVideoSeekTarget",
    "candyInlineVideoControlsGestureMovement", "candyInlineVideoControlsClickIsActivation",
    "candyInlineVideoTime", "candyWobblyProgressPath", "candyInlineVideoControlsParent",
    "setCandyInlineFullscreenGestureOffset", "clearCandyInlineFullscreenGestureOffset",
    "removeCandyInlineVideoControlsOverlay", "resetCandyInlineVideoControlsVisibility",
    "positionCandyInlineVideoControls", "createCandyFullscreenZoom", "createCandyInlineVideoControlsOverlay",
    "candyExternalVideoSource", "createCandyExternalVideoMenu", "createCandyInlineVideoCaptionSelector",
    "updateCandyInlineVideoControlsOverlay", "updateCandyInlineMediaPlayerPolicy",
    "updateCandyInlineMediaPlayerEnabled", "clearCandyInlineVideoControls",
    "clearCandyFullscreenVideoLayout", "updateCandyFullscreenVideoLayout",
    "clearCandyInlineVideoPresentation", "presentCandyInlineVideo",
  ]) {
    const start = source.indexOf(`function ${name}(`);
    assert.ok(start >= 0, `production function ${name} exists`);
    const end = source.indexOf("\nfunction ", start + 1);
    vm.runInContext(source.slice(start, end), context);
  }
  context.createCandyInlineVideoControlsOverlay(video);
  const backgroundPolicy = asset("background.js")
    .split("function contentPolicy(policy) {")[1]
    .split("function publishContentPolicy(token, policy) {")[0];
  vm.runInContext(`function contentPolicy(policy) {${backgroundPolicy}`, context);
  function dispatch(element, type, properties = {}) {
    const event = new Event(type, { bubbles: true, cancelable: true });
    for (const [key, value] of Object.entries({
      isTrusted: true, isPrimary: true, pointerType: "touch", pointerId: 7,
      clientX: 200, clientY: 180, detail: 0, timeStamp: now, ...properties,
    })) Object.defineProperty(event, key, { value });
    for (let target = element; target; target = target.parentElement) {
      target.dispatchEvent(event);
      if (event.cancelBubble) break;
    }
    return event;
  }
  const element = (className) => state.inlineControlsHost.testShadow.querySelector(`.${className}`);
  const tap = ({ x = 200, flush = true, eventAt = now } = {}) => {
    dispatch(element("fullscreen-gesture"), "pointerdown", { clientX: x, timeStamp: eventAt });
    now += 40;
    dispatch(element("fullscreen-gesture"), "pointerup", { clientX: x, timeStamp: eventAt + 40 });
    if (flush) advance(301);
  };
  return {
    context, document, state, video, playbackCommands, requests, element, dispatch, tap,
    advance,
    delayDelivery: (millis) => { now += millis; },
    policy: (mode, overrides = {}) => context.updateCandyInlineMediaPlayerPolicy(context.contentPolicy({
      inlineMediaPlayerEnabled: true, inlineMediaPlayerMode: mode,
      revision: 4, navigationGeneration: 2, ...labels, ...overrides,
    })),
    newVideo: () => {
      const next = new Element("video");
      Object.assign(next, { paused: true, ended: false, currentTime: 0, duration: 60, controls: true });
      document.documentElement.append(next);
      return next;
    },
  };
}

class FixtureTextTrackList extends EventTarget {
  constructor(...tracks) {
    super();
    this.tracks = tracks;
  }
  [Symbol.iterator]() { return this.tracks[Symbol.iterator](); }
  add(track) {
    this.tracks.push(track);
    this.dispatchEvent(new Event("addtrack"));
  }
  remove(track) {
    this.tracks = this.tracks.filter((candidate) => candidate !== track);
    this.dispatchEvent(new Event("removetrack"));
  }
}

test("Candy subtitles select and restore browser tracks without touching other track kinds", () => {
  const first = { kind: "subtitles", label: "English", mode: "showing" };
  const second = { kind: "captions", label: "Deutsch", mode: "hidden" };
  const metadata = { kind: "metadata", label: "Site chapters", mode: "hidden" };
  const h = inlineControlsHarness({ textTracks: new FixtureTextTrackList(first, second, metadata) });
  const control = h.element("captions");
  const select = control.children[1];
  assert.equal(control.hidden, false);
  assert.equal(select.getAttribute("aria-label"), "Subtitles");
  assert.deepEqual(select.children.map((option) => option.textContent), ["Off", "English", "Deutsch"]);
  assert.equal(select.value, "0");

  select.value = "1";
  h.dispatch(select, "change", { isTrusted: false });
  assert.equal(second.mode, "hidden", "Page scripts cannot drive Candy's control");
  h.dispatch(select, "change");
  assert.equal(first.mode, "disabled");
  assert.equal(second.mode, "showing");
  assert.equal(control.dataset.active, "true");

  select.value = "-1";
  h.dispatch(select, "change");
  assert.equal(first.mode, "disabled");
  assert.equal(second.mode, "disabled");
  assert.equal(control.dataset.active, "false");
  assert.equal(metadata.mode, "hidden");
  assert.equal(h.video.currentTime, 20);
  assert.deepEqual(h.playbackCommands, []);

  h.policy("disabled");
  assert.equal(first.mode, "showing");
  assert.equal(second.mode, "hidden");
  assert.equal(metadata.mode, "hidden");
});

test("GeckoView native caption choice requires a trusted interaction with the owned selector", () => {
  const english = { kind: "subtitles", label: "English", mode: "showing" };
  const german = { kind: "captions", label: "German", mode: "disabled" };
  const h = inlineControlsHarness({ textTracks: new FixtureTextTrackList(english, german) });
  const control = h.element("captions").children[1];

  control.value = "1";
  h.dispatch(control, "pointerdown", { isTrusted: false });
  h.dispatch(control, "change", { isTrusted: false });
  assert.equal(english.mode, "showing");
  assert.equal(german.mode, "disabled");

  h.dispatch(control, "pointerdown");
  h.dispatch(control, "blur");
  h.dispatch(control, "change", { isTrusted: false });
  assert.equal(english.mode, "showing", "Blur disarms the canceled selection");

  h.dispatch(control, "pointerdown");
  h.dispatch(control, "change", { isTrusted: false });
  assert.equal(english.mode, "disabled");
  assert.equal(german.mode, "showing");

  control.value = "-1";
  h.dispatch(control, "change", { isTrusted: false });
  assert.equal(german.mode, "showing", "The trusted interaction authorizes only one result");

  h.dispatch(control, "keydown");
  h.policy("disabled");
  h.dispatch(control, "change", { isTrusted: false });
  assert.equal(english.mode, "showing", "A result from a released selector cannot change tracks");
  assert.equal(german.mode, "disabled");
});

test("Candy subtitles react to late and removed tracks and respect later page changes", () => {
  const chapters = { kind: "chapters", mode: "hidden" };
  const tracks = new FixtureTextTrackList(chapters);
  const h = inlineControlsHarness({ textTracks: tracks });
  const control = h.element("captions");
  const select = control.children[1];
  assert.equal(control.hidden, true);
  const english = { kind: "subtitles", language: "en", mode: "disabled" };
  const german = { kind: "captions", language: "de", mode: "hidden" };
  tracks.add(english);
  tracks.add(german);
  assert.equal(control.hidden, false);
  assert.deepEqual(select.children.map((option) => option.textContent), ["Off", "en", "de"]);

  select.value = "0";
  h.dispatch(select, "change");
  assert.equal(english.mode, "showing");
  tracks.remove(english);
  assert.equal(english.mode, "disabled");
  assert.equal(select.value, "-1");
  select.value = "0";
  h.dispatch(select, "change");
  assert.equal(german.mode, "showing");

  german.mode = "disabled"; // The page takes back a mode Candy changed.
  tracks.dispatchEvent(new Event("change"));
  assert.equal(select.value, "-1");
  h.policy("disabled");
  assert.equal(german.mode, "disabled", "Do not clobber the page's subsequent mode");
  assert.equal(chapters.mode, "hidden");
});

test("disabled policy clears actual Candy overlay and restores original native video controls", () => {
  const h = inlineControlsHarness();
  h.context.candyInlineVideoOriginalControls.set(h.video, true);
  h.video.controls = false;
  assert.ok(h.state.inlineControlsHost);
  h.policy("disabled");
  assert.equal(h.state.inlineMediaPlayerEnabled, false);
  assert.equal(h.state.inlineMediaPlayerMode, "disabled");
  assert.equal(h.state.inlineControlsHost, null);
  assert.equal(h.state.inlinePresentationExpected, false);
  assert.equal(h.video.controls, true);
  assert.equal(h.video.currentTime, 20);
  assert.deepEqual(h.playbackCommands, []);
  assert.deepEqual(h.requests, []);
});

for (const fullscreen of [false, true]) {
  test(`actual ${fullscreen ? "fullscreen" : "inline"} overlay tap toggles controls and hero without changing playback`, () => {
    const h = inlineControlsHarness({ fullscreen });
    assert.equal(h.element("hero-play").hidden, false);
    h.tap();
    assert.equal(h.state.inlineControlsVisible, false);
    assert.equal(h.element("controls").hidden, true);
    assert.equal(h.element("controls").inert, true);
    assert.equal(h.element("hero-play").hidden, true);
    assert.equal(h.element("stage").dataset.controlsHidden, "true");
    h.dispatch(h.element("fullscreen-gesture"), "click", { detail: 1 });
    h.dispatch(h.element("fullscreen-gesture"), "click", { detail: 0 });
    assert.equal(h.state.inlineControlsVisible, false, "touch compatibility clicks cannot toggle twice");
    h.tap();
    assert.equal(h.state.inlineControlsVisible, true);
    assert.equal(h.element("controls").hidden, false);
    assert.equal(h.element("controls").inert, false);
    assert.equal(h.element("hero-play").hidden, false);
    assert.equal(h.video.paused, true);
    assert.equal(h.video.currentTime, 20);
    assert.deepEqual(h.playbackCommands, []);
    assert.deepEqual(h.requests, []);
  });
}

test("Candy seeks isolate touch and compatibility taps but retain genuine context menus", () => {
  const h = inlineControlsHarness();
  const surface = h.element("fullscreen-gesture");
  const bubbled = [];
  const tapEvents = ["pointerdown", "touchstart", "pointerup", "touchend", "mousedown", "mouseup", "click"];
  for (const type of [...tapEvents, "dblclick", "contextmenu"]) {
    h.document.documentElement.addEventListener(type, () => bubbled.push(type));
  }
  for (let count = 1; count <= 2; count++) {
    for (const type of tapEvents) {
      const event = h.dispatch(surface, type, { clientX: 330, detail: count });
      assert.equal(event.defaultPrevented, false, type);
    }
    h.advance(60);
  }
  h.dispatch(surface, "dblclick", { clientX: 330, detail: 2 });
  assert.equal(h.video.currentTime, 30);
  assert.deepEqual(bubbled, []);
  const button = h.document.createElement("button");
  h.document.documentElement.append(button);
  h.dispatch(button, "click");
  assert.deepEqual(bubbled, ["click"]);
  bubbled.length = 0;
  h.dispatch(surface, "contextmenu");
  h.dispatch(surface, "click", { isTrusted: false });
  h.state.presentedVideo = h.newVideo();
  h.dispatch(surface, "pointerdown");
  assert.deepEqual(bubbled, ["contextmenu", "click", "pointerdown"]);
});

test("embedded Candy gestures leave native vertical panning available", () => {
  const h = inlineControlsHarness();
  h.context.removeCandyInlineVideoControlsOverlay();
  h.state.embeddedInlineVideo = { isCurrent: () => true };
  h.context.createCandyInlineVideoControlsOverlay(h.video);
  const surface = h.element("fullscreen-gesture");
  assert.equal(surface.style.touchAction, "pan-y");
  for (const type of ["pointerdown", "touchstart", "pointermove", "touchmove", "pointercancel", "touchend"]) {
    assert.equal(h.dispatch(surface, type, { clientY: type.endsWith("move") ? 50 : 180 }).defaultPrevented, false);
  }
  assert.deepEqual(h.requests, []);
});

test("actual overlay AT and keyboard activation toggles visibility with localized labels", () => {
  const h = inlineControlsHarness();
  h.policy("button_inline_and_fullscreen", {
    inlineMediaPlayerShowControlsLabel: "Steuerelemente anzeigen",
    inlineMediaPlayerHideControlsLabel: "Steuerelemente ausblenden",
  });
  assert.equal(h.element("fullscreen-gesture").getAttribute("aria-label"), "Steuerelemente ausblenden");
  h.dispatch(h.element("fullscreen-gesture"), "click", { detail: 0 });
  assert.equal(h.element("controls").hidden, true);
  assert.equal(h.element("fullscreen-gesture").getAttribute("aria-label"), "Steuerelemente anzeigen");
  h.dispatch(h.element("fullscreen-gesture"), "keydown", { key: "Enter" });
  assert.equal(h.element("controls").hidden, false);
  h.dispatch(h.element("fullscreen-gesture"), "keydown", { key: " ", repeat: true });
  assert.equal(h.element("controls").hidden, false, "held key cannot flicker controls");
  h.dispatch(h.element("fullscreen-gesture"), "keydown", { key: " " });
  assert.equal(h.element("controls").hidden, true);
  h.dispatch(h.element("fullscreen-gesture"), "keydown", { key: "Enter", isTrusted: false });
  h.dispatch(h.element("fullscreen-gesture"), "click", { isTrusted: false });
  assert.equal(h.element("controls").hidden, true);
  assert.deepEqual(h.playbackCommands, []);
});

test("actual overlay rejects cancelled pointers, foreign pointers, long taps and drag-return in fullscreen", () => {
  for (const kind of ["pointercancel", "lostpointercapture", "foreign", "long", "drag", "untrusted"]) {
    const h = inlineControlsHarness({ fullscreen: true });
    const surface = h.element("fullscreen-gesture");
    h.dispatch(surface, "pointerdown");
    if (kind === "pointercancel" || kind === "lostpointercapture") h.dispatch(surface, kind);
    if (kind === "long") h.advance(351);
    if (kind === "drag") {
      h.dispatch(surface, "pointermove", { clientY: 250 });
      h.dispatch(surface, "pointermove", { clientY: 180 });
    }
    h.dispatch(surface, "pointerup", {
      pointerId: kind === "foreign" ? 8 : 7,
      isTrusted: kind !== "untrusted",
    });
    assert.equal(h.state.inlineControlsVisible, true, kind);
    assert.equal(h.element("controls").hidden, false, kind);
    assert.deepEqual(h.playbackCommands, [], kind);
    assert.deepEqual(h.requests, [], kind);
  }
});

test("actual overlay rejects nonprimary and non-touch streams while playing", () => {
  const h = inlineControlsHarness({ paused: false });
  const surface = h.element("fullscreen-gesture");
  for (const properties of [
    { isTrusted: false }, { isPrimary: false }, { pointerType: "mouse" },
    { pointerType: "pen" }, { pointerType: "" },
  ]) {
    h.dispatch(surface, "pointerdown", properties);
    h.dispatch(surface, "pointerup", properties);
    assert.equal(h.state.inlineControlsVisible, true);
    assert.equal(h.element("controls").hidden, false);
  }
  h.tap();
  assert.equal(h.element("controls").hidden, true);
  h.tap();
  assert.equal(h.element("controls").hidden, false);
  assert.equal(h.element("hero-play").hidden, true);
  assert.equal(h.video.paused, false);
  assert.equal(h.video.currentTime, 20);
  assert.deepEqual(h.playbackCommands, []);
});

test("actual buttons, seek and fullscreen swipe act without free-surface toggles", () => {
  const h = inlineControlsHarness();
  for (const name of ["play-pause", "hero-play", "fullscreen", "close", "timeline"]) {
    h.dispatch(h.element(name), "pointerdown");
    h.dispatch(h.element(name), "pointerup");
    assert.equal(h.state.inlineControlsVisible, true, name);
  }
  h.dispatch(h.element("play-pause"), "click");
  assert.equal(h.video.paused, false);
  assert.equal(h.state.inlineControlsVisible, true);
  const seek = h.element("timeline").children.find((child) => child.tagName === "input");
  seek.value = "650";
  h.dispatch(seek, "input");
  assert.equal(h.video.currentTime, 65);
  assert.equal(h.state.inlineControlsVisible, true);
  const surface = h.element("fullscreen-gesture");
  h.dispatch(surface, "pointerdown");
  h.dispatch(surface, "pointermove", { clientY: 50 });
  h.dispatch(surface, "pointerup", { clientY: 50 });
  assert.deepEqual(h.requests, ["fullscreen"]);
  assert.equal(h.state.inlineControlsVisible, true);
  assert.equal(h.video.style.getPropertyValue("transform"), "");
});

test("production policy refresh applies every close mode without reopening or replacing presentation", () => {
  const h = inlineControlsHarness();
  const initialHost = h.state.inlineControlsHost;
  const request = h.state.inlineOpenRequest;
  for (const [mode, hidden] of [
    ["automatic", true], ["button_fullscreen", false],
    ["always_for_fullscreen", true], ["button_inline_and_fullscreen", false],
  ]) {
    h.policy(mode);
    const close = h.element("close");
    assert.equal(close.hidden, hidden, mode);
    assert.equal(close.style.getPropertyValue("display"), hidden ? "none" : "grid", mode);
    assert.equal(close.tabIndex, hidden ? -1 : 0, mode);
    assert.equal(close.getAttribute("aria-hidden"), String(hidden), mode);
    assert.equal(h.element("fullscreen").hidden, false, "fullscreen exit stays available");
    assert.equal(h.state.inlineControlsHost, initialHost);
    assert.equal(h.state.presentedVideo, h.video);
    assert.equal(h.state.inlineOpenRequest, request);
    assert.deepEqual(h.requests, []);
  }
});

test("PiP overlay recreation and policy refresh retain visibility; presentation cleanup and replacement reset it", () => {
  const h = inlineControlsHarness();
  h.tap();
  const firstHost = h.state.inlineControlsHost;
  h.state.expected = true;
  h.context.updateCandyInlineVideoControlsOverlay(h.video);
  assert.equal(h.state.inlineControlsHost, null);
  assert.equal(firstHost.isConnected, false);
  assert.equal(h.state.inlineControlsVisible, false);
  h.state.expected = false;
  h.context.updateCandyInlineVideoControlsOverlay(h.video);
  assert.notEqual(h.state.inlineControlsHost, firstHost);
  assert.equal(h.element("controls").hidden, true);
  h.policy("automatic");
  assert.equal(h.element("controls").hidden, true);
  assert.equal(h.element("close").hidden, true);
  h.policy("automatic", { inlineMediaPlayerPlayLabel: "Abspielen" });
  assert.equal(h.element("controls").hidden, true, "localized overlay recreation keeps choice");
  h.context.clearCandyInlineVideoPresentation();
  assert.equal(h.state.inlineControlsVisible, true);
  assert.equal(h.state.presentedVideo, null);
  h.context.presentCandyInlineVideo(h.video);
  assert.equal(h.element("controls").hidden, false);
  h.tap();
  const replacement = h.newVideo();
  h.context.presentCandyInlineVideo(replacement);
  assert.equal(h.state.presentedVideo, replacement);
  assert.equal(h.element("controls").hidden, false);
  assert.equal(h.element("hero-play").hidden, false);
});

test("inline free-surface tap toggles controls only for trusted primary touch", () => {
  const context = vm.createContext({ performance: { now: () => 100 } });
  const assetSource = asset("content.js");
  const source = assetSource
    .split("function candyInlineVideoTapIsEligible(event, gesture) {")[1]
    .split("function candyInlineVideoNonce()")[0];
  const movementSource = assetSource
    .split("function candyInlineVideoControlsGestureMovement(gesture, event) {")[1]
    .split("function candyInlineVideoNonce()")[0];
  vm.runInContext(
    `const CANDY_INLINE_CONTROLS_TAP_MAX_DURATION_MS = 350;\n` +
      `const CANDY_INLINE_FULLSCREEN_GESTURE_TOUCH_SLOP_PX = 10;\n` +
      `function candyInlineVideoPointerTime() { return performance.now(); }` +
      `function candyInlineVideoTapIsEligible(event, gesture) {${source}` +
      `function candyInlineVideoControlsGestureMovement(gesture, event) {${movementSource}`,
    context,
  );
  const pending = {
    direction: "pending", startedAt: 0, startX: 10, startY: 20, maxMovement: 0,
  };
  const trustedTouch = {
    isTrusted: true, isPrimary: true, pointerType: "touch", clientX: 12, clientY: 22,
  };
  assert.equal(context.candyInlineVideoTapIsEligible(trustedTouch, pending), true);
  assert.equal(
    context.candyInlineVideoTapIsEligible({ ...trustedTouch, isTrusted: false }, pending),
    false,
  );
  assert.equal(
    context.candyInlineVideoTapIsEligible({ ...trustedTouch, isPrimary: false }, pending),
    false,
  );
  assert.equal(
    context.candyInlineVideoTapIsEligible({ ...trustedTouch, pointerType: "mouse" }, pending),
    false,
  );
  assert.equal(
    context.candyInlineVideoTapIsEligible(trustedTouch, { direction: "up" }),
    false,
  );
  assert.equal(
    context.candyInlineVideoTapIsEligible(trustedTouch, { ...pending, startedAt: -351 }),
    false,
  );
  const moved = { ...pending };
  context.candyInlineVideoControlsGestureMovement(moved, { clientX: 21, clientY: 20 });
  assert.equal(moved.maxMovement, 11);
  assert.equal(context.candyInlineVideoTapIsEligible(trustedTouch, moved), false);
  const clickSource = assetSource
    .split("function candyInlineVideoControlsClickIsActivation(event, now, lastTouchToggleAt) {")[1]
    .split("function candyInlineVideoNonce()")[0];
  vm.runInContext(
    `function candyInlineVideoControlsClickIsActivation(event, now, lastTouchToggleAt) {${clickSource}`,
    context,
  );
  assert.equal(
    context.candyInlineVideoControlsClickIsActivation({ isTrusted: true, detail: 0 }, 1_000, 0),
    true,
    "assistive technology click activates controls",
  );
  assert.equal(
    context.candyInlineVideoControlsClickIsActivation({ isTrusted: true, detail: 0 }, 200, 0),
    false,
    "synthetic click immediately following touch is suppressed",
  );
  assert.equal(
    context.candyInlineVideoControlsClickIsActivation({ isTrusted: true, detail: 1 }, 1_000, 0),
    false,
  );
});

test("inline controls hide close for modes that immediately reopen", () => {
  const source = asset("content.js");
  const context = vm.createContext({});
  const closeSource = source
    .split("function candyInlineVideoCloseIsHiddenForMode(mode) {")[1]
    .split("function candyInlineVideoCloseIsHidden() {")[0];
  vm.runInContext(
    `function candyInlineVideoCloseIsHiddenForMode(mode) {${closeSource}` +
      `function candyInlineVideoCloseIsHidden() {` +
      source.split("function candyInlineVideoCloseIsHidden() {")[1]
        .split("function candyInlineVideoTapIsEligible")[0],
    context,
  );
  context.candyPictureInPicturePlayback = { inlineMediaPlayerMode: "button_fullscreen" };
  for (const [mode, hidden] of [
    ["button_fullscreen", false],
    ["button_inline_and_fullscreen", false],
    ["always_for_fullscreen", true],
    ["automatic", true],
  ]) {
    assert.equal(context.candyInlineVideoCloseIsHiddenForMode(mode), hidden);
    context.candyPictureInPicturePlayback.inlineMediaPlayerMode = mode;
    assert.equal(context.candyInlineVideoCloseIsHidden(), hidden);
  }
});

test("inline gesture state rejects drag-return, cancellation, and long touch", () => {
  const source = asset("content.js");
  const context = vm.createContext({ performance: { now: () => 350 } });
  const tapSource = source
    .split("function candyInlineVideoTapIsEligible(event, gesture) {")[1]
    .split("function candyInlineVideoNonce()")[0];
  const movementSource = source
    .split("function candyInlineVideoControlsGestureMovement(gesture, event) {")[1]
    .split("function candyInlineVideoNonce()")[0];
  vm.runInContext(
    `const CANDY_INLINE_CONTROLS_TAP_MAX_DURATION_MS = 350;\n` +
      `const CANDY_INLINE_FULLSCREEN_GESTURE_TOUCH_SLOP_PX = 10;\n` +
      `function candyInlineVideoPointerTime() { return performance.now(); }` +
      `function candyInlineVideoTapIsEligible(event, gesture) {${tapSource}` +
      `function candyInlineVideoControlsGestureMovement(gesture, event) {${movementSource}`,
    context,
  );
  const event = { isTrusted: true, isPrimary: true, pointerType: "touch", clientX: 0, clientY: 0 };
  const gesture = { direction: "pending", startedAt: 0, startX: 0, startY: 0, maxMovement: 0 };
  context.candyInlineVideoControlsGestureMovement(gesture, { clientX: 11, clientY: 0 });
  context.candyInlineVideoControlsGestureMovement(gesture, { clientX: 1, clientY: 0 });
  assert.equal(gesture.maxMovement, 11, "drag returning to origin stays a drag");
  assert.equal(context.candyInlineVideoTapIsEligible(event, gesture), false);
  gesture.maxMovement = 0;
  assert.equal(context.candyInlineVideoTapIsEligible(event, gesture), true);
  gesture.direction = "cancelled";
  assert.equal(context.candyInlineVideoTapIsEligible(event, gesture), false);
  gesture.direction = "pending";
  context.performance.now = () => 351;
  assert.equal(context.candyInlineVideoTapIsEligible(event, gesture), false);
  for (const pointerType of ["pen", ""]) {
    context.performance.now = () => 100;
    assert.equal(
      context.candyInlineVideoTapIsEligible({ ...event, pointerType }, gesture),
      false,
    );
  }
});

test("content presentation requires exact document and element identity", () => {
  const source = asset("content.js");
  assert.match(source, /documentNonce !== candyInlineVideoDocumentNonce/);
  assert.match(source, /candyInlineVideoElementNonce\(video\) === elementNonce/);
  assert.match(source, /inlinePresentationExpected/);
  assert.match(source, /inlineMediaPlayerEnabled/);
  assert.match(source, /visibleWidth >= minimumVisibleSize/);
  assert.match(source, /visibleHeight >= minimumVisibleSize/);
  assert.match(source, /childList: true/);
  assert.match(source, /function startCandyInlineVideoStateObservation\(\)/);
  assert.match(source, /inlineStateObserver\.observe\(document/);
  assert.match(source, /window\.addEventListener\("pageshow"/);
  assert.match(source, /scheduleCandyInlineVideoFullscreenOriginReconciliation/);
  assert.match(source, /if \(!video \|\| !video\.isConnected \|\| video\.ended\)/);
  assert.match(source, /candyInlineVideoOriginalControls\.set\(video, video\.controls\)/);
  assert.match(source, /video\.controls = false/);
  assert.match(source, /video\.controls = candyInlineVideoOriginalControls\.get\(video\)/);
  assert.match(source, /reconcileCandyInlineVideoState\(\)/);
  assert.match(source, /attachShadow\(\{ mode: "closed" \}\)/);
  assert.match(source, /!event\.isTrusted/);
  assert.match(source, /if \(video\.paused\) Promise\.resolve\(video\.play\(\)\)/);
  assert.match(source, /await reportCandyInlineVideoState\(video\)/);
  assert.match(source, /response\?\.forwarded === true/);
  assert.match(source, /inlineMediaPlayerMode === "button_fullscreen"/);
  assert.match(source, /inlineMediaPlayerMode === "always_for_fullscreen"/);
  assert.match(source, /inlineMediaPlayerMode === "automatic"/);
  assert.match(source, /await nextCandyAnimationFrame\(\)/);
  assert.match(source, /isCandyInlineVideoActionClick\(event, video, host\)/);
  assert.match(source, /inlineActionLayoutObserver\.observe\(element/);
  assert.match(source, /attributeFilter: \["class", "hidden", "style"\]/);
  assert.match(source, /inlineActionResizeObserver\.observe\(video\)/);
  assert.match(source, /inlinePresentationLayoutObserver\.observe\(element/);
  assert.match(source, /inlinePresentationResizeObserver\.observe\(video\)/);
  assert.match(source, /data-candy-inline-video-controls/);
  assert.match(source, /border-radius: 50%/);
  assert.match(source, /button \{[\s\S]*?border: 0;[\s\S]*?outline: none;/);
  assert.match(source, /button:focus-visible \{ outline: 3px solid white; outline-offset: 3px; \}/);
  assert.doesNotMatch(source, /rgba\(255,255,255,\.24\) inset/);
  assert.match(source, /candy-hero-launch/);
  assert.match(source, /heroPlay\.dataset\.activating = "true"/);
  assert.match(source, /heroActivationTimer = setTimeout\(finishHeroActivation, 700\)/);
  assert.match(source, /\.hero-play\[data-activating="true"\][^{]*\{\s*animation: none;/s);
  assert.match(source, /padding: 0 16px 14px/);
  assert.match(source, /transparent 4px 8px/);
  assert.match(source, /actions\.append\(transport, utility, externalMenu\.action\)/);
  assert.match(source, /utility\.append\(fullscreen, close\);\s*utility\.append\(externalMenu\.button\);/);
  assert.match(
    source,
    /html\[\$\{CANDY_PICTURE_IN_PICTURE_ROOT_ATTRIBUTE\}\] \[\$\{CANDY_INLINE_VIDEO_CONTROLS_ATTRIBUTE\}\] \{[\s\S]*?display: none !important;/,
  );
  assert.match(source, /updateCandyPictureInPictureVideoControls\(video, true\)/);
  const actionSource = source
    .split("function createCandyInlineVideoAction(video, openEmbedded = null) {")[1]
    .split("function candyInlineVideoActionPosition(video) {")[0];
  assert.match(actionSource, /border-radius: 17px/);
  assert.match(actionSource, /border: 0;/);
  assert.doesNotMatch(actionSource, /border: 1px solid/);
  assert.doesNotMatch(actionSource, /rgba\(255,255,255,\.14\) inset/);
  assert.doesNotMatch(actionSource, /candy-action-float|candy-action-morph/);
  assert.doesNotMatch(actionSource, /\["contain", "strict"\]/);
  assert.match(source, /candyWobblyProgressPath\(seekValue\)/);
  assert.match(source, /data-candy-inline-video-site-player/);
  assert.match(source, /#movie_player, \.html5-video-player, ytm-player/);
  assert.match(source, /\.ytp-chrome-bottom/);
  assert.match(source, /clearCandyInlineVideoSiteControls\(\)/);
  assert.match(source, /createCandyInlineVideoControlsOverlay\(video\)/);
  assert.match(source, /if \(video\.paused \|\| video\.ended\)/);
  assert.match(source, /else video\.pause\(\)/);
  assert.match(source, /video\.currentTime = Number\(seek\.value\)/);
  assert.match(source, /Promise\.resolve\(target\.requestFullscreen\(\)\)/);
  assert.match(source, /function candyInlineFullscreenGestureUpdate\(/);
  assert.match(source, /type: "inline-video-gesture-haptic"/);
  assert.match(source, /requestCandyInlineVideoFullscreen\(video\)/);
  assert.match(source, /document\.exitFullscreen\(\)/);
  assert.match(source, /candyInlineVideoControlsParent\(video\)/);
  assert.match(source, /parent\.appendChild\(candyPictureInPicturePlayback\.inlineControlsHost\)/);
  assert.match(source, /removeCandyInlineVideoControlsOverlay\(\)/);
  assert.match(
    source,
    /!candyPictureInPicturePlayback\.presentedVideo\?\.isConnected/,
  );
  assert.match(source, /type: "inline-video-open-request"/);
  assert.match(source, /function requestCandyInlineVideoClose\(video\)/);
  assert.match(source, /expected: false/);
  assert.match(source, /utility\.append\(fullscreen, close\)/);
  assert.match(source, /candyInlineVideoForIdentity/);
  assert.match(source, /presentCandyInlineVideo\(video\)/);
  assert.match(source, /presented: Boolean\(/);
  assert.match(
    source,
    /inlinePresentationExpected \?[\s\S]*presentedVideo : null[\s\S]*currentCandyPictureInPictureVideo\(\)/,
  );
  const inlinePresentationSource = source
    .split("function updateCandyInlineVideoPresentation(message) {")[1]
    .split('document.addEventListener("play"')[0];
  assert.match(inlinePresentationSource, /presentCandyInlineVideo\(video\)/);
  assert.doesNotMatch(inlinePresentationSource, /presentCandyPictureInPictureVideo/);
  const pictureInPictureSource = source
    .split("function presentCandyPictureInPictureVideo(preferredVideo = null) {")[1]
    .split("function rememberCandyPictureInPictureVideos() {")[0];
  assert.match(
    pictureInPictureSource,
    /!candyPictureInPicturePlayback\.expected/,
  );
  const synchronousAlignment = pictureInPictureSource.lastIndexOf(
    "alignCandyPictureInPictureVideo(video);",
  );
  const scheduledAlignment = pictureInPictureSource.lastIndexOf(
    "scheduleCandyPictureInPictureAlignment();",
  );
  assert.ok(synchronousAlignment >= 0);
  assert.ok(scheduledAlignment > synchronousAlignment);
});

function inlineCloseHarness({ fullscreen = true } = {}) {
  const h = restorationHarness();
  const calls = [];
  const reports = [];
  h.context.updateCandyPictureInPicturePlayback(false);
  h.context.preserveCandyInlineVideoFullscreenOrigin(h.video, h.player);
  h.player.contains = (element) => element === h.video;
  h.context.document.fullscreenElement = fullscreen ? h.player : null;
  h.context.document.exitFullscreen = async () => {
    calls.push("exit-fullscreen");
    h.context.document.fullscreenElement = null;
  };
  h.context.browser = { runtime: { sendMessage: async (message) => {
    calls.push(message);
    return { forwarded: true };
  } } };
  h.context.candyInlineVideoElementNonce = () => candidate.elementNonce;
  h.context.clearCandyInlineVideoPresentation = () => {
    calls.push("clear-inline");
    h.playback.inlinePresentationExpected = false;
    h.playback.presentedVideo = null;
  };
  h.context.reportCandyInlineVideoState = (video) => reports.push(video);
  const source = asset("content.js");
  const start = source.indexOf("async function requestCandyInlineVideoClose(video) {");
  const end = source.indexOf("\nfunction ", start + 1);
  vm.runInContext(source.slice(start, end), h.context);
  return { ...h, calls, reports };
}

test("Candy close exits fullscreen and waits for restored inline geometry before native teardown", async () => {
  const h = inlineCloseHarness();
  h.setLayout(0, 320);
  const closed = h.context.requestCandyInlineVideoClose(h.video);
  await new Promise((resolve) => setImmediate(resolve));
  assert.deepEqual(h.calls, ["exit-fullscreen"]);
  assert.equal(h.playback.inlinePresentationExpected, true);
  await h.renderFrame();
  await h.renderFrame();
  assert.deepEqual(h.calls, ["exit-fullscreen"], "clipped return cannot release native ownership");

  // The controller's concurrent policy acknowledgement advances playback generation.
  // Closing still belongs to this exact video/navigation, so let that restore complete.
  h.context.updateCandyPictureInPicturePlayback(false);
  h.setLayout(100, 400);
  await h.renderFrame();
  assert.deepEqual(h.calls, ["exit-fullscreen"]);
  await h.renderFrame();
  assert.equal(await closed, true);
  assert.equal(h.calls[1].expected, false);
  assert.equal(h.calls[1].elementNonce, candidate.elementNonce);
  assert.deepEqual(h.calls.slice(2), ["clear-inline"]);
  assert.deepEqual(h.reports, [h.video, h.video]);
  assert.equal(h.context.document.fullscreenElement, null);
  assert.equal(h.playback.inlinePresentationExpected, false);
});

test("Candy inline close keeps native playback and does not request fullscreen restoration", async () => {
  const h = inlineCloseHarness({ fullscreen: false });
  h.video.play = h.video.pause = () => assert.fail("close cannot change playback");
  assert.equal(await h.context.requestCandyInlineVideoClose(h.video), true);
  assert.equal(h.calls[0].expected, false);
  assert.deepEqual(h.calls.slice(1), ["clear-inline"]);
  assert.deepEqual(h.reports, [h.video, h.video]);
});

for (const [reason, change] of [
  ["navigation", (h) => { h.playback.inlineMediaNavigationGeneration++; }],
  ["document URL", (h) => { h.context.location.href += "&next=1"; }],
  ["video replacement", (h) => { h.playback.presentedVideo = {}; }],
  ["same-video presentation replacement", (h) => {
    h.playback.inlineControlsHost = { ...h.playback.inlineControlsHost };
  }],
  ["player mode change", (h) => { h.playback.inlineMediaPlayerMode = "automatic"; }],
  ["video detachment", (h) => { h.video.isConnected = false; }],
  ["new PiP entry", (h) => { h.playback.expected = true; }],
]) {
  test(`Candy fullscreen close cannot tear down after ${reason}`, async () => {
    const h = inlineCloseHarness();
    const closed = h.context.requestCandyInlineVideoClose(h.video);
    await new Promise((resolve) => setImmediate(resolve));
    change(h);
    await h.renderFrame();
    await h.renderFrame();
    assert.equal(await closed, false);
    assert.deepEqual(h.calls, ["exit-fullscreen"]);
  });
}

test("Candy close leaves controls usable when fullscreen exit fails", async () => {
  const h = inlineCloseHarness();
  h.context.document.exitFullscreen = async () => { throw new Error("exit rejected"); };
  assert.equal(await h.context.requestCandyInlineVideoClose(h.video), false);
  assert.equal(h.playback.inlinePresentationExpected, true);
  assert.equal(h.playback.presentedVideo, h.video);
  assert.deepEqual(h.calls, []);
});

test("Candy close keeps inline ownership when restored geometry times out", async () => {
  const h = inlineCloseHarness();
  h.setLayout(0, 320);
  const closed = h.context.requestCandyInlineVideoClose(h.video);
  await new Promise((resolve) => setImmediate(resolve));
  h.advanceClock(2_001);
  await h.renderFrame();
  assert.equal(await closed, false);
  assert.equal(h.playback.inlinePresentationExpected, true);
  assert.equal(h.playback.presentedVideo, h.video);
  assert.deepEqual(h.calls, ["exit-fullscreen"]);
});

test("Candy close response cannot clear a replacement presentation", async () => {
  const h = inlineCloseHarness({ fullscreen: false });
  const replacement = { isConnected: true };
  let deliver;
  h.context.browser.runtime.sendMessage = () => new Promise((resolve) => { deliver = resolve; });
  const closed = h.context.requestCandyInlineVideoClose(h.video);
  await new Promise((resolve) => setImmediate(resolve));
  h.playback.presentedVideo = replacement;
  deliver({ forwarded: true });
  assert.equal(await closed, true);
  assert.equal(h.playback.presentedVideo, replacement);
  assert.equal(h.playback.inlinePresentationExpected, true);
  assert.deepEqual(h.calls, []);
});

test("Candy close response cannot clear a reopened presentation of the same video", async () => {
  const h = inlineCloseHarness({ fullscreen: false });
  const replacementHost = {};
  let deliver;
  h.context.browser.runtime.sendMessage = () => new Promise((resolve) => { deliver = resolve; });
  const closed = h.context.requestCandyInlineVideoClose(h.video);
  await new Promise((resolve) => setImmediate(resolve));
  h.playback.inlineControlsHost = replacementHost;
  deliver({ forwarded: true });
  assert.equal(await closed, true);
  assert.equal(h.playback.presentedVideo, h.video);
  assert.equal(h.playback.inlineControlsHost, replacementHost);
  assert.equal(h.playback.inlinePresentationExpected, true);
  assert.deepEqual(h.calls, []);
});

test("Candy close waits for its fresh candidate report and rejects a replacement while reporting", async () => {
  const h = inlineCloseHarness({ fullscreen: false });
  let deliverReport;
  h.context.reportCandyInlineVideoState = () => new Promise((resolve) => { deliverReport = resolve; });
  const closed = h.context.requestCandyInlineVideoClose(h.video);
  assert.deepEqual(h.calls, [], "native close must follow the completed candidate report");
  h.playback.inlineControlsHost = {};
  deliverReport();
  assert.equal(await closed, false);
  assert.equal(h.playback.inlinePresentationExpected, true);
  assert.deepEqual(h.calls, []);
});

test("Candy unforwarded close without retry policy preserves the acknowledged player", async () => {
  const h = inlineCloseHarness({ fullscreen: false });
  h.context.browser.runtime.sendMessage = async () => ({ forwarded: false });
  assert.equal(await h.context.requestCandyInlineVideoClose(h.video), false);
  assert.equal(h.playback.inlinePresentationExpected, true);
  assert.equal(h.playback.presentedVideo, h.video);
  assert.deepEqual(h.reports, [h.video]);
  assert.deepEqual(h.calls, []);
});

test("fullscreen exit retains acknowledged Candy presentation while explicit cleanup remains scoped", () => {
  const source = asset("content.js");
  const fullscreenChangeSource = source
    .split('document.addEventListener("fullscreenchange", () => {')[1]
    .split('document.addEventListener("transitionend"')[0];

  assert.doesNotMatch(fullscreenChangeSource, /clearCandyInlineVideoPresentation\(\)/);
  assert.match(source, /function requestCandyInlineVideoClose\(video\)[\s\S]*?clearCandyInlineVideoPresentation\(\)/);
  assert.match(source, /window\.addEventListener\("pagehide"[\s\S]*?clearCandyInlineVideoPresentation\(\)/);
  assert.match(
    source,
    /if \(!normalized\) \{[\s\S]*?clearCandyInlineVideoPresentation\(\)/,
  );
});

test("fullscreen exit keeps acknowledged Candy controls active", () => {
  const video = { isConnected: true };
  let fullscreenChange = null;
  let overlayUpdates = 0;
  const context = vm.createContext({
    candyPictureInPicturePlayback: {
      expected: false,
      inlineMediaPlayerEnabled: false,
      inlinePresentationExpected: true,
      presentedVideo: video,
    },
    document: {
      fullscreenElement: null,
      addEventListener: (type, listener) => {
        if (type === "fullscreenchange") fullscreenChange = listener;
      },
    },
    window: { dispatchEvent: () => {} },
    Event: class {},
    requestAnimationFrame: (callback) => callback(),
    updateCandyFullscreenVideoLayout: () => {},
    updateCandyInlineVideoFullscreenOriginVisibility: () => {},
    restoreCandyInlineVideoFullscreenOrigin: () => {},
    scheduleCandyPictureInPictureAlignment: () => {},
    suppressCandyInlineVideoSiteControls: () => {},
    updateCandyInlineVideoControlsOverlay: (candidate) => {
      assert.equal(candidate, video);
      overlayUpdates += 1;
    },
  });
  const source = asset("content.js")
    .split('document.addEventListener("fullscreenchange", () => {')[1]
    .split('document.addEventListener("transitionend"')[0];
  vm.runInContext(`document.addEventListener("fullscreenchange", () => {${source}`, context);

  fullscreenChange();
  assert.equal(context.candyPictureInPicturePlayback.inlinePresentationExpected, true);
  assert.equal(context.candyPictureInPicturePlayback.presentedVideo, video);
  assert.equal(overlayUpdates, 2);
});

for (const fullscreen of [false, true]) {
  test(`actual ${fullscreen ? "fullscreen" : "inline"} double taps seek both ways without playback or visibility changes`, () => {
    const h = inlineControlsHarness({ fullscreen });
    h.policy("button_inline_and_fullscreen", {
      inlineMediaPlayerSeekBackwardLabel: "{seconds} Sekunden zurückspulen",
      inlineMediaPlayerSeekForwardLabel: "{seconds} Sekunden vorspulen",
    });
    h.tap({ x: 70, flush: false });
    assert.equal(h.state.inlineControlsVisible, true, "first tap waits before toggling");
    h.tap({ x: 75, flush: false });
    assert.equal(h.video.currentTime, 10);
    assert.equal(h.element("seek-feedback").textContent, "« −10 s");
    assert.equal(h.element("seek-feedback").getAttribute("aria-label"), "10 Sekunden zurückspulen");
    assert.equal(h.element("seek-feedback").getAttribute("role"), "status");
    h.advance(350);
    h.tap({ x: 330, flush: false });
    h.tap({ x: 335, flush: false });
    assert.equal(h.video.currentTime, 20);
    assert.equal(h.element("seek-feedback").textContent, "» +10 s");
    assert.equal(h.element("seek-feedback").getAttribute("aria-label"), "10 Sekunden vorspulen");
    assert.equal(h.state.inlineControlsVisible, true);
    assert.deepEqual(h.playbackCommands, []);
    assert.deepEqual(h.requests, []);
    h.advance(901);
    assert.equal(h.element("seek-feedback").hidden, true);
  });
}

test("double taps clamp to duration and current seekable range; nonseekable media ignores seek", () => {
  const h = inlineControlsHarness();
  const doubleTap = (x) => { h.tap({ x, flush: false }); h.tap({ x, flush: false }); h.advance(350); };
  h.video.currentTime = 4;
  doubleTap(70);
  assert.equal(h.video.currentTime, 0);
  assert.equal(h.element("seek-feedback").textContent, "« −4 s");
  h.video.currentTime = 98;
  doubleTap(330);
  assert.equal(h.video.currentTime, 100);
  assert.equal(h.element("seek-feedback").textContent, "» +2 s");
  h.video.seekable = { length: 2, start: (i) => [25, 60][i], end: (i) => [40, 80][i] };
  h.video.currentTime = 30;
  doubleTap(70);
  assert.equal(h.video.currentTime, 25);
  h.video.seekable = { length: 0 };
  doubleTap(330);
  assert.equal(h.video.currentTime, 25);
  h.video.seekable = { length: 1, start: () => 0, end: () => 100 };
  h.video.duration = Infinity;
  doubleTap(330);
  assert.equal(h.video.currentTime, 25);
});

test("double taps reject opposite halves, distant taps, drag-return and stale presentation", () => {
  for (const kind of ["opposite", "distant", "late", "drag", "cancel", "replacement", "detached"]) {
    const h = inlineControlsHarness({ fullscreen: true });
    h.tap({ x: 70, flush: false });
    if (kind === "late") h.advance(301);
    if (kind === "replacement") h.state.presentedVideo = h.newVideo();
    if (kind === "detached") h.state.inlineControlsHost.remove();
    if (kind === "drag") {
      const surface = h.element("fullscreen-gesture");
      h.dispatch(surface, "pointerdown", { clientX: 70 });
      h.dispatch(surface, "pointermove", { clientX: 95 });
      h.dispatch(surface, "pointerup", { clientX: 70 });
    } else if (kind === "cancel") h.dispatch(h.element("fullscreen-gesture"), "pointercancel");
    else h.tap({ x: kind === "opposite" ? 330 : kind === "distant" ? 140 : 70, flush: false });
    h.advance(350);
    assert.equal(h.video.currentTime, 20, kind);
    assert.equal(h.element("seek-feedback").hidden, true, kind);
  }
});

test("pending single tap dies with overlay cleanup or a control action", () => {
  const h = inlineControlsHarness();
  h.tap({ x: 70, flush: false });
  h.dispatch(h.element("play-pause"), "pointerdown");
  h.advance(350);
  assert.equal(h.state.inlineControlsVisible, true);
  h.tap({ x: 70, flush: false });
  h.context.removeCandyInlineVideoControlsOverlay();
  h.advance(350);
  assert.equal(h.state.inlineControlsVisible, true);
});

test("hidden controls stay hidden after double-tap seek and nonseekable single taps still toggle", () => {
  const h = inlineControlsHarness();
  h.tap();
  assert.equal(h.state.inlineControlsVisible, false);
  h.tap({ x: 330, flush: false });
  h.tap({ x: 330, flush: false });
  h.advance(350);
  assert.equal(h.video.currentTime, 30);
  assert.equal(h.state.inlineControlsVisible, false);
  h.video.seekable = { length: 0 };
  h.tap({ x: 70 });
  assert.equal(h.state.inlineControlsVisible, true);
});

test("Off policy and video replacement discard pending tap without delayed mutations", () => {
  for (const action of ["disabled", "replaced"]) {
    const h = inlineControlsHarness();
    h.tap({ x: 70, flush: false });
    if (action === "disabled") h.policy("button_inline_and_fullscreen", { inlineMediaPlayerEnabled: false });
    else h.context.presentCandyInlineVideo(h.newVideo());
    h.advance(350);
    assert.equal(h.state.inlineControlsVisible, true, action);
    assert.equal(h.video.currentTime, 20, action);
  }
});

test("inline rejected horizontal drag cancels first tap rather than toggling controls later", () => {
  const h = inlineControlsHarness();
  h.tap({ x: 70, flush: false });
  const surface = h.element("fullscreen-gesture");
  h.dispatch(surface, "pointerdown", { clientX: 70 });
  h.dispatch(surface, "pointermove", { clientX: 100 });
  h.dispatch(surface, "pointerup", { clientX: 70 });
  h.advance(350);
  assert.equal(h.state.inlineControlsVisible, true);
  assert.equal(h.video.currentTime, 20);
});

test("native event timestamps retain double taps when dispatch waits for a busy renderer", () => {
  const h = inlineControlsHarness();
  h.tap({ x: 330, flush: false, eventAt: 1000 });
  h.delayDelivery(450);
  h.tap({ x: 330, flush: false, eventAt: 1160 });
  assert.equal(h.video.currentTime, 30);
  assert.equal(h.state.inlineControlsVisible, true);
  assert.equal(h.element("seek-feedback").textContent, "» +10 s");
});


test("matching second pointerdown preserves the first tap across a delayed release", () => {
  const h = inlineControlsHarness();
  h.tap({ x: 330, flush: false, eventAt: 1000 });
  const surface = h.element("fullscreen-gesture");
  h.dispatch(surface, "pointerdown", { clientX: 330, timeStamp: 1160 });
  h.advance(450);
  h.dispatch(surface, "pointerup", { clientX: 330, timeStamp: 1200 });
  assert.equal(h.video.currentTime, 30);
  assert.equal(h.state.inlineControlsVisible, true);
  assert.equal(h.element("seek-feedback").textContent, "» +10 s");
});

for (const fullscreen of [false, true]) {
  test(`configured ${fullscreen ? "fullscreen" : "inline"} double taps use independent backward and forward durations`, () => {
    const h = inlineControlsHarness({ fullscreen, paused: false });
    const host = h.state.inlineControlsHost;
    h.policy("button_inline_and_fullscreen", {
      inlineMediaPlayerSeekBackwardSeconds: 5,
      inlineMediaPlayerSeekForwardSeconds: 30,
    });
    h.tap({ x: 70, flush: false });
    h.tap({ x: 70, flush: false });
    assert.equal(h.video.currentTime, 15);
    assert.equal(h.element("seek-feedback").textContent, "« −5 s");
    assert.equal(h.element("seek-feedback").getAttribute("aria-label"), "Seek backward 5 seconds");
    h.advance(350);
    h.tap({ x: 330, flush: false });
    h.tap({ x: 330, flush: false });
    assert.equal(h.video.currentTime, 45);
    assert.equal(h.element("seek-feedback").textContent, "» +30 s");
    assert.equal(h.state.inlineControlsHost, host);
    assert.equal(h.state.inlineControlsVisible, true);
    assert.equal(h.video.paused, false);
    assert.deepEqual(h.playbackCommands, []);
  });
}

test("duration policy refresh preserves the current overlay and uses the latest value for a pending double tap", () => {
  const h = inlineControlsHarness();
  const host = h.state.inlineControlsHost;
  const surface = h.element("fullscreen-gesture");
  h.policy("button_inline_and_fullscreen", {
    inlineMediaPlayerSeekBackwardSeconds: 5,
    inlineMediaPlayerSeekForwardSeconds: 30,
  });
  h.tap({ x: 330, flush: false });
  h.policy("button_inline_and_fullscreen", {
    inlineMediaPlayerSeekBackwardSeconds: 60,
    inlineMediaPlayerSeekForwardSeconds: 15,
  });
  assert.equal(h.state.inlineControlsHost, host);
  assert.equal(h.element("fullscreen-gesture"), surface);
  h.tap({ x: 330, flush: false });
  assert.equal(h.video.currentTime, 35);
  assert.equal(h.element("seek-feedback").textContent, "» +15 s");
  assert.equal(h.video.paused, true);
  assert.deepEqual(h.playbackCommands, []);
  h.advance(350);
  h.tap({ x: 70, flush: false });
  h.tap({ x: 70, flush: false });
  assert.equal(h.video.currentTime, 0);
  assert.equal(h.element("seek-feedback").textContent, "« −35 s");
});

test("seek duration policy boundaries accept supported integers and independently default malformed or missing directions", () => {
  const h = inlineControlsHarness();
  const policy = (backward, forward) => ({
    ...h.context.contentPolicy({ inlineMediaPlayerEnabled: true }),
    inlineMediaPlayerSeekBackwardSeconds: backward,
    inlineMediaPlayerSeekForwardSeconds: forward,
  });
  for (const seconds of [5, 10, 15, 20, 30, 60]) {
    const forwarded = h.context.contentPolicy({
      inlineMediaPlayerSeekBackwardSeconds: seconds,
      inlineMediaPlayerSeekForwardSeconds: seconds,
    });
    assert.equal(forwarded.inlineMediaPlayerSeekBackwardSeconds, seconds);
    assert.equal(forwarded.inlineMediaPlayerSeekForwardSeconds, seconds);
    h.context.updateCandyInlineMediaPlayerPolicy(policy(seconds, seconds));
    assert.equal(h.state.inlineMediaPlayerSeekBackwardSeconds, seconds);
    assert.equal(h.state.inlineMediaPlayerSeekForwardSeconds, seconds);
  }
  for (const invalid of [undefined, null, "5", true, -5, 0, 9, 10.5, 61, NaN, Infinity]) {
    const forwarded = h.context.contentPolicy({
      inlineMediaPlayerSeekBackwardSeconds: invalid,
      inlineMediaPlayerSeekForwardSeconds: 30,
    });
    assert.equal(forwarded.inlineMediaPlayerSeekBackwardSeconds, 10);
    assert.equal(forwarded.inlineMediaPlayerSeekForwardSeconds, 30);
    // Bypass background sanitization to verify the content message boundary too.
    h.context.updateCandyInlineMediaPlayerPolicy(policy(invalid, 30));
    assert.equal(h.state.inlineMediaPlayerSeekBackwardSeconds, 10);
    assert.equal(h.state.inlineMediaPlayerSeekForwardSeconds, 30);
    h.context.updateCandyInlineMediaPlayerPolicy(policy(5, invalid));
    assert.equal(h.state.inlineMediaPlayerSeekBackwardSeconds, 5);
    assert.equal(h.state.inlineMediaPlayerSeekForwardSeconds, 10);
    const reverse = h.context.contentPolicy({
      inlineMediaPlayerSeekBackwardSeconds: 5,
      inlineMediaPlayerSeekForwardSeconds: invalid,
    });
    assert.equal(reverse.inlineMediaPlayerSeekBackwardSeconds, 5);
    assert.equal(reverse.inlineMediaPlayerSeekForwardSeconds, 10);
  }
  h.context.updateCandyInlineMediaPlayerPolicy(h.context.contentPolicy({ inlineMediaPlayerEnabled: true }));
  h.video.currentTime = 20;
  h.tap({ x: 70, flush: false });
  h.tap({ x: 70, flush: false });
  assert.equal(h.video.currentTime, 10);
  h.advance(350);
  h.tap({ x: 330, flush: false });
  h.tap({ x: 330, flush: false });
  assert.equal(h.video.currentTime, 20);
});

test("configured durations clamp against media bounds and feedback reports the actual movement", () => {
  const h = inlineControlsHarness();
  h.policy("button_inline_and_fullscreen", {
    inlineMediaPlayerSeekBackwardSeconds: 5,
    inlineMediaPlayerSeekForwardSeconds: 30,
  });
  const doubleTap = (x) => { h.tap({ x, flush: false }); h.tap({ x, flush: false }); h.advance(350); };
  h.video.currentTime = 2;
  doubleTap(70);
  assert.equal(h.video.currentTime, 0);
  assert.equal(h.element("seek-feedback").textContent, "« −2 s");
  h.video.currentTime = 90;
  doubleTap(330);
  assert.equal(h.video.currentTime, 100);
  assert.equal(h.element("seek-feedback").textContent, "» +10 s");
  h.video.seekable = { length: 1, start: () => 25, end: () => 40 };
  h.video.currentTime = 30;
  doubleTap(330);
  assert.equal(h.video.currentTime, 40);
  assert.equal(h.element("seek-feedback").textContent, "» +10 s");
});

test("Off clears pending configured gestures while retaining the sanitized duration policy", () => {
  const h = inlineControlsHarness();
  const settings = {
    inlineMediaPlayerSeekBackwardSeconds: 5,
    inlineMediaPlayerSeekForwardSeconds: 30,
  };
  h.policy("button_inline_and_fullscreen", settings);
  h.tap({ x: 330, flush: false });
  h.policy("disabled", settings);
  h.advance(350);
  assert.equal(h.video.currentTime, 20);
  assert.equal(h.state.inlineControlsHost, null);
  assert.equal(h.state.inlineMediaPlayerSeekBackwardSeconds, 5);
  assert.equal(h.state.inlineMediaPlayerSeekForwardSeconds, 30);
  assert.deepEqual(h.playbackCommands, []);
});

function inlineActionPlacementHarness({ youtube = true, recognizedPlayer = true } = {}) {
  let bounds = { left: 0, top: 100, right: 400, bottom: 325, width: 400, height: 225 };
  const player = {};
  const video = {
    isConnected: true,
    closest: () => recognizedPlayer ? player : null,
    getBoundingClientRect: () => bounds,
  };
  const state = {
    inlineMediaPlayerEnabled: true,
    inlineActionHost: null,
    inlineActionVideo: null,
  };
  let created = 0;
  const context = vm.createContext({
    candyUsesBackgroundVideoVisibilityFix: youtube,
    candyPictureInPicturePlayback: state,
    CANDY_INLINE_VIDEO_ACTION_SIZE_PX: 56,
    CANDY_INLINE_VIDEO_ACTION_INSET_PX: 16,
    innerWidth: 400,
    innerHeight: 800,
    document: { fullscreenElement: null },
    isCandyInlineVideoCandidate: (candidate) => candidate === video && video.isConnected,
    candyVideoPresentationExpected: () => false,
    candyInlineMediaPlayerShowsButton: () => true,
    createCandyInlineVideoAction: () => {
      created += 1;
      const properties = new Map();
      const host = {
        isConnected: true,
        contains: () => false,
        style: { setProperty: (name, value) => properties.set(name, value),
          getPropertyValue: (name) => properties.get(name) || "" },
        getBoundingClientRect: () => {
          const left = Number.parseFloat(properties.get("left"));
          const top = Number.parseFloat(properties.get("top"));
          return { left, top, right: left + 56, bottom: top + 56, width: 56, height: 56 };
        },
      };
      state.inlineActionHost = host;
      state.inlineActionVideo = video;
      return host;
    },
    removeCandyInlineVideoAction: () => {
      if (state.inlineActionHost) state.inlineActionHost.isConnected = false;
      state.inlineActionHost = null;
      state.inlineActionVideo = null;
    },
  });
  const source = asset("content.js");
  const load = (start, end) => vm.runInContext(
    start + source.split(start)[1].split(end)[0], context,
  );
  load("function candyInlineVideoSitePlayer(video) {", "function rememberCandyInlineVideoStableOrigin(video) {");
  load("function setCandyInlineActionStyle(element, property, value) {", "function createCandyInlineVideoAction(video, openEmbedded = null) {");
  load("function candyInlineVideoActionPosition(video) {", "function reportCandyInlineVideoState(preferredVideo = null) {");
  return {
    context, video, state,
    update: () => context.updateCandyInlineVideoAction(video),
    move: (next) => { bounds = { ...bounds, ...next }; },
    created: () => created,
  };
}

test("YouTube Candy launcher leaves the video settings area and sits below the exact video", () => {
  const h = inlineActionPlacementHarness();
  h.update();
  const host = h.state.inlineActionHost;
  const bounds = host.getBoundingClientRect();
  assert.equal(bounds.left, 328);
  assert.equal(bounds.top, h.video.getBoundingClientRect().bottom + 16);
  assert.equal(h.context.isCandyInlineVideoActionClick(
    { clientX: 356, clientY: 144 }, h.video, host,
  ), false, "YouTube settings hit must not activate Candy");
  assert.equal(h.context.isCandyInlineVideoActionClick(
    { clientX: 356, clientY: 369 }, h.video, host,
  ), true, "Candy launcher remains clickable below the video");
  h.move({ top: 130, bottom: 355 });
  assert.equal(h.context.isCandyInlineVideoActionClick(
    { clientX: 356, clientY: 369 }, h.video, host,
  ), false, "stale launcher coordinates reject clicks after player movement");
  h.update();
  assert.equal(h.state.inlineActionHost, host);
  assert.equal(host.getBoundingClientRect().top, 371);
});

test("YouTube launcher hides when below-player room disappears and returns after viewport recovery", () => {
  const h = inlineActionPlacementHarness();
  h.update();
  const oldHost = h.state.inlineActionHost;
  h.context.innerHeight = 390;
  assert.equal(h.context.isCandyInlineVideoActionClick(
    { clientX: 356, clientY: 369 }, h.video, oldHost,
  ), false, "viewport clipping rejects clicks before observer reconciliation");
  h.update();
  assert.equal(h.state.inlineActionHost, null);
  assert.equal(oldHost.isConnected, false);
  h.context.innerHeight = 800;
  h.update();
  assert.equal(h.created(), 2);
  assert.equal(h.state.inlineActionHost.getBoundingClientRect().top, 341);
  h.context.document.fullscreenElement = {};
  h.update();
  assert.equal(h.state.inlineActionHost, null, "page fullscreen keeps site controls unobstructed");
  h.context.document.fullscreenElement = null;
  h.move({ top: -245, bottom: -20 });
  h.update();
  assert.equal(h.state.inlineActionHost, null, "offscreen launcher does not clamp onto the viewport");
});

test("other sites and unrecognized YouTube video boxes preserve the existing launcher placement", () => {
  for (const options of [{ youtube: false }, { recognizedPlayer: false }]) {
    const h = inlineActionPlacementHarness(options);
    h.update();
    assert.equal(h.state.inlineActionHost.getBoundingClientRect().left, 328);
    assert.equal(h.state.inlineActionHost.getBoundingClientRect().top, 116);
    h.move({ top: -30, bottom: 195 });
    h.update();
    assert.equal(h.state.inlineActionHost.getBoundingClientRect().top, 0);
  }
});

test("the inline launcher hides behind a page menu and returns after the menu closes", () => {
  const h = inlineActionPlacementHarness({ youtube: false });
  const body = {};
  const video = h.video;
  const menu = { localName: "nav", parentElement: body, contains: () => false, getAttribute: () => null };
  const menuButton = { localName: "button", parentElement: menu, contains: () => false, getAttribute: () => null };
  video.contains = () => false;
  video.parentElement = body;
  h.context.document.body = body;
  h.context.getComputedStyle = (element) => ({ position: element === menu ? "fixed" : "static" });
  h.context.document.elementsFromPoint = () => [menuButton, video];
  h.update();
  const host = h.state.inlineActionHost;
  assert.equal(host.style.getPropertyValue("visibility"), "hidden");
  h.context.document.elementsFromPoint = () => [video];
  h.update();
  assert.equal(h.state.inlineActionHost, host);
  assert.equal(host.style.getPropertyValue("visibility"), "visible");
});

test("player controls stay visible while a partly overlapping menu in the player hides the launcher", () => {
  const h = inlineActionPlacementHarness({ youtube: false });
  const body = {};
  const player = { parentElement: body, contains: () => false, getAttribute: () => null };
  const video = h.video;
  const controls = { localName: "div", parentElement: player, contains: () => false, getAttribute: () => null };
  const menu = { localName: "nav", parentElement: player, contains: () => false, getAttribute: () => null };
  player.contains = (element) => element === controls || element === menu || element === video;
  video.contains = () => false;
  video.parentElement = player;
  h.context.document.body = body;
  h.context.getComputedStyle = () => ({ position: "absolute" });
  h.context.document.elementsFromPoint = () => [controls, video];
  h.update();
  const host = h.state.inlineActionHost;
  assert.equal(host.style.getPropertyValue("visibility"), "visible");
  h.context.document.elementsFromPoint = (x) => x > 365 ? [menu, controls, video] : [controls, video];
  h.update();
  assert.equal(host.style.getPropertyValue("visibility"), "hidden");
});

test("nearby menu transitions share a frame loop that ends with the animation", () => {
  const h = inlineActionPlacementHarness({ youtube: false });
  const frames = [];
  const body = {};
  const animation = { transitionProperty: "transform", playState: "running" };
  const menu = { localName: "nav", parentElement: body, contains: () => false, getAttribute: () => null,
    getAnimations: () => [animation],
    getBoundingClientRect: () => ({ left: 400, right: 530, top: 0, bottom: 400 }) };
  h.video.parentElement = body;
  h.video.contains = () => false;
  h.context.document.body = body;
  h.context.getComputedStyle = () => ({ position: "fixed" });
  h.context.requestAnimationFrame = (callback) => { frames.push(callback); return frames.length; };
  h.context.document.elementsFromPoint = () => [menu, h.video];
  h.update();
  h.context.followCandyInlineActionTransition({ isTrusted: true, propertyName: "transform", target: menu });
  h.context.followCandyInlineActionTransition({ isTrusted: true, propertyName: "transform", target: menu });
  assert.equal(frames.length, 1);
  frames.shift()();
  assert.equal(h.state.inlineActionHost.style.getPropertyValue("visibility"), "hidden");
  assert.equal(frames.length, 1);
  animation.playState = "finished";
  frames.shift()();
  assert.equal(frames.length, 0);
});

test("external player overflow rechecks a loaded anonymous direct video on a trusted action", () => {
  const h = inlineControlsHarness();
  const url = "https://media.example.com/videos/clip.mp4";
  const label = "Open in another player";
  h.policy("automatic", { externalVideoPlayerLabel: label });
  const button = h.element("external-menu-toggle");
  const action = h.element("external-menu-action");
  assert.equal(button.hidden, true);
  assert.equal(button.getAttribute("aria-label"), "More options");
  const [icon] = button.children;
  assert.equal(icon.getAttribute("viewBox"), "0 0 24 24");
  assert.equal(icon.getAttribute("aria-hidden"), "true");
  assert.deepEqual(icon.children.map((dot) => [dot.getAttribute("cx"), dot.getAttribute("cy")]),
    [["5", "12"], ["12", "12"], ["19", "12"]]);

  Object.assign(h.video, { crossOrigin: "anonymous", currentSrc: url, readyState: 2 });
  h.video.dispatchEvent(new Event("loadeddata"));
  assert.equal(button.hidden, false);
  assert.equal(action.hidden, true);
  assert.equal(action.textContent, label);
  h.dispatch(button, "click", { isTrusted: false });
  assert.equal(action.hidden, true);
  h.dispatch(button, "click");
  assert.equal(button.getAttribute("aria-expanded"), "true");
  assert.equal(action.hidden, false);
  h.dispatch(action, "click", { isTrusted: false });
  assert.equal(h.requests.length, 0);
  h.dispatch(action, "click");
  assert.equal(action.hidden, true);
  assert.deepEqual({ ...h.requests[0] }, {
    type: "inline-video-external-player", source: url, revision: 4, navigationGeneration: 2,
    documentNonce: "a".repeat(32), elementNonce: "b".repeat(32),
  });

  h.dispatch(button, "click");
  h.video.currentSrc = "https://media.example.com/videos/changed.mp4";
  h.dispatch(action, "click");
  assert.equal(h.requests.length, 1, "changed source was not approved");
  for (const [source, crossOrigin, mediaKeys] of [
    ["blob:https://media.example.com/id", "anonymous"],
    ["https://watch.example.com/video.mp4", "anonymous"],
    ["https://media.local/video.mp4", "anonymous"],
    ["https://media.example.com/new.mp4?token=short", "anonymous"],
    ["https://media.example.com/manifest.m3u8", "anonymous"],
    [url, "use-credentials"],
    [url, null],
    [url, "anonymous", {}],
  ]) {
    Object.assign(h.video, { currentSrc: source, crossOrigin, mediaKeys });
    h.video.dispatchEvent(new Event("loadeddata"));
    assert.equal(button.hidden, true, source);
  }

  Object.assign(h.video, { currentSrc: url, crossOrigin: "anonymous", mediaKeys: null });
  h.policy("automatic", { externalVideoPlayerLabel: "" });
  assert.equal(button.hidden, true, "private/native-disabled policy keeps the action hidden");
});

test("external video handoff requires current presented top-frame identity and native opt-in", () => {
  const { context, posted } = candidateHarness();
  const policy = context.policiesByToken.get("token");
  policy.externalVideoPlayerLabel = "Open in another player";
  const sender = { tab: { id: 7 }, frameId: 0 };
  const presented = { ...candidate, presented: true };
  const request = { ...candidate, source: "https://media.example.com/videos/clip.mp4" };
  assert.equal(context.forwardExternalVideoPlayerRequest(request, sender), false);
  context.updateInlineVideoState(presented, sender);
  for (const bad of [
    { ...request, revision: 2 },
    { ...request, navigationGeneration: 3 },
    { ...request, elementNonce: "c".repeat(32) },
    { ...request, documentNonce: "c".repeat(32) },
    { ...request, source: "a".repeat(1025) },
  ]) assert.equal(context.forwardExternalVideoPlayerRequest(bad, sender), false);
  assert.equal(context.forwardExternalVideoPlayerRequest(request, { ...sender, frameId: 1 }), false);
  assert.equal(context.forwardExternalVideoPlayerRequest(request, sender), true);
  assert.equal(posted.at(-1).type, "inline-video-external-player");
  assert.equal(posted.at(-1).token, "token");
  assert.equal(posted.at(-1).source, request.source);
  policy.externalVideoPlayerLabel = "";
  assert.equal(context.forwardExternalVideoPlayerRequest(request, sender), false);
});

test("embedded inline candidates require the exact active, unsandboxed, direct same-origin document", () => {
  const parentDocument = {};
  const document = {};
  const frame = {
    localName: "iframe",
    isConnected: true,
    hasAttribute: () => false,
    contentDocument: document,
    ownerDocument: parentDocument,
  };
  const top = { document: parentDocument, location: { origin: "https://example.test" } };
  const context = vm.createContext({
    self: {},
    top,
    parent: top,
    location: { protocol: "https:", origin: "https://example.test" },
    window: { frameElement: frame },
    document,
  });
  const source = asset("content.js").split("function candyEmbeddedFrame() {")[1]
    .split("function candyEmbeddedVideoIsVisible(frame, video) {")[0];
  vm.runInContext("function candyEmbeddedFrame() {" + source, context);
  assert.equal(context.candyEmbeddedFrame(), frame);
  const deny = (change, restore) => {
    change();
    assert.equal(context.candyEmbeddedFrame(), null);
    restore();
  };
  deny(() => { context.parent = {}; }, () => { context.parent = top; });
  deny(() => { frame.contentDocument = {}; }, () => { frame.contentDocument = document; });
  deny(() => { frame.isConnected = false; }, () => { frame.isConnected = true; });
  deny(() => { frame.hasAttribute = () => true; }, () => { frame.hasAttribute = () => false; });
  deny(() => { top.location.origin = "https://other.test"; }, () => { top.location.origin = context.location.origin; });
  deny(() => { context.window.frameElement = null; }, () => { context.window.frameElement = frame; });
  assert.equal(context.candyEmbeddedFrame(), frame);
});

test("fullscreen zoom toggles only the owned video and restores fit on exit, PiP and release", () => {
  const h = inlineControlsHarness();
  const attr = "data-candy-video-zoom";
  const zoom = h.element("fullscreen-zoom");
  assert.equal(zoom.hidden, true);
  h.dispatch(zoom, "click");
  assert.equal(h.video.getAttribute(attr), null);
  h.document.fullscreenElement = h.document.documentElement;
  h.document.dispatchEvent(new Event("fullscreenchange"));
  assert.equal(zoom.hidden, false);
  assert.equal(zoom.getAttribute("aria-label"), "Zoom in");
  h.dispatch(zoom, "click", { isTrusted: false });
  assert.equal(h.video.getAttribute(attr), null);
  h.dispatch(zoom, "click");
  assert.equal(h.video.getAttribute(attr), "cover");
  h.policy("automatic", { inlineMediaPlayerZoomInLabel: "Vergrößern", inlineMediaPlayerZoomOutLabel: "Verkleinern" });
  assert.equal(zoom.getAttribute("aria-label"), "Verkleinern");
  h.video.dispatchEvent(new Event("emptied"));
  assert.equal(h.video.getAttribute(attr), null);
  assert.equal(zoom.getAttribute("aria-label"), "Vergrößern");
  h.dispatch(zoom, "click");
  h.tap();
  assert.equal(zoom.hidden, true);
  assert.equal(h.video.getAttribute(attr), "cover");
  h.tap();
  h.dispatch(zoom, "click");
  assert.equal(zoom.getAttribute("aria-label"), "Vergrößern");
  assert.equal(h.video.getAttribute(attr), null);
  h.dispatch(zoom, "click");
  h.document.fullscreenElement = null;
  h.document.dispatchEvent(new Event("fullscreenchange"));
  assert.equal(h.video.getAttribute(attr), null);
  assert.equal(zoom.hidden, true);
  h.document.fullscreenElement = h.document.documentElement;
  h.document.dispatchEvent(new Event("fullscreenchange"));
  h.dispatch(zoom, "click");
  assert.equal(h.video.getAttribute(attr), "cover");
  h.state.expected = true;
  h.context.updateCandyInlineVideoControlsOverlay(h.video);
  assert.equal(h.video.getAttribute(attr), null);
  h.state.expected = false;
  h.dispatch(zoom, "click");
  assert.equal(h.video.getAttribute(attr), null);
  assert.deepEqual(h.playbackCommands, []);
  assert.equal(h.video.currentTime, 20);
  assert.deepEqual(h.requests, []);
});
