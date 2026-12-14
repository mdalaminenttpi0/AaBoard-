package com.example.ime

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.automirrored.filled.KeyboardReturn
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.EmojiEmotions
import androidx.compose.material.icons.filled.KeyboardHide
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.ClipboardItem
import com.example.data.KeyboardHideConfig
import com.example.data.KeyboardThemePalette
import com.example.engine.NumberHiddenKeys
import com.example.ui.theme.BanglaBodyFontFamily
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

internal data class KeyPreviewInfo(
    val label: String,
    val centerX: Float,
    val topY: Float
)

/**
 * Draws a 3D Crystal Glass extruded bevel base + soft refractive caustic drop shadow underneath
 * the keycap face, and translates the crystal cap downward when pressed for tactile key-travel.
 */
@Composable
private fun Modifier.tactile3dKeyBase(
    faceColor: Color,
    isLight: Boolean,
    corner: Dp,
    pressed: Boolean,
    enabled3d: Boolean,
    accentColor: Color = Color(0xFF38BDF8)
): Modifier {
    val crystalBaseColor = remember(faceColor, isLight, accentColor) {
        if (isLight) {
            lerp(lerp(faceColor, Color(0xFF64748B), 0.28f), accentColor, 0.10f).copy(alpha = 0.88f)
        } else {
            lerp(lerp(faceColor, Color.Black, 0.56f), accentColor, 0.16f).copy(alpha = 0.92f)
        }
    }
    val crystalEdgeHighlight = remember(isLight, accentColor) {
        if (isLight) Color.White.copy(alpha = 0.58f) else accentColor.copy(alpha = 0.28f)
    }
    val shadowColor = remember(isLight) {
        if (isLight) Color(0xFF0F172A).copy(alpha = 0.20f) else Color.Black.copy(alpha = 0.58f)
    }
    val pressTravel by animateDpAsState(
        targetValue = if (pressed && enabled3d) 2.5.dp else 0.dp,
        animationSpec = spring(stiffness = 1200f),
        label = "key_travel"
    )

    return this
        .drawBehind {
            val radiusPx = corner.toPx()
            val cr = CornerRadius(radiusPx, radiusPx)
            if (enabled3d) {
                val dropPx = if (pressed) 2.dp.toPx() else 5.dp.toPx()
                val skirtPx = if (pressed) 1.5.dp.toPx() else 3.8.dp.toPx()
                // Soft ambient ground shadow
                drawRoundRect(
                    color = shadowColor,
                    topLeft = Offset(0.6.dp.toPx(), dropPx),
                    size = Size(size.width - 1.2.dp.toPx(), size.height),
                    cornerRadius = cr
                )
                // Extruded 3D crystal prism base skirt
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(crystalBaseColor, crystalBaseColor.copy(alpha = 0.72f))
                    ),
                    topLeft = Offset(0f, skirtPx),
                    size = Size(size.width, size.height),
                    cornerRadius = cr
                )
                // Subtle refractive crystal rim along the bottom bevel lip
                drawRoundRect(
                    color = crystalEdgeHighlight,
                    topLeft = Offset(1.dp.toPx(), skirtPx + size.height - 1.4.dp.toPx()),
                    size = Size((size.width - 2.dp.toPx()).coerceAtLeast(0f), 1.1.dp.toPx()),
                    cornerRadius = CornerRadius(radiusPx, radiusPx)
                )
            } else {
                drawRoundRect(
                    color = shadowColor.copy(alpha = 0.25f),
                    topLeft = Offset(0f, 1.5.dp.toPx()),
                    size = Size(size.width, size.height),
                    cornerRadius = cr
                )
            }
        }
        .offset { IntOffset(0, pressTravel.roundToPx()) }
}

@Composable
private fun keycapFaceBrush(
    baseColor: Color,
    isLight: Boolean,
    pressed: Boolean,
    primaryColor: Color,
    enabled3d: Boolean
): Brush {
    val effectiveBase = if (pressed) lerp(baseColor, primaryColor, 0.38f) else baseColor
    if (!enabled3d) {
        return Brush.verticalGradient(listOf(effectiveBase, effectiveBase))
    }
    // Frosted translucent 3D crystal glass body with cool diagonal light depth
    val crystalAlpha = (effectiveBase.alpha * if (isLight) 0.90f else 0.84f).coerceIn(0.42f, 0.94f)
    val topGlass = lerp(effectiveBase, Color.White, if (isLight) 0.62f else 0.30f).copy(alpha = (crystalAlpha + 0.06f).coerceAtMost(0.96f))
    val midGlass = effectiveBase.copy(alpha = crystalAlpha)
    val bottomGlass = lerp(effectiveBase, primaryColor, if (isLight) 0.08f else 0.16f).copy(alpha = (crystalAlpha + 0.04f).coerceAtMost(0.95f))
    return Brush.verticalGradient(colors = listOf(topGlass, midGlass, bottomGlass))
}

@Composable
private fun crystalGlassBorderBrush(
    isLight: Boolean,
    accentColor: Color,
    pressed: Boolean,
    enabled3d: Boolean
): Brush {
    if (!enabled3d) {
        val edge = if (isLight) Color.Black.copy(alpha = 0.09f) else Color.White.copy(alpha = 0.10f)
        return Brush.verticalGradient(listOf(edge, edge))
    }
    val topSpec = if (pressed) {
        accentColor.copy(alpha = 0.92f)
    } else if (isLight) {
        Color.White.copy(alpha = 0.96f)
    } else {
        Color.White.copy(alpha = 0.56f)
    }
    val midRefract = if (isLight) {
        accentColor.copy(alpha = 0.24f)
    } else {
        accentColor.copy(alpha = 0.32f)
    }
    val bottomEdge = if (isLight) {
        Color(0xFF0F172A).copy(alpha = 0.16f)
    } else {
        Color.White.copy(alpha = 0.14f)
    }
    return Brush.linearGradient(colors = listOf(topSpec, midRefract, bottomEdge))
}

