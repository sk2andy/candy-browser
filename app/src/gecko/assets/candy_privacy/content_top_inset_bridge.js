"use strict";

const policyRetryDelaysMillis = [25, 50, 100, 200, 400, 800, 1200];
const state = {
  topInsetPx: 0,
  bottomBarCardsEnabled: false,
  navigationGeneration: 0,
  revision: 0,
  scrollMetricsEnabled: false,
  hideNativePageScrollbar: false,
  performanceDiagnosticsEnabled: false,
  domDiagnosticsEnabled: false,
  cssSafeAreaTopInsetPx: 0,
  enabled: false,
  addInsetToNegativeTop: false,
  recheckAddedElements: false,
  recheckChangedElements: false,
  requireInteractionForUpdates: true,
  recheckOnResize: false,
  interactionWindowMillis: 1000,
  mutationDebounceMillis: 150,
  maxElementsPerBatch: 16,
  maxBatchDurationMillis: 4,
  maxInitialElements: 512,
  safeAreaLayoutQuietPeriodMillis: 400,
  safeAreaRequiredFailureCount: 3,
};
let policyReady = false;
let policyRetryIndex = 0;
let policyRetryTimer = 0;
let scrollMetricsFrame = 0;
let bodyUserCssPromise = null;
let guardedBody = null;
let rootScrollbarHidden = false;
let rootScrollbarUpdatePending = false;

function reconcileRootScrollbar() {
  const hide = state.hideNativePageScrollbar;
  if (rootScrollbarUpdatePending || hide === rootScrollbarHidden) return;
  const revision = state.revision;
  rootScrollbarUpdatePending = true;
  browser.runtime.sendMessage({
    type: "root-scrollbar-user-css", hide, revision,
    navigationGeneration: state.navigationGeneration,
  }).then((updated) => {
    if (updated === true) rootScrollbarHidden = hide;
  }).catch(() => {}).finally(() => {
    rootScrollbarUpdatePending = false;
    // Serialize a toggle during injection/removal; do not loop on a failed request.
    if (revision !== state.revision || hide !== state.hideNativePageScrollbar) {
      reconcileRootScrollbar();
    }
  });
}

function clearBodyUserCss() {
  if (!guardedBody) return;
  const { body, attribute, value, priority, applied } = guardedBody;
  if (body.getAttribute("data-candy-safe-area-user-body") === "true") {
    if (attribute === null) body.removeAttribute("data-candy-safe-area-user-body");
    else body.setAttribute("data-candy-safe-area-user-body", attribute);
  }
  if (body.style.getPropertyValue("--candy-safe-area-user-body-padding") === applied &&
      body.style.getPropertyPriority("--candy-safe-area-user-body-padding") === "important") {
    if (value) body.style.setProperty("--candy-safe-area-user-body-padding", value, priority);
    else body.style.removeProperty("--candy-safe-area-user-body-padding");
  }
  guardedBody = null;
}

function protectBodyWithUserCss(body, padding, navigationGeneration, revision) {
  if (!policyReady || !state.enabled || body !== document.body || !body.isConnected ||
      navigationGeneration !== state.navigationGeneration || revision !== state.revision ||
      !Number.isFinite(padding) || padding <= 0) return;
  if (guardedBody && guardedBody.body !== body) clearBodyUserCss();
  const attribute = body.getAttribute("data-candy-safe-area-user-body");
  const value = body.style.getPropertyValue("--candy-safe-area-user-body-padding");
  const priority = body.style.getPropertyPriority("--candy-safe-area-user-body-padding");
  if (guardedBody?.applied === `${padding}px` && value === guardedBody.applied &&
      priority === "important" && attribute === "true" && bodyUserCssPromise) return bodyUserCssPromise;
  if (!guardedBody) {
    guardedBody = { body, attribute, value, priority, applied: "" };
  } else {
    if (attribute !== "true") guardedBody.attribute = attribute;
    if (value !== guardedBody.applied || priority !== "important") {
      guardedBody.value = value;
      guardedBody.priority = priority;
    }
  }
  body.style.setProperty("--candy-safe-area-user-body-padding", `${padding}px`, "important");
  guardedBody.applied = body.style.getPropertyValue("--candy-safe-area-user-body-padding");
  body.setAttribute("data-candy-safe-area-user-body", "true");
  if (!bodyUserCssPromise) {
    bodyUserCssPromise = browser.runtime.sendMessage({
      type: "safe-area-user-body-css", navigationGeneration, revision,
    }).then((installed) => {
      if (installed !== true) bodyUserCssPromise = null;
      return installed;
    }).catch(() => { bodyUserCssPromise = null; return false; });
  }
  return bodyUserCssPromise;
}

