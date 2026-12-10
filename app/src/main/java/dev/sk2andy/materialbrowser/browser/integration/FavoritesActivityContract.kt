package dev.sk2andy.materialbrowser.browser.integration

import android.content.Context
import android.content.Intent
import dev.sk2andy.materialbrowser.FavoritesActivity
import dev.sk2andy.materialbrowser.data.FavoriteEntry

internal object FavoritesActivityContract {
    private const val EXTRA_URL = "favorite_url"

    private const val EXTRA_MOZILLA_PROFILE = "favorites_mozilla_profile"

    fun launchIntent(context: Context, mozillaProfileId: String? = null): Intent =
        Intent(context, FavoritesActivity::class.java).putExtra(EXTRA_MOZILLA_PROFILE, mozillaProfileId)

    fun mozillaProfileIdFrom(intent: Intent?): String? = intent?.getStringExtra(EXTRA_MOZILLA_PROFILE)

    fun resultIntent(entry: FavoriteEntry): Intent = Intent().apply {
        putExtra(EXTRA_URL, entry.url)
    }

    fun navigationUrlFrom(intent: Intent?): String? = intent
        ?.getStringExtra(EXTRA_URL)
        ?.takeIf(String::isNotBlank)
}
