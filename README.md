# AriaFlow — Android 多线程下载器 (Miuix UI/UX)

基于 **Jetpack Compose + Miuix (`0.9.4`) + OkHttp** 构建的 Android 多线程分段下载应用，默认使用 `aria2/1.37.0` User-Agent，支持输入 URL 下载、动态调整线程数、断点续传与实时分片监控。

## 核心特性

- **默认 aria2 User-Agent**：默认请求头为 `aria2/1.37.0`，支持在设置与新建任务窗口中切换预设（`aria2/1.37.0`、`aria2/1.36.0`、`Chrome`、`curl`）或自定义 UA。
- **可调多线程分段下载（1 - 32 线程）**：
  - 使用 `Range: bytes=0-0` 探测文件大小、`Content-Disposition`（支持 RFC 5987 UTF-8 文件名）与断点续传能力。
  - 通过 `RandomAccessFile` 随机偏移写入实现高并发分段下载，已将 OkHttp `Dispatcher.maxRequestsPerHost` 提升至 `64`，避免默认 5 连接瓶颈。
  - 支持对未完成任务动态调整线程数（增大线程数时自动对剩余大块分片进行二次拆分）。
  - 服务器不支持 `Range` 时自动平滑降级为单流下载。
- **持久化断点续传 & 后台前台服务**：
  - 实时持久化各分片进度至 JSON，暂停或应用重启后可精确续传。
  - 下载时自动启动 `ForegroundService` (`dataSync`) 保活并展示实时总速度通知；完成后自动同步导出至系统 `Download/AriaFlow`。
- **原生 Miuix (HyperOS) UI/UX**：
  - 采用官方 `top.yukonga.miuix.kmp:miuix-ui-android:0.9.4`、`miuix-preference-android` 与 `miuix-icons-android`。
  - 折叠大标题 `TopAppBar` + 弹性越界滚动 `overScrollVertical` + 底部 `NavigationBar` + `OverlayBottomSheet` + `OverlayDialog` + `SliderPreference` / `OverlayDropdownPreference` / `SwitchPreference`。
  - 支持浅色、深色、跟随系统与 Monet 动态取色，支持从浏览器直接分享 URL 至本应用。

## 构建与测试

```bash
# 运行单元测试（包含本地 HTTP Server 实测 8 线程下载、aria2 UA 校验、断点续传与降级测试）
./gradlew :app:testDebugUnitTest

# 构建 Debug APK
./gradlew :app:assembleDebug
```

编译产物位于：`app/build/outputs/apk/debug/app-debug.apk`