function publishScrollMetrics() {
  scrollMetricsFrame = 0;
  if (!policyReady || !state.scrollMetricsEnabled) return;
  const phase = beginCandyPerformancePhase("Candy.ScrollMetrics.Publish");
  try {
    const root = document.documentElement;
    if (!root) return;
    const body = document.body;
    const scale = Number.isFinite(globalThis.devicePixelRatio) ?
      Math.max(1, globalThis.devicePixelRatio) : 1;
    const extentCssPx = Math.max(0, root.clientHeight || globalThis.innerHeight || 0);
    const rangeCssPx = Math.max(
      extentCssPx,
      root.scrollHeight || 0,
      body?.scrollHeight || 0,
    );
    browser.runtime.sendMessage({
      type: "scroll-metrics",
      revision: state.revision,
      navigationGeneration: state.navigationGeneration,
      devicePixelsPerCssPixel: scale,
      offsetPx: Math.round(Math.max(0, globalThis.scrollY || 0) * scale),
      extentPx: Math.round(extentCssPx * scale),
      rangePx: Math.round(rangeCssPx * scale),
    }).catch(() => {});
  } finally {
    endCandyPerformancePhase("Candy.ScrollMetrics.Publish", phase);
  }
}

function beginCandyPerformancePhase(name) {
  if (!state.performanceDiagnosticsEnabled) return false;
  try {
    if (typeof globalThis.performance?.mark !== "function" ||
        typeof globalThis.performance?.measure !== "function") return false;
    globalThis.performance.mark(`${name}.start`);
    return true;
  } catch (_error) {
    return false;
  }
}

function endCandyPerformancePhase(name, started) {
  if (!started) return;
  const mark = `${name}.start`;
  try {
    // The legacy two-argument overload ends at the current timestamp.
    globalThis.performance.measure(name, mark);
  } catch (_error) {
    // Profiling must not change scroll metrics or page protection.
  } finally {
    try { globalThis.performance.clearMarks(mark); } catch (_error) {}
    try { globalThis.performance.clearMeasures(name); } catch (_error) {}
  }
}

function scheduleScrollMetrics() {
  if (scrollMetricsFrame) return;
  scrollMetricsFrame = globalThis.requestAnimationFrame(publishScrollMetrics);
}

function requestPolicy() {
  policyRetryTimer = 0;
  if (policyReady) return;
  browser.runtime.sendMessage({ type: "content-policy-request" }).then(applyPolicy).catch(() => {
    schedulePolicyRetry();
  });
}

function schedulePolicyRetry() {
  if (policyReady || policyRetryTimer || policyRetryIndex >= policyRetryDelaysMillis.length) return;
  const delayMillis = policyRetryDelaysMillis[policyRetryIndex++];
  policyRetryTimer = setTimeout(requestPolicy, delayMillis);
}

function applyPolicy(policy) {
  if (!policy || policy.type !== "content-policy") return;
  if (policy.ready !== true) {
    schedulePolicyRetry();
    return;
  }
  let pageHost = null;
  try {
    const url = new URL(globalThis.location.href);
    if (url.protocol === "http:" || url.protocol === "https:") {
      pageHost = url.hostname.toLowerCase().replace(/\.$/, "");
    }
  } catch (_) {
    // Internal bootstrap documents have no web host.
  }
  const policyHost = typeof policy.pageHost === "string" ? policy.pageHost : null;
  if (pageHost !== policyHost) {
    schedulePolicyRetry();
    return;
  }
  const revision = Number.isSafeInteger(policy.revision) ? Math.max(0, policy.revision) : 0;
  if (revision < state.revision) return;
  policyReady = true;
  globalThis.CandyForcePageZoom.setEnabled(policy.forcePageZooming === true);
  if (policyRetryTimer) clearTimeout(policyRetryTimer);
  policyRetryTimer = 0;
  const safeAreaLayoutQuietPeriodMillis =
    Number.isSafeInteger(policy.safeAreaLayoutQuietPeriodMillis) ?
      Math.min(800, Math.max(100, policy.safeAreaLayoutQuietPeriodMillis)) : 400;
  const safeAreaRequiredFailureCount =
    Number.isSafeInteger(policy.safeAreaRequiredFailureCount) ?
      Math.min(5, Math.max(2, policy.safeAreaRequiredFailureCount)) : 3;
  const safeAreaSettingsChanged =
    state.safeAreaLayoutQuietPeriodMillis !== safeAreaLayoutQuietPeriodMillis ||
    state.safeAreaRequiredFailureCount !== safeAreaRequiredFailureCount;
  state.revision = revision;
  state.topInsetPx = Number.isSafeInteger(policy.topInsetPx) ?
    Math.max(0, policy.topInsetPx) : 0;
  state.bottomBarCardsEnabled = policy.bottomBarCardsEnabled === true;
  state.navigationGeneration = Number.isSafeInteger(policy.navigationGeneration) ?
    Math.max(0, policy.navigationGeneration) : 0;
  state.scrollMetricsEnabled = policy.scrollMetricsEnabled === true;
  state.hideNativePageScrollbar = policy.hideNativePageScrollbar === true;
  reconcileRootScrollbar();
  state.performanceDiagnosticsEnabled = policy.performanceDiagnosticsEnabled === true;
  state.domDiagnosticsEnabled = policy.domDiagnosticsEnabled === true;
  state.cssSafeAreaTopInsetPx = Number.isSafeInteger(policy.cssSafeAreaTopInsetPx) ?
    Math.max(0, policy.cssSafeAreaTopInsetPx) : 0;
  state.enabled = policy.geckoSafeAreaEnabled === true;
  state.addInsetToNegativeTop = policy.addInsetToNegativeTop === true;
  state.recheckAddedElements = policy.recheckAddedElements === true;
  state.recheckChangedElements = policy.recheckChangedElements === true;
  state.requireInteractionForUpdates = policy.requireInteractionForUpdates !== false;
  state.recheckOnResize = policy.recheckOnResize === true;
  state.interactionWindowMillis = boundedSafeAreaInteger(policy.interactionWindowMillis, 100, 5000, 1000);
  state.mutationDebounceMillis = boundedSafeAreaInteger(policy.mutationDebounceMillis, 50, 1000, 150);
  state.maxElementsPerBatch = boundedSafeAreaInteger(policy.maxElementsPerBatch, 4, 64, 16);
  state.maxBatchDurationMillis = boundedSafeAreaInteger(policy.maxBatchDurationMillis, 1, 8, 4);
  state.maxInitialElements = boundedSafeAreaInteger(policy.maxInitialElements, 64, 2048, 512);
  state.safeAreaLayoutQuietPeriodMillis = safeAreaLayoutQuietPeriodMillis;
  state.safeAreaRequiredFailureCount = safeAreaRequiredFailureCount;
  if (safeAreaSettingsChanged) globalThis.__candyReconfigureContentTopInset?.();
  else globalThis.__candyReconcileContentTopInset?.();
  globalThis.__candyConfigureCssSafeArea?.();
  globalThis.__candyConfigureBottomBarCards?.();
  scheduleScrollMetrics();
}

