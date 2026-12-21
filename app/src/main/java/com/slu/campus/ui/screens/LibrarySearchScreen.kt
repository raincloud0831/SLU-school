package com.slu.campus.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.slu.campus.data.Accent
import com.slu.campus.online.LibraryBookResult
import com.slu.campus.ui.CampusUiState
import com.slu.campus.ui.CampusViewModel
import com.slu.campus.ui.DetailRoute
import com.slu.campus.ui.components.CampusCard
import com.slu.campus.ui.components.CampusMotion
import com.slu.campus.ui.components.ChoicePill
import com.slu.campus.ui.components.DetailScaffold
import com.slu.campus.ui.components.EmptyState
import com.slu.campus.ui.components.InfoNote
import com.slu.campus.ui.components.LoadingRow
import com.slu.campus.ui.components.PagePadding
import com.slu.campus.ui.components.PrimaryActionButton
import com.slu.campus.ui.theme.accentColors

@Composable
fun LibrarySearchScreen(
    state: CampusUiState,
    viewModel: CampusViewModel,
) {
    val colors = MaterialTheme.colorScheme
    val focusManager = LocalFocusManager.current
    val library = state.library
    var query by rememberSaveable { mutableStateOf(library.searchQuery) }
    var searchFocused by remember { mutableStateOf(false) }
    var onlyAvailable by rememberSaveable { mutableStateOf(false) }
    var showJumpDialog by remember { mutableStateOf(false) }
    var jumpInput by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val checking = library.loansLoading || (library.hasSavedSession && !library.sessionChecked)
    val showHistoryOverlay = searchFocused && library.searchHistory.isNotEmpty() && !library.searching

    fun submitSearch(raw: String) {
        val target = raw.trim()
        if (target.isBlank() || library.searching) return
        query = target
        searchFocused = false
        focusManager.clearFocus()
        viewModel.searchLibraryBooks(target)
    }

    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress && searchFocused) {
            focusManager.clearFocus()
        }
    }

    LaunchedEffect(onlyAvailable, library.searchResults, library.searchPage) {
        if (onlyAvailable && library.sessionValid && library.searchResults.isNotEmpty()) {
            viewModel.checkLibraryPageAvailability()
        }
    }

    LaunchedEffect(Unit) {
        val current = viewModel.uiState.value.library
        if (current.hasSavedSession && !current.sessionChecked) {
            viewModel.loadLibraryLoans(force = true, announce = false)
        }
    }
    LaunchedEffect(library.searchPerformed, library.searchPage, library.searchQuery) {
        if (library.searchPerformed && library.searchResults.isNotEmpty()) {
            listState.scrollToItem(0)
        }
    }

    DetailScaffold(
        title = "馆藏检索",
        onBack = viewModel::closeDetail,
    ) {
        when {
            checking -> Column(modifier = Modifier.fillMaxSize().padding(horizontal = PagePadding).padding(top = 24.dp)) {
                CampusCard(contentPadding = PaddingValues(16.dp)) {
                    LoadingRow("正在验证图书馆登录…")
                }
            }
            !library.sessionValid -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = PagePadding)
                    .padding(top = 8.dp, bottom = 28.dp),
            ) {
                LibraryLoginRequiredCard(
                    expired = library.hasSavedSession && library.sessionChecked,
                    error = library.loansError,
                    onLogin = { viewModel.openDetail(DetailRoute.LibraryLogin) },
                    onRetry = { viewModel.loadLibraryLoans(force = true, announce = true) },
                )
                Spacer(modifier = Modifier.height(10.dp))
                InfoNote("馆藏检索与「我的图书馆」使用同一个 WebVPN 会话；登录一次后即可检索馆藏、查看当前借阅与续借。")
            }
            else -> Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = PagePadding)
                        .padding(top = 8.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it.take(100) },
                        modifier = Modifier
                            .weight(1f)
                            .onFocusChanged { focusState -> searchFocused = focusState.isFocused },
                        singleLine = true,
                        enabled = !library.searching,
                        placeholder = { Text("书名 / 作者 / 关键词（如 Python）") },
                        trailingIcon = if (query.isNotEmpty() && !library.searching) {
                            {
                                IconButton(onClick = { query = "" }) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "清空输入",
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        } else {
                            null
                        },
                        shape = RoundedCornerShape(16.dp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { submitSearch(query) }),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    PrimaryActionButton(
                        text = if (library.searching) "检索中" else "检索",
                        onClick = { submitSearch(query) },
                        enabled = query.isNotBlank() && !library.searching,
                        modifier = Modifier.width(88.dp),
                    )
                }

                Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        state = listState,
                        contentPadding = PaddingValues(horizontal = PagePadding, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (!library.searchError.isNullOrBlank()) {
                            item { InfoNote("检索提示：${library.searchError}") }
                        }
                        if (library.searching) {
                            item {
                                CampusCard(contentPadding = PaddingValues(16.dp)) {
                                    LoadingRow("正在按页检索馆藏，请稍候…")
                                }
                            }
                        } else if (!library.searchPerformed) {
                            item {
                                CampusCard {
                                    EmptyState(
                                        icon = Icons.Rounded.Search,
                                        title = "检索馆藏",
                                        description = "输入书名、作者或其他关键词，按页查询图书馆纸本馆藏与借阅状态。点击上方输入框可快速查看历史搜索。",
                                    )
                                }
                            }
                        } else if (library.searchResults.isEmpty() && library.searchError.isNullOrBlank()) {
                            item {
                                CampusCard {
                                    EmptyState(
                                        icon = Icons.Rounded.MenuBook,
                                        title = "未找到相关图书",
                                        description = "请尝试更换或缩短书名 / 作者关键词后再检索。当前内置的是 OPAC 快速检索。",
                                    )
                                }
                            }
                        } else {
                            val displayedResults = if (onlyAvailable) {
                                library.searchResults.filter { book ->
                                    val avail = library.bookAvailability[book.id]
                                    avail == null || avail.first > 0
                                }
                            } else {
                                library.searchResults
                            }
                            val checkedOnPage = library.searchResults.count { it.id in library.bookAvailability }
                            val availableOnPage = library.searchResults.count { (library.bookAvailability[it.id]?.first ?: 0) > 0 }
                            item {
                                LibraryPageSummaryRow(
                                    page = library.searchPage,
                                    totalPages = library.searchTotalPages,
                                    pageSize = displayedResults.size,
                                    onJumpClick = if (library.searchTotalPages > 1) {
                                        {
                                            jumpInput = library.searchPage.toString()
                                            showJumpDialog = true
                                        }
                                    } else {
                                        null
                                    },
                                )
                            }
                            item {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    ChoicePill(
                                        text = "仅看在馆可借",
                                        selected = onlyAvailable,
                                        onClick = {
                                            onlyAvailable = !onlyAvailable
                                            if (onlyAvailable) viewModel.checkLibraryPageAvailability()
                                        },
                                    )
                                    Spacer(modifier = Modifier.weight(1f))
                                    if (library.checkingAvailability) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = "检测本页在馆…",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = colors.onSurfaceVariant,
                                            )
                                        }
                                    } else if (checkedOnPage == library.searchResults.size && library.searchResults.isNotEmpty()) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                imageVector = Icons.Rounded.CheckCircle,
                                                contentDescription = null,
                                                tint = accentColors(Accent.GREEN).content,
                                                modifier = Modifier.size(14.dp),
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = "本页在馆 $availableOnPage/${library.searchResults.size}",
                                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                                color = colors.onSurfaceVariant,
                                            )
                                        }
                                    } else {
                                        TextButton(
                                            onClick = viewModel::checkLibraryPageAvailability,
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                        ) {
                                            Text("检测本页在馆", style = MaterialTheme.typography.labelMedium)
                                        }
                                    }
                                }
                            }
                            if (displayedResults.isEmpty() && onlyAvailable) {
                                item {
                                    CampusCard {
                                        EmptyState(
                                            icon = Icons.Rounded.MenuBook,
                                            title = "本页暂无在馆可借图书",
                                            description = "可关闭「仅看在馆可借」或翻到下一页继续查找。",
                                        )
                                    }
                                }
                            }
                            items(displayedResults, key = { "${library.searchPage}:${it.id}" }) { book ->
                                LibraryBookResultCard(
                                    book = book,
                                    availability = library.bookAvailability[book.id],
                                    onClick = { viewModel.openDetail(DetailRoute.LibraryBook(book.id)) },
                                )
                            }
                            if (library.searchResults.isNotEmpty()) {
                                item {
                                    if (library.searchTotalPages > 1) {
                                        LibraryPaginationBar(
                                            page = library.searchPage,
                                            totalPages = library.searchTotalPages,
                                            loading = library.searching,
                                            onSelectPage = viewModel::loadLibrarySearchPage,
                                            onJumpClick = {
                                                jumpInput = library.searchPage.toString()
                                                showJumpDialog = true
                                            },
                                        )
                                    } else {
                                        InfoNote("共 1 页 · 本页 ${library.searchResults.size} 条结果。点击图书可查看馆藏地与在馆状态。")
                                    }
                                }
                            }
                        }
                    }

                    if (showHistoryOverlay) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .zIndex(9f)
                                .clickable(
                                    indication = null,
                                    interactionSource = remember { MutableInteractionSource() },
                                    onClick = { focusManager.clearFocus() },
                                ),
                        )
                    }
                    androidx.compose.animation.AnimatedVisibility(
                        visible = showHistoryOverlay,
                        enter = fadeIn(tween(150, easing = CampusMotion.EaseOut)) +
                            expandVertically(tween(180, easing = CampusMotion.EaseOut), expandFrom = Alignment.Top),
                        exit = fadeOut(tween(120, easing = CampusMotion.EaseOut)) +
                            shrinkVertically(tween(140, easing = CampusMotion.EaseOut), shrinkTowards = Alignment.Top),
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .zIndex(10f)
                            .padding(horizontal = PagePadding)
                            .padding(top = 2.dp),
                    ) {
                        LibrarySearchHistoryOverlay(
                            history = library.searchHistory,
                            onSelect = ::submitSearch,
                            onRemove = viewModel::removeLibrarySearchHistory,
                            onClearAll = {
                                viewModel.clearLibrarySearchHistory()
                                focusManager.clearFocus()
                            },
                        )
                    }
                }
            }
        }
    }

    if (showJumpDialog) {
        val total = library.searchTotalPages.coerceAtLeast(1)
        val parsed = jumpInput.trim().toIntOrNull()
        val valid = parsed != null && parsed in 1..total
        AlertDialog(
            onDismissRequest = { showJumpDialog = false },
            title = { Text("跳转到指定页") },
            text = {
                Column {
                    Text(
                        text = "请输入 1 ~ $total 之间的页码",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedTextField(
                        value = jumpInput,
                        onValueChange = { raw -> jumpInput = raw.filter { it.isDigit() }.take(4) },
                        singleLine = true,
                        label = { Text("页码") },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(onDone = {
                            if (parsed != null && parsed in 1..total) {
                                showJumpDialog = false
                                viewModel.loadLibrarySearchPage(parsed)
                            }
                        }),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = valid,
                    onClick = {
                        val target = parsed ?: return@TextButton
                        showJumpDialog = false
                        viewModel.loadLibrarySearchPage(target)
                    },
                ) { Text("跳转") }
            },
            dismissButton = {
                TextButton(onClick = { showJumpDialog = false }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun LibrarySearchHistoryOverlay(
    history: List<String>,
    onSelect: (String) -> Unit,
    onRemove: (String) -> Unit,
    onClearAll: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = colors.surface,
        tonalElevation = 3.dp,
        shadowElevation = 10.dp,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.7f)),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.History,
                    contentDescription = null,
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "搜索历史",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = onClearAll,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                ) {
                    Text("清空", style = MaterialTheme.typography.labelSmall)
                }
            }
            HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.5f))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 264.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                history.forEachIndexed { index, word ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(word) }
                            .padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = colors.onSurfaceVariant.copy(alpha = 0.75f),
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = word,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            onClick = { onRemove(word) },
                            modifier = Modifier.size(32.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "删除历史",
                                tint = colors.onSurfaceVariant,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    }
                    if (index != history.lastIndex) {
                        HorizontalDivider(
                            color = colors.outlineVariant.copy(alpha = 0.35f),
                            modifier = Modifier.padding(horizontal = 14.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryPageSummaryRow(
    page: Int,
    totalPages: Int,
    pageSize: Int,
    onJumpClick: (() -> Unit)?,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "第 $page / $totalPages 页 · 本页 $pageSize 条",
            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
            color = colors.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        if (onJumpClick != null) {
            TextButton(
                onClick = onJumpClick,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
            ) {
                Text("跳页", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun LibraryPaginationBar(
    page: Int,
    totalPages: Int,
    loading: Boolean,
    onSelectPage: (Int) -> Unit,
    onJumpClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val visiblePages = remember(page, totalPages) {
        val start = maxOf(1, minOf(page - 1, totalPages - 3))
        val end = minOf(totalPages, start + 3)
        (start..end).toList()
    }
    CampusCard(contentPadding = PaddingValues(14.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PaginationNavButton(
                    text = "上一页",
                    leadingIcon = Icons.Rounded.ChevronLeft,
                    trailingIcon = null,
                    enabled = !loading && page > 1,
                    onClick = { onSelectPage(page - 1) },
                    modifier = Modifier.weight(1f),
                )
                Surface(
                    onClick = onJumpClick,
                    enabled = !loading,
                    shape = RoundedCornerShape(14.dp),
                    color = colors.surfaceContainerHigh,
                    border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.7f)),
                ) {
                    Text(
                        text = "$page / $totalPages",
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontFeatureSettings = "tnum",
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = colors.onSurface,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    )
                }
                PaginationNavButton(
                    text = "下一页",
                    leadingIcon = null,
                    trailingIcon = Icons.Rounded.ChevronRight,
                    enabled = !loading && page < totalPages,
                    onClick = { onSelectPage(page + 1) },
                    modifier = Modifier.weight(1f),
                )
            }
            if (visiblePages.size > 1) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (visiblePages.first() > 1) {
                        PageChip(number = 1, selected = false, enabled = !loading, onClick = { onSelectPage(1) })
                        if (visiblePages.first() > 2) {
                            Text("…", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                        }
                    }
                    visiblePages.forEach { num ->
                        PageChip(
                            number = num,
                            selected = num == page,
                            enabled = !loading && num != page,
                            onClick = { onSelectPage(num) },
                        )
                    }
                    if (visiblePages.last() < totalPages) {
                        if (visiblePages.last() < totalPages - 1) {
                            Text("…", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                        }
                        PageChip(
                            number = totalPages,
                            selected = false,
                            enabled = !loading,
                            onClick = { onSelectPage(totalPages) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PaginationNavButton(
    text: String,
    leadingIcon: ImageVector?,
    trailingIcon: ImageVector?,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val contentColor = if (enabled) colors.onSurface else colors.onSurfaceVariant.copy(alpha = 0.42f)
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(42.dp),
        shape = RoundedCornerShape(14.dp),
        color = if (enabled) colors.surfaceContainerHigh else colors.surfaceContainerLow,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = if (enabled) 0.72f else 0.42f)),
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(2.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                color = contentColor,
                maxLines = 1,
                softWrap = false,
            )
            if (trailingIcon != null) {
                Spacer(modifier = Modifier.width(2.dp))
                Icon(
                    imageVector = trailingIcon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun PageChip(
    number: Int,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(10.dp),
        color = if (selected) colors.primaryContainer else colors.surfaceContainerLow,
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) colors.primary else colors.outlineVariant.copy(alpha = 0.65f),
        ),
    ) {
        Text(
            text = number.toString(),
            style = MaterialTheme.typography.labelMedium.copy(
                fontFeatureSettings = "tnum",
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            ),
            color = if (selected) colors.primary else colors.onSurface,
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun LibraryBookResultCard(
    book: LibraryBookResult,
    availability: Pair<Int, Int>? = null,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val greenAccent = accentColors(Accent.GREEN)
    CampusCard(onClick = onClick, contentPadding = PaddingValues(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.onSurface,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val byline = listOf(book.author, book.publisher, book.publishDate)
                    .filter { it.isNotBlank() }
                    .joinToString(" · ")
                if (byline.isNotBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = byline,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (book.callNumber.isNotBlank() || availability != null) {
                    Spacer(modifier = Modifier.height(7.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (book.callNumber.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = colors.surfaceContainerHigh,
                            ) {
                                Text(
                                    text = "索书号 ${book.callNumber}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    color = colors.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                )
                            }
                        }
                        if (availability != null) {
                            val (avail, total) = availability
                            val hasAvailable = avail > 0
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = if (hasAvailable) greenAccent.container else colors.surfaceContainerHigh,
                            ) {
                                Text(
                                    text = if (hasAvailable) "在馆 $avail/$total" else "已借完",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFeatureSettings = "tnum",
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    color = if (hasAvailable) greenAccent.content else colors.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = colors.onSurfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
