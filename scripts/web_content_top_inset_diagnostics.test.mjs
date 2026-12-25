import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';
import vm from 'node:vm';

const kotlinSource = readFileSync(new URL(
  '../app/src/main/java/dev/sk2andy/materialbrowser/browser/WebContentTopInsetScript.kt',
  import.meta.url,
), 'utf8');
const generatedScript = kotlinSource
  .split('        """\n')[1]
  .split('\n        """.trimIndent()')[0]
  .replaceAll("${'$'}", '$')
  .replaceAll('$bridgeName', 'CandyContentTopInset');
const bridgeScript = readFileSync(new URL(
  '../app/src/gecko/assets/candy_privacy/content_top_inset_bridge.js',
  import.meta.url,
), 'utf8');

function performanceFixture() {
  const entries = new Set();
  const published = [];
  const marks = [];
  const spans = [];
  const timestamps = new Map();
  let now = 0;
  let calls = 0;
  return {
    entries,
    published,
    marks,
    spans,
    advance(milliseconds) { now += milliseconds; },
    get calls() { return calls; },
    api: {
      mark(name) { calls++; entries.add(name); timestamps.set(name, now); marks.push(name); },
      measure(name, start, end) {
        calls++;
        assert.ok(entries.has(start));
        if (end !== undefined) assert.ok(entries.has(end));
        spans.push({ name, start: timestamps.get(start),
          end: end === undefined ? now : timestamps.get(end) });
        entries.add(name);
        published.push(name);
      },
      clearMarks(name) { calls++; entries.delete(name); timestamps.delete(name); },
      clearMeasures(name) { calls++; entries.delete(name); },
    },
  };
}

function safeAreaHarness(enabled, performance, document = { elementsFromPoint: () => [] }) {
  const helpers = generatedScript.split('const beginCandyPerformancePhase =')[1]
    .split('const currentPolicyKey =')[0];
  const discovery = generatedScript.split('const deepElementsFromPoint =')[1]
    .split('const isVisiblePositionedElement =')[0];
  const context = vm.createContext({
    performance,
    document,
    CandyContentTopInset: { performanceDiagnosticsEnabled: () => enabled },
  });
  vm.runInContext(`
    const beginCandyPerformancePhase = ${helpers}
    let layoutReadCache = null;
    const observeDiscoveredShadowRoot = () => {};
    const deepElementsFromPoint = ${discovery}
    globalThis.begin = beginCandyPerformancePhase;
    globalThis.end = endCandyPerformancePhase;
    globalThis.discover = deepElementsFromPoint;
  `, context);
  return context;
}

function bridgeHarness(performance) {
  const listeners = [];
  const context = vm.createContext({
    performance,
    CandyForcePageZoom: { setEnabled() {} },
    browser: {
      runtime: {
        sendMessage: () => Promise.resolve({ ready: false, type: 'content-policy' }),
        onMessage: { addListener(listener) { listeners.push(listener); } },
      },
    },
    document: { documentElement: { clientHeight: 800, scrollHeight: 2000 }, addEventListener() {} },
    addEventListener() {},
    requestAnimationFrame: () => 1,
    setTimeout: () => 1,
    clearTimeout() {},
    deliverMessage(message) { listeners.forEach((listener) => listener(message)); },
  });
  vm.runInContext(bridgeScript, context);
  return context;
}

function userBodyCssHarness() {
  const harness = bridgeHarness(performanceFixture().api);
  const requests = [];
  harness.browser.runtime.sendMessage = (message) => {
    requests.push({ ...message });
    return Promise.resolve(true);
  };
  harness.applyPolicy({ type: 'content-policy', ready: true, revision: 4, navigationGeneration: 2,
    cssSafeAreaTopInsetPx: 96, geckoSafeAreaEnabled: true });
  const makeBody = () => {
    const attributes = new Map();
    const properties = new Map();
    return {
      isConnected: true,
      getAttribute: (name) => attributes.get(name) ?? null,
      setAttribute: (name, value) => attributes.set(name, value),
      removeAttribute: (name) => attributes.delete(name),
      style: {
        getPropertyValue: (name) => properties.get(name)?.value || '',
        getPropertyPriority: (name) => properties.get(name)?.priority || '',
        setProperty: (name, value, priority = '') => properties.set(name, { value, priority }),
        removeProperty: (name) => properties.delete(name),
      },
    };
  };
  const body = makeBody();
  harness.document.body = body;
  return { harness, body, requests, makeBody };
}

