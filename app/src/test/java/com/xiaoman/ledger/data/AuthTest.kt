package com.xiaoman.ledger.data

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

/** 云账号：表单规则、错误分类（说人话）、CloudBase HTTP 接口约定与令牌刷新 */
class AuthTest {
    // ---------------- 表单校验 ----------------

    @Test
    fun emailRule_validatesAndNormalizes() {
        assertEquals("", AuthRules.normalizeEmail("  "))
        assertEquals("name@example.com", AuthRules.normalizeEmail("  Name@Example.COM "))
        assertNotNull(AuthRules.validateEmail(""))
        assertNotNull(AuthRules.validateEmail("not-an-email"))
        assertNotNull(AuthRules.validateEmail("a@b"))
        assertNotNull(AuthRules.validateEmail("a b@c.com"))
        assertEquals(null, AuthRules.validateEmail("name@example.com"))
        assertEquals(null, AuthRules.validateEmail("user.name+tag@sub.example.cn"))
    }

    @Test
    fun passwordRule_enforcesPolicy() {
        assertEquals(null, AuthRules.validatePassword("Abcdef1!"))
        assertEquals(null, AuthRules.validatePassword("Str0ng+P@ssword"))
        assertNotNull(AuthRules.validatePassword("Ab1!")) // 太短
        assertNotNull(AuthRules.validatePassword("Abcdef1! ")) // 含空格
        assertNotNull(AuthRules.validatePassword("abcdefg1!")) // 缺大写
        assertNotNull(AuthRules.validatePassword("ABCDEFG1!")) // 缺小写
        assertNotNull(AuthRules.validatePassword("Abcdefgh!")) // 缺数字
        assertNotNull(AuthRules.validatePassword("Abcdefg1")) // 缺特殊符号
        assertNotNull(AuthRules.validatePassword("A1!" + "a".repeat(70))) // 过长
    }

    @Test
    fun confirmAndCodeRules() {
        assertNotNull(AuthRules.validateConfirm("Abcdef1!", ""))
        assertNotNull(AuthRules.validateConfirm("Abcdef1!", "Abcdef2!"))
        assertEquals(null, AuthRules.validateConfirm("Abcdef1!", "Abcdef1!"))

        assertEquals(null, AuthRules.validateCode(" 123456 "))
        assertNotNull(AuthRules.validateCode(""))
        assertNotNull(AuthRules.validateCode("12345"))
        assertNotNull(AuthRules.validateCode("12345a"))
        assertNotNull(AuthRules.validateCode("1234567"))
    }

    // ---------------- 错误分类：账号不存在 / 密码错误 / 网络 / 过期等分开说人话 ----------------

    @Test
    fun errorMapping_separatesAccountAndPasswordErrors() {
        val notFound = CloudAuthErrors.fromHttp(400, obj("""{"error":"user_not_found"}"""))
        assertEquals(AuthErrorKind.NotRegistered, notFound.kind)
        assertTrue(notFound.message.contains("还没有注册"))

        val wrongPwd = CloudAuthErrors.fromHttp(400, obj("""{"error":"invalid_username_or_password"}"""))
        assertEquals(AuthErrorKind.WrongPassword, wrongPwd.kind)
        assertTrue(wrongPwd.message.contains("邮箱或密码不正确"))

        val exists = CloudAuthErrors.fromHttp(409, obj("""{"error":"already_exists"}"""))
        assertEquals(AuthErrorKind.AlreadyRegistered, exists.kind)
        assertTrue(exists.message.contains("已经注册"))

        // 提示不能只是错误码
        assertFalse(wrongPwd.message.contains("invalid_username_or_password"))
    }

