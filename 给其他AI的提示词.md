# 给其他 AI 软件用的提示词（青账：改完直接发版到 GitHub）

复制下面整段（替换 `你的GitHub令牌`）发给其他 AI 软件即可。也可以只说「按《给其他AI的提示词.md》走」。

---

项目在 `C:\Users\Lenovo\Documents\Qoder\2026-10-27\40fd27e5\native-android`（Android Kotlin + Jetpack Compose 应用「青账」）。请完成我提出的代码改动，然后**直接把新版本发布到 GitHub**，不要停在本地。

## 发布流程（按顺序执行）

1. **升版本号**：改 `app/build.gradle.kts` 中的
   - `versionCode`：当前值 +1（必须严格递增，它是 GitHub Release 的 tag）
   - `versionName`：补丁号 +1，格式保持 `"2.8.xx-native"`
2. **跑单测并编译 Release**（项目根目录，PowerShell 或 Git Bash 都行）：
   ```powershell
   .\gradlew testDebugUnitTest assembleRelease
   ```
   若 gradle 因环境变量报错，用干净环境跑（Git Bash）：
   ```bash
   env -i PATH="/c/Users/Lenovo/.jdks/ms-21.0.11/bin:/usr/bin:/bin:/c/Windows/System32:/c/Windows" JAVA_HOME="C:/Users/Lenovo/.jdks/ms-21.0.11" HOME="C:/Users/Lenovo" USERPROFILE="C:/Users/Lenovo" ./gradlew testDebugUnitTest assembleRelease
   ```
   产物：`app/build/outputs/apk/release/app-release.apk`，复制为 `dist-apk/青账-v<versionCode>-native.apk`，并删除 dist-apk 里旧版本的 apk。
3. **上传到 GitHub Release**（仓库 `hello199-bye/qingzhang-update`，Public）：
   - 环境变量（每个新 shell 都要设）：
     ```powershell
     $env:GH_TOKEN="你的GitHub令牌"
     $env:HTTPS_PROXY="http://127.0.0.1:7897"
     $env:HTTP_PROXY="http://127.0.0.1:7897"
     ```
     `gh` 不读 Windows 系统代理，必须靠这两个环境变量；代理没开时试着去掉代理直连，哪个通用哪个。**不要用 `gh auth login`（网页/device code 登录在这台机器上会超时卡死），只走 `GH_TOKEN`。**
   - 先删掉仓库上**当前最新的旧 Release**（避免 GitHub 边缘缓存让 App 拿到旧 tag），**永远保留 tag `270` 不删**：
     ```powershell
     gh release list --repo hello199-bye/qingzhang-update
     gh release delete <旧tag> --repo hello199-bye/qingzhang-update --yes --cleanup-tag
     ```
   - 再创建新 Release（tag 用 versionCode 数字，APK 显示名用 `qingzhang-v<versionCode>.apk`）：
     ```powershell
     gh release create <versionCode> "dist-apk\青账-v<versionCode>-native.apk#qingzhang-v<versionCode>.apk" --repo hello199-bye/qingzhang-update --title "青账 <versionName> (v<versionCode>)" --notes "本次更新说明"
     ```
   - 更新说明用本次改动摘要（可写入 `dist-apk/_release_notes.md` 用 `--notes-file`，传完删除）。
4. **验证**：
   - `curl -s -H "Accept: application/vnd.github+json" https://api.github.com/repos/hello199-bye/qingzhang-update/releases/latest` 应返回新 tag（若首次返回旧 tag，等几秒重试，GitHub CDN 有短暂缓存）
   - 资产 `state` 为 `uploaded`、`size` 与本地 apk 字节数一致
5. **收尾**：把 `发版与更新指南.md` 第 8 行的「本地当前 App 版本 / 仓库最新 Release」更新为最新状态；清理 dist-apk 下临时截图和 `_release_notes.md`。

## 重要规则

- 仓库 `hello199-bye/qingzhang-update` 只放 Release，**不要动代码和源码**；不要删 tag `270`。
- 不要改 `gradle.properties` 里的 `updateRepo=hello199-bye/qingzhang-update`（App 内置更新源）。
- 如果编译或上传失败，把真实报错原样告诉我，不要谎报成功。
- 更详细的项目背景见项目根目录 `发版与更新指南.md`。

---