private fun Modifier.crystalGlassSheen(
    isLight: Boolean,
    accentColor: Color,
    corner: Dp,
    pressed: Boolean,
    enabled3d: Boolean
): Modifier {
    if (!enabled3d) return this
    return this.drawBehind {
        val radiusPx = corner.toPx()
        // Upper crystal glass specular gloss reflection (top ~48% of keycap)
        val sheenHeight = size.height * 0.48f
        drawRoundRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = if (isLight) 0.62f else 0.32f),
                    Color.White.copy(alpha = if (isLight) 0.18f else 0.08f),
                    Color.Transparent
                ),
                startY = 0f,
                endY = sheenHeight
            ),
            topLeft = Offset(1.dp.toPx(), 0.5.dp.toPx()),
            size = Size((size.width - 2.dp.toPx()).coerceAtLeast(0f), sheenHeight),
            cornerRadius = CornerRadius(radiusPx, radiusPx)
        )
        // Diagonal crystal prism gleam across top-left facet
        drawRoundRect(
            brush = Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = if (isLight) 0.36f else 0.18f),
                    Color.Transparent,
                    accentColor.copy(alpha = if (pressed) 0.28f else 0.12f)
                )
            ),
            topLeft = Offset.Zero,
            size = size,
            cornerRadius = CornerRadius(radiusPx, radiusPx)
        )
        // Bottom inner caustic light bounce
        val causticHeight = size.height * 0.24f
        drawRoundRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color.Transparent,
                    (if (pressed) accentColor else Color.White).copy(alpha = if (isLight) 0.26f else 0.15f)
                ),
                startY = size.height - causticHeight,
                endY = size.height
            ),
            topLeft = Offset(1.dp.toPx(), size.height - causticHeight),
            size = Size((size.width - 2.dp.toPx()).coerceAtLeast(0f), causticHeight),
            cornerRadius = CornerRadius(radiusPx, radiusPx)
        )
    }
}

@Composable
internal fun BanglaVowelsQuickStrip(
    palette: KeyboardThemePalette,
    corner: Dp,
    tactile3dEnabled: Boolean,
    showConjuncts: Boolean = false,
    onToggleConjuncts: (() -> Unit)? = null,
    onVowelClick: (String) -> Unit
) {
    val glyphs = if (showConjuncts) {
        NumberHiddenKeys.banglaCommonConjuncts
    } else {
        NumberHiddenKeys.banglaIndependentVowels
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(bottom = 5.dp)
            .testTag("bangla_vowels_strip"),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onToggleConjuncts != null) {
            val toggleBg = if (showConjuncts) palette.primaryColor else palette.specialKeyBgColor
            val topRim = if (palette.isLight && !showConjuncts) Color.White.copy(alpha = 0.8f) else Color.White.copy(alpha = 0.22f)
            Box(
                modifier = Modifier
                    .height(34.dp)
                    .tactile3dKeyBase(
                        faceColor = toggleBg,
                        isLight = palette.isLight && !showConjuncts,
                        corner = corner,
                        pressed = false,
                        enabled3d = tactile3dEnabled
                    )
                    .clip(RoundedCornerShape(corner))
                    .background(
                        keycapFaceBrush(
                            baseColor = toggleBg,
                            isLight = palette.isLight && !showConjuncts,
                            pressed = false,
                            primaryColor = palette.primaryColor,
                            enabled3d = tactile3dEnabled
                        )
                    )
                    .border(1.dp, topRim, RoundedCornerShape(corner))
                    .clickable { onToggleConjuncts() }
                    .padding(horizontal = 8.dp)
                    .testTag("bangla_strip_mode_toggle"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (showConjuncts) "অ-ঔ" else "যুক্ত",
                    color = if (showConjuncts) Color.White else palette.accentColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = BanglaBodyFontFamily,
                    maxLines = 1
                )
            }
        }
        glyphs.forEach { glyph ->
            KeyButton(
                label = glyph,
                palette = palette,
                corner = corner,
                keyHeight = 34.dp,
                fontSizeSp = if (glyph.length > 1) 14 else 15,
                overrideFont = BanglaBodyFontFamily,
                tactile3dEnabled = tactile3dEnabled,
                modifier = Modifier
                    .width(if (glyph.length > 1) 40.dp else 34.dp)
                    .testTag("vowel_key_$glyph"),
                onClick = { onVowelClick(glyph) }
            )
        }
    }
}

