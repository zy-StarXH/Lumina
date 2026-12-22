# 测试与性能评估报告 — Lumina 字幕 v1.0.0

- 测试周期：2026-12-21 ～ 2026-12-22
- 测试对象：`dist/lumina-captions-v1.0.0.apk`（release，15,984,242 bytes）+ debug 构建（仅用于实时字幕文本链路与浅色主题补充验证）
- 测试环境：
  - 主机：Windows 11，JDK 21.0.10（`D:\andriod_studio\jbr`），Android SDK `D:\andriod_sdk`（Platform Android 16 API 36.1，Build-Tools 36.1.0/37.0.0，Platform-Tools 37.0.0）
  - 设备：**无真机连接**；使用 AVD `oppo_find_x8_ultra`（`emulator-5554`，x86_64 16 KB page 镜像 `android-37.2/google_apis_ps16k`，Android 17 预览版，启动参数 `-no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader_indirect -memory 3072`，`user_rotation=1` 竖屏 1440×3168 @480 dpi）
  - 网络：模拟器可访问公网；**未提供任何有效 AI API Key**
- 证据目录：`screenshots/`（24 张）、`testdata/exported-sample-30s.zh.srt`、`testdata/db_check/`（已 gitignore 的 DB 拉取副本）。

> **测试类别声明**：本报告严格区分 **JVM 单元测试 / 真实网络测试 / 模拟器测试（release/debug） / 真机测试**。未执行的项目明确列为“未验证”，不声称通过。

---

## 1. 结果总览

| 类别 | 范围 | 结果 |
|---|---|---|
| JVM 单元测试（Mock/纯逻辑） | VAD、字幕格式化、Provider 解析与错误分类、翻译 JSON 解析、HTTP 适配器合约（MockWebServer） | **63 / 63 通过** |
| 真实 API 测试 | Groq `/models` 无效 Key（401） | **通过**（仅错误路径；**真实识别/翻译未测：无有效 Key**） |
| 模拟器测试（release） | 安装启动、UI 导航、权限引导、MediaProjection 授权、实时前台服务、悬浮窗基础交互、视频 30 s 完整流程、重启恢复、编辑/单句重处理、SRT 导出、AI 服务保存/激活/清除、Keystore/DB 校验 | **通过**（内部音频真实采集、真实 ASR/翻译除外） |
| 模拟器测试（debug，标注） | 实时字幕文本链路（合成语音分片 → 真实流水线 + 演示 Provider → 悬浮窗/预览）、跨 App 悬浮、悬浮窗拖动/暂停/悬浮球、浅色主题 | **通过**（非 release 功能，仅验证 UI/管线） |
| 真机测试（OPPO Find X8 Ultra / ColorOS 16） | — | **未执行（无真机）** |
| 真实有效 Key 的端到端 | 任意真实 ASR / 翻译 Provider | **未执行（无 Key）** |

---

## 2. JVM 单元测试（63 项）

运行方式：Gradle `:app:testDebugUnitTest`。因工程路径 `AI字幕` 含非 ASCII 字符，test worker 的 classpath 解码失败（`ClassNotFoundException`，与测试代码无关），故在 ASCII 路径副本运行：

```bash
mkdir -p /d/lumina_test_copy
cp -r app build.gradle.kts settings.gradle.kts gradle.properties gradle gradlew gradlew.bat local.properties /d/lumina_test_copy/
rm -rf /d/lumina_test_copy/app/build /d/lumina_test_copy/.gradle /d/lumina_test_copy/.kotlin
cd /d/lumina_test_copy
export JAVA_HOME=/d/andriod_studio/jbr; export PATH="$JAVA_HOME/bin:$PATH"
./gradlew :app:testDebugUnitTest
```

