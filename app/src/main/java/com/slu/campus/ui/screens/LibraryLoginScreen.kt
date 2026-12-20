package com.slu.campus.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.slu.campus.ui.CampusUiState
import com.slu.campus.ui.CampusViewModel
import com.slu.campus.ui.LibraryUiState
import com.slu.campus.ui.components.CampusCard
import com.slu.campus.ui.components.DetailScaffold
import com.slu.campus.ui.components.HeroCardContainer
import com.slu.campus.ui.components.InfoNote
import com.slu.campus.ui.components.LoadingRow
import com.slu.campus.ui.components.PagePadding
import com.slu.campus.ui.components.PrimaryActionButton
import com.slu.campus.ui.theme.heroBlueGradient

/**
 * Native login for WebVPN + OPAC. If the WebVPN login API answers with code 2040 (first login),
 * the screen automatically switches to the forced WebVPN password-change form with old password,
 * new password and confirmation, then re-logs in with the new password. No WebView is involved.
 */
@Composable
fun LibraryLoginScreen(
    state: CampusUiState,
    viewModel: CampusViewModel,
) {
    val library = state.library
    DetailScaffold(title = "登录图书馆", onBack = viewModel::closeDetail) {
        if (library.firstLoginPasswordChangeRequired) {
            FirstLoginPasswordChangeContent(
                library = library,
                viewModel = viewModel,
            )
        } else {
            NormalLibraryLoginContent(
                library = library,
                viewModel = viewModel,
            )
        }
    }
}

@Composable
private fun NormalLibraryLoginContent(
    library: LibraryUiState,
    viewModel: CampusViewModel,
) {
    val colors = MaterialTheme.colorScheme
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var account by rememberSaveable { mutableStateOf(library.account) }
    var webVpnPassword by remember { mutableStateOf("") }
    var opacPassword by remember { mutableStateOf("") }
    var webVpnVisible by remember { mutableStateOf(false) }
    var opacVisible by remember { mutableStateOf(false) }
    val loggingIn = library.loggingIn

    fun submit() {
        if (!loggingIn && account.isNotBlank() && webVpnPassword.isNotBlank()) {
            keyboard?.hide()
            focusManager.clearFocus()
            viewModel.submitLibraryLogin(account, webVpnPassword, opacPassword)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = PagePadding)
            .padding(top = 8.dp, bottom = 28.dp),
    ) {
        LibraryLoginHero(
            subtitle = if (library.loggingIn) "正在登录 WebVPN 与图书馆…" else "一次登录，同步借阅、续借与馆藏检索",
        )
        Spacer(modifier = Modifier.height(14.dp))
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = colors.errorContainer.copy(alpha = 0.94f),
            border = BorderStroke(1.dp, colors.error.copy(alpha = 0.38f)),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Icon(
                    imageVector = Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = colors.onErrorContainer,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(modifier = Modifier.width(9.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "首次登录：应用会自动引导你修改 WebVPN 默认密码",
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.onErrorContainer,
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = "学校要求首次登录先修改初始密码。若本账号从未登录过，提交后会自动切换到「原密码 / 新密码 / 确认密码」页面，改完即自动登录，无需去浏览器。学生初始 WebVPN 密码通常为 AHslxy@学号后五位；教职工为 Slxy@工号后四位（以学校最新通知为准）。",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onErrorContainer.copy(alpha = 0.92f),
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(14.dp))
        CampusCard(contentPadding = PaddingValues(18.dp)) {
            Text(
                text = "学校账号登录",
                style = MaterialTheme.typography.titleSmall,
                color = colors.onSurface,
            )
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedTextField(
                value = account,
                onValueChange = {
                    account = it.trim()
                    viewModel.clearLibraryLoginError()
                },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("学号 / 账号") },
                leadingIcon = { Icon(Icons.Rounded.Person, contentDescription = null) },
                singleLine = true,
                enabled = !loggingIn,
                shape = RoundedCornerShape(14.dp),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Next),
                keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
                colors = libraryFieldColors(),
            )
            Spacer(modifier = Modifier.height(12.dp))
            LibraryPasswordField(
                value = webVpnPassword,
                onValueChange = {
                    webVpnPassword = it
                    viewModel.clearLibraryLoginError()
                },
                label = "WebVPN 密码",
                visible = webVpnVisible,
                onToggleVisibility = { webVpnVisible = !webVpnVisible },
                enabled = !loggingIn,
                imeAction = ImeAction.Next,
                onImeAction = { focusManager.moveFocus(FocusDirection.Down) },
            )
            Spacer(modifier = Modifier.height(12.dp))
            LibraryPasswordField(
                value = opacPassword,
                onValueChange = {
                    opacPassword = it
                    viewModel.clearLibraryLoginError()
                },
                label = "图书馆密码（选填）",
                placeholder = "留空则默认与学号相同",
                visible = opacVisible,
                onToggleVisibility = { opacVisible = !opacVisible },
                enabled = !loggingIn,
                imeAction = ImeAction.Done,
                onImeAction = { submit() },
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "「我的图书馆」按读者号登录；账号填学号，图书馆密码默认为学号。",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
            library.loginError?.takeIf { it.isNotBlank() }?.let { error ->
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.error,
                )
            }
            if (loggingIn) {
                Spacer(modifier = Modifier.height(10.dp))
                LoadingRow("正在登录 WebVPN 与图书馆，请稍候…")
            }
            Spacer(modifier = Modifier.height(16.dp))
            PrimaryActionButton(
                text = if (loggingIn) "正在登录…" else "登录并同步借阅",
                onClick = { submit() },
                enabled = !loggingIn && account.isNotBlank() && webVpnPassword.isNotBlank(),
                leadingIcon = Icons.Rounded.Lock,
            )
        }
        Spacer(modifier = Modifier.height(14.dp))
        InfoNote("账号与密码使用系统 Keystore 加密保存在本机，仅用于自动登录学校 WebVPN 与图书馆。登录过程直接请求学校官方 WebVPN 和「我的图书馆」页面，不经过第三方服务器。")
    }
}

