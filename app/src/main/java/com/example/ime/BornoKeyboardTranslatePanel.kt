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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.FindReplace
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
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
import com.example.engine.TranslateLanguage
import com.example.engine.TranslateUiState
import com.example.ui.theme.BanglaBodyFontFamily

@Composable
internal fun InKeyboardTranslatePanel(
    uiState: KeyboardUiState,
    voiceState: VoiceTypingState,
    palette: KeyboardThemePalette,
    tactile3dEnabled: Boolean,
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
    onVoiceTap: () -> Unit,
    onBackToAlpha: () -> Unit
) {
    val chipRim = if (palette.isLight) Color.White.copy(alpha = 0.78f) else Color.White.copy(alpha = 0.16f)
    val latestClip = uiState.clipboardItems.firstOrNull()?.text.orEmpty()
    val isListening = voiceState is VoiceTypingState.Listening
    val sourceLang = uiState.translateSourceLanguage
    val targetLang = uiState.translateTargetLanguage
    val translateState = uiState.translateUiState

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("ime_translate_panel"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Header: ABC back, Source -> Swap -> Target, Voice mic
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SpecialTextKey(
                label = "ABC",
                palette = palette,
                corner = 8.dp,
                keyHeight = 36.dp,
                tactile3dEnabled = tactile3dEnabled,
                modifier = Modifier
                    .width(50.dp)
                    .testTag("ime_translate_back_alpha"),
                onClick = onBackToAlpha
            )

            // Source language cycle button
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(36.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(palette.specialKeyBgColor)
                    .then(
                        if (tactile3dEnabled) Modifier.border(1.dp, chipRim, RoundedCornerShape(8.dp)) else Modifier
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
                        val next = cycleOrder[(idx + 1) % cycleOrder.size]
                        onSelectSourceLanguage(next)
                    }
                    .padding(horizontal = 8.dp)
                    .testTag("ime_translate_source_chip"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = sourceLang.nativeLabel,
                    color = palette.keyTextColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = BanglaBodyFontFamily,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Swap Source & Target button
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(palette.primaryColor.copy(alpha = 0.22f))
                    .border(1.dp, palette.primaryColor.copy(alpha = 0.55f), CircleShape)
                    .clickable { onSwapLanguages() }
                    .testTag("ime_translate_swap_button"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.SwapHoriz,
                    contentDescription = "Swap source and target languages",
                    tint = palette.accentColor,
                    modifier = Modifier.size(18.dp)
                )
            }

            // Active Target badge
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(36.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(palette.primaryColor)
                    .then(
                        if (tactile3dEnabled) Modifier.border(1.dp, chipRim, RoundedCornerShape(8.dp)) else Modifier
                    )
                    .padding(horizontal = 8.dp)
                    .testTag("ime_translate_target_badge"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = targetLang.nativeLabel,
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = BanglaBodyFontFamily,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (uiState.settings.voiceTypingEnabled) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(if (isListening) palette.primaryColor else palette.specialKeyBgColor)
                        .then(
                            if (tactile3dEnabled) Modifier.border(1.dp, chipRim, CircleShape) else Modifier
                        )
                        .clickable { onVoiceTap() }
                        .testTag("ime_translate_voice_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isListening) Icons.Default.Stop else Icons.Default.Mic,
                        contentDescription = "Speak to translate",
                        tint = if (isListening) Color.White else palette.keyTextColor,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
        }

        // Quick target language strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TranslateLanguage.targetLanguages.forEach { lang ->
                val selected = lang == targetLang
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (selected) palette.accentColor
                            else palette.keyBgColor.copy(alpha = 0.85f)
                        )
                        .then(
                            if (tactile3dEnabled) Modifier.border(1.dp, chipRim, RoundedCornerShape(8.dp)) else Modifier
                        )
                        .clickable { onSelectTargetLanguage(lang) }
                        .padding(horizontal = 9.dp, vertical = 5.dp)
                        .testTag("ime_translate_lang_${lang.code}")
                ) {
                    Text(
                        text = lang.nativeLabel,
                        color = if (selected) Color.White else palette.keyTextColor,
                        fontSize = 11.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        fontFamily = BanglaBodyFontFamily,
                        maxLines = 1
                    )
                }
            }
        }

        // Source text strip + Grab / Paste / Clear actions
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(palette.keyBgColor)
                .border(1.dp, Color.White.copy(alpha = if (palette.isLight) 0.55f else 0.12f), RoundedCornerShape(10.dp))
                .padding(horizontal = 10.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (uiState.translateSourceText.isBlank()) {
                        "এডিটরে লিখে 'এডিটর' চাপুন বা পেস্ট/ভয়েস দিন"
                    } else {
                        uiState.translateSourceText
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
                    modifier = Modifier.testTag("ime_translate_source_text")
                )
            }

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

            if (uiState.translateSourceText.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(palette.specialKeyBgColor)
                        .clickable { onClearTranslate() }
                        .testTag("ime_translate_clear_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Clear translation",
                        tint = palette.keyTextColor,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }

        // Output card
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 92.dp, max = 126.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(palette.surfaceColor.copy(alpha = 0.72f))
                .border(
                    width = 1.dp,
                    color = palette.primaryColor.copy(alpha = 0.42f),
                    shape = RoundedCornerShape(12.dp)
                )
                .padding(10.dp)
        ) {
            when (translateState) {
                TranslateUiState.Idle -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Translate,
                                contentDescription = null,
                                tint = palette.accentColor,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "তাৎক্ষণিক অনুবাদ করতে লেখা নিন, পেস্ট করুন অথবা ভয়েস ব্যবহার করুন।",
                                color = palette.keyTextColor.copy(alpha = 0.78f),
                                fontSize = 12.sp,
                                fontFamily = BanglaBodyFontFamily
                            )
                        }
                        if (uiState.translateSourceText.isNotBlank()) {
                            SmallTranslateChip(
                                label = "অনুবাদ করুন",
                                icon = Icons.Default.Translate,
                                palette = palette,
                                highlighted = true,
                                tag = "ime_translate_go_button",
                                onClick = onRetryTranslate
                            )
                        }
                    }
                }

                TranslateUiState.Loading -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 18.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = palette.accentColor
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "${targetLang.nativeLabel}-এ অনুবাদ হচ্ছে…",
                            color = palette.keyTextColor,
                            fontSize = 12.sp,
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
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false)
                                .heightIn(max = 68.dp)
                                .verticalScroll(rememberScrollState())
                        ) {
                            Text(
                                text = if (isStreaming) "$resultText▌" else resultText,
                                color = palette.keyTextColor,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                fontFamily = BanglaBodyFontFamily,
                                modifier = Modifier.testTag("ime_translate_result_text")
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (uiState.translateCapturedCursorLength > 0) {
                                SmallTranslateChip(
                                    label = "বদলান",
                                    icon = Icons.Default.FindReplace,
                                    palette = palette,
                                    highlighted = true,
                                    tag = "ime_translate_replace_button",
                                    modifier = Modifier.weight(1f),
                                    onClick = onReplaceWithTranslation
                                )
                            }

                            SmallTranslateChip(
                                label = "বসাবেন",
                                icon = Icons.Default.Check,
                                palette = palette,
                                highlighted = uiState.translateCapturedCursorLength == 0,
                                tag = "ime_translate_insert_button",
                                modifier = Modifier.weight(1f),
                                onClick = onInsertTranslation
                            )

                            SmallTranslateChip(
                                label = "কপি",
                                icon = Icons.Default.ContentCopy,
                                palette = palette,
                                highlighted = false,
                                tag = "ime_translate_copy_button",
                                onClick = { onCopyTranslation(resultText) }
                            )
                        }
                    }
                }

                is TranslateUiState.Error -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = translateState.message,
                            color = Color(0xFFFCA5A5),
                            fontSize = 12.sp,
                            fontFamily = BanglaBodyFontFamily,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("ime_translate_error_text")
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SmallTranslateChip(
                                label = "আবার চেষ্টা",
                                icon = Icons.Default.Refresh,
                                palette = palette,
                                highlighted = true,
                                tag = "ime_translate_retry_button",
                                onClick = onRetryTranslate
                            )
                            SmallTranslateChip(
                                label = "এডিটর নিন",
                                palette = palette,
                                highlighted = false,
                                tag = "ime_translate_grab_retry_button",
                                onClick = onGrabFromEditor
                            )
                        }
                    }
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
            .clip(RoundedCornerShape(8.dp))
            .background(if (highlighted) palette.primaryColor else palette.specialKeyBgColor)
            .clickable { onClick() }
            .padding(horizontal = 9.dp, vertical = 6.dp)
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
                    modifier = Modifier.size(13.dp)
                )
                Spacer(Modifier.width(4.dp))
            }
            Text(
                text = label,
                color = if (highlighted) Color.White else palette.keyTextColor,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = BanglaBodyFontFamily,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
