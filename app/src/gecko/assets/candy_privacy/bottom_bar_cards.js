"use strict";

(() => {
  const stateKey = "__candyBrowserBottomBarCards";
  const marker = "data-candy-browser-bottom-bar-card";
  const candidateSelector = [
    "nav", "footer", '[role="navigation"]', '[role="toolbar"]', '[role="tablist"]',
    '[id*="bottom" i]', '[class*="bottom" i]',
    '[id*="footer" i]', '[class*="footer" i]',
    '[id*="navbar" i]', '[class*="navbar" i]',
    '[id*="tab-bar" i]', '[class*="tab-bar" i]',
    '[class*="fixed" i]', '[class*="sticky" i]', '[style*="position" i]',
  ].join(",");
  const excludedName = /cookie|consent|chat|messenger|support|intercom|captcha|modal|dialog|checkout|payment|toast|snackbar|ad[-_ ]?banner|miniplayer|mini-player/i;
  const semanticRole = /^(navigation|toolbar|tablist)$/i;
  const state = {
    observer: null,
    frame: 0,
    owned: new Set(),
    listeners: [],
    monitoring: false,
    disposed: false,
  };

  const addListener = (target, type, listener, options) => {
    target.addEventListener(type, listener, options);
    state.listeners.push([target, type, listener, options]);
  };

  const isImeVisible = () => {
    const viewport = globalThis.visualViewport;
    return Boolean(
      viewport && viewport.height > 0 &&
      viewport.height < globalThis.innerHeight * 0.82
    );
  };

  const isEnabled = () =>
    globalThis.CandyContentTopInset?.bottomBarCardsEnabled?.() === true &&
    !document.fullscreenElement &&
    !isImeVisible();

  const hasExcludedName = (element) => {
    const name = [
      element.id,
      element.getAttribute("class"),
      element.getAttribute("aria-label"),
      element.getAttribute("data-testid"),
    ].filter(Boolean).join(" ");
    return excludedName.test(name);
  };

  const hasInteractiveChild = (element) => Boolean(element.querySelector(
    'a, button, [role="button"], [role="link"], input, [tabindex]'
  ));

  const isCandidate = (element) => {
    if (!(element instanceof HTMLElement) || !element.isConnected ||
        element === document.body || element === document.documentElement ||
        element.closest('dialog, [role="dialog"], [aria-modal="true"], [popover]') ||
        hasExcludedName(element)) return false;

    const style = getComputedStyle(element);
    if ((style.position !== "fixed" && style.position !== "sticky") ||
        style.visibility === "hidden" || style.display === "none" ||
        Number.parseFloat(style.opacity) < 0.08) return false;

    if (style.transform && style.transform !== "none") {
      try {
        const matrix = new DOMMatrixReadOnly(style.transform);
        if (Math.abs(matrix.m41) > 1 || Math.abs(matrix.m11 - 1) > 0.03 ||
            Math.abs(matrix.m21) > 0.03) return false;
      } catch (_) {
        return false;
      }
    }

    const rect = element.getBoundingClientRect();
    const viewportWidth = globalThis.innerWidth;
    const viewportHeight = globalThis.innerHeight;
    if (!viewportWidth || !viewportHeight || rect.width < viewportWidth * 0.58 ||
        rect.height < 28 || rect.height > 220 || rect.top >= viewportHeight ||
        rect.bottom < viewportHeight - 360 || rect.bottom > viewportHeight + 24) return false;

    const tag = element.tagName.toLowerCase();
    const role = element.getAttribute("role") || "";
    const identifiedByName = /bottom|footer|navigation|navbar|tab[-_ ]?bar|toolbar|mobile[-_ ]?menu/i.test(
      [element.id, element.getAttribute("class"), element.getAttribute("aria-label"),
       element.getAttribute("data-testid")].filter(Boolean).join(" "),
    );
    const semantic = tag === "nav" || tag === "footer" || semanticRole.test(role) || identifiedByName;
    const visualBottomBar = rect.width >= viewportWidth * 0.68 &&
      rect.height >= 36 && rect.height <= 170 &&
      rect.top >= viewportHeight - 420 && rect.bottom >= viewportHeight - 360 &&
      hasInteractiveChild(element);
    return semantic || visualBottomBar;
  };

  const restore = (element) => {
    if (element?.getAttribute(marker) === "true") element.removeAttribute(marker);
    state.owned.delete(element);
  };

  const restoreAll = () => {
    for (const element of Array.from(state.owned)) restore(element);
  };

  const scan = () => {
    state.frame = 0;
    if (state.disposed || !isEnabled() || !document.documentElement || !document.body) {
      restoreAll();
      return;
    }

    let matches = [];
    try {
      matches = Array.from(document.querySelectorAll(candidateSelector)).filter(isCandidate);
      if (matches.length === 0) {
        matches = Array.from(document.body.querySelectorAll("*")).filter(isCandidate);
      }
      matches.sort((left, right) => {
        const a = left.getBoundingClientRect();
        const b = right.getBoundingClientRect();
        return (b.width * b.height) - (a.width * a.height);
      });
    } catch (_) {
      restoreAll();
      return;
    }

    const selected = [];
    for (const candidate of matches) {
      if (selected.some((existing) => existing === candidate || existing.contains(candidate) ||
          candidate.contains(existing))) continue;
      selected.push(candidate);
      if (selected.length >= 2) break;
    }

    const next = new Set(selected);
    for (const previous of Array.from(state.owned)) {
      if (!next.has(previous) || !previous.isConnected) restore(previous);
    }
    for (const element of next) {
      if (element.getAttribute(marker) !== "true") element.setAttribute(marker, "true");
      state.owned.add(element);
    }
  };

  const schedule = () => {
    if (state.disposed || !state.monitoring || state.frame) return;
    state.frame = globalThis.requestAnimationFrame(scan);
  };

  const stopMonitoring = () => {
    if (state.frame) globalThis.cancelAnimationFrame(state.frame);
    state.frame = 0;
    state.observer?.disconnect();
    state.observer = null;
    for (const [target, type, listener, options] of state.listeners) {
      target.removeEventListener(type, listener, options);
    }
    state.listeners = [];
    state.monitoring = false;
    restoreAll();
  };

  const observeDocument = () => {
    if (state.disposed || !state.monitoring || state.observer || !document.documentElement) return;
    state.observer = new MutationObserver(schedule);
    state.observer.observe(document.documentElement, {
      subtree: true,
      childList: true,
      attributes: true,
      attributeFilter: ["class", "id", "style", "role", "aria-label", "aria-modal", "hidden", "data-testid"],
    });
  };

  const startMonitoring = () => {
    if (state.monitoring || state.disposed) return;
    state.monitoring = true;
    observeDocument();
    addListener(document, "DOMContentLoaded", () => {
      observeDocument();
      schedule();
    }, { once: true });
    addListener(globalThis, "resize", schedule, { passive: true });
    addListener(document, "fullscreenchange", schedule, true);
    addListener(document, "focusin", schedule, true);
    addListener(document, "focusout", schedule, true);
    if (globalThis.visualViewport) {
      addListener(globalThis.visualViewport, "resize", schedule, { passive: true });
    }
    addListener(globalThis, "pageshow", schedule, true);
    addListener(globalThis, "pagehide", restoreAll, true);
  };

  const dispose = () => {
    if (state.disposed) return;
    stopMonitoring();
    state.disposed = true;
    if (globalThis[stateKey] === state) delete globalThis[stateKey];
    if (globalThis.__candyConfigureBottomBarCards === configure) {
      delete globalThis.__candyConfigureBottomBarCards;
    }
  };

  function configure() {
    if (state.disposed) return;
    if (!isEnabled()) {
      stopMonitoring();
      return;
    }
    startMonitoring();
    schedule();
  }

  globalThis[stateKey]?.dispose?.();
  state.dispose = dispose;
  globalThis[stateKey] = state;
  globalThis.__candyConfigureBottomBarCards = configure;
  configure();
})();