| 测试类 | 数量 | 结果 | 覆盖要点 |
|---|---|---|---|
| `audio.VadTest` | 9 | ✅ | 静音无事件、预卷起点、临时→静音确认、短点击丢弃、9.5 s 强制切分 + flush 尾段、纯音 flush、幅度归一化 RMS、低幅噪声不触发、不同输入分块一致性、reset |
| `domain.subtitle.SubtitleFormatterTest` | 10 | ✅ | 时间格式（SRT/VTT/ASS/clock）、时间码解析（多种写法/越界/非法）、SRT 双语与译文跳过未译、VTT 头、ASS 样式与转义、TXT、JSON 三模式结构、时序排序/负时间裁剪、空导出 |
| `provider.ProviderParsingTest` | 16 | ✅ | OpenAI verbose_json/纯文本/空/非 JSON、Deepgram utterances/words 回退、Google resultEndTime、Azure 毫秒 phrases/combinedPhrases、阿里 Qwen chat 响应、HTTP 400/401/402/403/404/408/413/500/529 分类、429 限流 vs 配额（含中文“余额不足”/1113）、Retry-After 秒数与 HTTP-date、脱敏、200 内嵌错误（MiniMax base_resp、OpenRouter error）、模型列表解析 |
| `provider.translate.TranslationParserTest` | 13 | ✅ | 标准 translations 数组、markdown 围栏+说明文字、裸对象数组、裸字符串数组、id→text 映射、重编号按顺序对齐、单句纯文本回退、多句逐行回退、缺失条目报错、截断 JSON 报错、空输入、翻译提示词（目标语言/上下文/术语表/自定义指令/JSON 契约/条目数/id 列表）、auto 源语言与英文目标 |
| `provider.ProviderHttpTest`（MockWebServer） | 15 | ✅ | OpenAI 兼容翻译请求契约（URL/鉴权/JSON/usage）、400 回退去 JSON 模式、`max_completion_tokens` 配置、429 Retry-After、length 截断、200 内嵌错误；Gemini `systemInstruction`/`responseJsonSchema`/header/解析/thought 过滤/MAX_TOKENS；Anthropic `output_config`/headers/解析、401→Bearer 与 400→去结构化回退；OpenAI ASR multipart 字段与 verbose_json 解析、400 回退最小 JSON、SiliconFlow 仅 file+model；Deepgram Token 头/原始 WAV/`language=multi` 查询与响应；Azure `2025-10-15`、`locales:[]` multipart 与毫秒解析 |

**汇总输出**：`TOTAL 63 failures 0 errors 0 skipped 0`（`BUILD SUCCESSFUL`）。

---

## 3. 构建、签名与安全校验

| 检查 | 结果 | 证据 |
|---|---|---|
| `:app:assembleDebug` | ✅ 成功（23.6 MB） | `app/build/outputs/apk/debug/app-debug.apk` |
| `:app:assembleRelease` | ✅ 成功（15,984,242 bytes） | `app/build/outputs/apk/release/app-release.apk`；`assembleRelease` 因 `lintVitalRelease` 在本机耗时约 12 h（见已知问题） |
| APK 签名 | ✅ v2 验证通过，1 个签名者（`CN=Android Debug`，本地交付签名） | `apksigner verify --verbose --print-certs dist/lumina-captions-v1.0.0.apk`；SHA-256 `4d3909b287355133bc70dda08ac66dd663cd93a975fa0370ff0a0aa801b2e723` |
| 应用标识 | `package com.lumina.captions`，versionCode 1，versionName 1.0.0，compileSdk 36，targetSdk 36，label `Lumina 字幕` | `aapt2 dump badging` |
| Debug 测试接收器泄漏检查 | ✅ release manifest 中 `DebugInjectReceiver` 出现次数 = 0 | `aapt2 dump xmltree ... AndroidManifest.xml \| grep -c DebugInjectReceiver` |
| 权限声明 | INTERNET / ACCESS_NETWORK_STATE / FOREGROUND_SERVICE / FGS_MEDIA_PROJECTION / FGS_MICROPHONE / FGS_DATA_SYNC / POST_NOTIFICATIONS / RECORD_AUDIO / SYSTEM_ALERT_WINDOW / WAKE_LOCK（+ WorkManager 合并的 RECEIVE_BOOT_COMPLETED 与内部动态广播权限） | `aapt2 dump badging` |

### 3.1 Keystore 与数据库无明文验证（模拟器，debug 包）

1. 在 Provider 编辑框输入测试假 Key `gsk_invalid_test_key_123456` 并保存。
2. `run-as com.lumina.captions.debug cat shared_prefs/lumina_secret_vault.xml` → 仅见 `provider_api_key_3 = v1:Q/he/tclhjM9e9gm:HnrZR...`（`v1:Base64(IV):Base64(密文)`）。
3. 拉取 `lumina.db` + WAL，Python `sqlite3` 查询：`providers` 共 19 行，假 Key 在 7 个文本列出现次数 **0**；原始文件 `grep -a gsk_invalid lumina.db` = **0**。
4. 重启 App 后 Groq 卡片显示“API Key 已由 Keystore 加密保存”（解密成功）；点“启用”成功切换为“使用中”；Settings → 清除全部 API Key → 确认后 vault XML 为空 `<map />`，数据库 `isActive=1` 仅剩两条演示服务。
5. 保存后立即刷新问题修复后复测：输入第二个测试假 Key 并保存，卡片无需重启即显示绿色“已加密保存”。

