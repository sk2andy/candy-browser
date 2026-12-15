package dev.sk2andy.materialbrowser.browser.gecko

import dev.sk2andy.materialbrowser.browser.userscript.UserScript
import dev.sk2andy.materialbrowser.browser.userscript.UserScriptParseResult
import dev.sk2andy.materialbrowser.browser.userscript.UserScriptParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CandyToppingHostCompilerTest {
    @Test
    fun `compiler maps timing match include exclude and isolated world`() {
        val script = parse(
            id = "style",
            metadata = """
                // @match https://example.com/*
                // @include https://example.net/articles/*
                // @exclude https://example.com/private/*
                // @exclude-match https://*.example.com/account/*
                // @run-at document-start
                // @grant GM_addStyle
            """.trimIndent(),
            body = "GM_addStyle('body { color: red; }');",
        )

        val registration = CandyToppingHostCompiler.compile(listOf(script))
            .registrations.single()

        assertEquals(listOf("https://example.com/*"), registration.matchPatterns)
        assertEquals(listOf("https://example.net/articles/*"), registration.includeGlobs)
        assertEquals(listOf("https://example.com/private/*"), registration.excludeGlobs)
        assertTrue(registration.javascriptSources.first().contains("account/"))
        assertEquals("document_start", registration.runAt)
        assertFalse(registration.allFrames)
        assertTrue(registration.id.startsWith("candy-"))
        assertFalse(registration.id.startsWith("_"))
        assertTrue(registration.worldId.startsWith("candy.topping."))
        assertTrue(registration.javascriptSources.any { source -> source.contains("GM_addStyle") })
        assertTrue(
            registration.javascriptSources.any { source ->
                source.contains("body { color: red; }")
            },
        )
    }

    @Test
    fun `compiler registers non-top scopes in all Gecko frames`() {
        val script = parse(
            id = "frames",
            metadata = "// @match https://example.com/*\n// @grant none",
        )

        val top = CandyToppingHostCompiler.compile(listOf(script)).registrations.single()
        val sameOrigin = CandyToppingHostCompiler.compile(
            listOf(
                parse(
                    id = "same-origin-frames",
                    metadata = "// @match https://example.com/*\n" +
                        "// @candy-frames same-origin\n// @grant none",
                ),
            ),
        ).registrations.single()
        val allMatching = CandyToppingHostCompiler.compile(
            listOf(
                parse(
                    id = "all-frames",
                    metadata = "// @match https://example.com/*\n" +
                        "// @candy-frames all-matching\n// @grant none",
                ),
            ),
        ).registrations.single()

        assertFalse(top.allFrames)
        assertTrue(sameOrigin.allFrames)
        assertTrue(allMatching.allFrames)
        assertFalse(top.worldId == sameOrigin.worldId)
        assertFalse(sameOrigin.worldId == allMatching.worldId)
    }

    @Test
    fun `bridge is installed only after session authorization`() {
        val script = parse(
            id = "bridge-gate",
            metadata = "// @match https://example.com/*\n// @grant GM_setValue",
        )

        val source = CandyToppingHostCompiler.compile(listOf(script)).registrations.single()
            .javascriptSources.last()

        assertTrue(source.indexOf("private-check") < source.indexOf("runtime.connect"))
        assertTrue(source.indexOf("allowed !== true") < source.indexOf("GM_setValue"))
    }

    @Test
    fun `compiler narrows all urls to http and https and omits disabled scripts`() {
        val enabled = parse(
            id = "all-web",
            metadata = "// @match <all_urls>\n// @grant none",
        )
        val disabled = parse(
            id = "off",
            metadata = "// @match https://disabled.example/*\n// @grant none",
        ).copy(enabled = false)

        val plan = CandyToppingHostCompiler.compile(listOf(enabled, disabled))

        assertEquals(listOf("http://*/*", "https://*/*"), plan.registrations.single().matchPatterns)
        assertTrue(plan.unsupportedScripts.isEmpty())
    }

    @Test
    fun `compiler gives include-only scripts a web-only Gecko base scope`() {
        val script = parse(
            id = "include-only",
            metadata = "// @include https://example.net/articles/*\n// @grant none",
        )

        val registration = CandyToppingHostCompiler.compile(listOf(script)).registrations.single()

        assertEquals(listOf("http://*/*", "https://*/*"), registration.matchPatterns)
        assertEquals(listOf("https://example.net/articles/*"), registration.includeGlobs)
    }

    @Test
    fun `compiler gives changed source a fresh Gecko registration id`() {
        val original = parse(
            id = "revised",
            metadata = "// @match https://example.net/*\n// @grant none",
            body = "document.title = 'one';",
        )
        val updated = original.copy(source = original.source.replace("'one'", "'two'"))

        val originalRegistration = CandyToppingHostCompiler.compile(listOf(original))
            .registrations.single()
        val updatedRegistration = CandyToppingHostCompiler.compile(listOf(updated))
            .registrations.single()

        assertFalse(originalRegistration.id == updatedRegistration.id)
        assertFalse(originalRegistration.worldId == updatedRegistration.worldId)
    }

    @Test
    fun `value mutation refreshes registration without invalidating the live world`() {
        val script = parse(
            id = "values",
            metadata = "// @match https://example.net/*\n// @grant GM_setValue",
        )

        val before = CandyToppingHostCompiler.compile(
            scripts = listOf(script),
            encodedValues = { emptyMap() },
        ).registrations.single()
        val after = CandyToppingHostCompiler.compile(
            scripts = listOf(script),
            encodedValues = { mapOf("theme" to "\"dark\"") },
        ).registrations.single()

        assertFalse(before.id == after.id)
        assertEquals(before.worldId, after.worldId)
    }

    @Test
    fun `compiler supports value grants and resolved dependencies through shared bootstrap`() {
        val valueScript = parse(
            id = "values",
            metadata = """
                // @match https://example.com/*
                // @grant GM_getValue
                // @grant GM_setValue
                // @grant GM_registerMenuCommand
                // @grant GM_openInTab
            """.trimIndent(),
        )
        val dependencyScript = parse(
            id = "dependency",
            metadata = """
                // @match https://example.com/*
                // @require https://cdn.jsdelivr.net/example.js
                // @grant none
            """.trimIndent(),
        ).let { script ->
            script.copy(
                requires = script.requires.map { dependency ->
                    dependency.copy(source = "globalThis.requiredLoaded = true;")
                },
            )
        }

        val plan = CandyToppingHostCompiler.compile(
            scripts = listOf(valueScript, dependencyScript),
            encodedValues = { scriptId ->
                if (scriptId == "values") mapOf("theme" to "\"dark\"") else emptyMap()
            },
        )

        assertTrue(plan.unsupportedScripts.isEmpty())
        val valueSources = plan.registrations.single { it.scriptId == "values" }
            .javascriptSources.joinToString("\n")
        val dependencySources = plan.registrations.single { it.scriptId == "dependency" }
            .javascriptSources.joinToString("\n")
        assertTrue(valueSources.contains("__candyUserscriptBridge"))
        assertTrue(valueSources.contains("GM_setValue"))
        assertTrue(valueSources.contains("\\\"dark\\\""))
        assertTrue(dependencySources.indexOf("requiredLoaded") < dependencySources.indexOf("candyToppingLoaded"))
    }

    @Test
    fun `compiler rejects unresolved dependency without partial execution`() {
        val unresolved = parse(
            id = "dependency",
            metadata = """
                // @match https://example.com/*
                // @require https://cdn.jsdelivr.net/example.js
                // @grant none
            """.trimIndent(),
        )

        val plan = CandyToppingHostCompiler.compile(listOf(unresolved))

        assertTrue(plan.registrations.isEmpty())
        assertEquals(
            GeckoToppingUnsupportedReason.InvalidSnapshot,
            plan.unsupportedScripts["dependency"],
        )
    }

    @Test
    fun `initialization gate releases queued navigation on ready`() {
        val gate = GeckoToppingInitializationGate()
        val states = mutableListOf<GeckoToppingHostState>()
        val actions = mutableListOf<String>()
        gate.setStateListener(states::add)
        gate.runAfterInitialization { actions += "queued" }

        assertTrue(actions.isEmpty())
        gate.complete(GeckoToppingHostState.Ready)
        gate.runAfterInitialization { actions += "immediate" }

        assertEquals(
            listOf(GeckoToppingHostState.Initializing, GeckoToppingHostState.Ready),
            states,
        )
        assertEquals(listOf("queued", "immediate"), actions)
    }

    @Test
    fun `initialization gate releases queued navigation when host is unavailable`() {
        val gate = GeckoToppingInitializationGate()
        var released = false
        gate.runAfterInitialization { released = true }

        gate.complete(GeckoToppingHostState.Unavailable)

        assertTrue(released)
        assertEquals(GeckoToppingHostState.Unavailable, gate.state)
    }

    @Test
    fun `initialization gate ignores late ready after timeout`() {
        val gate = GeckoToppingInitializationGate()
        val states = mutableListOf<GeckoToppingHostState>()
        gate.setStateListener(states::add)

        gate.complete(GeckoToppingHostState.Unavailable)
        gate.complete(GeckoToppingHostState.Ready)

        assertEquals(GeckoToppingHostState.Unavailable, gate.state)
        assertEquals(
            listOf(
                GeckoToppingHostState.Initializing,
                GeckoToppingHostState.Unavailable,
            ),
            states,
        )
    }

    @Test
    fun `initialization gate waits for every later catalog revision`() {
        val gate = GeckoToppingInitializationGate()
        val states = mutableListOf<GeckoToppingHostState>()
        val actions = mutableListOf<String>()
        gate.setStateListener(states::add)
        gate.complete(GeckoToppingHostState.Ready)

        assertTrue(gate.beginRevision())
        gate.runAfterInitialization { actions += "after-revision" }
        assertTrue(actions.isEmpty())

        gate.complete(GeckoToppingHostState.Ready)

        assertEquals(listOf("after-revision"), actions)
        assertEquals(
            listOf(
                GeckoToppingHostState.Initializing,
                GeckoToppingHostState.Ready,
                GeckoToppingHostState.Initializing,
                GeckoToppingHostState.Ready,
            ),
            states,
        )
    }

    private fun parse(
        id: String,
        metadata: String,
        body: String = "globalThis.candyToppingLoaded = true;",
    ): UserScript {
        val source = """
            // ==UserScript==
            // @name $id
            $metadata
            // ==/UserScript==
            $body
        """.trimIndent()
        return (UserScriptParser.parse(id = id, source = source) as UserScriptParseResult.Accepted)
            .script
    }
}
