package dev.sk2andy.materialbrowser.browser

import java.io.Closeable
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketException
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicInteger

internal object EdgeToEdgeSiteMatrix {
    val requestedSites = listOf(
        Site("YouTube", Layout.Fixed, focusedSearch = true),
        Site("Google", Layout.Absolute, focusedSearch = true),
        Site("ESPN", Layout.Sticky),
        Site("New York Times", Layout.Flow),
        Site("CNN", Layout.Sticky),
        Site("Reddit", Layout.CoverWithoutSafeArea),
        Site("Facebook", Layout.Fixed),
        Site("IKEA", Layout.Sticky),
        Site("GitHub", Layout.Flow),
        Site("Discord", Layout.Fixed),
        Site("Instagram", Layout.CoverWithSafeArea),
    )

    val additionalSites = listOf(
        Site(
            "TapTap",
            Layout.Sticky,
            requiresImmediateStickyProtection = true,
        ),
        Site("Vimeo", Layout.LateSticky),
        Site("Wikipedia", Layout.Flow),
        Site("Stack Overflow", Layout.Sticky),
        Site("DuckDuckGo", Layout.Absolute, focusedSearch = true),
    )

    val allSites = requestedSites + additionalSites
    val focusedSearchSites = allSites.filter(Site::focusedSearch)
    fun readyTitle(site: Site): String = "Candy site safe: ${site.name}"

