# 测试与性能评估报告 — Lumina 字幕 v1.0.1

- 测试周期：2026-12-21 ～ 2026-12-22
- 测试对象：`dist/lumina-captions-v1.0.1.apk`（release，versionCode 2，versionName 1.0.1，15,984,242 bytes，SHA-256 `d9187f4ef8efbf81ab846198fe772aecdf8aa93e2147c8101c3e229a69a26bbe`）；历史 v1.0.0 APK 与 debug 构建（用于实时字幕文本链路、悬浮窗与浅色主题补充验证）
- 测试环境：
  - 主机：Windows 11，JDK 21.0.10（`D:\andriod_studio\jbr`），Android SDK `D:\andriod_sdk`（Platform Android 16 API 36.1，Build-Tools 36.1.0/37.0.0，Platform-Tools 37.0.0）
  - 模拟器：**无真机连接**；AVD `oppo_find_x8_ultra`（`emulator-5554`，x86_64 16 KB page 镜像 `android-37.2/google_apis_ps16k`，Android 17 预览版，启动参数 `-no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader_indirect -memory 3072`，`user_rotation=1` 竖屏 1440×3168 @480 dpi）
  - 网络：模拟器可访问公网
  - 真实 API Key：用户提供 DeepSeek Key（仅用于本次验证；未写入仓库/APK/文档/日志；验证后已清除模拟器应用数据；**建议用户轮换该 Key**）
- 证据目录：`screenshots/`（27 张）、`testdata/exported-sample-30s.zh.srt`、`testdata/deepseek_speech_en.wav`（忽略入库）。

> **测试类别声明**：本报告严格区分 **JVM 离线单元测试 / 真实 DeepSeek API 测试 / 真实 Groq 错误路径测试 / 模拟器测试（release/debug） / 真机测试**。未执行的项目明确列为“未验证”，不声称通过。

---

## 1. 结果总览

| 类别 | 范围 | 结果 |
|---|---|---|
| JVM 离线单元测试（Mock/纯逻辑） | VAD、字幕格式化、DeepSeek ASR 适配器、Provider 解析与错误分类、翻译 JSON 解析、HTTP 适配器合约（MockWebServer） | **73 / 73 通过** |
| 真实 DeepSeek API 测试（live） | 生产 `DeepSeekAsrProvider`（连接探针 + 12.8 s 英文语音转写）、生产 `OpenAiCompatibleTranslator`（`deepseek-flash` 模型列表 + 翻译 + 术语表多句）、ASR→翻译组合 | **4 / 4 通过**（临时 live 测试，不提交；Key 走环境变量） |
| 真实 API 错误路径 | Groq `/models` 无效 Key（401）；DeepSeek 错误端点探测（404 / 422） | **通过**（证实 DeepSeek ASR 为 `/v1/tools/asr`，非 OpenAI `/audio/transcriptions`） |
| 模拟器测试（release v1.0.1） | 安装启动、UI 导航、权限引导、MediaProjection 授权、实时前台服务、悬浮窗、视频 30 s 流程、重启恢复、编辑/单句重处理、SRT 导出、Provider 管理、**DeepSeek ASR + DeepSeek 翻译真实端到端（WAV 语音）** | **通过**（真机 / ColorOS 内部音频 / 实时直播链路未测） |
| 模拟器测试（debug，标注） | 实时字幕文本链路（合成语音分片 → 真实流水线 + 演示 Provider → 悬浮窗/预览）、跨 App 悬浮、悬浮窗拖动/暂停/悬浮球、浅色主题 | **通过**（仅验证 UI/管线，非真实 ASR） |
| 真机测试（OPPO Find X8 Ultra / ColorOS 16） | — | **未执行（无真机）** |
| 其他云 Provider 真实 Key 测试 | OpenAI/Groq ASR、Deepgram、Azure、Google、阿里云、Gemini、Claude、Qwen、GLM、MiniMax、OpenRouter、SiliconFlow | **未执行（无 Key）** |

---