test('body User-CSS is requested only on explicit conflict and only once per document', () => {
  const { harness, body, requests } = userBodyCssHarness();
  assert.equal(requests.length, 0);
  const installed = harness.CandyContentTopInset.protectBodyWithUserCss(body, 32, 2, 4);
  assert.equal(typeof installed.then, 'function');
  assert.equal(harness.CandyContentTopInset.protectBodyWithUserCss(body, 32, 2, 4), installed);
  assert.deepEqual(requests, [{ type: 'safe-area-user-body-css', navigationGeneration: 2, revision: 4 }]);
  assert.equal(body.getAttribute('data-candy-safe-area-user-body'), 'true');
  assert.equal(body.style.getPropertyValue('--candy-safe-area-user-body-padding'), '32px');
  assert.equal(body.style.getPropertyPriority('--candy-safe-area-user-body-padding'), 'important');
});

test('stale body User-CSS requests cannot mutate the body or send messages', () => {
  const { harness, body, requests } = userBodyCssHarness();
  harness.CandyContentTopInset.protectBodyWithUserCss(body, 32, 2, 3);
  harness.CandyContentTopInset.protectBodyWithUserCss(body, 32, 1, 4);
  assert.equal(requests.length, 0);
  assert.equal(body.getAttribute('data-candy-safe-area-user-body'), null);
  assert.equal(body.style.getPropertyValue('--candy-safe-area-user-body-padding'), '');
});

test('clearing body User-CSS restores prior author values without overwriting newer ones', () => {
  const { harness, body } = userBodyCssHarness();
  const name = '--candy-safe-area-user-body-padding';
  body.setAttribute('data-candy-safe-area-user-body', 'author');
  body.style.setProperty(name, '11px');
  harness.CandyContentTopInset.protectBodyWithUserCss(body, 32, 2, 4);
  harness.CandyContentTopInset.clearBodyUserCss();
  assert.equal(body.getAttribute('data-candy-safe-area-user-body'), 'author');
  assert.equal(body.style.getPropertyValue(name), '11px');
  assert.equal(body.style.getPropertyPriority(name), '');
  harness.CandyContentTopInset.protectBodyWithUserCss(body, 32, 2, 4);
  body.setAttribute('data-candy-safe-area-user-body', 'newer');
  body.style.setProperty(name, '27px', 'important');
  harness.CandyContentTopInset.clearBodyUserCss();
  assert.equal(body.getAttribute('data-candy-safe-area-user-body'), 'newer');
  assert.equal(body.style.getPropertyValue(name), '27px');
  assert.equal(body.style.getPropertyPriority(name), 'important');
});

test('a damaged body guard is repaired and cleanup preserves the latest author values', () => {
  const { harness, body, requests } = userBodyCssHarness();
  const marker = 'data-candy-safe-area-user-body';
  const name = '--candy-safe-area-user-body-padding';
  body.setAttribute(marker, 'author');
  body.style.setProperty(name, '11px', 'important');
  harness.CandyContentTopInset.protectBodyWithUserCss(body, 32, 2, 4);
  body.removeAttribute(marker);
  body.style.setProperty(name, '27px');
  harness.CandyContentTopInset.protectBodyWithUserCss(body, 32, 2, 4);
  assert.equal(body.getAttribute(marker), 'true');
  assert.equal(body.style.getPropertyValue(name), '32px');
  assert.equal(body.style.getPropertyPriority(name), 'important');
  assert.equal(requests.length, 1, 'Repair must reuse the existing User-CSS installation');
  harness.CandyContentTopInset.clearBodyUserCss();
  assert.equal(body.getAttribute(marker), null);
  assert.equal(body.style.getPropertyValue(name), '27px');
  assert.equal(body.style.getPropertyPriority(name), '');
});

