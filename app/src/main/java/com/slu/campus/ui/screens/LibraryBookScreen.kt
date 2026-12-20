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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.slu.campus.online.LibraryBookDetail
import com.slu.campus.online.LibraryHolding
import com.slu.campus.ui.CampusUiState
import com.slu.campus.ui.CampusViewModel
import com.slu.campus.ui.DetailRoute
import com.slu.campus.ui.components.CampusCard
import com.slu.campus.ui.components.DetailScaffold
import com.slu.campus.ui.components.EmptyState
import com.slu.campus.ui.components.InfoNote
import com.slu.campus.ui.components.LoadingRow
import com.slu.campus.ui.components.PagePadding
import com.slu.campus.ui.components.SecondaryActionButton
import com.slu.campus.ui.components.StatusBadge

@Composable
fun LibraryBookScreen(
    route: DetailRoute.LibraryBook,
    state: CampusUiState,
    viewModel: CampusViewModel,
) {
    val colors = MaterialTheme.colorScheme
    val library = state.library
    val detail = library.selectedBook?.takeIf { it.id == route.id }
    val checking = library.bookLoading || (library.hasSavedSession && !library.sessionChecked)

    LaunchedEffect(route.id) {
        val current = viewModel.uiState.value.library
        if (current.hasSavedSession && !current.sessionChecked) {
            viewModel.loadLibraryLoans(force = true, announce = false)
        }
    }
    LaunchedEffect(route.id, library.sessionValid) {
        if (library.sessionValid) {
            viewModel.loadLibraryBook(route.id)
        }
    }

    DetailScaffold(
        title = "图书详情",
        onBack = viewModel::closeDetail,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = PagePadding)
                .padding(top = 8.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when {
                checking && detail == null -> CampusCard(contentPadding = PaddingValues(16.dp)) {
                    LoadingRow("正在加载图书详情…")
                }
                !library.sessionValid -> LibraryLoginRequiredCard(
                    expired = library.hasSavedSession && library.sessionChecked,
                    error = library.bookError,
                    onLogin = { viewModel.openDetail(DetailRoute.LibraryLogin) },
                )
                detail == null && !library.bookError.isNullOrBlank() -> {
                    CampusCard {
                        EmptyState(
                            icon = Icons.Rounded.MenuBook,
                            title = "图书详情加载失败",
                            description = library.bookError.orEmpty(),
                        )
                    }
                    SecondaryActionButton(
                        text = "重试",
                        onClick = { viewModel.loadLibraryBook(route.id) },
                        leadingIcon = Icons.Rounded.Refresh,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                detail == null -> CampusCard(contentPadding = PaddingValues(16.dp)) {
                    LoadingRow("正在加载图书详情…")
                }
                else -> {
                    BookMetadataCard(detail)
                    HoldingsCard(detail)
                    InfoNote("馆藏状态取自图书馆 OPAC 当前页面。「在馆」表示页面未显示借出时间与应还日期；实际可借情况请以图书馆现场与工作人员说明为准。")
                }
            }
        }
    }
}

@Composable
private fun BookMetadataCard(book: LibraryBookDetail) {
    val colors = MaterialTheme.colorScheme
    CampusCard(contentPadding = PaddingValues(16.dp)) {
        Text(
            text = book.title,
            style = MaterialTheme.typography.titleLarge,
            color = colors.onSurface,
            fontWeight = FontWeight.Bold,
        )
        Spacer(modifier = Modifier.height(10.dp))
        val rows = listOf(
            "责任者" to book.author,
            "出版社" to book.publisher,
            "出版时间" to book.publishDate,
            "ISBN" to book.isbn,
            "索书号" to book.callNumber,
            "中图分类" to book.clc,
            "价格" to book.price,
            "主题词" to book.subject,
            "文献类型" to book.docType,
            "语种" to book.language,
            "丛书名" to book.seriesName,
        ).filter { it.second.isNotBlank() }
        rows.forEachIndexed { index, (label, value) ->
            if (index > 0) Spacer(modifier = Modifier.height(7.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.weight(0.26f),
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFeatureSettings = if (label == "索书号" || label == "ISBN" || label == "出版时间") "tnum" else "normal",
                    ),
                    color = colors.onSurface,
                    modifier = Modifier.weight(0.74f),
                    fontWeight = if (label == "索书号") FontWeight.SemiBold else FontWeight.Normal,
                )
            }
        }
    }
}

@Composable
private fun HoldingsCard(book: LibraryBookDetail) {
    val colors = MaterialTheme.colorScheme
    CampusCard(contentPadding = PaddingValues(16.dp)) {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text(
                text = "馆藏与在馆状态",
                style = MaterialTheme.typography.titleMedium,
                color = colors.onSurface,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            if (book.holdings.isNotEmpty()) {
                StatusBadge(
                    text = "可借 ${book.availableCount} / ${book.holdings.size}",
                    containerColor = if (book.availableCount > 0) colors.tertiaryContainer else colors.secondaryContainer,
                    contentColor = if (book.availableCount > 0) colors.onTertiaryContainer else colors.onSecondaryContainer,
                    showDot = true,
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        if (book.holdings.isEmpty()) {
            Text(
                text = "暂未获取到纸本馆藏信息，可能为电子资源或该记录没有可借副本。",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        } else {
            book.holdings.forEachIndexed { index, holding ->
                if (index > 0) Spacer(modifier = Modifier.height(10.dp))
                HoldingRow(holding)
            }
        }
    }
}

@Composable
private fun HoldingRow(holding: LibraryHolding) {
    val colors = MaterialTheme.colorScheme
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text(
                text = holding.location.ifBlank { "馆藏地未知" },
                style = MaterialTheme.typography.titleSmall,
                color = colors.onSurface,
                modifier = Modifier.weight(1f),
            )
            StatusBadge(
                text = if (holding.isAvailable) "在馆" else "已借出",
                containerColor = if (holding.isAvailable) colors.tertiaryContainer else colors.secondaryContainer,
                contentColor = if (holding.isAvailable) colors.onTertiaryContainer else colors.onSecondaryContainer,
                showDot = true,
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        val line1 = listOf(
            "馆藏号 ${holding.callNumber.ifBlank { "—" }}",
            if (holding.denseRack.isNotBlank()) "密集架 ${holding.denseRack}" else "",
        ).filter { it.isNotBlank() }.joinToString(" · ")
        Text(text = line1, style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"), color = colors.onSurfaceVariant)
        if (holding.barcode.isNotBlank()) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = "条码号 ${holding.barcode}",
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                color = colors.onSurfaceVariant,
            )
        }
        if (!holding.isAvailable) {
            Spacer(modifier = Modifier.height(4.dp))
            val loanText = listOf(
                holding.borrowTime.takeIf { it.isNotBlank() }?.let { "借出 $it" } ?: "",
                holding.dueDate.takeIf { it.isNotBlank() }?.let { "应还 $it" } ?: "",
            ).filter { it.isNotBlank() }.joinToString(" · ")
            if (loanText.isNotBlank()) {
                Text(
                    text = loanText,
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = colors.onSurfaceVariant,
                )
            }
        }
    }
}
