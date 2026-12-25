package com.xiaoman.ledger

import android.annotation.SuppressLint
import android.graphics.Color
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xiaoman.ledger.data.AuthState
import com.xiaoman.ledger.data.LedgerViewModel
import com.xiaoman.ledger.ui.AppRoot
import com.xiaoman.ledger.ui.AppShortcuts
import com.xiaoman.ledger.ui.AuthRootScreen
import com.xiaoman.ledger.ui.QzMotion
import kotlinx.coroutines.delay
import java.io.ByteArrayInputStream
import java.util.concurrent.atomic.AtomicBoolean

class MainActivity : ComponentActivity() {
    private val vm: LedgerViewModel by viewModels()
    /** 桌面快捷方式带来的动作，交给 AppRoot 消费后清空 */
    private val shortcutAction = mutableStateOf<String?>(null)
    /** 首屏就绪后结束系统启动画面，让图标平滑过渡到首页 */
    private val splashDone = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        splash.setKeepOnScreenCondition { !splashDone.value }
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        hideSystemNavigationBar()
        if (savedInstanceState == null) handleShortcut(intent)
        android.util.Log.i("QzBoot", "onCreate begin +${android.os.SystemClock.uptimeMillis() - android.os.Process.getStartUptimeMillis()}ms")
        // 已存在账本时立刻在后台开始读取，与首帧组合并行，不必等组合里的 LaunchedEffect 才启动
        if (vm.storeExists() || vm.prefs.legacyMigrationDone) vm.initialize(null)
        setContent {
            val hydrated by vm.hydrated.collectAsStateWithLifecycle()
            val authState by vm.authState.collectAsStateWithLifecycle()
            val alreadyInitialized = remember { vm.storeExists() || vm.prefs.legacyMigrationDone }
            val action by shortcutAction
            // 数据就绪（或需要进入迁移页）后收起系统启动画面
            LaunchedEffect(hydrated, alreadyInitialized) {
                if (hydrated || !alreadyInitialized) {
                    android.util.Log.i("QzBoot", "hydrated=$hydrated +${android.os.SystemClock.uptimeMillis() - android.os.Process.getStartUptimeMillis()}ms")
                    // 有账本时等首页第一帧真正画完再收起系统启动画面，保证启动画面退场时背后已有内容
                    if (hydrated) androidx.compose.runtime.withFrameNanos { }
                    splashDone.value = true
                    android.util.Log.i("QzBoot", "splashDone +${android.os.SystemClock.uptimeMillis() - android.os.Process.getStartUptimeMillis()}ms")
                }
            }
            when {
                hydrated -> RootFade {
                    if (authState is AuthState.SignedOut) {
                        AuthRootScreen(vm = vm)
                    } else {
                        AppRoot(
                            vm = vm,
                            shortcutAction = action,
                            onShortcutConsumed = { shortcutAction.value = null },
                        )
                    }
                }
                alreadyInitialized -> {
                    LaunchedEffect(Unit) { vm.initialize(null) }
                    BrandSplash("正在打开账本…")
                }
                else -> LegacyMigrationView(onFinish = { raw -> vm.initialize(raw) })
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShortcut(intent)
    }

    /** 只识别桌面长按图标的快捷方式动作；处理完把 intent 的 action 改回 MAIN，避免重建时重复触发 */
    private fun handleShortcut(intent: Intent?) {
        val action = AppShortcuts.actionOf(intent?.action) ?: return
        shortcutAction.value = action
        runCatching { intent?.action = Intent.ACTION_MAIN }
    }

    override fun onResume() {
        super.onResume()
        hideSystemNavigationBar()
        vm.settleRecurring()
        // 回到前台检查云端令牌：临近过期或上次离线未刷新时自动刷新一次
        vm.onAppForeground()
    }

    override fun onStop() {
        super.onStop()
        // 进入后台就把防抖窗口内还没落盘的账本写掉，避免随后被划掉/被杀进程时丢掉最后一笔
        vm.flushPending()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemNavigationBar()
    }

    /** 隐藏屏幕底部的系统手势小白条：只作用于本应用窗口，从底部边缘上滑仍可临时唤出 */
    private fun hideSystemNavigationBar() {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.navigationBars())
    }
}

