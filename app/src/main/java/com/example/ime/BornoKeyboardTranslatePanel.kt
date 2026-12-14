package com.example.ime

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.FindReplace
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.KeyboardThemePalette
import com.example.engine.AiWriteMode
import com.example.engine.AssistantBarMode
import com.example.engine.TranslateLanguage
import com.example.engine.TranslateUiState
import com.example.ui.theme.BanglaBodyFontFamily

/**
 * Compact Gboard-style Live Translate & AI Smart Rewrite Bar displayed ABOVE the active keyboard keys
 * so users can translate live or polish/proofread/reply in Bangla & English before inserting.
 */
@Composable
internal fun InKeyboardTranslateBar(
    uiState: KeyboardUiState,
    palette: KeyboardThemePalette,
    tactile3dEnabled: Boolean,
    onSelectAssistantMode: (AssistantBarMode) -> Unit,
    onSelectAiWriteMode: (AiWriteMode) -> Unit,
    onSelectSourceLanguage: (TranslateLanguage) -> Unit,
    onSelectTargetLanguage: (TranslateLanguage) -> Unit,
    onSwapLanguages: () -> Unit,
    onGrabFromEditor: () -> Unit,
    onPasteLatestClipboard: () -> Unit,
    onClearTranslate: () -> Unit,
    onRetryTranslate: () -> Unit,
    onReplaceWithTranslation: () -> Unit,
    onInsertTranslation: () -> Unit,
    onCopyTranslation: (String) -> Unit,
    onClose: () -> Unit
) {
    val chipRim = if (palette.isLight) Color.White.copy(alpha = 0.78f) else Color.White.copy(alpha = 0.16f)
    val latestClip = uiState.clipboardItems.maxByOrNull { it.timestampMillis }?.text.orEmpty()
    val sourceLang = uiState.translateSourceLanguage
    val targetLang = uiState.translateTargetLanguage
    val translateState = uiState.translateUiState

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 5.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(palette.surfaceColor.copy(alpha = 0.92f))
            .border(
                width = 1.dp,
                color = palette.primaryColor.copy(alpha = 0.45f),
                shape = RoundedCornerShape(10.dp)
            )
            .padding(horizontal = 7.dp, vertical = 6.dp)
            .testTag("ime_translate_panel"),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        // Row 1: Close | Mode Pill (অনুবাদ / AI রাইট) | Language Controls OR AI Write Mode Chips
        val isAiWrite = uiState.assistantBarMode == AssistantBarMode.AI_WRITE
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(palette.specialKeyBgColor)
                    .clickable { onClose() }
                    .testTag("ime_translate_back_alpha"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Close translate bar",
                    tint = palette.keyTextColor,
                    modifier = Modifier.size(15.dp)
                )
            }

            // Compact 2-mode pill: Translate | AI Write
            Row(
                modifier = Modifier
                    .height(28.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(palette.specialKeyBgColor)
                    .padding(2.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AssistantBarMode.entries.forEach { mode ->
                    val selected = uiState.assistantBarMode == mode
                    Box(
                        modifier = Modifier
                            .height(24.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (selected) palette.primaryColor else Color.Transparent)
                            .clickable { onSelectAssistantMode(mode) }
                            .padding(horizontal = 6.dp)
                            .testTag("ime_assistant_mode_${mode.name.lowercase()}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = mode.label,
                            color = if (selected) Color.White else palette.keyTextColor.copy(alpha = 0.78f),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = BanglaBodyFontFamily,
                            maxLines = 1
                        )
                    }
                }
            }

            if (isAiWrite) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AiWriteMode.entries.forEach { mode ->
                        val selected = uiState.aiWriteMode == mode
                        Box(
                            modifier = Modifier
                                .height(28.dp)
                                .clip(RoundedCornerShape(7.dp))
                                .background(if (selected) palette.accentColor else palette.keyBgColor.copy(alpha = 0.85f))
                                .clickable { onSelectAiWriteMode(mode) }
                                .padding(horizontal = 8.dp)
                                .testTag("ime_ai_write_mode_${mode.id}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = mode.label,
                                color = if (selected) Color.White else palette.keyTextColor,
                                fontSize = 10.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                fontFamily = BanglaBodyFontFamily,
                                maxLines = 1
                            )
                        }
                    }
                }
            } else {
                // Source language cycle button
                Box(
                    modifier = Modifier
                        .height(28.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .background(palette.specialKeyBgColor)
                        .then(
                            if (tactile3dEnabled) Modifier.border(1.dp, chipRim, RoundedCornerShape(7.dp)) else Modifier
                        )
                        .clickable {
                            val cycleOrder = listOf(
                                TranslateLanguage.AUTO,
                                TranslateLanguage.ENGLISH,
                                TranslateLanguage.BANGLA,
                                TranslateLanguage.ARABIC,
                                TranslateLanguage.HINDI
                            )
                            val idx = cycleOrder.indexOf(sourceLang)
                            onSelectSourceLanguage(cycleOrder[(idx + 1) % cycleOrder.size])
                        }
                        .padding(horizontal = 7.dp)
                        .testTag("ime_translate_source_chip"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = sourceLang.nativeLabel,
                        color = palette.keyTextColor,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = BanglaBodyFontFamily,
                        maxLines = 1
                    )
                }

                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(palette.primaryColor.copy(alpha = 0.22f))
                        .clickable { onSwapLanguages() }
                        .testTag("ime_translate_swap_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.SwapHoriz,
                        contentDescription = "Swap languages",
                        tint = palette.accentColor,
                        modifier = Modifier.size(14.dp)
                    )
                }

                // Scrollable Target Language chips (compact)
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TranslateLanguage.targetLanguages.forEach { lang ->
                        val selected = lang == targetLang
                        Box(
                            modifier = Modifier
                                .height(28.dp)
                                .clip(RoundedCornerShape(7.dp))
                                .background(if (selected) palette.primaryColor else palette.keyBgColor.copy(alpha = 0.85f))
                                .clickable { onSelectTargetLanguage(lang) }
                                .padding(horizontal = 7.dp)
                                .testTag("ime_translate_lang_${lang.code}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = lang.nativeLabel,
                                color = if (selected) Color.White else palette.keyTextColor,
                                fontSize = 10.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                fontFamily = BanglaBodyFontFamily,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        // Row 2: Live Typing Input Strip (type directly on the keyboard below!) + Grab / Paste / Go / Clear
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(palette.keyBgColor)
                .border(1.dp, palette.accentColor.copy(alpha = 0.35f), RoundedCornerShape(8.dp))
                .padding(horizontal = 8.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (uiState.translateSourceText.isBlank()) {
                    if (isAiWrite) "এখানে লেখা দিন বা এডিটর থেকে নিন…" else "এখানে অনুবাদের জন্য টাইপ করুন…"
                } else {
                    "${uiState.translateSourceText}│"
                },
                color = if (uiState.translateSourceText.isBlank()) {
                    palette.keyTextColor.copy(alpha = 0.55f)
                } else {
                    palette.keyTextColor
                },
                fontSize = 12.sp,
                fontFamily = BanglaBodyFontFamily,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .testTag("ime_translate_source_text")
            )

            if (uiState.translateSourceText.isNotBlank()) {
                SmallTranslateChip(
                    label = if (isAiWrite) uiState.aiWriteMode.label else "অনুবাদ",
                    icon = if (isAiWrite) Icons.Default.AutoFixHigh else Icons.Default.Translate,
                    palette = palette,
                    highlighted = true,
                    tag = "ime_translate_go_button",
                    onClick = onRetryTranslate
                )
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(palette.specialKeyBgColor)
                        .clickable { onClearTranslate() }
                        .testTag("ime_translate_clear_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Clear translate input",
                        tint = palette.keyTextColor,
                        modifier = Modifier.size(13.dp)
                    )
                }
            } else {
                SmallTranslateChip(
                    label = "এডিটর",
                    palette = palette,
                    highlighted = false,
                    tag = "ime_translate_grab_button",
                    onClick = onGrabFromEditor
                )
                if (latestClip.isNotBlank()) {
                    SmallTranslateChip(
                        label = "পেস্ট",
                        icon = Icons.Default.ContentPaste,
                        palette = palette,
                        highlighted = false,
                        tag = "ime_translate_paste_button",
                        onClick = onPasteLatestClipboard
                    )
                }
            }
        }

        // Row 3: Live Translation Result Strip (only visible when translating / result / error)
        when (translateState) {
            TranslateUiState.Idle -> Unit

            TranslateUiState.Loading -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp,
                        color = palette.accentColor
                    )
                    Text(
                        text = if (isAiWrite) {
                            "AI '${uiState.aiWriteMode.label}' তৈরি হচ্ছে…"
                        } else {
                            "${targetLang.nativeLabel}-এ অনুবাদ হচ্ছে…"
                        },
                        color = palette.keyTextColor.copy(alpha = 0.85f),
                        fontSize = 11.sp,
                        fontFamily = BanglaBodyFontFamily
                    )
                }
            }

            is TranslateUiState.Streaming, is TranslateUiState.Success -> {
                val resultText = when (translateState) {
                    is TranslateUiState.Streaming -> translateState.text
                    is TranslateUiState.Success -> translateState.text
                    else -> ""
                }
                val isStreaming = translateState is TranslateUiState.Streaming
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.primaryColor.copy(alpha = 0.16f))
                        .border(1.dp, palette.primaryColor.copy(alpha = 0.42f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isStreaming) "$resultText▌" else resultText,
                        color = palette.keyTextColor,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = BanglaBodyFontFamily,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("ime_translate_result_text")
                    )

                    if (uiState.translateCapturedCursorLength > 0) {
                        SmallTranslateChip(
                            label = "বদলান",
                            icon = Icons.Default.FindReplace,
                            palette = palette,
                            highlighted = true,
                            tag = "ime_translate_replace_button",
                            onClick = onReplaceWithTranslation
                        )
                    }

                    SmallTranslateChip(
                        label = "বসাবেন",
                        icon = Icons.Default.Check,
                        palette = palette,
                        highlighted = uiState.translateCapturedCursorLength == 0,
                        tag = "ime_translate_insert_button",
                        onClick = onInsertTranslation
                    )

                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(RoundedCornerShape(7.dp))
                            .background(palette.specialKeyBgColor)
                            .clickable { onCopyTranslation(resultText) }
                            .testTag("ime_translate_copy_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.ContentCopy,
                            contentDescription = "Copy translation",
                            tint = palette.accentColor,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }

            is TranslateUiState.Error -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = translateState.message,
                        color = Color(0xFFFCA5A5),
                        fontSize = 11.sp,
                        fontFamily = BanglaBodyFontFamily,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("ime_translate_error_text")
                    )
                    SmallTranslateChip(
                        label = "আবার",
                        icon = Icons.Default.Refresh,
                        palette = palette,
                        highlighted = true,
                        tag = "ime_translate_retry_button",
                        onClick = onRetryTranslate
                    )
                }
            }
        }
    }
}

@Composable
private fun SmallTranslateChip(
    label: String,
    palette: KeyboardThemePalette,
    highlighted: Boolean,
    tag: String,
    modifier: Modifier = Modifier,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(7.dp))
            .background(if (highlighted) palette.primaryColor else palette.specialKeyBgColor)
            .clickable { onClick() }
            .padding(horizontal = 7.dp, vertical = 4.dp)
            .testTag(tag),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = if (highlighted) Color.White else palette.accentColor,
                    modifier = Modifier.size(12.dp)
                )
                Spacer(Modifier.width(3.dp))
            }
            Text(
                text = label,
                color = if (highlighted) Color.White else palette.keyTextColor,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = BanglaBodyFontFamily,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