test('replacing the body releases its protection and guards the replacement', () => {
  const { harness, body, makeBody, requests } = userBodyCssHarness();
  harness.CandyContentTopInset.protectBodyWithUserCss(body, 32, 2, 4);
  const nextBody = makeBody();
  harness.document.body = nextBody;
  body.isConnected = false;
  harness.CandyContentTopInset.protectBodyWithUserCss(body, 32, 2, 4);
  harness.CandyContentTopInset.protectBodyWithUserCss(nextBody, 48, 2, 4);
  assert.equal(body.getAttribute('data-candy-safe-area-user-body'), null);
  assert.equal(body.style.getPropertyValue('--candy-safe-area-user-body-padding'), '');
  assert.equal(nextBody.getAttribute('data-candy-safe-area-user-body'), 'true');
  assert.equal(nextBody.style.getPropertyValue('--candy-safe-area-user-body-padding'), '48px');
  assert.equal(requests.length, 1);
});

test('disabled CSS protection rejects body User-CSS requests', () => {
  const { harness, body, requests } = userBodyCssHarness();
  harness.applyPolicy({ type: 'content-policy', ready: true, revision: 5, navigationGeneration: 2,
    cssSafeAreaTopInsetPx: 96, geckoSafeAreaEnabled: false });
  harness.CandyContentTopInset.protectBodyWithUserCss(body, 32, 2, 5);
  assert.equal(requests.length, 0);
  assert.equal(body.getAttribute('data-candy-safe-area-user-body'), null);
  assert.equal(body.style.getPropertyValue('--candy-safe-area-user-body-padding'), '');
});

test('cross-domain policies cannot overwrite outgoing or incoming document state', () => {
  const harness = bridgeHarness(performanceFixture().api);
  harness.URL = URL;
  harness.location = { href: 'https://lidl.de/' };
  const policy = (pageHost, revision, navigationGeneration) => ({
    type: 'content-policy', ready: true, pageHost, revision, navigationGeneration,
    cssSafeAreaTopInsetPx: 96, geckoSafeAreaEnabled: true,
  });
  harness.applyPolicy(policy('lidl.de', 1, 1));
  harness.applyPolicy(policy('github.com', 2, 2));
  assert.equal(harness.CandyContentTopInset.policyRevision(), 1);
  assert.equal(harness.CandyContentTopInset.navigationGeneration(), 1);

  harness.location.href = 'https://GITHUB.com./explore';
  harness.applyPolicy(policy('lidl.de', 20, 1));
  harness.applyPolicy(policy(null, 21, 2));
  assert.equal(harness.CandyContentTopInset.policyRevision(), 1);
  harness.applyPolicy(policy('github.com', 2, 2));
  assert.equal(harness.CandyContentTopInset.policyRevision(), 2);
  assert.equal(harness.CandyContentTopInset.navigationGeneration(), 2);
  assert.equal(harness.CandyContentTopInset.cssSafeAreaConfiguration().cssSafeAreaTopInsetPx, 96);

  harness.location.href = 'https://github.com/settings';
  harness.applyPolicy(policy('github.com', 3, 3));
  assert.equal(harness.CandyContentTopInset.navigationGeneration(), 3, 'Same-host routes remain eligible');
});

test('internal bootstrap retains null-host policy while web document waits for its host', () => {
  const harness = bridgeHarness(performanceFixture().api);
  harness.URL = URL;
  harness.location = { href: 'about:blank' };
  harness.applyPolicy({ type: 'content-policy', ready: true, pageHost: null, revision: 1 });
  assert.equal(harness.CandyContentTopInset.policyRevision(), 1);
  harness.location.href = 'https://github.com/';
  harness.applyPolicy({ type: 'content-policy', ready: true, pageHost: null, revision: 2 });
  assert.equal(harness.CandyContentTopInset.policyRevision(), 1);
});

test('Gradle template substitutions retain a valid complete Gecko script', () => {
  new vm.Script(generatedScript);
  assert.ok(generatedScript.includes('globalThis.CandyContentTopInset'));
  assert.ok(!generatedScript.includes("${'$'}"));
});

