import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';
import vm from 'node:vm';

const source = readFileSync(new URL('../app/src/main/assets/candy_privacy/content_safe_area_prototype.js', import.meta.url), 'utf8');
const redditSource = readFileSync(new URL('../app/src/main/assets/candy_privacy/content_safe_area_reddit.js', import.meta.url), 'utf8');

function fixture({ density = 3, nativeTop = 96, envTop = nativeTop, simulateAnimationFrames = false,
  normalizePixels = false, reparseStyles = false, prototypeSource = source, hostname = '',
  viewportContent = null, themeColor = null, mediaMatches = () => true, userCssBridge = false,
  inspectVisibleContent = false } = {}) {
  let clock = 0; let timerId = 0; let observer;
  const observers = [];
  const resizeObservers = [];
  let deliveredEnvTop = envTop;
  const frameCallbacks = [];
  const timers = new Map(); const listeners = new Map(); const mutations = []; const registrations = [];
  const reads = { style: 0, rect: 0, selector: 0 }; const fallbacks = []; const backdrops = []; let writes = 0;
  const userCssRequests = [];
  let userBodyPadding = null;
  let selectorMatches = 0;
  let ruleWrites = 0;
  const normalize = (value) => normalizePixels && /^[+-]?[\d.]+px$/.test(value) ? `${Number(Number(value.slice(0, -2)).toFixed(4))}px` : value;
  const sheets = [];
  const selectorParts = (selector) => selector.split(/,(?![^()]*\))/);
  function ruleStyle() {
    const values = new Map();
    return { getPropertyValue: (name) => values.get(name)?.value || '',
      getPropertyPriority: (name) => values.get(name)?.priority || '',
      setProperty: (name, value, priority) => { values.set(name, { value: normalize(value), priority }); ruleWrites++; },
      removeProperty: (name) => { values.delete(name); ruleWrites++; } };
  }
  class Element {
    constructor(position = 'static', top = 'auto', tag = 'div') {
      this.localName = tag; this.nodeType = 1; this.parentElement = null; this.children = [];
      this.content = '';
      this.isConnected = true; this.computed = { position, top }; this.properties = new Map();
      this.attributes = new Map();
      this.eventListeners = new Map(); this.disabled = false;
      if (tag === 'style') {
        this.sheet = { cssRules: [], ownerNode: this, media: { get mediaText() { return this.owner.getAttribute('media') || ''; }, owner: this },
          insertRule: (selector, index) => {
            const style = ruleStyle();
            const top = /top:\s*([^;]+?)\s*!important/.exec(selector)?.[1];
            if (top) style.setProperty('top', top, 'important');
            this.sheet.cssRules.splice(index, 0, { type: 1, selectorText: selector.split('{')[0].trim(), style }); return index;
          }, deleteRule: (index) => this.sheet.cssRules.splice(index, 1) };
        sheets.push(this);
      }
      this.style = {
        getPropertyValue: (name) => this.properties.get(name)?.value || '',
        getPropertyPriority: (name) => this.properties.get(name)?.priority || '',
        setProperty: (name, value, priority = '') => {
          const oldValue = this.getAttribute('style');
          if (normalizePixels && ['top', 'padding-top'].includes(name) && /^[+-]?[\d.]+px$/.test(value)) {
            value = `${Number(Number(value.slice(0, -2)).toFixed(4))}px`;
          }
          this.properties.set(name, { value, priority }); writes++;
          if (observer?.connected) mutations.push({ type: 'attributes', target: this, attributeName: 'style', oldValue });
        },
        removeProperty: (name) => {
          const oldValue = this.getAttribute('style');
          this.properties.delete(name); writes++;
          if (observer?.connected) mutations.push({ type: 'attributes', target: this, attributeName: 'style', oldValue });
        },
      };
    }
    append(element) {
      const siblings = element.parentElement?.children;
      if (siblings?.includes(element)) siblings.splice(siblings.indexOf(element), 1);
      this.children.push(element); element.parentElement = this; return element;
    }
    appendChild(element) { return this.append(element); }
    remove() {
      const siblings = this.parentElement?.children;
      if (siblings) siblings.splice(siblings.indexOf(this), 1);
      this.parentElement = null;
      const pending = [this];
      while (pending.length) {
        const element = pending.pop();
        element.isConnected = false;
        pending.push(...element.children);
      }
    }
    contains(element) {
      for (let current = element; current; current = current.parentElement) if (current === this) return true;
      return false;
    }
    get firstElementChild() { return this.children[0] || null; }
    get offsetParent() {
      if (this.computed.position === 'fixed') return null;
      for (let parent = this.parentElement; parent; parent = parent.parentElement) {
        if (parent.computed.position !== 'static' || parent.localName === 'body') return parent;
      }
      return null;
    }
    get nextElementSibling() {
      const siblings = this.parentElement?.children || [];
      return siblings[siblings.indexOf(this) + 1] || null;
    }
    getAttribute(name) {
      if (name === 'style') return this.properties.size ? JSON.stringify([...this.properties]) : null;
      if (name === 'class' && this.classes) return this.classes.join(' ');
      if (name === 'role' && this.role) return this.role;
      return this.attributes.get(name) ?? null;
    }
    setAttribute(name, value) { this.attributes.set(name, value); if (name === 'media') this.reparse(); }
    removeAttribute(name) { this.attributes.delete(name); if (name === 'media') this.reparse(); }
    hasAttribute(name) { return this.attributes.has(name); }
    addEventListener(type, callback) {
      const callbacks = this.eventListeners.get(type) || new Set(); callbacks.add(callback); this.eventListeners.set(type, callbacks);
    }
    removeEventListener(type, callback) { this.eventListeners.get(type)?.delete(callback); }
    set textContent(value) { this.content = value; this.reparse(); }
    get textContent() { return this.content; }
    get firstChild() {
      if (this.content) return { nodeType: 3, textContent: this.content, parentElement: this, nextSibling: this.children[0] || null };
      return this.children[0] || null;
    }
    reparse() {
      if (!this.sheet || !reparseStyles) return;
      this.sheet.cssRules = [];
      for (const match of this.content.matchAll(/([^{}]+)\{([^{}]+)\}/g)) this.sheet.insertRule(`${match[1]} {${match[2]}}`, this.sheet.cssRules.length);
    }
    matches(selector) {
      selectorMatches++;
      return selectorParts(selector).some((part) => {
        const conflicts = [...part.matchAll(/:not\(:where\(([^()]*)\)\)/g)];
        for (const conflict of conflicts) {
          if (selectorParts(conflict[1]).some((value) => {
            const attribute = /^\[([^\]]+)\]$/.exec(value.trim());
            return attribute ? this.getAttribute(attribute[1]) !== null : this.matches(value);
          })) return false;
          part = part.replace(conflict[0], '');
        }
        const marker = /\[([^=]+)="([^"]+)"\]/.exec(part);
        if (marker) return this.getAttribute(marker[1]) === marker[2];
        const value = part.trim();
        if (value === 'meta[name="theme-color" i]') {
          return this.localName === 'meta' && this.getAttribute('name') === 'theme-color';
        }
        const id = /#([\w-]+)/.exec(value)?.[1];
        const classes = [...value.matchAll(/\.([\w-]+)/g)].map((match) => match[1]);
        return (!id || id === this.id) && classes.every((name) => (this.classes || []).includes(name)) &&
          (id || classes.length || value === this.localName);
      });
    }
    querySelectorAll(selector) {
      const result = [];
      const pending = [...this.children];
      while (pending.length) {
        const element = pending.shift();
        if (element.matches(selector)) result.push(element);
        pending.unshift(...element.children);
      }
      return result;
    }
    querySelector(selector) { return this.querySelectorAll(selector)[0] || null; }
    getBoundingClientRect() { reads.rect++; return this.rect || { top: 0, left: 0, width: 360, height: 40, right: 360, bottom: 40 }; }
  }
  const root = new Element('static', 'auto', 'html');
  const viewport = viewportContent === null ? null : root.append(new Element('static', 'auto', 'meta'));
  viewport?.setAttribute('name', 'viewport');
  viewport?.setAttribute('content', viewportContent);
  const theme = themeColor === null ? null : root.append(new Element('static', 'auto', 'meta'));
  theme?.setAttribute('name', 'theme-color');
  theme?.setAttribute('content', themeColor);
  const body = root.append(new Element('static', 'auto', 'body'));
  const config = { ready: true, enabled: true, cssSafeAreaTopInsetPx: nativeTop, navigationGeneration: 1, revision: 1,
    recheckAddedElements: true, recheckChangedElements: true, recheckOnResize: true,
    interactionWindowMillis: 1000, mutationDebounceMillis: 150, maxElementsPerBatch: 16, maxInitialElements: 512 };
  const document = { documentElement: root, body, readyState: 'complete', visibilityState: 'visible', hidden: false,
    get styleSheets() {
      const pending = [root]; const result = [];
      while (pending.length) {
        const element = pending.shift();
        if (element.isConnected && element.sheet) result.push(element.sheet);
        pending.unshift(...element.children);
      }
      return result;
    },
    createElement: (tag) => new Element('static', 'auto', tag),
    querySelector: (selector) => {
      if (selector === 'meta[name="viewport" i]') return viewport;
      reads.selector++;
      assert.ok(['header', 'nav', 'main', '[role="banner"]'].includes(selector), 'Only bounded semantic fallback queries are expected');
      if (!document.documentElement) return null;
      const pending = [document.documentElement];
      while (pending.length) {
        const element = pending.shift();
        if (element.localName === selector || (selector === '[role="banner"]' && element.role === 'banner')) return element;
        pending.unshift(...element.children);
      }
      return null;
    },
    querySelectorAll: (selector) => {
      if (selector === 'meta[name="theme-color" i]') return theme ? [theme] : [];
      if (selector.startsWith('search, [role="search"]') || selector === 'form input[type="text"]') {
        return root.querySelectorAll(selector);
      }
      if (selector === 'meta[name="viewport" i]') return viewport ? [viewport] : [];
      if (selector === 'link[rel~="stylesheet"]') {
        const pending = [root]; const links = [];
        while (pending.length) {
          const element = pending.pop();
          if (element.localName === 'link' && (element.getAttribute('rel') || '').split(/\s+/).includes('stylesheet')) links.push(element);
          pending.push(...element.children);
        }
        return links;
      }
      if (!["header, nav, [role=\"banner\"], [role=\"navigation\"]",
        'reddit-header-small, reddit-header-large, shreddit-header', 'shreddit-app', 'main'].includes(selector)) return [];
      reads.selector++;
      return root.querySelectorAll(selector);
    },
    addEventListener: (type, callback, options) => {
      listeners.set(`document:${type}`, callback); registrations.push({ target: 'document', type, options });
    },
    removeEventListener: (type, callback) => {
      if (listeners.get(`document:${type}`) === callback) listeners.delete(`document:${type}`);
    },
  };
  if (inspectVisibleContent) {
    document.elementFromPoint = () => document.hitElement || null;
    document.createRange = () => ({
      selectNodeContents(node) { this.node = node; },
      getClientRects() { return [this.node.parentElement.getBoundingClientRect()]; },
      detach() {},
    });
  }
  function computed(element) {
    const result = { display: 'block', visibility: 'visible', paddingTop: '0px', backgroundColor: 'rgba(0, 0, 0, 0)', ...element.computed };
    const activeRules = (rules) => Array.from(rules).flatMap((rule) =>
      [4, 12].includes(rule.type) ? activeRules(rule.cssRules || []) : [rule]);
    const accessible = (sheet) => { try { return activeRules(sheet.cssRules); } catch { return []; } };
    // Model priority and simple selector specificity used by these fixtures.
    // :where() exclusions must not raise the injected rule's specificity.
    const specificity = (selector) => {
      const plain = selector.replace(/:not\(:where\([^()]*\)\)/g, '');
      return (plain.match(/#[\w-]+/g)?.length || 0) * 10000 +
        (plain.match(/\.[\w-]+|\[[^\]]+\]|:(?!:)[\w-]+/g)?.length || 0) * 100 +
        (plain.match(/(?:^|\s)[a-z][\w-]*/gi)?.length || 0);
    };
    for (const [name, camel] of [['position', 'position'], ['display', 'display'], ['top', 'top'],
      ['padding-top', 'paddingTop'], ['max-height', 'maxHeight']]) {
      const inline = element.properties.get(name);
      if (inline) result[camel] = inline.value;
      if (inline?.priority === 'important' || element.authorImportant?.[name]) continue;
      let winningPriority = inline ? 1e9 : -1;
      for (const sheet of document.styleSheets) {
        if (sheet.disabled || (sheet.media?.mediaText && sheet.media.mediaText !== 'all')) continue;
        for (const rule of accessible(sheet)) {
          const value = rule.style.getPropertyValue(name);
          if (rule.type !== 1 || !value) continue;
          const matching = selectorParts(rule.selectorText).filter((part) => element.matches(part));
          if (!matching.length) continue;
          const priority = (rule.style.getPropertyPriority(name) === 'important' ? 1e12 : 0) +
            Math.max(...matching.map(specificity));
          if (priority < winningPriority) continue;
          winningPriority = priority;
          result[camel] = value;
        }
      }
    }
    for (const name of ['top', 'paddingTop']) {
      if (result[name] === 'env(safe-area-inset-top)') result[name] = `${deliveredEnvTop / density}px`;
      if (result[name] === 'env(safe-area-inset-top, 0px)') result[name] = `${deliveredEnvTop / density}px`;
    }
    // Gecko User-Origin !important overrides author CSS without modifying the DOM.
    if (element === document.body && userBodyPadding !== null) result.paddingTop = userBodyPadding;
    return result;
  }
  const windowProxy = {};
  const context = vm.createContext({ Element, document, self: windowProxy, top: windowProxy,
    location: { hostname },
    innerWidth: 800,
    innerHeight: 800,
    scrollY: 0,
    devicePixelRatio: density,
    matchMedia: (media) => ({ matches: mediaMatches(media) }),
    CandyContentTopInset: {
      cssSafeAreaConfiguration: () => ({ ...config }),
      domDiagnosticsEnabled: () => true,
      fallbackToNative: (...args) => fallbacks.push(args),
      statusBarBackdrop: (...args) => backdrops.push(args),
    },
    getComputedStyle: (element) => {
      reads.style++;
      return computed(element);
    },
    performance: { now: () => clock },
    requestAnimationFrame: simulateAnimationFrames ? (callback) => frameCallbacks.push(callback) : undefined,
    setTimeout: (callback, delay = 0) => {
      const id = ++timerId; timers.set(id, { callback, at: clock + delay });
      assert.ok(timers.size <= (userCssBridge ? 2 : 1) + (inspectVisibleContent ? 1 : 0), 'Only bounded prototype workers may be pending'); return id;
    },
    clearTimeout: (id) => timers.delete(id),
    addEventListener: (type, callback, options) => {
      listeners.set(`window:${type}`, callback); registrations.push({ target: 'window', type, options });
    },
    removeEventListener: (type, callback) => {
      if (listeners.get(`window:${type}`) === callback) listeners.delete(`window:${type}`);
    },
    MutationObserver: class {
      constructor(callback) { this.callback = callback; observer = this; observers.push(this); }
      observe(target) { this.connected = true; (this.targets ||= new Set()).add(target); }
      disconnect() { this.connected = false; mutations.length = 0; }
    },
    ResizeObserver: class {
      constructor(callback) { this.callback = callback; this.targets = new Set(); resizeObservers.push(this); }
      observe(target) { this.targets.add(target); }
      unobserve(target) { this.targets.delete(target); }
      disconnect() { this.targets.clear(); }
    },
  });
  if (userCssBridge) {
    context.CandyContentTopInset.protectBodyWithUserCss = (...args) => {
      userCssRequests.push(args);
      return Promise.resolve(true);
    };
  }
  const flush = () => {
    for (let steps = 0; steps < 12000; steps++) {
      if (mutations.length && observer?.connected) { observer.callback(mutations.splice(0)); continue; }
      if (!timers.size) return;
      const [id, timer] = [...timers].sort((a, b) => a[1].at - b[1].at || a[0] - b[0])[0];
      timers.delete(id); clock = Math.max(clock, timer.at); timer.callback();
    }
    assert.fail('Prototype work or own-style mutation loop did not terminate');
  };
  return { body, viewport, theme, context, config, reads, timers, registrations, flush, computed, sheets, fallbacks, backdrops, userCssRequests,
    matches: () => selectorMatches,
    setEnvTop: (value) => { deliveredEnvTop = value; },
    frame(count = 1) {
      for (let index = 0; index < count; index++) frameCallbacks.shift()?.();
    },
    hasListener: (type, target = 'window') => listeners.has(`${target}:${type}`),
    writes: () => writes, ruleWrites: () => ruleWrites,
    element: (position, top, tag) => body.append(new Element(position, top, tag)),
    sheet(definitions, options = {}) {
      const node = body.append(new Element('static', 'auto', 'style'));
      Object.assign(node.sheet, options);
      const makeRule = (definition) => {
        const style = ruleStyle();
        for (const [name, value] of Object.entries(definition.declarations || {})) style.setProperty(name, value, definition.important ? 'important' : '');
        return { type: definition.type ?? 1, selectorText: definition.selector || 'div', style,
          ...(definition.children ? { cssRules: definition.children.map(makeRule) } :
            definition.nested ? { cssRules: [{}] } : {}) };
      };
      node.sheet.cssRules.push(...definitions.map(makeRule));
      return node;
    },
    start(drain = true) { vm.runInContext(prototypeSource, context); if (drain) flush(); },
    configure(next) { Object.assign(config, next); context.__candyConfigureCssSafeArea(); flush(); },
    scrollTo(y) { context.scrollY = y; },
    event(type, target = ['scroll', 'resize'].includes(type) ? 'window' : 'document', node, propertyName) {
      const listener = listeners.get(`${target}:${type}`);
      if (type === 'scroll' && !listener) return;
      assert.equal(typeof listener, 'function', `Actual ${target} ${type} listener must exist`);
      listener({ type, isTrusted: true, target: node, propertyName });
    },
    mutate(element, attributeName) {
      assert.ok(observer?.connected, 'DOM mutations need an active observer');
      observer.callback([{ type: 'attributes', target: element, attributeName }]);
    },
    added(element) { observer.callback([{ type: 'childList', target: body, addedNodes: [element], removedNodes: [] }]); },
    dispatchMutations(records) { observer.callback(records); },
    childAdded(parent, element) {
      parent.append(element);
      observer.callback([{ type: 'childList', target: parent, addedNodes: [element], removedNodes: [] }]);
    },
    shadowChildAdded(parent, element) {
      parent.append(element);
      for (const watched of observers) {
        if (watched.connected && watched.targets?.has(parent)) {
          watched.callback([{ type: 'childList', target: parent, addedNodes: [element], removedNodes: [] }]);
        }
      }
    },
    textChanged(element) { observer.callback([{ type: 'characterData', target: { parentElement: element } }]); },
    removed(element) { element.remove(); observer.callback([{ type: 'childList', target: body, addedNodes: [], removedNodes: [element] }]); },
    step() {
      if (mutations.length && observer?.connected) { observer.callback(mutations.splice(0)); return; }
      const [id, timer] = [...timers].sort((a, b) => a[1].at - b[1].at)[0] || [];
      if (timer) { timers.delete(id); clock = Math.max(clock, timer.at); timer.callback(); }
    },
    runReady() {
      for (let count = 0; count < 1000; count++) {
        if (mutations.length && observer?.connected) { observer.callback(mutations.splice(0)); continue; }
        const [id, timer] = [...timers].sort((a, b) => a[1].at - b[1].at)[0] || [];
        if (!timer || timer.at > clock) return;
        timers.delete(id); timer.callback();
      }
      assert.fail('Ready callbacks must terminate');
    },
    now: () => clock,
    advance: (millis) => { clock += millis; },
    setUserBodyPadding: (value) => { userBodyPadding = value; },
    setVisibility: (state) => { document.visibilityState = state; document.hidden = state === 'hidden'; },
    hasBodyResizeObserver: () => resizeObservers.some((watcher) => watcher.targets.has(document.body)),
    resizeBody() {
      for (const watcher of resizeObservers) {
        if (watcher.targets.has(document.body)) {
          watcher.callback([{ target: document.body, contentRect: document.body.getBoundingClientRect() }]);
        }
      }
    },
    runDue() {
      for (let steps = 0; steps < 12000; steps++) {
        if (mutations.length && observer?.connected) { observer.callback(mutations.splice(0)); continue; }
        const [id, timer] = [...timers].sort((a, b) => a[1].at - b[1].at || a[0] - b[0])[0] || [];
        if (!timer || timer.at > clock) return;
        timers.delete(id); timer.callback();
      }
      assert.fail('Prototype due work did not terminate');
    },
    diagnostics: () => context.CandyCssSafeAreaDiagnostics.sample(),
  };
}

test('deep visible banner requests a native safe area after applicable CSS correction', () => {
  const f = fixture({ viewportContent: 'viewport-fit=cover', inspectVisibleContent: true });
  let parent = f.element('static', 'auto');
  for (let i = 0; i < 12; i++) parent = parent.append(f.context.document.createElement('div'));
  parent.textContent = 'Free shipping';
  f.context.document.hitElement = parent;
  f.start();
  assert.equal(f.fallbacks.length, 1);
  assert.deepEqual(f.fallbacks[0], [1, 1, null, true]);
  assert.equal(f.computed(f.body).paddingTop, '0px');
});

test('a parser-created banner is checked as soon as the document becomes interactive', () => {
  const f = fixture({ viewportContent: 'viewport-fit=cover', inspectVisibleContent: true });
  f.context.document.readyState = 'loading';
  const text = f.element('static', 'auto', 'p');
  text.textContent = 'Shipping announcement';
  f.context.document.hitElement = text;
  f.start();
  assert.equal(f.fallbacks.length, 0);
  f.context.document.readyState = 'interactive';
  f.event('DOMContentLoaded');
  f.flush();
  assert.equal(f.fallbacks.length, 1);
});

test('background-only and already-safe content do not request a native safe area', () => {
  const f = fixture({ viewportContent: 'viewport-fit=cover', inspectVisibleContent: true });
  const background = f.element('static', 'auto');
  const text = background.append(f.context.document.createElement('p'));
  text.textContent = 'Already below the status bar';
  text.rect = { top: 40, bottom: 60, left: 0, right: 180, width: 180, height: 20 };
  f.context.document.hitElement = text;
  f.start();
  assert.equal(f.fallbacks.length, 0);
});

test('late native safe-area delivery does not permanently mark an already-aware cover page', () => {
  const f = fixture({ viewportContent: 'viewport-fit=cover', inspectVisibleContent: true,
    simulateAnimationFrames: true, envTop: 0 });
  f.body.style.setProperty('padding-top', 'env(safe-area-inset-top)');
  const text = f.element('static', 'auto', 'p');
  text.textContent = 'Safe when the renderer delivers its inset';
  f.context.document.hitElement = text;
  f.start();
  assert.equal(f.fallbacks.length, 0);
  text.rect = { top: 32, bottom: 52, left: 0, right: 180, width: 180, height: 20 };
  f.setEnvTop(96);
  f.frame(8);
  f.flush();
  assert.equal(f.fallbacks.length, 0);
});

test('unsafe cover content falls back when the renderer never delivers its inset', () => {
  const f = fixture({ viewportContent: 'viewport-fit=cover', inspectVisibleContent: true,
    simulateAnimationFrames: true, envTop: 0 });
  const text = f.element('static', 'auto', 'p');
  text.textContent = 'Unsafe banner';
  f.context.document.hitElement = text;
  f.start();
  assert.equal(f.fallbacks.length, 0);
  f.advance(3100);
  f.frame(4);
  f.flush();
  assert.equal(f.fallbacks.length, 1);
});

function topControl(f, { left = 0, resistCorrection = false } = {}) {
  const button = f.element('fixed', '0px', 'button');
  if (resistCorrection) button.style.setProperty('top', '0px', 'important');
  button.getBoundingClientRect = () => {
    const top = Number.parseFloat(f.computed(button).top) || 0;
    return { top, bottom: top + 40, left, right: left + 60, width: 60, height: 40 };
  };
  return button;
}

function semanticTopHeader(f, { animated = false, resistCorrection = false } = {}) {
  const header = f.element(animated ? 'fixed' : 'sticky', '0px', 'header');
  if (animated) {
    header.computed.transitionProperty = 'top';
    header.computed.transitionDuration = '0.3s';
    header.computed.transitionDelay = '0s';
  }
  let transitionStart;
  header.getBoundingClientRect = () => {
    const target = Number.parseFloat(f.computed(header).top) || 0;
    if (animated && target > 0 && transitionStart === undefined) transitionStart = f.now();
    const progress = animated && transitionStart !== undefined ?
      Math.min(1, (f.now() - transitionStart) / 300) : 1;
    const top = target * progress;
    return { top, bottom: top + 56, left: 0, right: 800, width: 800, height: 56 };
  };
  const button = header.append(f.context.document.createElement('button'));
  if (resistCorrection) {
    button.computed.position = 'fixed';
    button.style.setProperty('top', '0px', 'important');
  }
  button.getBoundingClientRect = () => {
    const top = resistCorrection ? 0 : header.getBoundingClientRect().top;
    return { top, bottom: top + 40, left: 0, right: 60, width: 60, height: 40 };
  };
  f.context.document.hitElement = button;
  return { header, button };
}

function unsafeHeaderControl(f, header) {
  const button = header.append(f.context.document.createElement('button'));
  button.computed.position = 'fixed';
  button.style.setProperty('top', '0px', 'important');
  button.getBoundingClientRect = () =>
    ({ top: 0, bottom: 40, left: 0, right: 60, width: 60, height: 40 });
  f.context.document.hitElement = button;
  return button;
}

test('sticky header receives CSS correction before native fallback is considered', () => {
  const f = fixture({ inspectVisibleContent: true });
  const { header, button } = semanticTopHeader(f);
  f.start(false);
  assert.equal(f.fallbacks.length, 0, 'Initial sticky geometry must not bypass CSS correction');
  f.flush();
  assert.equal(f.computed(header).top, '32px');
  assert.equal(button.getBoundingClientRect().top, 32);
  assert.equal(f.fallbacks.length, 0, 'A safely corrected sticky header keeps edge-to-edge');
});

test('animated header intermediate positions do not decide native fallback', () => {
  for (const resistCorrection of [false, true]) {
    const f = fixture({ inspectVisibleContent: true });
    const { header, button } = semanticTopHeader(f, { animated: true, resistCorrection });
    f.start(false);
    f.runReady();
    assert.equal(f.computed(header).top, '32px', 'Header correction must be installed first');
    assert.equal(f.fallbacks.length, 0, 'Transition start is not a final layout');
    assert.equal(header.getBoundingClientRect().top, 0);
    f.advance(150);
    f.runDue();
    assert.equal(header.getBoundingClientRect().top, 16, 'Header is halfway through the transition');
    assert.equal(f.fallbacks.length, 0, 'Intermediate transition geometry must not trigger fallback');
    f.advance(200);
    for (const listener of header.eventListeners.get('transitionend') || []) {
      listener({ target: header, propertyName: 'top' });
    }
    f.runDue();
    f.flush();
    assert.equal(header.getBoundingClientRect().top, 32);
    assert.equal(button.getBoundingClientRect().top, resistCorrection ? 0 : 32);
    assert.equal(f.fallbacks.length, resistCorrection ? 1 : 0,
      'Only a control still unsafe after the transition needs native protection');
  }
});

test('a late hidden search bar starts below the status bar and never paints a permanent backdrop', () => {
  for (const role of [false, true]) {
    const f = fixture({ themeColor: '#41886a' });
    if (role) {
      for (let i = 0; i < 8; i++) {
        const form = f.element('static', 'auto', 'form');
        form.append(f.context.document.createElement('input')).setAttribute('type', 'text');
      }
    }
    const article = f.element('static', 'auto', 'main');
    for (let index = 0; index < 600; index++) article.append(f.context.document.createElement('span'));
    const wrapper = f.element('relative', 'auto');
    const search = wrapper.append(f.context.document.createElement('div'));
    Object.assign(search.computed, { position: 'fixed', top: '0px' });
    if (role) search.setAttribute('role', 'search');
    else {
      const form = search.append(f.context.document.createElement('form'));
      form.append(f.context.document.createElement('input')).setAttribute('type', 'text');
    }
    search.computed.display = 'none';
    search.rect = { top: 32, left: 0, width: 800, height: 56, right: 800, bottom: 88 };
    f.start();
    f.event('scroll');
    search.computed.display = 'block';
    assert.equal(f.computed(search).top, '32px');
    f.event('click', 'document', search);
    f.flush();
    assert.deepEqual(f.backdrops, []);
    assert.deepEqual(f.fallbacks, []);
  }
});

test('ordinary forms and bottom anchored search fields do not become top bars', () => {
  const f = fixture();
  const article = f.element('static', 'auto', 'main');
  for (let index = 0; index < 600; index++) article.append(f.context.document.createElement('span'));
  const form = f.element('relative', '0px', 'form');
  form.append(f.context.document.createElement('input')).setAttribute('type', 'text');
  const dock = f.element('fixed', 'auto');
  Object.assign(dock.computed, { bottom: '0px', display: 'none' });
  dock.append(f.context.document.createElement('input')).setAttribute('type', 'search');
  f.start();
  assert.equal(f.computed(form).top, '0px');
  assert.equal(f.computed(dock).top, 'auto');
  assert.equal(f.computed(dock).bottom, '0px');
  assert.equal(f.fallbacks.length, 0);
});

function focusedToolbar({ inset = 32, panelTop = 48, nested = true, shifted = true } = {}) {
  const f = fixture({ inspectVisibleContent: true, simulateAnimationFrames: true, nativeTop: inset * 3 });
  const doc = f.context.document;
  const header = f.element(shifted ? 'fixed' : 'relative', '0px', 'header');
  const input = header.append(doc.createElement('input'));
  input.setAttribute('type', 'search');
  header.rect = { top: inset, left: 0, width: 800, height: 48, right: 800, bottom: inset + 48 };
  input.rect = { top: inset + 10, left: 40, width: 640, height: 28, right: 680, bottom: inset + 38 };
  const panel = doc.createElement('div');
  Object.assign(panel.computed, { position: 'fixed', top: panelTop + 'px', bottom: '120px' });
  panel.getBoundingClientRect = () => {
    const top = Number.parseFloat(f.computed(panel).top);
    return { top, left: 0, width: 800, height: 560, right: 800, bottom: top + 560 };
  };
  doc.elementFromPoint = (x, y) => {
    if (panel.parentElement && panel.getBoundingClientRect().top <= y) return panel;
    return y >= input.rect.top ? input : null;
  };
  f.start();
  doc.activeElement = input;
  f.event('focusin', 'document', input);
  f.frame(4);
  f.childAdded(nested ? header : f.body, panel);
  f.frame(4);
  f.flush();
  return { f, doc, input, header, panel };
}