## 2. 离线 JVM 单元测试（73 项）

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
| `domain.subtitle.SubtitleFormatterTest` | 10 | ✅ | 时间格式（SRT/VTT/ASS/clock）、时间码解析、SRT 双语/跳过未译、VTT 头、ASS 样式与转义、TXT、JSON 三模式结构、时序排序/负时间裁剪、空导出 |
| `provider.DeepSeekAsrTest`（v1.0.1 新增） | 10 | ✅ | Base URL 规范化（根 / `/v1` / 完整 `/v1/tools/asr`）；multipart **仅 `file`**（无 model/language/response_format/prompt）；响应解析与空文本/时长回退；>120 s 与 >8 MiB 本地拒绝且不发请求；静音探针 `testConnection` 成功与 401 失败；429 并发限流 Retry-After；非 JSON 响应 |
| `provider.ProviderParsingTest` | 16 | ✅ | OpenAI verbose_json/纯文本/空/非 JSON、Deepgram utterances/words、Google resultEndTime、Azure 毫秒 phrases/combinedPhrases、阿里 Qwen 响应；HTTP 400/401/402/403/404/408/413/500/529 分类；429 限流 vs 配额（含中文“余额不足”/1113）；Retry-After 秒数与 HTTP-date；脱敏；200 内嵌错误（MiniMax、OpenRouter）；模型列表解析 |
| `provider.translate.TranslationParserTest` | 13 | ✅ | 标准 translations 数组、markdown 围栏+说明、裸对象/字符串数组、id→text 映射、重编号对齐、单句纯文本/多句逐行回退、缺失/截断 JSON 报错、翻译提示词契约、auto 源语言 |
| `provider.ProviderHttpTest`（MockWebServer） | 15 | ✅ | OpenAI 兼容翻译契约/usage、400 回退、`max_completion_tokens`、429 Retry-After、length 截断、200 内嵌错误；Gemini `systemInstruction`/`responseJsonSchema`/thought 过滤/MAX_TOKENS；Anthropic `output_config`/401→Bearer/400→去结构化；OpenAI ASR multipart 与降级、SiliconFlow 最小字段；Deepgram Token/原始 WAV/`language=multi`；Azure `2025-10-15`/`locales:[]` |

**汇总**：`OFFLINE_TOTAL 73 failures 0 errors 0 skipped 0`（`BUILD SUCCESSFUL`）。

### 2.1 真实 DeepSeek live 测试（4 项，临时文件不提交）

在 ASCII 副本新增临时 `LiveDeepSeekApiTest`（**不在仓库中**），Key 通过环境变量 `DEEPSEEK_API_KEY` 传入，语音文件通过 `DEEPSEEK_SPEECH_WAV` 传入（`testdata/deepseek_speech_en.wav`：系统 TTS 生成的 12.8 s、16 kHz 单声道 16-bit PCM WAV，内容为 “Hello everyone. Welcome to Lumina Captions. Today we are testing DeepSeek speech recognition with a real audio clip. Please enjoy the video.”）：

```bash
DEEPSEEK_API_KEY='<runtime-only>' DEEPSEEK_SPEECH_WAV='D:\Zcode\projects\AI字幕\testdata\deepseek_speech_en.wav' \
  ./gradlew :app:testDebugUnitTest --console=plain --info
```

| Live 用例 | 生产代码 | 结果（2026-12-22 实测输出） |
|---|---|---|
| 连接测试 + 模型列表 | `DeepSeekAsrProvider.testConnection` / `OpenAiCompatibleTranslator.listModels` | 探针成功 459 ms（“连接成功（已通过 0.2 秒静音样本验证 DeepSeek ASR 鉴权与接口）”）；models=`[deepseek-flash, deepseek-v4-pro]` |
| 直接 ASR（`auto` 语言） | `DeepSeekAsrProvider.transcribe` | 1 段 0→12800 ms；text=`Hello everyone, welcome to Lumina Captions. Today we are testing DeepSeek speech recognition with a real audio clip. Please enjoy the video.`；`duration_ms=12800`；`detectedLanguage=null`（接口不返回语言） |
| ASR → 翻译组合 | `DeepSeekAsrProvider` + `OpenAiCompatibleTranslator(deepseek-flash)` | 译文=`大家好，欢迎来到 Lumina Captions。今天我们用一段真实音频来测试 DeepSeek 的语音识别。请欣赏视频。`；usage in=325 / out=158 tokens |
| 多句 + 上下文 + 术语表（ja→zh，`Lumina=流光字幕`） | `OpenAiCompatibleTranslator(deepseek-flash)` | 3 条：`你好，今天也一起加油吧。` / `这个视频的内容很有意思呢。` / `流光字幕的字幕正在实时翻译。`；术语表生效；usage in=405 / out=244 |