    @Test
    fun errorMapping_verificationAndSessionErrors() {
        assertEquals(
            AuthErrorKind.InvalidCode,
            CloudAuthErrors.fromHttp(400, obj("""{"error":"invalid_verification_code"}""")).kind,
        )
        assertEquals(
            AuthErrorKind.CodeExpired,
            CloudAuthErrors.fromHttp(400, obj("""{"code":"verification_code_expired","message":"code expired"}""")).kind,
        )
        assertEquals(
            AuthErrorKind.RateLimited,
            CloudAuthErrors.fromHttp(429, obj("""{"error":"too_many_requests"}""")).kind,
        )
        assertEquals(
            AuthErrorKind.SessionExpired,
            CloudAuthErrors.fromHttp(401, obj("""{"error":"invalid_token"}""")).kind,
        )
        assertEquals(
            AuthErrorKind.SessionExpired,
            CloudAuthErrors.fromHttp(400, obj("""{"error":"invalid_refresh_token"}""")).kind,
        )
        assertEquals(
            AuthErrorKind.LoginDisabled,
            CloudAuthErrors.fromHttp(403, obj("""{"error":"provider_not_enabled"}""")).kind,
        )
        val emailProviderMissing = CloudAuthErrors.fromHttp(
            404,
            obj("""{"error":"not_found","error_description":"provider email not found"}"""),
        )
        assertEquals(AuthErrorKind.LoginDisabled, emailProviderMissing.kind)
        assertTrue(emailProviderMissing.message.contains("邮箱登录"))
        assertEquals(
            AuthErrorKind.Server,
            CloudAuthErrors.fromHttp(503, obj("{}")).kind,
        )
    }

    @Test
    fun errorMapping_invalidInputMentionsPasswordPolicy() {
        val e = CloudAuthErrors.fromHttp(400, obj("""{"error":"invalid_password","message":"password is too weak"}"""))
        assertEquals(AuthErrorKind.InvalidInput, e.kind)
        assertTrue(e.message.contains("密码"))
        assertTrue(e.message.contains("特殊符号"))
    }

    // ---------------- CloudBase HTTP 接口约定（假 Transport） ----------------

    @Test
    fun signIn_postsEmailAsUsernameOverHttps() = runBlocking {
        val transport = FakeTransport { req ->
            when (req.url) {
                "https://env-test.api.tcloudbasegateway.com/auth/v1/signin" ->
                    HttpResult(200, """{"access_token":"at_1","refresh_token":"rt_1","expires_in":7200,"sub":"u_1"}""")
                else -> HttpResult(404, """{"error":"not_found"}""")
            }
        }
        val api = CloudBaseAuthApi("https://env-test.api.tcloudbasegateway.com", "env-test", "qz_device", transport)
        val tokens = api.signIn("name@example.com", "Str0ng+P@ss")
        assertEquals("at_1", tokens.accessToken)
        assertEquals("rt_1", tokens.refreshToken)
        assertEquals(7200L, tokens.expiresIn)
        assertEquals("u_1", tokens.userId)

        val req = transport.requests.single()
        assertEquals("POST", req.method)
        assertEquals("application/json", req.headers["Content-Type"])
        assertEquals("qz_device", req.headers["x-device-id"])
        assertEquals(null, req.headers["Authorization"])
        val body = Json.parseToJsonElement(req.body!!).jsonObject
        assertEquals("name@example.com", body["username"].toString().trim('"'))
        assertEquals("Str0ng+P@ss", body["password"].toString().trim('"'))
    }

    @Test
    fun signIn_mapsApiErrorsToHumanMessage() = runBlocking {
        val transport = FakeTransport {
            HttpResult(400, """{"error":"invalid_username_or_password","error_description":"bad"}""")
        }
        val api = CloudBaseAuthApi("https://env-test.api.tcloudbasegateway.com", "env-test", "d", transport)
        try {
            api.signIn("name@example.com", "wrong-pass1!")
            fail("expected CloudAuthException")
        } catch (e: CloudAuthException) {
            assertEquals(AuthErrorKind.WrongPassword, e.kind)
            assertTrue(e.message.contains("邮箱或密码不正确"))
        }
    }