    fun html(site: Site): String {
        val cases = "{name:${site.name.jsQuoted()},layout:${site.layout.name.jsQuoted()}," +
            "focusedSearch:${site.focusedSearch}," +
            "requiresImmediateStickyProtection:${site.requiresImmediateStickyProtection}}"
        return """
            <!doctype html>
            <html>
              <head>
                <title>Preparing Candy site matrix</title>
                <meta id="viewport" name="viewport" content="width=device-width,initial-scale=1">
                <style>
                  html, body { margin: 0; min-height: 250vh; }
                  #header {
                    box-sizing: border-box; width: 100%; height: 64px;
                    background: #fff; position: relative;
                  }
                  #header.fixed { position: fixed; inset: 0 0 auto 0; }
                  #header.sticky { position: sticky; top: 0; }
                  #header.absolute { position: absolute; inset: 0 0 auto 0; }
                  #header.transformed {
                    position: fixed; inset: 0 0 auto 0; transform: translateZ(0);
                  }
                  #header.cover-without-safe-area {
                    position: fixed; inset: 0 0 auto 0; transform: translateZ(0);
                  }
                  #header.late-sticky { position: sticky; top: 0; margin-top: 180px; }
                  #header.safe-area {
                    position: fixed; inset: 0 0 auto 0; padding-top: env(safe-area-inset-top);
                  }
                  #header.safe-area #search { top: calc(12px + env(safe-area-inset-top)); }
                  #search {
                    box-sizing: border-box; position: absolute; left: 72px; top: 12px;
                    width: calc(100% - 84px); height: 40px;
                  }
                  #focused-search {
                    position: fixed; top: 0; left: 0; right: 0;
                    height: 64px; background: #fff;
                  }
                  main { padding-top: 96px; height: 2400px; }
                </style>
              </head>
              <body></body>
              <script>
                (() => {
                  const cases = [$cases];
                  const results = [];
                  const frame = () => new Promise((resolve) => requestAnimationFrame(resolve));
                  const candyTopInset = () => Math.max(
                    Number.parseFloat(getComputedStyle(document.documentElement)
                      .getPropertyValue('--candy-browser-content-top-inset')) || 0,
                    Number.parseFloat(getComputedStyle(document.documentElement)
                      .getPropertyValue('--candy-safe-area-inset-top')) || 0
                  );
                  const nativeTopHeader = () => {
                    const bridge = globalThis.CandySystemSafeArea;
                    if (bridge?.configuration) {
                      return JSON.parse(bridge.configuration()).nativeTopInsetPx > 0;
                    }
                    return document.documentElement.getAttribute(
                      'data-candy-browser-native-top-header'
                    ) === 'true';
                  };
                  const candyPolicyReady = () => {
                    if (nativeTopHeader()) return true;
                    const inset = candyTopInset();
                    if (inset > 0) {
                      const focusedSearch = document.querySelector('#focused-search');
                      const surface = focusedSearch && !focusedSearch.hidden
                        ? focusedSearch
                        : document.querySelector('#header');
                      return surface && surface.getBoundingClientRect().top +
                        (Number.parseFloat(getComputedStyle(surface).paddingTop) || 0) >=
                        inset - 0.5;
                    }
                    const header = document.querySelector('#header.safe-area');
                    return header && Number.parseFloat(getComputedStyle(header).paddingTop) > 0;
                  };
                  const settleCandyLayout = async () => {
                    // Gecko's isolated extension globals are not visible to this page script.
                    // Wait for the visible surface, including genuine engine safe-area padding.
                    for (
                      let attempt = 0;
                      attempt < 120 && !candyPolicyReady();
                      attempt++
                    ) {
                      await frame();
                    }
                    for (let pass = 0; pass < 4; pass++) await frame();
                  };
                  const settleScrollLayout = async (site) => {
                    await settleCandyLayout();
                    // Cached fixed headers may hand top ownership to the native host after quiet.
                    await new Promise((resolve) => setTimeout(resolve, 500));
                    for (let pass = 0; pass < 4; pass++) await frame();
                  };
                  const protectedHeaderTop = (site, header = document.querySelector('#header')) => {
                    // A cover-aware page may intentionally draw its header background into
                    // the status bar. Measure the actual controls, not the background box.
                    if (site.layout !== 'CoverWithSafeArea') return header.getBoundingClientRect().top;
                    const controls = header.querySelectorAll('button, input');
                    return controls.length ? Math.min(...Array.from(controls,
                      (control) => control.getBoundingClientRect().top)) : -Infinity;
                  };
                  const requiredHeaderTop = (site, header = document.querySelector('#header')) => {
                    if (nativeTopHeader()) return 0;
                    const authoredInset = site.layout === 'CoverWithSafeArea'
                      ? Number.parseFloat(getComputedStyle(header).paddingTop) || 0
                      : 0;
                    return Math.max(candyTopInset(), authoredInset);
                  };
                  const headerClass = (layout) => ({
                    Fixed: 'fixed',
                    Sticky: 'sticky',
                    Absolute: 'absolute',
                    TransformedFixed: 'transformed',
                    CoverWithoutSafeArea: 'cover-without-safe-area',
                    LateSticky: 'late-sticky',
                    CoverWithSafeArea: 'safe-area',
                    Flow: ''
                  })[layout];
                  const renderSite = (site) => {
                    const viewport = document.querySelector('#viewport');
                    viewport.content = [
                      'CoverWithoutSafeArea',
                      'CoverWithSafeArea'
                    ].includes(site.layout)
                      ? 'width=device-width,initial-scale=1,viewport-fit=cover'
                      : 'width=device-width,initial-scale=1';
                    document.body.innerHTML = `
                      <header id="header" class="${'$'}{headerClass(site.layout)}">
                        <button type="button">Menu</button>
                        <input id="search" aria-label="${'$'}{site.name} search">
                      </header>
                      <form id="focused-search" hidden>
                        <input id="focused-query" aria-label="Focused ${'$'}{site.name} search">
                        <button type="button">Close</button>
                      </form>
                      <main>${'$'}{site.name}</main>`;
                    const search = document.querySelector('#search');
                    search.addEventListener('focus', async () => {
                      document.querySelector('#header').hidden = true;
                      document.querySelector('#focused-search').hidden = false;
                      const focusedQuery = document.querySelector('#focused-query');
                      focusedQuery.focus({ preventScroll: true });
                      await settleCandyLayout();
                      const requiredTop = nativeTopHeader() ? 0 : candyTopInset();
                      const focusedTop = document.querySelector('#focused-search')
                        .getBoundingClientRect().top;
                      const queryTop = focusedQuery.getBoundingClientRect().top;
                      const safe = (requiredTop > 0 || nativeTopHeader()) &&
                        focusedTop >= requiredTop - 0.5 &&
                        queryTop >= requiredTop - 0.5;
                      document.title = safe
                        ? `Candy focused search safe: ${'$'}{site.name}`
                        : `Candy focused search failed: ${'$'}{site.name}`;
                    }, { once: true });
                  };
                  globalThis.__candyShowFocusedSearchProfile = (name) => {
                    const site = cases.find((candidate) =>
                      candidate.name === name && candidate.focusedSearch
                    );
                    if (!site) return false;
                    renderSite(site);
                    settleCandyLayout().then(() => {
                      document.title = `Candy focused search ready: ${'$'}{site.name}`;
                    });
                    return true;
                  };
                  addEventListener('hashchange', () => {
                    globalThis.__candyShowFocusedSearchProfile(
                      decodeURIComponent(location.hash.slice(1))
                    );
                  });
                  const run = async () => {
                    for (const site of cases) {
                      renderSite(site);
                      const search = document.querySelector('#search');
                      document.title = 'Preparing Candy site matrix: ' + site.name + ' initial layout';
                      await settleCandyLayout();
                      const initialCandyTopInset = candyTopInset();
                      const header = document.querySelector('#header');
                      const initialRequiredTop = requiredHeaderTop(site, header);
                      const beforeFocusTop = protectedHeaderTop(site, header);
                      const topBeforeVisibilityChange = getComputedStyle(header).top;
                      if (site.name === 'Vimeo') {
                        document.title = 'Preparing Candy site matrix: ' + site.name + ' hidden layout';
                        header.style.display = 'none';
                        await settleCandyLayout();
                        document.title = 'Preparing Candy site matrix: ' + site.name + ' restored layout';
                        header.style.display = '';
                        await settleCandyLayout();
                      }
                      const topAfterVisibilityChange = getComputedStyle(header).top;
                      const offsetStableAcrossVisibilityChange = site.name !== 'Vimeo' ||
                        topBeforeVisibilityChange === topAfterVisibilityChange;
                      scrollTo(0, 480);
                      document.title = 'Preparing Candy site matrix: ' + site.name + ' scroll down';
                      const immediateTopWhileScrolled = protectedHeaderTop(site, header);
                      const immediateRequiredTop = requiredHeaderTop(site, header);
                      await settleScrollLayout(site);
                      const topWhileScrolled = protectedHeaderTop(site, header);
                      const scrolledRequiredTop = requiredHeaderTop(site, header);
                      scrollTo(0, 0);
                      document.title = 'Preparing Candy site matrix: ' + site.name + ' scroll back';
                      await settleScrollLayout(site);
                      const afterScrollTop = protectedHeaderTop(site, header);
                      const afterScrollRequiredTop = requiredHeaderTop(site, header);
                      if (site.focusedSearch) {
                        document.title = 'Preparing Candy site matrix: ' + site.name + ' focused search';
                        search.focus({ preventScroll: true });
                        search.dispatchEvent(new FocusEvent('focus'));
                        search.dispatchEvent(new InputEvent('input', {
                          bubbles: true,
                          inputType: 'insertText',
                          data: 'c'
                        }));
                        await settleCandyLayout();
                      }
                      const protectedElement = site.focusedSearch
                        ? document.querySelector('#focused-search')
                        : document.querySelector('#header');
                      const protectedTop = site.focusedSearch
                        ? protectedElement.getBoundingClientRect().top
                        : protectedHeaderTop(site, header);
                      const protectedOwned = protectedElement.getAttribute(
                        'data-candy-browser-top-inset-offset'
                      );
                      const protectedOffset = protectedElement.style.getPropertyValue(
                        '--candy-browser-owned-top-inset-offset'
                      );
                      const protectedStickyOwned = protectedElement.getAttribute(
                        'data-candy-browser-top-inset-sticky'
                      );
                      const protectedStickyTop = protectedElement.style.getPropertyValue(
                        '--candy-browser-owned-sticky-top'
                      );
                      const computedStickyTop = Number.parseFloat(getComputedStyle(protectedElement).top);
                      const safeAreaPaddingTop = Number.parseFloat(
                        getComputedStyle(document.querySelector('#header')).paddingTop
                      ) || 0;
                      const focusedSearch = document.querySelector('#focused-search');
                      const focusedQuery = document.querySelector('#focused-query');
                      const focused = !site.focusedSearch || !focusedSearch.hidden;
                      const focusedQueryTop = focusedQuery.getBoundingClientRect().top;
                      const prototypeInset = Number.parseFloat(
                        getComputedStyle(document.documentElement)
                          .getPropertyValue('--candy-safe-area-inset-top')
                      ) || 0;
                      const candyCompatibilityApplied = Boolean(
                        document.querySelector('style[data-candy-browser-owned="true"]')
                      ) || prototypeInset > 0;
                      const usesNativeTopHeader = nativeTopHeader();
                      const usesAuthoredSafeArea = site.layout === 'CoverWithSafeArea' &&
                        safeAreaPaddingTop > 0 &&
                        safeAreaPaddingTop >= candyTopInset() - 0.5;
                      const protectionModeValid = usesNativeTopHeader || usesAuthoredSafeArea ||
                        (candyCompatibilityApplied && candyTopInset() > 0);
                      const ownedProtectionValid = usesNativeTopHeader || usesAuthoredSafeArea ||
                        site.layout === 'Flow' ||
                        prototypeInset > 0 && Number.isFinite(computedStickyTop) &&
                        computedStickyTop >= prototypeInset - 0.5 ||
                        protectedOwned === 'true' &&
                        protectedOffset.endsWith('px') ||
                        protectedStickyOwned === 'true' &&
                        protectedStickyTop.length > 0 &&
                        CSS.supports('top', protectedStickyTop) &&
                        Number.isFinite(computedStickyTop);
                      const requiredTop = requiredHeaderTop(site, header);
                      results.push({
                        name: site.name,
                        beforeFocusTop,
                        immediateTopWhileScrolled,
                        topWhileScrolled,
                        afterScrollTop,
                        protectedTop,
                        protectedOwned,
                        protectedOffset,
                        protectedStickyOwned,
                        protectedStickyTop,
                        computedStickyTop,
                        safeAreaPaddingTop,
                        focused,
                        candyTopInset: initialCandyTopInset,
                        candyCompatibilityApplied,
                        usesNativeTopHeader,
                        protectionModeValid,
                        failureReason: document.documentElement.getAttribute(
                          'data-candy-browser-top-inset-failure'
                        ),
                        offsetStableAcrossVisibilityChange,
                        passed: beforeFocusTop >= initialRequiredTop - 0.5 &&
                          (!site.requiresImmediateStickyProtection ||
                            immediateTopWhileScrolled >= immediateRequiredTop - 0.5) &&
                          afterScrollTop >= afterScrollRequiredTop - 0.5 &&
                          (['Flow', 'Absolute'].includes(site.layout) ||
                            topWhileScrolled >= scrolledRequiredTop - 0.5) &&
                          protectedTop >= requiredTop - 0.5 &&
                          (!site.focusedSearch || focusedQueryTop >= requiredTop - 0.5) &&
                          (!site.focusedSearch ||
                            Math.abs(protectedTop - afterScrollTop) <= 0.5) &&
                          focused && protectionModeValid && ownedProtectionValid &&
                          offsetStableAcrossVisibilityChange
                      });
                    }
                    globalThis.__candySiteMatrix = {
                      results,
                      passed: results.every((result) => result.passed),
                      focusedCount: results.filter((result) =>
                        ['YouTube', 'Google', 'DuckDuckGo'].includes(result.name) && result.focused
                      ).length
                    };
                    document.title = globalThis.__candySiteMatrix.passed
                      ? ${readyTitle(site).jsQuoted()}
                      : 'Candy site matrix failed: ' + JSON.stringify(
                          results.filter((result) => !result.passed)
                        );
                  };
                  const focusedProfile = decodeURIComponent(location.hash.slice(1));
                  if (!focusedProfile || !globalThis.__candyShowFocusedSearchProfile(focusedProfile)) {
                    run().catch((error) => {
                      document.title = 'Candy site matrix exception: ' + String(error);
                    });
                  }
                })();
              </script>
            </html>
        """.trimIndent()
    }

