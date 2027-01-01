package com.igonso.app.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.igonso.app.data.IgonsoEngine
import com.igonso.app.ui.interaction.SilkFeatheredGradients
import com.igonso.app.ui.interaction.motionEnabled
import com.igonso.app.ui.screens.EhAsyncBitmapImage
import com.igonso.eh.model.FavoriteFolder
import com.igonso.eh.model.FavoritesSortOrder

private val DeckCardWidth = 112.dp
private val DeckCardHeight = 148.dp

/**
 * 1:1 Hitonsee v1.4.0 「无外盒实体画册书匣抽屉」adapted for E-Hentai's 10 Cloud Favorite Folders:
 * - Top silk dark curtain with zero outer box frame;
 * - Each folder card displays up to 3 real covers that fan out to ±9° on open via spring physics;
 * - Shows E-Hentai's official 10-folder color dot + item count + optical pure-white selection bar;
 * - Includes compact cloud sort-order pills (`按收藏时间` / `按发布时间`).
 */
@Composable
fun FavoritesVisualFolderDeckOverlay(
    engine: IgonsoEngine,
    expanded: Boolean,
    topBarBottomOffset: Dp,
    selectedSlot: Int?,
    folders: List<FavoriteFolder>,
    totalCount: Int,
    allCoverUrls: List<String>,
    coverUrlsBySlot: Map<Int, List<String>>,
    sortOrder: FavoritesSortOrder,
    onSelectSortOrder: (FavoritesSortOrder) -> Unit,
    onSelectSlot: (Int?) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val motion = motionEnabled()
    BackHandler(enabled = expanded) { onDismiss() }

    val fanProgress = remember { Animatable(0f) }
    LaunchedEffect(expanded, motion) {
        if (expanded) {
            if (motion) {
                fanProgress.snapTo(0f)
                fanProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(dampingRatio = 0.74f, stiffness = 420f),
                )
            } else {
                fanProgress.snapTo(1f)
            }
        } else {
            fanProgress.snapTo(0f)
        }
    }

    val topBackdropBrush = remember {
        Brush.verticalGradient(
            0.00f to Color.Black.copy(alpha = 0.95f),
            0.56f to Color.Black.copy(alpha = 0.88f),
            0.80f to Color.Black.copy(alpha = 0.56f),
            0.93f to Color.Black.copy(alpha = 0.20f),
            1.00f to Color.Transparent,
        )
    }

    Box(modifier = modifier.fillMaxSize()) {
        // Silk dim backdrop scrim: tap anywhere below to dismiss
        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn(tween(durationMillis = if (motion) 180 else 0)),
            exit = fadeOut(tween(durationMillis = if (motion) 140 else 0)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.58f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss,
                    ),
            )
        }

        // Frameless Album-Sleeve Deck Curtain
        AnimatedVisibility(
            visible = expanded,
            modifier = Modifier.align(Alignment.TopCenter),
            enter = fadeIn(tween(if (motion) 170 else 0)) + expandVertically(
                animationSpec = if (motion) spring(dampingRatio = 0.86f, stiffness = 480f) else tween(0),
                expandFrom = Alignment.Top,
            ),
            exit = fadeOut(tween(if (motion) 130 else 0)) + shrinkVertically(
                animationSpec = tween(if (motion) 150 else 0, easing = FastOutSlowInEasing),
                shrinkTowards = Alignment.Top,
            ),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(topBackdropBrush)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss,
                    )
                    .padding(top = topBarBottomOffset + 4.dp, bottom = 30.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val fan = fanProgress.value
                val totalCards = 1 + folders.size
                if (totalCards <= 3) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        FolderArchiveCard(
                            engine = engine,
                            name = "全部收藏",
                            count = totalCount,
                            accentDotColor = null,
                            coverUrls = allCoverUrls,
                            selected = selectedSlot == null,
                            fanProgress = fan,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelectSlot(null)
                                onDismiss()
                            },
                        )
                        folders.forEach { folder ->
                            FolderArchiveCard(
                                engine = engine,
                                name = folder.name,
                                count = folder.count,
                                accentDotColor = Color(folder.colorHex),
                                coverUrls = coverUrlsBySlot[folder.slot].orEmpty(),
                                selected = selectedSlot == folder.slot,
                                fanProgress = fan,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelectSlot(folder.slot)
                                    onDismiss()
                                },
                            )
                        }
                    }
                } else {
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        item(key = "deck_folder_all") {
                            FolderArchiveCard(
                                engine = engine,
                                name = "全部收藏",
                                count = totalCount,
                                accentDotColor = null,
                                coverUrls = allCoverUrls,
                                selected = selectedSlot == null,
                                fanProgress = fan,
                                modifier = Modifier.width(DeckCardWidth),
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelectSlot(null)
                                    onDismiss()
                                },
                            )
                        }
                        items(folders, key = { "deck_folder_${it.slot}" }) { folder ->
                            FolderArchiveCard(
                                engine = engine,
                                name = folder.name,
                                count = folder.count,
                                accentDotColor = Color(folder.colorHex),
                                coverUrls = coverUrlsBySlot[folder.slot].orEmpty(),
                                selected = selectedSlot == folder.slot,
                                fanProgress = fan,
                                modifier = Modifier.width(DeckCardWidth),
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelectSlot(folder.slot)
                                    onDismiss()
                                },
                            )
                        }
                    }
                }

                // Compact Cloud Sort Order strip (keeps E-Hentai native fs_f / fs_p ordering effortless)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "云端排序",
                        color = Color(0xFF74747E),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    FavoritesSortOrder.entries.forEach { order ->
                        val active = sortOrder == order
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(
                                    if (active) Color.White.copy(alpha = 0.14f)
                                    else Color.White.copy(alpha = 0.05f)
                                )
                                .border(
                                    width = 0.5.dp,
                                    color = Color.White.copy(alpha = if (active) 0.28f else 0.06f),
                                    shape = RoundedCornerShape(6.dp),
                                )
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelectSortOrder(order)
                                    onDismiss()
                                }
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                        ) {
                            Text(
                                text = order.label,
                                color = if (active) SilkFeatheredGradients.OpticalPureWhite else Color(0xFF9E9EA8),
                                fontSize = 11.5.sp,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FolderArchiveCard(
    engine: IgonsoEngine,
    name: String,
    count: Int,
    accentDotColor: Color?,
    coverUrls: List<String>,
    selected: Boolean,
    fanProgress: Float,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val cardShape = RoundedCornerShape(12.dp)
    val bgBrush = remember(selected) {
        if (selected) {
            Brush.verticalGradient(
                0.0f to Color(0xCC222228),
                1.0f to Color(0xE6141418),
            )
        } else {
            Brush.verticalGradient(
                0.0f to Color(0x9916161B),
                1.0f to Color(0xCC0E0E11),
            )
        }
    }

    Column(
        modifier = modifier
            .height(DeckCardHeight)
            .graphicsLayer {
                alpha = if (selected) 1f else 0.82f
                translationY = if (selected) -2f else 0f
            }
            .clip(cardShape)
            .background(bgBrush)
            .border(
                width = 0.6.dp,
                brush = Brush.verticalGradient(
                    0.0f to Color.White.copy(alpha = if (selected) 0.24f else 0.08f),
                    1.0f to Color.White.copy(alpha = 0.02f),
                ),
                shape = cardShape,
            )
            .clickable(role = Role.Button, onClick = onClick)
            .padding(start = 8.dp, end = 8.dp, top = 10.dp, bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        // 3-cover spring-fanned album sleeve stack
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(82.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (coverUrls.isEmpty()) {
                Box(
                    modifier = Modifier
                        .size(width = 52.dp, height = 72.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xFF101013))
                        .border(0.6.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(6.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Bookmarks,
                        contentDescription = null,
                        tint = accentDotColor?.copy(alpha = 0.72f) ?: Color(0xFF56565E),
                        modifier = Modifier.size(18.dp),
                    )
                }
            } else {
                coverUrls.getOrNull(1)?.let { leftUrl ->
                    MiniStackedCover(
                        engine = engine,
                        coverUrl = leftUrl,
                        isWing = true,
                        modifier = Modifier
                            .offset(x = (-20f * fanProgress).dp, y = (3f * fanProgress).dp)
                            .graphicsLayer {
                                rotationZ = -9f * fanProgress
                                alpha = 0.55f + 0.22f * fanProgress
                            },
                    )
                }
                coverUrls.getOrNull(2)?.let { rightUrl ->
                    MiniStackedCover(
                        engine = engine,
                        coverUrl = rightUrl,
                        isWing = true,
                        modifier = Modifier
                            .offset(x = (20f * fanProgress).dp, y = (3f * fanProgress).dp)
                            .graphicsLayer {
                                rotationZ = 9f * fanProgress
                                alpha = 0.55f + 0.22f * fanProgress
                            },
                    )
                }
                MiniStackedCover(
                    engine = engine,
                    coverUrl = coverUrls.first(),
                    elevated = true,
                )
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (accentDotColor != null) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(accentDotColor),
                    )
                }
                Text(
                    text = name,
                    fontSize = 12.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = if (selected) Color.White else Color(0xFFD0D0D8),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = if (count > 0) "$count 本" else "空",
                fontSize = 10.5.sp,
                color = if (selected) Color(0xFFA8A8B2) else Color(0xFF6E6E78),
                maxLines = 1,
            )
            // Bottom monochrome optical pure-white hairline selection indicator
            Box(
                modifier = Modifier
                    .padding(top = 3.dp)
                    .width(if (selected) 18.dp else 0.dp)
                    .height(2.dp)
                    .clip(CircleShape)
                    .background(SilkFeatheredGradients.OpticalPureWhite),
            )
        }
    }
}

@Composable
private fun MiniStackedCover(
    engine: IgonsoEngine,
    coverUrl: String,
    elevated: Boolean = false,
    isWing: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(6.dp)
    val width = if (isWing) 46.dp else 54.dp
    val height = if (isWing) 64.dp else 74.dp
    Box(
        modifier = modifier
            .size(width = width, height = height)
            .then(
                if (elevated) {
                    Modifier.shadow(10.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
                } else {
                    Modifier
                },
            )
            .clip(shape)
            .background(Color(0xFF1A1A20))
            .border(
                width = 0.6.dp,
                color = Color.White.copy(alpha = if (elevated) 0.24f else 0.10f),
                shape = shape,
            ),
    ) {
        EhAsyncBitmapImage(
            engine = engine,
            url = coverUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            allowTapRetry = false,
            modifier = Modifier.fillMaxSize(),
        )
    }
}