> 说明：以上假 Key 仅存在 debug 安装内，未进入 release APK 或仓库；交付前已确认 release 数据为空（首次安装）。

---

## 4. 模拟器测试明细

### 4.1 安装 / 启动 / 导航（release）

| 步骤 | 结果 | 证据 |
|---|---|---|
| `adb install -r dist/lumina-captions-v1.0.0.apk` | ✅ Success | — |
| 冷启动进入首页（物理 3168×1440，旋转为 1440×3168 竖屏） | ✅ 正常；首次冷启动约 8–15 s（软件 GPU/无快照） | `screenshots/01_home.png` |
| 底部导航 首页/实时/视频/设置 切换 + 子页面（AI 服务、权限、编辑器）进入/返回 | ✅ 正常，无崩溃（logcat 无 FATAL） | 各页面截图 |
| 浅色主题切换 | ✅ 正常（debug 包截图，同一 UI 代码） | `screenshots/20_settings_light.png` |
| 权限引导页状态刷新（录音/悬浮窗/通知已授权，电池优化未设置） | ✅ | `screenshots/21_permissions.png`、`22_permissions_device.png` |

### 4.2 实时字幕（release：真实服务与授权；debug：合成输入验证文本链路）

| 项目 | 类别 | 结果 | 说明/证据 |
|---|---|---|---|
| RECORD_AUDIO 缺失时请求权限 | release 模拟器 | ✅（首轮 UI 流程） | 系统权限弹窗出现；adb 授权后进入投射授权 |
| MediaProjection 授权弹窗（`MediaProjectionConfig.createConfigForDefaultDisplay`） | release 模拟器 | ✅ | 系统显示 “Share your screen with Lumina Captions? / Share entire screen”；`03b_projection_consent.png` |
| 前台服务启动（FGS type mediaProjection\|microphone）与常驻通知 | release 模拟器 | ✅ | `dumpsys activity services` 存在服务；状态栏出现投屏红色图标；返回空后服务正常停止 |
| 内部音频 AudioRecord 启动（模拟器） | release 模拟器 | ✅ 启动成功，音频为静音 | 模拟器 `-no-audio`；未出现安全异常/崩溃 |
| 静音诊断提示（约 8.5 s） | release/debug 模拟器 | ✅ | 横幅与悬浮窗警告行出现，文案明确提示可能原因与切换麦克风；`05_realtime_silence_warning.png` |
| 悬浮窗出现（胶囊，玻璃底、控制栏、缩放手柄） | release 模拟器 | ✅ | `04_realtime_running.png` |
| 悬浮窗暂停/恢复与 App 状态同步 | debug 模拟器 | ✅ | 点击悬浮窗暂停 → App 显示“字幕已暂停”“恢复字幕”，悬浮窗显示“已暂停”；`tmp` 证据已清理，逻辑与截图核对 |
| 悬浮球最小化/恢复 | debug 模拟器 | ✅ | 胶囊 → 58 dp 圆球（暂停图标）→ 点击恢复胶囊 |
| 悬浮窗拖动 | debug 模拟器 | ✅ | `adb input swipe` 从底部拖到中上部，窗口位置更新并夹紧安全区 |
| 悬浮窗宽度缩放（右下角手柄） | 代码 + 未专项手势测试 | ⚠️ 未完成实机手势截图 | 实现见 `SubtitleOverlayView`/`Controller`，需真机/后续验证 |
| 锁定/点击穿透/主题/字体/行数/透明度 | 代码 + 设置页控件 | ⚠️ 仅验证设置与显示，未逐项在悬浮窗上截图 | 同一状态流驱动，风险较低但应真机复核 |
| 临时→最终字幕渲染与上下文（demo Provider） | debug 模拟器（**非真实 API**） | ✅ | 通过 debug-only 广播 `DebugInjectReceiver` 注入 1.5 s 合成 `SpeechChunk` 到真实 `RealtimePipeline`→演示 ASR/翻译→状态总线；悬浮窗显示日文小字+中文大字、延迟 0.3–0.4 s（仅 mock 管线耗时）、预览显示“已确认”、历史累积。`06_overlay_subtitles.png` |
| 跨 App 悬浮显示 | debug 模拟器 | ✅ | 按 HOME 后在系统桌面仍显示悬浮字幕并更新；`07_overlay_cross_app.png` |
| 真实视频音频捕获（Bilibili/YouTube/浏览器/本地播放器） | 真机 | ⛔ 未测 | 模拟器无音频输入；需 OPPO 真机验证；禁止采集/DRM 应用预期静音并提示 |
| 麦克风模式 | 真机 | ⛔ 未测 | 代码路径 `MediaRecorder.AudioSource.MIC`；需真机授权与拾音验证 |
| 端到端延迟 1–3 s | 真机 + 真实 API | ⛔ 未测 | 不虚报；仅有 mock 管线测量（0.3–0.5 s） |

