package com.slu.campus.ui.screens

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apartment
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.slu.campus.online.DormDefaults
import com.slu.campus.ui.CampusUiState
import com.slu.campus.ui.CampusViewModel
import com.slu.campus.ui.components.CampusCard
import com.slu.campus.ui.components.DetailScaffold
import com.slu.campus.ui.components.HeroCardContainer
import com.slu.campus.ui.components.InfoNote
import com.slu.campus.ui.components.LoadingRow
import com.slu.campus.ui.components.PagePadding
import com.slu.campus.ui.components.PrimaryActionButton
import com.slu.campus.ui.theme.heroTealBlueGradient

@Composable
fun DormLoginScreen(
    state: CampusUiState,
    viewModel: CampusViewModel,
) {
    val dorm = state.dorm
    val colors = MaterialTheme.colorScheme
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current

    val initialAccount = dorm.lastAccount
        .ifBlank { dorm.session?.account.orEmpty() }
        .ifBlank { state.xqe.session?.account.orEmpty() }
        .ifBlank { state.ykt.session?.workNo.orEmpty() }
        .ifBlank { state.secondClassroom.session?.account.orEmpty() }
    var account by rememberSaveable { mutableStateOf(initialAccount) }
    var password by remember { mutableStateOf("") }
    var verifyCode by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }

    val loading = dorm.authLoading
    val captcha = dorm.captcha
    val captchaBitmap = remember(captcha?.base64Image) {
        val raw = captcha?.base64Image?.trim().orEmpty()
            .removePrefix("data:image/png;base64,")
            .removePrefix("data:image/jpeg;base64,")
        if (raw.isBlank()) {
            null
        } else {
            runCatching {
                val bytes = Base64.decode(raw, Base64.DEFAULT)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            }.getOrNull()
        }
    }

    val canSubmit = !loading &&
        account.isNotBlank() &&
        password.isNotBlank() &&
        (captcha == null || verifyCode.isNotBlank())

    fun submit() {
        if (canSubmit) {
            keyboard?.hide()
            focusManager.clearFocus()
            viewModel.submitDormLogin(account, password, verifyCode)
        }
    }

    DetailScaffold(title = "绑定智慧校园", onBack = viewModel::closeDetail) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = PagePadding)
                .padding(top = 8.dp, bottom = 28.dp),
        ) {
            HeroCardContainer(gradient = heroTealBlueGradient()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        modifier = Modifier.size(44.dp),
                        shape = RoundedCornerShape(14.dp),
                        color = Color.White.copy(alpha = 0.2f),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Apartment,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "智慧校园(宿舍外出报备、换识别人脸)",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = Color.White,
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "${DormDefaults.SCHOOL_NAME} · 高校安全管理平台（sskq.ahzhuke.cn）",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.88f),
                        )
                    }
                }
            }

            if (dorm.sessionExpired) {
                Spacer(modifier = Modifier.height(12.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = colors.errorContainer.copy(alpha = 0.92f),
                    border = BorderStroke(1.dp, colors.error.copy(alpha = 0.35f)),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = colors.onErrorContainer,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "智慧校园登录状态已失效，请重新验证账号与密码。",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onErrorContainer,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            CampusCard(contentPadding = PaddingValues(18.dp)) {
                Text(
                    text = "学生账号登录",
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.onSurface,
                )
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = account,
                    onValueChange = {
                        account = it.trim()
                        viewModel.clearDormAuthError()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("学号 / 用户名") },
                    leadingIcon = { Icon(Icons.Rounded.Person, contentDescription = null) },
                    singleLine = true,
                    enabled = !loading,
                    shape = RoundedCornerShape(14.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Next),
                    keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = {
                        password = it
                        viewModel.clearDormAuthError()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("智慧校园密码") },
                    leadingIcon = { Icon(Icons.Rounded.Lock, contentDescription = null) },
                    trailingIcon = {
                        IconButton(onClick = { passwordVisible = !passwordVisible }) {
                            Icon(
                                imageVector = if (passwordVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = if (passwordVisible) "隐藏密码" else "显示密码",
                            )
                        }
                    },
                    visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    singleLine = true,
                    enabled = !loading,
                    shape = RoundedCornerShape(14.dp),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = if (captcha != null) ImeAction.Next else ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(
                        onNext = { focusManager.moveFocus(FocusDirection.Down) },
                        onDone = { submit() },
                    ),
                )

                if (captcha != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedTextField(
                            value = verifyCode,
                            onValueChange = {
                                verifyCode = it.trim()
                                viewModel.clearDormAuthError()
                            },
                            modifier = Modifier.weight(1f),
                            label = { Text("图形验证码") },
                            leadingIcon = { Icon(Icons.Rounded.VerifiedUser, contentDescription = null) },
                            singleLine = true,
                            enabled = !loading,
                            shape = RoundedCornerShape(14.dp),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { submit() }),
                        )
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color.White,
                            border = BorderStroke(1.dp, colors.outlineVariant),
                            modifier = Modifier
                                .width(114.dp)
                                .height(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(enabled = !dorm.captchaLoading && !loading) {
                                    verifyCode = ""
                                    viewModel.refreshDormCaptcha(account)
                                },
                        ) {
                            Box(
                                modifier = Modifier.fillMaxSize().background(Color.White),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (captchaBitmap != null) {
                                    Image(
                                        bitmap = captchaBitmap,
                                        contentDescription = "图形验证码，点击刷新",
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.fillMaxSize().padding(2.dp),
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = "刷新验证码",
                                        tint = colors.primary,
                                    )
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (dorm.captchaLoading) "正在刷新验证码…" else "点击右侧图片可刷新验证码",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                    )
                }

                if (!dorm.authError.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = dorm.authError,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.error,
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))
                if (loading) {
                    LoadingRow("正在登录智慧校园…")
                } else {
                    PrimaryActionButton(
                        text = "登录并绑定",
                        enabled = canSubmit,
                        onClick = ::submit,
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            InfoNote(
                "账号与密码使用 Android Keystore 加密保存在本机，仅用于登录学校宿舍考勤与外出报备平台（sskq.ahzhuke.cn）；后续补齐换识别人脸（rlcj.ahzhuke.cn）接口后将直接共用同一绑定账号，无需重复绑定。",
            )
        }
    }
}