    @Test
    fun networkFailure_isReportedAsOfflineFriendlyError() = runBlocking {
        val transport = FakeTransport { throw CloudAuthException.network() }
        val api = CloudBaseAuthApi("https://env-test.api.tcloudbasegateway.com", "env-test", "d", transport)
        try {
            api.signIn("name@example.com", "Str0ng+P@ss")
            fail("expected CloudAuthException")
        } catch (e: CloudAuthException) {
            assertEquals(AuthErrorKind.Network, e.kind)
            assertTrue(e.message.contains("网络"))
            assertTrue(e.message.contains("离线"))
        }
    }

    @Test
    fun signUp_verifyThenCreateAccount() = runBlocking {
        val transport = FakeTransport { req ->
            val path = req.url.substringAfter(".com")
            when (path) {
                "/auth/v1/verification" -> HttpResult(200, """{"verification_id":"vid_1","is_user":false}""")
                "/auth/v1/verification/verify" -> HttpResult(200, """{"verification_token":"vt_1"}""")
                "/auth/v1/signup" -> HttpResult(200, """{"access_token":"at_2","refresh_token":"rt_2","expires_in":7200,"sub":"u_2"}""")
                else -> HttpResult(404, "{}")
            }
        }
        val api = CloudBaseAuthApi("https://env-test.api.tcloudbasegateway.com", "env-test", "d", transport)
        val challenge = api.sendVerificationCode("name@example.com", usage = "email", target = "ANY")
        assertEquals("vid_1", challenge.id)
        assertEquals(false, challenge.isRegistered)
        val vt = api.verifyCode(challenge.id, "123456")
        assertEquals("vt_1", vt)
        val tokens = api.signUp("name@example.com", vt, "Str0ng+P@ss")
        assertEquals("u_2", tokens.userId)

        assertEquals(3, transport.requests.size)
        val verifyBody = Json.parseToJsonElement(transport.requests[1].body!!).jsonObject
        assertEquals("vid_1", verifyBody["verification_id"].toString().trim('"'))
        assertEquals("123456", verifyBody["verification_code"].toString().trim('"'))
        val signupBody = Json.parseToJsonElement(transport.requests[2].body!!).jsonObject
        assertEquals("vt_1", signupBody["verification_token"].toString().trim('"'))
        assertEquals("Str0ng+P@ss", signupBody["password"].toString().trim('"'))
    }

    @Test
    fun refresh_usesRefreshTokenGrant_andInvalidTokenMeansSessionExpired() = runBlocking {
        val ok = FakeTransport { req ->
            if (req.url.endsWith("/auth/v1/token")) {
                HttpResult(200, """{"access_token":"at_new","refresh_token":"rt_new","expires_in":7200,"sub":"u_1"}""")
            } else HttpResult(404, "{}")
        }
        val api = CloudBaseAuthApi("https://env-test.api.tcloudbasegateway.com", "env-test", "d", ok)
        val tokens = api.refresh("rt_old")
        assertEquals("at_new", tokens.accessToken)
        assertEquals("rt_new", tokens.refreshToken)
        val refreshReq = ok.requests.single()
        assertEquals(null, refreshReq.headers["Authorization"])
        val body = Json.parseToJsonElement(refreshReq.body!!).jsonObject
        assertEquals("refresh_token", body["grant_type"].toString().trim('"'))
        assertEquals("rt_old", body["refresh_token"].toString().trim('"'))
        assertEquals("env-test", body["client_id"].toString().trim('"'))

        val revoked = FakeTransport { HttpResult(401, """{"error":"invalid_refresh_token"}""") }
        val api2 = CloudBaseAuthApi("https://env-test.api.tcloudbasegateway.com", "env-test", "d", revoked)
        try {
            api2.refresh("rt_dead")
            fail("expected SessionExpired")
        } catch (e: CloudAuthException) {
            assertEquals(AuthErrorKind.SessionExpired, e.kind)
            assertTrue(e.message.contains("登录已过期"))
        }
    }