test('native-only Gecko installs no DOM repair hooks, observers, timers or geometry reads', async () => {
  const harness = bridgeHarness(performanceFixture().api);
  // Drain the bridge's independent initial policy request before instrumenting repair calls.
  await Promise.resolve();
  harness.applyPolicy({ type: 'content-policy', ready: true, revision: 1, topInsetPx: 144 });
  assert.equal(harness.CandyContentTopInset.nativeSafeAreaOnly(), true);
  assert.equal(harness.CandyContentTopInset.topInsetPx(), 144);
  harness.document = new Proxy({}, {
    get() { throw new Error('Native-only Gecko must not touch the DOM repair surface'); },
  });
  harness.MutationObserver = class {
    constructor() { throw new Error('Native-only Gecko must not install a repair observer'); }
  };
  harness.setTimeout = () => { throw new Error('Native-only Gecko must not schedule repair'); };
  harness.requestAnimationFrame = () => { throw new Error('Native-only Gecko must not schedule repair'); };
  vm.runInContext(generatedScript, harness);
  assert.equal(harness.__candyReconcileContentTopInset, undefined);
  assert.equal(harness.__candyReconfigureContentTopInset, undefined);
  assert.equal(harness.__candyBrowserContentTopInset, undefined);
});

test('disabled safe-area diagnostics call no performance API', () => {
  const fixture = performanceFixture();
  const harness = safeAreaHarness(false, fixture.api);
  harness.discover(10, 10);
  assert.equal(fixture.calls, 0);
  assert.equal(fixture.entries.size, 0);
});

test('enabled safe-area discovery publishes static labels and clears its own entries', () => {
  const fixture = performanceFixture();
  fixture.entries.add('website-owned-marker');
  const harness = safeAreaHarness(true, fixture.api);
  for (let index = 0; index < 1000; index++) harness.discover(10, 10);
  assert.equal(fixture.published.length, 1000);
  assert.ok(fixture.published.every((name) => name === 'Candy.SafeArea.PointDiscovery'));
  assert.deepEqual([...fixture.entries], ['website-owned-marker']);
});

test('safe-area duration includes the complete native query with one mark and four timing calls', () => {
  const fixture = performanceFixture();
  const harness = safeAreaHarness(true, fixture.api, {
    elementsFromPoint() { fixture.advance(37); return []; },
  });
  harness.discover(10, 10);
  assert.deepEqual(fixture.spans, [{ name: 'Candy.SafeArea.PointDiscovery', start: 0, end: 37 }]);
  assert.deepEqual(fixture.marks, ['Candy.SafeArea.PointDiscovery.start']);
  assert.equal(fixture.calls, 4);
  assert.equal(fixture.entries.size, 0);
});

test('scroll publication retains its full duration with the same one-mark timing primitive', () => {
  const fixture = performanceFixture();
  const harness = bridgeHarness(fixture.api);
  Object.defineProperty(harness.document.documentElement, 'scrollHeight', {
    get() { fixture.advance(19); return 2000; },
  });
  harness.applyPolicy({ type: 'content-policy', ready: true, revision: 1,
    scrollMetricsEnabled: true, performanceDiagnosticsEnabled: true });
  harness.publishScrollMetrics();
  assert.deepEqual(fixture.spans, [{ name: 'Candy.ScrollMetrics.Publish', start: 0, end: 19 }]);
  assert.deepEqual(fixture.marks, ['Candy.ScrollMetrics.Publish.start']);
  assert.equal(fixture.calls, 4);
  assert.equal(fixture.entries.size, 0);
});

test('DOM exceptions still propagate and measurement entries clear in finally', () => {
  const fixture = performanceFixture();
  const failure = new Error('DOM failure');
  const harness = safeAreaHarness(true, fixture.api, {
    elementsFromPoint() { throw failure; },
  });
  assert.throws(() => harness.discover(10, 10), (error) => error === failure);
  assert.deepEqual(fixture.published, ['Candy.SafeArea.PointDiscovery']);
  assert.equal(fixture.entries.size, 0);
});

test('timing failures do not change DOM returns or original exceptions', () => {
  const fixture = performanceFixture();
  fixture.api.measure = () => { throw new Error('timing failure'); };
  const harness = safeAreaHarness(true, fixture.api);
  assert.equal(harness.discover(10, 10).length, 0);
  assert.equal(fixture.entries.size, 0);
  fixture.api.mark = () => { throw new Error('mark failure'); };
  assert.equal(harness.discover(10, 10).length, 0);
  const failure = new Error('original DOM failure');
  const failingHarness = safeAreaHarness(true, fixture.api, {
    elementsFromPoint() { throw failure; },
  });
  assert.throws(() => failingHarness.discover(10, 10), (error) => error === failure);
});

