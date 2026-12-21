package com.slu.campus.ui.screens

import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.content.ComponentName
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.webkit.CookieManager
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.slu.campus.data.Accent
import com.slu.campus.domain.formatCentsYuan
import com.slu.campus.online.YktPayChannel
import com.slu.campus.online.YktProtocol
import com.slu.campus.online.YktSession
import com.slu.campus.online.formatCacheTimestamp
import com.slu.campus.ui.CampusUiState
import com.slu.campus.ui.CampusViewModel
import com.slu.campus.ui.YktUiState
import com.slu.campus.ui.components.AccentIconBox
import com.slu.campus.ui.components.CampusCard
import com.slu.campus.ui.components.CampusMotion
import com.slu.campus.ui.components.ChoicePill
import com.slu.campus.ui.components.DetailScaffold
import com.slu.campus.ui.components.HeroCardContainer
import com.slu.campus.ui.components.InfoNote
import com.slu.campus.ui.components.LoadingRow
import com.slu.campus.ui.components.PagePadding
import com.slu.campus.ui.components.PrimaryActionButton
import com.slu.campus.ui.components.SecondaryActionButton
import com.slu.campus.ui.components.SectionHeader
import com.slu.campus.ui.components.pressScale
import com.slu.campus.ui.theme.accentColors
import com.slu.campus.ui.theme.heroTealBlueGradient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume

private val YKT_PRESET_AMOUNTS = listOf(10, 50, 100, 200, 300, 500)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun YktScreen(
    state: CampusUiState,
    viewModel: CampusViewModel,
) {
    val ykt = state.ykt
    val paymentUrl = ykt.paymentUrl
    if (paymentUrl != null) {
        YktPaymentWebScreen(
            url = paymentUrl,
            channelName = ykt.paymentChannelName,
            ykt = ykt,
            viewModel = viewModel,
        )
        return
    }

    var showConfirm by remember { mutableStateOf(false) }
    var showLogoutConfirm by remember { mutableStateOf(false) }
    LaunchedEffect(ykt.session?.token) {
        if (ykt.session != null) {
            if (!ykt.balanceLoaded) viewModel.refreshYktBalance(announce = false)
            viewModel.loadYktChannels()
            viewModel.loadYktTrades()
        }
    }

    DetailScaffold(
        title = "校园一卡通",
        onBack = viewModel::closeDetail,
        actions = {
            if (ykt.isLoggedIn) {
                if ("balance" in ykt.loading) {
                    Box(modifier = Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    }
                } else {
                    IconButton(onClick = {
                        viewModel.refreshYktBalance(announce = true)
                        viewModel.loadYktTrades(force = true)
                    }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "刷新一卡通余额")
                    }
                }
            }
        },
    ) {
        val refreshing = ykt.isLoggedIn && ("balance" in ykt.loading || ykt.tradesLoading)
        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = {
                if (ykt.isLoggedIn) {
                    viewModel.refreshYktBalance(announce = false)
                    viewModel.loadYktTrades(force = true)
                }
            },
            modifier = Modifier.fillMaxSize(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = PagePadding)
                    .padding(top = 8.dp, bottom = 28.dp),
            ) {
                if (!ykt.isLoggedIn) {
                    YktLoginContent(ykt = ykt, viewModel = viewModel)
                } else {
                    YktAccountContent(
                        ykt = ykt,
                        onRefresh = { viewModel.refreshYktBalance(announce = true) },
                        onRetryChannels = { viewModel.loadYktChannels(force = true) },
                        onShowConfirm = { showConfirm = true },
                        onShowLogout = { showLogoutConfirm = true },
                        viewModel = viewModel,
                    )
                }
            }
        }
    }

    if (showConfirm) {
        val channel = ykt.selectedChannel
        val cents = ykt.amountCents
        if (channel != null && cents != null) {
            AlertDialog(
                onDismissRequest = { showConfirm = false },
                title = { Text("确认一卡通充值") },
                text = {
                    Column {
                        Text("充值对象：校园一卡通（大钱包）")
                        Spacer(modifier = Modifier.height(4.dp))
                        Text("学号 / 工号：${ykt.session?.workNo.orEmpty()}")
                        val userName = ykt.session?.userName.orEmpty()
                        if (userName.isNotBlank()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text("姓名：$userName")
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text("支付方式：${channel.label}")
                        Spacer(modifier = Modifier.height(4.dp))
                        Text("充值金额：${formatCentsYuan(cents)}")
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "确认后将向学校一卡通系统创建充值订单，并在本应用内打开学校官方支付页面。请核对金额；支付完成后返回刷新一卡通余额，到账以学校系统为准。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            showConfirm = false
                            viewModel.submitYktRecharge()
                        },
                    ) { Text("确认充值") }
                },
                dismissButton = {
                    TextButton(onClick = { showConfirm = false }) { Text("取消") }
                },
            )
        }
    }

    if (showLogoutConfirm) {
        AlertDialog(
            onDismissRequest = { showLogoutConfirm = false },
            title = { Text("退出一卡通登录") },
            text = { Text("退出后将清除本机保存的一卡通登录令牌和余额缓存，下次需要重新登录。趣智校园和喜鹊儿登录不受影响。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showLogoutConfirm = false
                        viewModel.logoutYkt()
                    },
                ) { Text("退出登录") }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutConfirm = false }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun YktLoginContent(
    ykt: YktUiState,
    viewModel: CampusViewModel,
) {
    val colors = MaterialTheme.colorScheme
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    var account by rememberSaveable { mutableStateOf(ykt.lastAccount) }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    val submitting = "auth" in ykt.loading
    fun submitIfReady() {
        if (!submitting && account.isNotBlank() && password.isNotBlank()) {
            keyboardController?.hide()
            viewModel.submitYktLogin(account, password)
        }
    }
    LaunchedEffect(ykt.lastAccount) {
        if (account.isBlank() && ykt.lastAccount.isNotBlank()) account = ykt.lastAccount
    }
    YktHero(
        title = "智慧校园一卡通",
        subtitle = "安徽三联学院 · 余额查询与充值",
        description = "使用学校一卡通账号登录，可查看大钱包、补助钱包、促销钱包余额，并为一卡通大钱包充值。",
    )
    Spacer(modifier = Modifier.height(14.dp))
    SectionHeader(
        title = "登录一卡通",
        supporting = "账号与趣智校园、喜鹊儿相互独立",
    )
    Spacer(modifier = Modifier.height(10.dp))
    CampusCard(contentPadding = PaddingValues(16.dp)) {
        if (ykt.sessionExpired) {
            Text(
                text = "一卡通登录已失效，请重新输入密码登录。",
                style = MaterialTheme.typography.bodySmall,
                color = colors.error,
            )
            Spacer(modifier = Modifier.height(8.dp))
        }
        OutlinedTextField(
            value = account,
            onValueChange = {
                account = it.trim()
                viewModel.clearYktAuthError()
            },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("学号 / 工号") },
            placeholder = { Text("例如 2023123456") },
            singleLine = true,
            enabled = !submitting,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Next),
            keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
            shape = RoundedCornerShape(14.dp),
        )
        Spacer(modifier = Modifier.height(10.dp))
        OutlinedTextField(
            value = password,
            onValueChange = {
                password = it
                viewModel.clearYktAuthError()
            },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("一卡通登录密码") },
            placeholder = { Text("默认密码为身份证后六位") },
            supportingText = { Text("默认密码为身份证后六位；如已修改请使用新密码") },
            singleLine = true,
            enabled = !submitting,
            visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { submitIfReady() }),
            trailingIcon = {
                IconButton(onClick = { showPassword = !showPassword }) {
                    Icon(
                        imageVector = if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = if (showPassword) "隐藏密码" else "显示密码",
                    )
                }
            },
            shape = RoundedCornerShape(14.dp),
        )
        ykt.authError?.takeIf { it.isNotBlank() }?.let { error ->
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = error,
                style = MaterialTheme.typography.bodySmall,
                color = colors.error,
            )
        }
        Spacer(modifier = Modifier.height(14.dp))
        PrimaryActionButton(
            text = if (submitting) "正在登录并查询余额…" else "登录并查询余额",
            enabled = !submitting && account.isNotBlank() && password.isNotBlank(),
            onClick = { submitIfReady() },
            leadingIcon = Icons.Rounded.CreditCard,
        )
    }
    Spacer(modifier = Modifier.height(12.dp))
    InfoNote(
        text = "登录按学校「智慧校园一卡通」的登录接口完成，密码不会保存在本应用，仅登录令牌使用系统 Keystore 加密保存。学校一卡通页面目前使用 HTTP，因此登录凭据会按学校现有方式传输；请勿把一卡通密码用于其他网站。充值由学校统一支付平台完成，本应用不保存银行卡或支付密码。",
    )
}

