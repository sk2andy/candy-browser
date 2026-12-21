@file:OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalFoundationApi::class,
    ExperimentalLayoutApi::class,
)

package dev.sk2andy.materialbrowser.ui

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.sk2andy.materialbrowser.R
import dev.sk2andy.materialbrowser.browser.FavoriteAnimationSpeed
import dev.sk2andy.materialbrowser.data.FavoriteEntry
import dev.sk2andy.materialbrowser.data.FavoriteLibrary

@Composable
internal fun NewTabPage(
    favorites: List<FavoriteEntry>,
    favoriteLibrary: FavoriteLibrary? = null,
    favicons: Map<String, Bitmap> = emptyMap(),
    folderIcons: Map<String, Bitmap> = emptyMap(),
    incognito: Boolean,
    modeProgress: Float,
    revealOriginInRoot: Offset,
    onSearch: () -> Unit,
    onFavorite: (String) -> Unit,
    onOpenFavorites: () -> Unit = {},
    onAddFavorite: (String, String, (Boolean) -> Unit) -> Unit = { _, _, done -> done(false) },
    onReorderFavorite: (String, Int) -> Unit = { _, _ -> },
    favoriteLaunchAnimationEnabled: Boolean = true,
    favoriteAnimationSpeed: FavoriteAnimationSpeed = FavoriteAnimationSpeed.Default,
    interactive: Boolean = true,
    favoritesAlpha: () -> Float = { 1f },
    explicitSafeDrawingPadding: PaddingValues? = null,
    contentBottomInset: Dp = 0.dp,
) {
    val colors = MaterialTheme.colorScheme
    val blankTabColors = BlankTabColorRules.resolve(colors)
    val profileWallpaper = LocalProfileWallpaper.current.takeUnless { incognito }
    val boundedProgress = BlankTabModeMorphRules.bounded(modeProgress)
    val regularIconAlpha = BlankTabModeMorphRules.regularIconAlpha(boundedProgress)
    val incognitoIconAlpha = BlankTabModeMorphRules.incognitoIconAlpha(boundedProgress)
    val openSearchDescription = stringResource(R.string.cd_open_search)
    var rootOriginInWindow by remember { mutableStateOf(Offset.Unspecified) }
    var heroCenterInWindow by remember { mutableStateOf(Offset.Unspecified) }
    var launchRequest by remember { mutableStateOf<NewTabFavoriteLaunchRequest?>(null) }
    var addFavoriteVisible by remember { mutableStateOf(false) }
    val backgroundTouchInteractionSource = remember { MutableInteractionSource() }
    val contentEnabled = interactive && launchRequest == null
    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (interactive) {
                    Modifier.clickable(
                        interactionSource = backgroundTouchInteractionSource,
                        indication = null,
                        onClick = {},
                    )
                } else {
                    Modifier
                },
            )
            .onGloballyPositioned { coordinates ->
                rootOriginInWindow = coordinates.positionInWindow()
            }
            .blankTabModeBackground(
                progress = boundedProgress,
                revealOriginInRoot = revealOriginInRoot,
                regularCenterColor = blankTabColors.regularBackground,
                incognitoCenterColor = blankTabColors.incognitoBackground,
                edgeColor = colors.surface,
                wallpaper = profileWallpaper,
            ),
    ) {
        if (profileWallpaper != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .windowInsetsTopHeight(WindowInsets.statusBars)
                    .background(colors.surface.copy(alpha = 0.92f)),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .windowInsetsBottomHeight(WindowInsets.navigationBars)
                    .background(colors.surface.copy(alpha = 0.92f)),
            )
        }
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (explicitSafeDrawingPadding != null) {
                        Modifier.padding(explicitSafeDrawingPadding)
                    } else {
                        Modifier.windowInsetsPadding(
                            WindowInsets.safeDrawing.union(WindowInsets(bottom = contentBottomInset)),
                        )
                    },
                ),
        ) {
            val compactHeader = !incognito && NewTabFavoriteGridRules.useCompactHeader(maxHeight.value.toInt())
            val searchHero: @Composable () -> Unit = {
                Surface(
                    onClick = onSearch,
                    enabled = contentEnabled,
                    modifier = Modifier
                        .onGloballyPositioned { coordinates ->
                            heroCenterInWindow = coordinates.boundsInWindow().center
                        }
                        .semantics {
                            contentDescription = openSearchDescription
                        },
                    shape = RoundedCornerShape(
                        BlankTabModeMorphRules.heroCornerRadiusDp(boundedProgress).dp,
                    ),
                    color = lerp(NewTabHeroRegularColor, blankTabColors.incognitoHero, boundedProgress),
                    shadowElevation = if (compactHeader) 0.dp else BlankTabModeMorphRules.HERO_SHADOW_ELEVATION_DP.dp,
                ) {
                    Box(
                        modifier = Modifier.size(if (compactHeader) 48.dp else 96.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_launcher_foreground_art),
                            contentDescription = null,
                            modifier = Modifier
                                .size(if (compactHeader) 34.dp else 68.dp)
                                .graphicsLayer {
                                    alpha = regularIconAlpha
                                    scaleX = BlankTabModeMorphRules.iconScale(regularIconAlpha)
                                    scaleY = scaleX
                                },
                            tint = Color.Unspecified,
                        )
                        Icon(
                            painter = painterResource(R.drawable.ic_incognito_filled),
                            contentDescription = null,
                            modifier = Modifier
                                .size(if (compactHeader) 24.dp else 48.dp)
                                .graphicsLayer {
                                    alpha = incognitoIconAlpha
                                    scaleX = BlankTabModeMorphRules.iconScale(incognitoIconAlpha)
                                    scaleY = scaleX
                                },
                            tint = blankTabColors.incognitoContent,
                        )
                    }
                }
            }
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .fillMaxWidth(if (compactHeader) 0.94f else 0.82f)
                    .heightIn(max = 664.dp)
                    .padding(vertical = if (compactHeader) 0.dp else BlankTabModeMorphRules.HERO_SHADOW_CLEARANCE_DP.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (!compactHeader) searchHero()
                if (!incognito) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .graphicsLayer {
                                alpha = favoritesAlpha().coerceIn(0f, 1f)
                            },
                    ) {
                        if (!compactHeader) Spacer(Modifier.height(24.dp))
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false),
                            shape = RoundedCornerShape(28.dp),
                            color = colors.surfaceContainerLow.copy(alpha = 0.74f),
                            tonalElevation = 3.dp,
                            border = BorderStroke(
                                width = 1.dp,
                                color = colors.outlineVariant.copy(alpha = 0.32f),
                            ),
                        ) {
                            Column {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 20.dp, end = 8.dp, top = 10.dp, bottom = 2.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (compactHeader) searchHero()
                                    Text(
                                        text = stringResource(R.string.favorites_title),
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        color = colors.onSurfaceVariant,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    IconButton(
                                        onClick = onOpenFavorites,
                                        enabled = contentEnabled,
                                        modifier = Modifier.testTag(NewTabFavoritesTestTags.Manage),
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_symbol_settings),
                                            contentDescription = stringResource(R.string.favorites_manage),
                                            tint = colors.onSurfaceVariant,
                                        )
                                    }
                                    IconButton(
                                        onClick = { addFavoriteVisible = true },
                                        enabled = contentEnabled,
                                        modifier = Modifier.testTag(NewTabFavoritesTestTags.Add),
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_symbol_add),
                                            contentDescription = stringResource(R.string.action_add_favorite),
                                            tint = colors.onSurfaceVariant,
                                        )
                                    }
                                }
                                NewTabFavoriteGrid(
                                    favorites = favorites,
                                    library = favoriteLibrary,
                                    favicons = favicons,
                                    folderIcons = folderIcons,
                                    enabled = contentEnabled,
                                    animateShapes = interactive && favoriteLaunchAnimationEnabled,
                                    animationSpeed = favoriteAnimationSpeed,
                                    onFavorite = { favorite, startCenterInWindow, shapeState ->
                                        if (
                                            !favoriteLaunchAnimationEnabled ||
                                            !startCenterInWindow.isUsable() ||
                                            !rootOriginInWindow.isUsable() ||
                                            !heroCenterInWindow.isUsable()
                                        ) {
                                            onFavorite(favorite.url)
                                        } else {
                                            launchRequest = NewTabFavoriteLaunchRequest(
                                                favorite = favorite,
                                                startCenterInWindow = startCenterInWindow,
                                                shapeState = shapeState,
                                            )
                                        }
                                    },
                                    onReorderFavorite = onReorderFavorite,
                                )
                            }
                        }
                    }
                }
            }
        }
        if (addFavoriteVisible && !incognito && interactive) {
            AddFavoriteDialog(
                onDismiss = { addFavoriteVisible = false },
                onAdd = onAddFavorite,
            )
        }
        launchRequest?.let { request ->
            NewTabFavoriteLaunchOverlay(
                request = request,
                favicon = favicons[request.favorite.url],
                animationSpeed = favoriteAnimationSpeed,
                rootOriginInWindow = rootOriginInWindow,
                targetCenterInWindow = heroCenterInWindow,
                onFinished = { favorite ->
                    launchRequest = null
                    onFavorite(favorite.url)
                },
            )
        }
    }
}

private val NewTabHeroRegularColor = Color(0xFF17171D)

private fun Offset.isUsable(): Boolean = x.isFinite() && y.isFinite()
