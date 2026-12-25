package com.xiaoman.ledger.data

import androidx.compose.runtime.Immutable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * 云端账号（腾讯云开发 CloudBase 身份认证）。
 *
 * 接入方式说明：CloudBase 官方没有 Android 原生认证 SDK，官方 Android Kotlin 文档给出的做法是
 * 直接调用 HTTP API（`https://{envId}.api.tcloudbasegateway.com/auth/v1/…`）。
 * 客户端只保存 CloudBase 返回的 access_token / refresh_token，不保存明文密码；
 * 也不在客户端放 SecretId / SecretKey（写入 / 管理类接口以后由云函数或云数据库权限完成）。
 */
@Immutable
data class CloudUser(
    val id: String,
    val email: String,
)

/** 登录态：已登录云账号 / 离线使用（本机账本） / 未登录（展示登录注册页） */
sealed interface AuthState {
    data class SignedIn(val user: CloudUser) : AuthState
    data object Guest : AuthState
    data object SignedOut : AuthState
}

enum class AuthErrorKind {
    Config,
    Network,
    NotRegistered,
    WrongPassword,
    AlreadyRegistered,
    InvalidCode,
    CodeExpired,
    RateLimited,
    CaptchaRequired,
    LoginDisabled,
    InvalidInput,
    SessionExpired,
    Server,
    Unknown,
}

/** 统一的云端账号错误：message 已经是给用户看的大白话，界面直接展示即可 */
class CloudAuthException(
    val kind: AuthErrorKind,
    override val message: String,
    val errorCode: String = "",
    val httpStatus: Int = 0,
) : Exception(message) {
    companion object {
        fun network() = CloudAuthException(
            AuthErrorKind.Network,
            "网络连接不可用，请检查网络后重试；也可以先逛逛，离线使用",
        )

        fun config() = CloudAuthException(
            AuthErrorKind.Config,
            "尚未配置云开发环境 ID，暂时无法使用云端账号",
        )
    }
}

/** 表单校验与密码规则（纯逻辑，便于单测）。CloudBase 要求密码 8–64 位且含大小写字母、数字、特殊符号 */
object AuthRules {
    const val MIN_PASSWORD = 8
    const val MAX_PASSWORD = 64
    const val CODE_LENGTH = 6
    const val PASSWORD_HINT = "8–64 位，需包含大小写字母、数字和特殊符号"

    private val EMAIL_REGEX = Regex("^[A-Za-z0-9._%+\\-]+@[A-Za-z0-9.\\-]+\\.[A-Za-z]{2,}$")
    private val CODE_REGEX = Regex("^\\d{$CODE_LENGTH}$")

    fun normalizeEmail(raw: String): String = raw.trim().lowercase()

    fun validateEmail(raw: String): String? {
        val email = normalizeEmail(raw)
        if (email.isEmpty()) return "请输入邮箱"
        if (email.length > 254 || !EMAIL_REGEX.matches(email)) return "邮箱格式不正确，例如 name@example.com"
        return null
    }

    fun validatePassword(raw: String): String? {
        if (raw.isEmpty()) return "请输入密码"
        if (raw.any { it.isWhitespace() }) return "密码不能包含空格"
        if (raw.length !in MIN_PASSWORD..MAX_PASSWORD) return "密码需为 $MIN_PASSWORD–$MAX_PASSWORD 位"
        val hasUpper = raw.any { it.isUpperCase() }
        val hasLower = raw.any { it.isLowerCase() }
        val hasDigit = raw.any { it.isDigit() }
        val hasSpecial = raw.any { !it.isLetterOrDigit() }
        if (!(hasUpper && hasLower && hasDigit && hasSpecial)) return "密码需包含大小写字母、数字和特殊符号"
        return null
    }

    fun validateConfirm(password: String, confirm: String): String? {
        if (confirm.isEmpty()) return "请再次输入密码"
        if (password != confirm) return "两次输入的密码不一致"
        return null
    }

    fun validateCode(raw: String): String? {
        val code = raw.trim()
        if (code.isEmpty()) return "请输入邮箱验证码"
        if (!CODE_REGEX.matches(code)) return "验证码为 $CODE_LENGTH 位数字"
        return null
    }
}

/** 把 CloudBase HTTP 错误码转成分类和说人话的提示；界面不再直接展示错误码 */
object CloudAuthErrors {
    fun fromHttp(status: Int, body: JsonObject?): CloudAuthException {
        val code = body?.text("error", "code", "error_code").orEmpty().lowercase()
        val desc = body?.text("error_description", "message", "msg").orEmpty()
        val raw = "$code $desc".lowercase()

        val kind = when {
            raw.isBlank() -> if (status >= 500) AuthErrorKind.Server else AuthErrorKind.Unknown
            isNotRegistered(raw) -> AuthErrorKind.NotRegistered
            isWrongPassword(raw) -> AuthErrorKind.WrongPassword
            isAlreadyRegistered(raw) -> AuthErrorKind.AlreadyRegistered
            isSessionExpired(status, raw) -> AuthErrorKind.SessionExpired
            isInvalidCode(raw) -> AuthErrorKind.InvalidCode
            isCodeExpired(raw) -> AuthErrorKind.CodeExpired
            isRateLimited(status, raw) -> AuthErrorKind.RateLimited
            isCaptcha(raw) -> AuthErrorKind.CaptchaRequired
            isLoginDisabled(raw) -> AuthErrorKind.LoginDisabled
            isInvalidInput(raw) -> AuthErrorKind.InvalidInput
            status >= 500 -> AuthErrorKind.Server
            else -> AuthErrorKind.Unknown
        }
        return CloudAuthException(kind, messageFor(kind, raw), errorCode = code, httpStatus = status)
    }

