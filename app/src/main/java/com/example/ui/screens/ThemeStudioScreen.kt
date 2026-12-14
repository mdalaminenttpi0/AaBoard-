package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ColorLens
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.CustomTheme
import com.example.data.KeyStyle
import com.example.data.KeyboardBackgroundAnimation
import com.example.data.KeyboardBackgroundConfig
import com.example.data.KeyboardBackgroundStorage
import com.example.data.KeyboardSettings
import com.example.data.KeyboardThemePalette
import com.example.data.PresetKeyboardThemes
import com.example.data.parseHexColor
import com.example.ime.KeyboardBackgroundAnimationLayer
import com.example.ui.BornoStudioViewModel
import com.example.ui.theme.BanglaBodyFontFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private val designerSurfaceSwatches = listOf("#0F172A", "#062019", "#000000", "#1E1B2E", "#F5ECE4", "#FCEBF0")
private val designerKeySwatches = listOf("#1E293B", "#0F342A", "#17171A", "#2D2640", "#FFFFFF", "#F8FAFC")
private val designerAccentSwatches = listOf("#3B82F6", "#10B981", "#06B6D4", "#E11D48", "#F97316", "#8B5CF6")
private val designerTextSwatches = listOf("#F8FAFC", "#ECFDF5", "#FFFFFF", "#292524", "#0F172A", "#3F1D2B")

