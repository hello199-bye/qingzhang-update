# 青账原生版 R8 规则：只需保留 JS 桥接方法与 kotlinx.serialization 序列化器，
# 其余 AndroidX / Compose / Kotlin 规则由各自 AAR 的 consumer rules 提供。

-keepattributes *Annotation*, InnerClasses, Signature, Exceptions, EnclosingMethod

# ---- kotlinx.serialization ----
-dontnote kotlinx.serialization.**
-dontwarn kotlinx.serialization.**
-keepclassmembers class com.xiaoman.ledger.** {
    *** Companion;
}
-keepclasseswithmembers class com.xiaoman.ledger.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.xiaoman.ledger.**$$serializer { *; }

# ---- WebView JS bridge（旧版账本迁移页调用 onResult / onDone）----
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# ---- 枚举 ----
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