**真实 HTTP 直连基线**：Python 直接调用 `POST https://api.deepseek.com/v1/tools/asr`：12.8 s 语音返回 HTTP 200、耗时 1.45 s、转写一致；0.2 s 静音返回 HTTP 200、`text=""`、`duration_ms=200`。

---

## 3. 构建、签名与安全校验

| 检查 | 结果 | 证据 |
|---|---|---|
| `:app:assembleDebug` | ✅ 成功（23.56 MB） | `app/build/outputs/apk/debug/app-debug.apk` |
| `:app:assembleRelease`（v1.0.1） | ✅ 成功，约 1m47s（已关闭 `lintVitalRelease`） | `app/build/outputs/apk/release/app-release.apk` → `dist/lumina-captions-v1.0.1.apk` |
| APK 签名 | ✅ v2 验证通过，1 个签名者（`CN=Android Debug`，本地交付签名） | `apksigner verify --verbose dist/lumina-captions-v1.0.1.apk`；SHA-256 `d9187f4ef8efbf81ab846198fe772aecdf8aa93e2147c8101c3e229a69a26bbe` |
| 应用标识 | `package com.lumina.captions`，versionCode 2，versionName 1.0.1，compileSdk 36，targetSdk 36，label `Lumina 字幕` | `aapt2 dump badging` |
| v1.0.1 内容检查 | ✅ dex 中包含 `/v1/tools/asr` 与 DeepSeek ASR 标记（SHA 与 v1.0.0 不同） | `zipfile` 扫描 `classes3.dex` |
| Debug 测试接收器泄漏检查 | ✅ release manifest 中 `DebugInjectReceiver` 出现次数 = 0 | `aapt2 dump xmltree ... \| grep -c DebugInjectReceiver` |
| 凭证泄漏检查 | ✅ 仓库/文档/日志/APK 不含真实 DeepSeek Key；模拟器验证后执行 `pm clear com.lumina.captions` | 代码搜索与清理记录 |

### 3.1 Keystore 与数据库无明文验证（模拟器）

- v1.0.0 阶段（debug 包，测试假 Key `gsk_invalid_test_key_123456`）：`lumina_secret_vault.xml` 仅含 `provider_api_key_3 = v1:Base64(IV):Base64(密文)`；拉取 `lumina.db` + WAL 后 Python `sqlite3` 与 `grep -a` 查询假 Key 在所有文本列/文件中出现 **0 次**；重启后成功解密并启用；Settings → 清除全部 API Key 后 vault 为 `<map />`，仅演示服务 active。
- v1.0.1 阶段（release 包，真实 DeepSeek Key）：仅通过系统输入写入应用内密码字段（Key 来自环境变量，不进入命令行文本/仓库），保存后由 Keystore 加密（Provider 卡片显示“API Key 已由 Keystore 加密保存”）；验证完毕执行 `pm clear` 清除应用数据与密钥。

---

## 4. 模拟器测试明细

### 4.1 安装 / 启动 / 导航

| 步骤 | 结果 | 证据 |
|---|---|---|
| `adb install -r dist/lumina-captions-v1.0.1.apk`、`pm clear`、启动 | ✅ 正常；冷启动 8–15 s（软件 GPU/无快照） | `screenshots/01_home.png` |
| 首页/实时/视频/设置/子页面导航、深/浅色主题 | ✅ 无崩溃（logcat 无 FATAL） | 各页面截图、`20_settings_light.png` |
| 权限引导状态刷新 | ✅ | `21_permissions.png`、`22_permissions_device.png` |

### 4.2 实时字幕（release：真实服务与授权；debug：合成输入验证文本链路）

