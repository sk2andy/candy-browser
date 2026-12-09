package dev.sk2andy.materialbrowser.ui

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.MaterialTheme
import dev.sk2andy.materialbrowser.shared.ui.settings.AppearanceSettingsSection
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import dev.sk2andy.materialbrowser.R
import dev.sk2andy.materialbrowser.browser.AndroidBrowserEngineKind
import dev.sk2andy.materialbrowser.data.AppearanceSettings
import dev.sk2andy.materialbrowser.data.BrowserAddressBarColorPreset
import dev.sk2andy.materialbrowser.data.BrowserAddressLoadStyle
import dev.sk2andy.materialbrowser.data.BrowserAddressBarStyle
import dev.sk2andy.materialbrowser.data.BrowserAppearanceMode
import dev.sk2andy.materialbrowser.data.BrowserColorPalette
import dev.sk2andy.materialbrowser.data.BrowserShapeStyle
import dev.sk2andy.materialbrowser.data.BrowserSurfaceStyle
import dev.sk2andy.materialbrowser.shared.ui.settings.AppearanceSettingsStrings
import dev.sk2andy.materialbrowser.ui.theme.browserChromeColor
import dev.sk2andy.materialbrowser.shared.ui.settings.AppearanceSettingsPage as SharedAppearanceSettingsPage

internal object AppearanceSettingsTestTags {
    const val AppearanceMode = "appearance_settings_mode"
    const val Animations = "appearance_settings_animations"
    const val ForceDarkWebsites = "appearance_settings_force_dark_websites"
    const val WebContentFontSize = "appearance_settings_web_content_font_size"
    const val ColorPalette = "appearance_settings_palette"
    const val AddressBarColor = "appearance_settings_address_bar_color"
    const val AddressBarColorReset = "appearance_settings_address_bar_color_reset"
    const val AddressBarCustomColor = "appearance_settings_address_bar_custom_color"
    const val AddressBarCustomColorSave = "appearance_settings_address_bar_custom_color_save"
    const val SurfaceStyle = "appearance_settings_surface"
    const val ShapeStyle = "appearance_settings_shape"
    const val AddressLoadStyle = "appearance_settings_address_load_style"
    const val AddressBarStyle = "appearance_settings_address_bar_style"
    const val FrostedTransparency = "appearance_settings_frosted_transparency"
    const val FrostedAddressBarTransparency =
        "appearance_settings_frosted_address_bar_transparency"
    const val FrostedBlur = "appearance_settings_frosted_blur"
}

@Composable
internal fun AppearanceSettingsPage(
    settings: AppearanceSettings,
    section: AppearanceSettingsSection = AppearanceSettingsSection.All,
    navigationContent: @Composable ColumnScope.() -> Unit = {},
    onSettingsChanged: (AppearanceSettings) -> Unit,
    onBack: () -> Unit,
    forceDarkWebsitesAvailable: Boolean = true,
    browserEngineKind: AndroidBrowserEngineKind = AndroidBrowserEngineKind.GeckoView,
) {
    SharedAppearanceSettingsPage(
        settings = settings,
        section = section,
        preview = { AppearanceAddressBarPreview(browserEngineKind) },
        navigationContent = navigationContent,
        strings = AppearanceSettingsStrings(
            title = stringResource(when (section) {
                AppearanceSettingsSection.Colors -> R.string.settings_colors_title
                AppearanceSettingsSection.Surfaces -> R.string.settings_surfaces_shapes_title
                AppearanceSettingsSection.AddressBar -> R.string.settings_address_bar_style
                AppearanceSettingsSection.Websites -> R.string.settings_browser_group_websites
                else -> R.string.settings_appearance_title
            }),
            back = stringResource(R.string.action_back),
            appearanceMode = stringResource(R.string.settings_appearance_mode),
            appearanceModeNames = BrowserAppearanceMode.entries.associateWith { it.displayName() },
            animations = stringResource(R.string.settings_animations),
            animationsSummary = stringResource(R.string.settings_animations_summary),
            forceDarkWebsites = stringResource(R.string.settings_force_dark_websites),
            forceDarkWebsitesSummary = stringResource(
                if (forceDarkWebsitesAvailable) {
                    R.string.settings_force_dark_websites_summary
                } else {
                    R.string.settings_force_dark_websites_system_webview_only
                },
            ),
            webContentFontSize = stringResource(R.string.settings_web_content_font_size),
            colorPalette = stringResource(R.string.settings_color_palette),
            colorPaletteNames = BrowserColorPalette.entries.associateWith { it.displayName() },
            addressBarColor = stringResource(R.string.settings_address_bar_color),
            addressBarColorPresetNames = BrowserAddressBarColorPreset.entries.associateWith {
                it.displayName()
            },
            addressBarColorReset = stringResource(R.string.settings_address_bar_color_reset),
            customAddressBarColorTitle = stringResource(
                R.string.settings_address_bar_custom_color_title,
            ),
            customAddressBarColorLabel = stringResource(
                R.string.settings_address_bar_custom_color_label,
            ),
            customAddressBarColorInvalid = stringResource(
                R.string.settings_address_bar_custom_color_invalid,
            ),
            cancel = stringResource(R.string.action_cancel),
            save = stringResource(R.string.action_save),
            surfaceStyle = stringResource(R.string.settings_surface_style),
            surfaceStyleSummary = stringResource(R.string.settings_surface_style_summary),
            surfaceStyleNames = BrowserSurfaceStyle.entries.associateWith { it.displayName() },
            frostedTransparency = stringResource(R.string.settings_frosted_transparency),
            frostedAddressBarTransparency = stringResource(
                R.string.settings_frosted_address_bar_transparency,
            ),
            frostedBlur = stringResource(R.string.settings_frosted_blur),
            frostedBlurSummary = stringResource(
                when {
                    settings.appearanceMode == BrowserAppearanceMode.Amoled ->
                        R.string.settings_frosted_blur_summary_amoled
                    browserEngineKind == AndroidBrowserEngineKind.GeckoView ->
                        R.string.settings_frosted_blur_summary_gecko
                    else -> R.string.settings_frosted_blur_summary_system_webview
                },
            ),
            shapeStyle = stringResource(R.string.settings_shape_style),
            shapeStyleNames = BrowserShapeStyle.entries.associateWith { it.displayName() },
            addressLoadStyle = stringResource(R.string.settings_address_load_style),
            addressLoadStyleNames = BrowserAddressLoadStyle.entries.associateWith {
                it.displayName()
            },
            addressBarStyle = stringResource(R.string.settings_address_bar_style),
            addressBarStyleNames = BrowserAddressBarStyle.entries.associateWith {
                it.displayName()
            },
        ),
        containerColor = browserChromeColor(MaterialTheme.colorScheme.surfaceContainerHigh),
        onSettingsChanged = onSettingsChanged,
        onBack = onBack,
        forceDarkWebsitesAvailable = forceDarkWebsitesAvailable,
    )
}