@Composable
internal fun QuickPhrasesDrawerPanel(
    palette: KeyboardThemePalette,
    tactile3dEnabled: Boolean = true,
    customPhrases: List<String> = emptyList(),
    latestClipboardText: String = "",
    onSaveClipboardPhrase: (() -> Unit)? = null,
    onDeleteCustomPhrase: ((String) -> Unit)? = null,
    onPhraseSelected: (String) -> Unit,
    onBackToAlpha: () -> Unit
) {
    val myPhrasesTabId = "my_phrases"
    var selectedCategoryId by remember {
        mutableStateOf(
            if (customPhrases.isNotEmpty()) myPhrasesTabId
            else NumberHiddenKeys.quickPhraseCategories.first().id
        )
    }
    val isMyPhrasesSelected = selectedCategoryId == myPhrasesTabId
    val activeCategory = NumberHiddenKeys.quickPhraseCategories.firstOrNull {
        it.id == selectedCategoryId
    } ?: NumberHiddenKeys.quickPhraseCategories.first()
    val chipRim = if (palette.isLight) Color.White.copy(alpha = 0.78f) else Color.White.copy(alpha = 0.16f)

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SpecialTextKey(
                label = "ABC",
                palette = palette,
                corner = 8.dp,
                keyHeight = 38.dp,
                tactile3dEnabled = tactile3dEnabled,
                modifier = Modifier.width(52.dp),
                onClick = onBackToAlpha
            )

            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // User's own saved quick phrases tab
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isMyPhrasesSelected) palette.primaryColor else palette.specialKeyBgColor)
                        .then(
                            if (tactile3dEnabled) Modifier.border(1.dp, chipRim, RoundedCornerShape(8.dp)) else Modifier
                        )
                        .clickable { selectedCategoryId = myPhrasesTabId }
                        .padding(horizontal = 10.dp, vertical = 7.dp)
                        .testTag("phrase_cat_my_phrases")
                ) {
                    val myLabel = if (customPhrases.isNotEmpty()) {
                        "আমার বাক্য (${customPhrases.size})"
                    } else {
                        "আমার বাক্য"
                    }
                    Text(
                        text = myLabel,
                        color = if (isMyPhrasesSelected) Color.White else palette.keyTextColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = BanglaBodyFontFamily
                    )
                }

                NumberHiddenKeys.quickPhraseCategories.forEach { cat ->
                    val selected = !isMyPhrasesSelected && cat.id == activeCategory.id
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selected) palette.primaryColor else palette.specialKeyBgColor)
                            .then(
                                if (tactile3dEnabled) Modifier.border(1.dp, chipRim, RoundedCornerShape(8.dp)) else Modifier
                            )
                            .clickable { selectedCategoryId = cat.id }
                            .padding(horizontal = 10.dp, vertical = 7.dp)
                            .testTag("phrase_cat_${cat.id}")
                    ) {
                        Text(
                            text = cat.label,
                            color = if (selected) Color.White else palette.keyTextColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = BanglaBodyFontFamily
                        )
                    }
                }
            }
        }

        if (isMyPhrasesSelected) {
            val cleanClip = latestClipboardText.trim().replace("\n", " ")
            if (cleanClip.isNotEmpty() && onSaveClipboardPhrase != null) {
                val alreadySaved = customPhrases.any { it.equals(cleanClip, ignoreCase = true) }
                if (!alreadySaved) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 5.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.primaryColor.copy(alpha = 0.14f))
                            .border(1.dp, palette.primaryColor.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                            .clickable { onSaveClipboardPhrase() }
                            .padding(horizontal = 10.dp, vertical = 7.dp)
                            .testTag("save_clipboard_as_phrase_btn"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "Save clipboard as quick phrase",
                            tint = palette.primaryColor,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "ক্লিপবোর্ড সেভ করুন: \"$cleanClip\"",
                            color = palette.keyTextColor,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = BanglaBodyFontFamily,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            if (customPhrases.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(144.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.keyBgColor.copy(alpha = 0.55f))
                        .padding(16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "কোনো কাস্টম বাক্য সেভ করা নেই। যেকোনো লেখা কপি করে এখান থেকে ১ ট্যাপে সেভ করুন।",
                        color = palette.keyTextColor.copy(alpha = 0.72f),
                        fontSize = 12.sp,
                        fontFamily = BanglaBodyFontFamily
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(146.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    items(customPhrases, key = { it }) { phrase ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    keycapFaceBrush(
                                        baseColor = palette.keyBgColor,
                                        isLight = palette.isLight,
                                        pressed = false,
                                        primaryColor = palette.primaryColor,
                                        enabled3d = tactile3dEnabled
                                    )
                                )
                                .border(
                                    1.dp,
                                    if (tactile3dEnabled) chipRim else palette.primaryColor.copy(alpha = 0.16f),
                                    RoundedCornerShape(10.dp)
                                )
                                .clickable { onPhraseSelected(phrase) }
                                .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
                                .testTag("custom_phrase_item"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = phrase,
                                color = palette.keyTextColor,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Medium,
                                fontFamily = BanglaBodyFontFamily,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (onDeleteCustomPhrase != null) {
                                IconButton(
                                    onClick = { onDeleteCustomPhrase(phrase) },
                                    modifier = Modifier
                                        .size(34.dp)
                                        .testTag("delete_custom_phrase_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.DeleteOutline,
                                        contentDescription = "Delete saved phrase",
                                        tint = palette.keyTextColor.copy(alpha = 0.65f),
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(172.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                items(activeCategory.phrases) { phrase ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                keycapFaceBrush(
                                    baseColor = palette.keyBgColor,
                                    isLight = palette.isLight,
                                    pressed = false,
                                    primaryColor = palette.primaryColor,
                                    enabled3d = tactile3dEnabled
                                )
                            )
                            .border(
                                1.dp,
                                if (tactile3dEnabled) chipRim else palette.primaryColor.copy(alpha = 0.16f),
                                RoundedCornerShape(10.dp)
                            )
                            .clickable { onPhraseSelected(phrase) }
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                            .testTag("quick_phrase_item")
                    ) {
                        Text(
                            text = phrase,
                            color = palette.keyTextColor,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            fontFamily = BanglaBodyFontFamily,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun ClipboardDrawerPanel(
    items: List<ClipboardItem>,
    palette: KeyboardThemePalette,
    tactile3dEnabled: Boolean = true,
    onPasteItem: (ClipboardItem) -> Unit,
    onTogglePin: (String) -> Unit,
    onDeleteItem: (String) -> Unit,
    onClearUnpinned: () -> Unit,
    onBackToAlpha: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            SpecialTextKey(
                label = "ABC",
                palette = palette,
                corner = 8.dp,
                keyHeight = 38.dp,
                tactile3dEnabled = tactile3dEnabled,
                modifier = Modifier.width(56.dp),
                onClick = onBackToAlpha
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.ContentPaste,
                    contentDescription = null,
                    tint = palette.accentColor,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = "Clipboard (${items.size})",
                    color = palette.keyTextColor,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(palette.specialKeyBgColor)
                    .clickable { onClearUnpinned() }
                    .padding(horizontal = 10.dp, vertical = 8.dp)
                    .testTag("clipboard_clear_button")
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.DeleteSweep,
                        contentDescription = "Clear unpinned clipboard items",
                        tint = palette.accentColor,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "Clear",
                        color = palette.keyTextColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        if (items.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(172.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.keyBgColor.copy(alpha = 0.6f))
                    .padding(16.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Copied text appears here automatically for 1-tap bilingual paste.",
                    color = palette.keyTextColor.copy(alpha = 0.72f),
                    fontSize = 12.sp,
                    fontFamily = BanglaBodyFontFamily
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(172.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                items(items, key = { it.id }) { clip ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (clip.isPinned) palette.primaryColor.copy(alpha = 0.18f)
                                else palette.keyBgColor
                            )
                            .border(
                                width = if (clip.isPinned) 1.dp else 0.dp,
                                color = if (clip.isPinned) palette.primaryColor.copy(alpha = 0.5f) else Color.Transparent,
                                shape = RoundedCornerShape(10.dp)
                            )
                            .clickable { onPasteItem(clip) }
                            .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp)
                            .testTag("clipboard_item_${clip.id}"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = clip.text,
                            color = palette.keyTextColor,
                            fontSize = 13.sp,
                            fontFamily = BanglaBodyFontFamily,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = { onTogglePin(clip.id) },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = if (clip.isPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                                contentDescription = if (clip.isPinned) "Unpin snippet" else "Pin snippet",
                                tint = if (clip.isPinned) palette.accentColor else palette.keyTextColor.copy(alpha = 0.6f),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        IconButton(
                            onClick = { onDeleteItem(clip.id) },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.DeleteOutline,
                                contentDescription = "Delete snippet",
                                tint = palette.keyTextColor.copy(alpha = 0.6f),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SymbolsKeyboardPanel(
    palette: KeyboardThemePalette,
    keyCorner: Dp,
    keyHeight: Dp,
    numberRowHeight: Dp,
    isBangla: Boolean,
    hideConfig: KeyboardHideConfig,
    tactile3dEnabled: Boolean = true,
    onSymbolTap: (String) -> Unit,
    onShowHiddenOptions: (anchorLabel: String, options: List<String>) -> Unit,
    onBackspace: () -> Unit,
    onSpace: () -> Unit,
    onEnter: () -> Unit,
    onSwitchToAlpha: () -> Unit,
    onEmojiPanelTap: (() -> Unit)? = null,
    onHideKeyboardClick: (() -> Unit)? = null
) {
    // 0 = Main numbers & symbols, 1 = Extra symbols / Bangla vowels, 2 = Fractions, Superscripts & Subscripts (⅔⅓⅘⁶₆)
    var pageIndex by remember { mutableStateOf(0) }

    val digits = if (isBangla) {
        listOf("১", "২", "৩", "৪", "৫", "৬", "৭", "৮", "৯", "০")
    } else {
        listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")
    }
    val sym1Page1 = listOf("@", "#", "৳", "$", "%", "&", "-", "+", "(", ")")
    val sym2Page1 = listOf("*", "\"", "'", ":", ";", "!", "?", "/", "_")

    val sym0Page2 = if (isBangla) {
        listOf("অ", "আ", "ই", "ঈ", "উ", "ঊ", "ঋ", "এ", "ঐ", "ও")
    } else {
        listOf("~", "\\", "|", "{", "}", "[", "]", "<", ">", "=")
    }
    val sym1Page2 = if (isBangla) {
        listOf("ঔ", "ৎ", "ং", "ঃ", "ঁ", "৳", "~", "\\", "|", "=")
    } else {
        listOf("€", "£", "¥", "₹", "^", "°", "•", "©", "®", "™")
    }
    val sym2Page2 = listOf("±", "×", "÷", "√", "π", "≠", "≈", "∞", "—")

    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        when (pageIndex) {
            0 -> {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    digits.forEach { d ->
                        val variants = NumberHiddenKeys.variantsForNumberKey(d)
                        val hint = if (!hideConfig.hideKeyHints) NumberHiddenKeys.hintForNumberKey(d) else null
                        KeyButton(
                            label = d,
                            subLabel = hint,
                            palette = palette,
                            corner = keyCorner,
                            keyHeight = numberRowHeight,
                            overrideFont = if (isBangla) BanglaBodyFontFamily else null,
                            tactile3dEnabled = tactile3dEnabled,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("sym_num_key_$d"),
                            onLongClick = if (!hideConfig.hideLongPressKeys && variants.isNotEmpty()) {
                                { onShowHiddenOptions(d, variants) }
                            } else null,
                            onClick = { onSymbolTap(d) }
                        )
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    sym1Page1.forEach { s ->
                        KeyButton(
                            label = s,
                            palette = palette,
                            corner = keyCorner,
                            keyHeight = keyHeight,
                            tactile3dEnabled = tactile3dEnabled,
                            modifier = Modifier.weight(1f),
                            onClick = { onSymbolTap(s) }
                        )
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    SpecialTextKey(
                        label = if (isBangla) "১⁄২" else "½²",
                        palette = palette,
                        corner = keyCorner,
                        keyHeight = keyHeight,
                        tactile3dEnabled = tactile3dEnabled,
                        modifier = Modifier
                            .weight(1.35f)
                            .testTag("symbols_page_toggle"),
                        onClick = { pageIndex = 2 }
                    )
                    sym2Page1.forEach { s ->
                        KeyButton(
                            label = s,
                            palette = palette,
                            corner = keyCorner,
                            keyHeight = keyHeight,
                            tactile3dEnabled = tactile3dEnabled,
                            modifier = Modifier.weight(1f),
                            onClick = { onSymbolTap(s) }
                        )
                    }
                    RepeatBackspaceKey(
                        palette = palette,
                        corner = keyCorner,
                        keyHeight = keyHeight,
                        tactile3dEnabled = tactile3dEnabled,
                        modifier = Modifier.weight(1.35f),
                        onBackspace = onBackspace
                    )
                }
            }

            2 -> {
                // Dedicated Fractions page: Bangla fractions/ordinals (১/২, ১/৩, ৪/৫, ১ম...) in Bangla, Unicode fractions/powers in English
                val row1Items = if (isBangla) NumberHiddenKeys.banglaFractionsRow1 else NumberHiddenKeys.commonFractionsRow
                val row2Items = if (isBangla) NumberHiddenKeys.banglaFractionsRow2 else NumberHiddenKeys.commonPowersRow
                val row3Items = if (isBangla) NumberHiddenKeys.banglaOrdinalsRow else NumberHiddenKeys.commonSubscriptsRow.take(9)
                val fontSp = if (isBangla) 12 else 15

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("symbols_fractions_row"),
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    row1Items.forEach { frac ->
                        KeyButton(
                            label = frac,
                            palette = palette,
                            corner = keyCorner,
                            keyHeight = numberRowHeight,
                            fontSizeSp = fontSp,
                            overrideFont = if (isBangla) BanglaBodyFontFamily else null,
                            tactile3dEnabled = tactile3dEnabled,
                            modifier = Modifier.weight(1f),
                            onClick = { onSymbolTap(frac) }
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("symbols_powers_row"),
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    row2Items.forEach { item ->
                        KeyButton(
                            label = item,
                            palette = palette,
                            corner = keyCorner,
                            keyHeight = keyHeight,
                            fontSizeSp = if (isBangla) 12 else 16,
                            overrideFont = if (isBangla) BanglaBodyFontFamily else null,
                            tactile3dEnabled = tactile3dEnabled,
                            modifier = Modifier.weight(1f),
                            onClick = { onSymbolTap(item) }
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("symbols_subscripts_row"),
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    SpecialTextKey(
                        label = if (isBangla) "অ-ঔ" else "=\\<",
                        palette = palette,
                        corner = keyCorner,
                        keyHeight = keyHeight,
                        tactile3dEnabled = tactile3dEnabled,
                        modifier = Modifier
                            .weight(1.35f)
                            .testTag("symbols_page_toggle"),
                        onClick = { pageIndex = 1 }
                    )
                    row3Items.forEach { item ->
                        KeyButton(
                            label = item,
                            palette = palette,
                            corner = keyCorner,
                            keyHeight = keyHeight,
                            fontSizeSp = if (isBangla) 12 else 16,
                            overrideFont = if (isBangla) BanglaBodyFontFamily else null,
                            tactile3dEnabled = tactile3dEnabled,
                            modifier = Modifier.weight(1f),
                            onClick = { onSymbolTap(item) }
                        )
                    }
                    RepeatBackspaceKey(
                        palette = palette,
                        corner = keyCorner,
                        keyHeight = keyHeight,
                        tactile3dEnabled = tactile3dEnabled,
                        modifier = Modifier.weight(1.35f),
                        onBackspace = onBackspace
                    )
                }
            }

            else -> {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    sym0Page2.forEach { s ->
                        KeyButton(
                            label = s,
                            palette = palette,
                            corner = keyCorner,
                            keyHeight = numberRowHeight,
                            fontSizeSp = 15,
                            overrideFont = if (isBangla) BanglaBodyFontFamily else null,
                            tactile3dEnabled = tactile3dEnabled,
                            modifier = Modifier.weight(1f),
                            onClick = { onSymbolTap(s) }
                        )
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    sym1Page2.forEach { s ->
                        KeyButton(
                            label = s,
                            palette = palette,
                            corner = keyCorner,
                            keyHeight = keyHeight,
                            fontSizeSp = 16,
                            overrideFont = if (isBangla) BanglaBodyFontFamily else null,
                            tactile3dEnabled = tactile3dEnabled,
                            modifier = Modifier.weight(1f),
                            onClick = { onSymbolTap(s) }
                        )
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    SpecialTextKey(
                        label = "123",
                        palette = palette,
                        corner = keyCorner,
                        keyHeight = keyHeight,
                        tactile3dEnabled = tactile3dEnabled,
                        modifier = Modifier
                            .weight(1.35f)
                            .testTag("symbols_page_toggle"),
                        onClick = { pageIndex = 0 }
                    )
                    sym2Page2.forEach { s ->
                        KeyButton(
                            label = s,
                            palette = palette,
                            corner = keyCorner,
                            keyHeight = keyHeight,
                            fontSizeSp = 16,
                            tactile3dEnabled = tactile3dEnabled,
                            modifier = Modifier.weight(1f),
                            onClick = { onSymbolTap(s) }
                        )
                    }
                    RepeatBackspaceKey(
                        palette = palette,
                        corner = keyCorner,
                        keyHeight = keyHeight,
                        tactile3dEnabled = tactile3dEnabled,
                        modifier = Modifier.weight(1.35f),
                        onBackspace = onBackspace
                    )
                }
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            SpecialTextKey(
                label = if (isBangla) "অবক" else "ABC",
                palette = palette,
                corner = keyCorner,
                keyHeight = keyHeight,
                tactile3dEnabled = tactile3dEnabled,
                modifier = Modifier.weight(1.5f),
                onClick = onSwitchToAlpha
            )
            KeyButton(
                label = ",",
                palette = palette,
                corner = keyCorner,
                keyHeight = keyHeight,
                tactile3dEnabled = tactile3dEnabled,
                modifier = Modifier
                    .weight(0.95f)
                    .testTag("sym_comma_key"),
                onClick = { onSymbolTap(",") }
            )
            KeyButton(
                label = "Space",
                palette = palette,
                corner = keyCorner,
                keyHeight = keyHeight,
                fontSizeSp = 13,
                tactile3dEnabled = tactile3dEnabled,
                modifier = Modifier.weight(2.9f),
                onClick = onSpace
            )
            if (onEmojiPanelTap != null && !hideConfig.hideEmojiKey) {
                SpecialIconKey(
                    icon = Icons.Default.EmojiEmotions,
                    contentDescription = "Emoji picker",
                    palette = palette,
                    corner = keyCorner,
                    keyHeight = keyHeight,
                    isActive = false,
                    tactile3dEnabled = tactile3dEnabled,
                    modifier = Modifier
                        .weight(0.85f)
                        .testTag("sym_emoji_key"),
                    onClick = onEmojiPanelTap
                )
            }
            if (!hideConfig.hidePeriodKey) {
                KeyButton(
                    label = "।",
                    palette = palette,
                    corner = keyCorner,
                    keyHeight = keyHeight,
                    overrideFont = BanglaBodyFontFamily,
                    tactile3dEnabled = tactile3dEnabled,
                    modifier = Modifier
                        .weight(0.78f)
                        .testTag("sym_dari_key"),
                    onClick = { onSymbolTap("।") }
                )
                KeyButton(
                    label = ".",
                    palette = palette,
                    corner = keyCorner,
                    keyHeight = keyHeight,
                    tactile3dEnabled = tactile3dEnabled,
                    modifier = Modifier
                        .weight(0.78f)
                        .testTag("sym_period_key"),
                    onClick = { onSymbolTap(".") }
                )
            }
            if (hideConfig.hideSuggestionBar && !hideConfig.hideKeyboardDismissKey && onHideKeyboardClick != null) {
                SpecialIconKey(
                    icon = Icons.Default.KeyboardHide,
                    contentDescription = "Hide keyboard",
                    palette = palette,
                    corner = keyCorner,
                    keyHeight = keyHeight,
                    isActive = false,
                    tactile3dEnabled = tactile3dEnabled,
                    modifier = Modifier.weight(1.0f),
                    onClick = onHideKeyboardClick
                )
            }
            SpecialIconKey(
                icon = Icons.AutoMirrored.Filled.KeyboardReturn,
                contentDescription = "Enter",
                palette = palette,
                corner = keyCorner,
                keyHeight = keyHeight,
                isActive = true,
                tactile3dEnabled = tactile3dEnabled,
                modifier = Modifier.weight(1.5f),
                onClick = onEnter
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun KeyButton(
    label: String,
    palette: KeyboardThemePalette,
    corner: Dp,
    modifier: Modifier = Modifier,
    subLabel: String? = null,
    overrideFont: FontFamily? = null,
    fontSizeSp: Int = 18,
    keyHeight: Dp = 46.dp,
    tactile3dEnabled: Boolean = true,
    onPreviewChanged: ((KeyPreviewInfo?) -> Unit)? = null,
    rootCoordinates: LayoutCoordinates? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    var ownCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }

    LaunchedEffect(pressed, label) {
        if (onPreviewChanged != null) {
            if (pressed && ownCoords?.isAttached == true && rootCoordinates?.isAttached == true) {
                val topLeft = rootCoordinates.localPositionOf(ownCoords!!, Offset.Zero)
                val size = ownCoords!!.size
                onPreviewChanged(
                    KeyPreviewInfo(
                        label = label,
                        centerX = topLeft.x + size.width / 2f,
                        topY = topLeft.y
                    )
                )
            } else if (!pressed) {
                onPreviewChanged(null)
            }
        }
    }

    Box(
        modifier = modifier
            .height(keyHeight)
            .tactile3dKeyBase(
                faceColor = palette.keyBgColor,
                isLight = palette.isLight,
                corner = corner,
                pressed = pressed,
                enabled3d = tactile3dEnabled,
                accentColor = palette.accentColor
            )
            .onGloballyPositioned { ownCoords = it }
            .clip(RoundedCornerShape(corner))
            .background(
                keycapFaceBrush(
                    baseColor = palette.keyBgColor,
                    isLight = palette.isLight,
                    pressed = pressed,
                    primaryColor = palette.primaryColor,
                    enabled3d = tactile3dEnabled
                )
            )
            .crystalGlassSheen(
                isLight = palette.isLight,
                accentColor = palette.accentColor,
                corner = corner,
                pressed = pressed,
                enabled3d = tactile3dEnabled
            )
            .border(
                width = if (tactile3dEnabled) 1.15.dp else 0.75.dp,
                brush = crystalGlassBorderBrush(
                    isLight = palette.isLight,
                    accentColor = palette.accentColor,
                    pressed = pressed,
                    enabled3d = tactile3dEnabled
                ),
                shape = RoundedCornerShape(corner)
            )
            .combinedClickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true, color = palette.primaryColor),
                onClick = onClick,
                onLongClick = onLongClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = palette.keyTextColor,
            fontSize = fontSizeSp.sp,
            fontWeight = FontWeight.Medium,
            fontFamily = overrideFont ?: MaterialTheme.typography.bodyLarge.fontFamily,
            maxLines = 1
        )
        if (!subLabel.isNullOrEmpty()) {
            Text(
                text = subLabel,
                color = palette.accentColor.copy(alpha = 0.92f),
                fontSize = if (subLabel.length >= 3) 7.sp else 9.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = BanglaBodyFontFamily,
                maxLines = 1,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 1.dp, end = 2.dp)
            )
        }
    }
}

@Composable
internal fun SpaceGlideKeyButton(
    label: String,
    palette: KeyboardThemePalette,
    corner: Dp,
    keyHeight: Dp,
    overrideFont: FontFamily?,
    glideEnabled: Boolean,
    tactile3dEnabled: Boolean = true,
    modifier: Modifier = Modifier,
    onSpaceTap: () -> Unit,
    onCursorGlide: (Int) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val stepPx = with(density) { 16.dp.toPx() }
    var isGliding by remember { mutableStateOf(false) }
    val latestGlide by rememberUpdatedState(onCursorGlide)
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    val faceColor = if (isGliding) palette.primaryColor.copy(alpha = 0.40f) else palette.keyBgColor

    Box(
        modifier = modifier
            .height(keyHeight)
            .tactile3dKeyBase(
                faceColor = faceColor,
                isLight = palette.isLight,
                corner = corner,
                pressed = pressed || isGliding,
                enabled3d = tactile3dEnabled,
                accentColor = palette.accentColor
            )
            .clip(RoundedCornerShape(corner))
            .background(
                keycapFaceBrush(
                    baseColor = faceColor,
                    isLight = palette.isLight,
                    pressed = pressed || isGliding,
                    primaryColor = palette.primaryColor,
                    enabled3d = tactile3dEnabled
                )
            )
            .crystalGlassSheen(
                isLight = palette.isLight,
                accentColor = palette.accentColor,
                corner = corner,
                pressed = pressed || isGliding,
                enabled3d = tactile3dEnabled
            )
            .border(
                width = if (isGliding) 1.35.dp else 1.15.dp,
                brush = crystalGlassBorderBrush(
                    isLight = palette.isLight,
                    accentColor = if (isGliding) palette.primaryColor else palette.accentColor,
                    pressed = pressed || isGliding,
                    enabled3d = tactile3dEnabled
                ),
                shape = RoundedCornerShape(corner)
            )
            .then(
                if (glideEnabled) {
                    Modifier.pointerInput(stepPx) {
                        var accumX = 0f
                        detectHorizontalDragGestures(
                            onDragStart = {
                                isGliding = true
                                accumX = 0f
                            },
                            onDragEnd = {
                                isGliding = false
                                accumX = 0f
                            },
                            onDragCancel = {
                                isGliding = false
                                accumX = 0f
                            },
                            onHorizontalDrag = { change, dragAmount ->
                                change.consume()
                                accumX += dragAmount
                                val steps = (accumX / stepPx).toInt()
                                if (steps != 0) {
                                    accumX -= steps * stepPx
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    latestGlide(steps)
                                }
                            }
                        )
                    }
                } else {
                    Modifier
                }
            )
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true, color = palette.primaryColor)
            ) { onSpaceTap() },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = if (isGliding) "◀  Move Cursor  ▶" else label,
            color = if (isGliding) palette.accentColor else palette.keyTextColor,
            fontSize = 12.sp,
            fontWeight = if (isGliding) FontWeight.Bold else FontWeight.Medium,
            fontFamily = overrideFont ?: MaterialTheme.typography.bodyLarge.fontFamily,
            maxLines = 1
        )
    }
}

@Composable
internal fun RepeatBackspaceKey(
    palette: KeyboardThemePalette,
    corner: Dp,
    keyHeight: Dp = 46.dp,
    tactile3dEnabled: Boolean = true,
    modifier: Modifier = Modifier,
    onSwipeDeleteWord: (() -> Unit)? = null,
    onBackspace: () -> Unit
) {
    var isHeld by remember { mutableStateOf(false) }
    var swipedWordInGesture by remember { mutableStateOf(false) }
    var didRepeat by remember { mutableStateOf(false) }
    val latestBackspace by rememberUpdatedState(onBackspace)
    val latestSwipeDelete by rememberUpdatedState(onSwipeDeleteWord)
    val haptic = LocalHapticFeedback.current
    val swipeThresholdPx = with(LocalDensity.current) { 52.dp.toPx() }

    LaunchedEffect(isHeld) {
        if (isHeld) {
            delay(380L)
            var count = 0
            while (isHeld && !swipedWordInGesture) {
                didRepeat = true
                latestBackspace()
                count++
                delay(if (count > 12) 34L else 62L)
            }
        }
    }

    Box(
        modifier = modifier
            .height(keyHeight)
            .tactile3dKeyBase(
                faceColor = palette.specialKeyBgColor,
                isLight = palette.isLight,
                corner = corner,
                pressed = isHeld,
                enabled3d = tactile3dEnabled,
                accentColor = palette.accentColor
            )
            .clip(RoundedCornerShape(corner))
            .background(
                keycapFaceBrush(
                    baseColor = palette.specialKeyBgColor,
                    isLight = palette.isLight,
                    pressed = isHeld,
                    primaryColor = palette.primaryColor,
                    enabled3d = tactile3dEnabled
                )
            )
            .crystalGlassSheen(
                isLight = palette.isLight,
                accentColor = palette.accentColor,
                corner = corner,
                pressed = isHeld,
                enabled3d = tactile3dEnabled
            )
            .border(
                width = 1.15.dp,
                brush = crystalGlassBorderBrush(
                    isLight = palette.isLight,
                    accentColor = palette.accentColor,
                    pressed = isHeld,
                    enabled3d = tactile3dEnabled
                ),
                shape = RoundedCornerShape(corner)
            )
            .semantics {
                onClick(label = "Backspace") {
                    latestBackspace()
                    true
                }
            }
            .pointerInput(swipeThresholdPx) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    isHeld = true
                    swipedWordInGesture = false
                    didRepeat = false
                    // Delete immediately on finger-down for crisp, zero-lag backspace even on rapid taps
                    latestBackspace()
                    try {
                        var dragX = 0f
                        var lastX = down.position.x
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                break
                            }
                            val dx = change.position.x - lastX
                            lastX = change.position.x
                            dragX += dx
                            if (!swipedWordInGesture && !didRepeat && latestSwipeDelete != null && dragX <= -swipeThresholdPx) {
                                swipedWordInGesture = true
                                change.consume()
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                latestSwipeDelete?.invoke()
                            }
                        }
                    } finally {
                        isHeld = false
                    }
                }
            }
            .testTag("ime_backspace_key"),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Filled.Backspace,
            contentDescription = "Backspace (swipe left to delete word)",
            tint = palette.keyTextColor,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
internal fun SpecialIconKey(
    icon: ImageVector,
    contentDescription: String,
    palette: KeyboardThemePalette,
    corner: Dp,
    isActive: Boolean,
    modifier: Modifier = Modifier,
    keyHeight: Dp = 46.dp,
    tactile3dEnabled: Boolean = true,
    isCapsLock: Boolean = false,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val bg = if (isActive) palette.primaryColor else palette.specialKeyBgColor
    val fg = if (isActive) Color.White else palette.keyTextColor

    Box(
        modifier = modifier
            .height(keyHeight)
            .tactile3dKeyBase(
                faceColor = bg,
                isLight = palette.isLight && !isActive,
                corner = corner,
                pressed = pressed,
                enabled3d = tactile3dEnabled,
                accentColor = palette.accentColor
            )
            .clip(RoundedCornerShape(corner))
            .background(
                keycapFaceBrush(
                    baseColor = bg,
                    isLight = palette.isLight && !isActive,
                    pressed = pressed,
                    primaryColor = palette.primaryColor,
                    enabled3d = tactile3dEnabled
                )
            )
            .crystalGlassSheen(
                isLight = palette.isLight && !isActive,
                accentColor = palette.accentColor,
                corner = corner,
                pressed = pressed || isActive,
                enabled3d = tactile3dEnabled
            )
            .border(
                width = 1.15.dp,
                brush = crystalGlassBorderBrush(
                    isLight = palette.isLight && !isActive,
                    accentColor = palette.accentColor,
                    pressed = pressed || isActive,
                    enabled3d = tactile3dEnabled
                ),
                shape = RoundedCornerShape(corner)
            )
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true, color = palette.primaryColor),
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = fg,
            modifier = Modifier.size(20.dp)
        )
        if (isCapsLock) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 5.dp, end = 6.dp)
                    .size(5.dp)
                    .clip(RoundedCornerShape(50))
                    .background(palette.accentColor)
            )
        }
    }
}

@Composable
internal fun SpecialTextKey(
    label: String,
    palette: KeyboardThemePalette,
    corner: Dp,
    modifier: Modifier = Modifier,
    keyHeight: Dp = 46.dp,
    tactile3dEnabled: Boolean = true,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    Box(
        modifier = modifier
            .height(keyHeight)
            .tactile3dKeyBase(
                faceColor = palette.specialKeyBgColor,
                isLight = palette.isLight,
                corner = corner,
                pressed = pressed,
                enabled3d = tactile3dEnabled,
                accentColor = palette.accentColor
            )
            .clip(RoundedCornerShape(corner))
            .background(
                keycapFaceBrush(
                    baseColor = palette.specialKeyBgColor,
                    isLight = palette.isLight,
                    pressed = pressed,
                    primaryColor = palette.primaryColor,
                    enabled3d = tactile3dEnabled
                )
            )
            .crystalGlassSheen(
                isLight = palette.isLight,
                accentColor = palette.accentColor,
                corner = corner,
                pressed = pressed,
                enabled3d = tactile3dEnabled
            )
            .border(
                width = 1.15.dp,
                brush = crystalGlassBorderBrush(
                    isLight = palette.isLight,
                    accentColor = palette.accentColor,
                    pressed = pressed,
                    enabled3d = tactile3dEnabled
                ),
                shape = RoundedCornerShape(corner)
            )
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true, color = palette.primaryColor),
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = palette.keyTextColor,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = BanglaBodyFontFamily
        )
    }
}