test('bridge diagnostics require explicit true and stop after recording policy toggles', () => {
  const fixture = performanceFixture();
  const harness = bridgeHarness(fixture.api);
  const publish = (revision, enabled) => {
    harness.applyPolicy({
      type: 'content-policy', ready: true, revision,
      scrollMetricsEnabled: true, performanceDiagnosticsEnabled: enabled,
    });
    harness.publishScrollMetrics();
  };
  publish(1, 'true');
  assert.equal(fixture.calls, 0);
  publish(2, true);
  assert.deepEqual(fixture.published, ['Candy.ScrollMetrics.Publish']);
  assert.equal(fixture.entries.size, 0);
  const previousCalls = fixture.calls;
  publish(3, false);
  assert.equal(fixture.calls, previousCalls);
  publish(2, true);
  assert.equal(fixture.calls, previousCalls);
  assert.equal(harness.CandyContentTopInset.performanceDiagnosticsEnabled(), false);
});

test('background content policy does not coerce truthy diagnostic input', () => {
  const source = readFileSync(new URL(
    '../app/src/gecko/assets/candy_privacy/background.js', import.meta.url,
  ), 'utf8');
  const contentPolicy = source.split('function contentPolicy(policy) {')[1]
    .split('function publishContentPolicy')[0];
  const context = vm.createContext({});
  vm.runInContext(`function contentPolicy(policy) {${contentPolicy}`, context);
  assert.equal(context.contentPolicy({ performanceDiagnosticsEnabled: true })
    .performanceDiagnosticsEnabled, true);
  for (const value of [undefined, false, 1, 'true']) {
    assert.equal(context.contentPolicy({ performanceDiagnosticsEnabled: value })
      .performanceDiagnosticsEnabled, false);
  }
});

test('force zoom stays bound to its host across navigation', () => {
  const source = readFileSync(new URL(
    '../app/src/gecko/assets/candy_privacy/background.js', import.meta.url,
  ), 'utf8');
  const body = source.split('function contentPolicy(policy) {')[1]
    .split('function publishContentPolicy')[0];
  const context = vm.createContext({});
  vm.runInContext(`function contentPolicy(policy) {${body}`, context);
  const policy = { pageHost: 'a.example', forcePageZoomHost: 'a.example', forcePageZooming: true };
  assert.equal(context.contentPolicy(policy).forcePageZooming, true);
  policy.pageHost = 'b.example';
  assert.equal(context.contentPolicy(policy).forcePageZooming, false);
});

test('Gecko CSS configuration is bounded, hot-applied and independent of the dormant legacy inset', () => {
  const harness = bridgeHarness(performanceFixture().api);
  let configurations = 0;
  harness.__candyConfigureCssSafeArea = () => configurations++;
  assert.equal(harness.CandyContentTopInset.cssSafeAreaConfiguration().ready, false);
  harness.applyPolicy({
    type: 'content-policy', ready: true, revision: 3, navigationGeneration: 8,
    topInsetPx: 0, cssSafeAreaTopInsetPx: 172, geckoSafeAreaEnabled: true,
    recheckAddedElements: true, recheckChangedElements: true, recheckOnResize: true,
    requireInteractionForUpdates: false,
    interactionWindowMillis: Number.MAX_SAFE_INTEGER,
    mutationDebounceMillis: -100,
    maxElementsPerBatch: 1000, maxBatchDurationMillis: 0, maxInitialElements: '512',
  });
  const config = harness.CandyContentTopInset.cssSafeAreaConfiguration();
  assert.equal(config.ready, true);
  assert.equal(config.enabled, true);
  assert.equal(config.cssSafeAreaTopInsetPx, 172);
  assert.equal(config.topInsetPx, 0);
  assert.equal(config.navigationGeneration, 8);
  assert.equal(config.revision, 3);
  assert.equal(config.requireInteractionForUpdates, false);
  assert.equal(config.interactionWindowMillis, 5000);
  assert.equal(config.mutationDebounceMillis, 50);
  assert.equal(config.maxElementsPerBatch, 64);
  assert.equal(config.maxBatchDurationMillis, 1);
  assert.equal(config.maxInitialElements, 512);
  assert.equal(harness.CandyContentTopInset.nativeSafeAreaOnly(), true);
  config.enabled = false;
  assert.equal(harness.CandyContentTopInset.cssSafeAreaConfiguration().enabled, true);
  harness.applyPolicy({ type: 'content-policy', ready: true, revision: 2, geckoSafeAreaEnabled: false });
  assert.equal(configurations, 1);
  harness.applyPolicy({ type: 'content-policy', ready: true, revision: 4, geckoSafeAreaEnabled: false });
  assert.equal(configurations, 2);
  assert.equal(harness.CandyContentTopInset.cssSafeAreaConfiguration().enabled, false);
});