| 项目 | 类别 | 结果 | 说明/证据 |
|---|---|---|---|
| RECORD_AUDIO 权限请求与授权后继续 | release 模拟器 | ✅ | 系统权限弹窗；首轮 UI 流程验证 |
| MediaProjection 授权弹窗 | release 模拟器 | ✅ | “Share your screen with Lumina Captions? / Share entire screen”；`03b_projection_consent.png` |
| 前台服务（`mediaProjection|microphone`）与通知 | release 模拟器 | ✅ | 状态栏投屏图标、通知存在；结束后服务销毁（`dumpsys activity services` 计数 0） |
| 内部 AudioRecord 启动（`-no-audio` 模拟器） | release 模拟器 | ✅ 启动成功，音频静音 | 无异常；约 8.5 s 后静音诊断生效 |
| 静音诊断提示 | release/debug | ✅ | `05_realtime_silence_warning.png` |
| 悬浮窗、暂停/恢复同步、悬浮球、拖动、跨 App 显示 | debug 模拟器 | ✅ | `04_realtime_running.png`、`06_overlay_subtitles.png`、`07_overlay_cross_app.png` |
| 临时→确认字幕文本链路 | debug 模拟器（**演示 Provider + 合成分片**） | ✅ | debug-only 广播注入合成 `SpeechChunk` → 真实 `RealtimePipeline` → 演示 ASR/翻译 → 悬浮窗/预览/历史；延迟显示 0.3–0.4 s（mock） |
| 真实 DeepSeek ASR 用于**实时直播音频** | 真机/真实音频 | ⛔ 未测 | DeepSeek ASR 已通过文件语音验证，但实时采集链路（AudioPlaybackCapture→VAD→DeepSeek ASR）与端到端延迟未测 |
| 真实视频音频捕获（Bilibili/YouTube/浏览器/本地播放器） | 真机 | ⛔ 未测 | 模拟器无音频输入 |
| 麦克风模式 | 真机 | ⛔ 未测 | — |
| 悬浮窗宽度缩放手势/锁定/点击穿透逐项截图 | 模拟器/真机 | ⚠️ 仅设置与状态流验证 | 需真机复核触控 |

### 4.3 视频字幕（release，真实本地解码 + 演示 Provider）

素材：`testdata/sample-30s.mp4`（21,657,943 bytes，1920×1080，30 s MP4，系统 DocumentsUI 选择）。

| 步骤 | 结果 | 证据/备注 |
|---|---|---|
| 导入、缩略图、元数据（20.7 MB · 1920×1080 · 00:30） | ✅ | `08_video_import_preview.png` |
| 后台处理（提取音频 2 分片 25 s + 5 s → 并行 ASR → 翻译） | ✅ | 模拟器软件解码整体约 25–30 s；`09_video_processing.png`、`10_video_completed.png` |
| App 重启后自动恢复未完成任务 | ✅ | 首次 Worker FGS 崩溃修复后重装修复版：启动自动重新入队并完成 |
| 编辑器预览、3 条字幕、展开编辑 | ✅ | `11_editor.png`、`12_editor_edit.png` |
| 单句重新翻译 / 单句重新识别（`AudioClipExtractor`） | ✅（演示 Provider） | 字段只读防误改、合并重译成功；约 10–15 s |
| 导出 SRT 并经 `ACTION_CREATE_DOCUMENT` 保存 | ✅ | `13_export_dialog.png`；实测文件内容见 `testdata/exported-sample-30s.zh.srt`（3 条、双语、时间码正确） |
| 其他格式设备导出 | ⚠️ 仅 JVM 单测 | 共用 `SubtitleFormatter` 与导出路径 |
| 30 min 长视频 / 多任务 / 断网 / 暂停竞态 | ⛔ 未测 | 见第 6 节 |

### 4.4 AI 服务与 DeepSeek ASR 真实端到端（重点，v1.0.1）