test('late fixed suggestions align with a focused shifted header even outside the status bar', () => {
  for (const inset of [24, 32, 52]) {
    const { f, doc, input, panel } = focusedToolbar({ inset });
    assert.equal(f.computed(panel).top, inset + 48 + 'px');
    assert.equal(f.fallbacks.length, 0);
    const writes = f.ruleWrites();
    for (let i = 0; i < 100; i++) f.event('scroll', 'document');
    f.frame(4);
    assert.equal(f.ruleWrites(), writes);
    doc.activeElement = f.body;
    f.event('focusout', 'document', input);
    assert.equal(f.computed(panel).top, '48px');
    doc.activeElement = input;
    f.event('focusin', 'document', input);
    f.frame(4);
    assert.equal(f.computed(panel).top, inset + 48 + 'px');
  }
});

test('a change of safe inset realigns suggestions once; blur releases only the panel', () => {
  const { f, input, doc, panel, header } = focusedToolbar();
  for (const inset of [24, 52, 32]) {
    Object.assign(header.rect, { top: inset, bottom: inset + 48 });
    Object.assign(input.rect, { top: inset + 10, bottom: inset + 38 });
    f.configure({ cssSafeAreaTopInsetPx: inset * 3 });
    f.frame(4);
    assert.equal(f.computed(header).top, inset + 'px');
    assert.equal(f.computed(panel).top, inset + 48 + 'px');
    assert.equal(panel.eventListeners.get('pointerdown').size, 1);
  }
  doc.activeElement = f.body;
  f.event('focusout', 'document', input);
  assert.equal(f.computed(panel).top, '48px');
  assert.equal(f.computed(header).top, '32px');
  assert.equal(panel.eventListeners.get('pointerdown').size, 0);
});

test('pressing a suggestion can blur the field without moving its click target', () => {
  for (const end of ['click', 'suppressed', 'pointercancel', 'remove', 'route']) {
    const { f, input, doc, panel } = focusedToolbar();
    const [press] = panel.eventListeners.get('pointerdown');
    press({ isPrimary: true, isTrusted: true });
    doc.activeElement = f.body;
    f.event('focusout', 'document', input);
    f.frame(5);
    assert.equal(f.computed(panel).top, '80px');
    if (end === 'remove') f.removed(panel);
    else if (end === 'route') f.configure({ navigationGeneration: 2 });
    else if (end === 'pointercancel') f.event(end);
    else {
      f.event('pointerup');
      f.frame(4);
      assert.equal(f.computed(panel).top, '80px');
      if (end === 'click') {
        const [clicked] = panel.eventListeners.get('click');
        clicked({ isTrusted: true });
      } else f.flush();
    }
    f.frame(4);
    assert.equal(f.computed(panel).top, '48px');
    assert.equal(panel.eventListeners.get('click').size, 0);
    assert.equal(f.hasListener('pointerup', 'document'), false);
    assert.equal(f.hasListener('pointercancel', 'document'), false);
    assert.equal(panel.eventListeners.get('pointerdown').size, 0);
  }
});

test('unrelated panels, author-safe positions, and ordinary forms keep their own geometry', () => {
  for (const options of [{ nested: false }, { panelTop: 80 }, { panelTop: 25 }, { shifted: false }]) {
    const { f, panel } = focusedToolbar(options);
    assert.equal(f.computed(panel).top, (options.panelTop ?? 48) + 'px');
  }
});

test('focused suggestion ownership ends on removal, fullscreen, and a native inset handoff', () => {
  for (const exit of ['remove', 'fullscreen', 'native']) {
    const { f, input, doc, panel, header } = focusedToolbar();
    assert.equal(f.computed(panel).top, '80px');
    if (exit === 'remove') {
      input.remove();
      f.dispatchMutations([{ type: 'childList', target: header, addedNodes: [], removedNodes: [input] }]);
    } else if (exit === 'fullscreen') {
      doc.fullscreenElement = f.element('static', 'auto', 'video');
      f.event('fullscreenchange');
    } else f.configure({ navigationGeneration: 2, cssSafeAreaTopInsetPx: 0 });
    f.frame(4);
    assert.equal(f.computed(panel).top, '48px');
  }
});

test('translated fixed headers slide completely away and return without losing the inset', () => {
  for (const property of ['transform', 'translate']) {
    const f = fixture();
    const header = f.element('fixed', '0px', 'header');
    let offset = 0;
    header.getBoundingClientRect = () => {
      const top = Number.parseFloat(f.computed(header).top) + offset;
      return { top, bottom: top + 56, left: 0, right: 800, width: 800, height: 56 };
    };
    f.start();
    for (const delta of [-56, 0, -56, 0]) {
      offset = delta;
      header.computed[property] = delta ? (property === 'translate' ? '0 -100%' : 'matrix(1, 0, 0, 1, 0, -56)') : 'none';
      header.setAttribute('class', delta ? 'hidden' : '');
      f.mutate(header, 'class');
      f.flush();
      const rect = header.getBoundingClientRect();
      assert.equal(delta ? rect.bottom : rect.top, delta ? 0 : 32);
    }
    assert.equal(f.fallbacks.length, 0);
  }
});

test('a mid-slide reversal follows the visible header fraction and stops at rest', () => {
  const f = fixture({ simulateAnimationFrames: true });
  const header = f.element('fixed', '0px', 'header');
  let shift = 0;
  let slide = { transitionProperty: 'transform', playState: 'running' };
  header.getAnimations = () => [slide];
  header.getBoundingClientRect = () => {
    const top = Number.parseFloat(f.computed(header).top) + shift;
    return { top, bottom: top + 64, left: 0, right: 800, width: 800, height: 64 };
  };
  f.start();
  header.computed.transform = 'matrix(1, 0, 0, 1, 0, -16)';
  shift = -16;
  f.event('transitionrun', 'document', header, 'transform');
  f.flush();
  assert.equal(f.computed(header).top, '24px');
  shift = -32;
  f.frame();
  assert.equal(f.computed(header).top, '16px');
  slide.playState = 'idle';
  slide = { transitionProperty: 'transform', playState: 'running' };
  shift = -24;
  f.frame();
  assert.equal(f.computed(header).top, '20px');
  shift = 0;
  slide.playState = 'finished';
  f.frame();
  assert.equal(f.computed(header).top, '32px');
  const reads = { ...f.reads };
  f.frame(8);
  assert.deepEqual(f.reads, reads);
});

test('native fallback waits for the existing fixed-control correction', () => {
  const f = fixture({ inspectVisibleContent: true });
  const button = topControl(f);
  f.context.document.hitElement = button;
  f.start(false);
  assert.equal(f.fallbacks.length, 0, 'Do not decide before the correction worker runs');
  f.flush();
  assert.equal(f.computed(button).top, '32px');
  assert.equal(f.fallbacks.length, 0, 'A corrected control keeps edge-to-edge');
});

test('native fallback follows an unsuccessful fixed-control correction', () => {
  const f = fixture({ inspectVisibleContent: true });
  const button = topControl(f, { resistCorrection: true });
  f.context.document.hitElement = button;
  f.start(false);
  assert.equal(f.fallbacks.length, 0, 'Do not decide before the correction worker runs');
  f.flush();
  assert.equal(f.computed(button).top, '0px');
  assert.equal(f.fallbacks.length, 1, 'An uncorrected visible control needs native protection');
});

test('scroll cancellation retains the check until bounded top correction is retried', () => {
  const f = fixture({ inspectVisibleContent: true });
  const corrected = topControl(f);
  const uncorrected = topControl(f, { left: 120, resistCorrection: true });
  f.context.document.elementFromPoint = (x) => x < 100 ? corrected : uncorrected;
  f.start(false);
  assert.equal(f.fallbacks.length, 0, 'No fallback before initial correction');
  f.scrollTo(80);
  f.event('scroll');
  f.flush();
  assert.equal(f.computed(corrected).top, '32px', 'Canceled top correction is retried');
  assert.equal(f.computed(uncorrected).top, '0px');
  assert.equal(f.fallbacks.length, 1, 'The unsafe control is checked after the retry');
});

test('scrolling before an added control is corrected does not trigger native fallback', () => {
  const f = fixture({ inspectVisibleContent: true });
  f.start();
  const button = topControl(f);
  f.context.document.hitElement = button;
  f.added(button);
  f.scrollTo(80);
  f.event('scroll');
  f.flush();
  assert.equal(f.computed(button).top, '32px');
  assert.deepEqual(f.fallbacks, []);
});

test('visible controls request native protection on ordinary pages', () => {
  const f = fixture({ inspectVisibleContent: true });
  const button = f.element('fixed', '0px', 'button');
  f.context.document.hitElement = button;
  f.start();
  assert.equal(f.fallbacks.length, 1);
  f.configure({ cssSafeAreaTopInsetPx: 0, revision: 2 });
  assert.equal(f.computed(f.body).paddingTop, '0px');
});

test('ordinary Google-style flow uses existing body protection without a native fallback', () => {
  for (const tag of ['button', 'a']) {
    const f = fixture({ inspectVisibleContent: true });
    const header = f.element('static', 'auto', 'header');
    const control = header.append(f.context.document.createElement(tag));
    if (tag === 'a') control.setAttribute('href', '/');
    control.getBoundingClientRect = () => {
      const top = Number.parseFloat(f.computed(f.body).paddingTop) || 0;
      return { top, bottom: top + 40, left: 0, right: 100, width: 100, height: 40 };
    };
    f.context.document.hitElement = control;
    f.start();
    assert.equal(f.computed(f.body).paddingTop, '32px');
    assert.equal(f.fallbacks.length, 0);
  }
});

test('root-absolute Google-style header controls stay edge-to-edge', () => {
  const f = fixture({ inspectVisibleContent: true });
  const wrapper = f.element('absolute', '0px');
  wrapper.getBoundingClientRect = () => {
    const top = Number.parseFloat(f.computed(wrapper).top) || 0;
    return { top, bottom: top + 60, left: 0, right: 60, width: 60, height: 60 };
  };
  const button = wrapper.append(f.context.document.createElement('button'));
  button.getBoundingClientRect = () => {
    const top = (Number.parseFloat(f.computed(wrapper).top) || 0) + 8;
    return { top, bottom: top + 40, left: 0, right: 60, width: 60, height: 40 };
  };
  f.context.document.hitElement = button;
  f.start();
  assert.equal(f.computed(wrapper).top, '32px');
  assert.equal(f.fallbacks.length, 0);
  f.configure({ enabled: false, revision: 2 });
  assert.equal(f.computed(wrapper).top, '0px');
});

test('root-absolute controls are checked after their top transition', () => {
  for (const fixedControl of [false, true]) {
    const f = fixture({ inspectVisibleContent: true });
    const wrapper = f.element('absolute', '0px');
    wrapper.computed.transitionProperty = 'top';
    wrapper.computed.transitionDuration = '0.3s';
    let transitionStart;
    wrapper.getBoundingClientRect = () => {
      const target = Number.parseFloat(f.computed(wrapper).top) || 0;
      if (target > 0 && transitionStart === undefined) transitionStart = f.now();
      const progress = transitionStart === undefined ? 1 : Math.min(1, (f.now() - transitionStart) / 300);
      const top = target * progress;
      return { top, bottom: top + 60, left: 0, right: 60, width: 60, height: 60 };
    };
    const button = wrapper.append(f.context.document.createElement('button'));
    if (fixedControl) button.computed.position = 'fixed';
    button.getBoundingClientRect = () => {
      const top = fixedControl ? 0 : wrapper.getBoundingClientRect().top;
      return { top, bottom: top + 40, left: 0, right: 60, width: 60, height: 40 };
    };
    f.context.document.hitElement = button;
    f.start(false);
    f.runReady();
    assert.equal(f.computed(wrapper).top, '32px');
    assert.equal(wrapper.getBoundingClientRect().top, 0);
    f.advance(150);
    f.runDue();
    assert.equal(wrapper.getBoundingClientRect().top, 16);
    assert.deepEqual(f.fallbacks, []);
    f.advance(200);
    f.runDue();
    f.flush();
    assert.equal(wrapper.getBoundingClientRect().top, 32);
    assert.equal(f.fallbacks.length, fixedControl ? 1 : 0);
  }
});

test('unmovable root-absolute controls still request native protection', () => {
  const f = fixture({ inspectVisibleContent: true });
  const wrapper = f.element('absolute', '0px');
  wrapper.authorImportant = { top: true };
  const button = wrapper.append(f.context.document.createElement('button'));
  f.context.document.hitElement = button;
  f.start();
  assert.equal(f.computed(wrapper).top, '0px');
  assert.equal(f.fallbacks.length, 1);
});

test('fixed control inside a root-absolute wrapper still requests native protection', () => {
  const f = fixture({ inspectVisibleContent: true });
  const wrapper = f.element('absolute', '0px');
  wrapper.getBoundingClientRect = () => {
    const top = Number.parseFloat(f.computed(wrapper).top) || 0;
    return { top, bottom: top + 60, left: 0, right: 60, width: 60, height: 60 };
  };
  const button = wrapper.append(f.context.document.createElement('button'));
  button.computed.position = 'fixed';
  button.getBoundingClientRect = () =>
    ({ top: 8, bottom: 48, left: 0, right: 60, width: 60, height: 40 });
  f.context.document.hitElement = button;
  f.start();
  assert.equal(f.computed(wrapper).top, '0px');
  assert.equal(f.fallbacks.length, 1);
});

test('icon-only links request native protection', () => {
  const f = fixture({ viewportContent: 'viewport-fit=cover', inspectVisibleContent: true });
  const link = f.element('static', 'auto', 'a');
  link.setAttribute('href', '/cart');
  const icon = link.append(f.context.document.createElement('svg'));
  f.context.document.hitElement = icon;
  f.start();
  assert.equal(f.fallbacks.length, 1);
});

test('a banner added after document readiness requests native protection', () => {
  const f = fixture({ viewportContent: 'viewport-fit=cover', inspectVisibleContent: true });
  f.start();
  const banner = f.context.document.createElement('div');
  const text = banner.append(f.context.document.createElement('p'));
  text.textContent = 'New announcement';
  f.context.document.hitElement = text;
  f.childAdded(f.body, banner);
  f.flush();
  assert.equal(f.fallbacks.length, 1);
});

test('a later same-document route gets its own window for a delayed banner', () => {
  const f = fixture({ viewportContent: 'viewport-fit=cover', inspectVisibleContent: true });
  f.start();
  f.advance(4000);
  f.configure({ navigationGeneration: 2, revision: 2 });
  const banner = f.context.document.createElement('div');
  const text = banner.append(f.context.document.createElement('p'));
  text.textContent = 'Route announcement';
  f.context.document.hitElement = text;
  f.childAdded(f.body, banner);
  f.flush();
  assert.equal(f.fallbacks.length, 1);
  assert.equal(f.fallbacks[0][0], 2);
});

test('hidden and covered text does not trigger a native fallback', () => {
  for (const covered of [false, true]) {
    const f = fixture({ viewportContent: 'viewport-fit=cover', inspectVisibleContent: true });
    const text = f.element('static', 'auto', 'p');
    text.textContent = 'Not visible';
    if (!covered) text.computed.display = 'none';
    f.context.document.hitElement = covered ? f.body : text;
    f.start();
    assert.equal(f.fallbacks.length, 0);
  }
});

test('text inside a transparent container does not trigger a native fallback', () => {
  const f = fixture({ viewportContent: 'viewport-fit=cover', inspectVisibleContent: true });
  const container = f.element('static', 'auto');
  container.computed.opacity = '0';
  const text = container.append(f.context.document.createElement('p'));
  text.textContent = 'Invisible text';
  f.context.document.hitElement = text;
  f.start();
  assert.equal(f.fallbacks.length, 0);
});

test('scrolling normal page content into the status bar does not trigger a fallback', () => {
  const f = fixture({ viewportContent: 'viewport-fit=cover', inspectVisibleContent: true });
  const text = f.element('static', 'auto', 'p');
  text.textContent = 'Scrolled text';
  f.context.document.hitElement = text;
  f.scrollTo(100);
  f.start();
  assert.equal(f.fallbacks.length, 0);
});

test('user CSS protection is unnecessary when the computed body padding matches Candy protection', () => {
  const f = fixture({ userCssBridge: true });
  f.start();
  assert.equal(f.computed(f.body).paddingTop, '32px');
  assert.equal(f.userCssRequests.length, 0);
});

test('the content check waits for Gecko user-origin body protection', async () => {
  for (const installed of [true, false]) {
    const f = fixture({ userCssBridge: true, inspectVisibleContent: true });
    f.setUserBodyPadding('0px');
    let complete;
    f.context.CandyContentTopInset.protectBodyWithUserCss = () => new Promise((resolve) => { complete = resolve; });
    const button = f.element('static', 'auto', 'button');
    button.getBoundingClientRect = () => {
      const top = Number.parseFloat(f.computed(f.body).paddingTop) || 0;
      return { top, bottom: top + 40, left: 0, right: 60, width: 60, height: 40 };
    };
    f.context.document.hitElement = button;
    f.start(false);
    f.runReady();
    assert.equal(typeof complete, 'function');
    assert.deepEqual(f.fallbacks, [], 'Do not inspect content while user CSS is being installed');
    if (installed) f.setUserBodyPadding('32px');
    complete(installed);
    await Promise.resolve();
    f.runReady();
    assert.equal(f.fallbacks.length, installed ? 0 : 1);
  }
});

test('late user-origin body reset requests protection during bounded checks', () => {
  const f = fixture({ userCssBridge: true });
  f.start(false);
  f.advance(100); f.runDue();
  assert.equal(f.userCssRequests.length, 0);
  f.setUserBodyPadding('0px');
  f.advance(400); f.runDue();
  assert.equal(f.userCssRequests.length, 1);
  assert.deepEqual(f.userCssRequests[0], [f.body, 32, 1, 1]);
});

test('a body resize detects a user-origin reset after startup checks have ended', () => {
  const f = fixture({ userCssBridge: true });
  f.body.rect = { top: 0, left: 0, width: 360, height: 500, right: 360, bottom: 500 };
  f.start();
  assert.equal(f.hasBodyResizeObserver(), true);
  f.resizeBody();
  f.advance(100); f.runDue();
  assert.equal(f.userCssRequests.length, 0);
  f.advance(5000);
  f.setUserBodyPadding('0px');
  f.body.rect = { top: 0, left: 0, width: 360, height: 468, right: 360, bottom: 468 };
  f.resizeBody();
  f.advance(100); f.runDue();
  assert.equal(f.userCssRequests.length, 1);
  assert.deepEqual(f.userCssRequests[0], [f.body, 32, 1, 1]);
});

test('body resize observation stops when CSS protection is disabled', () => {
  const f = fixture({ userCssBridge: true });
  f.start();
  assert.equal(f.hasBodyResizeObserver(), true);
  f.configure({ enabled: false, revision: 2 });
  assert.equal(f.hasBodyResizeObserver(), false);
  f.setUserBodyPadding('0px');
  f.resizeBody();
  f.advance(100); f.runDue();
  assert.equal(f.userCssRequests.length, 0);
});

test('body resize verification waits until scrolling has been quiet for 300 ms', () => {
  const f = fixture({ userCssBridge: true });
  f.start();
  f.advance(1000);
  f.scrollTo(10);
  f.event('scroll');
  f.setUserBodyPadding('0px');
  f.resizeBody();
  f.advance(200); f.runDue();
  f.scrollTo(20);
  f.event('scroll');
  f.advance(100); f.runDue();
  f.advance(199); f.runDue();
  assert.equal(f.userCssRequests.length, 0);
  f.advance(1); f.runDue();
  assert.equal(f.userCssRequests.length, 1);
  assert.deepEqual(f.userCssRequests[0], [f.body, 32, 1, 1]);
});

test('body resize bursts perform at most one verification per 500 ms', () => {
  const f = fixture({ userCssBridge: true });
  f.start();
  f.advance(1000);
  f.resizeBody();
  f.advance(100); f.runDue();
  const readsAfterFirstCheck = f.reads.style;
  for (let index = 0; index < 50; index++) f.resizeBody();
  f.advance(499); f.runDue();
  assert.equal(f.reads.style, readsAfterFirstCheck);
  f.advance(1); f.runDue();
  assert.equal(f.reads.style, readsAfterFirstCheck + 1);
});

test('hidden tabs skip body resize checks and recheck after becoming visible', () => {
  const f = fixture({ userCssBridge: true });
  f.start();
  f.setVisibility('hidden');
  f.event('visibilitychange', 'document');
  f.setUserBodyPadding('0px');
  const readsBeforeResize = f.reads.style;
  f.resizeBody();
  f.advance(2000); f.runDue();
  assert.equal(f.userCssRequests.length, 0);
  assert.equal(f.reads.style, readsBeforeResize, 'Hidden body resize must not read computed styles');
  f.setVisibility('visible');
  f.event('visibilitychange', 'document');
  f.advance(500); f.runDue();
  assert.ok(f.userCssRequests.length >= 1);
  assert.deepEqual(f.userCssRequests[0], [f.body, 32, 1, 1]);
});

test('user CSS protection preserves body padding larger than the system inset', () => {
  const f = fixture({ userCssBridge: true });
  f.body.style.setProperty('padding-top', '80px');
  f.start(false);
  f.setUserBodyPadding('0px');
  f.advance(100); f.runDue();
  assert.equal(f.userCssRequests.length, 1);
  assert.deepEqual(f.userCssRequests[0], [f.body, 80, 1, 1]);
});

test('a user-origin reset before page load requests protection on load', () => {
  const f = fixture({ userCssBridge: true });
  f.start();
  f.setUserBodyPadding('0px');
  f.event('load', 'window');
  f.runDue();
  assert.equal(f.userCssRequests.length, 1);
  assert.deepEqual(f.userCssRequests[0], [f.body, 32, 1, 1]);
});

test('disabling CSS protection prevents a late body conflict from requesting user CSS', () => {
  const f = fixture({ userCssBridge: true });
  f.start(false);
  f.configure({ enabled: false, revision: 2 });
  f.setUserBodyPadding('0px');
  f.event('load', 'window');
  f.flush();
  assert.equal(f.userCssRequests.length, 0);
});

test('viewport-fit cover does not request user CSS for a conflicting body reset', () => {
  const f = fixture({ userCssBridge: true, viewportContent: 'width=device-width, viewport-fit=cover' });
  const main = f.element('static', 'auto', 'main');
  main.textContent = 'Page content';
  main.rect = { top: 0, left: 0, width: 800, height: 400, right: 800, bottom: 400 };
  f.start(false);
  assert.equal(f.computed(f.body).paddingTop, '32px', 'Fixture must start with an active body protection rule');
  assert.equal(f.hasBodyResizeObserver(), false);
  f.setUserBodyPadding('0px');
  f.resizeBody();
  f.event('load', 'window');
  f.flush();
  assert.equal(f.computed(f.body).paddingTop, '0px', 'Fixture must simulate the competing User-Origin rule');
  assert.equal(f.userCssRequests.length, 0);
});

test('removal-only mutations release protected subtrees without a trusted interaction or geometry reads', () => {
  const f = fixture();
  f.start();
  const baseline = f.diagnostics().ownedCount;
  for (let cycle = 0; cycle < 100; cycle++) {
    const subtree = f.element('static', 'auto');
    const header = f.element('fixed', '8px');
    subtree.append(header);
    f.event('click', 'document', subtree);
    f.added(subtree);
    f.flush();
    assert.equal(f.computed(header).top, '40px');
    // Let the trusted discovery window expire; removal must still drop ownership.
    f.scrollTo(10);
    f.event('scroll');
    f.flush();
    const reads = { style: f.reads.style, rect: f.reads.rect };
    f.removed(subtree);
    f.flush();
    assert.equal(f.diagnostics().ownedCount, baseline, `Detached ownership after cycle ${cycle}`);
    assert.equal(f.computed(header).top, '8px');
    assert.deepEqual({ style: f.reads.style, rect: f.reads.rect }, reads);
  }
});

test('removed negative-top nodes restore their marker and leave capacity for later nodes', () => {
  const f = fixture({ hostname: 'amazon.in' });
  f.config.maxInitialElements = 64;
  f.start();
  for (let cycle = 0; cycle < 100; cycle++) {
    const header = f.element('fixed', '-50px');
    header.classes = ['s-mobile-toolbar-sticky'];
    f.added(header);
    f.flush();
    assert.equal(header.attributes.size, 1, `Negative-top marker before removal ${cycle}`);
    f.removed(header);
    f.flush();
    assert.equal(header.attributes.size, 0, `Restored marker after removal ${cycle}`);
    assert.equal(f.computed(header).top, '-50px');
  }
});

test('removing a large subtree releases stylesheet owners beyond the mutation discovery budget', () => {
  const f = fixture();
  const subtree = f.element('static', 'auto');
  for (let index = 0; index < 80; index++) subtree.append(f.element('static', 'auto'));
  const sheet = f.sheet([{ selector: '.floating', declarations: { position: 'fixed', top: '8px' } }]);
  subtree.append(sheet);
  f.start();
  assert.equal(f.diagnostics().cssSourceCount, 1);
  f.removed(subtree);
  f.flush();
  assert.equal(f.diagnostics().cssSourceCount, 0);
  assert.equal(f.diagnostics().cssRulesApplied, 0);
});

test('viewport-fit cover without effective safe-area use receives CSS protection', () => {
  const f = fixture({ viewportContent: 'width=device-width, VIEWPORT-FIT = cover' });
  f.body.style.setProperty('padding-top', '4px');
  const header = f.element('fixed', '8px', 'header');
  header.rect = { top: 0, left: 0, width: 800, height: 56, right: 800, bottom: 56 };
  const main = f.element('static', 'auto', 'main');
  main.textContent = 'Unprotected page content';
  main.rect = { top: 4, left: 0, width: 800, height: 400, right: 800, bottom: 404 };
  const bottomNavigation = f.element('fixed', '600px', 'nav');
  bottomNavigation.computed.bottom = '0px';
  bottomNavigation.rect = { top: 600, left: 0, width: 800, height: 48, right: 800, bottom: 648 };
  const hiddenProbe = f.element('static', 'auto');
  hiddenProbe.computed.display = 'none';
  hiddenProbe.style.setProperty('padding-top', 'env(safe-area-inset-top)');
  f.start();
  assert.equal(f.diagnostics().active, true);
  assert.equal(f.hasListener('scroll'), true, 'Active cover repair still cancels broad work on scroll');
  const beforeScroll = { ...f.reads };
  const matchesBeforeScroll = f.matches();
  for (let index = 0; index < 100; index++) f.event('scroll');
  f.flush();
  assert.deepEqual(f.reads, beforeScroll);
  assert.equal(f.matches(), matchesBeforeScroll);
  assert.equal(f.computed(f.body).paddingTop, '32px');
  assert.equal(f.computed(header).top, '40px');
  assert.equal(f.computed(bottomNavigation).top, '600px');
  assert.equal(f.computed(bottomNavigation).bottom, '0px');
});

test('root absolute header stack clears the top safe area without moving nested absolute content', () => {
  const f = fixture();
  const wrapper = f.element('static', 'auto');
  const topHeader = wrapper.append(f.element('absolute', '0px'));
  topHeader.id = 'top-header';
  topHeader.rect = { top: 0, left: 0, width: 800, height: 31, right: 800, bottom: 31 };
  const mainHeader = wrapper.append(f.element('absolute', '31px', 'header'));
  mainHeader.id = 'main-header';
  mainHeader.rect = { top: 31, left: 0, width: 800, height: 80, right: 800, bottom: 111 };
  const logo = mainHeader.append(f.element('absolute', '0px'));
  logo.rect = { top: 31, left: 0, width: 100, height: 80, right: 100, bottom: 111 };
  const hero = wrapper.append(f.element('absolute', '0px'));
  hero.rect = { top: 0, left: 0, width: 800, height: 700, right: 800, bottom: 700 };

  f.start();
  assert.equal(f.computed(f.body).paddingTop, '32px');
  assert.equal(f.computed(topHeader).top, '32px');
  assert.equal(f.computed(mainHeader).top, '63px');
  assert.equal(f.computed(logo).top, '0px');
  assert.equal(f.computed(hero).top, '0px');
  f.scrollTo(200); f.event('scroll'); f.flush();
  assert.equal(f.computed(topHeader).top, '32px');
  assert.equal(f.computed(mainHeader).top, '63px');
});

test('cover page protects only root absolute headers lacking an author safe-area offset', () => {
  const f = fixture({ viewportContent: 'viewport-fit=cover' });
  const unaware = f.element('absolute', '0px', 'header');
  unaware.rect = { top: 0, left: 0, width: 800, height: 48, right: 800, bottom: 48 };
  const aware = f.element('absolute', 'auto', 'header');
  aware.style.setProperty('top', 'env(safe-area-inset-top)');
  aware.rect = { top: 32, left: 0, width: 800, height: 48, right: 800, bottom: 80 };
  const main = f.element('static', 'auto', 'main');
  main.textContent = 'Page content';
  main.rect = { top: 0, left: 0, width: 800, height: 400, right: 800, bottom: 400 };

  f.start();
  assert.equal(f.computed(unaware).top, '32px');
  assert.equal(f.computed(aware).top, '32px');
});

test('viewport-fit cover with effective safe-area padding and top keeps author geometry', () => {
  const f = fixture({ viewportContent: 'width=device-width,viewport-fit=cover' });
  f.body.style.setProperty('padding-top', 'env(safe-area-inset-top)');
  const header = f.element('fixed', 'auto', 'header');
  header.style.setProperty('top', 'env(safe-area-inset-top)');
  header.rect = { top: 32, left: 0, width: 800, height: 56, right: 800, bottom: 88 };
  const main = f.element('static', 'auto', 'main');
  main.textContent = 'Safe-area-aware page content';
  main.rect = { top: 32, left: 0, width: 800, height: 400, right: 800, bottom: 432 };
  f.start();
  assert.equal(f.computed(f.body).paddingTop, '32px');
  assert.equal(f.computed(header).top, '32px');
});

test('same-document route generation rechecks cover protection with unchanged viewport meta', () => {
  const f = fixture({ viewportContent: 'viewport-fit=cover' });
  f.body.style.setProperty('padding-top', '4px');
  const header = f.element('fixed', '0px', 'header');
  header.rect = { top: 0, left: 0, width: 800, height: 56, right: 800, bottom: 56 };
  const main = f.element('static', 'auto', 'main');
  main.content = 'Detail';
  main.rect = { top: 4, left: 0, width: 800, height: 400, right: 800, bottom: 404 };
  f.start();
  assert.equal(f.diagnostics().active, true);

  f.body.style.setProperty('padding-top', '32px');
  header.computed.top = '32px';
  header.rect.top = 32; header.rect.bottom = 88;
  main.rect.top = 32; main.rect.bottom = 432;
  f.configure({ navigationGeneration: 2 });
  assert.equal(f.diagnostics().active, false);

  f.body.style.setProperty('padding-top', '4px');
  header.computed.top = '0px';
  header.rect.top = 0; header.rect.bottom = 56;
  main.rect.top = 4; main.rect.bottom = 404;
  f.configure({ navigationGeneration: 3 });
  assert.equal(f.diagnostics().active, true);
});

