package dev.sk2andy.materialbrowser.browser.gecko

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeckoBottomBarCardPolicyTest {
    @Test
    fun `bottom card styling is disabled by default and published when enabled`() {
        val disabled = GeckoPrivacyPolicy.Disabled.toMessage("token", 1L)
        assertFalse(disabled.getBoolean("bottomBarCardsEnabled"))

        val enabled = GeckoPrivacyPolicy.Disabled.copy(bottomBarCardsEnabled = true)
            .toMessage("token", 2L)
        assertTrue(enabled.getBoolean("bottomBarCardsEnabled"))
    }
}