@Composable
private fun YktAccountContent(
    ykt: YktUiState,
    onRefresh: () -> Unit,
    onRetryChannels: () -> Unit,
    onShowConfirm: () -> Unit,
    onShowLogout: () -> Unit,
    viewModel: CampusViewModel,
) {
    val colors = MaterialTheme.colorScheme
    val session = ykt.session ?: return
    YktBalanceHero(ykt = ykt, session = session)
    if (!ykt.balanceError.isNullOrBlank()) {
        Spacer(modifier = Modifier.height(8.dp))
        InfoNote(text = "余额同步：${ykt.balanceError}。可点击右上角刷新重试。")
    }
    Spacer(modifier = Modifier.height(14.dp))

    SectionHeader(
        title = "余额明细",
        supporting = "数据来自学校一卡通接口 · 与趣智项目钱包相互独立",
    )
    Spacer(modifier = Modifier.height(10.dp))
    CampusCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)) {
        when {
            ykt.balance == null && "balance" in ykt.loading -> {
                LoadingRow(text = "正在查询一卡通余额…", modifier = Modifier.padding(vertical = 8.dp))
            }
            ykt.balance == null -> {
                Column(modifier = Modifier.padding(vertical = 12.dp)) {
                    Text(
                        text = ykt.balanceError ?: "暂未获取到一卡通余额",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.error,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    SecondaryActionButton(
                        text = if ("balance" in ykt.loading) "正在刷新…" else "重新查询余额",
                        enabled = "balance" !in ykt.loading,
                        onClick = onRefresh,
                        leadingIcon = Icons.Rounded.Refresh,
                    )
                }
            }
            else -> {
                val balance = ykt.balance
                YktBalanceRow("大钱包", "可用主余额", balance.wallet0Cents, emphasized = true)
                HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.65f))
                YktBalanceRow("补助钱包", "学校补助账户", balance.wallet1Cents)
                HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.65f))
                YktBalanceRow("促销钱包", "活动促销账户", balance.wallet2Cents)
            }
        }
    }
    Spacer(modifier = Modifier.height(18.dp))
    YktBillsCard(ykt = ykt, viewModel = viewModel)
    Spacer(modifier = Modifier.height(20.dp))

    SectionHeader(
        title = "一卡通充值",
        supporting = "为校园一卡通大钱包充值 · 到账后重新查询余额确认",
    )
    Spacer(modifier = Modifier.height(10.dp))
    AnimatedContent(
        targetState = ykt.awaitingPayment,
        transitionSpec = { CampusMotion.stateCrossfade() },
        label = "yktRechargeState",
    ) { awaiting ->
        if (awaiting) {
            YktAwaitingPaymentCard(ykt = ykt, viewModel = viewModel)
        } else {
            YktRechargeForm(
                ykt = ykt,
                onRetryChannels = onRetryChannels,
                onShowConfirm = onShowConfirm,
                viewModel = viewModel,
            )
        }
    }
    Spacer(modifier = Modifier.height(12.dp))
    InfoNote(
        text = "充值金额与支付方式来自学校一卡通系统。支付宝通道确认后直接拉起支付宝完成支付，无需扫码；微信通道确认后在本应用内打开学校官方支付页，出现二维码后点底部「保存并打开微信扫一扫」会自动把当前支付页存入相册并直接打开微信扫一扫，在扫一扫界面点左下角「相册」选择刚保存的图片即可；也可点「仅保存」自行选图、用另一台设备扫描或「浏览器」打开。本应用不会在本地增加余额，到账以重新查询的一卡通余额为准。",
    )
    Spacer(modifier = Modifier.height(8.dp))
    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        TextButton(onClick = onShowLogout) {
            Text("退出一卡通登录", color = colors.onSurfaceVariant)
        }
    }
}

