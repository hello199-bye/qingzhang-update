package com.xiaoman.ledger.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xiaoman.ledger.data.AuthRules
import com.xiaoman.ledger.data.LedgerData
import com.xiaoman.ledger.data.LedgerSyncCodec
import com.xiaoman.ledger.data.LedgerViewModel
import com.xiaoman.ledger.data.SyncIssue
import com.xiaoman.ledger.data.SyncTime
import com.xiaoman.ledger.domain.SyncIssueDigest
import com.xiaoman.ledger.domain.SyncRecordView
import kotlinx.coroutines.delay

// ---------------- 修改密码 ----------------

@Composable
fun ChangePasswordDialog(
    vm: LedgerViewModel,
    email: String,
    onDismiss: () -> Unit,
    onSuccess: () -> Unit,
) {
    RegisterSheetBackdrop()
    val c = Qz.colors
    val busy by vm.accountBusy.collectAsStateWithLifecycle()
    var oldPwd by remember { mutableStateOf("") }
    var newPwd by remember { mutableStateOf("") }
    var confirmPwd by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var sent by remember { mutableStateOf(false) }
    var countdown by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf("") }
    LaunchedEffect(countdown) {
        if (countdown > 0) {
            delay(1000)
            countdown -= 1
        }
    }

    Dialog(
        onDismissRequest = { if (!busy) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(
            Modifier.fillMaxSize().imePadding().padding(horizontal = 20.dp, vertical = 24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier
                    .widthIn(max = 420.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .clip(RoundedCornerShape(22.dp))
                    .background(Qz.sheetBg)
                    .then(
                        if (c.dark) Modifier
                        else Modifier.border(1.dp, Color(0x99FFFFFF), RoundedCornerShape(22.dp)),
                    )
                    .padding(20.dp),
            ) {
                Text("修改密码", color = c.ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text("当前账号：$email", color = c.ink3, fontSize = 12.sp)
                Spacer(Modifier.height(14.dp))

                AccountFormLabel("原密码")
                Spacer(Modifier.height(5.dp))
                AccountFormField(
                    value = oldPwd,
                    onValueChange = { oldPwd = it.replace(" ", "").take(AuthRules.MAX_PASSWORD); error = "" },
                    placeholder = "请输入现在的密码",
                    password = true,
                )
                Spacer(Modifier.height(10.dp))
                AccountFormLabel("新密码")
                Spacer(Modifier.height(3.dp))
                Text(AuthRules.PASSWORD_HINT, color = c.ink3, fontSize = 10.5.sp, lineHeight = 14.sp)
                Spacer(Modifier.height(5.dp))
                AccountFormField(
                    value = newPwd,
                    onValueChange = { newPwd = it.replace(" ", "").take(AuthRules.MAX_PASSWORD); error = "" },
                    placeholder = "设置新密码",
                    password = true,
                )
                Spacer(Modifier.height(10.dp))
                AccountFormLabel("确认新密码")
                Spacer(Modifier.height(5.dp))
                AccountFormField(
                    value = confirmPwd,
                    onValueChange = { confirmPwd = it.replace(" ", "").take(AuthRules.MAX_PASSWORD); error = "" },
                    placeholder = "再输入一次新密码",
                    password = true,
                )
                Spacer(Modifier.height(10.dp))
                AccountFormLabel("邮箱验证码")
                Spacer(Modifier.height(5.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        AccountFormField(
                            value = code,
                            onValueChange = { code = it.filter { ch -> ch.isDigit() }.take(AuthRules.CODE_LENGTH); error = "" },
                            placeholder = "6 位数字",
                            keyboardType = KeyboardType.Number,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    AccountCodeButton(
                        busy = busy,
                        countdown = countdown,
                        onClick = {
                            if (busy || countdown > 0) return@AccountCodeButton
                            error = ""
                            vm.sendAccountCode(
                                onError = { error = it },
                                onSuccess = {
                                    sent = true
                                    countdown = 60
                                },
                            )
                        },
                    )
                }
                if (sent) {
                    Spacer(Modifier.height(6.dp))
                    Text("验证码已发送到 $email，5 分钟内有效", color = c.ink3, fontSize = 11.sp, lineHeight = 15.sp)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "改密码前需要先收一次邮箱验证码。改成功后旧密码立即失效，其他设备上的登录需要重新登录；这台手机保持登录。",
                    color = c.ink3,
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                )
                if (error.isNotBlank()) {
                    Spacer(Modifier.height(10.dp))
                    AccountErrorBanner(error)
                }
                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    AccountDialogButton(
                        text = "取消",
                        onClick = { if (!busy) onDismiss() },
                        modifier = Modifier.weight(1f),
                        primary = false,
                    )
                    AccountDialogButton(
                        text = if (busy) "提交中…" else "确认修改",
                        onClick = {
                            if (busy) return@AccountDialogButton
                            error = ""
                            vm.changePassword(
                                oldPassword = oldPwd,
                                newPassword = newPwd,
                                confirm = confirmPwd,
                                verifyCode = code,
                                onError = { error = it },
                                onSuccess = onSuccess,
                            )
                        },
                        modifier = Modifier.weight(1f),
                        primary = true,
                    )
                }
            }
        }
    }
}

// ---------------- 注销账号（二次确认 + 本地数据保留/清除选择） ----------------

@Composable
fun DeleteAccountDialog(
    vm: LedgerViewModel,
    email: String,
    onDismiss: () -> Unit,
    onDeleted: (String) -> Unit,
) {
    RegisterSheetBackdrop()
    val c = Qz.colors
    val busy by vm.accountBusy.collectAsStateWithLifecycle()
    var step by remember { mutableIntStateOf(1) }
    var keepLocal by remember { mutableStateOf(true) }
    var code by remember { mutableStateOf("") }
    var sent by remember { mutableStateOf(false) }
    var countdown by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf("") }
    LaunchedEffect(countdown) {
        if (countdown > 0) {
            delay(1000)
            countdown -= 1
        }
    }

    val danger = Color(0xFFD9463E)
    Dialog(
        onDismissRequest = { if (!busy) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(
            Modifier.fillMaxSize().imePadding().padding(horizontal = 20.dp, vertical = 24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier
                    .widthIn(max = 420.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .clip(RoundedCornerShape(22.dp))
                    .background(Qz.sheetBg)
                    .then(
                        if (c.dark) Modifier
                        else Modifier.border(1.dp, Color(0x99FFFFFF), RoundedCornerShape(22.dp)),
                    )
                    .padding(20.dp),
            ) {
                Text(
                    if (step == 1) "注销账号" else "确认注销账号",
                    color = c.ink,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(4.dp))
                Text("账号：$email", color = c.ink3, fontSize = 12.sp)

                if (step == 1) {
                    Spacer(Modifier.height(14.dp))
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(c.danger.copy(alpha = 0.08f))
                            .padding(horizontal = 12.dp, vertical = 11.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        DeletePoint("云端数据全部删除", "这个账号在云端的账目（流水、账户、分类、预算、订阅等）会被永久删除，无法恢复。")
                        DeletePoint("账号无法再登录", "注销成功后这个邮箱不能再登录青账；想继续用云端同步需要重新注册。")
                        DeletePoint("本机账目由你决定", "下一步可以选择「保留本地账目」或「清除本地数据」，不会默认删掉你的本地数据。")
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "如果只是换手机或暂时不想同步，退出登录就够了，不需要注销。",
                        color = c.ink3,
                        fontSize = 11.5.sp,
                        lineHeight = 16.5.sp,
                    )
                } else {
                    Spacer(Modifier.height(14.dp))
                    AccountFormLabel("本机上的账目怎么处理？")
                    Spacer(Modifier.height(6.dp))
                    LocalDataOption(
                        selected = keepLocal,
                        title = "保留本地账目（默认）",
                        desc = "账目留在这一台手机上，可在「先逛逛，离线使用」里继续查看和记账；不会上传。",
                        onClick = { keepLocal = true },
                    )
                    Spacer(Modifier.height(8.dp))
                    LocalDataOption(
                        selected = !keepLocal,
                        title = "清除本地数据",
                        desc = "删除这台设备上属于该账号的账本、同步队列和自动备份，本地不再保留。",
                        onClick = { keepLocal = false },
                    )
                    Spacer(Modifier.height(14.dp))
                    AccountFormLabel("邮箱验证码（必填）")
                    Spacer(Modifier.height(5.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) {
                            AccountFormField(
                                value = code,
                                onValueChange = { code = it.filter { ch -> ch.isDigit() }.take(AuthRules.CODE_LENGTH); error = "" },
                                placeholder = "6 位数字",
                                keyboardType = KeyboardType.Number,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        AccountCodeButton(
                            busy = busy,
                            countdown = countdown,
                            onClick = {
                                if (busy || countdown > 0) return@AccountCodeButton
                                error = ""
                                vm.sendAccountCode(
                                    onError = { error = it },
                                    onSuccess = {
                                        sent = true
                                        countdown = 60
                                    },
                                )
                            },
                        )
                    }
                    if (sent) {
                        Spacer(Modifier.height(6.dp))
                        Text("验证码已发送到 $email，5 分钟内有效", color = c.ink3, fontSize = 11.sp)
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "注销顺序：先删除云端账本数据，再删除账号本身；两步都成功后才退出登录。中途失败不会动本机数据。",
                        color = c.ink3,
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                    )
                }

                if (error.isNotBlank()) {
                    Spacer(Modifier.height(10.dp))
                    AccountErrorBanner(error)
                }
                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (step == 1) {
                        AccountDialogButton(
                            text = "取消",
                            onClick = onDismiss,
                            modifier = Modifier.weight(1f),
                            primary = false,
                        )
                        AccountDialogButton(
                            text = "我已知晓，继续",
                            onClick = {
                                error = ""
                                step = 2
                            },
                            modifier = Modifier.weight(1f),
                            background = c.ink,
                            foreground = if (c.dark) c.limeInk else QzFixed.Lime,
                        )
                    } else {
                        AccountDialogButton(
                            text = "上一步",
                            onClick = {
                                if (!busy) {
                                    error = ""
                                    step = 1
                                }
                            },
                            modifier = Modifier.weight(1f),
                            primary = false,
                        )
                        AccountDialogButton(
                            text = if (busy) "注销中…" else "确认注销",
                            onClick = {
                                if (busy) return@AccountDialogButton
                                error = ""
                                vm.deleteAccount(
                                    verifyCode = code,
                                    keepLocalData = keepLocal,
                                    onError = { error = it },
                                    onSuccess = { note -> onDeleted(note) },
                                )
                            },
                            modifier = Modifier.weight(1f),
                            background = danger,
                            foreground = Color.White,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DeletePoint(title: String, desc: String) {
    val c = Qz.colors
    Row(verticalAlignment = Alignment.Top) {
        Text("·", color = c.danger, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(5.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = c.ink, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
            Text(desc, color = c.ink2, fontSize = 11.5.sp, lineHeight = 16.5.sp)
        }
    }
}

@Composable
private fun LocalDataOption(
    selected: Boolean,
    title: String,
    desc: String,
    onClick: () -> Unit,
) {
    val c = Qz.colors
    val shape = RoundedCornerShape(13.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) c.limeSoft else c.inset)
            .border(1.dp, if (selected) c.limeStrong else c.line.copy(alpha = 0.6f), shape)
            .hapticClick(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(18.dp)
                .clip(CircleShape)
                .border(1.5.dp, if (selected) c.limeDeep else c.ink3, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(c.limeDeep))
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = c.ink, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Text(desc, color = c.ink3, fontSize = 11.sp, lineHeight = 15.5.sp)
        }
    }
}

// ---------------- 公共小组件 ----------------

@Composable
private fun AccountFormLabel(text: String) {
    Text(text, color = Qz.colors.ink2, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun AccountFormField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    keyboardType: KeyboardType = KeyboardType.Text,
    password: Boolean = false,
) {
    val c = Qz.colors
    QzTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth().border(1.dp, c.line.copy(alpha = 0.7f), RoundedCornerShape(14.dp)),
        placeholder = placeholder,
        keyboardType = if (password) KeyboardType.Password else keyboardType,
        visualTransformation = if (password) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        textStyle = androidx.compose.ui.text.TextStyle(color = c.ink, fontSize = 14.5.sp, fontWeight = FontWeight.Medium),
        minHeight = 46.dp,
        containerColor = c.inset,
        containerShape = RoundedCornerShape(14.dp),
    )
}

@Composable
private fun AccountCodeButton(
    busy: Boolean,
    countdown: Int,
    onClick: () -> Unit,
) {
    val c = Qz.colors
    val canSend = !busy && countdown == 0
    val label = when {
        busy -> "发送中…"
        countdown > 0 -> "${countdown}s 后重发"
        else -> "获取验证码"
    }
    Box(
        Modifier
            .height(46.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (canSend) c.limeSoft else if (c.dark) c.insetDeep else c.surface2)
            .hapticClick { if (canSend) onClick() }
            .padding(horizontal = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = if (canSend) c.limeDeep else c.ink3, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun AccountErrorBanner(text: String) {
    val c = Qz.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(11.dp))
            .background(c.danger.copy(alpha = 0.1f))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            Icons.Rounded.ErrorOutline,
            contentDescription = null,
            tint = c.danger,
            modifier = Modifier.padding(top = 1.dp).size(14.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(text, color = c.danger, fontSize = 11.5.sp, lineHeight = 16.sp)
    }
}

@Composable
private fun AccountDialogButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = true,
    background: Color? = null,
    foreground: Color? = null,
) {
    val c = Qz.colors
    val bg = background ?: if (primary) c.lime else if (c.dark) c.inset else c.surface2
    val fg = foreground ?: if (primary) (if (c.dark) c.limeInk else QzFixed.Lime) else c.ink
    Box(
        modifier = modifier
            .height(44.dp)
            .clip(RoundedCornerShape(50))
            .background(bg)
            .hapticClick(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = fg, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }
}

// ---------------- 同步异常处理 ----------------

@Composable
fun SyncIssuesScreen(
    issues: List<SyncIssue>,
    data: LedgerData,
    localExists: (SyncIssue) -> Boolean,
    canUseCloud: (SyncIssue) -> Boolean,
    onKeepLocal: (SyncIssue) -> Unit,
    onUseCloud: (SyncIssue) -> Unit,
    onBack: () -> Unit,
) {
    val c = Qz.colors
    Column(Modifier.fillMaxSize().navigationBarsPadding()) {
        SheetCloseHeader(
            title = "同步异常",
            subtitle = "本地数据已保留，选一下怎么处理",
            onClose = onBack,
        )
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = QzSpacing.pageHorizontal)
                .padding(bottom = 28.dp),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(c.surface)
                    .then(if (c.dark) Modifier else Modifier.border(1.dp, Color(0x99FFFFFF), RoundedCornerShape(16.dp)))
                    .padding(horizontal = 13.dp, vertical = 11.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Icon(
                    Icons.Rounded.Security,
                    contentDescription = null,
                    tint = c.tileInk,
                    modifier = Modifier.padding(top = 1.dp).size(17.dp),
                )
                Spacer(Modifier.width(9.dp))
                Column(Modifier.weight(1f)) {
                    Text("这是什么情况？", color = c.ink, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(3.dp))
                    Text(
                        "同步时遇到没法自动判断的记录：可能是云端那条读不出来，或者同一条记录本地和云端改得一样新但内容不同。" +
                            "为了不弄错，这些记录既没有覆盖你的本地账目，也暂时没有上传覆盖云端。本地数据一直都在，等你手动选。",
                        color = c.ink3,
                        fontSize = 11.5.sp,
                        lineHeight = 17.sp,
                    )
                }
            }
            Spacer(Modifier.height(12.dp))

            if (issues.isEmpty()) {
                EmptyHint(
                    emoji = "✅",
                    title = "现在没有要处理的同步异常",
                    hint = "如果刚才已经处理完，这里会自动清空；有新异常时会再提示。",
                )
            } else {
                issues.forEach { issue ->
                    val corrupt = issue.type == SyncIssue.TYPE_CLOUD_CORRUPT
                    val hasLocal = localExists(issue)
                    val localView = if (hasLocal) {
                        SyncIssueDigest.summarize(
                            issue.kind,
                            LedgerSyncCodec.snapshotRecord(data, issue.kind, issue.recordId),
                            data,
                        )
                    } else null
                    val cloudView = if (issue.cloudDeleted) {
                        null
                    } else {
                        SyncIssueDigest.summarize(issue.kind, issue.cloudData, data)
                    }
                    val primaryTitle = localView?.title?.takeIf { it.isNotBlank() }
                        ?: cloudView?.title?.takeIf { it.isNotBlank() }
                        ?: kindLabel(issue.kind)
                    val typeLabel = if (corrupt) "云端记录损坏" else "内容对不上"
                    QzCard(contentPadding = PaddingValues(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(Color(0xFFFFF0D9))
                                    .padding(horizontal = 8.dp, vertical = 3.dp),
                            ) {
                                Text(typeLabel, color = Color(0xFF9A5200), fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                            }
                            Spacer(Modifier.weight(1f))
                            Text(SyncTime.relative(issue.detectedAt), color = c.ink3, fontSize = 10.5.sp)
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            primaryTitle,
                            color = c.ink,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "${kindLabel(issue.kind)} · 编号 ${issue.recordId.take(14)}${if (issue.recordId.length > 14) "…" else ""}",
                            color = c.ink3,
                            fontSize = 10.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(8.dp))
                        SyncVersionBlock(
                            label = "本地版本",
                            view = localView,
                            emptyText = if (hasLocal) "本地记录内容为空或无法读取" else "本地没有这条记录",
                            other = if (corrupt || issue.cloudDeleted) null else cloudView,
                        )
                        Spacer(Modifier.height(6.dp))
                        SyncVersionBlock(
                            label = "云端版本",
                            view = if (corrupt || issue.cloudDeleted) null else cloudView,
                            emptyText = when {
                                issue.cloudDeleted -> "云端已删除这条记录"
                                corrupt -> "云端记录损坏，读不出具体内容"
                                else -> "云端内容无法解析或为空"
                            },
                            other = if (corrupt) null else localView,
                        )
                        Spacer(Modifier.height(7.dp))
                        Text(
                            when {
                                corrupt && hasLocal -> "云端这条记录没法解析或类型不认识，本地这条还在、没有被覆盖。"
                                corrupt && !hasLocal -> "云端这条记录没法解析或类型不认识，本地也没有对应的有效记录。"
                                else -> "同一条记录在本地和云端改成了不同内容，更新时间还一样。红色是两边不一样的地方，本地这条原样保留。"
                            },
                            color = c.ink2,
                            fontSize = 11.5.sp,
                            lineHeight = 17.sp,
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AccountDialogButton(
                                text = if (hasLocal) "用本地覆盖云端" else "删除云端这条",
                                onClick = { onKeepLocal(issue) },
                                modifier = Modifier.weight(1f),
                                background = if (c.dark) c.lime else c.ink,
                                foreground = if (c.dark) c.limeInk else QzFixed.Lime,
                            )
                            if (canUseCloud(issue)) {
                                AccountDialogButton(
                                    text = "采用云端版本",
                                    onClick = { onUseCloud(issue) },
                                    modifier = Modifier.weight(1f),
                                    primary = false,
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            if (canUseCloud(issue)) {
                                "「用本地覆盖云端」会保留本地这条并上传；「采用云端版本」会用云端内容替换本地这条。选之前可以先去「数据与备份」导出一份。"
                            } else {
                                "这个异常只能按本地现有内容处理：「用本地覆盖云端」会用本地这条（本地没有则删除云端那条）；云端坏数据没有可用版本。"
                            },
                            color = c.ink3,
                            fontSize = 10.5.sp,
                            lineHeight = 15.sp,
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                }
            }
        }
    }
}

@Composable
private fun SyncVersionBlock(
    label: String,
    view: SyncRecordView?,
    emptyText: String,
    other: SyncRecordView?,
) {
    val c = Qz.colors
    val context = LocalContext.current
    val otherRows = other?.rows?.toMap().orEmpty()
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(c.inset)
            .padding(horizontal = 11.dp, vertical = 9.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = c.ink3, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            if (view != null) {
                Text(
                    "复制",
                    color = c.limeDeep,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(c.sheet)
                        .hapticClick {
                            val text = buildString {
                                append(label).append("：").append(view.title)
                                view.rows.forEach { (k, v) -> append('\n').append(k).append("：").append(v) }
                            }
                            val cm = context.getSystemService(ClipboardManager::class.java)
                            cm?.setPrimaryClip(ClipData.newPlainText("青账同步异常-$label", text))
                            Toast.makeText(context, "已复制${label}内容", Toast.LENGTH_SHORT).show()
                        }
                        .padding(horizontal = 9.dp, vertical = 3.dp),
                )
            }
        }
        if (view == null) {
            Spacer(Modifier.height(3.dp))
            Text(emptyText, color = c.ink2, fontSize = 11.5.sp, lineHeight = 16.sp)
        } else {
            Spacer(Modifier.height(3.dp))
            Text(
                view.title,
                color = c.ink,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            view.rows.forEach { (key, value) ->
                val changed = other != null && otherRows[key] != null && otherRows[key] != value
                Row(Modifier.fillMaxWidth().padding(top = 3.dp), verticalAlignment = Alignment.Top) {
                    Text(key, color = c.ink3, fontSize = 11.sp, modifier = Modifier.width(58.dp))
                    Text(
                        value,
                        color = if (changed) Color(0xFFC95660) else c.ink2,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        fontWeight = if (changed) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

private fun kindLabel(kind: String): String = when (kind) {
    "transaction" -> "流水"
    "account" -> "账户"
    "category" -> "分类"
    "budget" -> "预算"
    "recurring" -> "定期账单"
    "adjustment" -> "退款报销"
    "subscription" -> "订阅"
    else -> "未知类型"
}

// ---------------- 隐私说明 ----------------

@Composable
fun PrivacyScreen(onBack: () -> Unit) {
    val c = Qz.colors
    Column(Modifier.fillMaxSize().navigationBarsPadding()) {
        SheetCloseHeader(
            title = "隐私说明",
            subtitle = "用大白话讲清楚：你的数据去哪了",
            onClose = onBack,
        )
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = QzSpacing.pageHorizontal)
                .padding(bottom = 28.dp),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(c.limeSoft)
                    .padding(horizontal = 13.dp, vertical = 11.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Icon(Icons.Rounded.Info, contentDescription = null, tint = c.limeDeep, modifier = Modifier.padding(top = 1.dp).size(17.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    "一句话：不登录只存在这台手机上；登录后账目会同步到你自己的腾讯云开发空间；密码从来不保存在手机里。下面说得再细一点。",
                    color = c.limeDeep,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                )
            }
            Spacer(Modifier.height(12.dp))

            PrivacySection(
                emoji = "1",
                title = "哪些数据会上云",
                body = "登录云端账号后，你的账本会同步到云端：每一笔流水、账户、分类、预算、定期账单、退款报销、订阅，以及每条记录的修改时间和删除标记。\n" +
                    "头像、昵称、深色模式、通知偏好、导入规则这些只存在本机，不会上传。",
            )
            PrivacySection(
                emoji = "2",
                title = "存在哪里",
                body = "存在腾讯云开发（CloudBase）的数据库里，服务器在上海地域，没有放到别的地方。\n" +
                    "每条数据都带着你的用户 ID，数据库的行级权限规则只允许你本人读写，别的账号看不到也改不了你的账目。",
            )
            PrivacySection(
                emoji = "3",
                title = "密码怎么处理",
                body = "密码只在注册、登录、改密码的时候，通过 HTTPS 发给腾讯云开发的账号服务去校验或保存，手机里不保存密码明文，也保存不了可还原的密码。\n" +
                    "手机上只留一份登录令牌用来保持登录；退出登录或注销后，本机令牌会立刻清掉。",
            )
            PrivacySection(
                emoji = "4",
                title = "不登录 / 退出登录时",
                body = "不登录、或者点「先逛逛，离线使用」时，账目只保存在这台手机的 App 私有目录里，不会上传。\n" +
                    "退出登录只是清掉本机的登录令牌：本机账目会保留在这台设备上，云端数据也不会删除；重新登录同一个账号可以继续同步。",
            )
            PrivacySection(
                emoji = "5",
                title = "注销账号会怎样",
                body = "注销时，会先删除云端这个账号下的全部账本数据，再删除账号本身，删掉之后没法恢复。\n" +
                    "手机上的账目由你自己选：保留（转为本机离线账本）或清除，App 不会默认替你删掉。",
            )
            PrivacySection(
                emoji = "6",
                title = "AI 深度分析（可选）",
                body = "默认关闭。只有你自己填了 API Key 并开启后，在你点击分析时，才会把月度汇总发给你配置的服务商，不会发送单笔流水明细。",
            )
            PrivacySection(
                emoji = "7",
                title = "导出和备份",
                body = "导出 CSV、备份 JSON、恢复备份都在本机完成。备份文件只包含账本内容，不含账号、登录令牌和密码；分享备份文件前请自己留意。",
            )
            PrivacySection(
                emoji = "8",
                title = "免费环境到期",
                body = "云端同步用的是腾讯云开发的免费体验版，不会自动续费。到期前一个月内需要手动续费 6 个月，否则环境被销毁后，云端同步的数据会丢失；本机账目不受影响，到期前 App 也会在「我的」页提醒。",
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "想更稳妥一点？可以随时到「我的 → 数据与备份」导出一份备份放在自己手里。",
                color = c.ink3,
                fontSize = 11.sp,
                lineHeight = 16.sp,
            )
        }
    }
}

@Composable
private fun PrivacySection(emoji: String, title: String, body: String) {
    val c = Qz.colors
    Row(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 11.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(c.surface)
            .then(if (c.dark) Modifier else Modifier.border(1.dp, Color(0x99FFFFFF), RoundedCornerShape(16.dp)))
            .padding(horizontal = 13.dp, vertical = 11.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            Modifier.size(22.dp).clip(CircleShape).background(c.tileBg),
            contentAlignment = Alignment.Center,
        ) {
            Text(emoji, color = c.tileInk, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = c.ink, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(3.dp))
            Text(body, color = c.ink2, fontSize = 12.sp, lineHeight = 18.sp)
        }
    }
}