@Composable
fun ThemeStudioScreen(
    viewModel: BornoStudioViewModel,
    settings: KeyboardSettings,
    customThemes: List<CustomTheme>
) {
    val context = LocalContext.current
    val backgroundConfig by viewModel.backgroundConfig.collectAsState()
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.setBackgroundImageFromUri(context, uri)
        }
    }

    var draftName by remember { mutableStateOf("") }
    var draftPrimary by remember(settings.customPrimaryHex) { mutableStateOf(settings.customPrimaryHex) }
    var draftSurface by remember(settings.customSurfaceHex) { mutableStateOf(settings.customSurfaceHex) }
    var draftKeyBg by remember(settings.customKeyBgHex) { mutableStateOf(settings.customKeyBgHex) }
    var draftKeyText by remember(settings.customKeyTextHex) { mutableStateOf(settings.customKeyTextHex) }
    var draftKeyStyle by remember { mutableStateOf(KeyStyle.ROUNDED) }

    val activePalette = remember(settings, customThemes) {
        PresetKeyboardThemes.resolvePalette(settings, customThemes)
    }

    val draftPalette = remember(draftPrimary, draftSurface, draftKeyBg, draftKeyText, draftKeyStyle) {
        KeyboardThemePalette(
            id = "draft",
            name = "Draft",
            surfaceHex = draftSurface,
            keyBgHex = draftKeyBg,
            specialKeyBgHex = draftPrimary,
            keyTextHex = draftKeyText,
            primaryHex = draftPrimary,
            accentHex = draftPrimary,
            cornerRadiusDp = draftKeyStyle.cornerDp
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = "Active Theme Preview",
                style = MaterialTheme.typography.titleLarge
            )

            MiniKeyboardPreview(palette = activePalette, backgroundConfig = backgroundConfig)

            // Live Keyboard Background Animation Picker Card
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                ),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "ব্যাকগ্রাউন্ড এনিমেশন (Background Animations)",
                                style = MaterialTheme.typography.titleMedium,
                                fontFamily = BanglaBodyFontFamily
                            )
                            Text(
                                text = if (backgroundConfig.hasAnimation) {
                                    "সক্রিয়: ${backgroundConfig.animationType.emoji} ${backgroundConfig.animationType.bnLabel} (${backgroundConfig.animationType.enLabel})"
                                } else {
                                    "পছন্দমতো প্রজাপতি, বৃষ্টি, হার্ট, মেঘ বা তারা চালু করুন"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontFamily = BanglaBodyFontFamily
                            )
                        }
                    }

                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(KeyboardBackgroundAnimation.entries, key = { it.name }) { anim ->
                            val selected = backgroundConfig.animationType == anim
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    viewModel.updateBackgroundConfig { it.copy(animationType = anim) }
                                },
                                leadingIcon = if (selected) {
                                    {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                } else null,
                                label = {
                                    Text(
                                        text = "${anim.emoji} ${anim.bnLabel}",
                                        fontFamily = BanglaBodyFontFamily
                                    )
                                },
                                modifier = Modifier.testTag("studio_bg_anim_${anim.name.lowercase()}")
                            )
                        }
                    }

                    if (backgroundConfig.hasAnimation) {
                        Text(
                            text = "এনিমেশন উজ্জ্বলতা (Brightness): ${(backgroundConfig.animationIntensity * 100).roundToInt()}%",
                            style = MaterialTheme.typography.labelLarge,
                            fontFamily = BanglaBodyFontFamily
                        )
                        Slider(
                            value = backgroundConfig.animationIntensity,
                            onValueChange = { level ->
                                viewModel.updateBackgroundConfig { it.copy(animationIntensity = level) }
                            },
                            valueRange = 0.25f..1f
                        )
                        if (!backgroundConfig.hasCustomImage) {
                            Text(
                                text = "কী স্বচ্ছতা (Key Opacity): ${(backgroundConfig.keyBgAlpha * 100).roundToInt()}%",
                                style = MaterialTheme.typography.labelLarge,
                                fontFamily = BanglaBodyFontFamily
                            )
                            Slider(
                                value = backgroundConfig.keyBgAlpha,
                                onValueChange = { alpha ->
                                    viewModel.updateBackgroundConfig { it.copy(keyBgAlpha = alpha) }
                                },
                                valueRange = 0.30f..0.95f
                            )
                        }
                    }
                }
            }

            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                ),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.PhotoLibrary,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Keyboard Background Photo",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = if (backgroundConfig.hasCustomImage) {
                                    "Custom gallery photo active on AA keyboard"
                                } else {
                                    "Optional — pick any photo from your gallery"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("pick_keyboard_bg_button")
                        ) {
                            Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (backgroundConfig.hasCustomImage) "Change Photo" else "Choose Photo")
                        }

                        if (backgroundConfig.hasCustomImage) {
                            OutlinedButton(
                                onClick = { viewModel.removeBackgroundImage() },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("remove_keyboard_bg_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DeleteOutline,
                                    contentDescription = "Remove background photo",
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text("Remove")
                            }
                        }
                    }

                    if (backgroundConfig.hasCustomImage) {
                        Text(
                            text = "Photo Dim / Tint: ${(backgroundConfig.overlayAlpha * 100).roundToInt()}%",
                            style = MaterialTheme.typography.labelLarge
                        )
                        Slider(
                            value = backgroundConfig.overlayAlpha,
                            onValueChange = { alpha ->
                                viewModel.updateBackgroundConfig { it.copy(overlayAlpha = alpha) }
                            },
                            valueRange = 0f..0.85f
                        )

                        Text(
                            text = "Key Opacity: ${(backgroundConfig.keyBgAlpha * 100).roundToInt()}%",
                            style = MaterialTheme.typography.labelLarge
                        )
                        Slider(
                            value = backgroundConfig.keyBgAlpha,
                            onValueChange = { alpha ->
                                viewModel.updateBackgroundConfig { it.copy(keyBgAlpha = alpha) }
                            },
                            valueRange = 0.30f..1f
                        )
                    }
                }
            }

            Text(
                text = "Curated Themes",
                style = MaterialTheme.typography.titleMedium
            )

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(PresetKeyboardThemes.presets, key = { it.id }) { preset ->
                    val selected = settings.themeId == preset.id
                    ThemeSwatchCard(
                        name = preset.name,
                        palette = preset,
                        isSelected = selected,
                        onClick = { viewModel.applyTheme(preset.id, preset.cornerRadiusDp) }
                    )
                }
            }

            if (customThemes.isNotEmpty()) {
                Text(
                    text = "Saved Cloud Themes",
                    style = MaterialTheme.typography.titleMedium
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    customThemes.forEach { custom ->
                        val isSelected = settings.themeId == custom.id
                        val palette = KeyboardThemePalette(
                            id = custom.id,
                            name = custom.name,
                            surfaceHex = custom.surfaceHex,
                            keyBgHex = custom.keyBgHex,
                            specialKeyBgHex = custom.accentHex,
                            keyTextHex = custom.keyTextHex,
                            primaryHex = custom.primaryHex,
                            accentHex = custom.accentHex,
                            cornerRadiusDp = custom.safeKeyStyle().cornerDp
                        )
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                            ),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(
                                    width = if (isSelected) 2.dp else 0.dp,
                                    color = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                    shape = RoundedCornerShape(16.dp)
                                )
                                .clickable {
                                    viewModel.applyTheme(custom.id, custom.safeKeyStyle().cornerDp)
                                }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(palette.surfaceColor)
                                            .border(1.dp, palette.primaryColor, RoundedCornerShape(10.dp)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "ক",
                                            color = palette.keyTextColor,
                                            fontFamily = BanglaBodyFontFamily,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Column {
                                        Text(custom.name, style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            text = custom.safeKeyStyle().label,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = "Active theme",
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    IconButton(onClick = { viewModel.deleteCustomTheme(custom.id) }) {
                                        Icon(
                                            imageVector = Icons.Default.DeleteOutline,
                                            contentDescription = "Delete custom theme",
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Custom Theme Designer
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                ),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.ColorLens,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Custom Theme Studio",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }

                    MiniKeyboardPreview(palette = draftPalette, backgroundConfig = backgroundConfig)

                    OutlinedTextField(
                        value = draftName,
                        onValueChange = { if (it.length <= 40) draftName = it },
                        label = { Text("Theme Name") },
                        placeholder = { Text("e.g. Dhaka Twilight") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("custom_theme_name_input")
                    )

                    ColorSwatchRow("Surface", designerSurfaceSwatches, draftSurface) { draftSurface = it }
                    ColorSwatchRow("Keycap Fill", designerKeySwatches, draftKeyBg) { draftKeyBg = it }
                    ColorSwatchRow("Accent", designerAccentSwatches, draftPrimary) { draftPrimary = it }
                    ColorSwatchRow("Key Text", designerTextSwatches, draftKeyText) { draftKeyText = it }

                    Text("Keycap Shape", style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        KeyStyle.entries.forEach { style ->
                            FilterChip(
                                selected = draftKeyStyle == style,
                                onClick = { draftKeyStyle = style },
                                label = { Text(style.label, maxLines = 1, fontSize = 11.sp) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    Button(
                        onClick = {
                            val name = draftName.trim().ifBlank { "My Custom Theme" }
                            viewModel.saveAndApplyCustomTheme(
                                name = name,
                                primaryHex = draftPrimary,
                                surfaceHex = draftSurface,
                                keyBgHex = draftKeyBg,
                                keyTextHex = draftKeyText,
                                accentHex = draftPrimary,
                                keyStyle = draftKeyStyle
                            )
                            draftName = ""
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("save_custom_theme_button")
                    ) {
                        Text("Save & Sync Custom Theme")
                    }
                }
            }
        }
    }
}

@Composable
private fun ColorSwatchRow(
    label: String,
    swatches: List<String>,
    selectedHex: String,
    onSelect: (String) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.width(90.dp)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            swatches.forEach { hex ->
                val isSelected = selectedHex.equals(hex, ignoreCase = true)
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(parseHexColor(hex, Color.Gray))
                        .border(
                            width = if (isSelected) 2.5.dp else 1.dp,
                            color = if (isSelected) MaterialTheme.colorScheme.primary else Color.Gray.copy(alpha = 0.4f),
                            shape = CircleShape
                        )
                        .clickable { onSelect(hex) }
                )
            }
        }
    }
}

@Composable
private fun ThemeSwatchCard(
    name: String,
    palette: KeyboardThemePalette,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = palette.surfaceColor),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .width(136.dp)
            .border(
                width = if (isSelected) 2.5.dp else 1.dp,
                color = if (isSelected) palette.primaryColor else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                shape = RoundedCornerShape(16.dp)
            )
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(
                        modifier = Modifier
                            .size(14.dp)
                            .clip(CircleShape)
                            .background(palette.primaryColor)
                    )
                    Box(
                        modifier = Modifier
                            .size(14.dp)
                            .clip(CircleShape)
                            .background(palette.keyBgColor)
                    )
                }
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = "Selected",
                        tint = palette.primaryColor,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            Text(
                text = name,
                color = palette.keyTextColor,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun MiniKeyboardPreview(
    palette: KeyboardThemePalette,
    backgroundConfig: KeyboardBackgroundConfig = KeyboardBackgroundConfig()
) {
    val bgBitmap by produceState<ImageBitmap?>(
        initialValue = null,
        key1 = backgroundConfig.imagePath
    ) {
        value = withContext(Dispatchers.IO) {
            KeyboardBackgroundStorage.loadImageBitmap(backgroundConfig.imagePath)
        }
    }
    val effectivePalette = if (bgBitmap != null || backgroundConfig.hasAnimation) {
        palette.copy(keyBgAlpha = backgroundConfig.keyBgAlpha.coerceIn(0.30f, 1f))
    } else {
        palette
    }
    val corner = effectivePalette.cornerRadiusDp.dp

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(effectivePalette.surfaceColor)
            .border(1.dp, effectivePalette.primaryColor.copy(alpha = 0.3f), RoundedCornerShape(18.dp))
    ) {
        if (bgBitmap != null) {
            Image(
                bitmap = bgBitmap!!,
                contentDescription = "Custom keyboard background preview",
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize()
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(effectivePalette.surfaceColor.copy(alpha = backgroundConfig.overlayAlpha.coerceIn(0f, 0.85f)))
            )
        }

        if (backgroundConfig.hasAnimation) {
            KeyboardBackgroundAnimationLayer(
                animationType = backgroundConfig.animationType,
                intensity = backgroundConfig.animationIntensity,
                palette = palette,
                modifier = Modifier.matchParentSize()
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf("বাংলা", "আমি", "ভালো ❤️").forEachIndexed { idx, chip ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (idx == 0) effectivePalette.primaryColor.copy(alpha = 0.28f) else effectivePalette.keyBgColor)
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = chip,
                            color = effectivePalette.keyTextColor,
                            fontSize = 11.sp,
                            fontFamily = BanglaBodyFontFamily
                        )
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                listOf("Q ক", "W ও", "E এ", "R র", "T ত", "Y য়").forEach { key ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(34.dp)
                            .clip(RoundedCornerShape(corner))
                            .background(effectivePalette.keyBgColor),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = key,
                            color = effectivePalette.keyTextColor,
                            fontSize = 11.sp,
                            fontFamily = BanglaBodyFontFamily
                        )
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(32.dp)
                        .clip(RoundedCornerShape(corner))
                        .background(effectivePalette.primaryColor),
                    contentAlignment = Alignment.Center
                ) {
                    Text("EN/BN", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
                Box(
                    modifier = Modifier
                        .weight(3f)
                        .height(32.dp)
                        .clip(RoundedCornerShape(corner))
                        .background(effectivePalette.keyBgColor),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = effectivePalette.name,
                        color = effectivePalette.keyTextColor.copy(alpha = 0.85f),
                        fontSize = 11.sp
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(32.dp)
                        .clip(RoundedCornerShape(corner))
                        .background(effectivePalette.primaryColor),
                    contentAlignment = Alignment.Center
                ) {
                    Text("↵", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