@Composable
private fun YktHero(
    title: String,
    subtitle: String,
    description: String,
) {
    val white = Color.White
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
                        imageVector = Icons.Rounded.CreditCard,
                        contentDescription = null,
                        tint = white,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = white,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = white.copy(alpha = 0.86f),
                )
            }
        }
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = description,
            style = MaterialTheme.typography.bodySmall,
            color = white.copy(alpha = 0.86f),
        )
    }
}

@Composable
private fun YktBalanceHero(
    ykt: YktUiState,
    session: YktSession,
) {
    val white = Color.White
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
                        imageVector = Icons.Rounded.CreditCard,
                        contentDescription = null,
                        tint = white,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "校园一卡通 · 大钱包",
                    style = MaterialTheme.typography.labelMedium,
                    color = white.copy(alpha = 0.88f),
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = listOf(session.schoolName.ifBlank { "安徽三联学院" }, session.userName, session.workNo)
                        .filter { it.isNotBlank() }
                        .joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = white.copy(alpha = 0.86f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if ("balance" in ykt.loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = white.copy(alpha = 0.88f),
                )
            }
        }
        Spacer(modifier = Modifier.height(14.dp))
        val main = ykt.balance?.wallet0Cents
        Text(
            text = when {
                main != null -> formatCentsYuan(main)
                "balance" in ykt.loading -> "…"
                else -> "—"
            },
            style = MaterialTheme.typography.displayMedium.copy(
                fontSize = 38.sp,
                lineHeight = 44.sp,
                fontFeatureSettings = "tnum",
            ),
            color = white,
            fontWeight = FontWeight.Bold,
        )
        Spacer(modifier = Modifier.height(6.dp))
        val cacheStamp = formatCacheTimestamp(ykt.balanceUpdatedAtMs)
        Text(
            text = when {
                main != null && ykt.balanceFromCache ->
                    "离线缓存${if (cacheStamp.isNotBlank()) " · $cacheStamp" else ""} · 联网后自动刷新"
                main != null -> "大钱包余额 · 数据来自学校一卡通接口"
                "balance" in ykt.loading -> "正在查询一卡通余额…"
                else -> "暂未获取到余额，可点击右上角刷新"
            },
            style = MaterialTheme.typography.bodySmall,
            color = white.copy(alpha = 0.84f),
        )
        Spacer(modifier = Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            YktHeroPill("补助 ${ykt.balance?.wallet1Cents?.let(::formatCentsYuan) ?: "—"}")
            YktHeroPill("促销 ${ykt.balance?.wallet2Cents?.let(::formatCentsYuan) ?: "—"}")
        }
    }
}

@Composable
private fun YktHeroPill(text: String) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = Color.White.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f)),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
            color = Color.White,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
        )
    }
}

