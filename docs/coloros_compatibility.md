# ColorOS / Android 16 兼容性调研（Phase 0）

> 调研日期：2026-12-21。范围：Android 16（API 36 / 36.1）与 ColorOS 15/16，面向“内部音频实时字幕 + 视频文件字幕翻译”Android App。
> 标记：**[官方]** = Android 官方文档/API 参考；**[第三方]** = 非 OPPO 官方来源，路径/结论可能随版本变化；**[待验证]** = 推断或未找到官方依据，必须真机验证。
> 本文是工程实现输入，不代表所有 ColorOS 机型行为一致。

## 0. 结论摘要（TL;DR）

- 内录走 `MediaProjection` + `AudioPlaybackCapture`（API 29+）：`RECORD_AUDIO` + 每次会话用户同意 + `mediaProjection` 前台服务；Android 14+ 必须“先拿到同意 → 再 `startForeground(mediaProjection)` → 再 `getMediaProjection()`”，顺序错误抛 `SecurityException`。[官方]
- 纯音频内录不需要 `VirtualDisplay`，但必须 `registerCallback` 并在 `onStop()` 停掉 `AudioRecord`；若创建 `VirtualDisplay`，Android 14+ 必须先 `registerCallback`，且每个 `MediaProjection` 只能 `createVirtualDisplay` 一次。[官方]
- 单应用共享是否限制音频：API 34–36 官方文档未说明；`AudioPlaybackCapture` 明确按 usage/UID/capture policy 混音捕获。建议用 `createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())` 请求整屏捕获（OEM 可覆盖），不要假设“单应用共享 = 只录该 App 音频”。[官方 + 待验证]
- 只能录到 `USAGE_MEDIA` / `USAGE_GAME` / `USAGE_UNKNOWN` 且 capture policy 为 `ALLOW_CAPTURE_BY_ALL` 的 App；通话/通知/导航/助手/已 opt-out/工作资料/多数 DRM 流媒体只会得到静音或无法捕获。工程上需实现静音检测（`isClientSilenced()` + RMS）与麦克风回退。[官方]
- Android 15 QPR1+/16：`MediaProjection` 会话在锁屏时自动停止，状态栏有可点击停止的 projection chip；纯音频会话是否同样触发需真机验证。Android 14 起每次会话都要重新弹同意，旧 token / result Intent 不可复用。[官方 + 待验证]
- Overlay：`SYSTEM_ALERT_WINDOW` 特殊权限 + `TYPE_APPLICATION_OVERLAY`；Android 12+ 点击穿透受 0.8 obscuring opacity 限制（`TYPE_APPLICATION_OVERLAY` 不是 trusted window，多个 SAW 窗口按组合不透明度计算）。`FLAG_NOT_TOUCHABLE` 时需保持 `LayoutParams.alpha <= 0.8` 或缩小窗口；其他 App 可用 `setHideOverlayWindows(true)` 隐藏你的悬浮窗。[官方]
- FGS：Android 14+ 必须声明类型与类型权限；Android 15 禁止 `BOOT_COMPLETED` 启动 `mediaProjection`/`microphone`/`dataSync` 等 FGS，且 SAW 后台启动豁免要求已有可见 overlay；`dataSync`/`mediaProcessing` 6 小时/24 小时超时；Android 16 起 FGS 内/前台的 Job 受配额约束，长任务不要依赖 WorkManager。[官方]
- ColorOS：未找到 OPPO 官方的 ColorOS 15/16 后台/悬浮窗权限路径文档；第三方经验路径为“设置 > 应用 > 自启动”“设置 > 电池 > 耗电管理/自定义耗电保护 > 允许后台运行”“设置 > 应用 > 悬浮窗”，并需锁定最近任务、关闭睡眠待机优化；必须真机逐项验证，App 内做分步引导。[第三方]
- 文件字幕：`MediaExtractor` + `MediaCodec` 对 MP4 / WebM 支持较明确；MKV 官方表只列 FLAC/MP3/Opus/Vorbis（AAC-in-MKV、AC-3/E-AC-3 未列出），MOV/QuickTime 不在官方容器表内，需真机测试并用 Media3（含 FFmpeg 扩展）兜底。项目版本目录已有 AGP 8.13.2、WorkManager 2.10.2、Media3 1.8.0。[官方 + 待验证]

## 1. 版本基线与构建目标

| 项 | 结论 | 依据 |
|---|---|---|
| Android 16 / 36.1 | Android 16 = API 36；Android 16 QPR2 = API 36.1：`compileSdk { release(36) { minorApiLevel = 1 } }`，要求 AGP >= 8.13.0（项目 8.13.2 已满足）。QPR2 属 Q4 minor release，官方明确 2025 年只有 Q2 major release 含 targetSdk 行为变更，QPR2 不含 app-impacting behavior changes。 | [官方] Android 16 features / QPR2 setup-sdk |
| targetSdk | 建议 `compileSdk = 36`、`targetSdk = 36`；Play 的年度 targetSdk 要求绑定 major API level，不绑定 36.1。 | [官方] Android 16 features |
| 最低版本 | 建议 `minSdk = 29`（`AudioPlaybackCapture` / playback capture 从 API 29 开始）；低于 29 仅有麦克风与文件解码路径。 | [官方] AudioPlaybackCaptureConfiguration |
| ColorOS 对应 | ColorOS 15 = Android 15（2024-10-17 发布）；ColorOS 16 = Android 16（2025-10-28 发布）。 | [第三方] Wikipedia ColorOS |

## 2. MediaProjection + AudioPlaybackCapture

### 2.1 Manifest 最小集合