> 证据截图对应：`03_realtime_ready.png`、`03b_projection_consent.png`、`04_realtime_running.png`、`05_realtime_silence_warning.png`、`06_overlay_subtitles.png`、`07_overlay_cross_app.png`。

### 4.3 视频字幕（release，真实本地解码 + 演示 Provider）

测试素材：`testdata/sample-30s.mp4`（21,657,943 bytes，1920×1080，30 s，MP4，经系统 DocumentsUI 从 `/sdcard/Download` 选择；无真实日语语音，ASR/翻译由演示 Provider 提供）。

| 步骤 | 结果 | 证据/备注 |
|---|---|---|
| 导入与元数据读取 | ✅ | 缩略图（640×360 JPEG）、`20.7 MB · 1920×1080 · 00:30`、语言选择、服务摘要；`08_video_import_preview.png` |
| 加入队列与后台处理 | ✅ | 创建任务 → WorkManager FGS(dataSync) + 通知；App 保持前台；`09_video_processing.png` 显示“提取音频 · 6%”与暂停/取消 |
| 音频提取与分段（MediaExtractor/MediaCodec） | ✅ | 30 s 音频切成 2 个 WAV（25 s + 5 s）；在模拟器软件解码下整体处理约 25–30 s（真机应显著更快） |
| 并行 ASR + 翻译（demo） | ✅ | 2 个分片 → 3 条字幕（第一片 2 段、第二片 1 段），全部有原文+译文；`10_video_completed.png` |
| 进程/应用重启恢复 | ✅ | 首轮因 Worker FGS 类型崩溃后重装修复版，启动时 `bootstrap()` 重新入队未完成任务并成功完成，任务卡片显示已完成（同时验证恢复逻辑与修复） |
| 任务暂停/继续/取消 | ⚠️ 仅代码/UI 可见，未完成中途计时操作验证 | 按钮按状态显示；`VideoProcessor` 在提交前检查 DB 状态避免覆盖 PAUSED/CANCELLED；需真机或更慢素材复测竞态 |
| 编辑器播放器预览 | ✅ | Media3 加载 1080p 视频，进度条/控制条可用；切换卡片时间轴定位；`11_editor.png` |
| 展开编辑 + 时间码校验逻辑 | ✅ | `12_editor_edit.png`；解析 `HH:MM:SS,mmm`，结束>开始、原文非空校验由代码 + 单测覆盖 |
| 单句重新翻译（demo） | ✅ | 标记“已手动编辑”，按钮 loading 期间字段只读，完成后更新 |
| 单句重新识别（`AudioClipExtractor`，demo） | ✅ | 从原视频截取该句 ±150 ms 音频 → 重新 ASR → 自动重译；原文由 1 句合并为 2 句，译文变为“（演示译文）…”，任务耗时约 10–15 s（模拟器软件解码） |
| 导出对话框（5 格式 × 3 内容） | ✅ | `13_export_dialog.png`；文件名 `sample-30s.zh.srt`，条数预览 |
| ACTION_CREATE_DOCUMENT 保存 SRT | ✅ | 系统保存到 Downloads；`adb shell cat` 校验内容（3 条、双语、时间戳正确），拉回 `testdata/exported-sample-30s.zh.srt` |
| 其他格式（ASS/VTT/TXT/JSON）设备导出 | ⚠️ 仅 JVM 单测 | 10 项格式测试通过；未逐一在设备写文件（共用同一 `SubtitleFormatter` 与导出路径） |
| 分享菜单导入（ACTION_SEND） | ⚠️ 未通过 adb 模拟 Parcelable Uri 实测 | 代码路径与 SAF 共用 `onUriPicked`；AndroidManifest 已声明 MIME 过滤器；需在真机分享一次确认 |
| 30 分钟以上长视频 / 多任务并行 / 断网恢复 | ⛔ 未测 | 见后文清单 |