test('native header appearance policy crosses both Gecko bridges only on explicit true', () => {
  const source = readFileSync(new URL('../app/src/gecko/assets/candy_privacy/background.js', import.meta.url), 'utf8');
  const contentPolicy = source.split('function contentPolicy(policy) {')[1].split('function publishContentPolicy')[0];
  const background = vm.createContext({});
  vm.runInContext(`function contentPolicy(policy) {${contentPolicy}`, background);
  const harness = bridgeHarness(performanceFixture().api);
  let revision = 0;
  for (const value of [undefined, 'true', 1, true, false]) {
    const policy = background.contentPolicy({ revision: ++revision, nativeTopHeaderAppearanceEnabled: value,
      cssSafeAreaTopInsetPx: 0, geckoSafeAreaEnabled: true });
    harness.applyPolicy(policy);
    const config = harness.CandyContentTopInset.cssSafeAreaConfiguration();
    assert.equal(config.nativeTopHeaderAppearanceEnabled, value === true);
    assert.equal(config.cssSafeAreaTopInsetPx, 0);
  }
});

test('negative top inset addition crosses background and bridge only on explicit true', () => {
  const source = readFileSync(new URL(
    '../app/src/gecko/assets/candy_privacy/background.js', import.meta.url,
  ), 'utf8');
  const contentPolicy = source.split('function contentPolicy(policy) {')[1]
    .split('function publishContentPolicy')[0];
  const background = vm.createContext({});
  vm.runInContext(`function contentPolicy(policy) {${contentPolicy}`, background);
  const harness = bridgeHarness(performanceFixture().api);
  const configurations = [];
  harness.__candyConfigureCssSafeArea = () => {
    configurations.push(harness.CandyContentTopInset.cssSafeAreaConfiguration().addInsetToNegativeTop);
  };
  assert.equal(harness.CandyContentTopInset.cssSafeAreaConfiguration().addInsetToNegativeTop, false);
  assert.equal(background.contentPolicy(null).addInsetToNegativeTop, false);

  let revision = 0;
  for (const value of [undefined, false, 1, 'true', true, false]) {
    const policy = background.contentPolicy({ revision: ++revision, addInsetToNegativeTop: value });
    assert.equal(policy.addInsetToNegativeTop, value === true);
    harness.applyPolicy(policy);
    assert.equal(
      harness.CandyContentTopInset.cssSafeAreaConfiguration().addInsetToNegativeTop,
      value === true,
    );
  }
  assert.deepEqual(configurations, [false, false, false, false, true, false]);
  harness.applyPolicy(background.contentPolicy({ revision: 5, addInsetToNegativeTop: true }));
  assert.equal(harness.CandyContentTopInset.cssSafeAreaConfiguration().addInsetToNegativeTop, false);
  assert.equal(configurations.length, 6);

  harness.applyPolicy({ type: 'content-policy', ready: true, revision: 7, addInsetToNegativeTop: 'true' });
  assert.equal(harness.CandyContentTopInset.cssSafeAreaConfiguration().addInsetToNegativeTop, false);
});