test('unchanged cover protection retains its stylesheet and anchors across menu mutations', () => {
  const f = fixture({ viewportContent: 'viewport-fit=cover' });
  const header = f.element('fixed', '0px', 'header');
  header.rect = { top: 0, left: 0, width: 800, height: 56, right: 800, bottom: 56 };
  const main = f.element('static', 'auto', 'main');
  main.content = 'Visible page content';
  f.start();
  assert.equal(f.diagnostics().active, true);
  assert.equal(f.computed(header).top, '32px');
  assert.equal(f.computed(f.body).paddingTop, '32px');

  const layer = f.sheets.find((element) => element.isConnected &&
    element.parentElement === f.context.document.documentElement);
  assert.ok(layer);
  const rules = [...layer.sheet.cssRules];
  const headerMarkers = [...header.attributes];
  const bodyMarkers = [...f.body.attributes];
  const assertRetained = () => {
    assert.equal(layer.isConnected, true, 'An unchanged cover decision must not detach protection');
    assert.equal(layer.sheet.cssRules.length, rules.length);
    for (let index = 0; index < rules.length; index++) {
      assert.equal(layer.sheet.cssRules[index], rules[index], 'Existing anchors keep their rule identity');
    }
    assert.deepEqual([...header.attributes], headerMarkers);
    assert.deepEqual([...f.body.attributes], bodyMarkers);
    assert.equal(f.computed(header).top, '32px');
    assert.equal(f.computed(f.body).paddingTop, '32px');
  };

  for (const classes of [['menu-open'], []]) {
    header.classes = classes;
    f.event('click', 'document', header);
    f.mutate(header, 'class');
    assertRetained();
    f.flush();
    assertRetained();
  }

  const menu = f.context.document.createElement('nav');
  menu.content = 'Menu links';
  f.childAdded(header, menu);
  assertRetained();
  f.flush();
  assertRetained();
});

test('unchanged cover protection adds missing body padding when normal flow appears', () => {
  const f = fixture({ viewportContent: 'viewport-fit=cover' });
  const header = f.element('fixed', '0px', 'header');
  header.rect = { top: 0, left: 0, width: 800, height: 56, right: 800, bottom: 56 };
  f.start();
  assert.equal(f.diagnostics().active, true);
  assert.equal(f.computed(header).top, '32px');
  assert.equal(f.computed(f.body).paddingTop, '0px');

  const main = f.element('static', 'auto', 'main');
  main.content = 'New visible page content';
  f.added(main);
  f.flush();

  assert.equal(f.computed(f.body).paddingTop, '32px');
  assert.equal(f.computed(header).top, '32px');
});

test('a late top-level chat shell reveal protects normal flow without a click or resize', () => {
  const f = fixture({ viewportContent: 'viewport-fit=cover' });
  const shell = f.element('static', 'auto');
  shell.setAttribute('hidden', '');
  shell.computed.display = 'none';
  const header = f.element('static', 'auto', 'header');
  shell.append(header);
  header.content = 'Chat';
  header.rect = { top: 0, left: 0, width: 800, height: 48, right: 800, bottom: 48 };
  const unrelated = f.element('static', 'auto');
  unrelated.setAttribute('hidden', '');
  unrelated.rect = { top: 100, left: 0, width: 800, height: 48, right: 800, bottom: 148 };
  f.start();
  f.advance(4000);
  f.flush();
  assert.equal(f.diagnostics().active, false);

  unrelated.removeAttribute('hidden');
  f.dispatchMutations([{ type: 'attributes', target: unrelated, attributeName: 'hidden', oldValue: '' }]);
  assert.equal(f.diagnostics().active, false, 'An unrelated reveal does not consume the early protection');
  shell.computed.display = 'block';
  shell.removeAttribute('hidden');
  f.dispatchMutations([{ type: 'attributes', target: shell, attributeName: 'hidden', oldValue: '' }]);
  assert.equal(f.diagnostics().active, true);
  assert.equal(f.computed(f.body).paddingTop, '32px', 'Protect visible controls before the next paint');
  f.flush();
  const stable = { ...f.reads };
  for (let update = 0; update < 20; update++) {
    unrelated.setAttribute('hidden', '');
    f.dispatchMutations([{ type: 'attributes', target: unrelated, attributeName: 'hidden', oldValue: null }]);
    unrelated.removeAttribute('hidden');
    f.dispatchMutations([{ type: 'attributes', target: unrelated, attributeName: 'hidden', oldValue: '' }]);
  }
  f.flush();
  assert.equal(f.reads.rect, stable.rect, 'Unrelated subsequent updates do no layout reads');
  assert.equal(f.computed(f.body).paddingTop, '32px', 'Do not change the settled layout');
});

test('cover shell reveal does not take ownership of positioned widgets or modal menus', () => {
  for (const [position, role] of [['fixed', null], ['absolute', null], ['static', 'dialog']]) {
    const f = fixture({ viewportContent: 'viewport-fit=cover' });
    const panel = f.element(position, '0px');
    panel.setAttribute('hidden', '');
    if (role) panel.setAttribute('role', role);
    panel.computed.display = 'none';
    const header = f.element('static', 'auto', 'header');
    header.content = 'Widget';
    header.rect = { top: 0, left: 0, width: 800, height: 48, right: 800, bottom: 48 };
    panel.append(header);
    f.start();
    panel.computed.display = 'block';
    panel.removeAttribute('hidden');
    f.dispatchMutations([{ type: 'attributes', target: panel, attributeName: 'hidden', oldValue: '' }]);
    assert.equal(f.diagnostics().active, false);
    assert.equal(f.computed(f.body).paddingTop, '0px');
  }
});

test('cover body scroll lock gains its inset before the debounced worker', () => {
  const f = fixture({ viewportContent: 'viewport-fit=cover' });
  const header = f.element('sticky', '0px', 'header');
  header.rect = { top: 0, left: 0, width: 800, height: 56, right: 800, bottom: 56 };
  const logo = f.context.document.createElement('svg');
  header.append(logo);
  f.start();
  assert.equal(f.computed(f.body).paddingTop, '0px');
  assert.equal(f.computed(header).top, '32px');

  f.event('click', 'document', header);
  f.body.computed.position = 'fixed';
  f.body.computed.top = '0px';
  f.body.classes = ['scroll-locked'];
  f.mutate(f.body, 'class');
  assert.equal(f.computed(f.body).top, '32px', 'The containing block is protected before any worker runs');
  assert.equal(f.computed(f.body).paddingTop, '0px');
  f.flush();
  assert.equal(f.computed(f.body).top, '32px');

  f.body.computed.position = 'static';
  f.body.computed.top = 'auto';
  f.body.classes = [];
  f.mutate(f.body, 'class');
  f.flush();
  f.event('click', 'document', header);
  f.body.computed.position = 'fixed';
  f.body.computed.top = '0px';
  f.body.classes = ['scroll-locked'];
  f.mutate(f.body, 'class');
  assert.equal(f.computed(f.body).top, '32px', 'Reopening does not add a second inset');
});

test('cover body scroll lock keeps existing body padding without another top inset', () => {
  const f = fixture({ viewportContent: 'viewport-fit=cover' });
  const header = f.element('sticky', '0px', 'header');
  header.content = 'Visible header text';
  header.rect = { top: 0, left: 0, width: 800, height: 56, right: 800, bottom: 56 };
  f.start();
  assert.equal(f.computed(f.body).paddingTop, '32px');

  for (let opening = 0; opening < 2; opening++) {
    f.event('click', 'document', header);
    f.body.computed.position = 'fixed';
    f.body.computed.top = '0px';
    f.body.classes = ['scroll-locked'];
    f.mutate(f.body, 'class');
    assert.equal(f.computed(f.body).top, '0px', 'Existing body padding already protects the flow');
    assert.equal(f.computed(f.body).paddingTop, '32px');
    f.flush();
    assert.equal(f.computed(f.body).top, '0px', 'The worker does not duplicate the inset either');

    f.body.computed.position = 'static';
    f.body.computed.top = 'auto';
    f.body.classes = [];
    f.mutate(f.body, 'class');
    f.flush();
  }
});

test('loading cover protects an SVG-first sticky header synchronously', () => {
  const f = fixture({ viewportContent: 'viewport-fit=cover' });
  f.context.document.readyState = 'loading';
  const header = f.element('sticky', '0px', 'header');
  header.rect = { top: 0, left: 0, width: 800, height: 56, right: 800, bottom: 56 };
  header.append(f.context.document.createElement('svg'));
  f.start(false);
  assert.equal(f.computed(header).top, '32px', 'Protection precedes the first worker or parser completion');
  assert.equal(f.computed(f.body).paddingTop, '0px');
});

test('loading cover protects a header promoted by parser-time CSS without a quiet delay', () => {
  const f = fixture({ viewportContent: 'viewport-fit=cover' });
  f.context.document.readyState = 'loading';
  const header = f.element('static', 'auto', 'header');
  header.rect = { top: 0, left: 0, width: 800, height: 56, right: 800, bottom: 56 };
  header.append(f.context.document.createElement('svg'));
  f.start();
  assert.equal(f.diagnostics().active, false);
  header.computed.position = 'sticky';
  header.computed.top = '0px';
  header.classes = ['styled'];
  f.mutate(header, 'class');
  assert.equal(f.computed(header).top, '32px', 'Parser-time promotion needs no trusted click or worker');
  assert.equal(f.computed(f.body).paddingTop, '0px');
});

test('immediate cover body protection keeps the changed-element interaction gates', () => {
  for (const changedElements of [true, false]) {
    const f = fixture({ viewportContent: 'viewport-fit=cover' });
    const header = f.element('sticky', '0px', 'header');
    header.rect = { top: 0, left: 0, width: 800, height: 56, right: 800, bottom: 56 };
    f.start();
    f.configure({ recheckChangedElements: changedElements });
    if (!changedElements) f.event('click', 'document', header);
    f.body.computed.position = 'fixed';
    f.body.computed.top = '0px';
    f.body.classes = ['scroll-locked'];
    f.mutate(f.body, 'class');
    assert.equal(f.computed(f.body).top, '0px');
  }
});

test('cover route watches late generic div replacement only during bounded settling', () => {
  const f = fixture({ viewportContent: 'viewport-fit=cover' });
  const header = f.element('fixed', '32px', 'header');
  header.rect = { top: 32, left: 0, width: 800, height: 56, right: 800, bottom: 88 };
  const main = f.element('static', 'auto', 'main');
  main.content = 'Initial safe content';
  main.rect = { top: 32, left: 0, width: 800, height: 400, right: 800, bottom: 432 };
  f.start();
  assert.equal(f.diagnostics().active, false);

  f.configure({ navigationGeneration: 2 });
  assert.equal(f.diagnostics().active, false);
  const movedContent = f.element('static', 'auto');
  movedContent.content = 'Router content';
  movedContent.rect = { top: 0, left: 0, width: 800, height: 300, right: 800, bottom: 300 };
  f.added(movedContent);
  f.flush();
  assert.equal(f.diagnostics().active, true);
  assert.equal(f.hasListener('scroll'), true);
});

test('late native env delivery rechecks an initially protected cover page once', () => {
  const f = fixture({ viewportContent: 'viewport-fit=cover', envTop: 0,
    simulateAnimationFrames: true });
  f.body.style.setProperty('padding-top', 'env(safe-area-inset-top)');
  const header = f.element('fixed', 'auto', 'header');
  header.style.setProperty('top', 'env(safe-area-inset-top)');
  header.rect = { top: 0, left: 0, width: 800, height: 56, right: 800, bottom: 56 };
  const main = f.element('static', 'auto', 'main');
  main.content = 'Protected page content';
  main.rect = { top: 0, left: 0, width: 800, height: 400, right: 800, bottom: 400 };
  f.start();
  assert.equal(f.diagnostics().active, true);
  f.setEnvTop(96);
  header.rect.top = 32; header.rect.bottom = 88;
  main.rect.top = 32; main.rect.bottom = 432;
  f.frame(4);
  f.flush();
  assert.equal(f.diagnostics().active, false);
  assert.equal(f.computed(header).top, '32px');
  assert.equal(f.computed(f.body).paddingTop, '32px');
});

test('viewport-fit cover protects only an unaware fixed anchor on a mixed page', () => {
  const f = fixture({ viewportContent: 'viewport-fit=cover' });
  f.body.style.setProperty('padding-top', 'env(safe-area-inset-top)');
  const aware = f.element('fixed', 'auto', 'header');
  aware.style.setProperty('top', 'env(safe-area-inset-top)');
  aware.rect = { top: 32, left: 0, width: 800, height: 56, right: 800, bottom: 88 };
  const unaware = f.element('fixed', '8px', 'header');
  unaware.rect = { top: 0, left: 0, width: 800, height: 56, right: 800, bottom: 56 };
  const main = f.element('static', 'auto', 'main');
  main.textContent = 'Page content below safe area';
  main.rect = { top: 32, left: 0, width: 800, height: 400, right: 800, bottom: 432 };
  f.start();
  assert.equal(f.computed(f.body).paddingTop, '32px');
  assert.equal(f.computed(aware).top, '32px');
  assert.equal(f.computed(unaware).top, '40px');
});

test('cover page catches an unprotected custom fixed top control with safe body flow', () => {
  const f = fixture({ viewportContent: 'viewport-fit=cover' });
  f.body.style.setProperty('padding-top', 'env(safe-area-inset-top)');
  const control = f.element('fixed', '0px', 'custom-topbar');
  control.rect = { top: 0, left: 0, width: 800, height: 48, right: 800, bottom: 48 };
  const main = f.element('static', 'auto', 'main');
  main.textContent = 'Protected flow';
  main.rect = { top: 32, left: 0, width: 800, height: 400, right: 800, bottom: 432 };
  f.start();
  assert.equal(f.computed(f.body).paddingTop, '32px');
  assert.equal(f.computed(control).top, '32px');
});

test('cover page accepts combined top and padding that keep header content safe', () => {
  const f = fixture({ viewportContent: 'viewport-fit=cover' });
  f.body.style.setProperty('padding-top', 'env(safe-area-inset-top)');
  const header = f.element('fixed', '16px', 'header');
  header.style.setProperty('padding-top', '16px');
  header.rect = { top: 16, left: 0, width: 800, height: 48, right: 800, bottom: 64 };
  const main = f.element('static', 'auto', 'main');
  main.textContent = 'Protected flow';
  main.rect = { top: 32, left: 0, width: 800, height: 400, right: 800, bottom: 432 };
  f.start();
  assert.equal(f.computed(header).top, '16px');
  assert.equal(f.computed(f.body).paddingTop, '32px');
});

test('viewport meta change rechecks cover protection without a policy update', () => {
  const f = fixture({ viewportContent: 'viewport-fit=cover' });
  f.body.style.setProperty('padding-top', 'env(safe-area-inset-top)');
  const header = f.element('fixed', 'auto', 'header');
  header.style.setProperty('top', 'env(safe-area-inset-top)');
  header.rect = { top: 32, left: 0, width: 800, height: 56, right: 800, bottom: 88 };
  const main = f.element('static', 'auto', 'main');
  main.textContent = 'Page content after viewport change';
  main.rect = { top: 32, left: 0, width: 800, height: 400, right: 800, bottom: 432 };
  f.start();
  assert.equal(f.computed(header).top, '32px');
  assert.equal(f.hasListener('scroll'), false);

  f.body.style.setProperty('padding-top', '4px');
  header.style.setProperty('top', '8px');
  header.rect = { top: 0, left: 0, width: 800, height: 56, right: 800, bottom: 56 };
  main.rect = { top: 4, left: 0, width: 800, height: 400, right: 800, bottom: 404 };
  f.viewport.setAttribute('content', 'width=device-width');
  f.mutate(f.viewport, 'content');
  f.flush();

  assert.equal(f.diagnostics().active, true);
  assert.equal(f.hasListener('scroll'), true);
  assert.equal(f.computed(f.body).paddingTop, '32px');
  assert.equal(f.computed(header).top, '40px');
});

test('late cover stylesheet can replace fallback offsets with native env padding', () => {
  const f = fixture({ viewportContent: 'viewport-fit=cover' });
  f.body.style.setProperty('padding-top', '4px');
  const header = f.element('fixed', '8px', 'header');
  header.rect = { top: 0, left: 0, width: 800, height: 56, right: 800, bottom: 56 };
  const main = f.element('static', 'auto', 'main');
  main.textContent = 'Visible content';
  main.rect = { top: 4, left: 0, width: 800, height: 400, right: 800, bottom: 404 };
  f.start();
  assert.equal(f.computed(f.body).paddingTop, '32px');
  assert.equal(f.computed(header).top, '40px');

  f.body.style.setProperty('padding-top', 'env(safe-area-inset-top)');
  header.style.setProperty('top', 'env(safe-area-inset-top)');
  header.rect.top = 32;
  header.rect.bottom = 88;
  main.rect.top = 32;
  main.rect.bottom = 432;
  f.event('load', 'document', f.element('static', 'auto', 'link'));
  f.flush();
  assert.equal(f.computed(f.body).paddingTop, '32px');
  assert.equal(f.computed(header).top, '32px');
  f.configure({ revision: 2 });
  assert.equal(f.computed(header).top, '32px');
});

test('policy revisions retain safe-area styles during foreground tab switches', () => {
  const f = fixture();
  f.body.style.setProperty('padding-top', '4px');
  const fixed = f.element('fixed', '8px');
  f.start();
  const layers = f.sheets.filter(sheet => sheet.isConnected);
  const writes = f.writes();
  const ruleWrites = f.ruleWrites();

  for (let revision = 2; revision <= 12; revision++) {
    f.configure({ revision, scrollMetricsEnabled: revision % 2 === 0 });
    assert.deepEqual(f.sheets.filter(sheet => sheet.isConnected), layers);
    assert.equal(f.writes(), writes, 'Unchanged layout must retain owned inline styles');
    assert.equal(f.ruleWrites(), ruleWrites, 'Unchanged layout must retain owned CSS rules');
    assert.equal(f.computed(f.body).paddingTop, '32px');
    assert.equal(f.computed(fixed).top, '40px');
  }
});

test('revision-only updates replay native header fallback without rebuilding its layout', () => {
  const f = fixture({ themeColor: '#cc0000', inspectVisibleContent: true });
  const header = f.element('sticky', '0px', 'header');
  header.rect = { top: 0, left: 0, width: 800, height: 56, right: 800, bottom: 56 };
  unsafeHeaderControl(f, header);
  f.start();
  assert.deepEqual(f.fallbacks, [[1, 1, '#cc0000', true]]);
  const reads = { ...f.reads };
  const writes = f.writes();

  f.configure({ revision: 2 });

  assert.deepEqual(f.fallbacks, [[1, 1, '#cc0000', true], [1, 2, '#cc0000', true]]);
  assert.deepEqual(f.reads, reads, 'New delivery revision must not rediscover the header');
  assert.equal(f.writes(), writes);
});

test('native header fallback refreshes its palette after CSS geometry is disabled', () => {
  const f = fixture({ themeColor: '#ffffff', inspectVisibleContent: true });
  const header = f.element('sticky', '0px', 'header');
  header.rect = { top: 0, left: 0, width: 800, height: 56, right: 800, bottom: 56 };
  header.computed.backgroundColor = 'rgb(255, 255, 255)';
  unsafeHeaderControl(f, header);
  f.start();
  assert.deepEqual(f.fallbacks, [[1, 1, '#ffffff', true]]);
  f.configure({ cssSafeAreaTopInsetPx: 0, nativeTopHeaderAppearanceEnabled: true, revision: 2 });
  f.flush();
  f.theme.setAttribute('content', '#182028');
  f.mutate(f.theme, 'content');
  f.flush();
  assert.deepEqual(f.backdrops.at(-1), [1, 2, '#182028']);
  assert.equal(f.diagnostics().active, false);
  f.theme.setAttribute('content', 'transparent');
  header.computed.backgroundColor = 'rgb(255, 255, 255)';
  f.mutate(f.theme, 'content');
  f.mutate(header, 'class');
  f.flush();
  assert.deepEqual(f.backdrops.at(-1), [1, 2, '#ffffff']);
  const reports = f.backdrops.length;
  f.mutate(header, 'class');
  f.flush();
  assert.equal(f.backdrops.length, reports, 'Unchanged appearance must not report again');
  assert.equal(f.fallbacks.length, 1, 'Repaint must not request another geometry fallback');
});

test('remembered native margin reports its current page palette without geometry rediscovery', () => {
  const f = fixture({ themeColor: '#ffffff' });
  f.config.cssSafeAreaTopInsetPx = 0;
  f.config.nativeTopHeaderAppearanceEnabled = true;
  f.start();
  assert.deepEqual(f.backdrops, [[1, 1, '#ffffff']]);
  assert.deepEqual(f.fallbacks, []);
  assert.equal(f.diagnostics().active, false);
  const writes = f.ruleWrites();
  const rectReads = f.reads.rect;
  f.configure({ revision: 2 });
  f.flush();
  assert.deepEqual(f.backdrops.at(-1), [1, 2, '#ffffff']);
  assert.equal(f.ruleWrites(), writes);
  assert.equal(f.reads.rect, rectReads, 'Delivery revision must not rediscover geometry');
  f.theme.setAttribute('content', 'transparent');
  f.body.computed.backgroundColor = 'rgb(24, 32, 40)';
  f.mutate(f.body, 'data-theme');
  f.flush();
  assert.deepEqual(f.backdrops.at(-1), [1, 2, '#182028']);
  const reports = f.backdrops.length;
  const reads = { ...f.reads };
  const unrelated = f.element('static', 'auto');
  f.mutate(unrelated, 'class');
  f.flush();
  f.event('scroll');
  f.flush();
  assert.equal(f.backdrops.length, reports);
  assert.deepEqual(f.reads, reads, 'Unrelated mutations and scrolling do not measure styles or layout');
  assert.equal(f.timers.size, 0, 'No recurring color or layout checks');
  // Current generation gets its own fresh palette, including an explicit clear.
  f.body.computed.backgroundColor = 'transparent';
  f.configure({ navigationGeneration: 2, revision: 3 });
  f.flush();
  assert.deepEqual(f.backdrops.at(-1), [2, 3, null]);
  f.configure({ nativeTopHeaderAppearanceEnabled: false, revision: 4 });
  f.flush();
  assert.equal(f.timers.size, 0);
});

test('revision-only updates replay backdrop color and clear with current freshness', () => {
  const f = fixture({ viewportContent: 'viewport-fit=cover', themeColor: '#ff4500' });
  const header = f.element('sticky', '32px', 'header');
  header.rect = { top: 32, left: 0, width: 800, height: 56, right: 800, bottom: 88 };
  f.start();
  f.configure({ revision: 2 });
  assert.deepEqual(f.backdrops, [[1, 1, '#ff4500'], [1, 2, '#ff4500']]);

  header.remove();
  f.mutate(f.theme, 'content');
  f.flush();
  assert.deepEqual(f.backdrops.at(-1), [1, 2, null]);
  f.configure({ revision: 3 });
  assert.deepEqual(f.backdrops.at(-1), [1, 3, null], 'Replay a clear rejected by an older revision');
});

test('Reddit helper remains active for viewport cover and receives the bounded native inset', () => {
  const f = fixture({ hostname: 'www.reddit.com', viewportContent: 'viewport-fit=cover' });
  const configured = [];
  f.context.CandyRedditSafeArea = {
    owns: () => false,
    ownsSource: () => false,
    added: () => {},
    sync: () => {},
    flowProtected: () => true,
    configure: (active) => configured.push(active),
  };

  f.start();

  assert.equal(f.diagnostics().active, false, 'Generic CSS layer still respects viewport cover');
  assert.equal(configured.at(-1), true);
  assert.equal(
    f.context.document.documentElement.style.getPropertyValue('--candy-safe-area-inset-top'),
    '32px',
  );
  f.configure({ enabled: false });
  assert.equal(configured.at(-1), false);
  assert.equal(f.context.document.documentElement.style.getPropertyValue('--candy-safe-area-inset-top'), '');
});

test('viewport-cover sticky header gets a theme-color backdrop before scroll without recurring work', () => {
  const f = fixture({ viewportContent: 'width=device-width, viewport-fit=cover', themeColor: '#ff4500' });
  const header = f.element('sticky', '32px', 'header');
  header.rect = { top: 32, left: 0, width: 800, height: 56, right: 800, bottom: 88 };
  f.start();
  assert.equal(f.diagnostics().active, false);
  assert.equal(f.hasListener('scroll'), false);
  assert.equal(f.hasListener('scroll', 'document'), false);
  assert.deepEqual(f.backdrops, [[1, 1, '#ff4500']]);
  const beforeScroll = { ...f.reads };
  const matchesBeforeScroll = f.matches();
  for (let index = 0; index < 100; index++) {
    f.scrollTo(index * 12);
    f.event('scroll', index % 2 ? 'document' : 'window');
  }
  f.flush();
  assert.deepEqual(f.reads, beforeScroll, 'Stable scrolling does not inspect styles, geometry or selectors');
  assert.equal(f.matches(), matchesBeforeScroll);
  assert.equal(f.timers.size, 0);
  assert.deepEqual(f.backdrops, [[1, 1, '#ff4500']]);
  assert.deepEqual(f.fallbacks, []);
});

test('status backdrop requires an opaque theme color and a pinned header below the inset', () => {
  const noTheme = fixture({ viewportContent: 'viewport-fit=cover' });
  noTheme.element('sticky', '32px', 'header').rect =
    { top: 32, left: 0, width: 800, height: 56, right: 800, bottom: 88 };
  noTheme.start();
  const noThemeReads = { ...noTheme.reads };
  noTheme.event('scroll');
  noTheme.flush();
  assert.deepEqual(noTheme.backdrops, []);
  assert.deepEqual(noTheme.reads, noThemeReads);

  const wrongPosition = fixture({ viewportContent: 'viewport-fit=cover', themeColor: '#abcdef' });
  wrongPosition.element('static', 'auto', 'header').rect =
    { top: 32, left: 0, width: 800, height: 56, right: 800, bottom: 88 };
  wrongPosition.start();
  const wrongPositionReads = { ...wrongPosition.reads };
  wrongPosition.event('scroll');
  wrongPosition.flush();
  assert.deepEqual(wrongPosition.backdrops, []);
  assert.deepEqual(wrongPosition.reads, wrongPositionReads);
});

test('Reddit backdrop prioritizes its custom header after earlier semantic elements', () => {
  const f = fixture({
    hostname: 'www.reddit.com',
    viewportContent: 'viewport-fit=cover',
    themeColor: '#ff4500',
  });
  for (let index = 0; index < 12; index++) f.element('static', 'auto', 'header');
  const header = f.element('sticky', 'max(var(--candy-safe-area-inset-top), env(safe-area-inset-top))',
    'reddit-header-small');
  header.rect = { top: 32, left: 0, width: 800, height: 56, right: 800, bottom: 88 };
  f.start();
  f.event('scroll');
  f.flush();
  assert.deepEqual(f.backdrops, [[1, 1, '#ff4500']]);
  const beforeScroll = { ...f.reads };
  const matchesBeforeScroll = f.matches();
  for (let index = 0; index < 100; index++) {
    f.event('scroll');
    f.mutate(header, 'class');
  }
  f.flush();
  assert.deepEqual(f.reads, beforeScroll, 'Reddit scroll-state classes do not trigger backdrop discovery');
  assert.equal(f.matches(), matchesBeforeScroll);
});

test('Reddit backdrop finds a protected header in its open app shadow root', () => {
  const f = fixture({ hostname: 'www.reddit.com', viewportContent: 'viewport-fit=cover', themeColor: '#ff4500' });
  const app = f.element('static', 'auto', 'shreddit-app');
  app.shadowRoot = f.context.document.createElement('shadow-root');
  const header = f.context.document.createElement('reddit-header-small');
  header.computed = { position: 'sticky', top: '32px' };
  header.rect = { top: 32, left: 0, width: 800, height: 56, right: 800, bottom: 88 };
  app.shadowRoot.append(header);
  vm.runInContext(redditSource, f.context);
  f.start();
  f.event('scroll');
  f.flush();
  assert.deepEqual(f.backdrops, [[1, 1, '#ff4500']]);
});

test('late cover header is detected from a structural change without scrolling', () => {
  const f = fixture({ viewportContent: 'viewport-fit=cover', themeColor: '#123456' });
  f.start();
  assert.deepEqual(f.backdrops, []);
  const header = f.element('sticky', '32px', 'header');
  header.rect = { top: 32, left: 0, width: 800, height: 56, right: 800, bottom: 88 };
  f.added(header);
  f.flush();
  assert.deepEqual(f.backdrops, [[1, 1, '#123456']]);
});

test('late cover header takes priority when earlier candidates fill the scan budget', () => {
  const f = fixture({ viewportContent: 'viewport-fit=cover', themeColor: '#123456' });
  for (let index = 0; index < 40; index++) f.element('static', 'auto', 'header');
  f.start();
  assert.deepEqual(f.backdrops, []);
  const header = f.element('sticky', '32px', 'header');
  header.rect = { top: 32, left: 0, width: 800, height: 56, right: 800, bottom: 88 };
  f.added(header);
  f.added(f.element('static', 'auto', 'header'));
  f.flush();
  assert.deepEqual(f.backdrops, [[1, 1, '#123456']]);
});

test('late cover wrapper exposes its nested header without a document scan', () => {
  const f = fixture({ viewportContent: 'viewport-fit=cover', themeColor: '#123456' });
  f.start();
  const wrapper = f.element('static', 'auto', 'div');
  const header = f.element('sticky', '32px', 'header');
  header.rect = { top: 32, left: 0, width: 800, height: 56, right: 800, bottom: 88 };
  wrapper.append(header);
  const selectorReads = f.reads.selector;
  f.added(wrapper);
  f.flush();
  assert.deepEqual(f.backdrops, [[1, 1, '#123456']]);
  assert.equal(f.reads.selector, selectorReads + 2, 'Only theme metadata is read during reporting');
});

