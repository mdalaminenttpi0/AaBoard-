package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.StyleCategory
import com.example.engine.TextStyleEngine
import com.example.engine.TextStyleItem
import com.example.ui.BornoStudioViewModel
import com.example.ui.theme.BanglaBodyFontFamily

@Composable
fun TextStylesScreen(
    viewModel: BornoStudioViewModel,
    activeStyleId: String
) {
    val context = LocalContext.current
    var selectedCategory by remember { mutableStateOf(StyleCategory.ENGLISH) }
    var previewInput by remember { mutableStateOf("AA keyboard বাংলা") }
    var searchQuery by remember { mutableStateOf("") }

    val activeStyle = remember(activeStyleId) { TextStyleEngine.findStyle(activeStyleId) }

    val categoryStyles = remember(selectedCategory, searchQuery) {
        val base = TextStyleEngine.stylesForCategory(selectedCategory)
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) base
        else base.filter { it.name.lowercase().contains(q) }
    }

    val defaultSample = when (selectedCategory) {
        StyleCategory.ENGLISH -> "AA keyboard"
        StyleCategory.BANGLA -> "আমার সোনার বাংলা"
        StyleCategory.OTHER -> "AA keyboard বাংলা"
    }
    val effectiveSample = previewInput.trim().ifEmpty { defaultSample }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Active Style Banner
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                ),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                text = activeStyle?.name ?: "Normal (Default Font)",
                                style = MaterialTheme.typography.titleMedium,
                                fontFamily = activeStyle?.visualFont?.toFontFamily()
                                    ?: MaterialTheme.typography.titleMedium.fontFamily
                            )
                            Text(
                                text = if (activeStyle != null) {
                                    activeStyle.apply(effectiveSample)
                                } else {
                                    "100 styles ready: 50 English + 25 বাংলা + 25 Other"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                fontFamily = activeStyle?.visualFont?.toFontFamily() ?: BanglaBodyFontFamily,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (activeStyle != null) {
                        OutlinedButton(
                            onClick = { viewModel.setActiveTextStyle(TextStyleEngine.NORMAL_STYLE_ID) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.testTag("reset_normal_style_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.RestartAlt,
                                contentDescription = "Reset to normal font",
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("Normal", fontSize = 12.sp)
                        }
                    }
                }
            }

            // Live Preview Input & Search
            OutlinedTextField(
                value = previewInput,
                onValueChange = { if (it.length <= 48) previewInput = it },
                label = { Text("Preview your text in all 100 styles") },
                placeholder = { Text(defaultSample) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("style_preview_input")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StyleCategory.entries.forEach { category ->
                    FilterChip(
                        selected = selectedCategory == category,
                        onClick = {
                            selectedCategory = category
                            if (category == StyleCategory.BANGLA && previewInput == "AA keyboard বাংলা") {
                                previewInput = "আমার সোনার বাংলা"
                            } else if (category == StyleCategory.ENGLISH && previewInput == "আমার সোনার বাংলা") {
                                previewInput = "AA keyboard"
                            }
                        },
                        label = {
                            Text(
                                text = category.label,
                                fontFamily = BanglaBodyFontFamily,
                                fontSize = 12.sp,
                                maxLines = 1
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("style_cat_${category.name.lowercase()}")
                    )
                }
            }

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                placeholder = { Text("Search style name…") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )

            LazyColumn(
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(categoryStyles, key = { it.id }) { styleItem ->
                    val isSelected = styleItem.id == activeStyleId
                    StylePreviewCard(
                        item = styleItem,
                        sampleText = effectiveSample,
                        isSelected = isSelected,
                        onSelect = { viewModel.setActiveTextStyle(styleItem.id) },
                        onCopy = {
                            val transformed = styleItem.apply(effectiveSample)
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("AA keyboard Style", transformed))
                            Toast.makeText(context, "Copied styled text", Toast.LENGTH_SHORT).show()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun StylePreviewCard(
    item: TextStyleItem,
    sampleText: String,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onCopy: () -> Unit
) {
    val rendered = remember(item.id, sampleText) { item.apply(sampleText) }

    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
            }
        ),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = if (isSelected) 2.dp else 0.dp,
                color = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                shape = RoundedCornerShape(16.dp)
            )
            .clickable(onClick = onSelect)
            .testTag("style_card_${item.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    text = rendered,
                    fontSize = 18.sp,
                    fontFamily = item.visualFont.toFontFamily(),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = BanglaBodyFontFamily,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (isSelected) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "Active",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onCopy) {
                    Icon(
                        imageVector = Icons.Default.ContentCopy,
                        contentDescription = "Copy styled text",
                        modifier = Modifier.size(19.dp)
                    )
                }
                Button(
                    onClick = onSelect,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isSelected) MaterialTheme.colorScheme.secondary
                        else MaterialTheme.colorScheme.primary
                    )
                ) {
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("On", fontSize = 12.sp)
                    } else {
                        Text("Use", fontSize = 12.sp)
                    }
                }
            }
        }
    }
}