```xml
<uses-permission android:name="android.permission.RECORD_AUDIO" />
<uses-permission android:name="android.permission.POST_NOTIFICATIONS" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE_MEDIA_PROJECTION" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE_MICROPHONE" />
<uses-permission android:name="android.permission.SYSTEM_ALERT_WINDOW" />
<service android:name=".capture.CaptureService" android:exported="false"
    android:foregroundServiceType="mediaProjection|microphone" />
```

- `RECORD_AUDIO` 是 `AudioRecord.Builder.build()` 的硬性前提，`AudioPlaybackCapture` 文档也要求捕获 App 持有该权限。[官方]
- `FOREGROUND_SERVICE_MICROPHONE` 与 `microphone` type：仅当麦克风回退在 FGS 中执行时需要；若与 `mediaProjection` 同时使用，服务声明与 `startForeground()` 都写 `mediaProjection|microphone`。[官方]
- `POST_NOTIFICATIONS`：Android 13+ 不授权仍可启动 FGS，但通知不会出现在通知抽屉，只在 Task Manager 可见。[官方]

### 2.2 正确时序（Android 14+ 强约束）

1. Activity 处于前台：先请求 `RECORD_AUDIO`（必需）与 `POST_NOTIFICATIONS`（Android 13+），并在需要悬浮窗时请求 `SYSTEM_ALERT_WINDOW`。
2. 调用 `createScreenCaptureIntent()`；API 34+ 推荐 `createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())`，随后 `startActivityForResult`。`createScreenCaptureIntent()` 必须在启动 `mediaProjection` FGS 之前调用并获用户同意。[官方]
3. 收到 `RESULT_OK` 后立即把 `resultCode`/`resultData` 交给 Service：`startForegroundService()`，确保 App 仍处于可见/前台状态，规避后台启动限制。[官方]
4. Service `onStartCommand()` 立即 `ServiceCompat.startForeground(id, notification, FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION or FOREGROUND_SERVICE_TYPE_MICROPHONE)`；通知 channel 用 `IMPORTANCE_LOW`，`NotificationCompat.PRIORITY_LOW` 或更高。[官方]
5. 再调用 `getMediaProjection(resultCode, data)`：API 34+ 若没有已运行且类型为 `mediaProjection` 的 FGS，会抛 `SecurityException`。[官方]
6. `registerCallback(callback, handler)`。`onStop()` 中停止 `AudioRecord`、释放资源、停 FGS、更新 UI。只要 `AudioRecord`，不需要 `createVirtualDisplay`；若要画面，必须在 `registerCallback` 之后调用，且同一 `MediaProjection` 只能调用一次（否则 `SecurityException`）。[官方]
7. 构建 `AudioPlaybackCaptureConfiguration.Builder(mediaProjection).addMatchingUsage(...).excludeUid(Process.myUid()).build()`，再 `AudioRecord.Builder().setAudioPlaybackCaptureConfig(config).setAudioFormat(...).build()`；不能同时 `setAudioSource()`（抛 `IllegalStateException`）。[官方]

### 2.3 Android 14 / 15 / 16 行为差异

| 版本 | 关键变化 | 对本 App 的影响 |
|---|---|---|
| Android 14（target 34+） | 必须声明 FGS type 与 type 权限；`createScreenCaptureIntent` 先于 FGS，`getMediaProjection` 在 FGS 之后；每次会话需用户同意，result Intent 只能传给 `getMediaProjection` 一次；同一 `MediaProjection` 只能 `createVirtualDisplay` 一次；`registerCallback` 必须先于 `createVirtualDisplay`；app screen sharing（Android 14 QPR2+ 设备提供）/ `MediaProjectionConfig`（API 34）；target 34+ 不在对应 FGS 内调用 `getMediaProjection()` 会失败。 | 把“同意 → FGS → token → callback → 采集”固化为状态机；不要缓存 result Intent / 复用 token。 |
| Android 15（target 35+） | `BOOT_COMPLETED` 不可启动 `mediaProjection`/`microphone`/`dataSync`/`camera`/`mediaPlayback`/`phoneCall` FGS；SAW 后台启动豁免收窄为“持有 SAW 且有可见 `TYPE_APPLICATION_OVERLAY` 窗口”；`dataSync`/`mediaProcessing` 6h/24h 超时（`Service.onTimeout`）；强制 edge-to-edge；QPR1+ 加 projection 状态栏 chip 且锁屏自动停止投影；屏幕共享时通知内容/敏感输入会被隐藏。 | 不要做开机自启内录；锁屏会中断投影；需要边缘到边缘适配；共享期间通知被隐藏属系统行为。 |
| Android 16（target 36+） | 无法再 opt-out edge-to-edge（`windowOptOutEdgeToEdgeEnforcement` 禁用）；predictive back 默认开启（`onBackPressed` 不再调用）；JobScheduler 配额调整（前台启动的 job、与 FGS 并发的 job 都受限）；无新增的 MediaProjection/悬浮窗/`mediaProjection` FGS 超时类 target 行为变更；`local network permission` 在 16 为 opt-in。 | 如果使用边缘到边缘/自定义返回逻辑需迁移；上传/转码不要依赖长时 job 或 WorkManager 长任务。 |
| Android 16 QPR2（36.1） | 无 app-impacting behavior changes；新增 API 与修复。 | 可按需把 `compileSdk` 升到 36.1，不强制。 |

### 2.4 单应用共享（app screen sharing）是否影响音频？