test('cover header becoming sticky before scrolling enables the backdrop', () => {
  const f = fixture({ viewportContent: 'viewport-fit=cover', themeColor: '#123456' });
  const header = f.element('static', 'auto', 'header');
  header.rect = { top: 32, left: 0, width: 800, height: 56, right: 800, bottom: 88 };
  f.start();
  assert.deepEqual(f.backdrops, []);
  Object.assign(header.computed, { position: 'sticky', top: '32px' });
  f.mutate(header, 'class');
  f.flush();
  assert.deepEqual(f.backdrops, [[1, 1, '#123456']]);
});

test('cover header becoming sticky after scrolling gets one quiet, bounded check', () => {
  const f = fixture({ viewportContent: 'viewport-fit=cover', themeColor: '#123456' });
  const header = f.element('static', 'auto', 'header');
  header.rect = { top: 32, left: 0, width: 800, height: 56, right: 800, bottom: 88 };
  f.start();
  f.event('scroll');
  f.flush();
  header.setAttribute('class', 'waiting');
  f.mutate(header, 'class');
  f.flush();
  const beforeRepeat = { ...f.reads };
  const matchesBeforeRepeat = f.matches();
  for (let index = 0; index < 100; index++) {
    f.event('scroll');
    f.mutate(header, 'class');
  }
  f.flush();
  assert.deepEqual(f.reads, beforeRepeat, 'Repeated scroll-state class has no layout probes');
  assert.equal(f.matches(), matchesBeforeRepeat);
  assert.equal(f.timers.size, 0);
  Object.assign(header.computed, { position: 'sticky', top: '32px' });
  header.setAttribute('class', 'is-sticky');
  f.mutate(header, 'class');
  f.flush();
  assert.deepEqual(f.backdrops, [[1, 1, '#123456']]);
});

test('late sticky state remains detectable after more than eight class changes', () => {
  const f = fixture({ viewportContent: 'viewport-fit=cover', themeColor: '#123456' });
  const header = f.element('static', 'auto', 'header');
  header.rect = { top: 32, left: 0, width: 800, height: 56, right: 800, bottom: 88 };
  f.start();
  f.event('scroll');
  for (let index = 0; index < 9; index++) {
    header.setAttribute('class', `state-${index}`);
    if (index === 8) Object.assign(header.computed, { position: 'sticky', top: '32px' });
    f.mutate(header, 'class');
    f.flush();
  }
  assert.deepEqual(f.backdrops, [[1, 1, '#123456']]);
});

test('backdrop clears when a connected cover header stops being sticky', () => {
  const f = fixture({ viewportContent: 'viewport-fit=cover', themeColor: '#123456' });
  const header = f.element('sticky', '32px', 'header');
  header.rect = { top: 32, left: 0, width: 800, height: 56, right: 800, bottom: 88 };
  f.start();
  Object.assign(header.computed, { position: 'static', top: 'auto' });
  header.classes = ['static'];
  header.setAttribute('class', 'unpinned');
  f.mutate(header, 'class');
  f.flush();
  assert.deepEqual(f.backdrops, [[1, 1, '#123456'], [1, 1, null]]);
});

test('cover page rechecks author padding after a body class change following scroll', () => {
  const f = fixture({ viewportContent: 'viewport-fit=cover' });
  f.body.style.setProperty('padding-top', 'env(safe-area-inset-top)');
  const main = f.element('static', 'auto', 'main');
  main.content = 'Protected content';
  main.rect = { top: 32, left: 0, width: 800, height: 400, right: 800, bottom: 432 };
  f.start();
  assert.equal(f.diagnostics().active, false);
  f.event('scroll');
  f.body.style.setProperty('padding-top', '0px');
  main.rect.top = 0;
  f.body.setAttribute('class', 'no-safe-padding');
  f.mutate(f.body, 'class');
  f.flush();
  assert.equal(f.diagnostics().active, true);
  assert.equal(f.computed(f.body).paddingTop, '32px');
});

test('confirmed cover header skips lazy-load discovery and clears after removal', () => {
  const f = fixture({ viewportContent: 'viewport-fit=cover', themeColor: '#123456' });
  const header = f.element('sticky', '32px', 'header');
  header.rect = { top: 32, left: 0, width: 800, height: 56, right: 800, bottom: 88 };
  f.start();
  const beforeLazyLoad = { ...f.reads };
  const matchesBeforeLazyLoad = f.matches();
  for (let index = 0; index < 100; index++) f.added(f.element('static', 'auto', 'article'));
  f.flush();
  assert.deepEqual(
    { style: f.reads.style, rect: f.reads.rect, selector: f.reads.selector },
    { style: beforeLazyLoad.style, rect: beforeLazyLoad.rect, selector: beforeLazyLoad.selector },
  );
  assert.ok(f.matches() - matchesBeforeLazyLoad <= 200,
    'Each new article receives at most two direct metadata/layout selector checks');
  assert.equal(f.timers.size, 0);
  header.remove();
  f.mutate(f.body, 'class');
  f.flush();
  assert.deepEqual(f.backdrops, [[1, 1, '#123456'], [1, 1, null]]);
});

test('late Reddit shadow header is detected by its helper without scrolling', () => {
  const f = fixture({ hostname: 'www.reddit.com', viewportContent: 'viewport-fit=cover', themeColor: '#ff4500' });
  const app = f.element('static', 'auto', 'shreddit-app');
  app.shadowRoot = f.context.document.createElement('shadow-root');
  vm.runInContext(redditSource, f.context);
  f.start();
  assert.deepEqual(f.backdrops, []);
  const header = f.context.document.createElement('reddit-header-small');
  header.computed = { position: 'sticky', top: '32px' };
  header.rect = { top: 32, left: 0, width: 800, height: 56, right: 800, bottom: 88 };
  app.shadowRoot.append(header);
  f.context.CandyRedditSafeArea.sync();
  f.flush();
  assert.deepEqual(f.backdrops, [[1, 1, '#ff4500']]);
});

test('Reddit shadow router rechecks same header after route signal and content move', () => {
  const f = fixture({ hostname: 'www.reddit.com', viewportContent: 'viewport-fit=cover', themeColor: '#ff4500' });
  const app = f.element('static', 'auto', 'shreddit-app');
  app.shadowRoot = f.context.document.createElement('shadow-root');
  const header = f.context.document.createElement('reddit-header-small');
  header.computed = { position: 'static', top: '32px' };
  header.rect = { top: 32, left: 0, width: 800, height: 56, right: 800, bottom: 88 };
  app.shadowRoot.append(header);
  vm.runInContext(redditSource, f.context);
  f.start();
  assert.deepEqual(f.backdrops, []);

  f.configure({ navigationGeneration: 2 });
  assert.deepEqual(f.backdrops, []);
  header.computed.position = 'sticky';
  const routerContent = f.context.document.createElement('div');
  f.shadowChildAdded(app.shadowRoot, routerContent);
  f.flush();
  assert.deepEqual(f.backdrops.at(-1), [2, 1, '#ff4500']);
});

test('backdrop recognizes a sticky wrapper around a semantic header', () => {
  const f = fixture({ viewportContent: 'viewport-fit=cover', themeColor: '#123456' });
  const wrapper = f.element('sticky', '32px', 'div');
  wrapper.rect = { top: 32, left: 0, width: 800, height: 56, right: 800, bottom: 88 };
  const header = f.element('static', 'auto', 'header');
  wrapper.append(header);
  f.start();
  f.event('scroll');
  f.flush();
  assert.deepEqual(f.backdrops, [[1, 1, '#123456']]);
});

test('backdrop updates and clears when the page changes theme-color', () => {
  const f = fixture({ viewportContent: 'viewport-fit=cover', themeColor: '#123456' });
  const header = f.element('sticky', '32px', 'header');
  header.rect = { top: 32, left: 0, width: 800, height: 56, right: 800, bottom: 88 };
  f.start();
  f.event('scroll');
  f.flush();
  f.theme.setAttribute('content', '#abcdef');
  f.mutate(f.theme, 'content');
  f.flush();
  f.theme.setAttribute('content', 'transparent');
  f.mutate(f.theme, 'content');
  f.flush();
  assert.deepEqual(f.backdrops, [[1, 1, '#123456'], [1, 1, '#abcdef'], [1, 1, null]]);
});

test('disabling safe-area policy clears the reported status-bar backdrop', () => {
  const f = fixture({ viewportContent: 'viewport-fit=cover', themeColor: '#123456' });
  const header = f.element('sticky', '32px', 'header');
  header.rect = { top: 32, left: 0, width: 800, height: 56, right: 800, bottom: 88 };
  f.start();
  f.event('scroll');
  f.flush();
  f.configure({ enabled: false, revision: 2 });
  assert.deepEqual(f.backdrops, [[1, 1, '#123456'], [1, 2, null]]);
});

test('animated YouTube-shaped custom headers receive CSS top protection', () => {
  const f = fixture({ themeColor: '#123abc' });
  const header = f.element('fixed', '0px', 'ytm-mobile-topbar-renderer');
  header.rect = { top: 0, left: 0, width: 800, height: 56, right: 800, bottom: 56 };
  header.computed.transitionProperty = 'top';
  header.computed.transitionDuration = '0.2s';
  f.start();
  assert.equal(f.computed(header).top, '32px');
  assert.deepEqual(f.fallbacks, []);

  const late = fixture();
  const lateHeader = late.element('fixed', '0px', 'ytm-mobile-topbar-renderer');
  lateHeader.rect = header.rect;
  lateHeader.classes = ['sticky-player'];
  late.start();
  lateHeader.computed.transitionProperty = 'all';
  lateHeader.computed.transitionDuration = '0.2s';
  lateHeader.classes = ['sticky-player', 'in'];
  late.mutate(lateHeader, 'class');
  late.flush();
  assert.equal(late.computed(lateHeader).top, '32px');
  assert.deepEqual(late.fallbacks, [], 'A hydrated topbar retains CSS protection');
});

function viewportAppFixture({ height = 800, parentOverflow = 'hidden' } = {}) {
  const f = fixture({ themeColor: '#123456' });
  const root = f.element('static', 'auto');
  root.computed.overflowY = parentOverflow;
  const app = root.append(f.element('relative', 'auto'));
  app.computed.overflowY = 'hidden';
  for (const [element, appHeight] of [[root, false], [app, true]]) {
    Object.defineProperty(element, 'rect', { get() {
      const top = Number.parseFloat(f.computed(f.body).paddingTop);
      const boxHeight = appHeight && height !== null ? height : 800 - top;
      return { top, left: 0, width: 800, height: boxHeight, right: 800, bottom: top + boxHeight };
    } });
  }
  return { f, app };
}

test('body inset clipping a full viewport-height app requests native top protection', () => {
  const { f, app } = viewportAppFixture();
  assert.equal(app.getBoundingClientRect().bottom, 800);
  f.start();

  assert.equal(app.getBoundingClientRect().bottom, 832, 'Body padding pushes the app footer below its clipped parent');
  assert.deepEqual(f.fallbacks, [[1, 1, '#123456', true]]);
});

test('a fitting percentage-height app retains CSS body protection', () => {
  const { f, app } = viewportAppFixture({ height: null });
  f.start();

  assert.equal(app.getBoundingClientRect().bottom, 800);
  assert.deepEqual(f.fallbacks, []);
  assert.equal(f.computed(f.body).paddingTop, '32px');
});

test('ordinary long page flow does not request native viewport protection', () => {
  const { f, app } = viewportAppFixture({ height: 1600, parentOverflow: 'visible' });
  app.computed.overflowY = 'visible';
  f.start();

  assert.deepEqual(f.fallbacks, []);
  assert.equal(f.computed(f.body).paddingTop, '32px');
});

test('viewport-height content without a clipping parent retains CSS body protection', () => {
  const { f } = viewportAppFixture({ parentOverflow: 'visible' });
  f.start();

  assert.deepEqual(f.fallbacks, []);
});

test('fixed semantic headers with a top transition retain CSS protection', () => {
  const animated = fixture({ themeColor: '#123abc' });
  const header = animated.element('fixed', '0px', 'header');
  header.rect = { top: 0, left: 0, width: 800, height: 56, right: 800, bottom: 56 };
  header.computed.transitionProperty = 'opacity, top';
  header.computed.transitionDuration = '0.1s, 0.3s';
  animated.start();
  assert.equal(animated.computed(header).top, '32px');
  assert.deepEqual(animated.fallbacks, []);

  const late = fixture();
  const lateHeader = late.element('fixed', '0px', 'header');
  lateHeader.rect = header.rect;
  late.start();
  lateHeader.computed.transitionProperty = 'top';
  lateHeader.computed.transitionDuration = '0.3s';
  lateHeader.computed.backgroundColor = 'rgb(18, 52, 86)';
  lateHeader.classes = ['animated'];
  late.mutate(lateHeader, 'class');
  late.flush();
  assert.equal(late.computed(lateHeader).top, '32px');
  assert.deepEqual(late.fallbacks, [], 'A later stylesheet update retains CSS protection');

  for (const [property, duration] of [['opacity', '0.3s'], ['top', '0s']]) {
    const control = fixture();
    const staticHeader = control.element('fixed', '0px', 'header');
    staticHeader.rect = header.rect;
    staticHeader.computed.transitionProperty = property;
    staticHeader.computed.transitionDuration = duration;
    control.start();
    assert.deepEqual(control.fallbacks, [], `${property} ${duration} should retain CSS protection`);
  }
});

test('sticky and fixed headers retain CSS protection while scrolling', () => {
  const sticky = fixture({ themeColor: '#123AbC' });
  const stickyHeader = sticky.element('sticky', '0px', 'header');
  stickyHeader.rect = { top: 0, left: 0, width: 800, height: 56, right: 800, bottom: 56 };
  sticky.start();
  assert.equal(sticky.computed(stickyHeader).top, '32px');
  assert.deepEqual(sticky.fallbacks, []);

  const fixed = fixture({ themeColor: '#234AbC' });
  const fixedHeader = fixed.element('fixed', '0px', 'header');
  fixedHeader.rect = { top: 0, left: 0, width: 800, height: 56, right: 800, bottom: 56 };
  fixed.start();
  assert.deepEqual(fixed.fallbacks, [], 'Initial fixed positioning retains edge-to-edge');
  fixed.scrollTo(80);
  fixed.event('scroll');
  fixed.flush();
  assert.equal(fixed.computed(fixedHeader).top, '32px');
  assert.deepEqual(fixed.fallbacks, []);

  const scrollingAway = fixture({ themeColor: '#345AbC' });
  const transientHeader = scrollingAway.element('fixed', '0px', 'header');
  transientHeader.rect = { top: 0, left: 0, width: 800, height: 56, right: 800, bottom: 56 };
  scrollingAway.start();
  scrollingAway.scrollTo(80);
  transientHeader.rect = { top: -56, left: 0, width: 800, height: 56, right: 800, bottom: 0 };
  scrollingAway.event('scroll');
  scrollingAway.flush();
  assert.deepEqual(scrollingAway.fallbacks, [], 'A fixed declaration that scrolls away stays edge-to-edge');

  const restored = fixture({ themeColor: '#456AbC' });
  restored.scrollTo(500);
  const restoredHeader = restored.element('fixed', '0px', 'header');
  restoredHeader.rect = { top: 0, left: 0, width: 800, height: 56, right: 800, bottom: 56 };
  restored.start();
  assert.deepEqual(restored.fallbacks, [], 'Restored scroll position is only a new baseline');
  restored.event('scroll');
  restored.flush();
  assert.deepEqual(restored.fallbacks, []);
  restored.scrollTo(580);
  restored.event('scroll');
  restored.flush();
  assert.equal(restored.computed(restoredHeader).top, '32px');
  assert.deepEqual(restored.fallbacks, []);
});

test('an early scroll still checks a semantic sticky header', () => {
  const f = fixture({ themeColor: '#123abc' });
  const header = f.element('sticky', '0px', 'header');
  header.rect = { top: 32, left: 0, width: 800, height: 56, right: 800, bottom: 88 };
  f.start(false);
  const selectorReads = f.reads.selector;
  f.scrollTo(80);
  f.event('scroll');
  f.scrollTo(120);
  f.event('scroll');
  assert.equal(f.reads.selector, selectorReads, 'Scroll itself does not query the DOM');
  f.flush();

  assert.equal(f.reads.selector, selectorReads + 1, 'Queued semantic check runs once after scroll quiet');
  assert.equal(f.computed(header).top, '32px');
  assert.deepEqual(f.fallbacks, []);
});

test('cached Reddit custom headers coalesce scroll work and accept nested content movement', () => {
  const f = fixture({ hostname: 'www.reddit.com', themeColor: '#ff4500' });
  for (let index = 0; index < 12; index++) f.element('static', 'auto', 'header');
  const customHeader = f.element('fixed', '0px', 'reddit-header-large');
  customHeader.rect = { top: 0, left: 0, width: 800, height: 56, right: 800, bottom: 56 };
  const content = f.element('static', 'auto', 'main');
  content.rect = { top: 56, left: 0, width: 800, height: 1600, right: 800, bottom: 1656 };
  f.start();
  assert.deepEqual(f.fallbacks, []);

  const beforeScroll = { ...f.reads };
  for (let index = 0; index < 100; index++) f.event('scroll', index % 2 ? 'document' : 'window');
  assert.deepEqual(f.reads, beforeScroll, 'Scroll events must not read style, geometry or selectors');
  assert.equal(f.timers.size, 1, 'A scroll burst must retain one quiet worker');
  content.rect = { ...content.rect, top: -80, bottom: 1520 };
  f.flush();

  assert.equal(f.computed(customHeader).top, '32px');
  assert.deepEqual(f.fallbacks, []);
  assert.equal(f.reads.selector, beforeScroll.selector, 'Quiet verification must use cached candidates');
});

test('fixed header position changes restore CSS protection before a later scroll', () => {
  const f = fixture({ hostname: 'www.reddit.com', themeColor: '#123456' });
  const header = f.element('fixed', '0px', 'shreddit-header');
  header.rect = { top: 0, left: 0, width: 800, height: 56, right: 800, bottom: 56 };
  f.element('static', 'auto', 'main').rect =
    { top: 56, left: 0, width: 800, height: 1600, right: 800, bottom: 1656 };
  f.start();

  f.scrollTo(80);
  f.event('scroll');
  Object.assign(header.computed, { position: 'static', top: 'auto' });
  f.mutate(header, 'class');
  f.flush();
  assert.deepEqual(f.fallbacks, [], 'A stale fixed baseline must not survive a static phase');

  Object.assign(header.computed, { position: 'fixed', top: '0px' });
  header.classes = ['fixed'];
  f.mutate(header, 'class');
  f.flush();
  assert.deepEqual(f.fallbacks, [], 'Returning to fixed starts a new baseline');
  f.scrollTo(160);
  f.event('scroll');
  f.flush();
  assert.equal(f.computed(header).top, '32px');
  assert.deepEqual(f.fallbacks, []);
});

test('semantic checks cover later candidates, hydrated custom topbars and scroll transitions', () => {
  const multiple = fixture({ themeColor: '#123456' });
  multiple.element('static', 'auto', 'header');
  const second = multiple.element('sticky', '0px', 'nav');
  second.rect = { top: 0, left: 0, width: 800, height: 56, right: 800, bottom: 56 };
  multiple.start();
  assert.equal(multiple.computed(second).top, '32px');
  assert.deepEqual(multiple.fallbacks, []);

  const hydrated = fixture({ themeColor: '#234567' });
  hydrated.start();
  const topbar = hydrated.element('fixed', '0px', 'ytm-mobile-topbar-renderer');
  topbar.rect = { top: 0, left: 0, width: 800, height: 48, right: 800, bottom: 48 };
  const header = hydrated.element('static', 'auto', 'header');
  hydrated.body.children.splice(hydrated.body.children.indexOf(header), 1);
  topbar.append(header);
  hydrated.added(topbar);
  hydrated.flush();
  assert.deepEqual(hydrated.fallbacks, []);
  hydrated.scrollTo(80);
  hydrated.event('scroll');
  hydrated.flush();
  assert.equal(hydrated.computed(topbar).top, '32px');
  assert.deepEqual(hydrated.fallbacks, []);

  const scrolled = fixture({ themeColor: '#345678', inspectVisibleContent: true });
  const changing = scrolled.element('static', 'auto', 'header');
  changing.rect = { top: 0, left: 0, width: 800, height: 64, right: 800, bottom: 64 };
  scrolled.start();
  assert.deepEqual(scrolled.fallbacks, []);
  Object.assign(changing.computed, { position: 'sticky', top: '0px' });
  unsafeHeaderControl(scrolled, changing);
  scrolled.event('scroll');
  scrolled.flush();
  assert.deepEqual(scrolled.fallbacks, [[1, 1, '#345678', true]],
    'A newly sticky header falls back when content still overlaps after scrolling');

  const promoted = fixture({ themeColor: '#456789', reparseStyles: true, inspectVisibleContent: true });
  const owned = promoted.element('fixed', '0px');
  owned.classes = ['owned-topbar'];
  owned.rect = { top: 0, left: 0, width: 800, height: 48, right: 800, bottom: 48 };
  const style = promoted.context.document.createElement('style');
  style.textContent = '.owned-topbar { top: 0px !important; }';
  promoted.context.document.documentElement.append(style);
  promoted.start();
  assert.deepEqual(promoted.fallbacks, []);
  owned.role = 'navigation';
  promoted.mutate(owned, 'role');
  promoted.flush();
  assert.deepEqual(promoted.fallbacks, []);
  unsafeHeaderControl(promoted, owned);
  promoted.scrollTo(80);
  promoted.event('scroll');
  promoted.flush();
  assert.deepEqual(promoted.fallbacks, [[1, 1, '#456789', true]],
    'A promoted navigation element falls back for a control that remains unsafe');

  const filled = fixture({ themeColor: '#56789a' });
  const earlyHeader = filled.element('static', 'auto', 'header');
  earlyHeader.rect = { top: 0, left: 0, width: 800, height: 0, right: 800, bottom: 0 };
  filled.start();
  assert.deepEqual(filled.fallbacks, []);
  Object.assign(earlyHeader.computed, { position: 'sticky', top: '0px' });
  earlyHeader.rect = { top: 0, left: 0, width: 800, height: 70, right: 800, bottom: 70 };
  filled.childAdded(earlyHeader, new filled.context.Element());
  filled.flush();
  assert.equal(filled.computed(earlyHeader).top, '32px');
  assert.deepEqual(filled.fallbacks, []);
});

test('unsafe header content falls back to its opaque computed background color', () => {
  const f = fixture({ inspectVisibleContent: true });
  const header = f.element('sticky', '0px', 'nav');
  header.computed.backgroundColor = 'rgb(18, 52, 86)';
  header.rect = { top: 0, left: 0, width: 800, height: 56, right: 800, bottom: 56 };
  unsafeHeaderControl(f, header);

  f.start();

  assert.deepEqual(f.fallbacks, [[1, 1, '#123456', true]]);
});

test('narrow sticky controls keep CSS protection without native fallback', () => {
  const f = fixture();
  const control = f.element('sticky', '0px');

  f.start();

  assert.deepEqual(f.fallbacks, []);
  assert.equal(f.computed(control).top, '32px');
});