@Composable
private fun FirstLoginPasswordChangeContent(
    library: LibraryUiState,
    viewModel: CampusViewModel,
) {
    val colors = MaterialTheme.colorScheme
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var oldPassword by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var oldVisible by remember { mutableStateOf(false) }
    var newVisible by remember { mutableStateOf(false) }
    var confirmVisible by remember { mutableStateOf(false) }
    val loggingIn = library.loggingIn
    val minLength = library.firstLoginPasswordLength.coerceAtLeast(6)

    fun submit() {
        if (!loggingIn && oldPassword.isNotBlank() && newPassword.isNotBlank() && confirmPassword.isNotBlank()) {
            keyboard?.hide()
            focusManager.clearFocus()
            viewModel.submitLibraryPasswordChange(oldPassword, newPassword, confirmPassword)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = PagePadding)
            .padding(top = 8.dp, bottom = 28.dp),
    ) {
        LibraryLoginHero(
            subtitle = "首次登录，先修改 WebVPN 默认密码",
        )
        Spacer(modifier = Modifier.height(14.dp))
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = colors.errorContainer.copy(alpha = 0.94f),
            border = BorderStroke(1.dp, colors.error.copy(alpha = 0.38f)),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Icon(
                    imageVector = Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = colors.onErrorContainer,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(modifier = Modifier.width(9.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "学校检测到这是首次登录，必须先修改 WebVPN 默认密码",
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.onErrorContainer,
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = "请依次输入原密码、新密码和确认密码。修改成功后应用会自动用新密码重新登录并同步图书馆。学生初始 WebVPN 密码通常为 AHslxy@学号后五位；教职工为 Slxy@工号后四位（以学校最新通知为准）。",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onErrorContainer.copy(alpha = 0.92f),
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(14.dp))
        CampusCard(contentPadding = PaddingValues(18.dp)) {
            Text(
                text = "修改 WebVPN 默认密码",
                style = MaterialTheme.typography.titleSmall,
                color = colors.onSurface,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "账号：${library.account.ifBlank { "—" }}",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(12.dp))
            LibraryPasswordField(
                value = oldPassword,
                onValueChange = {
                    oldPassword = it
                    viewModel.clearLibraryLoginError()
                },
                label = "原密码",
                placeholder = "请输入当前/初始 WebVPN 密码",
                visible = oldVisible,
                onToggleVisibility = { oldVisible = !oldVisible },
                enabled = !loggingIn,
                imeAction = ImeAction.Next,
                onImeAction = { focusManager.moveFocus(FocusDirection.Down) },
            )
            Spacer(modifier = Modifier.height(12.dp))
            LibraryPasswordField(
                value = newPassword,
                onValueChange = {
                    newPassword = it
                    viewModel.clearLibraryLoginError()
                },
                label = "新密码",
                placeholder = "请设置新密码",
                visible = newVisible,
                onToggleVisibility = { newVisible = !newVisible },
                enabled = !loggingIn,
                imeAction = ImeAction.Next,
                onImeAction = { focusManager.moveFocus(FocusDirection.Down) },
            )
            Spacer(modifier = Modifier.height(12.dp))
            LibraryPasswordField(
                value = confirmPassword,
                onValueChange = {
                    confirmPassword = it
                    viewModel.clearLibraryLoginError()
                },
                label = "确认密码",
                placeholder = "请再次输入新密码",
                visible = confirmVisible,
                onToggleVisibility = { confirmVisible = !confirmVisible },
                enabled = !loggingIn,
                imeAction = ImeAction.Done,
                onImeAction = { submit() },
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "新密码要求：长度至少 $minLength 位，建议包含数字、大小写字母与符号中的至少两种或三种，不能与原密码相同，不能包含中文。以学校服务器校验结果为准。",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
            library.loginError?.takeIf { it.isNotBlank() }?.let { error ->
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.error,
                )
            }
            if (loggingIn) {
                Spacer(modifier = Modifier.height(10.dp))
                LoadingRow("正在修改密码并重新登录学校 WebVPN…")
            }
            Spacer(modifier = Modifier.height(16.dp))
            PrimaryActionButton(
                text = if (loggingIn) "正在修改并登录…" else "修改密码并重新登录",
                onClick = { submit() },
                enabled = !loggingIn && oldPassword.isNotBlank() && newPassword.isNotBlank() && confirmPassword.isNotBlank(),
                leadingIcon = Icons.Rounded.Lock,
            )
            Spacer(modifier = Modifier.height(8.dp))
            TextButton(
                onClick = viewModel::cancelFirstLoginPasswordChange,
                enabled = !loggingIn,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            ) {
                Text("取消，返回账号登录")
            }
        }
        Spacer(modifier = Modifier.height(14.dp))
        InfoNote("原密码、新密码只用于本次修改请求；成功后应用仅加密保存修改后的 WebVPN 密码，用于自动登录。新密码请自行妥善保管。")
    }
}

@Composable
private fun LibraryLoginHero(subtitle: String) {
    HeroCardContainer(
        gradient = heroBlueGradient(),
        cornerRadius = 24.dp,
        contentPadding = PaddingValues(18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(
                modifier = Modifier.size(46.dp),
                shape = RoundedCornerShape(15.dp),
                color = Color.White.copy(alpha = 0.18f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.24f)),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.MenuBook,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(25.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(
                    text = "图书馆借阅",
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.86f),
                )
            }
        }
    }
}

@Composable
private fun LibraryPasswordField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    visible: Boolean,
    onToggleVisibility: () -> Unit,
    enabled: Boolean,
    imeAction: ImeAction,
    onImeAction: () -> Unit,
    placeholder: String? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it) } },
        leadingIcon = { Icon(Icons.Rounded.Lock, contentDescription = null) },
        trailingIcon = {
            IconButton(onClick = onToggleVisibility) {
                Icon(
                    imageVector = if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                    contentDescription = if (visible) "隐藏$label" else "显示$label",
                )
            }
        },
        singleLine = true,
        enabled = enabled,
        shape = RoundedCornerShape(14.dp),
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = imeAction),
        keyboardActions = KeyboardActions(
            onNext = { onImeAction() },
            onDone = { onImeAction() },
        ),
        colors = libraryFieldColors(),
    )
}

@Composable
private fun libraryFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = MaterialTheme.colorScheme.primary,
    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
    focusedContainerColor = MaterialTheme.colorScheme.surface,
    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
)