    @Test
    fun refresh_keepsSessionOnTemporaryServerFailure() = runBlocking {
        val busy = FakeTransport { HttpResult(503, """{"error":"service_unavailable"}""") }
        val api = CloudBaseAuthApi("https://env-test.api.tcloudbasegateway.com", "env-test", "d", busy)
        try {
            api.refresh("rt_ok")
            fail("expected exception")
        } catch (e: CloudAuthException) {
            // 服务暂时不可用不等于登录失效：不能用 SessionExpired，否则会误把用户踢回登录页
            assertEquals(AuthErrorKind.Server, e.kind)
        }
    }

    @Test
    fun refresh_treatsMalformedTokenGatewayErrorAsSessionExpired() = runBlocking {
        // CloudBase 对损坏 / 已撤销的 refresh_token 可能返回 500 + invalid token header：必须视为登录过期
        val broken = FakeTransport {
            HttpResult(500, """{"error":"unknown","error_code":2,"error_description":"invalid token header"}""")
        }
        val api = CloudBaseAuthApi("https://env-test.api.tcloudbasegateway.com", "env-test", "d", broken)
        try {
            api.refresh("broken.refresh.token")
            fail("expected SessionExpired")
        } catch (e: CloudAuthException) {
            assertEquals(AuthErrorKind.SessionExpired, e.kind)
            assertTrue(e.message.contains("登录已过期"))
        }
    }

    @Test
    fun resetPassword_postsNewPasswordWithVerificationToken() = runBlocking {
        val transport = FakeTransport { HttpResult(200, "{}") }
        val api = CloudBaseAuthApi("https://env-test.api.tcloudbasegateway.com", "env-test", "d", transport)
        api.resetPassword("name@example.com", "vt_reset", "N3w+Password")
        val req = transport.requests.single()
        assertTrue(req.url.endsWith("/auth/v1/reset"))
        val body = Json.parseToJsonElement(req.body!!).jsonObject
        assertEquals("name@example.com", body["email"].toString().trim('"'))
        assertEquals("vt_reset", body["verification_token"].toString().trim('"'))
        assertEquals("N3w+Password", body["new_password"].toString().trim('"'))
    }

    @Test
    fun signOut_sendsBearerTokenToSignoutEndpoint() = runBlocking {
        val transport = FakeTransport { HttpResult(200, "{}") }
        val api = CloudBaseAuthApi("https://env-test.api.tcloudbasegateway.com", "env-test", "d", transport)
        api.signOut("at_1")
        val req = transport.requests.single()
        assertTrue(req.url.endsWith("/auth/v1/user/signout"))
        assertEquals("Bearer at_1", req.headers["Authorization"])
    }

    // ---------------- 现有本地账本的分档存储（第二步云同步沿用，保持通过） ----------------