- 官方 Android 14/15/16 文档只说明“单应用共享时只共享所选 App 的窗口内容”，未说明 `AudioPlaybackCapture` 会同步限制到该 App 的音频；API 参考明确 `AudioPlaybackCaptureConfiguration` 捕获的是满足 usage/UID/capture policy 条件的全部 player 混音。[官方]
- API 37（Android 17 预览）的 `MediaProjectionConfig` 才新增 `isAudioRequested()`、`getProjectionSources()` 等，并注明“audio source will depend on the projection source chosen by the user”；不适用于 API 34–36。[官方]
- 工程建议：API 34+ 用 `createConfigForDefaultDisplay()` 请求整屏共享（OEM 可在滥用 opt-out 时覆盖，官方警告）；不要依赖单应用模式隔离音频；若要“只录某个 App”，用 `addMatchingUid(targetUid)`，但需自行获取目标 UID 且目标仍须满足 usage/policy 条件。[官方]

## 3. 前台服务（FGS）、通知与 WorkManager

| 主题 | 要求 / 限制（官方） |
|---|---|
| `mediaProjection` | 需要 `FOREGROUND_SERVICE_MEDIA_PROJECTION`；先 `createScreenCaptureIntent()` 获同意，再启动 FGS，再 `getMediaProjection()`；无 6 小时超时限制（超时仅覆盖 `dataSync`、`mediaProcessing`、`shortService`）。 |
| `microphone` | 需要 `FOREGROUND_SERVICE_MICROPHONE` + `RECORD_AUDIO`（while-in-use）；App 在后台时不能创建（`SecurityException`）；Android 15+ `BOOT_COMPLETED` 不可启动。 |
| `dataSync` | 需要 `FOREGROUND_SERVICE_DATA_SYNC`；target 35+ 每个 App 6 小时/24 小时（前台交互会重置计时），到点 `Service.onTimeout()` 要求几秒内 `stopSelf()`，否则抛 `RemoteServiceException`；不要用于内录主服务。 |
| 后台启动 FGS | target 31+ 禁止后台启动，除非命中豁免：从可见 Activity/用户操作通知/桌面组件过渡、高优先级 FCM、exact alarm、关闭电池优化、SAW 且有可见 overlay（target 35+）等；违规抛 `ForegroundServiceStartNotAllowedException`。 |
| FGS 通知 | 必须附带通知；Android 12+ 可延迟显示 FGS 通知最多 10 秒（少数例外）；Android 13+ 用户拒绝 `POST_NOTIFICATIONS` 时通知不出现在抽屉，但 Task Manager 可见；用户可从 Task Manager 停止 App。 |
| WorkManager 长任务 | 底层用 `SystemForegroundService` + `ForegroundInfo`；target 34+ 必须给 `ForegroundInfo` 指定 `foregroundServiceType` 并在 manifest 合并 `androidx.work.impl.foreground.SystemForegroundService` 的 type。Android 16 起长任务 Worker 会消耗 Job 配额，官方建议长任务直接启动 FGS；若长时 Worker 使用 `dataSync` 类型，6 小时限制同样适用。 |
| 本 App 选型 | 内录/实时字幕用专用 `CaptureService`（类型 `mediaProjection` + `microphone`）；上传/导出用普通 WorkManager 一次性任务或 `setForeground` 短时任务，避免 6 小时后被 `onTimeout` 杀；不要用 WorkManager 承载 `MediaProjection` 生命周期。 |

## 4. 悬浮窗 Overlay（`SYSTEM_ALERT_WINDOW` / `TYPE_APPLICATION_OVERLAY`）

- 权限：`SYSTEM_ALERT_WINDOW` 是特殊应用权限（AppOps），不是运行时弹窗；用 `Settings.canDrawOverlays(context)` 检查；跳转 `Settings.ACTION_MANAGE_OVERLAY_PERMISSION`。带 `package:` 的直达 URI 只在 Android 11（R）之前被官方文档描述为有效，且部分设备可能没有匹配 Activity，需 try/catch 并回退到应用详情页。[官方]
- 兜底：Android 11+ 调用 `getMediaProjection()` 时，如果 manifest 声明了 `SYSTEM_ALERT_WINDOW` 且用户未明确拒绝，系统会在 projection 期间自动授予该权限；不要把它当主路径，ColorOS 可能不同。[官方 + 待验证]
- `TYPE_APPLICATION_OVERLAY`（API 26+）：位于所有 Activity 之上、状态栏/IME 之下；系统可随时调整位置/大小/可见性；需要 SAW；系统会提高该进程 importance 以降低 LMK 击杀概率；仅显示在所属用户屏幕。[官方]