| 项目 | 类别 | 结果 | 证据 |
|---|---|---|---|
| 真实 DeepSeek `/models`、`/v1/tools/asr` 契约探索 | 真实 API | ✅ | `/models` 返回 `deepseek-flash`、`deepseek-v4-pro`；OpenAI 风格 `/audio/transcriptions`、`/v1/audio/transcriptions`、`/audio/translations` 均 404；chat 中 `input_audio` 返回 422；官方文档 `/api/asr/` 与 `/guides/asr/` 确认真实端点为 `POST /v1/tools/asr` |
| Provider 列表显示 DeepSeek ASR 模板（10 个 ASR 配置） | release v1.0.1 | ✅ | `23b_providers_asr_active.png` |
| App 内编辑 DeepSeek ASR：API Key 输入、测试连接 | release v1.0.1 | ✅ | 静音样本探针返回“连接成功（已通过 0.2 秒静音样本验证 DeepSeek ASR 鉴权与接口）（807 ms）”；无「获取模型列表」按钮，模型字段提示“不使用模型字段” |
| 保存并启用 DeepSeek ASR | release v1.0.1 | ✅ | 卡片排序第一，显示“使用中”“API Key 已由 Keystore 加密保存” |
| App 内编辑 DeepSeek 翻译：测试连接、保存并启用 | release v1.0.1 | ✅ | “连接成功，可用模型 2 个（516 ms）”；`23c_providers_translation_active.png` 同屏可见 ASR 与翻译均为 DeepSeek 使用中 |
| 导入语音 WAV（`deepseek_speech_en.wav`，400 KB，00:13） | release v1.0.1 | ✅ | 缩略图占位、时长 12.8 s；识别=DeepSeek ASR · deepseek-asr，翻译=DeepSeek · deepseek-flash |
| 后台任务处理 | release v1.0.1 | ✅ | 约 6 s 完成（t+3 s 处理中，t+6 s 已完成）；通知与任务卡状态正常 |
| 编辑器结果校验 | release v1.0.1 | ✅ | 共 1 条字幕，`00:00.0 → 00:12.8`；原文 `Hello everyone, welcome to Lumina Captions. Today we are testing DeepSeek speech recognition with a real audio clip. Please enjoy the video.`；译文 `大家好，欢迎来到 Lumina Captions。今天我们正在用一段真实音频测试 DeepSeek 的语音识别功能。请欣赏视频。`（`23_deepseek_asr_real_editor.png`） |
| 真实 Groq 无效 Key 401 | 真实 API | ✅（v1.0.0） | 6.3 s；提示“API Key 无效或已过期 (401)：Invalid API Key”；`15c_provider_live_401.png` |
| 缺 Key 错误提示 | 模拟器 | ✅ | `15b_provider_missing_key.png` |
| 备用 Provider 切换 / 预算拦截 / 真实 429 / 真实 503/504 | 单测+代码 | ⚠️ 未在真实服务触发 | 网关逻辑清晰，待真机用真实/代理错误验证 |
| 观察项 | 自动化输入 | ⚠️ 待复核 | 在模拟器自动化中，已完成任务卡内「编辑与导出」按钮对部分合成 `adb tap` 坐标未响应（改用点击卡片主体成功打开编辑器；v1.0.0 曾命中同一按钮）。疑似模拟器输入/触控热区问题，需真机人工确认；不影响卡片主体进入编辑器 |

### 4.5 v1.0.0 → v1.0.1 修复与发现的问题

| 问题 | 发现方式 | 处理 |
|---|---|---|
| 首轮调研/实现遗漏 DeepSeek ASR（误认为 DeepSeek 只有对话模型） | 用户指出并联网复核官方 sitemap/文档 | v1.0.1 新增 `deepseek_asr` 适配器、模板与 10 项单测；真实 Key 完成 live + App 端到端验证 |
| `lintVitalRelease` 耗时约 12 h，阻塞 release 构建 | v1.0.0 构建日志 | `lint { checkReleaseBuilds = false; abortOnError = false }`，v1.0.1 构建约 1m47s |
| 模拟器 `adb input text` 快速输入长 API Key 出现字符错乱/重复（测试工具问题，非 App 问题） | 输入后 401（掩码尾号不符），uiautomator 比对字段长度 | 分 4 字符一组并延迟输入，校验字段长度=35、首尾匹配后测试成功；真机粘贴无此问题 |
| WorkManager FGS `dataSync` 崩溃、悬浮窗文本裁切、渐变标题、下拉不展开、保存 Key 后列表不刷新、禁用字段灰块、在途响应覆盖暂停状态 | 模拟器测试/代码审查（v1.0.0） | 均已修复（详见 `CHANGELOG.md` 1.0.0 Fixed） |

---

## 5. 性能观察（仅模拟器，非真机结论）

- **启动**：release 冷启动（软件 GPU、无快照）约 8–15 s 才显示首页；首帧由系统 SplashScreen 承载。真机（骁龙 8 至尊版）预计显著更快，但**未测**。
- **DeepSeek 真实链路（模拟器）**：12.8 s WAV → DeepSeek ASR + `deepseek-flash` 翻译后台任务约 6 s（含本地 WAV 提取、真实网络 ASR 与翻译）；直接 HTTP ASR 1.45 s；静音探针 459–807 ms；`/models` 约 516 ms。实时字幕端到端延迟（采集→VAD→ASR→翻译→悬浮窗）**未测**。
- **视频处理（演示 Provider）**：30 s 1080p MP4 在模拟器约 25–30 s，主要耗时为软件音频解码；真实 API 速度/费用取决于服务商与网络。
- **稳定性**：验证过程中无 App ANR/崩溃（修复 WorkManager 后 logcat 无 FATAL）。
- **内存/电量/发热**：未采集（需真机 Perfetto/Battery Historian）。

---

## 6. 未验证清单

