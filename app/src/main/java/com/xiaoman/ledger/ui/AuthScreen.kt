package com.xiaoman.ledger.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xiaoman.ledger.data.AuthRules
import com.xiaoman.ledger.data.CloudUser
import com.xiaoman.ledger.data.LedgerViewModel
import kotlinx.coroutines.delay

/**
 * 未登录时的整页登录 / 注册 / 找回密码页（启动时若没有登录会话且没有可沿用的离线账本，显示此页）。
 * 视觉沿用青账：白色偏浅灰背景、纯白小号卡片、荧光绿只作主按钮点缀。
 */
@Composable
fun AuthRootScreen(vm: LedgerViewModel) {
    val theme by vm.themePreference.collectAsStateWithLifecycle()
    QingZhangTheme(theme) {
        AuthPage(vm = vm, onBack = null, onSuccess = {})
    }
}

/** 离线账本模式下，从「我的 → 登录 / 注册」打开的弹层版本 */
@Composable
fun AuthDialog(
    vm: LedgerViewModel,
    onDismiss: () -> Unit,
    onSuccess: () -> Unit,
) {
    RegisterSheetBackdrop()
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        AuthPage(vm = vm, onBack = onDismiss, onSuccess = onSuccess)
    }
}

@Composable
private fun AuthPage(
    vm: LedgerViewModel,
    onBack: (() -> Unit)?,
    onSuccess: () -> Unit,
) {
    val c = Qz.colors
    val context = LocalContext.current
    val busy by vm.authBusy.collectAsStateWithLifecycle()
    val codeBusy by vm.codeBusy.collectAsStateWithLifecycle()
    val sessionNotice by vm.authMessage.collectAsStateWithLifecycle()

    var mode by rememberSaveable { mutableStateOf("login") }
    var email by rememberSaveable { mutableStateOf("") }
    var code by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var confirm by rememberSaveable { mutableStateOf("") }
    var showPassword by rememberSaveable { mutableStateOf(false) }
    var showConfirm by rememberSaveable { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<String?>(null) }
    var countdown by remember { mutableIntStateOf(0) }

    LaunchedEffect(countdown) {
        if (countdown > 0) {
            delay(1000L)
            countdown -= 1
        }
    }

    val isLogin = mode == "login"
    val isReset = mode == "reset"
    val needsCode = !isLogin
    val canSubmit = !busy && !codeBusy && email.isNotBlank() &&
        if (isLogin) {
            password.isNotEmpty()
        } else {
            code.isNotBlank() && password.isNotEmpty() && confirm.isNotEmpty()
        }

    fun clearFeedback() {
        error = null
        info = null
    }

    fun switchMode(next: String) {
        if (busy || next == mode) return
        mode = next
        code = ""
        password = ""
        confirm = ""
        showPassword = false
        showConfirm = false
        countdown = 0
        clearFeedback()
        vm.clearAuthMessage()
    }

    fun sendCode() {
        clearFeedback()
        vm.clearAuthMessage()
        val clean = AuthRules.normalizeEmail(email)
        val onError: (String) -> Unit = { msg -> error = msg }
        val onSent: () -> Unit = {
            info = "验证码已发送至 $clean，10 分钟内有效，请留意收件箱和垃圾邮件"
            countdown = 60
        }
        if (isReset) {
            vm.sendResetCode(email, onError = onError, onSuccess = onSent)
        } else {
            vm.sendRegisterCode(email, onError = onError, onSuccess = { onSent() })
        }
    }

    fun submit() {
        if (!canSubmit) return
        clearFeedback()
        vm.clearAuthMessage()
        val onError: (String) -> Unit = { msg -> error = msg }
        val onDone = {
            toast(
                context,
                when (mode) {
                    "register" -> "注册成功，已自动登录"
                    "reset" -> "密码已重置，已自动登录"
                    else -> "登录成功"
                },
            )
            onSuccess()
        }
        when (mode) {
            "register" -> vm.register(email, code, password, confirm, onError = onError, onSuccess = onDone)
            "reset" -> vm.resetPassword(email, code, password, confirm, onError = onError, onSuccess = onDone)
            else -> vm.login(email, password, onError = onError, onSuccess = onDone)
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Qz.pageBg)
            .qzAmbient(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Column(Modifier.widthIn(max = 380.dp).fillMaxWidth()) {
                if (onBack != null) {
                    Box(
                        Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(if (c.dark) c.insetDeep else c.surface2)
                            .hapticClick(onClick = onBack),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "返回",
                            tint = c.ink,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                }

                // 品牌区
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(50.dp)
                            .clip(RoundedCornerShape(17.dp))
                            .background(c.heroStart),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("青", color = QzFixed.Lime, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("青账", color = c.ink, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                        Text("记录每一笔，心里有数。", color = c.ink3, fontSize = 12.sp)
                    }
                }
                Spacer(Modifier.height(18.dp))

                // 登录 / 注册 / 找回密码卡片：纯白、小圆角、紧凑
                Column(
                    Modifier
                        .fillMaxWidth()
                        .then(
                            if (c.dark) Modifier
                            else Modifier.shadow(
                                elevation = 14.dp,
                                shape = RoundedCornerShape(20.dp),
                                clip = false,
                                ambientColor = Color(0x0D20211F),
                                spotColor = Color(0x1420211F),
                            ),
                        )
                        .clip(RoundedCornerShape(20.dp))
                        .background(if (c.dark) c.surface else c.solid)
                        .then(
                            if (c.dark) Modifier
                            else Modifier.border(1.dp, Color(0xCCFFFFFF), RoundedCornerShape(20.dp)),
                        )
                        .padding(horizontal = 18.dp, vertical = 18.dp),
                ) {
                    if (isReset) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .hapticClick { switchMode("login") },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = "返回登录",
                                    tint = c.ink2,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            Spacer(Modifier.width(4.dp))
                            Text(
                                "找回密码",
                                color = c.ink,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "验证注册邮箱后，设置一个新密码",
                            color = c.ink3,
                            fontSize = 12.sp,
                        )
                    } else {
                        Text(
                            if (isLogin) "欢迎回来" else "创建云端账号",
                            color = c.ink,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            if (isLogin) "用邮箱登录青账，账目自动同步到云端"
                            else "邮箱验证后即可注册，密码不会保存在本机",
                            color = c.ink3,
                            fontSize = 12.sp,
                        )
                    }

                    // 登录已过期等一次性提示
                    if (!sessionNotice.isNullOrBlank()) {
                        Spacer(Modifier.height(10.dp))
                        NoticeBanner(
                            text = sessionNotice.orEmpty(),
                            tint = c.limeDeep,
                            background = c.limeSoft,
                            iconTint = c.limeDeep,
                            icon = Icons.Rounded.Info,
                        )
                    }

                    if (!isReset) {
                        Spacer(Modifier.height(12.dp))
                        Segmented(
                            options = listOf("login" to "登录", "register" to "注册"),
                            selected = mode,
                            onSelect = { next -> switchMode(next) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Spacer(Modifier.height(13.dp))

                    AuthInputLabel("邮箱")
                    Spacer(Modifier.height(5.dp))
                    AuthField(
                        value = email,
                        onValueChange = {
                            email = it.trim().take(254)
                            clearFeedback()
                        },
                        placeholder = "name@example.com",
                        keyboardType = KeyboardType.Email,
                    )

                    if (needsCode) {
                        Spacer(Modifier.height(10.dp))
                        AuthInputLabel("邮箱验证码")
                        Spacer(Modifier.height(5.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(1f)) {
                                AuthField(
                                    value = code,
                                    onValueChange = {
                                        code = it.filter { ch -> ch.isDigit() }.take(AuthRules.CODE_LENGTH)
                                        clearFeedback()
                                    },
                                    placeholder = "6 位数字",
                                    keyboardType = KeyboardType.Number,
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            val canSend = !codeBusy && !busy && countdown == 0
                            val sendLabel = when {
                                codeBusy -> "发送中…"
                                countdown > 0 -> "${countdown}s 后重发"
                                else -> "获取验证码"
                            }
                            Box(
                                Modifier
                                    .height(46.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (canSend) c.limeSoft else if (c.dark) c.insetDeep else c.surface2)
                                    .hapticClick { if (canSend) sendCode() }
                                    .padding(horizontal = 11.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    sendLabel,
                                    color = if (canSend) c.limeDeep else c.ink3,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AuthInputLabel(if (isReset) "新密码" else "密码")
                        if (!isLogin) {
                            Spacer(Modifier.width(6.dp))
                            Text(
                                AuthRules.PASSWORD_HINT,
                                color = c.ink3,
                                fontSize = 10.5.sp,
                                lineHeight = 14.sp,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    Spacer(Modifier.height(5.dp))
                    AuthField(
                        value = password,
                        onValueChange = {
                            password = it.replace(" ", "").take(AuthRules.MAX_PASSWORD)
                            clearFeedback()
                        },
                        placeholder = if (isLogin) "请输入密码" else "设置登录密码",
                        keyboardType = KeyboardType.Password,
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        trailing = {
                            AuthEyeButton(visible = showPassword, onClick = { showPassword = !showPassword })
                        },
                    )

                    if (!isLogin) {
                        Spacer(Modifier.height(10.dp))
                        AuthInputLabel("确认${if (isReset) "新" else ""}密码")
                        Spacer(Modifier.height(5.dp))
                        AuthField(
                            value = confirm,
                            onValueChange = {
                                confirm = it.replace(" ", "").take(AuthRules.MAX_PASSWORD)
                                clearFeedback()
                            },
                            placeholder = "请再次输入密码",
                            keyboardType = KeyboardType.Password,
                            visualTransformation = if (showConfirm) VisualTransformation.None else PasswordVisualTransformation(),
                            trailing = {
                                AuthEyeButton(visible = showConfirm, onClick = { showConfirm = !showConfirm })
                            },
                        )
                    }

                    if (isLogin) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .hapticClick { switchMode("reset") }
                                    .padding(horizontal = 4.dp, vertical = 7.dp),
                            ) {
                                Text(
                                    "忘记密码？",
                                    color = c.limeDeep,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }

                    AnimatedVisibility(
                        visible = info != null,
                        enter = fadeIn(tween(160)),
                        exit = fadeOut(tween(120)),
                    ) {
                        Column {
                            Spacer(Modifier.height(8.dp))
                            NoticeBanner(
                                text = info.orEmpty(),
                                tint = c.limeDeep,
                                background = c.limeSoft,
                                iconTint = c.limeDeep,
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = error != null,
                        enter = fadeIn(tween(160)),
                        exit = fadeOut(tween(120)),
                    ) {
                        Column {
                            Spacer(Modifier.height(8.dp))
                            NoticeBanner(
                                text = error.orEmpty(),
                                tint = c.danger,
                                background = c.danger.copy(alpha = 0.10f),
                                iconTint = c.danger,
                            )
                        }
                    }

                    Spacer(Modifier.height(15.dp))
                    LimePillButton(
                        text = when {
                            busy -> "请稍候…"
                            mode == "login" -> "登录"
                            mode == "register" -> "注册并登录"
                            else -> "重置密码并登录"
                        },
                        onClick = ::submit,
                        enabled = canSubmit,
                        modifier = Modifier.fillMaxWidth(),
                        height = 48.dp,
                        fontSize = 15,
                    )
                    Spacer(Modifier.height(11.dp))
                    Row(verticalAlignment = Alignment.Top) {
                        Icon(
                            Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = c.ink3,
                            modifier = Modifier
                                .padding(top = 1.dp)
                                .size(13.dp),
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            "使用 HTTPS 连接腾讯云开发 CloudBase；本机只保存登录令牌，不保存密码明文",
                            color = c.ink3,
                            fontSize = 10.5.sp,
                            lineHeight = 15.sp,
                        )
                    }
                }

                if (onBack == null) {
                    Spacer(Modifier.height(10.dp))
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(50))
                            .then(
                                if (c.dark) Modifier
                                else Modifier.background(Color(0x99FFFFFF)),
                            )
                            .hapticClick { if (!busy && !codeBusy) vm.continueOffline() }
                            .padding(vertical = 11.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "先逛逛，离线使用",
                            color = c.ink,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "不登录也能在本机记账；之后登录云端账号可把离线账本同步合并",
                        color = c.ink3,
                        fontSize = 10.5.sp,
                        lineHeight = 15.sp,
                    )
                    Spacer(Modifier.height(6.dp))
                }
            }
        }
    }
}

@Composable
private fun NoticeBanner(
    text: String,
    tint: Color,
    background: Color,
    iconTint: Color,
    icon: ImageVector = Icons.Rounded.ErrorOutline,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(11.dp))
            .background(background)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier
                .padding(top = 1.dp)
                .size(14.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(text, color = tint, fontSize = 11.5.sp, lineHeight = 16.sp)
    }
}

@Composable
private fun AuthInputLabel(text: String) {
    Text(
        text,
        color = Qz.colors.ink2,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
    )
}

@Composable
private fun AuthField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    keyboardType: KeyboardType = KeyboardType.Text,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    trailing: (@Composable () -> Unit)? = null,
) {
    val c = Qz.colors
    var focused by remember { mutableStateOf(false) }
    val borderColor by animateColorAsState(
        targetValue = if (focused) c.limeStrong else c.line,
        animationSpec = tween(160),
        label = "auth-field-border",
    )
    QzTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused }
            .border(1.dp, borderColor, RoundedCornerShape(14.dp)),
        placeholder = placeholder,
        keyboardType = keyboardType,
        visualTransformation = visualTransformation,
        textStyle = TextStyle(color = c.ink, fontSize = 14.5.sp, fontWeight = FontWeight.Medium),
        trailingIcon = trailing,
        minHeight = 46.dp,
        containerColor = c.inset,
        containerShape = RoundedCornerShape(14.dp),
    )
}

@Composable
private fun AuthEyeButton(visible: Boolean, onClick: () -> Unit) {
    val c = Qz.colors
    Box(
        Modifier
            .size(34.dp)
            .clip(CircleShape)
            .hapticClick(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
            contentDescription = if (visible) "隐藏密码" else "显示密码",
            tint = c.ink3,
            modifier = Modifier.size(17.dp),
        )
    }
}