    @Test
    fun scopedLedgerFilesAreIsolated() {
        val dir = tempDir()
        try {
            val guest = createDefaultData().copy(budgets = listOf(Budget("cat_food", 100_00L)))
            val alice = createDefaultData().copy(budgets = listOf(Budget("cat_food", 200_00L)))
            val bob = createDefaultData().copy(budgets = listOf(Budget("cat_food", 300_00L)))
            LedgerStore.saveIn(dir, guest)
            LedgerStore.saveIn(dir, alice, "u_alice")
            LedgerStore.saveIn(dir, alice.copy(budgets = listOf(Budget("cat_food", 201_00L))), "u_alice")
            LedgerStore.saveIn(dir, bob, "u_bob")

            assertEquals(100_00L, (LedgerStore.loadIn(dir) as LedgerStore.LoadResult.Ok).data.budgets.first().amount)
            assertEquals(201_00L, (LedgerStore.loadIn(dir, "u_alice") as LedgerStore.LoadResult.Ok).data.budgets.first().amount)
            assertEquals(300_00L, (LedgerStore.loadIn(dir, "u_bob") as LedgerStore.LoadResult.Ok).data.budgets.first().amount)
            assertTrue(File(dir, "ledger_u_alice.json").exists())
            assertTrue(File(dir, "ledger_u_alice.json.bak").exists())
            assertFalse(File(dir, "ledger_u_alice.json.tmp").exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    // ---------------- 账号安全：改密码 / 注销账号接口约定 ----------------

    @Test
    fun accountSecurity_reauthenticateChangePasswordAndDeleteMe() = runBlocking {
        val transport = FakeTransport { req ->
            val path = req.url.substringAfter(".com")
            when {
                path == "/auth/v1/user/reauthenticate" -> HttpResult(200, "{}")
                path == "/auth/v1/user/password" -> HttpResult(200, "{}")
                path.startsWith("/auth/v1/user/me?verify_code=") -> HttpResult(200, "{}")
                else -> HttpResult(404, """{"error":"not_found"}""")
            }
        }
        val api = CloudBaseAuthApi("https://env-test.api.tcloudbasegateway.com", "env-test", "qz_dev", transport)
        api.reauthenticate("tok", "email_code")
        api.changePassword("tok", "OldPass1!", "NewPass1!", "NewPass1!", " 123456 ")
        api.deleteMe("tok", "654321")

        val r1 = transport.requests[0]
        assertEquals("POST", r1.method)
        assertEquals("/auth/v1/user/reauthenticate", r1.url.substringAfter(".com"))
        assertEquals("Bearer tok", r1.headers["Authorization"])
        assertEquals("email_code", obj(r1.body!!)["verify_opt"].toString().trim('"'))

        val r2 = transport.requests[1]
        assertEquals("PATCH", r2.method)
        assertEquals("/auth/v1/user/password", r2.url.substringAfter(".com"))
        assertEquals("Bearer tok", r2.headers["Authorization"])
        val b2 = obj(r2.body!!)
        assertEquals("OldPass1!", b2["old_password"].toString().trim('"'))
        assertEquals("NewPass1!", b2["new_password"].toString().trim('"'))
        assertEquals("NewPass1!", b2["confirm_password"].toString().trim('"'))
        assertEquals("123456", b2["verify_code"].toString().trim('"'))

        val r3 = transport.requests[2]
        assertEquals("DELETE", r3.method)
        assertTrue(r3.url.endsWith("/auth/v1/user/me?verify_code=654321"))
        assertEquals("Bearer tok", r3.headers["Authorization"])
        assertEquals(null, r3.body)
    }

    @Test
    fun accountSecurity_mapsBadVerifyCodeAndWrongOldPassword() {
        val badCode = CloudAuthErrors.fromHttp(
            403,
            obj("""{"error":"permission_denied","error_code":7,"error_description":"bad verify code"}"""),
        )
        assertEquals(AuthErrorKind.InvalidCode, badCode.kind)
        assertTrue(badCode.message.contains("验证码"))

        val expiredCode = CloudAuthErrors.fromHttp(400, obj("""{"error":"verify_code","error_description":"verify code expired"}"""))
        assertEquals(AuthErrorKind.CodeExpired, expiredCode.kind)

        val wrongOld = CloudAuthErrors.fromHttp(
            400,
            obj("""{"error":"invalid_password","error_description":"old password is incorrect"}"""),
        )
        assertEquals(AuthErrorKind.WrongPassword, wrongOld.kind)
    }

    // ---------------- 辅助 ----------------

    private data class RecordedRequest(
        val method: String,
        val url: String,
        val headers: Map<String, String>,
        val body: String?,
    )

    private class FakeTransport(
        private val handler: suspend (RecordedRequest) -> HttpResult,
    ) : HttpTransport {
        val requests = mutableListOf<RecordedRequest>()
        override suspend fun request(
            method: String,
            url: String,
            headers: Map<String, String>,
            body: String?,
        ): HttpResult {
            val req = RecordedRequest(method, url, headers, body)
            requests.add(req)
            return handler(req)
        }
    }

    private fun obj(raw: String): JsonObject = Json.parseToJsonElement(raw).jsonObject

    private fun tempDir(): File = java.nio.file.Files.createTempDirectory("qz-auth-test").toFile()
}