@Composable
private fun YktBalanceRow(
    label: String,
    caption: String,
    cents: Long?,
    emphasized: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = if (emphasized) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
                color = colors.onSurface,
                fontWeight = if (emphasized) FontWeight.SemiBold else FontWeight.Normal,
            )
            Text(
                text = caption,
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
            )
        }
        Text(
            text = cents?.let(::formatCentsYuan) ?: "—",
            style = (if (emphasized) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge).copy(
                fontFeatureSettings = "tnum",
            ),
            color = colors.onSurface,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun YktBillsCard(
    ykt: YktUiState,
    viewModel: CampusViewModel,
) {
    val colors = MaterialTheme.colorScheme
    val tradesStamp = if (ykt.tradesFromCache) formatCacheTimestamp(ykt.tradesUpdatedAtMs) else ""
    Column {
        SectionHeader(
            title = "一卡通账单",
            supporting = if (ykt.tradesFromCache && ykt.trades.isNotEmpty()) {
                "离线账单快照${if (tradesStamp.isNotBlank()) " · $tradesStamp" else ""} · 与趣智项目钱包账单相互独立"
            } else {
                "学校一卡通消费 / 充值记录 · 与趣智项目钱包账单相互独立"
            },
        )
        Spacer(modifier = Modifier.height(10.dp))
        CampusCard(
            modifier = Modifier.animateContentSize(
                animationSpec = tween(CampusMotion.STANDARD_MS, easing = CampusMotion.EaseOut),
            ),
            contentPadding = PaddingValues(16.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(7 to "近一周", 30 to "近一月", 90 to "近三月").forEach { (days, label) ->
                    ChoicePill(
                        text = label,
                        selected = ykt.tradesDays == days,
                        enabled = !ykt.tradesLoading,
                        onClick = { viewModel.selectYktTradeDays(days) },
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            when {
                ykt.tradesLoading && ykt.trades.isEmpty() -> {
                    LoadingRow(text = "正在查询一卡通账单…", modifier = Modifier.padding(vertical = 8.dp))
                }
                ykt.tradesError != null && ykt.trades.isEmpty() -> {
                    Text(
                        text = ykt.tradesError,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.error,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    SecondaryActionButton(
                        text = if (ykt.tradesLoading) "正在重新加载…" else "重新加载账单",
                        enabled = !ykt.tradesLoading,
                        onClick = { viewModel.loadYktTrades(force = true) },
                        leadingIcon = Icons.Rounded.Refresh,
                    )
                }
                else -> {
                    val stats = YktProtocol.summarizeTrades(ykt.trades)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        YktBillStat("支出", formatCentsYuan(stats.expenseCents), Modifier.weight(1f))
                        YktBillStat("充值/收入", formatCentsYuan(stats.incomeCents), Modifier.weight(1f))
                        YktBillStat("记录", "${maxOf(ykt.tradesTotal, ykt.trades.size)} 笔", Modifier.weight(1f))
                    }
                    if (ykt.tradesDataDays < ykt.tradesDays && ykt.tradesFromCache) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "当前离线缓存仅覆盖近 ${ykt.tradesDataDays} 天，联网刷新后可获取近 ${ykt.tradesDays} 天完整记录",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    if (stats.excludedTransferCount > 0) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "已排除 ${stats.excludedTransferCount} 笔「用水支出」（共 ${formatCentsYuan(stats.excludedTransferCents)}，划转至洗浴钱包不计支出）",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.65f))
                    if (ykt.trades.isEmpty()) {
                        Text(
                            text = if (ykt.tradesLoading) "正在刷新账单…" else "该时间段暂无账单记录",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 14.dp),
                        )
                    } else {
                        val shown = ykt.trades.take(20)
                        shown.forEachIndexed { index, trade ->
                            YktTradeRow(trade)
                            if (index != shown.lastIndex) {
                                HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.55f))
                            }
                        }
                        if (ykt.trades.size > shown.size || ykt.trades.size < ykt.tradesTotal) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = buildString {
                                    if (ykt.trades.size > shown.size) append("仅显示最近 ${shown.size} 笔；")
                                    append("已加载 ${ykt.trades.size} 笔，共 ${ykt.tradesTotal} 笔")
                                    if (ykt.trades.size < ykt.tradesTotal) append("；统计基于已加载记录")
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.onSurfaceVariant,
                            )
                            if (ykt.trades.size < ykt.tradesTotal && !ykt.tradesFromCache) {
                                TextButton(
                                    onClick = viewModel::loadMoreYktTrades,
                                    enabled = !ykt.tradesLoading,
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                                ) {
                                    Text(
                                        text = if (ykt.tradesLoading) "正在继续加载…" else "继续加载剩余账单",
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                }
                            }
                        }
                    }
                    ykt.tradesError?.takeIf { it.isNotBlank() }?.let { error ->
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(text = error, style = MaterialTheme.typography.bodySmall, color = colors.error)
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    SecondaryActionButton(
                        text = if (ykt.tradesLoading) "正在刷新账单…" else "刷新账单",
                        enabled = !ykt.tradesLoading,
                        onClick = { viewModel.loadYktTrades(force = true) },
                        leadingIcon = Icons.Rounded.Refresh,
                    )
                }
            }
        }
    }
}

@Composable
private fun YktBillStat(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = colors.surfaceContainerLow,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.5f)),
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                color = colors.onSurface,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun YktTradeRow(trade: com.slu.campus.online.YktTrade) {
    val colors = MaterialTheme.colorScheme
    val isWaterTransfer = YktProtocol.isWaterWalletTransfer(trade)
    val positive = trade.amountCents > 0
    val negative = trade.amountCents < 0
    val amountText = when {
        positive -> "+${formatCentsYuan(trade.amountCents)}"
        negative -> "-${formatCentsYuan(-trade.amountCents)}"
        else -> formatCentsYuan(0)
    }
    val method = YktProtocol.tradeMethodLabel(trade.isRecharge, trade.payWay)
    val subtitle = listOfNotNull(
        trade.tradeTime.takeIf { it.isNotBlank() },
        trade.devName.takeIf { it.isNotBlank() },
        method.takeIf { it.isNotBlank() },
        "划转至洗浴 · 不计支出".takeIf { isWaterTransfer },
    ).joinToString(" · ")
    val greenAccent = accentColors(Accent.GREEN)
    val redAccent = accentColors(Accent.RED)
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            modifier = Modifier.size(34.dp),
            shape = RoundedCornerShape(10.dp),
            color = when {
                isWaterTransfer -> colors.surfaceContainerHigh
                positive -> greenAccent.container
                negative -> redAccent.container
                else -> colors.surfaceContainerHigh
            },
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = if (positive) Icons.Rounded.ArrowDownward else Icons.Rounded.ArrowUpward,
                    contentDescription = null,
                    tint = when {
                        isWaterTransfer -> colors.onSurfaceVariant
                        positive -> greenAccent.content
                        negative -> redAccent.content
                        else -> colors.onSurfaceVariant
                    },
                    modifier = Modifier.size(17.dp),
                )
            }
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = trade.desc.ifBlank { "一卡通交易" },
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurface,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = amountText,
            style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
            color = when {
                isWaterTransfer -> colors.onSurfaceVariant
                positive -> greenAccent.content
                negative -> colors.error
                else -> colors.onSurface
            },
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