    internal data class Site(
        val name: String,
        val layout: Layout,
        val focusedSearch: Boolean = false,
        val requiresImmediateStickyProtection: Boolean = false,
    )

    internal enum class Layout {
        Flow,
        Fixed,
        Sticky,
        Absolute,
        TransformedFixed,
        CoverWithoutSafeArea,
        LateSticky,
        CoverWithSafeArea,
    }

    private fun String.jsQuoted(): String =
        replace("\\", "\\\\").replace("'", "\\'").let { "'$it'" }
}

internal class EdgeToEdgeSiteFixtureServer(
    private val requestHandler: ((String) -> String?)? = null,
) : Closeable {
    private val server = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
    private val thread = Thread(::serve, "edge-to-edge-site-matrix").apply {
        isDaemon = true
        start()
    }
    val documentRequestCount = AtomicInteger()
    val url = siteUrl(EdgeToEdgeSiteMatrix.allSites.first())

    fun fixtureUrl(path: String): String = "http://127.0.0.1:${server.localPort}$path"

    fun siteUrl(site: EdgeToEdgeSiteMatrix.Site): String =
        "http://127.0.0.1:${server.localPort}/site-matrix?site=" +
            URLEncoder.encode(site.name, StandardCharsets.UTF_8.name())

    private fun serve() {
        while (!server.isClosed) {
            try {
                server.accept().use { connection ->
                    connection.soTimeout = 1_000
                    val reader = connection.getInputStream().bufferedReader()
                    val requestLine = reader.readLine().orEmpty()
                    val requestTarget = requestLine.split(' ').getOrNull(1).orEmpty()
                    if (requestTarget.startsWith("/site-matrix")) {
                        documentRequestCount.incrementAndGet()
                    }
                    while (true) {
                        val header = reader.readLine() ?: break
                        if (header.isEmpty()) break
                    }
                    val requestedName = requestTarget.substringAfter("site=", "")
                        .substringBefore('&')
                        .let { encoded ->
                            URLDecoder.decode(encoded, StandardCharsets.UTF_8.name())
                        }
                    val site = EdgeToEdgeSiteMatrix.allSites.firstOrNull { candidate ->
                        candidate.name == requestedName
                    } ?: EdgeToEdgeSiteMatrix.allSites.first()
                    val body = (requestHandler?.invoke(requestTarget) ?: EdgeToEdgeSiteMatrix.html(site)).toByteArray()
                    val contentType = if (requestTarget.substringBefore('?').endsWith(".css")) "text/css" else "text/html"
                    connection.getOutputStream().apply {
                        write("HTTP/1.1 200 OK\r\n".toByteArray())
                        write("Content-Type: $contentType; charset=utf-8\r\n".toByteArray())
                        write("Cache-Control: no-store\r\n".toByteArray())
                        write("Content-Length: ${body.size}\r\n".toByteArray())
                        write("Connection: close\r\n\r\n".toByteArray())
                        write(body)
                        flush()
                    }
                }
            } catch (error: SocketException) {
                if (server.isClosed) return
                // Browser engines may cancel speculative or superseded document requests.
            } catch (_: java.net.SocketTimeoutException) {
                // A speculative connection may not send a request.
            }
        }
    }

    override fun close() {
        server.close()
        thread.join(2_000L)
    }
}