| 能力 / 问题 | 事实与建议 |
|---|---|
| 点击穿透 | `FLAG_NOT_TOUCHABLE`（+ `FLAG_NOT_FOCUSABLE`，其隐含 `FLAG_NOT_TOUCH_MODAL`）让触摸落到下层窗口。Android 12+ 对 SAW 覆盖层，只有 SAW 窗口组合不透明度 <= 0.8（`InputManager.getMaximumObscuringOpacityForTouch()`）时才允许穿透；`TYPE_APPLICATION_OVERLAY` 不是 trusted window，另有同 UID、不可见窗口（GONE/INVISIBLE）、完全透明窗口（`alpha=0`）等例外；多个 SAW 窗口按 `1-(1-a)*(1-b)` 合并计算。超限时 Logcat 打出 `Untrusted touch due to occlusion by PACKAGE_NAME`。[官方] |
| 透明度实现 | 限制看的是 `WindowManager.LayoutParams.alpha`（整窗），不是背景像素 alpha；`FLAG_NOT_TOUCHABLE` 的整屏字幕条若设 `alpha=1.0` 会挡住下层触摸。建议窗口只包住字幕区域，`LayoutParams.alpha <= 0.8`，或提供可拖动的交互小窗（不设 `FLAG_NOT_TOUCHABLE`，并设 `FLAG_NOT_TOUCH_MODAL` 让窗外触摸透传）。[官方 + 推断] |
| 模糊限制 | 跨窗口模糊用 `Window.setBackgroundBlurRadius()` / `LayoutParams.setBlurBehindRadius()` / `FLAG_BLUR_BEHIND`；`WindowManager.isCrossWindowBlurEnabled()` 与 `addCrossWindowBlurEnabledListener()`（API 31+）可查询。GPU 限制、省电模式、multimedia tunneling、minimal post processing 下模糊可能被禁用；必须降级为半透明深色背景，不依赖模糊保证可读性。[官方] |
| Cutout / 手势区 | 设 `FLAG_LAYOUT_IN_SCREEN` / `FLAG_LAYOUT_NO_LIMITS` 可覆盖系统栏区域，但需自己避开 `DisplayCutout` 与 `systemGestures()`；`layoutInDisplayCutoutMode = LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS`（API 30+）允许延伸到 cutout。Android 15/16 对 target 35/36 强制 edge-to-edge，并把非浮动窗口的 `layoutInDisplayCutoutMode` 解释为 ALWAYS；overlay 属于 floating window，不直接被强制，但必须在 overlay 内用 `WindowInsetsCompat` / `DisplayCutout` 计算安全区。[官方 + 待验证] |
| 被其他 App 隐藏 | Android 12+ 其他 App 可调用 `Window.setHideOverlayWindows(true)` 隐藏 `TYPE_APPLICATION_OVERLAY` 窗口（如银行/密码页）；字幕采集可继续，但 UI 需能恢复或提示“悬浮窗被系统/其他应用隐藏”。[官方] |
| 高刷新率 | 在 overlay 的 `LayoutParams.preferredRefreshRate` 设置首选刷新率（对窗口内所有 surface 生效），或对自有 `Surface` 调用 `Surface.setFrameRate()`；系统调度器可因省电/其他 surface 忽略请求，不要每帧调用。[官方] |
| 拖拽与安全 | 可交互悬浮窗不要设 `FLAG_NOT_TOUCHABLE`；需要接收窗外触摸时设 `FLAG_NOT_TOUCH_MODAL` 与 `FLAG_WATCH_OUTSIDE_TOUCH`；失焦时用 `FLAG_NOT_FOCUSABLE` 避免抢输入法/按键。[官方] |

## 5. AudioPlaybackCapture 限制、静音检测与麦克风回退

- 可捕获前提：捕获 App 有 `RECORD_AUDIO`、用户同意 `createScreenCaptureIntent()`、捕获方与被捕获方在同一 user profile；`AudioRecord` 必须通过 `setAudioPlaybackCaptureConfig()` 注入配置。[官方]
- 只能捕获 usage 为 `USAGE_MEDIA`、`USAGE_GAME`、`USAGE_UNKNOWN` 的 player；且生效的 capture policy 必须是 `ALLOW_CAPTURE_BY_ALL`（manifest `android:allowAudioPlaybackCapture`、`AudioManager.setAllowedCapturePolicy()`、`AudioAttributes.Builder.setAllowedCapturePolicy()` 三者取最严格）。targetSdk <= 28 默认禁止，需显式 `true`；targetSdk >= 29 默认允许，设 `false` 可退出。[官方]
- 不可捕获：`USAGE_VOICE_COMMUNICATION`、`USAGE_VOICE_COMMUNICATION_SIGNALLING`、`USAGE_ALARM`、`USAGE_NOTIFICATION*`、`USAGE_ASSISTANCE_*`、`USAGE_ASSISTANT`；其他 user profile；选择 opt-out 的 App；系统组件默认仍可捕获，除非源 App 设为 `ALLOW_CAPTURE_BY_NONE`。[官方]
- DRM：官方文档没有“DRM 自动屏蔽”的独立规则；实际由播放器的 capture policy 决定，多数商业流媒体/受保护内容会 opt-out，捕获结果为静音。没有公开 API 可在播放前查询某 App/流是否会被静音，只能运行时检测。[官方 + 待验证]
- 配置约束：`addMatchingUsage` 与 `excludeUsage` 不能混用；`addMatchingUid` 与 `excludeUid` 不能混用；可用 `addMatchingUsage(...)` + `excludeUid(Process.myUid())`，避免把自己的 TTS/提示音录进去；不调用 `addMatchingUid` 时捕获的是所有符合条件 App 的混音。[官方]

### 5.1 静音检测与麦克风回退

- 静音来源：投影 token 被停止（用户点状态栏 chip、锁屏、另一个 projection 启动、进程被杀、用户从 Task Manager 停止）时，官方说明会继续录到静音/黑屏，除非在 `MediaProjection.Callback.onStop()` 中停止；源 App opt-out / DRM / 非媒体 usage 也表现为静音。[官方]
- 框架静音检测：在 `startRecording()` 前 `AudioRecord.registerAudioRecordingCallback()`；用 `AudioRecordingConfiguration.isClientSilenced()`（API 29）判断是否因并发采集策略被静音；也可轮询 `AudioRecord.getActiveRecordingConfiguration()` / `AudioManager.getActiveRecordingConfigurations()`。[官方]
- 内容静音检测：对 PCM 做窗口 RMS / 全零样本比例判断（例如连续 1.5–2 秒低于阈值，去抖后判定）；`isClientSilenced()` 只覆盖并发捕获策略静音，不覆盖源 App opt-out/DRM，因此两层检测都要有。[推断 + 待验证]
- 麦克风回退：启动 `microphone` type FGS 需 `RECORD_AUDIO` 且在 App 可见时完成（后台创建会 `SecurityException`），因此回退要在同一 `CaptureService` 启动时就声明 `mediaProjection|microphone` 并传两个 type；回退时停掉 playback `AudioRecord`，新建 `AudioRecord`（`MediaRecorder.AudioSource.MIC` / `VOICE_RECOGNITION` / `UNPROCESSED`）并在独立线程采集，不要在同一个 `AudioRecord` 上切源。麦克风也可能被其他 App 抢占（Android 10+ 两个普通 App 同时采集仅一个有声，隐私敏感源优先），且会录到环境人声，UI 必须明示并让用户确认。[官方]
- 注意：`onStop()` 之后旧 token 永久失效，不能自动重启内录；必须重新走同意弹窗。回退到麦克风不等于恢复内录。[官方]