@Composable
private fun YktAwaitingPaymentCard(
    ykt: YktUiState,
    viewModel: CampusViewModel,
) {
    val colors = MaterialTheme.colorScheme
    val loading = "balance" in ykt.loading
    CampusCard(contentPadding = PaddingValues(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AccentIconBox(icon = Icons.Rounded.QrCode2, accent = Accent.ORANGE, size = 40.dp, iconSize = 20.dp)
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "订单已创建，等待支付完成",
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.onSurface,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = ykt.notice ?: "请在学校支付页面完成支付；已支付请刷新一卡通余额确认到账。",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        PrimaryActionButton(
            text = if (loading) "正在刷新一卡通余额…" else "我已完成支付，刷新余额",
            enabled = !loading,
            onClick = viewModel::refreshYktAfterPayment,
            leadingIcon = Icons.Rounded.Refresh,
        )
        Spacer(modifier = Modifier.height(8.dp))
        SecondaryActionButton(
            text = "未支付，重新选择金额",
            enabled = !loading,
            onClick = viewModel::dismissYktAwaitingPayment,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "若已付款但余额暂时没变，请稍等几秒后再次刷新；到账与金额以学校一卡通系统为准，本应用不会在本地修改余额。",
            style = MaterialTheme.typography.labelSmall,
            color = colors.onSurfaceVariant,
        )
    }
}

@Composable
private fun YktRechargeForm(
    ykt: YktUiState,
    onRetryChannels: () -> Unit,
    onShowConfirm: () -> Unit,
    viewModel: CampusViewModel,
) {
    val colors = MaterialTheme.colorScheme
    val editable = !ykt.busy && !ykt.awaitingPayment
    val selectedCents = ykt.amountCents
    CampusCard(contentPadding = PaddingValues(16.dp)) {
        Text(
            text = "充值金额",
            style = MaterialTheme.typography.labelMedium,
            color = colors.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(8.dp))
        YKT_PRESET_AMOUNTS.chunked(3).forEach { rowAmounts ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                rowAmounts.forEach { yuan ->
                    val selected = selectedCents == yuan * 100L
                    val interactionSource = remember { MutableInteractionSource() }
                    val bgColor by animateColorAsState(
                        targetValue = if (selected) colors.primaryContainer.copy(alpha = 0.58f) else colors.surfaceContainerLow,
                        animationSpec = tween(CampusMotion.QUICK_MS, easing = CampusMotion.EaseOut),
                        label = "yktPresetBg",
                    )
                    val borderColor by animateColorAsState(
                        targetValue = if (selected) colors.primary else colors.outlineVariant.copy(alpha = 0.72f),
                        animationSpec = tween(CampusMotion.QUICK_MS, easing = CampusMotion.EaseOut),
                        label = "yktPresetBorder",
                    )
                    Surface(
                        onClick = { viewModel.selectYktAmount(yuan.toString()) },
                        enabled = editable,
                        modifier = Modifier.weight(1f).pressScale(interactionSource, enabled = editable, pressedScale = 0.96f),
                        shape = RoundedCornerShape(14.dp),
                        color = bgColor,
                        border = BorderStroke(1.dp, borderColor),
                        interactionSource = interactionSource,
                    ) {
                        Box(
                            modifier = Modifier.padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "¥$yuan",
                                style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                                color = if (selected) colors.primary else colors.onSurface,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(2.dp))
        OutlinedTextField(
            value = ykt.amountInput,
            onValueChange = viewModel::selectYktAmount,
            modifier = Modifier.fillMaxWidth(),
            enabled = editable,
            singleLine = true,
            label = { Text("充值金额（元）") },
            placeholder = { Text("输入自定义金额，最多两位小数") },
            prefix = { Text("¥", style = MaterialTheme.typography.titleMedium) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            isError = ykt.amountInput.isNotBlank() && selectedCents == null,
            shape = RoundedCornerShape(14.dp),
        )
        if (ykt.amountInput.isNotBlank() && selectedCents == null) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "请输入大于 0 的金额，最多两位小数",
                style = MaterialTheme.typography.bodySmall,
                color = colors.error,
            )
        }
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = "支付方式",
            style = MaterialTheme.typography.labelMedium,
            color = colors.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(8.dp))
        when {
            ykt.channels.isEmpty() && !ykt.channelsLoaded -> {
                LoadingRow(text = "正在读取学校一卡通充值方式…")
            }
            ykt.channels.isEmpty() -> {
                Text(
                    text = ykt.channelsError ?: "学校暂未配置可用的一卡通充值方式",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.error,
                )
                Spacer(modifier = Modifier.height(8.dp))
                SecondaryActionButton(
                    text = if ("channels" in ykt.loading) "正在重新加载…" else "重新加载充值方式",
                    enabled = "channels" !in ykt.loading && !ykt.placing,
                    onClick = onRetryChannels,
                    leadingIcon = Icons.Rounded.Refresh,
                )
            }
            else -> {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ykt.channels.forEach { channel ->
                        val selected = ykt.selectedChannel?.channelName == channel.channelName
                        YktChannelTile(
                            channel = channel,
                            selected = selected,
                            enabled = editable,
                            onClick = { viewModel.selectYktChannel(channel) },
                        )
                    }
                }
                if (!ykt.channelsError.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = ykt.channelsError,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.error,
                    )
                }
            }
        }
        ykt.error?.takeIf { it.isNotBlank() }?.let { error ->
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = error,
                style = MaterialTheme.typography.bodySmall,
                color = colors.error,
            )
        }
        ykt.notice?.takeIf { it.isNotBlank() }?.let { notice ->
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = notice,
                style = MaterialTheme.typography.bodySmall,
                color = colors.primary,
            )
        }
        Spacer(modifier = Modifier.height(14.dp))
        val channel = ykt.selectedChannel
        PrimaryActionButton(
            text = when {
                ykt.placing -> "正在创建充值订单…"
                channel == null -> "请选择支付方式"
                selectedCents == null -> "请输入正确的充值金额"
                else -> "去充值 ${formatCentsYuan(selectedCents)}"
            },
            enabled = ykt.canSubmit,
            onClick = onShowConfirm,
            leadingIcon = Icons.Rounded.Payments,
        )
    }
}

