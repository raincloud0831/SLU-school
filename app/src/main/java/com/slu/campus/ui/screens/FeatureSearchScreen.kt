package com.slu.campus.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.LocalLibrary
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.slu.campus.data.GlassStyle
import com.slu.campus.ui.CampusFeature
import com.slu.campus.ui.CampusViewModel
import com.slu.campus.ui.FeatureGroup
import com.slu.campus.ui.components.CampusCard
import com.slu.campus.ui.components.DetailScaffold
import com.slu.campus.ui.components.EmptyState
import com.slu.campus.ui.components.PagePadding
import com.slu.campus.ui.components.liquidGlassSurface
import com.slu.campus.ui.isSearchSuggestion
import com.slu.campus.ui.searchFeatures
import com.slu.campus.ui.searchShortcut
import com.slu.campus.ui.theme.LocalAppearanceConfig

@Composable
internal fun FeatureSearchScreen(viewModel: CampusViewModel) {
    var query by rememberSaveable { mutableStateOf("") }
    val results = remember(query) { searchFeatures(query) }
    val suggest = remember(query, results) { isSearchSuggestion(query, results) }
    val appearance = LocalAppearanceConfig.current
    val liquid = appearance.glassStyle == GlassStyle.LIQUID_GLASS
    val shape = if (liquid) CircleShape else RoundedCornerShape(appearance.cardCornerRadiusDp.dp)
    val colors = MaterialTheme.colorScheme
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val context = LocalContext.current
    val list = rememberLazyListState()
    val dragging by list.interactionSource.collectIsDraggedAsState()
    val open: (CampusFeature) -> Unit = {
        focusManager.clearFocus()
        it.open(viewModel, context)
    }
    LaunchedEffect(Unit) { focus.requestFocus() }
    LaunchedEffect(query) { list.scrollToItem(0) }
    LaunchedEffect(dragging) { if (dragging) focusManager.clearFocus() }

    DetailScaffold(title = "功能搜索", onBack = viewModel::closeDetail) {
        Column(Modifier.fillMaxSize().imePadding()) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it.take(100) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = PagePadding, vertical = 8.dp)
                    .then(if (appearance.glassStyle == GlassStyle.SOLID) {
                        Modifier.background(colors.surface, shape)
                    } else Modifier.liquidGlassSurface(shape))
                    .focusRequester(focus).testTag("featureQuery"),
                placeholder = { Text("名称或首字母") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = colors.primary) },
                trailingIcon = if (query.isEmpty()) null else {
                    {
                        IconButton(onClick = {
                            query = ""
                            focus.requestFocus()
                        }) {
                            Icon(Icons.Rounded.Close, contentDescription = "清空搜索")
                        }
                    }
                },
                shape = shape,
                colors = if (liquid) OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = colors.primary.copy(alpha = 0.32f),
                    unfocusedBorderColor = Color.Transparent,
                    focusedPlaceholderColor = colors.onSurface.copy(alpha = 0.72f),
                    unfocusedPlaceholderColor = colors.onSurface.copy(alpha = 0.72f),
                ) else OutlinedTextFieldDefaults.colors(),
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {
                    val target = searchShortcut(query, results)
                    if (target != null) open(target) else focusManager.clearFocus()
                }),
            )
            LazyColumn(
                state = list,
                modifier = Modifier.fillMaxSize().testTag("featureResults"),
                contentPadding = PaddingValues(start = PagePadding, end = PagePadding, top = 6.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (query.isBlank()) {
                    item {
                        Text(
                            "支持全拼、首字母，也可以问「哪里有空教室」",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onBackground,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                        )
                    }
                    results.groupBy { it.group }.forEach { (group, features) ->
                        item(key = group) {
                            FeatureSection(group, features, open)
                        }
                    }
                } else if (results.isEmpty()) {
                    item {
                        EmptyState(
                            icon = Icons.Rounded.Search,
                            title = "未找到相关功能",
                            description = "试试「考试」「洗衣」或「空教室」",
                            actionLabel = "查看全部功能",
                            onAction = {
                                query = ""
                                focusManager.clearFocus()
                            },
                        )
                    }
                } else {
                    if (suggest) {
                        item {
                            Text(
                                "你可能想找",
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.onBackground,
                                modifier = Modifier.padding(start = 4.dp, top = 8.dp),
                            )
                        }
                    }
                    items(results, key = { it.title }) { feature ->
                        CampusCard(onClick = { open(feature) }) {
                            Row(
                                modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                FeatureIcon(feature.group)
                                Column(Modifier.weight(1f)) {
                                    val highlight = MaterialTheme.colorScheme.primary
                                    Text(
                                        buildAnnotatedString {
                                            append(feature.title)
                                            val term = if (feature.title in query) feature.title else query.trim()
                                            val start = feature.title.indexOf(term)
                                            if (start >= 0) addStyle(
                                                SpanStyle(color = highlight, fontWeight = FontWeight.Bold),
                                                start, start + term.length,
                                            )
                                        },
                                        style = MaterialTheme.typography.titleMedium,
                                    )
                                    Text(
                                        feature.subtitle(query),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Icon(Icons.Rounded.ChevronRight, contentDescription = null,
                                    modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FeatureSection(group: FeatureGroup, features: List<CampusFeature>, open: (CampusFeature) -> Unit) {
    val gap = 6.dp
    val style = MaterialTheme.typography.labelLarge
    val em = with(LocalDensity.current) { style.fontSize.toDp() }
    val colors = MaterialTheme.colorScheme
    val appearance = LocalAppearanceConfig.current
    val cellShape = RoundedCornerShape((appearance.cardCornerRadiusDp * 0.54f).dp)
    val fill = when (appearance.glassStyle) {
        GlassStyle.SOLID -> colors.surfaceContainerLow
        GlassStyle.FROSTED -> colors.surface.copy(alpha = 0.52f)
        GlassStyle.LIQUID_GLASS -> colors.onSurface.copy(alpha = 0.055f)
    }
    // A single lens per group keeps the cost independent of the number of shortcuts.
    CampusCard(contentPadding = PaddingValues(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            FeatureIcon(group)
            Text(group.label, style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
        }
        BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 10.dp)) {
            val width = em * features.maxOf { it.title.length } + 10.dp
            val columns = ((maxWidth + gap) / (width + gap)).toInt().coerceIn(1, minOf(4, features.size))
            Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                features.chunked(columns).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                        row.forEach { feature ->
                            Surface(
                                onClick = { open(feature) },
                                shape = cellShape,
                                color = fill,
                                modifier = Modifier.weight(1f),
                            ) {
                                Box(Modifier.heightIn(min = 48.dp).padding(4.dp), contentAlignment = Alignment.Center) {
                                    Text(feature.title, style = style, color = colors.onSurface, textAlign = TextAlign.Center)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FeatureIcon(group: FeatureGroup) {
    val icon = when (group) {
        FeatureGroup.ACADEMIC -> Icons.Rounded.School
        FeatureGroup.LIFE -> Icons.Rounded.WaterDrop
        FeatureGroup.LIBRARY -> Icons.AutoMirrored.Rounded.MenuBook
        FeatureGroup.SECOND -> Icons.Rounded.LocalLibrary
        FeatureGroup.PICKUP -> Icons.Rounded.LocalShipping
        FeatureGroup.PROFILE -> Icons.Rounded.Settings
    }
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier.size(32.dp).background(colors.primary.copy(alpha = 0.12f), RoundedCornerShape(11.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = colors.primary, modifier = Modifier.size(19.dp))
    }
}
