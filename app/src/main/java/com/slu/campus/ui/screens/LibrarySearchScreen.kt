package com.slu.campus.ui.screens

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.slu.campus.online.LibraryBookResult
import com.slu.campus.ui.CampusUiState
import com.slu.campus.ui.CampusViewModel
import com.slu.campus.ui.DetailRoute
import com.slu.campus.ui.components.CampusCard
import com.slu.campus.ui.components.DetailScaffold
import com.slu.campus.ui.components.EmptyState
import com.slu.campus.ui.components.InfoNote
import com.slu.campus.ui.components.LoadingRow
import com.slu.campus.ui.components.PagePadding
import com.slu.campus.ui.components.PrimaryActionButton

@Composable
fun LibrarySearchScreen(
    state: CampusUiState,
    viewModel: CampusViewModel,
) {
    val colors = MaterialTheme.colorScheme
    val library = state.library
    var query by rememberSaveable { mutableStateOf(library.searchQuery) }
    val listState = rememberLazyListState()
    val checking = library.loansLoading || (library.hasSavedSession && !library.sessionChecked)

    LaunchedEffect(Unit) {
        val current = viewModel.uiState.value.library
        if (current.hasSavedSession && !current.sessionChecked) {
            viewModel.loadLibraryLoans(force = true, announce = false)
        }
    }
    LaunchedEffect(library.searchPerformed, library.searchResults.size) {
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
            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                state = listState,
                contentPadding = PaddingValues(horizontal = PagePadding, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it.take(100) },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            enabled = !library.searching,
                            placeholder = { Text("书名 / 作者 / 关键词（如 Python）") },
                            shape = RoundedCornerShape(16.dp),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = {
                                if (query.isNotBlank() && !library.searching) viewModel.searchLibraryBooks(query)
                            }),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        PrimaryActionButton(
                            text = if (library.searching) "检索中" else "检索",
                            onClick = { viewModel.searchLibraryBooks(query) },
                            enabled = query.isNotBlank() && !library.searching,
                            modifier = Modifier.width(88.dp),
                        )
                    }
                }
                if (!library.searchError.isNullOrBlank()) {
                    item { InfoNote("检索提示：${library.searchError}") }
                }
                if (library.searching) {
                    item {
                        CampusCard(contentPadding = PaddingValues(16.dp)) {
                            LoadingRow("正在检索全部馆藏并把所有分页取回，请稍候…")
                        }
                    }
                } else if (!library.searchPerformed) {
                    item {
                        CampusCard {
                            EmptyState(
                                icon = Icons.Rounded.Search,
                                title = "检索馆藏",
                                description = "输入书名、作者或其他关键词，查询图书馆纸本馆藏与借阅状态。例如输入「高等数学」或「Python」。",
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
                    items(library.searchResults, key = { it.id }) { book ->
                        LibraryBookResultCard(
                            book = book,
                            onClick = { viewModel.openDetail(DetailRoute.LibraryBook(book.id)) },
                        )
                    }
                    if (library.searchResults.isNotEmpty()) {
                        item {
                            InfoNote("已加载全部 ${library.searchResults.size} 条结果（来自 OPAC 快速检索的全部页面）。点击图书可查看馆藏地与在馆状态。")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryBookResultCard(
    book: LibraryBookResult,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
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
                if (book.callNumber.isNotBlank()) {
                    Spacer(modifier = Modifier.height(7.dp))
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