    fun messageFor(kind: AuthErrorKind, raw: String = ""): String = when (kind) {
        AuthErrorKind.Config -> "尚未配置云开发环境 ID，暂时无法使用云端账号"
        AuthErrorKind.Network -> "网络连接不可用，请检查网络后重试；也可以先逛逛，离线使用"
        AuthErrorKind.NotRegistered -> "这个邮箱还没有注册，请先注册账号"
        AuthErrorKind.WrongPassword -> "邮箱或密码不正确，请检查后重试；还没注册的话请先注册，或点击「忘记密码」"
        AuthErrorKind.AlreadyRegistered -> "这个邮箱已经注册过了，请直接登录或点击「忘记密码」"
        AuthErrorKind.InvalidCode -> "验证码不正确，请检查邮件后重新输入"
        AuthErrorKind.CodeExpired -> "验证码已过期，请重新获取"
        AuthErrorKind.RateLimited -> "操作太频繁，请稍后再试（验证码 60 秒内只能发送一次）"
        AuthErrorKind.CaptchaRequired -> "当前操作需要人机验证，请稍后再试"
        AuthErrorKind.LoginDisabled ->
            "邮箱登录尚未开启：请在云开发控制台「身份认证 → 登录方式」开启邮箱登录后再试"
        AuthErrorKind.InvalidInput -> when {
            raw.contains("password") || raw.contains("密码") ->
                "密码不符合要求：${AuthRules.PASSWORD_HINT}"
            raw.contains("email") || raw.contains("邮箱") ->
                "邮箱格式不正确，请检查后重试"
            else -> "填写的信息有误，请检查后重试"
        }
        AuthErrorKind.SessionExpired -> "登录已过期，请重新登录"
        AuthErrorKind.Server -> "云端服务暂时不可用，请稍后再试"
        AuthErrorKind.Unknown -> "操作失败，请稍后重试"
    }

    private fun isNotRegistered(raw: String): Boolean =
        raw.contains("user_not_found") || raw.contains("user_not_exist") ||
            raw.contains("user not found") || raw.contains("用户不存在") ||
            raw.contains("not registered")

    private fun isWrongPassword(raw: String): Boolean =
        raw.contains("invalid_username_or_password") || raw.contains("invalid_credentials") ||
            raw.contains("wrong_password") || raw.contains("incorrect password") ||
            raw.contains("password is incorrect") || raw.contains("用户名或密码错误") ||
            raw.contains("密码错误")

    private fun isAlreadyRegistered(raw: String): Boolean =
        raw.contains("already_exists") || raw.contains("already exists") ||
            raw.contains("user_already") || raw.contains("email_exists") ||
            raw.contains("email already") || raw.contains("already registered") ||
            raw.contains("账号已存在") || raw.contains("已注册")

    private fun isSessionExpired(status: Int, raw: String): Boolean =
        raw.contains("invalid_refresh_token") || raw.contains("refresh_token_expired") ||
            raw.contains("token_expired") || raw.contains("invalid_token") ||
            raw.contains("invalid_grant") || raw.contains("session_expired") ||
            raw.contains("unauthenticated") || raw.contains("token expired") ||
            raw.contains("token error") || status == 401

    private fun isInvalidCode(raw: String): Boolean =
        raw.contains("invalid_verification_code") ||
            ((raw.contains("verify code") || raw.contains("verify_code") || raw.contains("verification code")) &&
                (raw.contains("bad") || raw.contains("invalid") || raw.contains("incorrect") ||
                    raw.contains("wrong") || raw.contains("not match"))) ||
            (raw.contains("verification code") &&
                (raw.contains("invalid") || raw.contains("incorrect") || raw.contains("wrong"))) ||
            raw.contains("验证码错误") || raw.contains("验证码不正确") ||
            raw.contains("captcha code is invalid")

    private fun isCodeExpired(raw: String): Boolean =
        (raw.contains("expired") || raw.contains("过期")) &&
            (raw.contains("verification") || raw.contains("code") || raw.contains("验证码"))

    private fun isRateLimited(status: Int, raw: String): Boolean =
        status == 429 || raw.contains("too_many") || raw.contains("too many") ||
            raw.contains("rate_limit") || raw.contains("rate limit") ||
            raw.contains("frequent") || raw.contains("频繁")

    private fun isCaptcha(raw: String): Boolean = raw.contains("captcha") && !raw.contains("invalid_verification")

    private fun isLoginDisabled(raw: String): Boolean =
        raw.contains("not_enabled") || raw.contains("disabled") ||
            raw.contains("not enabled") || raw.contains("provider_not") ||
            (raw.contains("provider") && (raw.contains("not found") || raw.contains("not_found"))) ||
            raw.contains("未开启") || raw.contains("未启用")

    private fun isInvalidInput(raw: String): Boolean =
        raw.contains("invalid_argument") || raw.contains("invalid_params") ||
            raw.contains("invalid_email") || raw.contains("invalid_password") ||
            raw.contains("weak_password") || raw.contains("password_strength") ||
            (raw.contains("password") && (raw.contains("strength") || raw.contains("policy") ||
                raw.contains("invalid") || raw.contains("weak"))) ||
            (raw.contains("email") && raw.contains("invalid"))
}

private fun JsonObject.text(vararg keys: String): String {
    for (key in keys) {
        val element = this[key] ?: continue
        val value = (element as? JsonPrimitive)?.contentOrNull?.trim()
        if (!value.isNullOrEmpty()) return value
    }
    return ""
}