test('known Google menu and focus CSS are seeded before activation and removed when disabled', () => {
  for (const hostname of ['www.google.com', 'google.de', 'www.google.de.']) {
    const f = fixture({ hostname, reparseStyles: true });
    const navd = f.element('absolute', '0px'); navd.id = 'navd';
    f.start(false);
    const layer = f.sheets.find((node) => node.textContent.includes(':root #navd'));
    assert.ok(layer?.isConnected, 'Google menu rule must exist before delayed classification');
    assert.match(layer.textContent, /:root #navd/);
    assert.match(layer.textContent, /:root #tsf \.A7Yvie\.emcav/);
    assert.match(layer.textContent, /top: calc\(0px \+ var\(--candy-safe-area-inset-top\)\) !important/);
    assert.equal(
      f.computed(navd).top,
      'calc(0px + var(--candy-safe-area-inset-top))',
      'Absolute Google menu must receive the early host-scoped inset rule',
    );
    const before = { ...f.reads };
    f.event('scroll');
    assert.deepEqual(f.reads, before, 'Scrolling must not add style or geometry reads');
    f.configure({ enabled: false });
    assert.equal(layer.isConnected, false);
  }
  for (const hostname of ['google.com.example.org', 'notgoogle.de', 'example.org']) {
    const f = fixture({ hostname });
    f.start(false);
    assert.equal(f.sheets.some((node) => node.textContent.includes('#navd')), false);
    assert.equal(f.sheets.some((node) => node.textContent.includes('.A7Yvie.emcav')), false);
  }
});

test('Arogga cover spacer is tied to the existing header rule and exact hosts', () => {
  const spacerSelector = '~ div#content:empty';
  for (const hostname of ['arogga.com', 'www.arogga.com.', 'shop.arogga.com', 'arogga.com.example.org']) {
    const f = fixture({ hostname, viewportContent: 'viewport-fit=cover', reparseStyles: true });
    const header = f.element('fixed', '0px', 'header');
    header.classes = ['fixed', 'top-0', 'w-full'];
    header.rect = { top: 0, left: 0, width: 800, height: 140, right: 800, bottom: 140 };
    const spacer = f.element('static', 'auto');
    spacer.id = 'content';
    f.start();
    assert.equal(f.computed(header).top, '32px');
    const layer = f.sheets.find((sheet) => sheet.textContent.includes(spacerSelector));
    if (hostname !== 'arogga.com' && hostname !== 'www.arogga.com.') {
      assert.equal(layer, undefined);
      continue;
    }
    const [marker] = header.attributes.keys();
    assert.ok(marker?.startsWith('data-candy-safe-area-'));
    assert.ok(layer.textContent.includes(`header.fixed.top-0.w-full[${marker}] ${spacerSelector}`));
    assert.match(layer.textContent, /min-height: var\(--candy-safe-area-inset-top\) !important/);
    assert.equal(spacer.style.getPropertyValue('min-height'), '');
    f.configure({ enabled: false });
    assert.equal(layer.isConnected, false);
    assert.equal(header.hasAttribute(marker), false);
  }
  const nonCover = fixture({ hostname: 'arogga.com', viewportContent: 'width=device-width' });
  nonCover.element('fixed', '0px', 'header');
  nonCover.start();
  assert.equal(nonCover.sheets.some((sheet) => sheet.textContent.includes(spacerSelector)), false);
});

test('Amazon India toolbar keeps its translated offscreen state without recurring discovery', () => {
  for (const hostname of ['amazon.in', 'www.amazon.in', 'www.amazon.in.']) {
    const f = fixture({ hostname, reparseStyles: true });
    const toolbar = f.element('sticky', '0px');
    toolbar.classes = ['s-mobile-toolbar-sticky'];
    toolbar.computed.transform = 'matrix(1, 0, 0, 1, 0, -96)';
    f.start(false);
    const layer = f.sheets.find((node) => node.textContent.includes('.s-mobile-toolbar-sticky'));
    assert.ok(layer?.isConnected, 'Toolbar states must be protected before delayed classification');
    const visibleTop = 'calc(0px + var(--candy-safe-area-inset-top))';
    assert.equal(f.computed(toolbar).top, visibleTop);
    toolbar.classes.push('s-mobile-toolbar-offscreen');
    assert.equal(f.computed(toolbar).top, '0px', 'A fully translated toolbar must not reveal one inset of content');
    assert.equal(f.computed(toolbar).transform, 'matrix(1, 0, 0, 1, 0, -96)', 'Keep the author hide transition');
    toolbar.classes.pop();
    assert.equal(f.computed(toolbar).top, visibleTop, 'Revealed toolbar regains its inset before any worker');
    f.flush();
    const before = { queries: f.reads.selector, rules: f.ruleWrites(), writes: f.writes() };
    for (let repeat = 0; repeat < 100; repeat++) {
      toolbar.classes.push('s-mobile-toolbar-offscreen');
      f.mutate(toolbar, 'class'); f.event('scroll');
      assert.equal(f.computed(toolbar).top, '0px');
      toolbar.classes.pop();
      f.mutate(toolbar, 'class'); f.event('scroll');
      assert.equal(f.computed(toolbar).top, visibleTop);
    }
    f.flush();
    assert.deepEqual({ queries: f.reads.selector, rules: f.ruleWrites(), writes: f.writes() }, before);
    assert.equal(toolbar.style.getPropertyValue('top'), '', 'State protection stays in persistent CSS');
    assert.deepEqual(f.fallbacks, []);
    f.configure({ enabled: false });
    assert.equal(layer.isConnected, false);
    assert.equal(f.computed(toolbar).top, '0px');
    assert.equal(toolbar.attributes.size, 0, 'Disabling restores all owned toolbar markers');
  }
});

test('Amazon India toolbar selectors remain restricted to the actual host', () => {
  for (const hostname of ['amazon.in.example.org', 'notamazon.in', 'amazon.com', 'example.org']) {
    const f = fixture({ hostname, reparseStyles: true });
    const toolbar = f.element('sticky', '0px');
    toolbar.classes = ['s-mobile-toolbar-sticky', 's-mobile-toolbar-offscreen'];
    f.start(false);
    assert.equal(f.sheets.some((node) => node.textContent.includes('.s-mobile-toolbar-sticky')), false);
    assert.equal(f.computed(toolbar).top, '0px');
  }
});

test('Amazon India visible and hidden toolbar rules preserve negative author tops', () => {
  const f = fixture({ hostname: 'www.amazon.in', reparseStyles: true });
  const toolbar = f.element('sticky', '-96px');
  toolbar.classes = ['s-mobile-toolbar-sticky'];
  f.start();
  assert.equal(f.computed(toolbar).top, '-96px');
  toolbar.classes.push('s-mobile-toolbar-offscreen');
  f.mutate(toolbar, 'class'); f.flush();
  assert.equal(f.computed(toolbar).top, '-96px', 'Offscreen top reset must also exclude authored negative anchors');
  toolbar.classes.pop();
  f.mutate(toolbar, 'class'); f.flush();
  assert.equal(f.computed(toolbar).top, '-96px');
  toolbar.computed.top = '0px';
  toolbar.style.setProperty('top', '0px'); f.flush();
  assert.equal(f.computed(toolbar).top, 'calc(0px + var(--candy-safe-area-inset-top))');
  toolbar.classes.push('s-mobile-toolbar-offscreen');
  assert.equal(f.computed(toolbar).top, '0px');
  f.configure({ enabled: false });
  assert.equal(toolbar.style.getPropertyValue('top'), '0px');
  assert.equal(toolbar.style.getPropertyPriority('top'), '');
  assert.equal(toolbar.attributes.size, 0);
});

test('Reddit app ownership replaces body inset without losing author padding', () => {
  const f = fixture();
  f.body.computed.paddingTop = '4px';
  let flow = false; let changed;
  f.context.CandyRedditSafeArea = {
    owns: () => false, ownsSource: () => false, added: () => {}, sync: () => {},
    flowProtected: () => flow,
    configure: (active, callback) => { changed = callback; flow = active; callback(); },
  };
  f.start();
  assert.equal(f.computed(f.body).paddingTop, '4px', 'Do not add both body and Reddit container insets');
  flow = false; changed(); f.flush();
  assert.equal(f.computed(f.body).paddingTop, '32px', 'Restore general body inset when Reddit flow disappears');
  flow = true; changed(); f.flush();
  assert.equal(f.computed(f.body).paddingTop, '4px', 'Never measure retained Candy padding as author padding');
  const before = { ...f.reads };
  f.event('scroll');
  assert.deepEqual(f.reads, before);
});

test('fullscreen video roots and their controls never acquire header top offsets', () => {
  const f = fixture();
  const player = f.element('fixed', '0px');
  const control = player.append(f.element('fixed', '8px'));
  const pageControl = f.element('fixed', '8px');
  f.context.document.fullscreenElement = player;
  f.start();
  assert.equal(f.computed(player).top, '0px');
  assert.equal(f.computed(control).top, '8px');
  assert.equal(f.computed(pageControl).top, '40px', 'Unrelated fixed content stays protected');
  player.computed.position = 'relative';
  f.context.document.fullscreenElement = null;
  f.event('fullscreenchange'); f.flush();
  assert.equal(f.computed(player).top, '0px', 'Inline player cannot retain a fullscreen header rule');
});

test('fullscreen releases only owned top rules and preserves newer author inline top', () => {
  const f = fixture();
  const player = f.element('fixed', '0px');
  f.start();
  assert.equal(f.computed(player).top, '32px');
  player.style.setProperty('top', '7px');
  f.context.document.fullscreenElement = player;
  f.event('fullscreenchange'); f.flush();
  assert.equal(f.computed(player).top, '7px');
  assert.equal(player.style.getPropertyValue('top'), '7px');
  player.computed.position = 'relative';
  f.context.document.fullscreenElement = null;
  f.event('fullscreenchange'); f.flush();
  assert.equal(f.computed(player).top, '7px');
});

test('still-fixed surfaces regain one original inset after repeated fullscreen transitions', () => {
  const f = fixture();
  const player = f.element('fixed', '8px');
  f.start();
  for (let transition = 0; transition < 4; transition++) {
    assert.equal(f.computed(player).top, '40px');
    f.context.document.fullscreenElement = player;
    f.event('fullscreenchange'); f.flush();
    assert.equal(f.computed(player).top, '8px');
    f.context.document.fullscreenElement = null;
    f.event('fullscreenchange'); f.flush();
  }
  assert.equal(f.computed(player).top, '40px');
});

test('repeated sticky state feedback hands safe area to native without a host exception', () => {
  const f = fixture({ themeColor: '#123456' });
  const header = f.element('sticky', '-600px', 'div');
  header.setAttribute('class', 'sticky-header-wrapper');
  header.id = 'discussion-header';
  header.rect = { top: 0, left: 0, width: 800, height: 56, right: 800, bottom: 56 };
  f.start();
  f.scrollTo(320);

  const cycle = () => {
    header.computed.top = '0px';
    header.setAttribute('class', 'sticky-header-wrapper pinned');
    f.mutate(header, 'class');
    f.flush();
    assert.equal(f.computed(header).top, '32px');
    // Simulate the author's observer unpinning the header after our offset moved its sentinel.
    header.computed.top = '-600px';
    header.setAttribute('class', 'sticky-header-wrapper');
    f.mutate(header, 'class');
    f.flush();
    assert.equal(f.computed(header).top, '-600px');
  };

  cycle();
  for (const scrollY of [350, 380, 410]) {
    f.scrollTo(scrollY);
    cycle();
  }
  assert.deepEqual(f.fallbacks, [], 'Scrolling across different positions is not feedback');
  f.advance(1500);
  cycle();
  assert.deepEqual(f.fallbacks, [], 'Isolated sticky transitions retain CSS protection');
  cycle();
  assert.deepEqual(f.fallbacks, []);
  cycle();
  assert.deepEqual(f.fallbacks, [[1, 1, '#123456', true]]);
});

test('persistent body and finite fixed/sticky rules do not accumulate on authorized rechecks', () => {
  const f = fixture(); f.body.style.setProperty('padding-top', '4px');
  f.config.addInsetToNegativeTop = true;
  const nodes = [];
  for (const position of ['fixed', 'sticky']) {
    for (const top of ['0px', '8px', '-8px', '-1px', '32px', '80px', 'auto', '10%', 'calc(8px + 2px)', '8px-junk']) {
      const element = f.element(position, top); element.style.setProperty('padding-top', '7px');
      nodes.push({ element, top });
    }
  }
  const relative = f.element('relative', '80px');
  f.start();
  assert.equal(f.computed(f.body).paddingTop, '32px');
  assert.equal(f.body.style.getPropertyValue('padding-top'), '4px', 'Body author inline is untouched');
  for (const { element, top } of nodes) {
    const expected = /^[+-]?[\d.]+px$/.test(top) ? `${Number.parseFloat(top) + 32}px` : top;
    assert.equal(f.computed(element).top, expected, top);
    assert.equal(element.style.getPropertyValue('top'), '', 'No inline top writes');
    assert.equal(f.computed(element).paddingTop, '7px');
  }
  assert.equal(f.computed(relative).top, '80px');
  const sticky = nodes[10].element;
  const before = { reads: f.reads.style, writes: f.writes(), rules: f.ruleWrites() };
  for (let repeat = 0; repeat < 100; repeat++) {
    f.event('click'); f.mutate(sticky, 'class'); f.mutate(sticky, 'style'); f.flush();
  }
  assert.deepEqual({ reads: f.reads.style, writes: f.writes(), rules: f.ruleWrites() }, before);
  for (let repeat = 0; repeat < 100; repeat++) { f.event('resize'); f.flush(); }
  assert.equal(f.computed(sticky).top, '32px');
  const larger = fixture(); larger.body.style.setProperty('padding-top', '40px'); larger.start();
  larger.body.style.setProperty('padding-top', '0px'); larger.flush();
  assert.equal(larger.computed(larger.body).paddingTop, '40px', 'Larger captured body padding persists');
  const fractional = fixture({ density: 3, nativeTop: 137, normalizePixels: true });
  const equal = fractional.element('fixed', '45.6667px');
  const above = fractional.element('sticky', '45.6678px'); fractional.start();
  assert.equal(fractional.computed(equal).top, '91.3334px');
  assert.equal(fractional.computed(above).top, '91.3345px');
  assert.equal(f.reads.rect, 0);
});

test('negative fixed and sticky tops stay authored by default and opt in without accumulating', () => {
  const f = fixture();
  const fixed = f.element('fixed', '-64px');
  const sticky = f.element('sticky', '-0.01px');
  const zero = f.element('fixed', '0px');
  f.sheet([{ selector: '#negative', declarations: { position: 'fixed', top: '-80px' } }]);
  const selector = f.element('static', 'auto'); selector.id = 'negative';
  f.start();
  assert.equal(f.computed(fixed).top, '-64px');
  assert.equal(f.computed(sticky).top, '-0.01px');
  assert.equal(f.computed(selector).top, '-80px');
  assert.equal(f.computed(zero).top, '32px');
  for (let repeat = 0; repeat < 3; repeat++) {
    f.configure({ addInsetToNegativeTop: true });
    assert.equal(f.computed(fixed).top, '-32px');
    assert.equal(f.computed(sticky).top, '31.99px');
    assert.equal(f.computed(selector).top, '-48px');
    f.configure({ addInsetToNegativeTop: false });
    assert.equal(f.computed(fixed).top, '-64px');
    assert.equal(f.computed(sticky).top, '-0.01px');
    assert.equal(f.computed(selector).top, '-80px');
  }
  f.configure({ addInsetToNegativeTop: 'true' });
  assert.equal(f.computed(fixed).top, '-64px', 'Only the explicit boolean opts in');
  f.configure({ enabled: false });
  assert.equal(fixed.attributes.size, 0, 'Owned negative markers are removed on disable');
});

test('passive inline negative tops escape retained element and selector rules before paint', () => {
  const f = fixture();
  const fixed = f.element('fixed', '0px');
  f.sheet([{ selector: '#selected', declarations: { position: 'sticky', top: '0px' } }]);
  const selected = f.element('static', 'auto'); selected.id = 'selected';
  f.start();
  assert.equal(f.computed(fixed).top, '32px');
  assert.equal(f.computed(selected).top, '32px');
  f.event('scroll');
  fixed.style.setProperty('top', '-64px');
  selected.style.setProperty('top', '-80px');
  f.flush();
  assert.equal(f.computed(fixed).top, '-64px');
  assert.equal(f.computed(selected).top, '-80px');
  assert.equal(fixed.style.getPropertyPriority('top'), '');
  const before = { reads: { ...f.reads }, rules: f.ruleWrites() };
  for (let repeat = 0; repeat < 100; repeat++) {
    f.mutate(selected, 'style'); f.event('scroll');
  }
  f.flush();
  assert.deepEqual({ reads: { ...f.reads }, rules: f.ruleWrites() }, before);
  fixed.style.setProperty('top', '0px'); selected.style.removeProperty('top'); f.flush();
  assert.equal(f.computed(fixed).top, '32px');
  assert.equal(f.computed(selected).top, '32px');
  f.configure({ enabled: false });
  assert.equal(fixed.attributes.size, 0);
  assert.equal(selected.attributes.size, 0);
});

test('split negative class and ancestor states escape positive selectors outside interaction gate', () => {
  const f = fixture();
  f.sheet([{ selector: '#selected', declarations: { position: 'fixed', top: '0px' } },
    { selector: '#selected.hidden', declarations: { top: '-64px' } },
    { selector: '.hidden', declarations: { top: '-80px' } }]);
  const selected = f.element('static', 'auto'); selected.id = 'selected';
  f.start();
  assert.equal(f.computed(selected).top, '32px');
  f.event('scroll'); selected.classes = ['hidden']; f.mutate(selected, 'class'); f.flush();
  assert.equal(f.computed(selected).top, '-64px', 'The ID selector wins over the later class selector');
  selected.classes = []; f.mutate(selected, 'class'); f.flush();
  assert.equal(f.computed(selected).top, '32px');
  selected.computed.top = '-64px';
  // Simulate an author ancestor rule changing the resolved top of a cached target.
  const sheet = f.context.document.styleSheets[0];
  sheet.cssRules[0].style.setProperty('top', '-64px');
  f.body.classes = ['hide-header']; f.mutate(f.body, 'class'); f.flush();
  assert.equal(f.computed(selected).top, '-64px');
});

test('negative selector declarations supersede captured positive tops and late nodes stay hidden', () => {
  const f = fixture();
  f.sheet([{ selector: '#same', declarations: { position: 'fixed', top: '0px' } }]);
  f.sheet([{ selector: '#same', declarations: { position: 'fixed', top: '-64px' } }]);
  f.sheet([{ selector: '#late', declarations: { position: 'fixed', top: '0px' } },
    { selector: '#late.hidden', declarations: { top: '-80px' } }]);
  f.start();
  const same = f.element('static', 'auto'); same.id = 'same'; f.added(same);
  const late = f.element('static', 'auto'); late.id = 'late'; late.classes = ['hidden']; f.added(late);
  f.flush();
  assert.equal(f.computed(same).top, '-64px');
  assert.equal(f.computed(late).top, '-80px');
  f.configure({ addInsetToNegativeTop: true });
  assert.equal(f.computed(same).top, '-32px');
});

test('removing a positive inline top can expose a negative author stylesheet top', () => {
  const f = fixture();
  f.sheet([{ selector: '#hidden', declarations: { top: '-64px' } }]);
  const hidden = f.element('fixed', '0px'); hidden.id = 'hidden'; hidden.style.setProperty('top', '0px');
  f.start();
  assert.equal(f.computed(hidden).top, '32px');
  hidden.style.removeProperty('top'); f.flush();
  assert.equal(f.computed(hidden).top, '-64px');
});

test('negative selector exclusions retain comma-list specificity and precede pseudo-elements', () => {
  const injected = [];
  for (const selector of ['#one, .two', '#pseudo::before']) {
    const f = fixture();
    f.sheet([{ selector, declarations: { position: 'fixed', top: '0px' } }]);
    f.start();
    injected.push(...f.sheets.filter((element) => element.isConnected && element.parentElement?.localName === 'html')
      .flatMap((element) => element.sheet.cssRules).map((rule) => rule.selectorText));
  }
  assert.ok(injected.some((selector) => /^#one(?::not\(:where\(\[[^\]]+\]\)\)){2}, \.two(?::not\(:where\(\[[^\]]+\]\)\)){2}$/.test(selector)));
  assert.ok(injected.some((selector) => /^#pseudo(?::not\(:where\(\[[^\]]+\]\)\)){2}::before$/.test(selector)));
});

test('default negative policy does no repeated author reads for unchanged selector targets', () => {
  const f = fixture();
  f.sheet([{ selector: '#stable', declarations: { position: 'fixed', top: '0px' } }]);
  const stable = f.element('static', 'auto'); stable.id = 'stable';
  f.start();
  f.event('click'); f.mutate(stable, 'class'); f.flush();
  const before = { style: f.reads.style, rect: f.reads.rect, rules: f.ruleWrites() };
  for (let repeat = 0; repeat < 100; repeat++) {
    f.event('click'); f.mutate(stable, 'class'); f.mutate(stable, 'style'); f.flush();
  }
  assert.deepEqual({ style: f.reads.style, rect: f.reads.rect, rules: f.ruleWrites() }, before);
  assert.equal(f.computed(stable).top, '32px');
});

test('bottom-anchored fixed navigation keeps its resolved top and bottom', () => {
  const f = fixture();
  const navigation = f.element('fixed', '752px', 'ytm-pivot-bar-renderer');
  navigation.computed.bottom = '0px';
  const tallPanel = f.element('fixed', '100px');
  tallPanel.computed.bottom = '0px';
  f.start();

  assert.equal(f.computed(navigation).top, '752px');
  assert.equal(f.computed(navigation).bottom, '0px');
  assert.equal(navigation.style.getPropertyValue('top'), '');
  assert.equal(f.computed(tallPanel).top, '100px');
});

test('full-viewport fixed inset modal gains only a top inset at initial load', () => {
  const f = fixture();
  const modal = f.element('fixed', '0px');
  modal.setAttribute('role', 'dialog');
  modal.computed.bottom = '0px';
  modal.rect = { top: 0, left: 0, width: 800, height: 800, right: 800, bottom: 800 };
  const narrow = f.element('fixed', '0px');
  narrow.computed.bottom = '0px';
  narrow.rect = { top: 0, left: 0, width: 400, height: 800, right: 400, bottom: 800 };

  f.start();

  assert.equal(f.computed(modal).top, '32px');
  assert.equal(f.computed(modal).bottom, '0px');
  assert.equal(modal.style.getPropertyValue('top'), '');
  assert.equal(f.computed(narrow).top, '0px', 'Partial-width fixed panels keep their geometry');
});

test('automatic inline modal insertion bypasses the click discovery gate', () => {
  const f = fixture();
  f.start();
  const modal = f.context.document.createElement('div');
  modal.setAttribute('role', 'dialog');
  modal.computed = { position: 'fixed', top: '0px', bottom: '0px' };
  modal.rect = { top: 0, left: 0, width: 800, height: 800, right: 800, bottom: 800 };
  modal.style.setProperty('inset', '0px');
  f.body.append(modal);
  f.added(modal);
  f.flush();

  assert.equal(f.computed(modal).top, '32px');
  assert.equal(f.computed(modal).bottom, '0px');
});

function lateTopBannerFixture(options = {}) {
  const f = fixture();
  // Existing page headers fill the ordinary semantic discovery budget before
  // the separate announcement is inserted by its own script.
  for (let index = 0; index < 8; index++) f.element('static', 'auto', 'header');
  for (let index = 0; index < (options.precedingNodes ?? 0); index++) f.element('static', 'auto', 'div');
  f.start();
  const banner = f.context.document.createElement('div');
  const header = f.context.document.createElement('header');
  const close = f.context.document.createElement('button');
  const top = options.top ?? 0;
  const controlTop = options.controlTop ?? top;
  const width = options.width ?? 800;
  const height = options.height ?? 240;
  banner.computed = { position: 'fixed', top: `${top}px`, bottom: `${800 - top - height}px`,
    display: options.display ?? 'block', visibility: options.visibility ?? 'visible' };
  banner.rect = { top, left: 0, width, height, right: width, bottom: top + height };
  header.rect = { top, left: 0, width, height: 40, right: width, bottom: top + 40 };
  close.setAttribute('aria-label', 'Close');
  close.computed.display = options.controlDisplay ?? 'block';
  close.rect = { top: controlTop, left: width - 32, width: 32, height: 32,
    right: width, bottom: controlTop + 32 };
  header.append(close);
  if (!options.deferHeader) banner.append(header);
  f.body.append(banner);
  f.added(banner);
  f.flush();
  return { f, banner, header, close };
}

test('late wide fixed banner with a header control is protected without user interaction', () => {
  const { f, banner, close } = lateTopBannerFixture();
  assert.equal(f.computed(banner).top, '32px');
  assert.equal(close.style.getPropertyValue('top'), '', 'The control moves with its container');
  assert.equal(f.fallbacks.length, 0, 'A temporary banner does not require a native viewport fallback');
});

test('late header inserted into an existing fixed banner protects its ancestor', () => {
  const { f, banner, header } = lateTopBannerFixture({ deferHeader: true });
  assert.equal(f.computed(banner).top, '0px');
  f.childAdded(banner, header);
  f.flush();
  assert.equal(f.computed(banner).top, '32px');
});

test('late narrow, bottom, already safe and hidden banner controls do not gain a top offset', () => {
  for (const [name, options, expected] of [
    ['narrow drawer', { width: 250 }, '0px'],
    ['bottom anchored', { top: 650, height: 150 }, '650px'],
    ['already safe', { top: 32 }, '32px'],
    ['control already below inset', { controlTop: 32 }, '0px'],
    ['hidden', { display: 'none' }, '0px'],
    ['invisible', { visibility: 'hidden' }, '0px'],
  ]) {
    const { f, banner } = lateTopBannerFixture(options);
    assert.equal(f.computed(banner).top, expected, name);
  }
});

test('previously hidden late banner gains protection when its class or inline style makes it visible', () => {
  for (const attributeName of ['class', 'style']) {
    const { f, banner } = lateTopBannerFixture({ display: 'none' });
    assert.equal(f.computed(banner).top, '0px');
    banner.computed.display = 'block';
    if (attributeName === 'class') banner.setAttribute('class', 'visible');
    else banner.style.setProperty('display', 'block');
    f.mutate(banner, attributeName);
    f.flush();
    assert.equal(f.computed(banner).top, '32px', attributeName);
  }
});

test('late banner is protected when its initially hidden header control becomes visible', () => {
  const { f, banner, close } = lateTopBannerFixture({ controlDisplay: 'none' });
  assert.equal(f.computed(banner).top, '0px');
  close.style.setProperty('display', 'block');
  f.mutate(close, 'style');
  f.flush();
  assert.equal(f.computed(banner).top, '32px');
});

test('late banner releases protection when its header is hidden or removed', () => {
  const hidden = lateTopBannerFixture();
  hidden.header.style.setProperty('display', 'none');
  hidden.header.rect = { top: 0, left: 0, width: 0, height: 0, right: 0, bottom: 0 };
  hidden.close.rect = { top: 0, left: 0, width: 0, height: 0, right: 0, bottom: 0 };
  hidden.f.mutate(hidden.header, 'style');
  hidden.f.flush();
  assert.equal(hidden.f.computed(hidden.banner).top, '0px', 'Hidden header');

  const removed = lateTopBannerFixture();
  removed.header.remove();
  removed.f.dispatchMutations([{ type: 'childList', target: removed.banner,
    addedNodes: [], removedNodes: [removed.header] }]);
  removed.f.flush();
  assert.equal(removed.f.computed(removed.banner).top, '0px', 'Removed header');
});

test('a second unsafe header retains protection when the first is hidden or removed', () => {
  for (const action of ['hidden', 'removed']) {
    const { f, banner, header, close } = lateTopBannerFixture();
    const second = f.context.document.createElement('header');
    second.rect = { top: 0, left: 0, width: 800, height: 40, right: 800, bottom: 40 };
    const secondClose = f.context.document.createElement('button');
    secondClose.rect = { top: 0, left: 768, width: 32, height: 32, right: 800, bottom: 32 };
    second.append(secondClose);
    f.childAdded(banner, second);
    f.flush();
    assert.equal(f.computed(banner).top, '32px');
    if (action === 'hidden') {
      header.style.setProperty('display', 'none');
      header.rect = { top: 0, left: 0, width: 0, height: 0, right: 0, bottom: 0 };
      close.rect = { top: 0, left: 0, width: 0, height: 0, right: 0, bottom: 0 };
      f.mutate(header, 'style');
    } else {
      header.remove();
      f.dispatchMutations([{ type: 'childList', target: banner,
        addedNodes: [], removedNodes: [header] }]);
    }
    f.flush();
    assert.equal(f.computed(banner).top, '32px', action);
  }
});

test('unrelated body insertions do not remeasure known banners', () => {
  const { f, banner } = lateTopBannerFixture();
  assert.equal(f.computed(banner).top, '32px');
  const before = { style: f.reads.style, rect: f.reads.rect };
  const unrelated = Array.from({ length: 3 }, () => f.context.document.createElement('div'));
  for (const node of unrelated) f.body.append(node);
  f.dispatchMutations([{ type: 'childList', target: f.body, addedNodes: unrelated, removedNodes: [] }]);
  f.flush();
  assert.deepEqual({ style: f.reads.style, rect: f.reads.rect }, before);
});

test('late banner responds when a stylesheet hides it and media stops applying', () => {
  const { f, banner } = lateTopBannerFixture();
  banner.id = 'announcement';
  const sheet = f.sheet([{ selector: '#announcement', declarations: { display: 'none' } }]);
  f.added(sheet);
  f.flush();
  assert.equal(f.computed(banner).display, 'none');
  assert.equal(f.computed(banner).top, '0px', 'Hidden by an inserted stylesheet');
  sheet.setAttribute('media', 'not all');
  f.mutate(sheet, 'media');
  f.flush();
  assert.equal(f.computed(banner).display, 'block');
  assert.equal(f.computed(banner).top, '32px', 'Revealed when the stylesheet no longer applies');
});

test('late banner reacts to viewport resize even when general resize rechecks are disabled', () => {
  const { f, banner } = lateTopBannerFixture({ width: 500 });
  f.configure({ recheckOnResize: false });
  assert.equal(f.computed(banner).top, '32px');
  f.context.innerWidth = 1200;
  f.event('resize');
  f.flush();
  assert.equal(f.computed(banner).top, '0px', 'Narrow compared with the resized viewport');
  f.context.innerWidth = 800;
  f.event('resize');
  f.flush();
  assert.equal(f.computed(banner).top, '32px', 'Wide again in the original viewport');
});

test('late banner releases protection when its control is removed or hidden and reapplies on reveal', () => {
  const removed = lateTopBannerFixture();
  removed.close.remove();
  removed.f.dispatchMutations([{ type: 'childList', target: removed.header,
    addedNodes: [], removedNodes: [removed.close] }]);
  removed.f.flush();
  assert.equal(removed.f.computed(removed.banner).top, '0px', 'Removed control');

  const hidden = lateTopBannerFixture();
  hidden.close.style.setProperty('display', 'none');
  hidden.f.mutate(hidden.close, 'style');
  hidden.f.flush();
  assert.equal(hidden.f.computed(hidden.banner).top, '0px', 'Hidden control');
  hidden.close.style.setProperty('display', 'block');
  hidden.f.mutate(hidden.close, 'style');
  hidden.f.flush();
  assert.equal(hidden.f.computed(hidden.banner).top, '32px', 'Revealed control');
});

test('late banner protection tracks inset changes', () => {
  const { f, banner } = lateTopBannerFixture();
  assert.equal(f.computed(banner).top, '32px');
  f.configure({ cssSafeAreaTopInsetPx: 144 });
  assert.equal(f.computed(banner).top, '48px');
});

test('semantic header that is also a fullscreen dialog retains modal protection', () => {
  const f = fixture();
  f.start();
  const dialog = f.context.document.createElement('header');
  dialog.setAttribute('role', 'dialog');
  dialog.computed = { position: 'fixed', top: '0px', bottom: '0px' };
  dialog.rect = { top: 0, left: 0, width: 800, height: 800, right: 800, bottom: 800 };
  dialog.style.setProperty('inset', '0px');
  f.body.append(dialog);
  f.added(dialog);
  f.flush();
  assert.equal(f.computed(dialog).top, '32px');
  assert.equal(f.computed(dialog).bottom, '0px');
});

test('scrolling a late fixed banner does not request native header fallback', () => {
  const { f, banner } = lateTopBannerFixture();
  assert.equal(f.computed(banner).top, '32px');
  f.scrollTo(600);
  f.event('scroll');
  f.flush();
  assert.equal(f.fallbacks.length, 0);
  assert.equal(f.computed(banner).top, '32px');
});

test('late banner protection is released on disable and detached-node cleanup', () => {
  const first = lateTopBannerFixture();
  assert.equal(first.f.computed(first.banner).top, '32px');
  first.f.configure({ enabled: false });
  assert.equal(first.f.computed(first.banner).top, '0px');

  const second = lateTopBannerFixture();
  assert.equal(second.f.computed(second.banner).top, '32px');
  second.banner.remove();
  second.f.dispatchMutations([{ type: 'childList', target: second.f.body,
    addedNodes: [], removedNodes: [second.banner] }]);
  second.f.flush();
  assert.equal(second.f.computed(second.banner).top, '0px');
});

test('late banner beyond the initial traversal limit regains protection when reenabled', () => {
  const { f, banner } = lateTopBannerFixture({ precedingNodes: 550 });
  assert.equal(f.computed(banner).top, '32px');
  f.configure({ enabled: false });
  assert.equal(f.computed(banner).top, '0px');
  f.configure({ enabled: true });
  assert.equal(f.computed(banner).top, '32px');
});

test('late top banner activates protection on an otherwise safe viewport-cover page', () => {
  const f = fixture({ viewportContent: 'width=device-width, viewport-fit=cover' });
  f.body.style.setProperty('padding-top', 'env(safe-area-inset-top)');
  for (let index = 0; index < 8; index++) f.element('static', 'auto', 'header');
  for (let index = 0; index < 70; index++) f.element('static', 'auto', 'div');
  f.start();
  const banner = f.context.document.createElement('div');
  banner.computed = { position: 'fixed', top: '0px', bottom: '560px' };
  banner.rect = { top: 0, left: 0, width: 800, height: 240, right: 800, bottom: 240 };
  const header = f.context.document.createElement('header');
  const close = f.context.document.createElement('button');
  header.rect = { top: 0, left: 0, width: 800, height: 40, right: 800, bottom: 40 };
  close.rect = { top: 0, left: 768, width: 32, height: 32, right: 800, bottom: 32 };
  header.append(close);
  banner.append(header);
  f.body.append(banner);
  f.added(banner);
  f.flush();
  assert.equal(f.computed(banner).top, '32px');
  assert.equal(f.fallbacks.length, 0);
});

test('clicked class modal and automatic interstitial both receive the top inset', () => {
  const f = fixture();
  f.start();
  const clicked = f.context.document.createElement('div');
  clicked.setAttribute('role', 'dialog');
  clicked.computed = { position: 'fixed', top: '0px', bottom: '0px' };
  clicked.rect = { top: 0, left: 0, width: 800, height: 800, right: 800, bottom: 800 };
  f.event('click');
  f.body.append(clicked);
  f.added(clicked);
  f.flush();
  assert.equal(f.computed(clicked).top, '32px');

  const interstitial = f.context.document.createElement('div');
  interstitial.className = 'interstitial-ad';
  interstitial.computed = { position: 'fixed', top: '0px', bottom: '0px' };
  interstitial.rect = { top: 0, left: 0, width: 800, height: 800, right: 800, bottom: 800 };
  f.body.append(interstitial);
  f.added(interstitial);
  f.flush();
  assert.equal(f.computed(interstitial).top, '32px');
});

test('inset stylesheet selector leaves a narrow drawer and checks modal geometry', () => {
  const f = fixture();
  f.sheet([{ selector: '.full-screen', declarations: { position: 'fixed', inset: '0px' } }]);
  f.start();
  const drawer = f.element('fixed', '0px');
  drawer.classes = ['full-screen'];
  drawer.className = 'full-screen';
  drawer.computed.bottom = '0px';
  drawer.rect = { top: 0, left: 0, width: 320, height: 800, right: 320, bottom: 800 };
  f.added(drawer);
  const modal = f.element('fixed', '0px');
  modal.classes = ['full-screen', 'modal'];
  modal.className = 'full-screen modal';
  modal.computed.bottom = '0px';
  modal.rect = { top: 0, left: 0, width: 800, height: 800, right: 800, bottom: 800 };
  f.added(modal);
  f.flush();

  assert.equal(f.computed(drawer).top, '0px');
  assert.equal(f.computed(modal).top, '32px');
});

test('fullscreen scrim stays behind the safe area while dialog surface moves', () => {
  const f = fixture({ viewportContent: 'viewport-fit=cover' });
  f.body.style.setProperty('padding-top', 'env(safe-area-inset-top)');
  f.start();
  const scrim = f.context.document.createElement('div');
  scrim.className = 'modal-backdrop';
  scrim.computed = { position: 'fixed', top: '0px', bottom: '0px' };
  scrim.rect = { top: 0, left: 0, width: 800, height: 800, right: 800, bottom: 800 };
  scrim.style.setProperty('inset', '0px');
  const dialog = f.context.document.createElement('div');
  dialog.setAttribute('role', 'dialog');
  dialog.computed = { position: 'fixed', top: '0px', bottom: '0px' };
  dialog.rect = { top: 0, left: 0, width: 800, height: 800, right: 800, bottom: 800 };
  dialog.style.setProperty('inset', '0px');
  f.body.append(scrim);
  f.body.append(dialog);
  f.dispatchMutations([{ type: 'childList', target: f.body,
    addedNodes: [scrim, dialog], removedNodes: [] }]);
  f.flush();

  assert.equal(f.computed(scrim).top, '0px');
  assert.equal(f.computed(dialog).top, '32px');
});

test('generic backdrop wrapper with safe child retains full viewport coverage', () => {
  const f = fixture();
  const overlay = f.element('fixed', '0px');
  overlay.className = 'page-overlay';
  overlay.computed.bottom = '0px';
  overlay.rect = { top: 0, left: 0, width: 800, height: 800, right: 800, bottom: 800 };
  const dialog = f.context.document.createElement('div');
  dialog.rect = { top: 32, left: 100, width: 600, height: 300, right: 700, bottom: 332 };
  overlay.append(dialog);

  f.start();

  assert.equal(f.computed(overlay).top, '0px');
});

test('ReactModal fullscreen content gains padding while its overlay covers the status bar', () => {
  const f = fixture();
  f.start();
  const portal = f.context.document.createElement('div');
  const overlay = f.context.document.createElement('div');
  overlay.className = 'ReactModal__Overlay';
  overlay.computed = { position: 'fixed', top: '0px', bottom: '0px' };
  overlay.rect = { top: 0, left: 0, width: 800, height: 800, right: 800, bottom: 800 };
  const content = f.context.document.createElement('div');
  content.className = 'ReactModal__Content';
  content.setAttribute('role', 'dialog');
  content.computed = { position: 'absolute', top: '50%', paddingTop: '20px', boxSizing: 'border-box' };
  content.rect = { top: 0, left: 0, width: 800, height: 800, right: 800, bottom: 800 };
  const header = f.context.document.createElement('header');
  header.rect = { top: 20, left: 0, width: 800, height: 48, right: 800, bottom: 68 };
  const close = f.context.document.createElement('button');
  close.computed = { position: 'absolute', top: '16px' };
  close.rect = { top: 16, left: 752, width: 32, height: 32, right: 784, bottom: 48 };
  header.append(close);
  content.append(header);
  overlay.append(content);
  portal.append(overlay);
  f.body.append(portal);
  f.added(portal);
  f.flush();

  assert.equal(f.computed(overlay).top, '0px');
  assert.equal(f.computed(overlay).bottom, '0px');
  assert.equal(f.computed(content).paddingTop, '32px');
  assert.equal(f.computed(close).top, '32px', 'Absolute close button clears the status bar');
  assert.equal(content.style.getPropertyValue('padding-top'), '');

  content.className = 'sheet';
  content.removeAttribute('role');
  f.mutate(content, 'role');
  f.flush();
  assert.equal(f.computed(content).paddingTop, '20px', 'Content without dialog semantics releases padding');
  assert.equal(f.computed(close).top, '16px');

  content.setAttribute('aria-modal', 'true');
  f.mutate(content, 'aria-modal');
  f.flush();
  assert.equal(f.computed(content).paddingTop, '32px', 'Late dialog semantics restore padding');
  assert.equal(f.computed(close).top, '32px');

  content.rect = { top: 100, left: 100, width: 600, height: 500, right: 700, bottom: 600 };
  f.mutate(content, 'class');
  f.flush();
  assert.equal(f.computed(content).paddingTop, '20px', 'A smaller dialog releases full-screen padding');
  assert.equal(f.computed(close).top, '16px');
});

test('evicting an old tracked overlay also releases its content padding', () => {
  const f = fixture();
  f.start();
  const contents = [];
  for (let index = 0; index < 9; index++) {
    const overlay = f.context.document.createElement('div');
    overlay.className = 'ReactModal__Overlay';
    overlay.computed = { position: 'fixed', top: '0px', bottom: '0px' };
    overlay.rect = { top: 0, left: 0, width: 800, height: 800, right: 800, bottom: 800 };
    const content = f.context.document.createElement('div');
    content.setAttribute('role', 'dialog');
    content.computed = { position: 'absolute', top: '50%', paddingTop: '0px', boxSizing: 'border-box' };
    content.rect = { top: 0, left: 0, width: 800, height: 800, right: 800, bottom: 800 };
    const header = f.context.document.createElement('header');
    header.rect = { top: 0, left: 0, width: 800, height: 48, right: 800, bottom: 48 };
    content.append(header);
    overlay.append(content);
    f.body.append(overlay);
    f.added(overlay);
    f.flush();
    contents.push(content);
  }

  assert.equal(f.computed(contents[0]).paddingTop, '0px');
  assert.equal(f.computed(contents[8]).paddingTop, '32px');
});

test('cover page activates for a late ReactModal portal and clears when it closes', () => {
  const f = fixture({ viewportContent: 'viewport-fit=cover' });
  f.body.style.setProperty('padding-top', 'env(safe-area-inset-top)');
  const main = f.element('static', 'auto', 'main');
  main.rect = { top: 32, left: 0, width: 800, height: 400, right: 800, bottom: 432 };
  f.start();
  assert.equal(f.diagnostics().active, false);

  const portal = f.context.document.createElement('div');
  const overlay = f.context.document.createElement('div');
  overlay.className = 'ReactModal__Overlay';
  overlay.computed = { position: 'fixed', top: '0px', bottom: '0px' };
  overlay.rect = { top: 0, left: 0, width: 800, height: 800, right: 800, bottom: 800 };
  const content = f.context.document.createElement('div');
  content.className = 'ReactModal__Content';
  content.setAttribute('role', 'dialog');
  content.computed = { position: 'absolute', top: '50%', paddingTop: '0px', boxSizing: 'border-box' };
  content.rect = { top: 0, left: 0, width: 800, height: 800, right: 800, bottom: 800 };
  const header = f.context.document.createElement('header');
  header.rect = { top: 0, left: 0, width: 800, height: 48, right: 800, bottom: 48 };
  content.append(header);
  overlay.append(content);
  portal.append(overlay);
  f.body.append(portal);
  f.added(portal);
  f.flush();

  assert.equal(f.diagnostics().active, true);
  assert.equal(f.computed(overlay).top, '0px');
  assert.equal(f.computed(content).paddingTop, '32px');

  f.removed(overlay);
  f.flush();
  assert.equal(f.diagnostics().active, false);
  assert.equal(f.computed(content).paddingTop, '0px');
});

test('modal candidate discovery stays bounded and prioritizes latest inserted overlay', () => {
  const f = fixture();
  f.start();
  let inlineReads = 0;
  const records = Array.from({ length: 31 }, () => ({ type: 'childList', target: f.body,
    addedNodes: Array.from({ length: 8 }, () => {
      const node = f.context.document.createElement('div');
      const getAttribute = node.getAttribute.bind(node);
      node.getAttribute = (name) => { if (name === 'style') inlineReads++; return getAttribute(name); };
      f.body.append(node);
      return node;
    }), removedNodes: [] }));
  const modal = f.context.document.createElement('div');
  modal.setAttribute('role', 'dialog');
  modal.computed = { position: 'fixed', top: '0px', bottom: '0px' };
  modal.rect = { top: 0, left: 0, width: 800, height: 800, right: 800, bottom: 800 };
  f.body.append(modal);
  records.push({ type: 'childList', target: f.body, addedNodes: [modal], removedNodes: [] });
  f.dispatchMutations(records);
  f.flush();

  assert.equal(f.computed(modal).top, '32px');
  assert.ok(inlineReads <= 16, `Candidate prefilter inspected ${inlineReads} noise nodes`);
  const before = { style: f.reads.style, rect: f.reads.rect };
  for (let index = 0; index < 100; index++) {
    f.dispatchMutations([{ type: 'attributes', target: modal, attributeName: 'class', oldValue: null }]);
  }
  for (let index = 0; index < 100; index++) f.event('scroll');
  f.flush();
  assert.deepEqual({ style: f.reads.style, rect: f.reads.rect }, before);
});

test('known full-screen modal releases its top rule when it becomes a narrow drawer', () => {
  const f = fixture();
  const modal = f.element('fixed', '0px');
  modal.setAttribute('role', 'dialog');
  modal.computed.bottom = '0px';
  modal.rect = { top: 0, left: 0, width: 800, height: 800, right: 800, bottom: 800 };
  f.start();
  assert.equal(f.computed(modal).top, '32px');

  modal.rect = { top: 0, left: 0, width: 320, height: 800, right: 320, bottom: 800 };
  f.mutate(modal, 'class');
  f.flush();
  assert.equal(f.computed(modal).top, '0px');

  modal.rect = { top: 0, left: 0, width: 800, height: 800, right: 800, bottom: 800 };
  f.mutate(modal, 'class');
  f.flush();
  assert.equal(f.computed(modal).top, '32px');
});

test('cover page releases modal protection when the same node is hidden', () => {
  const f = fixture({ viewportContent: 'viewport-fit=cover' });
  f.body.style.setProperty('padding-top', 'env(safe-area-inset-top)');
  const main = f.element('static', 'auto', 'main');
  main.rect = { top: 32, left: 0, width: 800, height: 400, right: 800, bottom: 432 };
  f.start();
  assert.equal(f.diagnostics().active, false);

  const modal = f.context.document.createElement('div');
  modal.setAttribute('role', 'dialog');
  modal.computed = { position: 'fixed', top: '0px', bottom: '0px' };
  modal.rect = { top: 0, left: 0, width: 800, height: 800, right: 800, bottom: 800 };
  f.body.append(modal);
  f.added(modal);
  f.flush();
  assert.equal(f.computed(modal).top, '32px');

  modal.computed.display = 'none';
  modal.rect = { top: 0, left: 0, width: 0, height: 0, right: 0, bottom: 0 };
  f.mutate(modal, 'class');
  f.flush();
  assert.equal(f.diagnostics().active, false);
  assert.equal(f.computed(modal).top, '0px');

  modal.computed.display = 'block';
  modal.rect = { top: 0, left: 0, width: 800, height: 800, right: 800, bottom: 800 };
  f.mutate(modal, 'class');
  f.flush();
  assert.equal(f.diagnostics().active, true);
  assert.equal(f.computed(modal).top, '32px');
});

test('cover page shifts an unsafe full-screen modal and restores after removal', () => {
  const f = fixture({ viewportContent: 'viewport-fit=cover' });
  f.body.style.setProperty('padding-top', 'env(safe-area-inset-top)');
  const main = f.element('static', 'auto', 'main');
  main.content = 'Safe page content';
  main.rect = { top: 32, left: 0, width: 800, height: 400, right: 800, bottom: 432 };
  f.start();
  assert.equal(f.diagnostics().active, false);

  const modal = f.context.document.createElement('div');
  modal.computed = { position: 'fixed', top: '0px', bottom: '0px' };
  modal.rect = { top: 0, left: 0, width: 800, height: 800, right: 800, bottom: 800 };
  modal.style.setProperty('inset', '0px');
  const content = f.context.document.createElement('div');
  content.rect = { top: 0, left: 0, width: 800, height: 60, right: 800, bottom: 60 };
  modal.append(content);
  f.body.append(modal);
  f.added(modal);
  f.flush();
  assert.equal(f.diagnostics().active, true);
  assert.equal(f.computed(modal).top, '32px');

  f.removed(modal);
  f.flush();
  assert.equal(f.diagnostics().active, false);
});

test('cover page leaves a full-screen modal with author safe-area padding in place', () => {
  const f = fixture({ viewportContent: 'viewport-fit=cover' });
  f.body.style.setProperty('padding-top', 'env(safe-area-inset-top)');
  const modal = f.element('fixed', '0px');
  modal.computed.bottom = '0px';
  modal.style.setProperty('padding-top', 'env(safe-area-inset-top)');
  modal.rect = { top: 0, left: 0, width: 800, height: 800, right: 800, bottom: 800 };
  const content = f.context.document.createElement('div');
  content.rect = { top: 32, left: 0, width: 800, height: 60, right: 800, bottom: 92 };
  modal.append(content);

  f.start();

  assert.equal(f.diagnostics().active, false);
  assert.equal(f.computed(modal).top, '0px');
  assert.equal(f.computed(modal).paddingTop, '32px');
});

test('cover page finds a replacement portal modal in the same mutation batch', () => {
  const f = fixture({ viewportContent: 'viewport-fit=cover' });
  f.body.style.setProperty('padding-top', 'env(safe-area-inset-top)');
  for (let index = 0; index < 70; index++) f.element('static', 'auto');
  const portal = f.element('static', 'auto');
  for (let index = 0; index < 10; index++) f.element('static', 'auto');
  const oldModal = f.element('fixed', '0px');
  oldModal.setAttribute('role', 'dialog');
  oldModal.computed.bottom = '0px';
  oldModal.rect = { top: 0, left: 0, width: 800, height: 800, right: 800, bottom: 800 };
  f.start();
  assert.equal(f.diagnostics().active, true);

  const wrapper = f.context.document.createElement('div');
  wrapper.append(f.context.document.createElement('div'));
  wrapper.append(f.context.document.createElement('div'));
  const replacement = f.context.document.createElement('div');
  replacement.setAttribute('role', 'dialog');
  replacement.computed = { position: 'fixed', top: '0px', bottom: '0px' };
  replacement.rect = { top: 0, left: 0, width: 800, height: 800, right: 800, bottom: 800 };
  wrapper.append(replacement);
  oldModal.remove();
  portal.append(wrapper);
  f.dispatchMutations([
    { type: 'childList', target: f.body, addedNodes: [], removedNodes: [oldModal] },
    { type: 'childList', target: portal, addedNodes: [wrapper], removedNodes: [] },
  ]);
  f.flush();

  assert.equal(f.diagnostics().active, true);
  assert.equal(f.computed(replacement).top, '32px');
});

test('passive normal resets stay protected without repairs; important authors and cleanup keep latest styles', () => {
  const f = fixture({ density: 2.608695652173913, nativeTop: 136, normalizePixels: true });
  f.body.style.setProperty('padding-top', '4px');
  const fixed = f.element('fixed', '8px'); fixed.style.setProperty('top', '8px');
  const sticky = f.element('sticky', '80px');
  const important = f.element('fixed', '2px'); important.style.setProperty('top', '2px', 'important');
  const stronger = f.element('fixed', '3px'); stronger.authorImportant = { top: true };
  f.start();
  assert.equal(f.computed(fixed).top, '60.1333px');
  assert.equal(f.computed(sticky).top, '132.1333px');
  assert.equal(f.computed(important).top, '2px', 'Inline important is an explicit boundary');
  assert.equal(f.computed(stronger).top, '3px', 'Stronger author important can win');
  fixed.style.setProperty('top', '0px'); sticky.style.setProperty('top', '0px');
  f.body.style.setProperty('padding-top', '0px');
  const before = { reads: { ...f.reads }, writes: f.writes(), rules: f.ruleWrites() };
  f.flush();
  assert.deepEqual({ reads: { ...f.reads }, writes: f.writes(), rules: f.ruleWrites() }, before, 'Passive callback does no style reads or writes');
  assert.equal(f.computed(fixed).top, '60.1333px');
  assert.equal(f.computed(sticky).top, '132.1333px');
  assert.equal(f.computed(f.body).paddingTop, '52.1333px');
  assert.equal(fixed.style.getPropertyValue('top'), '0px');
  sticky.style.setProperty('top', '19px', 'important'); f.flush();
  assert.equal(f.computed(sticky).top, '19px');
  f.configure({ cssSafeAreaTopInsetPx: 48 });
  assert.equal(f.computed(fixed).top, '18.4px', 'Old sheet removed before latest author top is captured');
  assert.equal(f.computed(sticky).top, '19px');
  const pending = f.element('fixed', '0px'); f.event('click'); f.mutate(pending, 'class');
  f.configure({ enabled: false });
  assert.equal(f.computed(fixed).top, '0px');
  assert.equal(f.computed(sticky).top, '19px');
  assert.equal(f.computed(f.body).paddingTop, '0px');
  assert.equal(f.computed(pending).top, '0px');
  assert.equal(f.sheets.filter((sheet) => sheet.isConnected).length, 0);
  assert.equal(f.context.document.documentElement.style.getPropertyValue('--candy-safe-area-inset-top'), '');
  assert.ok([f.body, fixed, sticky, important].every((element) => element.attributes.size === 0));
});

test('known headers follow positive author tops without interaction or a policy reset', () => {
  const f = fixture();
  const header = f.element('fixed', '64px', 'header');
  header.rect = { top: 64, left: 0, width: 200, height: 40, right: 200, bottom: 104 };
  header.style.setProperty('top', '64px');
  f.start();
  assert.equal(f.computed(header).top, '96px');
  const layer = f.sheets.find((node) => node.sheet.cssRules.some((rule) => rule.style.getPropertyValue('top')));
  const queries = f.reads.selector;
  header.style.setProperty('top', '0px');
  f.flush();
  assert.equal(f.computed(header).top, '32px');
  assert.equal(header.style.getPropertyValue('top'), '0px');
  assert.equal(layer.isConnected, true, 'Local correction retains the existing stylesheet');
  assert.equal(f.reads.selector, queries, 'Known header updates do not query the document');
  assert.deepEqual(f.fallbacks, [], 'Local top changes do not switch the native policy');

  const settled = { reads: { ...f.reads }, rules: f.ruleWrites() };
  for (let index = 0; index < 100; index++) header.style.setProperty('top', '0px');
  f.flush();
  assert.deepEqual({ reads: { ...f.reads }, rules: f.ruleWrites() }, settled,
    'Repeated identical author states do not read styles or write rules');
  header.style.setProperty('top', '16px');
  f.flush();
  assert.equal(f.computed(header).top, '48px');
  f.configure({ enabled: false });
  assert.equal(f.computed(header).top, '16px');
  assert.equal(header.attributes.size, 0);
});

test('ancestor changes are coalesced and survive cancellation by scrolling', () => {
  const f = fixture();
  const parent = f.element('static', 'auto');
  const header = f.element('fixed', '64px', 'header');
  parent.append(header);
  header.rect = { top: 64, left: 0, width: 200, height: 40, right: 200, bottom: 104 };
  f.start();
  header.computed.top = '0px';
  parent.classes = ['compact'];
  const before = { ...f.reads };
  f.mutate(parent, 'class');
  assert.deepEqual(f.reads, before, 'Mutation collection never measures layout');
  f.event('scroll');
  f.flush();
  assert.equal(f.computed(header).top, '32px');
  assert.equal(f.reads.selector, before.selector, 'Scroll preserves only cached header work');
  header.computed.top = '-64px';
  parent.classes = ['hidden'];
  f.mutate(parent, 'class');
  f.flush();
  assert.equal(f.computed(header).top, '-64px');
  header.computed.top = '0px';
  parent.classes = ['compact'];
  f.mutate(parent, 'class');
  f.flush();
  assert.equal(f.computed(header).top, '32px');
});

test('tracked header corrections supersede selector clones and later source updates', () => {
  const f = fixture();
  const style = f.sheet([{ selector: '#tracked', declarations: { position: 'fixed', top: '64px' } }]);
  const header = f.element('static', 'auto', 'header'); header.id = 'tracked';
  header.rect = { top: 64, left: 0, width: 200, height: 40, right: 200, bottom: 104 };
  f.start();
  assert.equal(f.computed(header).top, '96px');
  header.style.setProperty('top', '0px');
  f.flush();
  assert.equal(f.computed(header).top, '32px');
  style.sheet.cssRules[0].style.setProperty('top', '80px');
  f.textChanged(style);
  f.flush();
  assert.equal(f.computed(header).top, '32px', 'A later selector build cannot override the local header rule');
  header.style.removeProperty('top');
  f.flush();
  assert.equal(f.computed(header).top, '112px');
  f.configure({ enabled: false });
  assert.equal(f.computed(header).top, '80px');
  assert.equal(header.attributes.size, 0);
});

test('header replacement releases a full cache and pending work stops on policy replacement', () => {
  const f = fixture();
  const headers = Array.from({ length: 8 }, () => f.element('fixed', '64px', 'header'));
  for (const header of headers) header.rect = { top: 64, left: 0, width: 200, height: 40, right: 200, bottom: 104 };
  f.start();
  for (const header of headers) f.removed(header);
  const replacement = f.element('fixed', '64px', 'header');
  replacement.rect = { top: 64, left: 0, width: 200, height: 40, right: 200, bottom: 104 };
  f.added(replacement); f.flush();
  replacement.style.setProperty('top', '0px');
  f.flush();
  assert.equal(f.computed(replacement).top, '32px');
  replacement.style.setProperty('top', '16px');
  f.configure({ enabled: false, navigationGeneration: 2 });
  assert.equal(f.computed(replacement).top, '16px');
  assert.equal(f.timers.size, 0);
  assert.ok(headers.every((header) => header.attributes.size === 0));
});

test('empty boolean hidden attributes are distinct from absent header attributes', () => {
  const f = fixture();
  const header = f.element('fixed', '64px', 'header');
  header.rect = { top: 64, left: 0, width: 200, height: 40, right: 200, bottom: 104 };
  f.start();
  header.setAttribute('hidden', ''); header.computed.top = '-64px';
  f.mutate(header, 'hidden'); f.flush();
  assert.equal(f.computed(header).top, '-64px');
  header.removeAttribute('hidden'); header.computed.top = '0px';
  f.mutate(header, 'hidden'); f.flush();
  assert.equal(f.computed(header).top, '32px');
});

test('stylesheet load and viewport changes recheck cached headers without network polling', () => {
  const f = fixture();
  const header = f.element('fixed', '64px', 'header');
  header.rect = { top: 64, left: 0, width: 200, height: 40, right: 200, bottom: 104 };
  f.start();
  const queries = f.reads.selector;
  header.computed.top = '0px';
  const link = f.context.document.createElement('link');
  link.setAttribute('rel', 'stylesheet');
  f.event('load', 'document', link);
  f.flush();
  assert.equal(f.computed(header).top, '32px');
  header.computed.top = '16px';
  f.event('resize');
  f.flush();
  assert.equal(f.computed(header).top, '48px');
  assert.equal(f.reads.selector, queries);

  const unrelated = f.element('static', 'auto');
  const before = { reads: { ...f.reads }, rules: f.ruleWrites() };
  for (let index = 0; index < 100; index++) {
    f.textChanged(unrelated);
    f.event('load', 'document', f.context.document.createElement('img'));
  }
  f.flush();
  assert.deepEqual({ reads: { ...f.reads }, rules: f.ruleWrites() }, before);
});

test('pending parser stylesheet defers safe-area layout probes until load settles', () => {
  const f = fixture({ viewportContent: 'width=device-width,viewport-fit=cover' });
  f.context.document.readyState = 'interactive';
  const link = f.context.document.createElement('link');
  link.setAttribute('rel', 'stylesheet');
  link.setAttribute('href', 'https://fixture.invalid/delayed.css');
  f.body.append(link);
  const header = f.element('sticky', '0px', 'header');
  header.rect = { top: 0, left: 0, width: 800, height: 40, right: 800, bottom: 40 };

  f.start();
  assert.equal(f.reads.style, 0, 'Cover classifier and body style reads wait while the parser stylesheet is pending');
  assert.equal(f.reads.rect, 0, 'No layout geometry is forced before stylesheet completion');

  f.event('load', 'document', link);
  f.flush();
  assert.ok(f.reads.style > 0, 'Safe-area classification resumes after stylesheet load');
  assert.ok(f.reads.rect > 0, 'Header geometry is checked after stylesheet load');
});

test('stylesheet error releases deferred safe-area measurements', () => {
  const f = fixture({ viewportContent: 'width=device-width,viewport-fit=cover' });
  f.context.document.readyState = 'interactive';
  const link = f.context.document.createElement('link');
  link.setAttribute('rel', 'stylesheet'); link.setAttribute('href', 'https://fixture.invalid/failing.css'); f.body.append(link);
  f.start();
  assert.equal(f.reads.style, 0);
  f.event('error', 'document', link);
  assert.ok(f.reads.style > 0, 'A failed stylesheet must not hold safe-area work');

  const completed = fixture({ viewportContent: 'width=device-width,viewport-fit=cover' });
  completed.context.document.readyState = 'interactive';
  const pending = completed.context.document.createElement('link');
  pending.setAttribute('rel', 'stylesheet'); pending.setAttribute('href', 'https://fixture.invalid/missed-event.css'); completed.body.append(pending);
  completed.start(); assert.equal(completed.reads.style, 0);
  completed.context.document.readyState = 'complete';
  completed.event('load', 'window'); completed.flush();
  assert.ok(completed.reads.style > 0, 'Window load is a final release for any missed per-link event');
});

test('disabled, removed, and non-rendering media stylesheets do not hold readiness', () => {
  const disabled = fixture({ viewportContent: 'width=device-width,viewport-fit=cover' });
  disabled.context.document.readyState = 'interactive';
  const disabledLink = disabled.context.document.createElement('link');
  disabledLink.setAttribute('rel', 'stylesheet'); disabledLink.setAttribute('href', 'https://fixture.invalid/disabled.css'); disabled.body.append(disabledLink);
  disabled.start(); assert.equal(disabled.reads.style, 0);
  disabledLink.disabled = true; disabled.mutate(disabledLink, 'disabled');
  assert.ok(disabled.reads.style > 0, 'A disabled pending sheet must release the gate');

  const removed = fixture({ viewportContent: 'width=device-width,viewport-fit=cover' });
  removed.context.document.readyState = 'interactive';
  const removedLink = removed.context.document.createElement('link');
  removedLink.setAttribute('rel', 'stylesheet'); removedLink.setAttribute('href', 'https://fixture.invalid/removed.css'); removed.body.append(removedLink);
  removed.start(); assert.equal(removed.reads.style, 0);
  removedLink.remove();
  removed.dispatchMutations([{ type: 'childList', target: removed.body, addedNodes: [], removedNodes: [removedLink] }]);
  assert.ok(removed.reads.style > 0, 'Removal/abort must release the gate');

  const print = fixture({ viewportContent: 'width=device-width,viewport-fit=cover' });
  print.context.document.readyState = 'interactive';
  const printLink = print.context.document.createElement('link');
  printLink.setAttribute('rel', 'stylesheet'); printLink.setAttribute('href', 'https://fixture.invalid/print.css'); printLink.setAttribute('media', 'print'); print.body.append(printLink);
  print.start(); assert.ok(print.reads.style > 0, 'A non-rendering print sheet is not a readiness dependency');

  let queryMatches = false;
  const media = fixture({ viewportContent: 'width=device-width,viewport-fit=cover', mediaMatches: () => queryMatches });
  media.context.document.readyState = 'interactive';
  const mediaLink = media.context.document.createElement('link');
  mediaLink.setAttribute('rel', 'stylesheet'); mediaLink.setAttribute('href', 'https://fixture.invalid/media.css'); mediaLink.setAttribute('media', '(min-width: 900px)'); media.body.append(mediaLink);
  media.start(); assert.ok(media.reads.style > 0, 'A currently non-matching media query is not a dependency');
  const mediaReadsBeforeMatch = media.reads.style;
  queryMatches = true; media.mutate(mediaLink, 'media');
  assert.equal(media.reads.style, mediaReadsBeforeMatch, 'Once the media query matches, new measurements defer');
  media.event('load', 'document', mediaLink); media.flush();
  assert.ok(media.reads.style > mediaReadsBeforeMatch, 'Matching media sheet releases after loading');
});

test('stylesheet readiness ignores empty links and settled sheets without waiting for window load', () => {
  for (const href of [null, '']) {
    const f = fixture({ viewportContent: 'width=device-width,viewport-fit=cover' });
    f.context.document.readyState = 'interactive';
    const link = f.context.document.createElement('link');
    link.setAttribute('rel', 'stylesheet');
    if (href !== null) link.setAttribute('href', href);
    f.body.append(link);
    f.start();
    assert.ok(f.reads.style > 0, `A stylesheet link with ${href === null ? 'no href' : 'an empty href'} must not hold measured work`);
    assert.ok(f.reads.rect > 0, 'The no-load case must proceed without a window load event');
  }

  const cached = fixture({ viewportContent: 'width=device-width,viewport-fit=cover' });
  cached.context.document.readyState = 'interactive';
  const link = cached.context.document.createElement('link');
  link.setAttribute('rel', 'stylesheet');
  link.setAttribute('href', 'https://fixture.invalid/cached-parser.css');
  let sheetReads = 0;
  Object.defineProperty(link, 'sheet', { configurable: true, get() { sheetReads++; return {}; } });
  cached.body.append(link);
  cached.start();
  assert.ok(sheetReads > 0, 'The associated CSSStyleSheet is a non-layout loaded-sheet indicator');
  assert.ok(cached.reads.style > 0, 'A cached parser sheet already associated at registration does not wait for window load');
  assert.ok(cached.reads.rect > 0, 'Safe-area geometry proceeds after the cached sheet is recognized');

  const inert = fixture();
  inert.context.document.readyState = 'loading'; inert.config.enabled = false;
  const inertLink = inert.context.document.createElement('link');
  inertLink.setAttribute('rel', 'stylesheet');
  inertLink.setAttribute('href', 'https://fixture.invalid/cached-without-layout.css');
  Object.defineProperty(inertLink, 'sheet', { configurable: true, get() { return {}; } });
  inert.body.append(inertLink);
  inert.start();
  assert.equal(inert.reads.style, 0, 'Reading the associated sheet does not query computed style');
  assert.equal(inert.reads.rect, 0, 'Reading the associated sheet does not force layout geometry');
});

test('stylesheet href changes register the new request before resuming deferred measurements', () => {
  const pending = fixture({ viewportContent: 'width=device-width,viewport-fit=cover' });
  pending.context.document.readyState = 'interactive';
  const pendingLink = pending.context.document.createElement('link');
  pendingLink.setAttribute('rel', 'stylesheet');
  pendingLink.setAttribute('href', 'https://fixture.invalid/old-pending.css');
  pending.body.append(pendingLink);
  pending.start();
  assert.equal(pending.reads.style, 0);
  assert.equal(pending.reads.rect, 0);

  // A link can still expose its old associated sheet while the href mutation
  // has started a replacement request. That stale association must not open a
  // synchronous measurement window between settling the old watcher and
  // registering the new one.
  Object.defineProperty(pendingLink, 'sheet', { configurable: true, get() { return {}; } });
  pendingLink.setAttribute('href', 'https://fixture.invalid/new-pending.css');
  pending.mutate(pendingLink, 'href');
  pending.flush();
  assert.equal(pending.reads.style, 0, 'A replacement request stays gated during the href mutation');
  assert.equal(pending.reads.rect, 0, 'The old sheet association must not force geometry before replacement load');
  pending.event('load', 'document', pendingLink);
  pending.flush();
  assert.ok(pending.reads.style > 0, 'Measurements resume when the replacement stylesheet settles');

  const loaded = fixture({ viewportContent: 'width=device-width,viewport-fit=cover' });
  loaded.context.document.readyState = 'interactive';
  const loadedLink = loaded.context.document.createElement('link');
  loadedLink.setAttribute('rel', 'stylesheet');
  loadedLink.setAttribute('href', 'https://fixture.invalid/loaded-old.css');
  Object.defineProperty(loadedLink, 'sheet', { configurable: true, get() { return {}; } });
  loaded.body.append(loadedLink);
  loaded.start();
  assert.ok(loaded.reads.style > 0, 'The already-loaded original sheet does not gate initial work');
  const styleReads = loaded.reads.style;
  const rectReads = loaded.reads.rect;
  loadedLink.setAttribute('href', 'https://fixture.invalid/loaded-new.css');
  loaded.mutate(loadedLink, 'href');
  loaded.flush();
  assert.equal(loaded.reads.style, styleReads, 'An href change before document complete waits for the replacement');
  assert.equal(loaded.reads.rect, rectReads, 'The replacement link is not treated as settled from the old sheet');
  loaded.event('load', 'document', loadedLink);
  loaded.flush();
  assert.ok(loaded.reads.style > styleReads, 'Replacement completion releases deferred work');
});

test('inserted and removed stylesheets refresh existing per-element header rules', () => {
  const f = fixture();
  const header = f.element('fixed', '64px', 'header');
  header.rect = { top: 64, left: 0, width: 200, height: 40, right: 200, bottom: 104 };
  f.start();
  const style = f.sheet([{ selector: 'header', declarations: { top: '0px' } }]);
  f.added(style); f.flush();
  assert.equal(f.computed(header).top, '32px');
  f.removed(style); f.flush();
  assert.equal(f.computed(header).top, '96px');
});

test('header mutation bursts have one worker, bounded reads and no idle polling', () => {
  const f = fixture();
  const header = f.element('fixed', '64px', 'header');
  header.rect = { top: 64, left: 0, width: 200, height: 40, right: 200, bottom: 104 };
  f.start();
  const before = { ...f.reads };
  const rules = f.ruleWrites();
  for (let index = 0; index < 100; index++) header.style.setProperty('top', `${index}px`);
  f.step();
  assert.deepEqual(f.reads, before, 'A burst only queues the current header state');
  assert.equal(f.timers.size, 1);
  f.flush();
  assert.equal(f.computed(header).top, '131px');
  assert.equal(f.reads.style, before.style + 1);
  assert.equal(f.ruleWrites(), rules + 1);

  const lastCheck = f.now();
  f.advance(10); header.style.setProperty('top', '0px'); f.step();
  f.advance(10); header.style.setProperty('top', '16px'); f.step();
  assert.equal(f.timers.size, 1);
  assert.equal([...f.timers.values()][0].at, lastCheck + 50, 'Later events cannot postpone the scheduled check');
  f.flush();
  assert.equal(f.computed(header).top, '48px');
  const idle = { reads: { ...f.reads }, rules: f.ruleWrites() };
  f.advance(10000); f.flush();
  assert.equal(f.timers.size, 0);
  assert.deepEqual({ reads: { ...f.reads }, rules: f.ruleWrites() }, idle);
});

test('pending header refresh does not delay an immediate semantic check', () => {
  const f = fixture();
  const header = f.element('fixed', '64px', 'header');
  header.rect = { top: 64, left: 0, width: 200, height: 40, right: 200, bottom: 104 };
  f.start();
  header.style.setProperty('top', '0px');
  f.flush();

  const lastCheck = f.now();
  header.style.setProperty('top', '16px');
  f.step();
  assert.equal([...f.timers.values()][0].at, lastCheck + 50);

  const addedHeader = f.element('fixed', '0px', 'header');
  f.added(addedHeader);
  assert.equal([...f.timers.values()][0].at, f.now(),
    'A new semantic header must run now while the cached header remains rate-limited');
  f.flush();
  assert.equal(f.computed(header).top, '48px');
  assert.equal(f.computed(addedHeader).top, '32px');
});

test('readiness, reserved late semantic seed, trusted discovery and nested scroll cancellation stay bounded', () => {
  const ready = fixture(); const root = ready.context.document.documentElement;
  ready.context.document.documentElement = null; ready.context.document.body = null; ready.start();
  ready.context.document.documentElement = root; ready.context.document.body = ready.body;
  const header = ready.element('fixed', '0px'); ready.event('DOMContentLoaded'); ready.flush();
  assert.equal(ready.computed(header).top, '32px');
  const full = fixture(); const roots = Array.from({ length: 16 }, () => full.element('fixed', '0px'));
  full.start(false); full.event('click'); for (const node of roots) full.mutate(node, 'class'); full.flush();
  assert.ok(roots.every((node) => full.computed(node).top === '32px'));
  const streamed = fixture(); streamed.context.document.readyState = 'loading';
  for (let index = 0; index < 600; index++) streamed.element('static', 'auto');
  const nav = streamed.element('sticky', '0px', 'nav'); nav.hidden = true;
  const fallback = streamed.element('sticky', '0px');
  const fallbackHeader = streamed.element('static', 'auto', 'header');
  streamed.body.children.splice(streamed.body.children.indexOf(fallbackHeader), 1); fallback.append(fallbackHeader);
  streamed.start(); assert.equal(streamed.reads.selector, 0);
  fallback.remove(); fallbackHeader.isConnected = false;
  const wrapper = streamed.element('sticky', '0px');
  const semantic = streamed.element('static', 'auto', 'header');
  streamed.body.children.splice(streamed.body.children.indexOf(semantic), 1); wrapper.append(semantic);
  streamed.context.document.readyState = 'interactive'; streamed.event('DOMContentLoaded'); streamed.flush();
  assert.equal(streamed.reads.selector, 1, 'Semantic discovery starts after parsing, not final subresource load');
  streamed.context.document.readyState = 'complete'; streamed.event('load', 'window'); streamed.flush();
  assert.equal(streamed.computed(wrapper).top, '32px');
  assert.equal(streamed.computed(nav).top, '32px');
  assert.equal(streamed.reads.selector, 2);
  streamed.event('load', 'window'); streamed.flush(); assert.equal(streamed.reads.selector, 3);
  const f = fixture(); const late = f.element('static', 'auto'); f.start();
  Object.assign(late.computed, { position: 'fixed', top: '0px' });
  f.mutate(late, 'class'); f.flush(); assert.equal(f.computed(late).top, '0px');
  f.event('click'); f.mutate(late, 'class'); f.flush(); assert.equal(f.computed(late).top, '32px');
  const added = f.element('sticky', '8px'); f.added(added); f.flush(); assert.equal(f.computed(added).top, '40px');
  const resized = f.element('fixed', '80px'); f.event('resize'); f.flush(); assert.equal(f.computed(resized).top, '112px');
  f.configure({ recheckOnResize: false }); const noResize = f.element('fixed', '0px');
  f.event('resize'); f.flush(); assert.equal(f.computed(noResize).top, '0px');
  const before = { reads: { ...f.reads }, writes: f.writes(), rules: f.ruleWrites() };
  const capture = f.registrations.find((entry) => entry.target === 'document' && entry.type === 'scroll');
  assert.equal(capture.options.capture, true); assert.equal(capture.options.passive, true);
  for (const target of ['document', 'window']) { f.event('scroll', target); f.flush(); }
  assert.deepEqual(
    { style: f.reads.style, rect: f.reads.rect, writes: f.writes(), rules: f.ruleWrites() },
    { style: before.reads.style, rect: before.reads.rect, writes: before.writes, rules: before.rules },
  );
  assert.equal(f.reads.selector, before.reads.selector, 'Quiet scroll checks use cached candidates');
});

test('full selector rules protect passive class activation and new matching nodes without double ownership', () => {
  const f = fixture();
  f.sheet([{ selector: '#latent.persistent-header', declarations: { position: 'fixed', top: '8px' }, important: true },
    { selector: '#new-latent.persistent-header', declarations: { position: 'sticky', top: '0px' }, important: true }]);
  const latent = f.element('static', 'auto'); latent.id = 'latent';
  const ordinary = f.element('fixed', '80px');
  f.start();
  const before = { reads: { ...f.reads }, writes: f.writes(), rules: f.ruleWrites() };
  latent.classes = ['persistent-header'];
  const added = f.element('static', 'auto'); added.id = 'new-latent'; added.classes = ['persistent-header'];
  f.event('scroll'); f.mutate(latent, 'class'); f.added(added); f.flush();
  assert.deepEqual(
    { style: f.reads.style, rect: f.reads.rect, writes: f.writes(), rules: f.ruleWrites() },
    { style: before.reads.style + 2, rect: before.reads.rect, writes: before.writes, rules: before.rules },
    'Changed and added selector targets each get one author-top check; scroll does no broad repair',
  );
  assert.equal(f.reads.selector, before.reads.selector, 'Scroll does not restart semantic discovery');
  assert.equal(f.computed(latent).top, '40px'); assert.equal(f.computed(added).top, '32px');
  assert.equal(latent.style.getPropertyValue('top'), '');
  assert.equal(f.computed(ordinary).top, '112px', 'Unmatched DOM protection remains');
  for (let repeat = 0; repeat < 3; repeat++) { f.event('resize'); f.flush(); }
  assert.equal(f.computed(latent).top, '40px'); assert.equal(f.computed(added).top, '32px');
  f.configure({ cssSafeAreaTopInsetPx: 48 }); assert.equal(f.computed(latent).top, '24px');
  f.configure({ enabled: false }); assert.equal(f.computed(latent).top, '8px'); assert.equal(f.computed(added).top, '0px');

  const early = fixture(); early.context.document.readyState = 'loading';
  early.sheet([{ selector: '#existing.sticky', declarations: { position: 'sticky', top: '8px' } }]);
  const existing = early.element('static', 'auto'); existing.id = 'existing'; existing.classes = ['sticky'];
  early.start(); assert.equal(early.computed(existing).top, '8px', 'Parser-time bootstrap protects body without traversing partial DOM');
  early.context.document.readyState = 'interactive'; early.event('DOMContentLoaded'); early.flush();
  assert.equal(early.computed(existing).top, '40px');
  early.context.document.readyState = 'complete'; early.event('load', 'window'); early.flush();
  assert.equal(early.computed(existing).top, '40px', 'Load scan replaces earlier DOM ownership, not 72px');
  assert.equal(existing.attributes.size, 0, 'CSS ownership releases any obsolete initial DOM top marker');
  assert.equal(early.computed(early.body).paddingTop, '32px');

  const priority = fixture();
  priority.sheet([{ selector: '#priority.fixed', declarations: { position: 'fixed', top: '100px' }, important: true },
    { selector: '#priority.fixed', declarations: { position: 'fixed', top: '0px' } },
    { selector: '#later.fixed', declarations: { position: 'fixed', top: '8px' } },
    { selector: '#later.fixed', declarations: { position: 'fixed', top: '20px' }, important: true },
    { selector: '#same.fixed', declarations: { position: 'fixed', top: '8px' }, important: true },
    { selector: '#same.fixed', declarations: { position: 'fixed', top: '20px' }, important: true }]);
  const prior = priority.element('static', 'auto'); prior.id = 'priority'; prior.classes = ['fixed'];
  const later = priority.element('static', 'auto'); later.id = 'later'; later.classes = ['fixed'];
  const same = priority.element('static', 'auto'); same.id = 'same'; same.classes = ['fixed'];
  priority.start();
  assert.equal(priority.computed(prior).top, '132px', 'Later normal duplicate cannot replace earlier source important');
  assert.equal(priority.computed(later).top, '52px', 'Later source important wins');
  assert.equal(priority.computed(same).top, '52px', 'Same-priority duplicates preserve source order');
});

test('passive fixed ID/class anchor outranks ordinary static ID defaults without DOM work', () => {
  const defaults = { selector: '#latent, #other', declarations: { position: 'static', top: 'auto', display: 'none' } };
  const anchor = { selector: '#latent.active',
    declarations: { position: 'fixed', top: '0px', display: 'block' } };
  for (const important of [false, true]) {
    const f = fixture();
    f.sheet([defaults]);
    f.sheet([{ ...anchor, important }]);
    const latent = f.element('static', 'auto'); latent.id = 'latent';
    f.start();
    assert.equal(f.computed(latent).top, 'auto');
    const reads = { ...f.reads };
    latent.classes = ['active'];
    assert.equal(f.computed(latent).top, '32px', 'CSS applies in the same frame, before any observer');
    assert.deepEqual(f.reads, reads);
    const later = f.element('static', 'auto'); later.id = 'latent'; later.classes = ['active'];
    assert.equal(f.computed(later).top, '32px');
    f.configure({ enabled: false });
    assert.equal(f.computed(latent).top, '0px');
  }

  for (const extra of [
    { ...defaults, important: true },
    { selector: defaults.selector, declarations: { position: 'relative', top: '60px' }, important: true },
    { selector: defaults.selector, declarations: { position: 'static', top: 'auto', bottom: '0px' } },
    { selector: defaults.selector, declarations: { position: 'static', top: 'auto', 'inset-inline-start': '0px' } },
    { type: 4, children: [defaults] },
    { type: 0, children: [defaults] }, // Gecko reports CSSLayerBlockRule using UNKNOWN_RULE.
  ]) {
    for (const rules of [[extra, defaults], [defaults, extra]]) {
      for (const separateSheet of [false, true]) {
        const f = fixture();
        f.sheet(separateSheet ? [rules[0]] : [...rules, anchor]);
        if (separateSheet) f.sheet([rules[1], anchor]);
        f.start();
        const latent = f.element('static', 'auto'); latent.id = 'latent'; latent.classes = ['active'];
        assert.notEqual(f.computed(latent).top, '32px', 'Real or ambiguous overrides keep their exclusion');
      }
    }
  }
});

test('standalone logical inline inset disables only the new static-ID exception', () => {
  const f = fixture();
  f.sheet([{ selector: '#latent', declarations: { position: 'static', top: 'auto' } },
    { selector: '#latent.active', declarations: { position: 'fixed', top: '0px' } },
    { selector: '.unrelated', declarations: { position: 'fixed', top: '4px' } }]);
  f.sheet([{ selector: '.vertical-align', declarations: { 'inset-inline-start': '17px' }, important: true }]);
  f.start();
  const latent = f.element('static', 'auto'); latent.id = 'latent'; latent.classes = ['active', 'vertical-align'];
  const existing = f.element('static', 'auto'); existing.classes = ['unrelated'];
  assert.equal(f.computed(latent).top, '0px', 'Keep the old exclusion so a physical top clone cannot replace a logical one');
  assert.equal(f.computed(existing).top, '36px', 'Do not change eligibility of existing safe-area clones');
});

test('split top declarations use resolved author layout instead of a stale selector clone', () => {
  for (const separateSheet of [false, true]) {
    const f = fixture();
    const initial = { selector: '.control', declarations: { position: 'fixed', top: '0px' } };
    const override = { selector: '.control', declarations: { top: '60px' } };
    f.sheet(separateSheet ? [initial] : [initial, override]);
    if (separateSheet) f.sheet([override]);
    const control = f.element('static', 'auto'); control.classes = ['control'];
    assert.equal(f.computed(control).top, '60px');
    f.start();
    assert.equal(f.computed(control).top, '92px');
    assert.equal(f.diagnostics().cssRulesApplied, 0, 'Split declarations stay on the bounded DOM path');
    f.configure({ enabled: false });
    assert.equal(f.computed(control).top, '60px');
  }
});

test('selector conflicts preserve author specificity, importance and position changes', () => {
  const cases = [
    { name: 'more specific split top', definitions: [
      { selector: '#control', declarations: { top: '60px' } },
      { selector: '.control', declarations: { position: 'fixed', top: '0px' } },
    ], position: 'fixed', before: '60px', after: '92px' },
    { name: 'important class beats normal ID', definitions: [
      { selector: '.control', declarations: { position: 'fixed', top: '8px' }, important: true },
      { selector: '#control', declarations: { position: 'fixed', top: '60px' } },
    ], position: 'fixed', before: '8px', after: '40px' },
    { name: 'relative position overrides fixed class', definitions: [
      { selector: '.control', declarations: { position: 'fixed', top: '0px' } },
      { selector: '#control', declarations: { position: 'relative', top: '60px' } },
    ], position: 'relative', before: '60px', after: '60px' },
    { name: 'same-selector relative position', definitions: [
      { selector: '.control', declarations: { position: 'fixed', top: '0px' } },
      { selector: '.control', declarations: { position: 'relative' } },
    ], position: 'relative', before: '0px', after: '0px' },
  ];
  for (const entry of cases) {
    const f = fixture(); f.sheet(entry.definitions);
    const control = f.element('static', 'auto'); control.id = 'control'; control.classes = ['control'];
    assert.equal(f.computed(control).top, entry.before, entry.name);
    f.start();
    assert.equal(f.computed(control).position, entry.position, entry.name);
    assert.equal(f.computed(control).top, entry.after, entry.name);
    f.configure({ enabled: false });
    assert.equal(f.computed(control).top, entry.before, entry.name);
  }
});

test('passive conflicting selector states keep authored geometry outside DOM discovery', () => {
  const f = fixture();
  f.sheet([
    { selector: '.control', declarations: { position: 'fixed', top: '0px' } },
    { selector: '.control.shifted', declarations: { top: '60px' } },
  ]);
  const control = f.element('static', 'auto');
  f.start();
  control.classes = ['control'];
  assert.equal(f.computed(control).top, '32px');
  control.classes = ['control', 'shifted'];
  assert.equal(f.computed(control).top, '60px', 'No stale important clone masks an unvisited state');
  control.classes = ['control'];
  assert.equal(f.computed(control).top, '32px');
});

test('late conflicting sources release stale clones and source removal restores safe protection', () => {
  const f = fixture();
  f.sheet([{ selector: '.control', declarations: { position: 'fixed', top: '0px' } }]);
  const control = f.element('static', 'auto'); control.classes = ['control'];
  f.start(); assert.equal(f.computed(control).top, '32px');
  const override = f.sheet([{ selector: '.control', declarations: { top: '60px' } }]);
  f.added(override); f.flush();
  assert.equal(f.computed(control).top, '60px', 'A late split declaration cannot retain the stale 32px clone');
  f.removed(override); f.flush();
  assert.equal(f.computed(control).top, '32px');

  const pseudo = fixture();
  pseudo.sheet([
    { selector: '.control::before', declarations: { position: 'fixed', top: '0px' } },
    { selector: '#control::before', declarations: { top: '60px' } },
  ]);
  pseudo.start();
  assert.equal(pseudo.diagnostics().cssRulesApplied, 0, 'Pseudo-element conflicts cannot use element-match exclusions');
});

test('conflict inventory outlives the output cap and grouped overrides exclude only affected matches', () => {
  const capped = fixture(); capped.config.maxInitialElements = 64;
  capped.sheet([
    { selector: '.control', declarations: { position: 'fixed', top: '0px' } },
    ...Array.from({ length: 70 }, (_, index) => ({ selector: `#spare${index}`, declarations: { position: 'relative' } })),
    { selector: '#control', declarations: { top: '60px' } },
  ]);
  const control = capped.element('static', 'auto'); control.id = 'control'; control.classes = ['control'];
  capped.start();
  assert.equal(capped.computed(control).top, '92px', 'Protection-rule cap cannot truncate later conflict information');

  for (const type of [4, 12]) {
    const f = fixture();
    f.sheet([
      { selector: '.control', declarations: { position: 'fixed', top: '0px' } },
      { selector: '.other', declarations: { position: 'fixed', top: '8px' } },
      { type, children: [{ selector: '#control', declarations: { top: '60px' } }] },
    ]);
    const affected = f.element('static', 'auto'); affected.id = 'control'; affected.classes = ['control'];
    const unrelated = f.element('static', 'auto');
    assert.equal(f.computed(affected).top, '60px');
    f.start();
    assert.equal(f.computed(affected).top, '92px');
    unrelated.classes = ['other'];
    assert.equal(f.computed(unrelated).top, '40px', 'Grouping does not disable unrelated passive selector protection');
  }

  const nested = fixture();
  nested.sheet([{ selector: '.control', declarations: { position: 'fixed', top: '0px' }, nested: true }]);
  nested.start();
  assert.equal(nested.diagnostics().cssRulesApplied, 0, 'Unresolved CSS nesting cannot be mistaken for complete conflict information');
});

test('selector scan skips unsupported and inaccessible contexts, consumes caps and never restarts on scroll', () => {
  const f = fixture();
  const declarations = { position: 'fixed', top: '0px' };
  f.sheet([{ selector: '#valid.future', declarations, important: true }]);
  f.sheet([{ selector: '#disabled.future', declarations }], { disabled: true });
  f.sheet([{ selector: '#media.future', declarations }], { media: { mediaText: '(min-width: 600px)' } });
  f.sheet([{ type: 4, selector: '#group.future', declarations },
    { type: 3, selector: '#import.future', declarations },
    { selector: '#auto.future', declarations: { position: 'fixed', top: 'auto' } },
    { selector: '#percent.future', declarations: { position: 'fixed', top: '10%' } }]);
  const inaccessible = f.sheet([]);
  Object.defineProperty(inaccessible.sheet, 'cssRules', { get() { throw Object.assign(new Error('Blocked'), { name: 'SecurityError' }); } });
  const nodes = ['valid', 'disabled', 'media', 'group', 'import', 'nested', 'auto', 'percent'].map((id) => {
    const element = f.element('static', 'auto'); element.id = id; return element;
  });
  f.start();
  for (const node of nodes) node.classes = ['future'];
  const own = f.sheets.find((node) => node !== inaccessible && node.sheet.cssRules.some((rule) => rule.selectorText.startsWith('#valid.future') && rule.style.getPropertyPriority('top') === 'important') && node.parentElement?.localName === 'html');
  assert.equal(f.computed(nodes[0]).top, '32px');
  assert.ok(!own.sheet.cssRules.some((rule) => /^#(?:disabled|media|group|import|nested|auto|percent)/.test(rule.selectorText)));
  const count = own.sheet.cssRules.length;
  f.event('load', 'window'); f.event('scroll'); f.flush(); assert.equal(own.sheet.cssRules.length, count);

  const capped = fixture(); capped.config.maxInitialElements = 64;
  capped.sheet([...Array.from({ length: 4100 }, () => ({ type: 7 })), { selector: '#late.future', declarations }]);
  const late = capped.element('static', 'auto'); late.id = 'late'; capped.start(); late.classes = ['future'];
  assert.equal(capped.computed(late).top, '0px', 'Unsupported rules consume the independent per-source cap');
  capped.event('scroll'); capped.flush(); assert.equal(capped.computed(late).top, '0px', 'No scroll continuation after partial scan');

  const reserved = fixture();
  reserved.config.maxInitialElements = 64;
  reserved.sheet(Array.from({ length: 512 }, () => ({ selector: '#reserved.future', declarations })));
  reserved.start();
  assert.equal(reserved.computed(reserved.body).paddingTop, '32px', 'Selector duplicates cannot exhaust the body protection slot');
  const reservedLayers = reserved.sheets.filter((node) => node.isConnected && node.parentElement?.localName === 'html');
  assert.equal(reservedLayers.flatMap((node) => node.sheet.cssRules).filter((rule) => rule.selectorText.startsWith('#reserved.future')).length, 1);
  assert.equal(reservedLayers.flatMap((node) => node.sheet.cssRules).length, 2, 'Duplicate source rules use one clone and retain body protection');
});

test('late CSS sources and revisions are protected outside click gate with one cooldown worker', () => {
  const f = fixture(); f.start();
  const before = { ...f.reads }; const began = f.now();
  const style = f.sheet([{ selector: '#late.fixed', declarations: { position: 'fixed', top: '8px' }, important: true }]);
  const late = f.element('static', 'auto'); late.id = 'late'; late.classes = ['fixed'];
  f.added(style); f.flush();
  assert.equal(f.now() - began, 500); assert.equal(f.computed(late).top, '40px');
  assert.deepEqual(f.reads, before, 'CSS source events do not read computed style or geometry');
  style.sheet.cssRules[0].style.setProperty('top', '24px', 'important');
  const updateAt = f.now();
  for (let repeat = 0; repeat < 100; repeat++) f.textChanged(style);
  f.flush(); assert.equal(f.now() - updateAt, 500);
  assert.equal(f.computed(late).top, '56px', 'Revision replaces original top, not an inset-adjusted value');
  assert.equal(f.diagnostics().cssRulesApplied, 1);

  const link = f.sheet([{ selector: '#link.sticky', declarations: { position: 'sticky', top: '20px' } }]);
  link.localName = 'link';
  link.setAttribute('rel', 'stylesheet');
  const linked = f.element('static', 'auto'); linked.id = 'link'; linked.classes = ['sticky'];
  f.added(link); f.event('load', 'document', link); f.flush(); assert.equal(f.computed(linked).top, '52px');
  link.sheet.disabled = true; f.mutate(link, 'disabled'); f.flush();
  assert.equal(f.computed(linked).top, 'auto', 'Disabled sheet drops its stale protection');
  link.sheet.disabled = false; f.mutate(link, 'disabled'); f.flush(); assert.equal(f.computed(linked).top, '52px');
  link.setAttribute('rel', 'preload'); f.mutate(link, 'rel'); f.flush(); assert.equal(f.computed(linked).top, '20px');
  link.setAttribute('rel', 'stylesheet'); f.mutate(link, 'rel'); f.flush(); assert.equal(f.computed(linked).top, '52px');
  link.setAttribute('media', '(min-width: 900px)'); f.mutate(link, 'media'); f.flush(); assert.equal(f.computed(linked).top, 'auto');
  link.removeAttribute('media'); f.mutate(link, 'media'); f.flush(); assert.equal(f.computed(linked).top, '52px');
  const linkedSheet = link.sheet;
  link.setAttribute('rel', 'preload'); link.sheet = null; f.mutate(link, 'rel'); f.flush();
  assert.equal(f.diagnostics().cssRulesApplied, 1, 'Connected link with no active stylesheet drops stale clone');
  link.setAttribute('rel', 'stylesheet'); link.sheet = linkedSheet; f.event('load', 'document', link); f.flush();
  assert.equal(f.computed(linked).top, '52px');
  const own = f.sheets.filter((node) => node.isConnected && node.parentElement?.localName === 'html');
  const visited = f.diagnostics().cssRulesVisited;
  for (const node of own) { f.added(node); f.textChanged(node); f.mutate(node, 'media'); }
  f.flush(); assert.equal(f.diagnostics().cssRulesVisited, visited, 'Own CSS sources never loop');
  f.removed(style); f.flush(); assert.equal(f.computed(late).top, 'auto');
  f.configure({ cssSafeAreaTopInsetPx: 48 }); assert.equal(f.computed(linked).top, '36px');
  f.configure({ enabled: false }); assert.equal(f.computed(linked).top, '20px');
  assert.equal(f.diagnostics().active, false); assert.equal(f.diagnostics().cssRulesApplied, 0);
});

test('source order, late own-sheet placement and cancelled staging preserve complete protection', () => {
  const f = fixture();
  f.config.maxElementsPerBatch = 4;
  const first = f.sheet([{ selector: '#same.fixed', declarations: { position: 'fixed', top: '8px' }, important: true }]);
  f.sheet([{ selector: '#same.fixed', declarations: { position: 'fixed', top: '20px' }, important: true }]);
  const node = f.element('static', 'auto'); node.id = 'same'; node.classes = ['fixed']; f.start();
  first.sheet.cssRules[0].style.setProperty('top', '24px', 'important'); f.textChanged(first); f.flush();
  assert.equal(f.computed(node).top, '52px', 'Updating earlier sheet does not change its order');
  const late = f.sheet([{ selector: '#same.fixed', declarations: { position: 'fixed', top: '30px' }, important: true }]);
  f.body.children.splice(f.body.children.indexOf(late), 1); f.context.document.documentElement.append(late);
  f.added(late); f.flush(); assert.equal(f.computed(node).top, '62px', 'New protection sheet commits after late author stylesheet');
  late.sheet.cssRules[0].style.setProperty('top', '100px', 'important'); f.textChanged(late);
  f.step(); f.step(); // Advance cooldown and candidate collection, but not commit.
  f.event('scroll'); f.flush();
  assert.equal(f.computed(node).top, '62px', 'Scroll cancellation leaves the last complete protection intact');
  assert.equal(f.diagnostics().cssScrollCancellations, 1);
  const visited = f.diagnostics().cssRulesVisited;
  for (let repeat = 0; repeat < 100; repeat++) { f.event('scroll'); f.flush(); }
  assert.equal(f.diagnostics().cssRulesVisited, visited, 'No scroll-stop or scroll-driven source resumption');
});

test('independent progressive source budgets reach past sixteen sheets and report inaccessible sources', () => {
  const f = fixture(); f.config.maxInitialElements = 64;
  for (let index = 0; index < 20; index++) f.sheet([{ type: 7 }]);
  f.sheet([...Array.from({ length: 600 }, () => ({ type: 7 })),
    { selector: '#beyond.fixed', declarations: { position: 'fixed', top: '8px' } }]);
  const node = f.element('static', 'auto'); node.id = 'beyond'; f.start(); node.classes = ['fixed'];
  assert.equal(f.computed(node).top, '40px', 'CSS discovery is independent of initial DOM cap');
  const inaccessible = f.sheet([]);
  Object.defineProperty(inaccessible.sheet, 'cssRules', { get() { throw Object.assign(new Error('Blocked'), { name: 'SecurityError' }); } });
  f.added(inaccessible); f.flush(); assert.equal(f.diagnostics().cssSecurityErrors, 1);
  assert.ok(f.diagnostics().cssUnsupportedRules >= 620);
  assert.equal(f.reads.rect, 0);
});

test('replaced sheet identities retain last protection through cooldown and committed reconciliation cancellation', () => {
  const f = fixture(); f.config.maxElementsPerBatch = 4;
  const style = f.sheet([{ selector: '#replacement.fixed', declarations: { position: 'fixed', top: '8px' }, important: true }]);
  const node = f.element('static', 'auto'); node.id = 'replacement'; node.classes = ['fixed'];
  for (let index = 0; index < 50; index++) f.element('fixed', '80px');
  f.start();
  const temporary = f.sheet([{ selector: '#replacement.fixed', declarations: { position: 'fixed', top: '24px' }, important: true }]);
  temporary.remove(); style.sheet = temporary.sheet; style.sheet.ownerNode = style;
  f.textChanged(style);
  assert.equal(f.computed(node).top, '40px', 'Identity invalidation does not immediately delete old protection');
  while (f.diagnostics().cssRulesVisited < 2) f.step();
  while (f.computed(node).top !== '56px') f.step();
  // Commit occurred, but fifty retained DOM protections still require bounded reconciliation.
  f.event('scroll'); f.flush(); assert.equal(f.computed(node).top, '56px', 'Cancellation after commit retains active selector sheet');
  f.textChanged(style); f.flush(); assert.equal(f.computed(node).top, '56px');
});

test('selector and navigation-lifetime source caps remain bounded and observable', () => {
  const f = fixture(); f.config.maxInitialElements = 64;
  f.sheet(Array.from({ length: 200 }, (_, index) => ({ selector: `#cap${index}.fixed`, declarations: { position: 'fixed', top: '0px' } })));
  f.start();
  assert.ok(f.diagnostics().cssRulesApplied > 0 && f.diagnostics().cssRulesApplied <= 63);
  assert.ok(f.diagnostics().cssBudgetHits > 0);
  const clonedSelectors = f.sheets.filter((node) => node.parentElement?.localName === 'html')
    .flatMap((node) => node.sheet.cssRules).filter((rule) => rule.selectorText.startsWith('#cap'));
  assert.ok(clonedSelectors.reduce((total, rule) => total + rule.selectorText.length + 2, 0) <= 32768,
    'Conflict exclusions share the existing selector-text budget');
  assert.equal(f.computed(f.body).paddingTop, '32px');
  const incomplete = fixture();
  incomplete.sheet(Array.from({ length: 300 }, (_, index) => ({ selector: `#cap${index}.fixed`, declarations: { position: 'fixed', top: '0px' } })));
  incomplete.start();
  assert.equal(incomplete.diagnostics().cssRulesApplied, 0, 'Truncated conflict inventory cannot prove any clone safe');
  assert.ok(incomplete.diagnostics().cssBudgetHits > 0);
  const capped = fixture();
  const style = capped.sheet([{ selector: '#event.fixed', declarations: { position: 'fixed', top: '0px' } }]);
  capped.start();
  for (let index = 0; index < 4200; index++) capped.textChanged(style);
  capped.flush(); assert.ok(capped.diagnostics().cssBudgetHits > 0);
  const visited = capped.diagnostics().cssRulesVisited;
  for (let index = 0; index < 100; index++) capped.textChanged(style);
  capped.flush(); assert.equal(capped.diagnostics().cssRulesVisited, visited, 'Lifetime event cap does not grant a fresh source budget');
});

test('Gecko media attribute reparsing retains staged CSS rules instead of empty STYLE text', () => {
  const broken = fixture({ reparseStyles: true, prototypeSource: source.replace(/^\s*build\.staging\.textContent = .*$/m, '') });
  broken.sheet([{ selector: '#gecko.fixed', declarations: { position: 'fixed', top: '8px' }, important: true }]);
  const uncovered = broken.element('static', 'auto'); uncovered.id = 'gecko'; uncovered.classes = ['fixed']; broken.start();
  assert.equal(broken.computed(uncovered).top, '8px', 'Former CSSOM-only activation loses cloned rules on media reparse');
  const f = fixture({ reparseStyles: true });
  f.sheet([{ selector: '#gecko.fixed', declarations: { position: 'fixed', top: '8px' }, important: true }]);
  const node = f.element('static', 'auto'); node.id = 'gecko'; node.classes = ['fixed'];
  f.start();
  assert.equal(f.computed(node).top, '40px', 'Media activation reparses canonical staged CSS, not empty text');
  const own = f.sheets.find((sheet) => sheet.isConnected && sheet.parentElement?.localName === 'html' && sheet.textContent);
  assert.match(own.textContent, /#gecko\.fixed(?::not\(:where\(\[data-candy-safe-area-[^\]]+\]\)\)){2} \{ top: 40px !important; \}/);
  assert.equal(own.sheet.cssRules.length, 1);
  f.event('scroll'); f.flush(); assert.equal(f.computed(node).top, '40px');
});

test('parser and interactive CSS sources are immediate while genuinely late sources retain cooldown', () => {
  const f = fixture(); f.context.document.readyState = 'loading'; f.start();
  const parser = f.sheet([{ selector: '#parser.fixed', declarations: { position: 'fixed', top: '8px' } }]);
  const node = f.element('static', 'auto'); node.id = 'parser'; node.classes = ['fixed'];
  f.added(parser); f.flush(); assert.equal(f.now(), 0); assert.equal(f.computed(node).top, '40px');
  f.context.document.readyState = 'interactive'; f.event('DOMContentLoaded'); f.flush();
  const initialLink = f.sheet([{ selector: '#initial-link.fixed', declarations: { position: 'fixed', top: '20px' } }]);
  initialLink.localName = 'link'; initialLink.setAttribute('rel', 'stylesheet');
  f.added(initialLink); f.event('load', 'document', initialLink); f.flush(); assert.equal(f.now(), 0);
  f.context.document.readyState = 'complete'; f.event('load', 'window'); f.flush();
  const late = f.sheet([{ selector: '#late-load.fixed', declarations: { position: 'fixed', top: '24px' } }]);
  f.added(late); f.flush(); assert.equal(f.now(), 500);

  const snapshot = fixture(); snapshot.start(false);
  const queued = snapshot.sheet([{ selector: '#snapshot.fixed', declarations: { position: 'fixed', top: '8px' } }]);
  snapshot.added(queued); snapshot.flush();
  assert.equal(snapshot.now(), 0, 'Initial snapshot shortens an already pending source deadline');
});

test('DOM header discovery interleaves with large progressive CSS sources before final load', () => {
  const f = fixture(); f.config.maxElementsPerBatch = 4; f.context.document.readyState = 'interactive';
  f.sheet(Array.from({ length: 4096 }, () => ({ type: 7 })));
  const header = f.element('sticky', '8px', 'header');
  f.start(false); f.step();
  assert.equal(f.computed(header).top, '40px', 'Bounded header job does not wait behind thousands of source rules');
  assert.ok(f.diagnostics().cssRulesVisited < 4096);
  f.flush(); assert.equal(f.context.document.readyState, 'interactive'); assert.equal(f.computed(header).top, '40px');
});

test('body bootstrap runs synchronously on arrival and preserves parser author padding at DOM readiness', () => {
  const f = fixture(); f.context.document.readyState = 'loading'; f.context.document.body = null;
  f.start(false);
  assert.equal(f.context.document.documentElement.style.getPropertyValue('--candy-safe-area-inset-top'), '32px');
  f.context.document.body = f.body; f.added(f.body);
  assert.equal(f.computed(f.body).paddingTop, '32px', 'Arrival protection does not wait for a timer or final load');
  f.body.computed.paddingTop = '100px';
  f.context.document.readyState = 'interactive'; f.event('DOMContentLoaded');
  assert.equal(f.computed(f.body).paddingTop, '100px', 'Own early padding is removed/read/replaced within readiness task');
  f.flush(); const before = { ...f.reads };
  f.event('load', 'window'); f.flush();
  assert.deepEqual(
    { style: f.reads.style, rect: f.reads.rect },
    { style: before.style, rect: before.rect },
    'Author padding recapture happens only once',
  );
  assert.equal(f.reads.selector, before.selector + 1);
  f.body.style.setProperty('padding-top', '120px'); f.flush(); f.configure({ enabled: false });
  assert.equal(f.computed(f.body).paddingTop, '120px', 'Disable exposes latest author inline padding');
  const existing = fixture(); existing.body.computed.paddingTop = '100px'; existing.start(false);
  assert.equal(existing.computed(existing.body).paddingTop, '100px', 'First configure protects an existing body synchronously');
});

function sideDrawerFixture({ tag = 'aside', padding = '0px', visible = false, cover = false } = {}) {
  const f = fixture({ viewportContent: cover ? 'viewport-fit=cover' : null });
  if (cover) f.body.style.setProperty('padding-top', 'env(safe-area-inset-top)');
  f.context.innerWidth = 412;
  const drawer = f.element('fixed', '0px', tag);
  Object.assign(drawer.computed, { bottom: '-60px', boxSizing: 'border-box', paddingTop: padding });
  const place = (open) => {
    drawer.rect = { top: 0, left: open ? 60 : 472, width: 352, height: 860,
      right: open ? 412 : 824, bottom: 860 };
    control.rect = { top: 0, left: open ? 75 : 487, width: 322, height: 60,
      right: open ? 397 : 809, bottom: 60 };
  };
  const skeleton = f.context.document.createElement('div');
  drawer.append(skeleton);
  for (let index = 0; index < 10; index++) {
    const hidden = f.context.document.createElement('a');
    hidden.rect = { top: 0, left: 0, width: 0, height: 0, right: 0, bottom: 0 };
    skeleton.append(hidden);
  }
  const header = f.context.document.createElement('div');
  header.computed.position = 'relative';
  drawer.append(header);
  const control = f.context.document.createElement('a');
  header.append(control);
  place(visible);
  const toggle = (open) => {
    const root = f.context.document.documentElement;
    const oldValue = root.getAttribute('class');
    root.setAttribute('class', open ? 'sidebar_open' : '');
    f.dispatchMutations([{ type: 'attributes', target: root, attributeName: 'class', oldValue }]);
  };
  const settle = (propertyName = 'right', target = drawer, type = 'transitionend') => {
    for (const callback of drawer.eventListeners.get(type) || []) callback({ target, propertyName });
  };
  return { ...f, drawer, control, place, toggle, settle };
}

test('checkbox navigation protects a sliding panel before the first link enters the viewport', () => {
  for (const cover of [false, true]) {
    const f = fixture({ viewportContent: cover ? 'viewport-fit=cover' : null });
    if (cover) f.body.style.setProperty('padding-top', 'env(safe-area-inset-top)');
    const nav = f.element('static', 'auto', 'nav');
    const toggle = nav.append(f.context.document.createElement('input'));
    toggle.type = 'checkbox';
    toggle.setAttribute('aria-haspopup', 'true');
    nav.append(f.context.document.createElement('label'));
    const panel = nav.append(f.context.document.createElement('div'));
    panel.computed = { position: 'fixed', top: '0px', bottom: '0px', boxSizing: 'border-box',
      overflowY: 'auto', visibility: 'hidden' };
    panel.rect = { top: 0, bottom: 800, left: -500, right: 0, width: 500, height: 800 };
    const link = panel.append(f.context.document.createElement('a'));
    link.rect = { top: -1, bottom: 43, left: -500, right: 0, width: 500, height: 44 };
    f.start();
    f.advance(4000);
    f.scrollTo(450);
    for (let opening = 0; opening < 2; opening++) {
      toggle.checked = true;
      panel.computed.visibility = 'visible';
      f.event('change', 'document', toggle);
      assert.equal(f.computed(panel).paddingTop, '33px');
      assert.equal(f.computed(panel).top, '0px');
      assert.equal(f.context.scrollY, 450);
      toggle.checked = false;
      panel.computed.visibility = 'hidden';
      f.event('change', 'document', toggle);
      f.flush();
      assert.equal(f.computed(panel).paddingTop, '0px');
    }
    assert.deepEqual(f.fallbacks, []);
  }
});

test('first header and body correction does not animate the page or finish unrelated transitions', () => {
  const f = fixture({ inspectVisibleContent: true });
  const header = f.element('fixed', '0px', 'header');
  const finished = [];
  for (const [element, name] of [[header, 'top'], [f.body, 'padding-top']]) {
    element.computed.transitionProperty = 'all';
    element.computed.transitionDuration = '0.5s';
    const old = { transitionProperty: name, finish: () => assert.fail('Existing transition') };
    const transform = { transitionProperty: 'transform', finish: () => assert.fail('Sideways motion') };
    const correction = { transitionProperty: name, finish: () => finished.push(name) };
    element.getAnimations = () => {
      const current = name === 'top' ? f.computed(header).top : f.computed(f.body).paddingTop;
      return current === '32px' ? [old, transform, correction] : [old];
    };
  }
  f.start(false);
  assert.equal(f.computed(header).top, '32px');
  assert.equal(f.computed(f.body).paddingTop, '32px');
  assert.deepEqual(finished, ['padding-top', 'top']);
  f.flush();
  assert.equal(finished.length, 2);
});

test('header changes do not sample animations on an entire sticky list', () => {
  const f = fixture();
  const header = f.element('fixed', '0px', 'header');
  const rows = Array.from({ length: 180 }, () => f.element('sticky', '0px'));
  let queries = 0;
  for (const row of rows) {
    row.computed.transitionProperty = 'all';
    row.computed.transitionDuration = '0.2s';
    row.getAnimations = () => { queries++; return []; };
  }
  f.start();
  assert.ok(queries > 0);
  queries = 0;
  header.classes = ['loaded'];
  header.computed.top = '12px';
  f.mutate(header, 'class');
  f.flush();
  assert.equal(f.computed(header).top, '44px');
  assert.equal(queries, 0);
});

test('side menu opens through ancestor class and keeps its full-bleed background', () => {
  const f = sideDrawerFixture();
  f.start();
  assert.equal(f.computed(f.drawer).paddingTop, '0px');
  f.place(true);
  f.toggle(true);
  f.flush();
  assert.equal(f.computed(f.drawer).paddingTop, '32px');
  assert.equal(f.computed(f.drawer).top, '0px');
  assert.equal(f.computed(f.drawer).bottom, '-60px');
  assert.equal(f.drawer.style.getPropertyValue('padding-top'), '');
  f.place(false);
  f.toggle(false);
  f.flush();
  assert.equal(f.computed(f.drawer).paddingTop, '0px');
});

test('expanded sidebar div clears the status bar and restores its top when closed', () => {
  for (const cover of [false, true]) {
    const f = sideDrawerFixture({ tag: 'div', cover });
    f.drawer.classes = ['sidebar'];
    f.drawer.setAttribute('data-expanded', 'false');
    f.drawer.computed.bottom = '0px';
    f.start();
    f.place(true);
    f.drawer.setAttribute('data-expanded', 'true');
    f.dispatchMutations([{ type: 'attributes', target: f.drawer, attributeName: 'data-expanded', oldValue: 'false' }]);
    f.settle('transform');
    f.flush();
    assert.equal(f.computed(f.drawer).top, '32px');
    assert.equal(f.computed(f.drawer).bottom, '0px');
    f.place(false);
    Object.assign(f.drawer.computed, { transform: 'matrix(1, 0, 0, 1, 412, 0)', visibility: 'hidden' });
    f.drawer.setAttribute('data-expanded', 'false');
    f.dispatchMutations([{ type: 'attributes', target: f.drawer, attributeName: 'data-expanded', oldValue: 'true' }]);
    f.flush();
    assert.equal(f.computed(f.drawer).top, '0px');
  }
});

test('sliding drawers protect the first row before it enters the viewport', () => {
  for (const boxSizing of ['border-box', 'content-box']) {
    const f = sideDrawerFixture();
    Object.assign(f.drawer.computed, { boxSizing, height: '800px', transform: 'matrix(1, 0, 0, 1, 412, 0)' });
    f.start();
    assert.equal(f.computed(f.drawer).paddingTop, '32px');
    f.place(true);
    f.drawer.computed.transform = 'none';
    f.toggle(true);
    f.settle('transform');
    f.flush();
    assert.equal(f.computed(f.drawer).paddingTop, '32px');
    assert.equal(f.computed(f.drawer).top, '0px');
    assert.equal(f.computed(f.drawer).maxHeight, boxSizing === 'content-box' ? 'calc(100% - 32px)' : undefined);
    assert.equal(f.fallbacks.length, 0);
  }
});

test('a clicked unmarked panel gets its inset when the slide starts, before hit testing can see it', () => {
  const f = sideDrawerFixture({ tag: 'div' });
  const button = f.element('static', 'auto', 'button');
  f.start();
  f.event('transitionrun', 'document', f.drawer, 'transform');
  assert.equal(f.computed(f.drawer).paddingTop, '0px');
  f.event('click', 'document', button);
  f.event('transitionrun', 'document', f.drawer, 'opacity');
  assert.equal(f.computed(f.drawer).paddingTop, '0px');
  f.event('transitionrun', 'document', f.drawer, 'transform');
  assert.equal(f.computed(f.drawer).paddingTop, '32px');
  f.place(true);
  f.settle('transform');
  f.flush();
  assert.equal(f.computed(f.drawer).paddingTop, '32px');
});

test('delayed side menu transition rechecks once after it enters the viewport', () => {
  const f = sideDrawerFixture();
  f.start();
  f.toggle(true);
  f.flush();
  assert.equal(f.computed(f.drawer).paddingTop, '0px', 'Drawer remains offscreen during transition delay');
  f.place(true);
  f.settle('right', f.control);
  f.settle('color');
  f.flush();
  assert.equal(f.computed(f.drawer).paddingTop, '0px');
  f.settle();
  f.flush();
  assert.equal(f.computed(f.drawer).paddingTop, '32px');
  const before = { ...f.reads };
  for (let index = 0; index < 100; index++) f.settle();
  f.flush();
  assert.deepEqual(f.reads, before, 'Repeated transition events do not request work');
});

test('side menu respects author inset and ignores arbitrary narrow panels', () => {
  for (const options of [{ padding: '40px', visible: true }, { tag: 'div', visible: true }]) {
    const f = sideDrawerFixture(options);
    f.start();
    assert.equal(f.computed(f.drawer).paddingTop, options.padding || '0px');
    assert.equal(f.computed(f.drawer).top, '0px');
  }
  const f = sideDrawerFixture({ visible: true });
  f.control.rect.top = 40;
  f.start();
  assert.equal(f.computed(f.drawer).paddingTop, '0px', 'Already safe menu controls need no extra inset');
});

test('side menu measurements remain idle on scroll and unrelated or unchanged mutations', () => {
  const f = sideDrawerFixture();
  const noise = f.element('static', 'auto');
  f.start();
  const before = { ...f.reads };
  for (let index = 0; index < 100; index++) {
    noise.setAttribute('class', `product-${index}`);
    f.mutate(noise, 'class');
    f.event('scroll');
  }
  f.flush();
  assert.deepEqual(f.reads, before);
  f.place(true);
  f.toggle(true);
  f.flush();
  const opened = { ...f.reads };
  const root = f.context.document.documentElement;
  for (let index = 0; index < 100; index++) {
    f.dispatchMutations([{ type: 'attributes', target: root, attributeName: 'class', oldValue: 'sidebar_open' }]);
  }
  f.flush();
  assert.deepEqual(f.reads, opened);
});

test('side menu listeners and padding release on removal or disabled policy', () => {
  for (const disable of [false, true]) {
    const f = sideDrawerFixture({ visible: true });
    f.start();
    assert.equal(f.computed(f.drawer).paddingTop, '32px');
    if (disable) f.configure({ enabled: false, revision: 2 });
    else f.removed(f.drawer);
    f.flush();
    assert.equal(f.drawer.eventListeners.get('transitionend')?.size, 0);
    assert.equal(f.drawer.eventListeners.get('transitioncancel')?.size, 0);
    assert.equal(f.computed(f.drawer).paddingTop, '0px');
    const before = { ...f.reads };
    f.settle();
    f.flush();
    assert.deepEqual(f.reads, before);
  }
});


test('otherwise safe cover page discovers an offscreen menu without enabling broad DOM work', () => {
  const f = sideDrawerFixture({ cover: true });
  const wrapper = f.element('static', 'auto');
  const earlier = f.context.document.createElement('div');
  wrapper.append(earlier);
  for (let index = 0; index < 80; index++) earlier.append(f.context.document.createElement('span'));
  wrapper.append(f.drawer);
  f.start();
  assert.equal(f.diagnostics().active, false);
  f.toggle(true);
  f.flush();
  f.place(true);
  f.settle();
  f.flush();
  assert.equal(f.computed(f.drawer).paddingTop, '32px');
  assert.equal(f.diagnostics().active, false);
  f.place(false);
  f.toggle(false);
  f.flush();
  assert.equal(f.computed(f.drawer).paddingTop, '0px');
});

test('changing ancestor classes cannot bypass the side menu measurement rate limit', () => {
  const f = sideDrawerFixture();
  f.start();
  f.place(true);
  f.toggle(true);
  f.flush();
  const root = f.context.document.documentElement;
  const before = { ...f.reads };
  for (let index = 0; index < 40; index++) {
    const oldValue = root.getAttribute('class');
    root.setAttribute('class', `sidebar_open scrolling-${index}`);
    f.dispatchMutations([{ type: 'attributes', target: root, attributeName: 'class', oldValue }]);
    f.runReady();
    f.advance(1);
  }
  assert.deepEqual(f.reads, before, 'No new measurement before the 50ms local deadline');
  f.flush();
  const after = { ...f.reads };
  assert.ok(after.style > before.style, 'Last changed state receives a deferred check');
  f.advance(1000);
  f.runReady();
  assert.deepEqual(f.reads, after, 'No recurring polling after the check');
});

test('semantic full-screen modal becoming a side menu releases top before adding content padding', () => {
  const f = sideDrawerFixture({ visible: true });
  f.drawer.computed.bottom = '0px';
  f.drawer.rect = { top: 0, left: 0, width: 412, height: 800, right: 412, bottom: 800 };
  f.start();
  assert.equal(f.computed(f.drawer).top, '32px');
  f.place(true);
  f.toggle(true);
  f.flush();
  assert.equal(f.computed(f.drawer).top, '0px');
  assert.equal(f.computed(f.drawer).paddingTop, '32px');
});


test('side menu cache stays capped and detached candidates free a slot without measurements', () => {
  const f = sideDrawerFixture();
  const drawers = [f.drawer];
  for (let index = 0; index < 12; index++) {
    const drawer = f.element('fixed', '0px', 'aside');
    drawer.computed = { ...f.drawer.computed };
    drawer.rect = { ...f.drawer.rect };
    drawers.push(drawer);
  }
  f.start();
  const tracked = drawers.filter((drawer) => drawer.eventListeners.get('transitionend')?.size);
  assert.equal(tracked.length, 8);
  const before = { ...f.reads };
  f.removed(tracked[0]);
  f.flush();
  assert.deepEqual(f.reads, before);
  const replacement = f.element('fixed', '0px', 'aside');
  replacement.computed = { ...f.drawer.computed };
  replacement.rect = { ...f.drawer.rect };
  f.added(replacement);
  f.flush();
  assert.equal(replacement.eventListeners.get('transitionend')?.size, 1);
});

test('initially display-none side menu responds to ancestor reveal and empty hidden attributes', () => {
  const f = sideDrawerFixture();
  f.drawer.computed.display = 'none';
  f.drawer.rect = { top: 0, left: 0, width: 0, height: 0, right: 0, bottom: 0 };
  f.start();
  f.place(true);
  f.drawer.computed.display = 'block';
  f.toggle(true);
  f.flush();
  assert.equal(f.computed(f.drawer).paddingTop, '32px');
  for (let index = 0; index < 2; index++) {
    f.drawer.computed.display = 'none';
    f.drawer.setAttribute('hidden', '');
    f.dispatchMutations([{ type: 'attributes', target: f.drawer, attributeName: 'hidden', oldValue: null }]);
    f.flush();
    assert.equal(f.computed(f.drawer).paddingTop, '0px');
    f.drawer.computed.display = 'block';
    f.drawer.removeAttribute('hidden');
    f.dispatchMutations([{ type: 'attributes', target: f.drawer, attributeName: 'hidden', oldValue: '' }]);
    f.flush();
    assert.equal(f.computed(f.drawer).paddingTop, '32px');
  }
});

test('side menu padding releases in DOM fullscreen and returns afterwards', () => {
  const f = sideDrawerFixture({ visible: true });
  f.start();
  assert.equal(f.computed(f.drawer).paddingTop, '32px');
  f.context.document.fullscreenElement = f.drawer;
  f.event('fullscreenchange');
  f.flush();
  assert.equal(f.computed(f.drawer).paddingTop, '0px');
  f.context.document.fullscreenElement = null;
  f.event('fullscreenchange');
  f.flush();
  assert.equal(f.computed(f.drawer).paddingTop, '32px');
});


test('pending side menu check survives scroll cancellation without starting new scroll work', () => {
  const f = sideDrawerFixture();
  f.start();
  f.place(true);
  f.toggle(true);
  f.event('scroll');
  f.flush();
  assert.equal(f.computed(f.drawer).paddingTop, '32px');
  const before = { ...f.reads };
  for (let index = 0; index < 100; index++) f.event('scroll');
  f.flush();
  assert.deepEqual(f.reads, before);
});


test('document-start cover policy seeds parser-created menus once at DOM readiness', () => {
  const f = sideDrawerFixture({ cover: true });
  f.context.document.readyState = 'loading';
  f.context.document.documentElement.children.splice(f.context.document.documentElement.children.indexOf(f.body), 1);
  f.context.document.body = null;
  f.start();
  f.context.document.body = f.body;
  f.context.document.documentElement.append(f.body);
  f.context.document.readyState = 'interactive';
  f.event('DOMContentLoaded');
  f.flush();
  assert.equal(f.diagnostics().active, false);
  assert.equal(f.drawer.eventListeners.get('transitionend')?.size, 1);
  f.place(true);
  f.toggle(true);
  f.flush();
  assert.equal(f.computed(f.drawer).paddingTop, '32px');
  const before = f.drawer.eventListeners.get('transitionend').size;
  f.context.document.readyState = 'complete';
  f.event('load', 'window');
  f.flush();
  assert.equal(f.drawer.eventListeners.get('transitionend').size, before);
});

test('route changes retain the live body and header offsets without a frame at zero', () => {
  const f = fixture();
  const header = f.element('sticky', '0px', 'header');
  f.start();
  f.config.navigationGeneration++;
  f.config.revision++;
  f.context.__candyConfigureCssSafeArea();
  assert.equal(f.computed(f.body).paddingTop, '32px');
  assert.equal(f.computed(header).top, '32px');
  f.flush();
  assert.equal(f.computed(header).top, '32px');
  f.configure({ cssSafeAreaTopInsetPx: 0 });
  assert.equal(f.computed(f.body).paddingTop, '0px');
  assert.equal(f.computed(header).top, '0px');
});

test('a document-start script before the root protects the parsed body by the first frame', () => {
  const f = fixture({ simulateAnimationFrames: true, inspectVisibleContent: true });
  const document = f.context.document;
  const root = document.documentElement;
  document.readyState = 'loading';
  document.documentElement = null;
  document.body = null;
  f.start();
  document.documentElement = root;
  document.body = f.body;
  f.frame();
  assert.equal(f.computed(f.body).paddingTop, '32px');
  document.readyState = 'interactive';
  f.event('DOMContentLoaded');
  f.flush();
  assert.equal(f.computed(f.body).paddingTop, '32px');
});

test('parser insertions wait for the single initial DOM pass', () => {
  const f = fixture({ inspectVisibleContent: true });
  f.context.document.readyState = 'loading';
  f.start();
  const article = f.element('static', 'auto', 'article');
  for (let i = 0; i < 64; i++) article.append(f.context.document.createElement('p'));
  f.added(article);
  assert.equal(f.diagnostics().pendingJobCount, 0);
  const control = topControl(f);
  f.context.document.readyState = 'interactive';
  f.event('DOMContentLoaded');
  f.flush();
  assert.equal(f.computed(control).top, '32px');
});

test('native full-height dialog protects its absolute close button when opened late', () => {
  const f = fixture();
  const dialog = f.element('fixed', '0px', 'dialog');
  Object.assign(dialog.computed, { display: 'none', bottom: '0px', boxSizing: 'border-box' });
  dialog.rect = { top: 0, bottom: 0, left: 0, right: 0, height: 0, width: 0 };
  const button = dialog.append(f.context.document.createElement('button'));
  button.computed = { position: 'absolute', top: '12px' };
  f.start();
  f.advance(4000);
  dialog.computed.display = 'block';
  dialog.rect = { top: 0, left: 0, width: 800, height: 800, right: 800, bottom: 800 };
  dialog.setAttribute('open', '');
  f.mutate(dialog, 'open');
  f.runReady();
  assert.equal(f.computed(dialog).top, '32px');
  assert.equal(f.computed(button).top, '12px');
  dialog.removeAttribute('open');
  dialog.computed.display = 'none';
  dialog.rect.height = 0;
  f.mutate(dialog, 'open');
  f.flush();
  assert.equal(f.computed(dialog).top, '0px');
});

test('sticky rows in a fixed dialog scroller keep their own offsets', () => {
  const f = fixture();
  const dialog = f.element('fixed', '0px');
  dialog.role = 'dialog';
  dialog.computed.bottom = '0px';
  dialog.rect = { top: 0, left: 0, width: 800, height: 800, right: 800, bottom: 800 };
  const scroller = dialog.append(f.context.document.createElement('div'));
  scroller.computed.overflowY = 'auto';
  const head = scroller.append(f.context.document.createElement('header'));
  head.computed = { position: 'sticky', top: '0px' };
  const row = scroller.append(f.context.document.createElement('div'));
  row.id = 'subrow';
  f.sheet([{ selector: '#subrow', declarations: { position: 'sticky', top: '96px' } }]);
  f.start();
  assert.equal(f.computed(dialog).top, '32px');
  assert.equal(f.computed(head).top, '0px');
  assert.equal(f.computed(row).top, '96px');
  assert.deepEqual(f.fallbacks, []);
});

test('cover switching to author protection retains the root inset until Candy is disabled', () => {
  const f = fixture({ viewportContent: 'viewport-fit=cover' });
  const root = f.context.document.documentElement;
  const header = f.element('fixed', '0px', 'header');
  header.rect = { top: 0, bottom: 56, left: 0, right: 800, width: 800, height: 56 };
  f.start();
  assert.equal(f.diagnostics().active, true);
  header.computed.top = '32px';
  header.rect.top = 32;
  f.configure({ navigationGeneration: 2 });
  assert.equal(f.diagnostics().active, false);
  assert.equal(root.style.getPropertyValue('--candy-safe-area-inset-top'), '32px');
  f.configure({ cssSafeAreaTopInsetPx: 120 });
  assert.equal(root.style.getPropertyValue('--candy-safe-area-inset-top'), '40px');
  f.configure({ enabled: false });
  assert.equal(root.style.getPropertyValue('--candy-safe-area-inset-top'), '');
});

test('native overlap verification skips styles below the status bar', () => {
  const f = fixture({ inspectVisibleContent: true });
  for (let i = 0; i < 128; i++) {
    const row = f.element('static', 'auto', 'p');
    row.textContent = 'Article';
    row.rect = { top: 80, bottom: 120, left: 0, right: 800, width: 800, height: 40 };
  }
  f.start();
  assert.ok(f.reads.style < 150, 'Avoid a second computed-style pass over all rows');
  assert.deepEqual(f.fallbacks, []);
});

test('one burst of viewport resizes performs one delayed document pass', () => {
  const f = fixture();
  for (let i = 0; i < 64; i++) f.element('static', 'auto', 'p');
  f.start();
  const before = f.reads.style;
  for (let i = 0; i < 12; i++) {
    f.context.innerHeight -= 20;
    f.event('resize');
    f.runReady();
    f.advance(16);
  }
  assert.ok(f.reads.style - before < 64, 'Do not rescan the document during keyboard animation');
  f.flush();
  assert.ok(f.reads.style - before >= 64 && f.reads.style - before < 100);
});

test('each route recomputes reused fixed anchors and has room for replacement rows', () => {
  const f = fixture();
  f.config.maxInitialElements = 64;
  const anchor = f.element('fixed', '1px');
  f.start();
  for (let route = 2; route <= 5; route++) {
    anchor.computed.top = `${route * 10}px`;
    const rows = Array.from({ length: 24 }, () => f.element('sticky', '5px'));
    f.configure({ navigationGeneration: route });
    assert.equal(f.computed(anchor).top, `${route * 10 + 32}px`);
    for (const row of rows) {
      assert.equal(f.computed(row).top, '37px');
      f.removed(row);
    }
  }
});