## 6. ColorOS 15 / 16 实操指引（第三方来源，需真机验证）

- 截至调研日，未找到 OPPO 官方文档说明 ColorOS 15/16 的 FGS 后台限制、自启动、允许后台运行、悬浮窗权限路径；OPPO 官方 ColorOS 16 页面是产品介绍，无权限设置细节。以下路径来自第三方（AirDroid 帮助、COROS FAQ、ZOL 问答、zeeko.dev、oppozhijia 等），不同机型/版本菜单名可能不同，必须真机验证。[第三方]
- 原则：App 内不要假设 OEM 路径；提供“分步图文引导 + 跳转应用详情页/悬浮窗列表/电池优化列表”的兜底，并在用户离开设置页返回时重新检测权限/是否加入白名单。

| 能力 | 第三方记录的路径 | 可信度 / 版本 |
|---|---|---|
| 自启动 | ColorOS 12+：设置 > 应用 > 自启动（Settings > Apps > Auto-launch），开启目标 App；旧版：手机管家 > 权限隐私 > 自启动管理。 | [第三方] AirDroid、zeeko.dev（ColorOS 15 使用 Settings/Apps/Auto launch）、COROS（ColorOS 12“系统设置 -> 应用 -> 自启动”） |
| 允许后台运行 | 设置 > 应用管理/应用 > 应用列表 > 目标 App > 电池/耗电管理 > 允许后台运行；或 设置 > 电池 > 自定义耗电保护/高级设置 > 目标 App > 允许后台运行（ColorOS 11/Android 10 称“应用耗电管理 > 允许完全后台行为/允许应用自启动/关联启动”）。 | [第三方] AirDroid、COROS、oppozhijia；旧版路径可能只适用 ColorOS 7–11 |
| 睡眠/速冻 | 关闭“睡眠待机优化”“应用速冻”（App Quick Freeze）、“智能省电/省电模式”；关闭后允许后台运行。 | [第三方] AirDroid（ColorOS 5.2+ 描述）；未必覆盖 ColorOS 15/16 新菜单 |
| 最近任务锁定 | 打开最近任务，长按/下拉目标 App 卡片 > 锁定（不同 ColorOS 版本手势不同）。 | [第三方] COROS、oppozhijia |
| 悬浮窗/显示在其他应用上层 | ColorOS 12+：设置 > 应用 > 悬浮窗，按 App 打开；也可从 应用信息 > 权限 中找“悬浮窗/显示在其他应用上方”。注意“自由浮窗”（设置 > 辅助功能 > 自由浮窗）是系统多窗口特性，不是 `TYPE_APPLICATION_OVERLAY` 权限。 | [第三方] ZOL 问答（ColorOS 12+）、CSDN；**ColorOS 15/16 路径待验证** |
| 电池优化白名单 | 设置 > 电池 > 更多设置/高级设置 > 电池优化 > 目标 App > 不优化；或忽略电池优化列表。 | [第三方] oppozhijia（未标注版本）；AOSP 的 `ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS` 可跳转 |
| ADB 辅助（仅开发/调试） | `adb shell appops set <pkg> SYSTEM_ALERT_WINDOW allow`；`adb shell dumpsys deviceidle whitelist +<pkg>`；`adb shell cmd appops set <pkg> RUN_ANY_IN_BACKGROUND allow`。 | AOSP 级命令，ColorOS 可能另有电池管理拦截，不保证绕过“自启动/允许后台运行” |

- ColorOS 16 猜测：与 ColorOS 15/Android 16 一致，增加 Android 16 的锁屏停止投影/edge-to-edge/Job 配额影响；没有 ColorOS 16 专属文档可引用。[待验证]
- 锁屏影响：ColorOS 15（Android 15，是否带 QPR1 取决于 OPPO 版本）与 ColorOS 16（Android 16）可能遵循“锁屏自动停止投影”；若用户锁屏听音频，内录可能中断，需在引导页提示“保持亮屏/使用麦克风回退”。[官方 + 待验证]

## 7. 文件字幕：音频解码、高刷新率、Edge-to-Edge

- 解码流水线：SAF/MediaStore `Uri` → `MediaExtractor.setDataSource(context, uri, null)`（网络 URI 需 `INTERNET`）→ 遍历 `getTrackFormat(i)` 选 `audio/` MIME → `selectTrack(i)` → `MediaCodec.createDecoderByType(mime)` → `configure(format, null, null, 0)` → `start()` → `dequeueInputBuffer` + `readSampleData` + `queueInputBuffer`（带 `sampleTime`/EOS flag）→ `dequeueOutputBuffer` 取 PCM，处理 `INFO_OUTPUT_FORMAT_CHANGED` 并检查 `KEY_PCM_ENCODING`（不一定是 16-bit，需要转换）→ 送 ASR 或写 WAV；全程在后台线程并做背压，最后 `stop/release` codec 与 extractor。[官方]
- 异常处理：`IOException`（容器/路径不支持）、`IllegalArgumentException` / `MediaCodec.CodecException`（无解码器或码流不支持）都要捕获并给出明确提示；用 `MediaCodecList` 预查 MIME/规格支持。AAC 的 `csd-0` 等 codec-specific data 由 `MediaExtractor` 的 `MediaFormat` 提供，直接传给 `configure`。MKV（尤其 AAC-in-MKV/AC-3）与 MOV 不要假设 `MediaExtractor` 一定成功，失败时切 Media3；MKV 也可直接从 Media3 开始。[官方 + 待验证]