@Composable
private fun YktChannelTile(
    channel: YktPayChannel,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val bgColor by animateColorAsState(
        targetValue = if (selected) colors.primaryContainer.copy(alpha = 0.45f) else colors.surface,
        animationSpec = tween(CampusMotion.QUICK_MS, easing = CampusMotion.EaseOut),
        label = "yktChannelBg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) colors.primary else colors.outlineVariant,
        animationSpec = tween(CampusMotion.QUICK_MS, easing = CampusMotion.EaseOut),
        label = "yktChannelBorder",
    )
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().pressScale(interactionSource, enabled = enabled, pressedScale = 0.985f),
        shape = RoundedCornerShape(16.dp),
        color = bgColor,
        border = BorderStroke(1.dp, borderColor),
        interactionSource = interactionSource,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AccentIconBox(
                icon = Icons.Rounded.Payments,
                accent = when {
                    channel.isAlipay -> Accent.BLUE
                    channel.isWechat -> Accent.GREEN
                    else -> Accent.TEAL
                },
                size = 34.dp,
                iconSize = 18.dp,
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = channel.label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurface,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = when {
                        channel.isAlipay -> "支付宝通道 · 打开学校统一支付平台"
                        channel.isWechat -> "微信通道 · 打开学校统一支付平台"
                        else -> "学校官方支付通道"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = "已选择",
                    tint = colors.primary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun YktPaymentWebScreen(
    url: String,
    channelName: String?,
    ykt: YktUiState,
    viewModel: CampusViewModel,
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    var webViewHolder by remember { mutableStateOf<WebView?>(null) }
    var saving by remember { mutableStateOf(false) }
    var pageError by remember { mutableStateOf<String?>(null) }
    val cleanupRef = remember { arrayOfNulls<() -> Unit>(1) }
    val scope = rememberCoroutineScope()
    var alipayLaunchFailed by remember(url) { mutableStateOf(false) }
    val preferAlipay = channelName?.contains("ALI", ignoreCase = true) == true ||
        channelName?.contains("ALIPAY", ignoreCase = true) == true

    fun saveAndThen(after: (Boolean) -> Unit) {
        if (saving) return
        saving = true
        scope.launch {
            val bitmap = capturePaymentScreen(activity, webViewHolder)
            val saved = bitmap?.let { savePaymentScreenshot(context, it) } ?: false
            saving = false
            after(saved)
        }
    }

    // 支付宝通道：直接交给官方支付宝处理（支付宝内会进入支付/小程序），不在应用内加载网页或展示二维码。
    if (preferAlipay && !alipayLaunchFailed) {
        LaunchedEffect(url) {
            if (tryOpenAlipay(context, url)) {
                viewModel.markYktPaymentHandedOff("已打开支付宝，完成支付后返回本应用，将自动刷新一卡通余额")
            } else {
                alipayLaunchFailed = true
            }
        }
        DetailScaffold(
            title = "一卡通充值支付",
            onBack = viewModel::closeDetail,
        ) {
            Column(
                modifier = Modifier.fillMaxSize().padding(horizontal = PagePadding),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                CircularProgressIndicator(modifier = Modifier.size(30.dp), strokeWidth = 3.dp)
                Spacer(modifier = Modifier.height(14.dp))
                Text("正在打开支付宝…", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "将直接跳转支付宝完成一卡通充值，无需扫码；支付完成后返回本应用会自动查询余额。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
        return
    }
    DisposableEffect(Unit) {
        onDispose {
            cleanupRef[0]?.invoke()
            cleanupRef[0] = null
            webViewHolder?.let { view ->
                runCatching {
                    view.stopLoading()
                    view.destroy()
                }
            }
            webViewHolder = null
        }
    }

    DetailScaffold(
        title = "一卡通充值支付",
        onBack = viewModel::closeDetail,
        opaqueBackground = true,
        actions = {
            if ("balance" in ykt.loading) {
                Box(modifier = Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                }
            } else {
                TextButton(onClick = { viewModel.refreshYktAfterPayment() }) {
                    Text("我已完成支付")
                }
            }
        },
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            key(url) {
                AndroidView(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            setBackgroundColor(android.graphics.Color.WHITE)
                            settings.apply {
                                javaScriptEnabled = true
                                domStorageEnabled = true
                                loadsImagesAutomatically = true
                                useWideViewPort = true
                                loadWithOverviewMode = true
                                javaScriptCanOpenWindowsAutomatically = true
                                setSupportMultipleWindows(false)
                                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                userAgentString =
                                    "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/159.0.0.0 Mobile Safari/537.36"
                            }
                            CookieManager.getInstance().setAcceptCookie(true)
                            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                            val watchdogHandler = Handler(Looper.getMainLooper())
                            var yunpayFinished = false
                            var yunpayReloadAttempts = 0
                            var pendingWatchdog: Runnable? = null
                            fun clearWatchdog() {
                                pendingWatchdog?.let { watchdogHandler.removeCallbacks(it) }
                                pendingWatchdog = null
                            }
                            cleanupRef[0] = { clearWatchdog() }
                            fun scheduleYunpayWatchdog(target: WebView) {
                                clearWatchdog()
                                if (!YktProtocol.isYunpayShellUrl(target.url)) return
                                val task = Runnable {
                                    if (!yunpayFinished && YktProtocol.isYunpayShellUrl(target.url)) {
                                        if (yunpayReloadAttempts < 2) {
                                            yunpayReloadAttempts += 1
                                            pageError = "支付页加载较慢，正在自动重新加载（$yunpayReloadAttempts/2）…"
                                            runCatching { target.reload() }
                                        } else {
                                            pageError = "支付页加载超时，请点「外部浏览器」打开官方支付页，或返回后重试"
                                        }
                                    }
                                }
                                pendingWatchdog = task
                                watchdogHandler.postDelayed(task, 4000L)
                            }
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                    val uri = request?.url ?: return false
                                    if (request.isForMainFrame == false) return false
                                    return handlePaymentRedirect(ctx, uri)
                                }

                                @Deprecated("Deprecated in Java")
                                override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean {
                                    val uri = url?.let(Uri::parse) ?: return false
                                    return handlePaymentRedirect(ctx, uri)
                                }

                                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                    super.onPageStarted(view, url, favicon)
                                    yunpayFinished = false
                                    pageError = null
                                    if (view != null) scheduleYunpayWatchdog(view)
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    super.onPageFinished(view, url)
                                    yunpayFinished = true
                                    clearWatchdog()
                                    val host = url?.let { runCatching { Uri.parse(it).host }.getOrNull() }
                                    if (view != null && YktProtocol.isYunpayHost(host)) {
                                        runCatching { view.evaluateJavascript(yunpayLayoutFixScript(), null) }
                                    }
                                }

                                override fun onReceivedError(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                    error: WebResourceError?,
                                ) {
                                    super.onReceivedError(view, request, error)
                                    if (request?.isForMainFrame == true) {
                                        yunpayFinished = true
                                        clearWatchdog()
                                        pageError = "支付页加载失败：${error?.description ?: "网络错误"}，可点底部「外部浏览器」打开"
                                    }
                                }

                                override fun onReceivedSslError(view: WebView?, handler: SslErrorHandler?, error: android.net.http.SslError?) {
                                    handler?.cancel()
                                    yunpayFinished = true
                                    clearWatchdog()
                                    pageError = "支付页证书校验失败，已停止加载；请检查网络后重试或使用外部浏览器"
                                }
                            }
                            webChromeClient = WebChromeClient()
                            webViewHolder = this
                            loadUrl(url)
                        }
                    },
                )
            }
            YktPaymentHelperBar(
                saving = saving,
                pageError = pageError,
                onSave = {
                    saveAndThen { saved ->
                        viewModel.notify(
                            if (saved) {
                                "支付页已保存到相册。请打开微信/支付宝 → 扫一扫 → 相册，选择刚保存的图片"
                            } else {
                                "保存失败，请稍后重试，或点「浏览器」打开后手动截图"
                            },
                        )
                    }
                },
                onSaveAndOpenWechat = {
                    saveAndThen { saved ->
                        val scanOpened = openWechatScanner(context)
                        val opened = scanOpened || openInstalledApp(context, "com.tencent.mm")
                        val message = when {
                            opened && saved && scanOpened ->
                                "支付页已保存到相册，已打开微信扫一扫。请点左下角「相册」选择刚保存的图片"
                            opened && saved ->
                                "支付页已保存到相册，已打开微信。请点「扫一扫」→ 左下角「相册」选择刚保存的图片"
                            opened ->
                                "自动保存失败，已打开微信。请返回后点「仅保存」，或手动截图后用相册扫码"
                            saved ->
                                "支付页已保存到相册，但无法打开微信。请手动打开微信 → 扫一扫 → 相册选择刚保存的图片"
                            else ->
                                "无法打开微信且自动保存失败，请改用支付宝或另一台设备扫码"
                        }
                        viewModel.notify(message)
                        Toast.makeText(context.applicationContext, message, Toast.LENGTH_LONG).show()
                    }
                },
                onOpenAlipay = {
                    if (!openInstalledApp(context, "com.eg.android.AlipayGphone")) {
                        viewModel.notify("未检测到支付宝，可改用微信或云闪付扫码")
                    }
                },
                onOpenBrowser = {
                    if (!openExternalUrl(context, url)) viewModel.notify("无法打开外部浏览器")
                },
            )
        }
    }
}