/** 启动画面 → 首页的平滑过渡：轻微缩放淡入（尊重系统动画缩放） */
@Composable
private fun RootFade(content: @Composable () -> Unit) {
    val motion = com.xiaoman.ledger.ui.LocalMotionEnabled.current
    var shown by remember { mutableStateOf(!motion) }
    LaunchedEffect(Unit) { shown = true }
    val p by animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = tween(if (motion) 240 else 0, easing = QzMotion.EaseEmphasized),
        label = "root-fade",
    )
    Box(Modifier.fillMaxSize().graphicsLayer {
        alpha = p
        val s = 0.985f + 0.015f * p
        scaleX = s
        scaleY = s
    }) { content() }
}

@Composable
private fun BrandSplash(hint: String) {
    val motion = com.xiaoman.ledger.ui.LocalMotionEnabled.current
    val appear = remember { Animatable(if (motion) 0.86f else 1f) }
    LaunchedEffect(Unit) {
        if (motion) {
            appear.animateTo(1f, tween(280, easing = QzMotion.EaseEmphasized))
        } else {
            appear.snapTo(1f)
        }
    }
    Box(Modifier.fillMaxSize().background(ComposeColor(0xFFF1F2EF))) {
        Column(
            modifier = Modifier.align(Alignment.Center).graphicsLayer {
                alpha = ((appear.value - 0.86f) / 0.14f).coerceIn(0f, 1f)
                scaleX = appear.value
                scaleY = appear.value
            },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier.size(72.dp).clip(CircleShape).background(ComposeColor(0xFF1D1E1B)),
                contentAlignment = Alignment.Center,
            ) {
                Text("青", color = ComposeColor(0xFFDDFF72), fontSize = 30.sp, fontWeight = FontWeight.Bold)
            }
            Box(Modifier.padding(top = 16.dp)) {
                Text("青账", color = ComposeColor(0xFF20211F), fontSize = 24.sp, fontWeight = FontWeight.Bold)
            }
            Box(Modifier.padding(top = 6.dp)) {
                Text(hint, color = ComposeColor(0xFF68655C), fontSize = 13.sp)
            }
        }
    }
}

/**
 * 首次启动原生版时，用隐藏 WebView 读取旧版（Capacitor）留在本机 WebView IndexedDB / localStorage 里的账本。
 * 旧版账本挂在 https://localhost 这个源下面，所以迁移页也从同一个源加载（请求由本地 asset 直接响应，
 * 不会真的访问网络），迁移完成后写入原生账本；旧版本没装过或读取失败时回退为空账本。
 */
@SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
@Composable
private fun LegacyMigrationView(onFinish: (String?) -> Unit) {
    val finished = remember { AtomicBoolean(false) }
    val latestOnFinish by rememberUpdatedState(onFinish)
    val pendingJson = remember { arrayOfNulls<String>(1) }
    val handler = remember { Handler(Looper.getMainLooper()) }

    fun finishOnce(raw: String?) {
        if (finished.compareAndSet(false, true)) latestOnFinish(raw)
    }

    LaunchedEffect(Unit) {
        delay(2800)
        finishOnce(pendingJson[0])
    }

    Box(Modifier.fillMaxSize().background(ComposeColor(0xFFF1F2EF))) {
        // 隐藏 WebView：只负责读取旧数据，不参与界面展示
        AndroidView(
            modifier = Modifier.size(1.dp),
            factory = { ctx ->
                WebView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(1, 1)
                    setBackgroundColor(Color.TRANSPARENT)
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.allowFileAccess = false
                    webViewClient = object : WebViewClient() {
                        override fun shouldInterceptRequest(
                            view: WebView?,
                            request: WebResourceRequest?,
                        ): WebResourceResponse? {
                            val url = request?.url?.toString() ?: return emptyResponse()
                            if (url.startsWith("https://localhost/__migrate") || url.startsWith("http://localhost/__migrate")) {
                                return WebResourceResponse("text/html", "utf-8", ctx.assets.open("migrate.html"))
                            }
                            return emptyResponse()
                        }
                    }
                    addJavascriptInterface(
                        object {
                            @JavascriptInterface
                            fun onResult(json: String?) {
                                pendingJson[0] = json
                            }

                            @JavascriptInterface
                            fun onDone() {
                                handler.post { finishOnce(pendingJson[0]) }
                            }
                        },
                        "QZNative",
                    )
                    loadUrl("https://localhost/__migrate.html")
                }
            },
        )
        BrandSplash("正在迁移旧版账本…")
    }
}

private fun emptyResponse(): WebResourceResponse =
    WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