| 容器 | 官方支持情况（音频） | 备注 |
|---|---|---|
| MP4 / M4A | AAC LC / HE-AAC / HE-AACv2 / xHE-AAC / AAC ELD、Opus、FLAC（Android 10+ 在 MP4 中）、MP3（Android 10+ 在 MP4 中）、Vorbis（Android 10+ 在 MP4 中） | 最可靠；`audio/mp4a-latm` 等由 extractor 输出。 |
| MKV（Matroska） | 官方表在 Matroska 下列出的音频为 FLAC、MP3（10+）、Opus、Vorbis（extractor 支持 `.mkv`）；**AAC-in-MKV、AC-3/E-AC-3 未列入官方表** | 实际 MKV 常见 AAC/AC-3；优先用 Media3（MatroskaExtractor 支持更广）并真机验证，MediaExtractor 失败时回退。[待验证] |
| WebM | Vorbis / Opus（+ VP8/VP9） | 与 Opus 解复用/解码支持良好。 |
| MOV（QuickTime） | 不在官方 supported-formats 容器表内 | 很多设备 `MediaExtractor` 可解 QuickTime 封装的 H.264/AAC，但不保证；先尝试，失败回退 Media3/FFmpeg。[待验证] |
| 其他 | WAV、MP3、FLAC、Ogg、AAC ADTS、MPEG-TS（不可 seek）；Media3 ExoPlayer 渐进容器：MP4/M4A/FMP4/WebM/Matroska/Ogg/WAV/FLAC/AMR 等；ALAC/PCM/AC-3/E-AC-3 需 FFmpeg 音频扩展 | 不支持的编码直接给出“请转为 AAC/Opus”提示；FFmpeg 扩展会增加 APK 体积并需注意许可证。 |

- 高刷新率：`Surface.setFrameRate(fps, compat, strategy)`（API 30+）— 视频用 `FRAME_RATE_COMPATIBILITY_FIXED_SOURCE`，非视频用 `DEFAULT`；长视频 `CHANGE_FRAME_RATE_ALWAYS`，短视频 `CHANGE_FRAME_RATE_ONLY_IF_SEAMLESS`；不要每帧调用。`LayoutParams.preferredRefreshRate` 作用于整个 window，且对使用 `setFrameRate()` 的 surface 无效；`preferredDisplayModeId` 仅在需要切分辨率/重型切换时用。Android 16 新增 ARR API：`Display.hasArrSupport()`、`getSuggestedFrameRate(int)`、`getSupportedRefreshRates()`（Android 15 引入 ARR）。[官方]
- Edge-to-Edge：target 35 起 Android 15 强制 edge-to-edge；target 36 在 Android 16 上 `windowOptOutEdgeToEdgeEnforcement` 被禁用。用 `enableEdgeToEdge()`；Compose Material3 `Scaffold` 自动处理 insets，自定义视图用 `ViewCompat.setOnApplyWindowInsetsListener` + `WindowInsetsCompat.Type.systemBars()/displayCutout()/systemGestures()`；不要依赖已禁用/废弃的 `setStatusBarColor()`/`setNavigationBarColor()`（gesture nav 无效，3-button 也废弃）。[官方]

## 8. 实施清单（Implementation Checklist）