test('diagnostic state messages require current revision without triggering reconciliation', () => {
  const fixture = performanceFixture();
  const harness = bridgeHarness(fixture.api);
  let reconciliations = 0;
  harness.__candyReconcileContentTopInset = () => { reconciliations++; };
  harness.applyPolicy({
    type: 'content-policy', ready: true, revision: 5, scrollMetricsEnabled: true,
  });
  assert.equal(reconciliations, 1);
  harness.deliverMessage({
    type: 'performance-diagnostics-state', revision: 4, performanceDiagnosticsEnabled: true,
  });
  assert.equal(harness.CandyContentTopInset.performanceDiagnosticsEnabled(), false);
  harness.deliverMessage({
    type: 'performance-diagnostics-state', revision: 5, performanceDiagnosticsEnabled: true,
  });
  harness.publishScrollMetrics();
  assert.deepEqual(fixture.published, ['Candy.ScrollMetrics.Publish']);
  assert.equal(harness.CandyContentTopInset.policyRevision(), 5);
  assert.equal(reconciliations, 1);
  harness.deliverMessage({
    type: 'performance-diagnostics-state', revision: 5, performanceDiagnosticsEnabled: false,
  });
  const previousCalls = fixture.calls;
  harness.publishScrollMetrics();
  assert.equal(fixture.calls, previousCalls);
  assert.equal(reconciliations, 1);
});

test('background diagnostic state preserves existing policy and rejects stale revisions', () => {
  const source = readFileSync(new URL(
    '../app/src/gecko/assets/candy_privacy/background.js', import.meta.url,
  ), 'utf8');
  const helper = source.split('function publishPerformanceDiagnosticsState(message) {')[1]
    .split('function publishPerformanceDiagnosticsGap')[0];
  const policy = {
    revision: 7, navigationGeneration: 3, topInsetPx: 50, pageHost: 'website-owned-host',
    performanceDiagnosticsEnabled: false,
  };
  const policies = new Map([['session', policy]]);
  const messages = [];
  const context = vm.createContext({
    policiesByToken: policies,
    tokenByTab: new Map([[12, 'session']]),
    browser: { tabs: { sendMessage(tab, message) { messages.push([tab, message]); return Promise.resolve(); } } },
  });
  vm.runInContext(`function publishPerformanceDiagnosticsState(message) {${helper}`, context);
  context.publishPerformanceDiagnosticsState({
    token: 'session', revision: 6, performanceDiagnosticsEnabled: true,
  });
  assert.equal(messages.length, 0);
  assert.equal(policies.get('session'), policy);
  context.publishPerformanceDiagnosticsState({
    token: 'session', revision: 7, performanceDiagnosticsEnabled: true,
  });
  assert.equal(policies.get('session').revision, 7);
  assert.equal(policies.get('session').navigationGeneration, 3);
  assert.equal(policies.get('session').topInsetPx, 50);
  assert.equal(policies.get('session').pageHost, 'website-owned-host');
  assert.equal(policy.performanceDiagnosticsEnabled, false);
  assert.equal(messages.length, 1);
  assert.deepEqual(Object.keys(messages[0][1]).sort(), [
    'performanceDiagnosticsEnabled', 'revision', 'type',
  ]);
  context.publishPerformanceDiagnosticsState({
    token: 'session', revision: 7, performanceDiagnosticsEnabled: true,
  });
  assert.equal(messages.length, 1);
});

test('gap markers require enabled ready current policy and clear only their own entry', () => {
  const fixture = performanceFixture();
  fixture.entries.add('website-owned-marker');
  const harness = bridgeHarness(fixture.api);
  const gap = (revision) => harness.deliverMessage({ type: 'performance-diagnostics-gap', revision });
  gap(5);
  assert.equal(fixture.calls, 0);
  harness.applyPolicy({ type: 'content-policy', ready: true, revision: 5 });
  gap(5);
  assert.equal(fixture.calls, 0);
  harness.deliverMessage({
    type: 'performance-diagnostics-state', revision: 5, performanceDiagnosticsEnabled: true,
  });
  gap(4);
  assert.equal(fixture.calls, 0);
  gap(5);
  assert.deepEqual(fixture.marks, ['Candy.Diagnostics.UserObservedGap']);
  assert.deepEqual([...fixture.entries], ['website-owned-marker']);
  fixture.api.mark = () => { throw new Error('timing failure'); };
  assert.doesNotThrow(() => gap(5));
  fixture.api.clearMarks = () => { throw new Error('cleanup failure'); };
  assert.doesNotThrow(() => gap(5));
  Object.defineProperty(fixture.api, 'mark', { get() { throw new Error('API access failure'); } });
  assert.doesNotThrow(() => gap(5));
});