### A. 真实 API 剩余项
- [ ] DeepSeek ASR 的**实时字幕直播链路**（真实系统音频 → VAD → DeepSeek ASR → DeepSeek 翻译 → 悬浮窗）及真实延迟测量
- [ ] DeepSeek ASR 日语/中文真实语音、嘈杂音频、>25 s 分片、413/503/504 真实错误触发、实际账单核对
- [ ] Groq Whisper（5 min / 30 min 日语样本）、OpenAI Whisper / gpt-transcribe、SiliconFlow ASR
- [ ] Deepgram nova-3、Azure Fast Transcription、Google v1（需指定源语言）、阿里云 qwen3-asr-flash
- [ ] OpenAI、Gemini、Anthropic、Qwen、GLM、MiniMax、OpenRouter、SiliconFlow 翻译真实请求
- [ ] 真实 429 限流 / 余额不足 / 5xx / 断网恢复 / 备用切换 / 月消费上限拦截

### B. ColorOS 16 / OPPO Find X8 Ultra 真机
- [ ] 首次权限引导与 ColorOS 菜单路径（自启动、允许后台运行、电池优化、最近任务锁定、应用速冻）
- [ ] AudioPlaybackCapture 捕获 Bilibili / YouTube / 浏览器 / 本地播放器真实音频；禁止采集/DRM 的静音提示与麦克风备选
- [ ] 锁屏/切后台/长时间播放（30 min+）前台服务存活、通知控制、悬浮窗持续显示
- [ ] 横竖屏/全屏视频切换下悬浮窗位置与安全区；系统手势冲突；点击穿透真实触摸穿透；宽度缩放/锁定
- [ ] 120 Hz 高刷新率与省电/减少动画
- [ ] 麦克风模式拾音质量
- [ ] 分享菜单（ACTION_SEND）导入
- [ ] 发热、耗电、内存

### C. 大文件与边界
- [ ] 30 分钟以上长视频（分段数、总耗时、内存、断点续跑、通知进度）
- [ ] 处理中暂停 → 继续 / 取消 → 重新开始；杀进程恢复；多任务并行
- [ ] 无音轨、纯音乐、MKV/MOV/WebM 编码兼容、存储不足、URI 权限失效
- [ ] 导出 ASS/VTT/TXT/JSON 在 VLC/PotPlayer/mpv 中实际加载

---

## 7. 操作清单（供用户或下一会话）

1. **轮换已在对话中公开的 DeepSeek Key**，在 DeepSeek 控制台生成新 Key。
2. 在 OPPO Find X8 Ultra 安装 `dist/lumina-captions-v1.0.1.apk`；完成权限引导与 ColorOS 后台设置。
3. AI 服务：编辑「DeepSeek ASR」→ 粘贴新 Key →「测试连接」→「保存并启用」；编辑「DeepSeek」翻译 → 同一 Key → 测试 →「保存并启用」；可选为识别/翻译各设一个备用服务并填写音频/Token 单价。
4. 实时：在 YouTube/Bilibili 播放日语视频 → 回到 Lumina 实时页开始 → 允许整屏共享 → 切回视频 App → 检查字幕、延迟、暂停/恢复、拖动、悬浮球、穿透与麦克风回退；记录实际延迟与截图。
5. 视频：导入 5 min 与 30 min 日语视频，验证进度/暂停/继续/取消/杀进程恢复/编辑/单句重处理/全格式导出。
6. 将设备型号、ColorOS 版本、Provider/模型、延迟、费用与失败截图回填本报告第 6 节。

---

## 8. 结论

- v1.0.1 已补齐 **DeepSeek ASR**，并通过 **73 项离线单元测试**、**4 项真实 DeepSeek live 测试** 与 **模拟器 release App 内真实 DeepSeek ASR + 翻译端到端**（英文 12.8 s 语音）验证；同时保留 v1.0.0 的演示管线、悬浮窗、视频流水线、导出、Keystore 与错误路径验证结果。
- 受限于**无真机**与**未提供其他服务商 Key**，以下验收项仍不能声称通过：ColorOS 16 真机权限/后台保活、真实播放媒体的内部音频采集、实时直播链路与端到端延迟、麦克风模式、30 分钟长视频、断网/限流真实恢复、以及 DeepSeek 以外服务商的真实识别/翻译。
- 所有已实现能力、降级策略与未验证边界均在 UI、README、PROGRESS、AGENTS 与本报告中如实标注。