@Composable
private fun YktPaymentHelperBar(
    saving: Boolean,
    pageError: String?,
    onSave: () -> Unit,
    onSaveAndOpenWechat: () -> Unit,
    onOpenAlipay: () -> Unit,
    onOpenBrowser: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(color = colors.surface, tonalElevation = 3.dp) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 9.dp),
        ) {
            Text(
                text = pageError ?: "出现支付二维码后：点「保存并打开微信扫一扫」，会自动把当前支付页存入相册并直接打开微信扫一扫；在扫一扫界面点左下角「相册」选择刚保存的图片即可。也可直接用另一台设备扫本页。",
                style = MaterialTheme.typography.bodySmall,
                color = if (pageError != null) colors.error else colors.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(7.dp))
            SecondaryActionButton(
                text = if (saving) "正在保存并打开微信扫一扫…" else "保存并打开微信扫一扫",
                onClick = onSaveAndOpenWechat,
                modifier = Modifier.fillMaxWidth(),
                enabled = !saving,
                leadingIcon = Icons.Rounded.SaveAlt,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                SecondaryActionButton(
                    text = if (saving) "保存中…" else "仅保存",
                    onClick = onSave,
                    modifier = Modifier.weight(1.2f),
                    enabled = !saving,
                )
                SecondaryActionButton(
                    text = "支付宝",
                    onClick = onOpenAlipay,
                    modifier = Modifier.weight(1f),
                )
                SecondaryActionButton(
                    text = "浏览器",
                    onClick = onOpenBrowser,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

private fun handlePaymentRedirect(context: Context, uri: Uri): Boolean {
    val scheme = uri.scheme?.lowercase(Locale.ROOT).orEmpty()
    if (scheme == "http" || scheme == "https") {
        if (YktProtocol.isAllowedPaymentHost(uri.host)) return false
        openExternalUrl(context, uri.toString())
        return true
    }
    val opened = runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.isSuccess
    if (!opened) {
        Toast.makeText(context, "未安装可处理该支付链接的应用", Toast.LENGTH_SHORT).show()
    }
    return true
}

private fun openInstalledApp(context: Context, packageName: String): Boolean {
    val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    return runCatching { context.startActivity(intent) }.isSuccess
}

/**
 * WeChat's exported LauncherUI supports a shortcut extra that opens the scan UI directly.
 * Equivalent to: adb shell am start -n com.tencent.mm/com.tencent.mm.ui.LauncherUI
 *   -a android.intent.action.VIEW --ez LauncherUI.From.Scaner.Shortcut true -f 0x14000000
 * (the "Scaner" spelling is WeChat's own key). Fall back to the launcher activity if it is rejected.
 */
private fun openWechatScanner(context: Context): Boolean {
    val intent = Intent(Intent.ACTION_VIEW).apply {
        component = ComponentName("com.tencent.mm", "com.tencent.mm.ui.LauncherUI")
        putExtra("LauncherUI.From.Scaner.Shortcut", true)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    }
    return runCatching { context.startActivity(intent) }.isSuccess
}

private fun tryOpenAlipay(context: Context, paymentUrl: String): Boolean {
    val deepLink = "alipays://platformapi/startapp?appId=20000067&url=" + Uri.encode(paymentUrl)
    return runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(deepLink)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }.isSuccess
}

private fun openExternalUrl(context: Context, url: String): Boolean {
    val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return false
    return runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }.isSuccess
}

private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}