test('background gap relay contains only static type and current revision', () => {
  const source = readFileSync(new URL(
    '../app/src/gecko/assets/candy_privacy/background.js', import.meta.url,
  ), 'utf8');
  const helper = source.split('function publishPerformanceDiagnosticsGap(message) {')[1]
    .split('function scheduleContentPolicy')[0];
  const policy = { revision: 7, performanceDiagnosticsEnabled: false };
  const policies = new Map([['session', policy]]);
  const messages = [];
  const context = vm.createContext({
    policiesByToken: policies,
    tokenByTab: new Map([[12, 'session']]),
    browser: { tabs: { sendMessage(tab, message) { messages.push([tab, message]); return Promise.resolve(); } } },
  });
  vm.runInContext(`function publishPerformanceDiagnosticsGap(message) {${helper}`, context);
  context.publishPerformanceDiagnosticsGap({ token: 'session', revision: 7 });
  assert.equal(messages.length, 0);
  policy.performanceDiagnosticsEnabled = true;
  context.publishPerformanceDiagnosticsGap({ token: 'session', revision: 6 });
  assert.equal(messages.length, 0);
  context.publishPerformanceDiagnosticsGap({ token: 'missing', revision: 7 });
  assert.equal(messages.length, 0);
  context.publishPerformanceDiagnosticsGap({ token: 'session', revision: 7 });
  assert.equal(messages.length, 1);
  assert.deepEqual(Object.keys(messages[0][1]).sort(), ['revision', 'type']);
  assert.equal(messages[0][1].type, 'performance-diagnostics-gap');
  assert.equal(policies.get('session'), policy);
});

test('root scrollbar replacement sends only setting transitions and serializes rapid toggles', async () => {
  const harness = bridgeHarness(performanceFixture().api);
  const requests = [];
  const resolveRequests = [];
  harness.browser.runtime.sendMessage = message => {
    requests.push({ ...message });
    return new Promise(resolve => resolveRequests.push(resolve));
  };
  const publish = (revision, hideNativePageScrollbar) => harness.applyPolicy({
    type: 'content-policy', ready: true, revision, navigationGeneration: 3,
    scrollMetricsEnabled: true, hideNativePageScrollbar,
  });
  const flush = () => new Promise(resolve => setImmediate(resolve));
  publish(1, false);
  assert.deepEqual(requests, []);
  publish(2, true);
  publish(3, false);
  assert.deepEqual(requests, [
    { type: 'root-scrollbar-user-css', hide: true, revision: 2, navigationGeneration: 3 },
  ]);
  resolveRequests.shift()(true);
  await flush();
  assert.deepEqual(requests[1], {
    type: 'root-scrollbar-user-css', hide: false, revision: 3, navigationGeneration: 3,
  });
  resolveRequests.shift()(true);
  await flush();
  publish(4, false);
  assert.equal(requests.length, 2);
});

test('Gecko scroll metrics report the scale used to convert document offsets', () => {
  const harness = bridgeHarness(performanceFixture().api);
  const messages = [];
  harness.browser.runtime.sendMessage = message => {
    messages.push({ ...message });
    return Promise.resolve(true);
  };
  harness.applyPolicy({
    type: 'content-policy', ready: true, revision: 3, navigationGeneration: 4, scrollMetricsEnabled: true,
  });
  harness.scrollY = 120;
  for (const scale of [1, 2.625]) {
    harness.devicePixelRatio = scale;
    harness.publishScrollMetrics();
  }
  assert.deepEqual(messages, [
    {
      type: 'scroll-metrics', revision: 3, navigationGeneration: 4, devicePixelsPerCssPixel: 1,
      offsetPx: 120, extentPx: 800, rangePx: 2000,
    },
    {
      type: 'scroll-metrics', revision: 3, navigationGeneration: 4, devicePixelsPerCssPixel: 2.625,
      offsetPx: 315, extentPx: 2100, rangePx: 5250,
    },
  ]);
});