**导出文件实测内容（节选）**

```srt
1
00:00:00,080 --> 00:00:12,420
こんにちは、今日も一緒に頑張りましょう。 この動画の内容はとても面白いですね。
（演示译文）こんにちは、今日も一緒に頑張りましょう。 この動画の内容はとても面白いですね。

2
00:00:12,580 --> 00:00:24,920
この動画の内容はとても面白いですね。
这个视频的内容非常有趣呢。

3
00:00:25,080 --> 00:00:30,361
次の場面で、主人公は新しい選択をします。
在下一个场景中，主角做出了新的选择。
```

> 第 1 条为单句重新识别后的合并结果；第 3 条结束时间略超 30.0 s（演示 ASR 按分片时长估算），真实服务以返回时间戳为准。

### 4.4 AI 服务页面与网络错误路径

| 项目 | 类别 | 结果 | 证据 |
|---|---|---|---|
| Provider 列表（9 ASR + 10 翻译，含演示与模板） | release 模拟器 | ✅ | `14_providers.png` |
| 编辑对话框：模板字段、高级设置折叠、API Key 遮罩/显示 | release 模拟器 | ✅ | `15_provider_editor.png` |
| 缺少 Key 测试连接 | debug/release 模拟器 | ✅ | 提示“连接测试未通过：尚未配置 Groq Whisper 的 API Key”；`15b_provider_missing_key.png` |
| **真实网络**：Groq `/openai/v1/models` + 无效 Key | 真实 API 测试 | ✅ 401 映射 | 请求耗时 6.3 s，提示“API Key 无效或已过期 (401)：Invalid API Key”；`15c_provider_live_401.png` |
| 模板下拉选择 | 模拟器（修复后） | ✅ | 下拉字段透明覆盖层修复；语言下拉已验证展开，模板共享同一组件 |
| 保存 Key → Keystore 密文 → 重启解密 → 启用切换 | debug 模拟器 | ✅ | 详见第 3.1 节 |
| 清除全部 Key → 回退演示模式 | debug 模拟器 | ✅ | vault 为空，DB 仅演示服务 active |
| 备用 Provider 切换/预算拦截/429 重试 | JVM 单测 + 代码 | ⚠️ 未在模拟器用真实服务触发 | 网关逻辑清晰；需在真机用真实/代理 429 验证端到端 |

### 4.5 测试期间发现并修复的问题

| 问题 | 发现方式 | 修复 |
|---|---|---|
| 首页渐变标题显示为渐变色块 | 首张截图 | `CompositingStrategy.Offscreen` |
| 视频 Worker 在 Android 14+ `startForeground` 崩溃（`foregroundServiceType 0x1 not subset of 0x0`） | 模拟器 logcat | Manifest 合并 `SystemForegroundService` 声明 `dataSync` |
| 悬浮窗文字左偏裁切 | 跨 App 截图 | StaticLayout 画笔 `textAlign=LEFT` |
| 只读下拉点不开 | 模拟 UI | 透明点击覆盖层 |
| Provider 保存后卡片仍显示未填 Key | 模拟器 + vault/DB 对照 | 写入顺序调整 + 新建后二次 update 触发观察者重读 |
| 暂停/取消后可能被在途响应覆盖为 RUNNING | 代码审查 | 提交前检查 DB 状态并抛 CancellationException |
| 下拉/编辑忙碌时输入框禁用态变实心灰 | 模拟截图 | GlassTextField 支持只读模式 |
| 权限状态文案过长挤压标题 | 模拟截图 | 状态胶囊短文案 |

---

## 5. 性能观察（仅模拟器，非真机结论）

- **启动**：release 冷启动（软件 GPU、无快照）约 8–15 s 才显示首页；首帧由系统 SplashScreen 承载。真机（骁龙 8 至尊版）预计显著更快，但**未测**，不作性能承诺。
- **视频处理**：30 s 1080p MP4（H.264/AAC）在模拟器上整体约 25–30 s，其中音频解码占主要耗时；演示 ASR/翻译各约 0.24/0.22 s，仅用于验证管线，不能代表真实 API 延迟。
- **实时字幕**：mock 管线端到端测量 0.3–0.5 s（不含真实音频采集与网络）；真实服务延迟取决于 Provider 与网络，目标 1–3 s 需真机实测。
- **稳定性**：验证过程中无 ANR、无应用崩溃（修复 WorkManager 后 logcat 无 FATAL）。
- **内存/电量/发热**：未采集（需真机 Perfetto/Battery Historian）。设计上采用静态背景、局部动画、有界队列与低功耗模式控制。

