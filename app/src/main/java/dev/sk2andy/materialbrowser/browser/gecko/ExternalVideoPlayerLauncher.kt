package dev.sk2andy.materialbrowser.browser.gecko

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import dev.sk2andy.materialbrowser.R

internal fun openInExternalVideoPlayer(activity: Activity, media: ExternalVideoMedia) {
    val opened = launchExternalVideoChooser(
        media = media,
        hasHandler = { intent ->
            activity.packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY).any {
                it.activityInfo?.packageName != null && it.activityInfo.packageName != activity.packageName
            }
        },
        startActivity = activity::startActivity,
    )
    if (!opened) Toast.makeText(activity, R.string.toast_no_matching_app, Toast.LENGTH_SHORT).show()
}

internal fun launchExternalVideoChooser(
    media: ExternalVideoMedia,
    hasHandler: (Intent) -> Boolean,
    startActivity: (Intent) -> Unit,
): Boolean {
    val view = Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(media.url), media.mimeType)
    return try {
        if (!hasHandler(view)) return false
        startActivity(Intent.createChooser(view, null).apply {
            putExtra(Intent.EXTRA_AUTO_LAUNCH_SINGLE_CHOICE, false)
        })
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
}
