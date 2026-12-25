package com.slu.campus.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.alipay.sdk.app.PayTask
import com.slu.campus.domain.formatMoney
import com.slu.campus.domain.formatYuan
import com.slu.campus.online.QzxyRechargeChannel
import com.slu.campus.online.QzxyRechargePackage
import com.slu.campus.online.formatCacheTimestamp
import com.slu.campus.ui.CampusUiState
import com.slu.campus.ui.CampusViewModel
import com.slu.campus.ui.DetailRoute
import com.slu.campus.ui.QzxyPaymentLaunch
import com.slu.campus.ui.components.CampusCard
import com.slu.campus.ui.components.CampusMotion
import com.slu.campus.ui.components.ChoicePill
import com.slu.campus.ui.components.DetailScaffold
import com.slu.campus.ui.components.EmptyState
import com.slu.campus.ui.components.HeroCardContainer
import com.slu.campus.ui.components.InfoNote
import com.slu.campus.ui.components.LoadingRow
import com.slu.campus.ui.components.PagePadding
import com.slu.campus.ui.components.PrimaryActionButton
import com.slu.campus.ui.components.SecondaryActionButton
import com.slu.campus.ui.components.SectionHeader
import com.slu.campus.ui.components.StatusBadge
import com.slu.campus.ui.components.pressScale
import com.slu.campus.ui.theme.heroTealBlueGradient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CampusCardScreen(
    state: CampusUiState,
    viewModel: CampusViewModel,
) {
    val colors = MaterialTheme.colorScheme
    val qzxy = state.qzxy
    val recharge = qzxy.recharge
    val session = qzxy.session
    val context = LocalContext.current
    var showConfirmDialog by remember { mutableStateOf(false) }
    val activeProjectId = session?.projectId
    val targetProjectId = recharge.targetProjectId?.takeIf { it.isNotBlank() } ?: activeProjectId
    val targetProjectName = qzxy.projects.firstOrNull { it.projectId == targetProjectId }?.displayName
        ?.takeIf { it.isNotBlank() }
        ?: recharge.targetProjectName.ifBlank { qzxy.currentProjectName }
    val targetSummary = targetProjectId?.let { qzxy.projectWallets[it] }
    val targetWallet = targetSummary?.wallet ?: if (targetProjectId == activeProjectId) qzxy.wallet else null
    val targetRefreshing = if (targetProjectId == activeProjectId) {
        "sync" in qzxy.loading
    } else {
        "project_wallets" in qzxy.loading
    }
    val loadingWallet = targetRefreshing || targetSummary?.loading == true ||
        (targetWallet == null && ("sync" in qzxy.loading || "project_wallets" in qzxy.loading))
    LaunchedEffect(session?.loginCode, targetProjectId) {
        if (session != null && !targetProjectId.isNullOrBlank()) {
            viewModel.loadRechargeOptions()
        }
    }

    LaunchedEffect(recharge.paymentLaunch?.requestId) {
        val launch = recharge.paymentLaunch ?: return@LaunchedEffect
        when (launch) {
            is QzxyPaymentLaunch.Alipay -> {
                viewModel.ackPaymentLaunch(launch.requestId)
                val activity = context.findActivity()
                if (activity == null) {
                    viewModel.notifyPaymentOpenFailed(launch.requestId, "无法打开支付宝：当前页面不可用")
                    return@LaunchedEffect
                }
                val lifecycleOwner = activity as? LifecycleOwner
                if (lifecycleOwner == null) {
                    viewModel.notifyPaymentOpenFailed(launch.requestId, "无法打开支付宝：当前页面不可用")
                    return@LaunchedEffect
                }
                // Keep the blocking SDK call outside composition cancellation, like the reference client.
                lifecycleOwner.lifecycleScope.launch {
                    val status = withContext(Dispatchers.IO) {
                        runCatching {
                            PayTask(activity).payV2(launch.orderInfo, true)?.get("resultStatus")
                        }.getOrNull()
                    }
                    viewModel.completeAlipayPayment(launch.requestId, status)
                }
            }
            is QzxyPaymentLaunch.Browser -> {
                val opened = runCatching {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse(launch.url))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }.isSuccess
                if (opened) {
                    viewModel.ackPaymentLaunch(launch.requestId)
                } else {
                    viewModel.notifyPaymentOpenFailed(launch.requestId, "无法打开充值页面，请检查是否安装了浏览器")
                }
            }
        }
    }

    DetailScaffold(
        title = "钱包充值",
        onBack = viewModel::closeDetail,
        actions = {
            if (session != null) {
                if (loadingWallet) {
                    Box(modifier = Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    }
                } else {
                    IconButton(
                        onClick = {
                            viewModel.refreshQzxy()
                            viewModel.loadRechargeOptions(force = true)
                        },
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "刷新钱包余额")
                    }
                }
            }
        },
    ) {
        if (session == null) {
            Column(
                modifier = Modifier.fillMaxSize().padding(horizontal = PagePadding).padding(top = 40.dp),
            ) {
                EmptyState(
                    icon = Icons.Rounded.CreditCard,
                    title = "请先登录趣智校园",
                    description = "登录后可查看当前项目钱包余额，并选择充值方式为项目钱包充值。",
                    actionLabel = "去登录",
                    onAction = { viewModel.openDetail(DetailRoute.BindQzxy) },
                )
            }
            return@DetailScaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = PagePadding)
                .padding(top = 8.dp, bottom = 28.dp),
        ) {
            CampusCardHero(
                state = state,
                targetProjectId = targetProjectId,
                targetProjectName = targetProjectName,
            )
            Spacer(modifier = Modifier.height(14.dp))

            SectionHeader(
                title = "项目钱包充值",
                supporting = "充值项目：$targetProjectName · 充值到账后刷新该项目的钱包余额确认",
            )
            Spacer(modifier = Modifier.height(10.dp))
            CampusCard(
                modifier = Modifier.animateContentSize(
                    animationSpec = tween(CampusMotion.STANDARD_MS, easing = CampusMotion.EaseOut),
                ),
                contentPadding = PaddingValues(16.dp),
            ) {
                val loadingConfig = (recharge.loading && recharge.channels.isEmpty()) ||
                    (!recharge.loaded && recharge.error == null)
                AnimatedContent(
                    targetState = loadingConfig,
                    transitionSpec = { CampusMotion.stateCrossfade() },
                    label = "rechargeConfigState",
                ) { isLoadingConfig ->
                    Column(modifier = Modifier.fillMaxWidth()) {
                        if (isLoadingConfig) {
                            LoadingRow(
                                text = "正在读取学校充值配置…",
                                modifier = Modifier.padding(vertical = 12.dp),
                            )
                        } else {
                            val methodsSelectable = !recharge.busy && !recharge.awaitingConfirmation
                            if (recharge.channels.isNotEmpty()) {
                                Text(
                                    text = "充值方式",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.onSurfaceVariant,
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    recharge.channels.forEach { channel ->
                                        ChoicePill(
                                            text = channel.label,
                                            selected = recharge.selectedChannel == channel,
                                            enabled = methodsSelectable,
                                            onClick = { viewModel.selectRechargeChannel(channel) },
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(14.dp))
                            }

                            when {
                                recharge.channels.isEmpty() -> {
                                    Text(
                                        text = recharge.error ?: "本校暂未在趣智校园开通在线充值通道",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = colors.error,
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = "可稍后重试；如仍无可用通道，请通过学校官方渠道或趣智校园官方 App 充值。",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.onSurfaceVariant,
                                    )
                                    Spacer(modifier = Modifier.height(12.dp))
                                    SecondaryActionButton(
                                        text = if (recharge.loading) "正在重新加载…" else "重新加载",
                                        onClick = { viewModel.loadRechargeOptions(force = true) },
                                        enabled = !recharge.loading && !recharge.placing,
                                        leadingIcon = Icons.Rounded.Refresh,
                                    )
                                }
                                else -> {
                                    recharge.noSaveMessage?.takeIf { it.isNotBlank() }?.let { notice ->
                                        InfoNote(notice)
                                        Spacer(modifier = Modifier.height(10.dp))
                                    }
                                    Text(
                                        text = "选择金额",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = colors.onSurfaceVariant,
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    if (recharge.packages.isEmpty()) {
                                        Text(
                                            text = "暂时没有可选充值金额，请稍后刷新",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.onSurfaceVariant,
                                        )
                                    } else {
                                        val selectable = !recharge.busy && !recharge.awaitingConfirmation
                                        recharge.packages.chunked(2).forEach { rowPackages ->
                                            Row(
                                                modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            ) {
                                                rowPackages.forEach { pkg ->
                                                    RechargePackageTile(
                                                        pkg = pkg,
                                                        selected = recharge.selectedPackageId == pkg.typeId,
                                                        enabled = selectable,
                                                        onClick = { viewModel.selectRechargePackage(pkg.typeId) },
                                                        modifier = Modifier.weight(1f),
                                                    )
                                                }
                                                if (rowPackages.size == 1) {
                                                    Spacer(modifier = Modifier.weight(1f))
                                                }
                                            }
                                        }
                                    }
                                    recharge.notice?.takeIf { it.isNotBlank() }?.let { notice ->
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = notice,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.primary,
                                        )
                                    }
                                    recharge.error?.takeIf { it.isNotBlank() }?.let { error ->
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = error,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.error,
                                        )
                                    }
                                    if (recharge.placing || recharge.paying) {
                                        Spacer(modifier = Modifier.height(8.dp))
                                        LoadingRow(
                                            text = if (recharge.placing) "正在创建充值订单…" else "正在等待支付宝支付结果…",
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(12.dp))
                                    if (recharge.awaitingConfirmation) {
                                        PrimaryActionButton(
                                            text = if (targetRefreshing) "正在刷新余额…" else "我已完成支付，刷新余额",
                                            enabled = !targetRefreshing,
                                            onClick = viewModel::refreshAfterRecharge,
                                            leadingIcon = Icons.Rounded.Refresh,
                                        )
                                    } else {
                                        val channel = recharge.selectedChannel
                                        val pkg = recharge.selectedPackage
                                        val buttonText = when {
                                            recharge.placing -> "正在创建充值订单…"
                                            recharge.paying -> "正在等待支付宝支付结果…"
                                            channel == null || pkg == null -> "请选择充值方式与金额"
                                            channel == QzxyRechargeChannel.CAMPUS -> "校园卡支付 ¥${pkg.amount}"
                                            channel == QzxyRechargeChannel.ALIPAY -> "支付宝支付 ¥${pkg.amount}"
                                            else -> "聚合收银台支付 ¥${pkg.amount}"
                                        }
                                        PrimaryActionButton(
                                            text = buttonText,
                                            enabled = recharge.canSubmit,
                                            onClick = { showConfirmDialog = true },
                                            leadingIcon = Icons.Rounded.AccountBalanceWallet,
                                        )
                                    }
                                    if (recharge.paying && recharge.paymentLaunch == null) {
                                        Spacer(modifier = Modifier.height(8.dp))
                                        SecondaryActionButton(
                                            text = "支付结果未确认？刷新余额",
                                            onClick = viewModel::refreshAfterRecharge,
                                            leadingIcon = Icons.Rounded.Refresh,
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(10.dp))
                                    SecondaryActionButton(
                                        text = if (loadingWallet) "正在刷新…" else "刷新钱包余额",
                                        enabled = !loadingWallet && !recharge.busy,
                                        onClick = {
                                            viewModel.refreshCampusCard(announce = true)
                                            viewModel.refreshQzxy()
                                        },
                                        leadingIcon = Icons.Rounded.Refresh,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
            InfoNote(
                text = "充值订单与支付方式由趣智校园服务端下发并完成支付，本应用不会在本地增加项目钱包余额；支付完成后刷新所选项目的钱包余额，以服务端结果为准。不同项目钱包相互独立，充值不会切换或影响当前设备所在项目；所选项目可用的充值渠道以服务端返回为准。校园一卡通（大钱包）充值请从首页或生活页的「校园一卡通」入口进入，与本页的项目钱包相互独立。",
            )
        }
    }

    if (showConfirmDialog) {
        val channel = recharge.selectedChannel
        val pkg = recharge.selectedPackage
        if (channel != null && pkg != null) {
            AlertDialog(
                onDismissRequest = { showConfirmDialog = false },
                title = { Text("确认钱包充值") },
                text = {
                    Column {
                        Text("充值项目：$targetProjectName")
                        Spacer(modifier = Modifier.height(4.dp))
                        Text("支付方式：${channel.label}")
                        Spacer(modifier = Modifier.height(4.dp))
                        Text("充值金额：¥${pkg.amount}")
                        if (pkg.givenMoney > 0.0) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text("赠送金额：¥${formatMoney(pkg.givenMoney)}")
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = when (channel) {
                                QzxyRechargeChannel.CAMPUS ->
                                    "将打开学校支付页面，为所选项目（$targetProjectName）的钱包充值。"
                                QzxyRechargeChannel.ALIPAY ->
                                    "将拉起支付宝，为所选项目（$targetProjectName）的钱包充值。"
                                QzxyRechargeChannel.JUHE ->
                                    "将打开聚合收银台页面，为所选项目（$targetProjectName）的钱包充值，返回后刷新余额。"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "请确认充值项目、充值金额与支付方式；本应用不会在本地虚增钱包余额，也不会自动重复下单。",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            showConfirmDialog = false
                            viewModel.submitRecharge()
                        },
                    ) {
                        Text("确认充值")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showConfirmDialog = false }) { Text("取消") }
                },
            )
        }
    }
}

@Composable
private fun CampusCardHero(
    state: CampusUiState,
    targetProjectId: String?,
    targetProjectName: String,
) {
    val qzxy = state.qzxy
    val activeProjectId = qzxy.session?.projectId
    val summary = targetProjectId?.let { qzxy.projectWallets[it] }
    val wallet = summary?.wallet ?: if (targetProjectId == activeProjectId) qzxy.wallet else null
    val white = Color.White
    val syncing = summary?.loading == true || if (targetProjectId == activeProjectId) {
        "sync" in qzxy.loading
    } else {
        "project_wallets" in qzxy.loading && wallet == null
    }
    HeroCardContainer(gradient = heroTealBlueGradient()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(
                modifier = Modifier.size(46.dp),
                shape = RoundedCornerShape(15.dp),
                color = white.copy(alpha = 0.18f),
                border = BorderStroke(1.dp, white.copy(alpha = 0.24f)),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.AccountBalanceWallet,
                        contentDescription = null,
                        tint = white,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "所选项目钱包余额",
                    style = MaterialTheme.typography.labelMedium,
                    color = white.copy(alpha = 0.84f),
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = targetProjectName,
                    style = MaterialTheme.typography.bodySmall,
                    color = white.copy(alpha = 0.86f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                qzxy.schoolName?.takeIf { it.isNotBlank() }?.let {
                    Spacer(modifier = Modifier.height(1.dp))
                    Text(
                        text = "与校园一卡通余额相互独立 · 项目钱包独立记账",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                        color = white.copy(alpha = 0.76f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (syncing) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = white.copy(alpha = 0.85f),
                )
            }
        }
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = wallet?.let { formatYuan(it.balance) } ?: "—",
            style = MaterialTheme.typography.displayMedium.copy(
                fontSize = 38.sp,
                lineHeight = 44.sp,
                fontFeatureSettings = "tnum",
            ),
            color = white,
            fontWeight = FontWeight.Bold,
        )
        Spacer(modifier = Modifier.height(6.dp))
        val walletCacheStamp = if (qzxy.walletFromCache) formatCacheTimestamp(qzxy.walletUpdatedAtMs) else ""
        Text(
            text = when {
                wallet == null -> "正在同步钱包余额…"
                qzxy.walletFromCache ->
                    "离线缓存${if (walletCacheStamp.isNotBlank()) " · $walletCacheStamp" else ""} · 联网后点右上角刷新"
                else -> "充值到账后刷新余额 · 数据来自趣智钱包接口"
            },
            style = MaterialTheme.typography.bodySmall,
            color = white.copy(alpha = 0.84f),
        )
        Spacer(modifier = Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatusBadge(
                text = "基本 ${wallet?.basicMoney?.let { formatYuan(it) } ?: "—"}",
                containerColor = white.copy(alpha = 0.18f),
                contentColor = white,
            )
            StatusBadge(
                text = "赠送 ${wallet?.givenMoney?.let { formatYuan(it) } ?: "—"}",
                containerColor = white.copy(alpha = 0.18f),
                contentColor = white,
            )
        }
    }
}

@Composable
private fun RechargePackageTile(
    pkg: QzxyRechargePackage,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val bgColor by animateColorAsState(
        targetValue = if (selected) colors.primaryContainer.copy(alpha = 0.58f) else colors.surfaceContainerLow,
        animationSpec = tween(CampusMotion.QUICK_MS, easing = CampusMotion.EaseOut),
        label = "rechargePkgBg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) colors.primary else colors.outlineVariant.copy(alpha = 0.72f),
        animationSpec = tween(CampusMotion.QUICK_MS, easing = CampusMotion.EaseOut),
        label = "rechargePkgBorder",
    )
    Surface(
        onClick = onClick,
        modifier = modifier.pressScale(interactionSource, enabled = enabled, pressedScale = 0.965f),
        enabled = enabled,
        shape = RoundedCornerShape(16.dp),
        color = bgColor,
        border = BorderStroke(1.dp, borderColor),
        interactionSource = interactionSource,
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "¥${pkg.amount}",
                    style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                    color = if (selected) colors.primary else colors.onSurface,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                if (selected) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = "已选择",
                        tint = colors.primary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = if (pkg.givenMoney > 0.0) "赠 ¥${formatMoney(pkg.givenMoney)}" else "项目钱包充值",
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Start,
            )
        }
    }
}

private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}