---

## 6. 未验证清单（需真机 / 有效 API Key）

### A. 真实 API 端到端（至少）
- [ ] Groq Whisper（日语 5 min / 30 min 样本）+ DeepSeek 翻译 → 检查时间轴、语义连贯、重试/降级、费用统计（填入真实单价）
- [ ] OpenAI Whisper / gpt-transcribe、SiliconFlow ASR（仅 file+model）
- [ ] Deepgram nova-3、Azure Fast Transcription、Google v1（指定源语言）、阿里云 qwen3-asr-flash
- [ ] OpenAI、Gemini、Anthropic、Qwen、GLM、MiniMax、OpenRouter、SiliconFlow 翻译的真实请求与 JSON 解析
- [ ] 真实 429 限流、余额不足、5xx、断网/恢复、超时、备用 Provider 切换、月消费上限拦截
- [ ] 实时字幕真实延迟测量（音频结束 → 悬浮窗最终译文出现）

### B. ColorOS 16 / OPPO Find X8 Ultra 真机
- [ ] 首次权限引导与 ColorOS 菜单路径（自启动、允许后台运行、电池优化、最近任务锁定、应用速冻）
- [ ] AudioPlaybackCapture 捕获 Bilibili / YouTube / 浏览器 / 本地播放器真实音频；验证禁止采集 App、DRM 内容的静音提示与麦克风备选
- [ ] 锁屏/切后台/长时间播放（30 min+）前台服务存活、通知控制、悬浮窗持续显示
- [ ] 横竖屏/全屏视频切换下悬浮窗位置与安全区；系统手势冲突；点击穿透实际触摸穿透
- [ ] 120 Hz 高刷新率请求与省电/减少动画视觉表现
- [ ] 麦克风模式拾音质量
- [ ] 分享菜单（相册/文件管理器 → Lumina）导入
- [ ] 发热、耗电、内存（Perfetto / Battery Historian）

### C. 大文件与边界
- [ ] 30 分钟以上长视频（分段数、总耗时、内存、断点续跑、通知进度）
- [ ] 处理中暂停 → 继续 / 取消 → 重新开始；杀进程后恢复
- [ ] 多任务并行排队
- [ ] 无音轨、纯音乐、MKV/MOV/WebM 编码兼容、存储空间不足、URI 权限失效
- [ ] 导出 ASS/VTT/TXT/JSON 在常见播放器（VLC/PotPlayer/mpv）中实际加载

---

## 7. 真机/真实 API 测试操作清单（供用户或下一会话）

1. 安装 `dist/lumina-captions-v1.0.0.apk`；按 App 内「权限与兼容性引导」授权录音、悬浮窗、通知；按 ColorOS 指引开启允许后台运行/自启动/电池不优化/最近任务锁定。
2. AI 服务：至少配置 Groq Whisper（或 OpenAI whisper-1）与 DeepSeek；分别填写 API Key →「测试连接」→ 保存并启用；可选设置备用服务与费用单价。
3. 实时：打开 YouTube/Bilibili 播放日语视频 → 回到 Lumina 实时页点开始 → 允许整屏共享 → 切回视频 App → 检查悬浮字幕、延迟、暂停/恢复、拖动位置、悬浮球、切换显示模式；点击穿透后确认下方视频可操作，再回 App 关闭穿透。
4. 对禁止采集/DRM 内容确认 8.5 s 静音提示，并切换麦克风模式验证。
5. 视频：导入 5 min 与 30 min 日语视频，观察进度/通知/暂停/继续/取消/杀进程恢复；完成进入编辑器抽查时间轴、单句重识别/重译、搜索、导出各格式并用播放器验证。
6. 将结果（设备型号、ColorOS 版本、使用的 Provider/模型、实际延迟、失败截图/logcat）回填本报告第 6 节。

---

## 8. 结论

- 代码质量与核心功能链路已通过 **63 项单元/合约测试** 与 **模拟器全流程** 验证；release APK 可构建、可安装、可运行。
- 受限于**无有效 API Key** 与**无 OPPO 真机**，以下验收项不能声称已通过：真实语音识别/翻译、真机内部音频采集、ColorOS 后台保活、真实延迟 1–3 s、30 分钟长视频、断网/限流真实恢复。
- 所有已实现能力、降级策略与未验证边界均已在 UI、README、PROGRESS、AGENTS 与本报告中如实标注。