/**
 * Captures the currently visible payment window (including the QR code) for the
 * gallery. PixelCopy is tried first because it reliably includes hardware-rendered
 * WebView content; WebView.draw is the fallback.
 */
private suspend fun capturePaymentScreen(activity: Activity?, webView: WebView?): Bitmap? {
    if (activity != null) {
        val window = activity.window
        val decor = window.decorView
        if (decor.width > 0 && decor.height > 0) {
            val viaPixelCopy = suspendCancellableCoroutine<Bitmap?> { continuation ->
                val bitmap = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
                try {
                    android.view.PixelCopy.request(
                        window,
                        bitmap,
                        { result ->
                            if (continuation.isActive) {
                                continuation.resume(if (result == android.view.PixelCopy.SUCCESS) bitmap else null)
                            }
                        },
                        Handler(Looper.getMainLooper()),
                    )
                } catch (_: Throwable) {
                    if (continuation.isActive) continuation.resume(null)
                }
            }
            if (viaPixelCopy != null) return viaPixelCopy
        }
    }
    val view = webView ?: return null
    if (view.width <= 0 || view.height <= 0) return null
    return withContext(Dispatchers.Main) {
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        view.draw(canvas)
        bitmap
    }
}

private fun savePaymentScreenshot(context: Context, bitmap: Bitmap): Boolean {
    return try {
        val appContext = context.applicationContext
        val name = "slu_ykt_pay_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.CHINA).format(Date())}.png"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, name)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/SLU校园通")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val resolver = appContext.contentResolver
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
            val output = resolver.openOutputStream(uri) ?: return false
            output.use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            true
        } else {
            val dir = File(appContext.getExternalFilesDir(Environment.DIRECTORY_PICTURES), "SLU校园通")
            if (!dir.exists()) dir.mkdirs()
            val file = File(dir, name)
            FileOutputStream(file).use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
            MediaScannerConnection.scanFile(appContext, arrayOf(file.absolutePath), arrayOf("image/png"), null)
            true
        }
    } catch (_: Throwable) {
        false
    }
}

/**
 * The 安徽农金云缴费 Ionic 1 page collapses to zero height inside this WebView
 * (html/body/ion-nav-view computed height 0), leaving the DOM loaded but entirely
 * white. Give the root and view container the actual WebView viewport height so
 * the Angular views and the payment QR become visible. Idempotent and local to
 * yunpay.ahrcu.com pages only.
 */
private fun yunpayLayoutFixScript(): String = """
    (function() {
      try {
        var h = Math.max(window.innerHeight || 0, document.documentElement.clientHeight || 0, 320);
        var st = document.getElementById('slu-ykt-layout-fix');
        if (!st) {
          st = document.createElement('style');
          st.id = 'slu-ykt-layout-fix';
          (document.head || document.documentElement).appendChild(st);
        }
        st.textContent = 'html,body{height:' + h + 'px !important;min-height:' + h + 'px !important;display:block !important}' +
          'ion-nav-view,.view-container{height:' + h + 'px !important;min-height:' + h + 'px !important;width:100% !important;display:block !important;position:fixed !important;top:0 !important;left:0 !important;right:0 !important;bottom:auto !important}' +
          '.pane{height:' + h + 'px !important}';
      } catch (e) {}
    })();
""".trimIndent()
