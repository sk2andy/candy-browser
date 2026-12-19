package dev.sk2andy.materialbrowser

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import dev.sk2andy.materialbrowser.browser.AndroidBrowserEngineKind
import dev.sk2andy.materialbrowser.browser.EdgeToEdgeSiteFixtureServer
import dev.sk2andy.materialbrowser.browser.PrivateTabsNotifier
import dev.sk2andy.materialbrowser.browser.downloads.CandyDownloadNotifier
import dev.sk2andy.materialbrowser.data.BrowserSessionStore
import dev.sk2andy.materialbrowser.data.GestureOnboardingStore
import dev.sk2andy.materialbrowser.data.ReleaseNotesStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PrivateTabsNotificationFlowInstrumentedTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val notificationManager = context.getSystemService(NotificationManager::class.java)

    @Test
    fun openingPrivateTabPostsNotificationWhoseTapClosesIt() {
        withPrivateTab(AndroidBrowserEngineKind.Default) { scenario, notification ->
            notification.contentIntent.send()
            assertPrivateTabsClosed(scenario)
        }
    }

    @Test
    @SdkSuppress(minSdkVersion = 37)
    fun downloadNotificationsKeepPrivateCloseTapSeparateWithWebView() {
        tapCloseFromNotificationShade(AndroidBrowserEngineKind.SystemWebView)
    }

    @Test
    @SdkSuppress(minSdkVersion = 37)
    fun downloadNotificationsKeepPrivateCloseTapSeparateWithGecko() {
        tapCloseFromNotificationShade(AndroidBrowserEngineKind.GeckoView)
    }

    private fun tapCloseFromNotificationShade(engine: AndroidBrowserEngineKind) {
        val device = UiDevice.getInstance(instrumentation)
        val downloads = CandyDownloadNotifier(context)
        val transferIds = 30001..30007
        val notificationIds = transferIds.map { CandyDownloadNotifier.notificationId(it) }
        try {
            withPrivateTab(engine, beforeOpen = {
                transferIds.forEach { id ->
                    downloads.complete(
                        transferId = id,
                        fileName = "download-$id.txt",
                        mimeType = "text/plain",
                        uri = Uri.parse("content://media/external/downloads/$id"),
                    )
                }
                awaitDownloadNotifications(notificationIds)
            }) { scenario, _ ->
                device.pressHome()
                device.waitForIdle()
                device.openNotification()
                device.waitForIdle()
                val active = notificationManager.activeNotifications
                val privateGroup = active.single { it.id == PrivateTabsNotifier.NOTIFICATION_ID }.groupKey
                assertTrue(active.none { it.id in notificationIds && it.groupKey == privateGroup })
                val close = device.wait(
                    Until.findObject(By.text(context.getString(R.string.private_tabs_notification_close))),
                    5_000,
                )
                assertNotNull("Private close action must be visible without expanding downloads", close)
                requireNotNull(close).click()
                assertPrivateTabsClosed(scenario)
                device.executeShellCommand("cmd statusbar collapse")
                device.waitForIdle()
                assertNotEquals(context.packageName, device.currentPackageName)
            }
        } finally {
            device.executeShellCommand("cmd statusbar collapse")
            transferIds.forEach(downloads::cancel)
        }
    }

    private fun awaitDownloadNotifications(ids: List<Int>) {
        val deadline = SystemClock.uptimeMillis() + 10_000L
        while (SystemClock.uptimeMillis() < deadline) {
            val active = notificationManager.activeNotifications
            if (active.count { it.id in ids } == ids.size) return
            SystemClock.sleep(50L)
        }
        error("Download notifications did not appear")
    }

    private fun withPrivateTab(
        engine: AndroidBrowserEngineKind,
        beforeOpen: () -> Unit = {},
        action: (ActivityScenario<MainActivity>, Notification) -> Unit,
    ) {
        clearState()
        runCatching {
            instrumentation.uiAutomation.grantRuntimePermission(
                context.packageName,
                Manifest.permission.POST_NOTIFICATIONS,
            )
        }
        assumeTrue(
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED,
        )
        GestureOnboardingStore(context).markCompleted()
        BrowserSessionStore(context).apply {
            saveStartupAnimationEnabled(false)
            saveAndroidBrowserEngineKind(engine)
        }
        ReleaseNotesStore(context).markHandled(BuildConfig.VERSION_CODE.toLong())

        val server = EdgeToEdgeSiteFixtureServer { "<html><title>Private page</title></html>" }
        try {
            beforeOpen()
            ActivityScenario.launch<MainActivity>(launcherIntent()).use { scenario ->
                scenario.onActivity { activity ->
                    val controller = activity.browserControllerForTesting()
                    assumeTrue(controller.isProfileIsolationSupported)
                    controller.createTab(
                        initialUrl = server.fixtureUrl("/private"),
                        isIncognito = true,
                    )
                }

                val notification = awaitNotification()
                assertNotNull(notification)
                action(scenario, requireNotNull(notification))
            }
        } finally {
            server.close()
            clearState()
        }
    }

    private fun assertPrivateTabsClosed(scenario: ActivityScenario<MainActivity>) {
        assertTrue(awaitPrivateTabsClosed(scenario))
        assertTrue(awaitNotificationRemoval())
        scenario.onActivity { activity ->
            val controller = activity.browserControllerForTesting()
            assertEquals(1, controller.tabs.size)
            assertTrue(controller.tabs.none { it.isIncognito })
        }
    }

    private fun launcherIntent(): Intent = Intent(context, MainActivity::class.java)
        .setAction(Intent.ACTION_MAIN)
        .addCategory(Intent.CATEGORY_LAUNCHER)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)

    private fun awaitNotification(): Notification? {
        val deadline = SystemClock.uptimeMillis() + 5_000L
        var notification: Notification? = null
        while (notification == null && SystemClock.uptimeMillis() < deadline) {
            instrumentation.waitForIdleSync()
            notification = notificationManager.activeNotifications
                .firstOrNull { it.id == PrivateTabsNotifier.NOTIFICATION_ID }
                ?.notification
            if (notification == null) SystemClock.sleep(50L)
        }
        return notification
    }

    private fun awaitPrivateTabsClosed(scenario: ActivityScenario<MainActivity>): Boolean {
        val deadline = SystemClock.uptimeMillis() + 5_000L
        while (SystemClock.uptimeMillis() < deadline) {
            instrumentation.waitForIdleSync()
            var closed = false
            scenario.onActivity { activity ->
                closed = activity.browserControllerForTesting().tabs.none { it.isIncognito }
            }
            if (closed) return true
            SystemClock.sleep(50L)
        }
        return false
    }

    private fun awaitNotificationRemoval(): Boolean {
        val deadline = SystemClock.uptimeMillis() + 5_000L
        while (SystemClock.uptimeMillis() < deadline) {
            if (notificationManager.activeNotifications.none {
                    it.id == PrivateTabsNotifier.NOTIFICATION_ID
                }
            ) {
                return true
            }
            SystemClock.sleep(50L)
        }
        return false
    }

    private fun clearState() {
        notificationManager.cancel(PrivateTabsNotifier.NOTIFICATION_ID)
        listOf(
            BrowserSessionStore.PREFERENCES_NAME,
            GestureOnboardingStore.PREFERENCES_NAME,
            ReleaseNotesStore.PREFERENCES_NAME,
        ).forEach { name ->
            context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit()
        }
    }
}
