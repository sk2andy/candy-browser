package dev.sk2andy.materialbrowser.browser.gecko

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Opt-in network smoke for a fresh emulator. This test never grants permissions. */
@RunWith(AndroidJUnit4::class)
class ViolentmonkeyConsentInstrumentedTest {
    @Test
    fun officialPackageReachesReviewAndRefusalLeavesNothingInstalled() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("checkViolentmonkeyAmo") == "true")
        val context = ApplicationProvider.getApplicationContext<Context>()
        val managerId = "{aecec67f-0d10-4fa7-b7c7-609a2db280cf}"
        runBlocking {
            withTimeout(60_000) {
                withContext(Dispatchers.Main.immediate) {
                    val runtime = GeckoRuntimeOwner.getOrCreate(context) as GeckoViewRuntimeHandle
                    assertFalse(runtime.extensions.listInstalled().any { it.id == managerId })
                    var review: GeckoExtensionPermissionRequest? = null
                    val repository = GeckoExtensionRepository(runtime.extensions) { request ->
                        review = request
                        GeckoExtensionPermissionDecision.Denied
                    }
                    val result = repository.installSignedXpi(
                        rawUri = "https://addons.mozilla.org/firefox/downloads/latest/violentmonkey/latest.xpi",
                        context = GeckoExtensionManagementContext(
                            profileId = "violentmonkey-consent",
                            isPrivate = false,
                        ),
                    )
                    assertEquals(GeckoExtensionPermissionRequestKind.Install, review?.kind)
                    assertEquals(managerId, review?.extensionId)
                    assertTrue(review?.origins?.isNotEmpty() == true || review?.permissions?.isNotEmpty() == true)
                    assertFalse(result is GeckoExtensionMutationResult.Applied)
                    assertFalse(runtime.extensions.listInstalled().any { it.id == managerId })
                }
            }
        }
    }
}