- [ ] Manifest：`RECORD_AUDIO`、`POST_NOTIFICATIONS`、`FOREGROUND_SERVICE`、`FOREGROUND_SERVICE_MEDIA_PROJECTION`、`FOREGROUND_SERVICE_MICROPHONE`、`SYSTEM_ALERT_WINDOW`；`CaptureService` 声明 `foregroundServiceType="mediaProjection|microphone"` 且 `exported="false"`。
- [ ] `minSdk = 29`、`compileSdk = 36`、`targetSdk = 36`；如需 36.1 API 再配置 `minorApiLevel = 1`（AGP 8.13+）。
- [ ] 权限引导顺序：`RECORD_AUDIO` → `POST_NOTIFICATIONS` → `SYSTEM_ALERT_WINDOW`（特殊权限，跳设置页 + 返回复查）→ `createScreenCaptureIntent(...)`。
- [ ] 投影请求在 API 34+ 用 `createConfigForDefaultDisplay()`；不缓存 result Intent；每次会话重新走同意。
- [ ] `CaptureService`：`startForeground` 传 `FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION or FOREGROUND_SERVICE_TYPE_MICROPHONE`；通知 channel `IMPORTANCE_LOW`，带“停止”动作（`PendingIntent` 直接指向 Service action，不用 notification trampoline）。
- [ ] `getMediaProjection` 仅在 FGS 启动后调用；`registerCallback` 在创建任何 `VirtualDisplay` 之前；`onStop` 停 `AudioRecord`/释放/停 FGS；捕获 `SecurityException`/`IllegalStateException`/`ForegroundServiceStartNotAllowedException` 并在 UI 提示。
- [ ] 音频配置：`addMatchingUsage(USAGE_MEDIA, USAGE_GAME, USAGE_UNKNOWN)` + `excludeUid(Process.myUid())`；`setAudioFormat` 16-bit PCM、单声道/目标采样率；`setBufferSizeInBytes` 使用 `AudioRecord.getMinBufferSize()` 的倍数。
- [ ] 静音检测：`registerAudioRecordingCallback` 监听 `isClientSilenced()`；同时对 PCM 做 RMS/全零检测（1.5–2 秒窗口 + 去抖）；UI 显示当前音源状态（内录/静音/麦克风）。
- [ ] 麦克风回退：同 FGS 先声明 `microphone` type；回退时重建 `AudioRecord(MIC)`；UI 明示“将采集环境声音”，提供用户确认；不自动重启已停止的 MediaProjection。
- [ ] Overlay：检查 `Settings.canDrawOverlays`；`TYPE_APPLICATION_OVERLAY` + `FLAG_NOT_FOCUSABLE`，穿透模式加 `FLAG_NOT_TOUCHABLE`，可交互模式加 `FLAG_NOT_TOUCH_MODAL`；整窗 `alpha <= 0.8`（或窗口仅覆盖字幕区域）；处理 cutout/gesture insets；不依赖 blur；onStop 移除 overlay。
- [ ] 处理屏幕旋转/尺寸变化（`onConfigurationChanged`、`MediaProjection.Callback.onCapturedContentResize` 若使用 VirtualDisplay）；Overlay 重新定位。
- [ ] 文件解码：`MediaExtractor`+`MediaCodec` 后台线程；检查 `KEY_PCM_ENCODING`；MOV/MKV 异常时回退 Media3（可加 FFmpeg 扩展）；给出不支持格式提示。
- [ ] 长任务用 FGS/前台协程；上传/导出用 WorkManager 一次性任务（必要时 `setForeground` + type，注意 6h 限制）；不把 `mediaProjection` 生命周期放进 WorkManager。
- [ ] Edge-to-edge：`enableEdgeToEdge()`；Compose/M3 insets；自定义字幕 overlay 避开 `systemBars`、`displayCutout`、`systemGestures`；预测性返回迁移（`enableOnBackInvokedCallback=true` 或 Navigation Compose 处理）。
- [ ] ColorOS 引导页：按 `Build.MANUFACTURER` 识别 OPPO/OnePlus 显示“自启动 / 允许后台运行 / 悬浮窗 / 锁定后台 / 关闭睡眠待机优化”图文步骤 + 跳转应用详情页/电池优化/悬浮窗列表；带“我已设置，重新检测”。
- [ ] 真机验证矩阵：ColorOS 15（Android 15）与 ColorOS 16（Android 16）各一台；验证清单：授权顺序、首次/二次会话、锁屏、状态栏 chip 停止、切后台 30 分钟、悬浮窗点击穿透、OPPO 音乐/哔哩哔哩/YouTube/微信语音/通知音/导航音、DRM 流媒体、麦克风回退、旋转、分屏、小窗。
- [ ] Play 政策：若上架 Google Play，FGS type 需在 Play Console 申报（target 34+），`mediaProjection` 用途说明与录制提示要一致；不要滥用 `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`。

## 9. 风险表（Risk Table）

| 风险 | 影响 | 触发条件 | 缓解 / 验证 |
|---|---|---|---|
| 投影会话被系统停止 | 内录中断，继续读到静音 | 锁屏、状态栏 chip 点击、另一个 projection 启动、Task Manager 停止、进程被杀 | `onStop()` 立即停录并通知 UI；提示保持亮屏；提供麦克风回退；真机验证锁屏行为 |
| 源 App 不可捕获 | 静音 / 无字幕 | 非 `USAGE_MEDIA/GAME/UNKNOWN`、capture policy opt-out、DRM、工作资料 | RMS + `isClientSilenced()` 检测；UI 解释原因；提示改用麦克风/外放；不假装成功 |
| 单应用共享音频范围不确定 | 可能录到其他 App 或漏录 | 用户在同意弹窗选择“单个应用” | 请求 default display（API 34+）；或 `addMatchingUid` 限定；真机验证各 ROM 行为 |
| ColorOS 后台查杀/限制 | FGS 被杀、悬浮窗消失 | 未开自启动/允许后台运行/锁后台，睡眠待机，长时间后台 | 引导页 + 分步设置 + 返回复查；电池白名单；真机长时测试；不承诺“永久保活” |
| Overlay 点击穿透被拦截 | 用户无法操作下层 App | `FLAG_NOT_TOUCHABLE` 且 `LayoutParams.alpha > 0.8` 或叠加多个 SAW 窗口 | `alpha <= 0.8`、窗口紧贴内容、避免叠加；Logcat 查 `Untrusted touch` |
| Overlay 被隐藏/系统调整 | 用户看不到字幕 | Android 12+ 其他 App `setHideOverlayWindows(true)`；系统减少视觉干扰 | 监听/恢复策略；通知提供“重新显示”；不把 overlay 作为唯一输出 |
| Android 14+ 时序错误 | 崩溃/无法启动 | `getMediaProjection` 先于 FGS、复用 Intent、未注册 callback 就 `createVirtualDisplay`、重复 `createVirtualDisplay` | 状态机封装；try/catch；单测覆盖错误顺序 |
| 文件格式不支持（MOV/MKV 等） | 解码失败或无声 | 设备无对应 extractor/decoder，MKV 内为 AAC/AC-3 等非官方组合 | 先探测 `MediaCodecList`；MKV/MOV 优先或回退 Media3/FFmpeg；提示转码 |
| Android 16 Job 配额/WorkManager 长任务 | 上传/转码被延迟或中断 | 长时 Worker、FGS 内 job、接近配额上限 | 长任务直接 FGS；上传短任务 + 重试；`WorkInfo.getStopReason()` 日志 |
| Edge-to-edge 遮挡 | 字幕/按钮被状态栏/导航栏/cutout 遮挡 | target 35/36 未处理 insets；自定义 overlay 未避让 | `enableEdgeToEdge()` + insets；overlay 用安全区计算；真机旋转/三键导航测试 |
| 麦克风回退抢占/隐私 | 回退无声或录到环境人声 | 其他 App 正在通话/录音；用户未预期 | 切换前确认；显示音源状态；检测 `isClientSilenced()`；隐私说明 |
| `POST_NOTIFICATIONS` 被拒 | 前台服务通知不可见 | 用户拒绝通知权限 | 解释用途并引导开启；仍保留 Task Manager 可见性；不阻塞启动 |