function boundedSafeAreaInteger(value, minimum, maximum, fallback) {
  return Number.isSafeInteger(value) ? Math.min(maximum, Math.max(minimum, value)) : fallback;
}

globalThis.CandyContentTopInset = Object.freeze({
  // Gecko uses its bounded CSS layer; retain shared DOM repair only for System WebView.
  nativeSafeAreaOnly: () => true,
  cssSafeAreaConfiguration: () => ({ ...state, ready: policyReady }),
  bottomBarCardsEnabled: () => state.bottomBarCardsEnabled === true,
  topInsetPx: () => state.topInsetPx,
  viewportCoverAllowed: () => true,
  navigationGeneration: () => state.navigationGeneration,
  policyRevision: () => state.revision,
  safeAreaLayoutQuietPeriodMillis: () => state.safeAreaLayoutQuietPeriodMillis,
  safeAreaRequiredFailureCount: () => state.safeAreaRequiredFailureCount,
  performanceDiagnosticsEnabled: () => state.performanceDiagnosticsEnabled,
  domDiagnosticsEnabled: () => state.domDiagnosticsEnabled,
  protectBodyWithUserCss,
  clearBodyUserCss,
  fallbackToNative: (navigationGeneration, revision, themeColor = null, topHeader = false) => {
    if (
      navigationGeneration !== state.navigationGeneration ||
      revision !== state.revision
    ) return;
    browser.runtime.sendMessage({
      type: "safe-area-fallback",
      navigationGeneration,
      revision,
      themeColor: typeof themeColor === "string" ? themeColor : null,
      topHeader: topHeader === true,
    }).catch(() => {});
  },
  statusBarBackdrop: (navigationGeneration, revision, themeColor) => {
    if (
      navigationGeneration !== state.navigationGeneration ||
      revision !== state.revision ||
      (themeColor !== null && typeof themeColor !== "string")
    ) return;
    browser.runtime.sendMessage({
      type: "status-bar-backdrop",
      navigationGeneration,
      revision,
      themeColor,
    }).catch(() => {});
  },
});

browser.runtime.onMessage.addListener((message) => {
  if (message?.type === "content-policy") applyPolicy(message);
  if (message?.type === "performance-diagnostics-state" &&
      policyReady && message.revision === state.revision) {
    state.performanceDiagnosticsEnabled = message.performanceDiagnosticsEnabled === true;
  }
  if (message?.type === "performance-diagnostics-gap" &&
      policyReady && message.revision === state.revision &&
      state.performanceDiagnosticsEnabled) {
    try {
      if (typeof globalThis.performance?.mark !== "function") return;
      globalThis.performance.mark("Candy.Diagnostics.UserObservedGap");
    } catch (_error) {
      // An optional profiling marker must not change page behavior.
    } finally {
      try { globalThis.performance.clearMarks("Candy.Diagnostics.UserObservedGap"); } catch (_error) {}
    }
  }
});
globalThis.addEventListener("pageshow", ({ persisted }) => {
  if (persisted) {
    // A cached document can miss a Candy scroll bar setting change while it is offscreen.
    browser.runtime.sendMessage({ type: "content-policy-request" }).then(applyPolicy).catch(() => {});
  }
});
globalThis.addEventListener("scroll", scheduleScrollMetrics, { passive: true });
globalThis.addEventListener("resize", scheduleScrollMetrics, { passive: true });
document.addEventListener("DOMContentLoaded", scheduleScrollMetrics, { once: true });
globalThis.addEventListener("load", scheduleScrollMetrics, { once: true });
requestPolicy();
