package com.xiaoman.ledger.data

import android.content.Context
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.UUID

data class VerificationChallenge(
    val id: String,
    /** 服务端明确返回的「邮箱是否已注册」；未返回时为 null */
    val isRegistered: Boolean?,
    val expiresIn: Int,
)

data class TokenSet(
    val accessToken: String,
    val refreshToken: String,
    val expiresIn: Long,
    val userId: String,
)

data class HttpResult(val code: Int, val body: String)

/** 网络层抽象：生产走 HttpsTransport，单测可注入假实现 */
interface HttpTransport {
    suspend fun request(
        method: String,
        url: String,
        headers: Map<String, String>,
        body: String?,
    ): HttpResult
}

/**
 * 官方文档要求客户端通过 HTTPS 访问 CloudBase 网关；这里显式拒绝非 https 地址，
 * 并把域名解析失败、超时、断网统一转成「网络连接不可用」提示。
 */
class HttpsTransport(
    private val connectTimeoutMs: Int = 10_000,
    private val readTimeoutMs: Int = 15_000,
) : HttpTransport {
    override suspend fun request(
        method: String,
        url: String,
        headers: Map<String, String>,
        body: String?,
    ): HttpResult = withContext(Dispatchers.IO) {
        if (!url.startsWith("https://")) {
            throw CloudAuthException(AuthErrorKind.Config, "账号服务仅支持 HTTPS 连接")
        }
        val conn = try {
            URL(url).openConnection() as HttpURLConnection
        } catch (_: Exception) {
            throw CloudAuthException.network()
        }
        try {
            conn.requestMethod = method
            conn.connectTimeout = connectTimeoutMs
            conn.readTimeout = readTimeoutMs
            conn.useCaches = false
            conn.instanceFollowRedirects = false
            headers.forEach { (key, value) -> conn.setRequestProperty(key, value) }
            if (body != null) {
                conn.doOutput = true
                conn.outputStream.use { out -> out.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val code = conn.responseCode
            val text = runCatching {
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            }.getOrDefault("")
            HttpResult(code, text)
        } catch (_: IOException) {
            throw CloudAuthException.network()
        } catch (e: CloudAuthException) {
            throw e
        } catch (_: Exception) {
            throw CloudAuthException.network()
        } finally {
            conn.disconnect()
        }
    }
}

/**
 * 腾讯云开发 CloudBase 身份认证 HTTP API（v1）。
 *
 * 只使用官方文档 / 官方 Android Kotlin 文档列出的接口：
 *  - POST /auth/v1/verification           发送邮箱验证码（注册 usage=email；找回密码 usage=recovery, target=USER）
 *  - POST /auth/v1/verification/verify    校验邮箱验证码，换 verification_token
 *  - POST /auth/v1/signup                 邮箱 + 验证码 + 密码注册
 *  - POST /auth/v1/signin                 邮箱（放在 username 字段）+ 密码登录
 *  - POST /auth/v1/token                  grant_type=refresh_token 刷新令牌（原 refresh_token 立即失效）
 *  - POST /auth/v1/user/signout           Bearer access_token 退出登录
 *  - POST /auth/v1/reset                  邮箱验证码 + verification_token 重置密码（对应官方 SDK 的 resetPasswordForEmail）
 */
class CloudBaseAuthApi(
    private val baseUrl: String,
    private val clientId: String,
    private val deviceId: String,
    private val transport: HttpTransport = HttpsTransport(),
) {
    init {
        require(baseUrl.startsWith("https://")) { "CloudBase baseUrl 必须使用 HTTPS" }
    }

    suspend fun sendVerificationCode(email: String, usage: String, target: String): VerificationChallenge {
        val res = post(
            "/auth/v1/verification",
            buildJsonObject {
                put("email", email)
                put("usage", usage)
                put("target", target)
            },
        )
        val id = res.str("verification_id") ?: throw failure(res, "发送验证码失败，请稍后重试")
        return VerificationChallenge(
            id = id,
            isRegistered = res.bool("is_user"),
            expiresIn = (res.int("expires_in") ?: 600L).toInt(),
        )
    }

    suspend fun verifyCode(verificationId: String, code: String): String {
        val res = post(
            "/auth/v1/verification/verify",
            buildJsonObject {
                put("verification_id", verificationId)
                put("verification_code", code)
            },
        )
        return res.str("verification_token") ?: throw failure(res, "验证码校验失败，请重新获取验证码")
    }

    suspend fun signUp(email: String, verificationToken: String, password: String): TokenSet {
        val res = post(
            "/auth/v1/signup",
            buildJsonObject {
                put("email", email)
                put("verification_token", verificationToken)
                put("password", password)
            },
        )
        return requireTokens(res, "注册失败，请稍后重试")
    }

    suspend fun signIn(email: String, password: String): TokenSet {
        val res = post(
            "/auth/v1/signin",
            buildJsonObject {
                // CloudBase 邮箱密码登录沿用 username 字段传邮箱
                put("username", email)
                put("password", password)
            },
        )
        return requireTokens(res, "登录失败，请稍后重试")
    }

    /** 刷新令牌：不携带已过期的 Authorization；响应里的 refresh_token 是新的，旧 token 立即失效 */
    suspend fun refresh(refreshToken: String): TokenSet {
        val res = post(
            "/auth/v1/token",
            buildJsonObject {
                put("grant_type", "refresh_token")
                put("refresh_token", refreshToken)
                put("client_id", clientId)
            },
        )
        return requireTokens(res, "登录已过期，请重新登录")
    }

    suspend fun signOut(accessToken: String) {
        post("/auth/v1/user/signout", buildJsonObject { }, accessToken = accessToken)
    }

    suspend fun resetPassword(email: String, verificationToken: String, newPassword: String) {
        post(
            "/auth/v1/reset",
            buildJsonObject {
                put("email", email)
                put("new_password", newPassword)
                put("verification_token", verificationToken)
            },
        )
    }

    /** 重新认证：向当前账号邮箱发送一次性验证码（修改密码 / 注销账号前必须先做），验证码 300 秒内有效 */
    suspend fun reauthenticate(accessToken: String, verifyOpt: String = "email_code") {
        send(
            "POST",
            "/auth/v1/user/reauthenticate",
            buildJsonObject { put("verify_opt", verifyOpt) },
            accessToken,
        )
    }

    /** 修改密码：需先 reauthenticate 拿到邮箱验证码；成功后旧密码立即失效，其他设备需重新登录 */
    suspend fun changePassword(
        accessToken: String,
        oldPassword: String?,
        newPassword: String,
        confirmPassword: String,
        verifyCode: String,
    ) {
        send(
            "PATCH",
            "/auth/v1/user/password",
            buildJsonObject {
                if (!oldPassword.isNullOrEmpty()) put("old_password", oldPassword)
                put("new_password", newPassword)
                put("confirm_password", confirmPassword)
                put("verify_code", verifyCode.trim())
            },
            accessToken,
        )
    }

    /** 注销当前账号：需先 reauthenticate 拿到邮箱验证码；成功后该账号不可再登录 */
    suspend fun deleteMe(accessToken: String, verifyCode: String) {
        val code = URLEncoder.encode(verifyCode.trim(), "UTF-8")
        send("DELETE", "/auth/v1/user/me?verify_code=$code", null, accessToken)
    }

    private suspend fun post(path: String, body: JsonObject, accessToken: String? = null): JsonObject =
        send("POST", path, body, accessToken)

    private suspend fun send(method: String, path: String, body: JsonObject?, accessToken: String? = null): JsonObject {
        val headers = buildMap {
            if (body != null) put("Content-Type", "application/json")
            put("Accept", "application/json")
            if (deviceId.isNotBlank()) put("x-device-id", deviceId)
            if (!accessToken.isNullOrBlank()) put("Authorization", "Bearer $accessToken")
        }
        val result = transport.request(method, baseUrl + path, headers, body?.toString())
        val parsed = parseObject(result.body)
        if (result.code !in 200..299) {
            val error = CloudAuthErrors.fromHttp(result.code, parsed)
            // 刷新令牌：明确的鉴权失败才视为登录过期；断网 / 5xx / 限流保留本地会话，稍后自动重试
            val temporary = error.kind == AuthErrorKind.Network ||
                error.kind == AuthErrorKind.Server ||
                error.kind == AuthErrorKind.RateLimited ||
                error.kind == AuthErrorKind.CaptchaRequired
            // 刷新接口对格式损坏 / 已失效的 refresh_token 可能返回 500 + "invalid token header"，
            // 这种响应说明令牌本身已不可用，应按登录过期处理，而不是当作临时故障反复重试。
            val rawRefresh = (parsed?.toString().orEmpty() + " " + error.errorCode).lowercase()
            val badRefreshToken = path == "/auth/v1/token" && (
                rawRefresh.contains("invalid token") ||
                    rawRefresh.contains("malformed") ||
                    rawRefresh.contains("invalid_refresh")
                )
            if (path == "/auth/v1/token" && (!temporary || badRefreshToken)) {
                throw CloudAuthException(
                    AuthErrorKind.SessionExpired,
                    CloudAuthErrors.messageFor(AuthErrorKind.SessionExpired),
                    error.errorCode,
                    result.code,
                )
            }
            throw error
        }
        return parsed ?: emptyJsonObject
    }

    private fun failure(body: JsonObject, fallback: String): CloudAuthException {
        val mapped = CloudAuthErrors.fromHttp(400, body)
        return if (mapped.kind == AuthErrorKind.Unknown) {
            CloudAuthException(AuthErrorKind.Server, fallback, httpStatus = 200)
        } else {
            mapped
        }
    }

    private fun requireTokens(body: JsonObject, fallback: String): TokenSet {
        val access = body.str("access_token")
        val refresh = body.str("refresh_token")
        if (access.isNullOrBlank() || refresh.isNullOrBlank()) throw failure(body, fallback)
        return TokenSet(
            accessToken = access,
            refreshToken = refresh,
            expiresIn = body.int("expires_in") ?: 7200L,
            userId = body.str("sub").orEmpty(),
        )
    }

    private fun parseObject(raw: String): JsonObject? {
        if (raw.isBlank()) return null
        return runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()
    }

    private companion object {
        val json = Json { ignoreUnknownKeys = true; isLenient = true }
        val emptyJsonObject = JsonObject(emptyMap())
    }
}

private fun JsonObject.str(name: String): String? =
    (this[name] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

private fun JsonObject.bool(name: String): Boolean? =
    (this[name] as? JsonPrimitive)?.booleanOrNull

private fun JsonObject.int(name: String): Long? =
    (this[name] as? JsonPrimitive)?.longOrNull

@Immutable
data class CloudSession(
    val accessToken: String,
    val refreshToken: String,
    val expiresAt: Long,
    val userId: String,
    val email: String,
) {
    val user: CloudUser get() = CloudUser(userId.ifBlank { email }, email)
}

/**
 * 登录态持久化：只保存 CloudBase 令牌与邮箱、用户 id，不保存密码。
 * 设备 id 首次生成后缓存，用于登录会话设备识别。
 */
class CloudSessionStore(context: Context) {
    private val sp = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    /** 登录令牌用 Keystore 加密后单独保存，不再明文写进 qingzhang_cloud_auth */
    private val secure = SecurePrefs(context)

    fun session(): CloudSession? {
        var refresh = secure.getString(SECURE_KEY_REFRESH).orEmpty()
        var access = secure.getString(SECURE_KEY_ACCESS).orEmpty()
        // 旧版本明文令牌迁移：读到后立刻加密保存并清除明文
        if (refresh.isBlank()) {
            val legacyRefresh = sp.getString(KEY_REFRESH, null).orEmpty()
            val legacyAccess = sp.getString(KEY_ACCESS, null).orEmpty()
            if (legacyRefresh.isNotBlank()) {
                secure.putString(SECURE_KEY_REFRESH, legacyRefresh)
                secure.putString(SECURE_KEY_ACCESS, legacyAccess)
                refresh = legacyRefresh
                access = legacyAccess
            }
            sp.edit().remove(KEY_ACCESS).remove(KEY_REFRESH).apply()
        }
        val email = sp.getString(KEY_EMAIL, null).orEmpty()
        if (refresh.isBlank() || email.isBlank()) return null
        return CloudSession(
            accessToken = access,
            refreshToken = refresh,
            expiresAt = sp.getLong(KEY_EXPIRES, 0L),
            userId = sp.getString(KEY_USER_ID, null).orEmpty(),
            email = email,
        )
    }

    fun save(session: CloudSession) {
        secure.putString(SECURE_KEY_ACCESS, session.accessToken)
        secure.putString(SECURE_KEY_REFRESH, session.refreshToken)
        sp.edit()
            .remove(KEY_ACCESS)
            .remove(KEY_REFRESH)
            .putLong(KEY_EXPIRES, session.expiresAt)
            .putString(KEY_USER_ID, session.userId)
            .putString(KEY_EMAIL, session.email)
            .commit()
    }

    fun clear() {
        secure.remove(SECURE_KEY_ACCESS)
        secure.remove(SECURE_KEY_REFRESH)
        sp.edit()
            .remove(KEY_ACCESS)
            .remove(KEY_REFRESH)
            .remove(KEY_EXPIRES)
            .remove(KEY_USER_ID)
            .remove(KEY_EMAIL)
            .commit()
    }

    fun deviceId(): String {
        val existing = sp.getString(KEY_DEVICE_ID, null)
        if (!existing.isNullOrBlank()) return existing
        val created = "qz_" + UUID.randomUUID().toString().replace("-", "").take(24)
        sp.edit().putString(KEY_DEVICE_ID, created).apply()
        return created
    }

    /** 用户主动选了「先逛逛 / 离线使用」：下次启动继续直接进入离线账本 */
    var guestMode: Boolean
        get() = sp.getBoolean(KEY_GUEST_MODE, false)
        set(value) = sp.edit().putBoolean(KEY_GUEST_MODE, value).apply()

    /** 已经展示过登录页 / 做过选择：老用户自动离线进入只在升级后第一次生效 */
    var cloudPrompted: Boolean
        get() = sp.getBoolean(KEY_CLOUD_PROMPTED, false)
        set(value) = sp.edit().putBoolean(KEY_CLOUD_PROMPTED, value).apply()

    private companion object {
        const val PREFS_NAME = "qingzhang_cloud_auth"
        const val KEY_ACCESS = "access_token"
        const val KEY_REFRESH = "refresh_token"
        const val SECURE_KEY_ACCESS = "cloud_access_token"
        const val SECURE_KEY_REFRESH = "cloud_refresh_token"
        const val KEY_EXPIRES = "access_expires_at"
        const val KEY_USER_ID = "user_id"
        const val KEY_EMAIL = "user_email"
        const val KEY_DEVICE_ID = "device_id"
        const val KEY_GUEST_MODE = "guest_mode"
        const val KEY_CLOUD_PROMPTED = "cloud_prompted"
    }
}

/**
 * 登录会话管理：保存 / 读取令牌、单飞刷新（避免并发刷新把一次性 refresh_token 用两次）、
 * 退出时清理本地令牌。刷新失败区分「登录过期」与「断网 / 服务暂时不可用」：
 * 前者清会话回登录页，后者保留会话，恢复网络后再刷新。
 */
class CloudAuthManager(
    private val api: CloudBaseAuthApi?,
    private val store: CloudSessionStore,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val refreshMutex = Mutex()

    @Volatile
    private var session: CloudSession? = store.session()

    fun currentSession(): CloudSession? = session

    fun apiOrThrow(): CloudBaseAuthApi = api ?: throw CloudAuthException.config()

    fun saveTokens(tokens: TokenSet, email: String) {
        val previous = session
        val next = CloudSession(
            accessToken = tokens.accessToken,
            refreshToken = tokens.refreshToken,
            expiresAt = now() + tokens.expiresIn.coerceAtLeast(60L) * 1000L,
            userId = tokens.userId.ifBlank { previous?.userId.orEmpty() },
            email = email,
        )
        session = next
        store.save(next)
    }

    fun clearLocal() {
        session = null
        store.clear()
    }

    fun needsRefresh(): Boolean {
        val current = session ?: return false
        return needsRefresh(current)
    }

    /**
     * 返回可用的 access_token；过期前 5 分钟内或 force 时用 refresh_token 换新。
     * 单飞：并发调用只会有一次刷新请求，其余等待结果。
     */
    suspend fun freshAccessToken(force: Boolean = false): String {
        val initial = session ?: throw CloudAuthException(AuthErrorKind.SessionExpired, "请先登录")
        if (!force && !needsRefresh(initial)) return initial.accessToken
        return refreshMutex.withLock {
            val latest = session ?: throw CloudAuthException(AuthErrorKind.SessionExpired, "请先登录")
            if (!force && !needsRefresh(latest)) return@withLock latest.accessToken
            val client = api ?: throw CloudAuthException.config()
            val tokens = try {
                client.refresh(latest.refreshToken)
            } catch (e: CloudAuthException) {
                if (e.kind == AuthErrorKind.SessionExpired) {
                    clearLocal()
                }
                throw e
            }
            val next = latest.copy(
                accessToken = tokens.accessToken,
                refreshToken = tokens.refreshToken,
                expiresAt = now() + tokens.expiresIn.coerceAtLeast(60L) * 1000L,
                userId = tokens.userId.ifBlank { latest.userId },
            )
            session = next
            store.save(next)
            next.accessToken
        }
    }

    suspend fun signOutRemote(accessToken: String) {
        runCatching { api?.signOut(accessToken) }
    }

    private fun needsRefresh(session: CloudSession): Boolean =
        session.accessToken.isBlank() || session.expiresAt - now() <= REFRESH_WINDOW_MS

    companion object {
        /** 距过期不足 5 分钟就提前刷新，避免使用中刚好过期 */
        const val REFRESH_WINDOW_MS = 5 * 60_000L
    }
}