## 10. 待验证假设清单

- [待验证] 纯音频 `MediaProjection`（不创建 `VirtualDisplay`）在 Android 15 QPR1+/Android 16 上是否同样触发状态栏 projection chip、锁屏自动停止、屏幕共享隐私保护（通知隐藏）；需 ColorOS 15/16 与 Pixel 真机对比。
- [待验证] 用户选择“单个应用”共享时，API 34–36 的 `AudioPlaybackCapture` 是否只收所选 App 音频；官方未说明，需在 Pixel/ColorOS 上分别用两个同时播放的 App 验证。
- [待验证] ColorOS 15/16 的 `SYSTEM_ALERT_WINDOW` AppOp 是否还受额外开关控制；`Settings.ACTION_MANAGE_OVERLAY_PERMISSION` 是否可直达目标 App；第三方“设置 > 应用 > 悬浮窗”路径的准确菜单名。
- [待验证] ColorOS 15/16 上 `foregroundServiceType="mediaProjection|microphone"` 的 FGS 在锁屏/后台/省电模式下能存活多久；开启“允许后台运行/自启动/锁定最近任务”后效果差异。
- [待验证] ColorOS 15（Android 15 基础版本）是否包含 Android 15 QPR1 的 projection 锁屏自动停止行为；取决于 OPPO 的 QPR 合并情况。
- [待验证] 各目标设备对 MOV/QuickTime、MKV 内 AC-3/E-AC-3/ALAC/PCM 的 `MediaExtractor`/`MediaCodec` 支持；Fallback 方案（Media3/FFmpeg）体积与效果。
- [待验证] Overlay 窗口上 `WindowInsetsCompat` 是否正常分发 `displayCutout()/systemGestures()`，以及 `preferredRefreshRate` 在 ColorOS 上是否被尊重。
- [待验证] 第三方 ColorOS“自启动最多 5 个 App”说法是否仍适用于 ColorOS 15/16（AirDroid 帮助页标注，未见 OPPO 官方确认）。

## 11. 参考来源

- 官方（Android）：AudioPlaybackCapture https://developer.android.com/media/platform/av-capture ；MediaProjection 指南 https://developer.android.com/media/grow/media-projection ；API：https://developer.android.com/reference/android/media/projection/MediaProjectionManager 、https://developer.android.com/reference/android/media/projection/MediaProjection 、https://developer.android.com/reference/android/media/projection/MediaProjectionConfig 、https://developer.android.com/reference/android/media/AudioPlaybackCaptureConfiguration 、https://developer.android.com/reference/android/media/AudioRecord.Builder 、https://developer.android.com/reference/android/media/AudioRecordingConfiguration
- 官方（音频并发/静音）：https://developer.android.com/media/platform/sharing-audio-input ；https://developer.android.com/develop/ui/views/notifications/notification-permission
- 官方（Android 14/15/16 行为变更）：https://developer.android.com/about/versions/14/behavior-changes-14 ；https://developer.android.com/about/versions/14/features ；https://developer.android.com/about/versions/15/behavior-changes-15 ；https://developer.android.com/about/versions/15/behavior-changes-all ；https://developer.android.com/about/versions/16/behavior-changes-16 ；https://developer.android.com/about/versions/16/behavior-changes-all ；https://developer.android.com/about/versions/16/features ；https://developer.android.com/about/versions/16/qpr2/setup-sdk
- 官方（FGS/WorkManager）：https://developer.android.com/develop/background-work/services/fgs/service-types ；https://developer.android.com/develop/background-work/services/fgs/timeout ；https://developer.android.com/develop/background-work/services/fgs/changes ；https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start ；https://developer.android.com/develop/background-work/services/fgs/launch ；https://developer.android.com/develop/background-work/background-tasks/persistent/how-to/long-running
- 官方（Overlay/窗口/模糊）：https://developer.android.com/reference/android/view/WindowManager.LayoutParams ；https://developer.android.com/reference/android/view/WindowManager ；https://developer.android.com/reference/android/provider/Settings ；https://developer.android.com/about/versions/12/behavior-changes-all ；https://developer.android.com/about/versions/12/features
- 官方（Edge-to-Edge/帧率/媒体）：https://developer.android.com/develop/ui/views/layout/edge-to-edge ；https://developer.android.com/media/optimize/performance/frame-rate ；https://developer.android.com/media/platform/supported-formats ；https://developer.android.com/reference/android/media/MediaExtractor ；https://developer.android.com/media/media3/exoplayer/supported-formats
- ColorOS 版本：[第三方] https://en.wikipedia.org/wiki/ColorOS
- ColorOS 后台/自启动/电池：[第三方] https://help.airdroid.com/hc/en-us/articles/4498528028059 ；https://faq.coros.com/help/article/64213cc705be2e4057ad0799 ；https://zeeko.dev/2025/03/android-user-root-upgrade-coloros-15 ；https://oppozhijia.com/wz/1059684.html ；https://linlin-app.com/app/background.html
- ColorOS 悬浮窗：[第三方] https://wap.zol.com.cn/ask/x_16497210.html ；https://wap.zol.com.cn/ask/x_16511294.html ；[官方产品页，无权限细节] https://www.oppo.com/en/coloros16/
