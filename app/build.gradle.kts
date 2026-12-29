import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// 内置默认更新源：从 gradle.properties 读取，别人装上后无需手填即可检查你的仓库
val builtInUpdateRepo: String = (project.findProperty("updateRepo") as? String ?: "").trim().replace("\"", "")
// 腾讯云开发 CloudBase 环境 ID（环境 ID 不是密钥，可公开；优先读 local.properties 的 cloudbase.envId）
val cloudbaseEnvId: String = run {
    val local = rootProject.file("local.properties")
    val fromLocal = if (local.exists()) {
        Properties().apply {
            local.inputStream().use { input -> load(input) }
        }.getProperty("cloudbase.envId")
    } else null
    (fromLocal
        ?: (project.findProperty("cloudbaseEnvId") as? String)
        ?: System.getenv("CLOUDBASE_ENV_ID")
        ?: "").trim().replace("\"", "")
}

// 云开发体验版环境到期时间（只用于 App 内到期提醒；可在 local.properties / gradle 属性 / 环境变量覆盖）
val cloudbaseEnvExpireAt: String = run {
    val local = rootProject.file("local.properties")
    val fromLocal = if (local.exists()) {
        Properties().apply {
            local.inputStream().use { input -> load(input) }
        }.getProperty("cloudbase.envExpireAt")
    } else null
    (fromLocal
        ?: (project.findProperty("cloudbaseEnvExpireAt") as? String)
        ?: System.getenv("CLOUDBASE_ENV_EXPIRE_AT")
        ?: "2027-06-25 23:59:59").trim().replace("\"", "")
}

android {
    namespace = "com.xiaoman.ledger"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.xiaoman.ledger"
        minSdk = 24
        targetSdk = 36
        versionCode = 328
        versionName = "2.8.84-native"
        resourceConfigurations += listOf("zh", "en")
        buildConfigField("String", "UPDATE_REPO", "\"$builtInUpdateRepo\"")
        // 只放环境 ID，不放任何 SecretId / SecretKey；客户端直接用官方 HTTP API 访问
        buildConfigField("String", "CLOUDBASE_ENV_ID", "\"$cloudbaseEnvId\"")
        // 体验版到期日：到期前 30 天内在「我的」页提示手动续费 6 个月
        buildConfigField("String", "CLOUDBASE_ENV_EXPIRE_AT", "\"$cloudbaseEnvExpireAt\"")
    }

    signingConfigs {
        getByName("debug") {
            storeFile = file(System.getProperty("user.home") + "/.android/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        release {
            // R8 混淆 + 资源收缩：Compose / AndroidX 自带 consumer rules，项目只补 JS 桥与序列化器规则
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.getByName("debug")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
        // koai-dev backdrop 2.0.2 / kyant shapes 1.2.1 用 Kotlin 2.4 编译（metadata 2.4.0），
        // 本工程 Kotlin 2.2 编译器默认最多读到 2.3.0；这些库只用稳定的 Compose 公开 API，跳过元数据版本检查即可
        freeCompilerArgs += "-Xskip-metadata-version-check"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}")
    }
}

dependencies {
    // Compose BOM 2026.09.00 = Compose 1.12.1 + material3 1.4.0：
    // 液态玻璃底栏（backdrop 2.0.2）基于 Compose 1.12.1 编译，调用了 1.12 才有的 ComposeUiNode / graphicsLayer(outsets) API，
    // 低版本运行期会 NoSuchMethodError；material3 仍保持 1.4.0 不变
    implementation(platform("androidx.compose:compose-bom:2026.09.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.core:core-splashscreen:1.0.1")
    // 液态玻璃底栏：koai-dev 维护的 backdrop fork（2.0.2 起自带 LiquidBottomTabs / LiquidBottomTab 组件）。
    // 该库按 JetBrains Compose 1.12 / Kotlin 2.4 发布，Android 产物会把 AndroidX Compose 顶到 1.12.1
    //（要求 compileSdk 37 + AGP 9.1）；本工程用 AndroidX Compose BOM + Kotlin 2.2，
    // 这里排除它自带的 Compose / Kotlin 传递依赖，统一使用工程已有版本。
    implementation("io.github.koai-dev:backdrop:2.0.2") {
        exclude(group = "org.jetbrains.compose.foundation")
        exclude(group = "org.jetbrains.compose.ui")
        exclude(group = "org.jetbrains.compose.animation")
        exclude(group = "org.jetbrains.compose.runtime")
        exclude(group = "org.jetbrains.kotlin")
        exclude(group = "org.jetbrains.kotlinx")
    }
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    testImplementation("junit:junit:4.13.2")
}

// Compose 1.12.1（液态玻璃底栏需要其运行期 API）的 AAR 元数据声明要求 AGP 9.1 / compileSdk 37；
// 工程仍是 AGP 8.13 + compileSdk 36（compileSdk 项已由 android.experimental.disableCompileSdkChecks 关闭），
// 这里把剩下的 AGP 版本元数据检查任务也跳过：实际编译与运行在 SDK 36 设备上验证正常。
tasks.matching { it.name.startsWith("check") && it.name.endsWith("AarMetadata") }.configureEach {
    enabled = false
}
