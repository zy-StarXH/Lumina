# 测试与性能评估报告 — Lumina 字幕 v1.3.0

- 测试周期：2026-12-21 ～ 2026-12-23
- 测试对象：`dist/lumina-captions-v1.3.0.apk`（release，versionCode 5，versionName 1.3.0，46,445,782 bytes，SHA-256 `ec148f04f4ddca3c03397db456ca8843cacab9aa33539eb33adc9a8342d07da0`）；历史 `v1.2.0`、`v1.1.0`、`v1.0.1` 记录保留
- 版本说明：**第 9 节 v1.1.0、第 10 节 v1.2.0（本地 ASR、Claude 截断修复）、第 11 节 v1.3.0（翻译思考模式关闭、延迟实测、实时先原文后译文）**；第 2–4 节 v1.0.1 为历史记录
- 测试环境：
  - 主机：Windows 11，JDK 21.0.10（`D:\andriod_studio\jbr`），Android SDK `D:\andriod_sdk`（Platform Android 16 API 36.1，Build-Tools 36.1.0/37.0.0，Platform-Tools 37.0.0）
  - 模拟器：**无真机连接**；AVD `oppo_find_x8_ultra`（`emulator-5554`，x86_64 16 KB page 镜像 `android-37.2/google_apis_ps16k`，Android 17 预览版，启动参数 `-no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader_indirect -memory 3072`，`user_rotation=1` 竖屏 1440×3168 @480 dpi）
  - 网络：模拟器可访问公网
  - 真实 API Key：用户提供的 DeepSeek Key（v1.0.1）与 OpenCode Go Key（v1.1.0）；均仅用于验证，未写入仓库/APK/文档/日志；验证后已清除模拟器应用数据；**建议用户轮换这两个 Key**
- 证据目录：`screenshots/`（19 张，含 v1.2.0 本地 ASR 验证 11–15 与 v1.3.0 思考开关 16）、`testdata/exported-sample-30s.zh.srt`、`testdata/deepseek_speech_en.wav`（忽略入库）。v1.0.1 旧霓虹截图已移除，保留在 git 历史。

> **测试类别声明**：本报告严格区分 **JVM 离线单元测试 / 真实 DeepSeek API 测试 / 真实 Groq 错误路径测试 / 模拟器测试（release/debug） / 真机测试**。未执行的项目明确列为“未验证”，不声称通过。

---

## 1. 结果总览

| 类别 | 范围 | 结果 |
|---|---|---|
| JVM 离线单元测试（Mock/纯逻辑） | VAD、字幕格式、DeepSeek ASR、OpenCode Go（12）、Provider 解析/错误分类、翻译解析、HTTP 合约、Claude 截断 4、本地模型目录 4、实时状态总线 3 | **96 / 96 通过**（v1.2.0 89；v1.1.0 81；v1.0.1 73） |
| 真实 OpenCode Go API 测试（live，v1.1.0） | 生产 `OpenCodeGoTranslator`：`/models`（40 个）、`testConnection`、`claude-haiku-5-5` 2 句 en→zh 含上下文/术语表 | **1 / 1 通过**（临时 live 测试不提交；Key 走 `OPENCODE_API_KEY`） |
| 真实 DeepSeek API 测试（live，v1.0.1） | 生产 `DeepSeekAsrProvider`（连接探针 + 12.8 s 英文语音转写）、生产 `OpenAiCompatibleTranslator`（`deepseek-flash` 模型列表 + 翻译 + 术语表多句）、ASR→翻译组合 | **4 / 4 通过**（临时 live 测试，不提交；Key 走环境变量） |
| 真实 API 错误路径 | Groq `/models` 无效 Key（401）；DeepSeek 错误端点探测（404 / 422） | **通过** |
| 模拟器测试（release v1.2.0） | 下载/校验/解压 Whisper Tiny → 使用此模型 → 导入 WAV → 本地离线识别生成字幕（截图 11–14）；debug 构建同时验证 SenseVoiceSmall 与 Whisper Tiny 离线识别（截图 15） | **通过**（真机/Whisper Base/真实日语/Claude 真实复测未测） |
| 模拟器测试（release v1.1.0，历史） | 安装启动、极简黑白首页/导航/设置/视频/实时、AI 服务分段+下拉+详情卡、OpenCode Go 配置/测试（40 模型）/启用、演示 ASR + OpenCode Go 视频翻译端到端、实时授权与黑白悬浮窗附着/拖动/静音提示 | **通过**（真机 / ColorOS 内部音频 / 直播真实 API 未测） |
| 模拟器测试（release v1.0.1，历史） | 安装启动、权限引导、MediaProjection 授权、实时前台服务、悬浮窗、30 s 视频全流程与重启恢复、编辑/单句重处理、SRT 导出、DeepSeek ASR + 翻译真实端到端 | **通过** |
| 模拟器测试（debug，v1.0.x 历史） | 实时字幕文本链路（合成语音分片 → 真实流水线 + 演示 Provider → 悬浮窗/预览）、跨 App 悬浮、浅色主题 | **通过**（仅 UI/管线，非真实 ASR） |
| 真机测试（OPPO Find X8 Ultra / ColorOS 16） | — | **未执行（无真机）** |
| 其他云 Provider 真实 Key 测试 | OpenAI/Groq ASR、Deepgram、Azure、Google、阿里云、Gemini、Claude、Qwen、GLM、MiniMax、OpenRouter、SiliconFlow | **未执行（无 Key）** |

---

## 2. 离线 JVM 单元测试（v1.3.0：96 项；v1.2.0：89；v1.1.0：81；v1.0.1：73）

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
| `provider.translate.AnthropicTruncationTest`（v1.2.0 新增） | 4 | ✅ | 2 条字幕批次 `stop_reason=max_tokens` 触发二分翻译并合并 usage；右半批携带左半批原文/译文上下文；单句截断时 `max_tokens` 从 1024→2048 翻倍重试；配置上限读取/16384 截断；两次仍截断返回 `TRUNCATED` 错误分类 |
| `domain.LocalAsrCatalogTest`（v1.2.0 新增） | 4 | ✅ | 至少 3 个模型/强制唯一 ID 与 URL；官方 SenseVoice/Whisper Tiny/Base SHA-256；本地 Provider 免 Key/免 HTTPS 且 `hasKey=true`；3 条本地模板覆盖目录模型并进入默认种子 |
| `provider.translate.OpenCodeGoTest`（v1.1.0 新增） | 8 | ✅ | Base URL 规范化（空/根/`/openai`/`/openai/v1`/自定义代理）；`/inference/go/openai/v1/chat/completions` 路径；`Authorization` + 默认 `User-Agent`/`x-opencode-session` + `response_format`；用户自定义头覆盖；JSON 模式 400 回退；`/models` 解析与 `testConnection`；缺少 Key 本地拒绝；401 分类 |
| `provider.translate.TranslationParserTest` | 13 | ✅ | 标准 translations 数组、markdown 围栏+说明、裸对象/字符串数组、id→text 映射、重编号对齐、单句纯文本/多句逐行回退、缺失/截断 JSON 报错、翻译提示词契约、auto 源语言 |
| `provider.ProviderHttpTest`（MockWebServer） | 15 | ✅ | OpenAI 兼容翻译契约/usage、400 回退、`max_completion_tokens`、429 Retry-After、length 截断、200 内嵌错误；Gemini `systemInstruction`/`responseJsonSchema`/thought 过滤/MAX_TOKENS；Anthropic `output_config`/401→Bearer/400→去结构化；OpenAI ASR multipart 与降级、SiliconFlow 最小字段；Deepgram Token/原始 WAV/`language=multi`；Azure `2025-10-15`/`locales:[]` |

**汇总**：v1.0.1 73 → v1.1.0 81 → v1.2.0 89 → **v1.3.0 96 failures 0 errors 0 skipped 0**（`BUILD SUCCESSFUL`，ASCII 副本 `D:/lumina_test_copy`）；v1.3.0 新增 `OpenCodeGoTest` 4 项与 `RealtimeStateBusTest` 3 项，详见第 11 节。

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

### 2.2 OpenCode Go live 测试（1 项，v1.1.0，临时文件不提交）

在 ASCII 副本新增临时 `OpenCodeGoLiveTest`（**不在仓库中**），Key 仅通过环境变量 `OPENCODE_API_KEY` 传入：

```bash
OPENCODE_API_KEY='<runtime-only>' ./gradlew :app:testDebugUnitTest --tests '*OpenCodeGoLiveTest*' --console=plain
```

| 项目 | 生产代码 | 结果（2026-12-23 实测输出） |
|---|---|---|
| 模型列表 | `OpenCodeGoTranslator.listModels` → `GET /inference/go/openai/v1/models` | 40 个模型；含 `claude-haiku-5-5`、`gpt-5.6-luna`、`glm-5.3-flash`、`deepseek-v4.1-flash`、`gemini-4-argon` 等 |
| 连接测试 | `OpenCodeGoTranslator.testConnection` | `ok=true`，362 ms，`连接成功，可用模型 40 个` |
| 翻译（2 句 en→zh，上下文 + 术语表 `Lumina→流光字幕`） | `OpenCodeGoTranslator.translate`（`claude-haiku-5-5`，`jsonMode=true`） | 1,062 ms；usage `inputTokens=541 / outputTokens=80`；`大家好，欢迎来到流光字幕。` / `今天我们将用真实的字幕翻译来测试 OpenCode Go 网关。` |

**预研探测（curl，2026-12-22）**：`gpt-5.6-luna` 2.28 s、`gpt-6-luna` 2.28 s、`glm-5.3-flash` 1.41 s（reasoning 169 tokens）、`minimax-m3.1-flash` 3.37 s、`deepseek-v4.1-flash` 4.58 s、`claude-haiku-5-5` 1.52 s（192/64 tokens，无 reasoning，选为默认）；`/go/v1/usage` 可正常返回（含 `opencode` 扩展字段）。

---

## 3. 构建、签名与安全校验

| 检查 | 结果 | 证据 |
|---|---|---|
| `:app:assembleRelease`（v1.1.0） | ✅ 成功，约 1m45s | `app/build/outputs/apk/release/app-release.apk` → `dist/lumina-captions-v1.1.0.apk`（15,967,070 bytes，versionCode 3，versionName 1.1.0） |
| v1.1.0 APK 签名 | ✅ v2 验证通过，1 个签名者（`CN=Android Debug`） | `apksigner verify --verbose dist/lumina-captions-v1.1.0.apk`；SHA-256 `d0c286ce8afc958a21fec09f25c4fe043964d1defdd7f5a87fe6c1aafd3f9129` |
| v1.1.0 泄漏检查 | ✅ release DEX 无 `DebugInjectReceiver`（0 命中）；仓库/文档/APK 无真实 OpenCode/DeepSeek Key；`oc_sk_` 仅出现在注释/提示文案/单测假 Key | `grep -a -c DebugInjectReceiver classes*.dex`、`oc_sk_` 扫描 |
| `:app:assembleDebug`（历史） | ✅ 成功（23.56 MB） | `app/build/outputs/apk/debug/app-debug.apk` |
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

> 说明：4.1–4.5 为 v1.0.x（霓虹/液态玻璃阶段）的历史记录，其中的旧截图文件名（如 `23*`、`screenshots/01_home.png` 的旧内容）已随 v1.1.0 极简黑白改版被替换/移除，原图保留在 git 历史；v1.1.0 的最新验证与截图见 2.2、4.6、第 9 节与 `screenshots/`。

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

### 4.6 v1.1.0 模拟器验证（release 最终包 + OpenCode Go 真实翻译）

| 验证项 | 结果 | 证据/说明 |
|---|---|---|
| 安装与启动 | ✅ | `adb install -r dist/lumina-captions-v1.1.0.apk`；`pm clear` 全新启动；纯黑启动页 + 白色字幕线条图标；首页极简黑白 |
| AI 服务分段/下拉 | ✅ | 分段「语音识别 / 翻译」；ASR 下拉 10 个配置、翻译下拉 11 个配置（含 OpenCode Go）；选中后详情卡显示接口地址/模型/密钥状态；演示配置隐藏“测试连接”；截图 02/02b/03/03b/03c |
| OpenCode Go 配置与连接 | ✅ | 选择 OpenCode Go → 编辑 → 4 字符一组输入 `oc_sk_…` Key（字段长度 51）→ 隐藏键盘 →「测试连接」→ `连接测试成功：连接成功，可用模型 40 个（7405 ms） · 返回 40 个模型` →「保存并启用」→ 密钥状态“已由 Keystore 加密保存”，详情卡显示“使用中”（截图 09） |
| 视频翻译端到端 | ✅ | 推送 `testdata/deepseek_speech_en.wav`（在模拟器中重命名为 `lumina_en.wav`）→ DocumentsUI 选择 → 草稿显示翻译 `OpenCode Go · claude-haiku-5-5` → 开始生成字幕 → 后台约 8 s 内完成（演示 ASR 日语示例源 + 真实 OpenCode Go 翻译）→ 编辑器显示 2 条字幕：`你好，今天也一起加油吧。` / `这个视频的内容非常有趣呢。`（截图 10） |
| 实时字幕与悬浮窗 | ✅ | `pm grant RECORD_AUDIO/POST_NOTIFICATIONS` + `appops SYSTEM_ALERT_WINDOW allow` → 开始实时字幕 → 系统 MediaProjection 整屏共享确认 → 前台服务运行 → 黑白悬浮胶囊附着，可拖动到屏幕中部；约 8 s 后静音警告如期出现；截图 06/07/08 |
| 清理 | ✅ | `am force-stop com.lumina.captions` + `pm clear com.lumina.captions`；删除 `/sdcard/Download/lumina_en.wav`；关闭模拟器 |
| 未测 | — | 真机、真实媒体音频直播、真实日语/中文语音、长视频与多任务边界 |

> 备注：模拟器为软件 GPU/网络，OpenCode `testConnection` 约 7.4 s（同一适配器 JVM 直连 362 ms）；视频任务使用演示 ASR，因此原文为内置日语示例句，但中文译文确由真实 OpenCode Go 生成。

---

## 5. 性能观察（仅模拟器，非真机结论）

- **启动**：release 冷启动（软件 GPU、无快照）约 8–15 s 才显示首页；首帧由系统 SplashScreen 承载。真机（骁龙 8 至尊版）预计显著更快，但**未测**。
- **DeepSeek 真实链路（模拟器）**：12.8 s WAV → DeepSeek ASR + `deepseek-flash` 翻译后台任务约 6 s（含本地 WAV 提取、真实网络 ASR 与翻译）；直接 HTTP ASR 1.45 s；静音探针 459–807 ms；`/models` 约 516 ms。实时字幕端到端延迟（采集→VAD→ASR→翻译→悬浮窗）**未测**。
- **OpenCode Go（v1.1.0）**：适配器 JVM 直连 `/models` + testConnection 362 ms，2 句翻译 1,062 ms；模拟器软件网络下 App 内 testConnection 约 7,405 ms；模拟器视频翻译任务（演示 ASR + 真实翻译）约 8 s 内完成。延迟优化方向见 `docs/on_device_asr.md`。
- **视频处理（演示 Provider）**：30 s 1080p MP4 在模拟器约 25–30 s，主要耗时为软件音频解码；真实 API 速度/费用取决于服务商与网络。
- **稳定性**：验证过程中无 App ANR/崩溃（修复 WorkManager 后 logcat 无 FATAL）。
- **内存/电量/发热**：未采集（需真机 Perfetto/Battery Historian）。

---

## 6. 未验证清单

### A. 真实 API 剩余项
- [x] OpenCode Go 翻译适配器真实 API（v1.1.0：40 模型 + 2 句翻译，见 2.2/9）
- [x] OpenCode Go App 内配置/测试/启用/视频翻译端到端（v1.1.0，见 4.6/9）
- [ ] 实时字幕直播链路使用真实 ASR/翻译（DeepSeek/OpenCode Go）及真实延迟测量
- [ ] 端侧 ASR（sherpa-onnx + SenseVoice）集成与真机 RTF/PSS 实测（目前仅调研，见 `docs/on_device_asr.md`）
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

1. **轮换已在对话中公开的 DeepSeek Key 与 OpenCode Go Key**，分别在控制台生成新 Key。
2. 在 OPPO Find X8 Ultra 安装 `dist/lumina-captions-v1.1.0.apk`；完成权限引导与 ColorOS 后台设置。
3. AI 服务：顶部选「语音识别」→ 下拉选 DeepSeek ASR → 编辑 → 粘贴新 Key → 测试 → 保存并启用；顶部选「翻译」→ 下拉选 OpenCode Go（或 DeepSeek）→ 编辑 → 粘贴新 Key → 测试 → 保存并启用；可选为识别/翻译各设一个备用服务并填写音频/Token 单价。
4. 实时：在 YouTube/Bilibili 播放日语视频 → 回到 Lumina 实时页开始 → 允许整屏共享 → 切回视频 App → 检查字幕、延迟、暂停/恢复、拖动、悬浮球、穿透与麦克风回退；记录实际延迟与截图。
5. 视频：导入 5 min 与 30 min 日语视频，验证进度/暂停/继续/取消/杀进程恢复/编辑/单句重处理/全格式导出。
6. 将设备型号、ColorOS 版本、Provider/模型、延迟、费用与失败截图回填本报告第 6 节。

---

## 8. 结论

- v1.1.0 已完成极简黑白 UI 改版、AI 服务页分段/下拉重构、OpenCode Go 原生翻译适配器与模板，并通过 **81 项离线单元测试**、**1 项 OpenCode Go live 测试**、**4 项历史 DeepSeek live 测试** 以及 **模拟器 release 内 OpenCode Go 配置/测试/启用/视频翻译端到端** 验证；实时授权与黑白悬浮窗亦在模拟器验证。
- 端侧 ASR（SenseVoice/Whisper/sherpa-onnx 等）完成调研，结论与 Phase A 接入方案见 `docs/on_device_asr.md`；**尚未集成到 App**，因此当前实时延迟仍取决于云端 ASR/翻译与网络；未声称已降低实时字幕延迟或达到固定 1–3 s。
- 受限于**无真机**与**未提供其他服务商 Key**，以下验收项仍不能声称通过：ColorOS 16 真机权限/后台保活、真实播放媒体的内部音频采集、实时直播链路与端到端延迟、麦克风模式、30 分钟长视频、断网/限流真实恢复、以及 OpenCode Go/DeepSeek 以外服务商的真实识别/翻译。
- 所有已实现能力、降级策略与未验证边界均在 UI、README、PROGRESS、AGENTS、`docs/on_device_asr.md` 与本报告中如实标注。

---

## 9. v1.1.0 增量验证摘要（2026-12-23）

1. **极简黑白 UI**：首页、AI 服务（分段 + 下拉 + 详情卡）、视频、设置、实时字幕、黑白悬浮窗、纯黑启动页/自适应图标均在 release v1.1.0 模拟器截图验证；无渐变/光晕残留（代码搜索与界面核对）；旧 27 张霓虹截图移除，新 13 张黑白截图位于 `screenshots/`。
2. **AI 服务页重构**：分段切换 ASR/翻译；ASR 下拉 10 个配置、翻译下拉 11 个配置（含 OpenCode Go）；选中配置详情卡；一屏内完成切换与查看；编辑对话框复用并新增 OpenCode Go 适配器选项与说明。
3. **OpenCode Go 翻译**：8 项离线单测 + 1 项 live（362 ms 连接、1,062 ms 翻译 2 句、40 模型、术语表生效）+ 模拟器 App 内配置/测试/启用/视频翻译端到端（2 条中文字幕，截图 09/10）。未验证真机延迟、余额/限流、其它模型逐项实测。
4. **端侧 ASR 调研**：`docs/on_device_asr.md`（2026-12-23，129 行，带来源）完成 SenseVoiceSmall / Whisper / X-ASR / Moonshine / Zipformer / Vosk 等对比与接入建议；**未集成运行时/模型**，不作为已实现功能。
5. **回归与构建**：离线单测 81/81；release APK 15,967,070 bytes，v2 签名通过，无 `DebugInjectReceiver`，无真实 Key；模拟器验证后 `pm clear com.lumina.captions`、移除测试 WAV 并关闭模拟器。

---

## 10. v1.2.0 增量验证（本地离线 ASR 与 Claude 截断修复）

### 10.1 本地离线 ASR（模拟器）

模型下载地址/SHA-256 见 `LocalAsrModels`（官方 GitHub release 资产，2026-12-23 核对）；下载在应用内完成，归档临时保存在 cache 后删除，解压文件位于 `files/local_asr_models/<id>/`。

| 验证项 | 环境 | 结果 |
|---|---|---|
| 下载/校验/解压 SenseVoiceSmall（163,002,883 B，SHA-256 `7d1efa…f347e`） | debug 模拟器 | ✅ 进度 1→99% → “校验 SHA-256 并解压” → 安装完成；解压得到 `model.int8.onnx` 239,233,841 B、`tokens.txt` 315,894 B、`LICENSE` 71 B（总 239,549,910 B） |
| 下载/校验/解压 Whisper Tiny（116,204,861 B，SHA-256 `c46116…66b1`） | debug 与 release 模拟器 | ✅ 两处均成功；`tiny-encoder.int8.onnx` 12,937,772 B、`tiny-decoder.int8.onnx` 89,855,401 B、`tiny-tokens.txt` 816,730 B（总 103,609,903 B） |
| SenseVoiceSmall 离线识别 12.8 s 英文 WAV | debug 模拟器（视频任务） | ✅ 1 条字幕 `00:00.0–00:12.8`：`Hello, everyone. Welcome to Luminna captions. Today, we are testing deepse speech recognition with a real audio clip. Please enjoy the video.`（截图 15） |
| Whisper Tiny 离线识别 12.8 s 英文 WAV | debug + release 模拟器（视频任务） | ✅ 1 条字幕 `00:00.0–00:12.8`：`Hello everyone! Welcome to Lumina Captions! Today we are testing Deep Seek Speech Recognition with a Real Audio clip! Please enjoy the video!`（release 截图 14） |
| release 流程 | release v1.2.0 | ✅ AI 服务 ASR 分段显示本地模型卡片 → 下载 Whisper Tiny（截图 12）→ 安装 → “使用此模型” → 本地 Provider 使用中（截图 13）→ 导入 `lumina_rel.wav` → 任务完成 → 编辑器显示英文字幕 |
| 重启/持久化 | debug 模拟器 | ✅ 重启后已下载模型与本地 Provider 激活状态保留；本地推理无需网络与 API Key |
| 清理 | release/debug | ✅ `pm clear com.lumina.captions` / `pm clear com.lumina.captions.debug`；删除推送 WAV；关闭模拟器 |

未测试：Whisper Base 推理、真机 RTF/RAM/发热/电量、真实日语/中文/嘈杂音频、连续 10 分钟实时字幕（`-no-audio` 模拟器无法提供真实内部音频）、下载中断续传/失败重试路径 UI、删除模型 UI（使用中禁止删除逻辑由代码实现但未逐项点测）。
> 备注：模拟器为 x86_64 软件 CPU，12.8 s 音频首次任务（含模型加载）约 10 s 内完成，仅证明正确性，不代表真机速度。

### 10.2 Claude `max_tokens` 截断修复（MockWebServer 单测）

| 测试 | 验证点 | 结果 |
|---|---|---|
| `splitsBatchInHalfWhenClaudeTruncatesAndMergesUsage` | 2 条字幕首次 200 响应 `stop_reason=max_tokens`（请求 `max_tokens=8192`）→ 自动拆成 2 个单条请求；第 2 个请求只含第 1 条，第 3 个请求只含第 2 条且 context 包含第 1 条原文/译文；最终合并 2 条译文、usage 相加（130/26） | ✅ |
| `singleCueBoostsMaxTokensOnceBeforeFailing` | 单条配置 `maxTokens=1024`，首次截断后第二次请求 `max_tokens=2048` 并成功 | ✅ |
| `configuredMaxTokensIsRespectedAndCapped` | 配置 4096 被原样发送；超大配置被钳制到 16384 | ✅ |
| `singleCueStillTruncatedAfterBoostReportsTruncatedError` | 单条在 8192 与翻倍后 16384 仍截断 → `ProviderException(TRUNCATED)`，错误信息提示当前上限 | ✅ |

`VideoProcessor.translateBatchAdaptive` 对 `TRUNCATED` 以及 `INVALID_RESPONSE` 中含“截断 / max_tokens / finish_reason=length / 长度上限”的批量同样二分重试（逻辑代码审查 + 上述适配器测试；未单独构造 VideoProcessor 的 Android 单元测试）。
**未验证**：用户原始 15:38 日语视频 / 真实 Anthropic API 复测尚未执行（仓库无 Anthropic Key）；修复仅由 MockWebServer 合约测试覆盖。

---

## 11. v1.3.0 增量验证（翻译思考模式关闭与实时先原文后译文）

### 11.1 当前思考程度问题定位
- v1.2.0 及以前 `OpenAiCompatibleTranslator` / `OpenCodeGoTranslator` 请求体不含 `reasoning_effort`、`thinking`、`enable_thinking` 等任何思考控制字段，由网关/模型默认决定。
- OpenCode Go `/models` 元数据（41 模型）：`deepseek-v4.1-flash` reasoning `effort: low/high/max`；`deepseek-v4.1-flash-fast` 另支持 `toggle: true`；`claude-haiku-5-5` `toggle: true`、默认请求 0 reasoning tokens。

### 11.2 直连探针（2026-12-23，8 句英译中批次，`max_tokens=2048`，`response_format=json_object`）

| 请求 | 耗时 | reasoning_tokens | 备注 |
|---|---|---|---|
| `deepseek-v4.1-flash` 默认 | 4.83 s / 10.18 s | 143 / 242 | 思考开启（默认行为） |
| `deepseek-v4.1-flash` + `thinking: {type: disabled}` | 3.08 s / 4.22 s | 0 | 译文 8 条完整 |
| `deepseek-v4.1-flash` + `reasoning_effort: "none"` | 3.63 s / 4.26 s | 0 | 等效关闭 |
| `deepseek-v4.1-flash-fast` 默认 | 1.63 / 1.61 s（冷启动一次 6.85 s） | 180 / 0 | 默认不稳定 |
| `deepseek-v4.1-flash-fast` + `thinking: disabled` | 3.96 s（冷）/ 1.46 s | 0 | 低延迟推荐 |
| `deepseek-v4.1-flash-fast` + `reasoning_effort: none` | 1.79 / 1.62 s | 0 | 等效 |
| `deepseek-v4.1-flash-fast` + `enable_thinking: false` | 1.36 / 1.42 s | 75 / 11 | 字段被忽略，仍思考 |
| `claude-haiku-5-5` 默认 / `reasoning_effort: low` | 1.48–1.65 s | 0 | 默认不思考 |
| `claude-haiku-5-5` + `thinking` | HTTP 400（0.9 s） | — | 说明必须按模型/回退处理 |

### 11.3 生产适配器 live 测试（临时 `OpenCodeGoLatencyLiveTest`，未提交）
- 8 句英译中，`OpenCodeGoTranslator` 使用 `extra=emptyMap()`（依赖默认 normalize：DeepSeek 自动 `disableThinking=true`、`jsonMode=true`）：
  - `deepseek-v4.1-flash-fast`：6,855 ms（冷启动），8 条译文有效，usage 417/160，`大家好，欢迎来到 Lumina Captions。` 等；
  - `deepseek-v4.1-flash`：2,573 ms，8 条译文有效，usage 417/160；
  - 适配器上报的 `usage.outputTokens` 为 160（无 reasoning tokens 部分，说明思考已关闭）。

### 11.4 新增离线单测（共 7 项，总 96/96 通过）
- `OpenCodeGoTest` 新增 4 项：DeepSeek 默认 `thinking: disabled` 且自动补 JSON 模式；Claude 默认不带 `thinking`；显式 `disableThinking=false` 生效；`thinking` 400 时自动去掉该字段重试且保留 JSON 模式。
- `RealtimeStateBusTest` 3 项：最终原文立即发布、翻译更新同一历史/当前条目不重复计数；迟到译文的更新不会覆盖更新的临时字幕但会更新历史；翻译失败错误附加到已发布原文。

### 11.5 模拟器 UI 验证（release v1.3.0）
- `dist/lumina-captions-v1.3.0.apk` 安装成功（versionName 1.3.0），启动首页；AI 服务页翻译下拉出现 12 个配置，含新模板「OpenCode Go · DeepSeek 极速」（模型 `deepseek-v4.1-flash-fast`）。
- 打开其编辑对话框：显示模型提示「低延迟推荐：deepseek-v4.1-flash-fast（关闭思考约 1–2 秒）或 claude-haiku-5-5（约 1.5 秒）」，以及「关闭思考模式（低延迟）」开关且对 DeepSeek 默认开启（绿色）；截图 `screenshots/16_opencode_thinking_toggle.png`。
- 未实际填入 Key 在模拟器内发起翻译（适配器 live 与直连探针已单独验证）；未做实时字幕界面可视化复测。验证后已 `pm clear com.lumina.captions` 并关闭模拟器。

### 11.6 未验证/局限
- 未用真机/真实直播音频测量端到端字幕延迟；实时先原文后译文只做了状态总线单测，未做模拟器界面可视化复测。
- live 延迟为少量样本（网络波动明显，冷启动 6.9 s vs 热请求 1.5 s），不是严格基准；未测 GLM/Qwen/MiniMax 等其他模型的 thinking 兼容性。
- 其它既有未验证项（真机 ColorOS、Claude 真实复测、本地 ASR 真机性能、其他服务商 Key、30 min 视频）仍保留。

---

## 12. v1.4.0 增量验证（内置字幕播放器 + 实时低延迟与自动暂停）

### 12.1 夸克实时字幕调研对照
- 夸克网盘/本地视频 AI 字幕：先取完整音轨离线/准实时分段转写 + 翻译 + 时间轴渲染；客户端内置 `asr_sense_voice_codec.onnx`（第三方拆解为 SenseVoice-Small INT8 ONNX，与 Lumina `local_sherpa` SenseVoiceSmall 同源）。
- 跨 App 内部音频采集（AudioPlaybackCapture）只能获得已播放出的 PCM，拿不到未来未播放的音频；阿里「睿译宝」同传公开标注字幕延时 2–3 秒。Lumina 因此分两条路径：内置播放器复用 `VideoProcessor` 提前解码整条音轨生成字幕（暂停即停）；实时悬浮窗采用「边说边译并行 + 预翻译缓存 + 自动暂停止损」。
- 参考链接：夸克网盘官网、`zhuanlan.zhihu.com/p/2048179078096754447`、`help.aliyun.com/zh/rtb/realtime-overview`、`developer.android.com/reference/android/media/AudioPlaybackConfiguration`。

### 12.2 离线单测（116/116 通过，ASCII 副本）
- 新增 `PlayerCueLookupTest` 6：边界 `[start, end)`、重叠句取最晚开始、正/负偏移、乱序输入与零时长句、偏移文案。
- 新增 `ExternalPauseStateMachineTest` 6：无活跃播放器+静音 1.2s 触发、纯静音 1.5s 兜底、200ms 响亮/活跃播放器恢复、短促声不误恢复、禁用或手动暂停不触发、麦克风模式仅静音触发。
- 新增 `RealtimePipelineTest` 4：第 1 句 MT 慢时第 2 句 ASR 已并发完成且译文不错贴；interim 预翻译命中 final 时 MT 只调用 1 次；手动暂停取消在途请求且旧 epoch 结果被忽略；非协作 native decode 结果在 epoch 变化后丢弃。
- `VadTest` +2：`reset(preserveClock=true)` 保持 segmentId 与时间轴单调；极速档 380ms 尾静音切分与运行时切档不重置时钟。
- `SubtitleFormatterTest` +2：正偏移跨 SRT/VTT/ASS/JSON/TXT 一致、负偏移过滤与 0 钳制、默认 0 与旧输出一致。

### 12.3 构建与签名
- `./gradlew :app:assembleRelease`（JDK 21 `D:\andriod_studio\jbr`）成功；`versionCode 6`、`versionName 1.4.0`；Room schema `2.json` 生成。
- `dist/lumina-captions-v1.4.0.apk`：46,521,678 bytes，SHA-256 `0c3ae7deca6ecaf59727fa4bfd0e729cda18f30e0232838ec23fe101630fe596`，`apksigner verify --verbose` v2 = true。

### 12.4 模拟器端到端验证（AVD `oppo_find_x8_ultra`，release + debug）
- **升级迁移**：先安装 v1.3.0 并用 sqlite3 写入 2 条已完成任务与 7 条双语字幕 → `adb install -r v1.4.0` → 启动后 `PRAGMA user_version = 2`，`video_tasks` 新增 `subtitleOffsetMs`、`lastPositionMs`，3 条任务（含真实导入任务 3）与字幕完整保留；首页最近任务与视频页列表正常显示。
- **播放器**：通过 DocumentsUI 真实导入 `sample-30s.mp4`（演示 ASR/翻译生成 3 条字幕）；从首页最近任务与视频卡「播放视频」进入；ExoPlayer 播放画面流畅，双语字幕叠加、控制栏自动隐藏且字幕避让；切换「译文」仅显示译文；字幕偏移 `+0.5s` 写入数据库并显示 `偏移 +0.5s`；`lastPositionMs=835` 退出重进从 `00:01` 续播；全屏切横屏沉浸（AVD 面板原生横向）；任务 2（失效 Uri）显示纯黑提示卡且「重新选择视频文件」拉起 DocumentsUI。
- **导出偏移**：编辑器导出 SRT 并 `cat` 校验：数据库 cue `80–12420ms` → 导出 `00:00:00,580 --> 00:00:12,920`，3 条均精确 +500ms。
- **实时自动暂停（debug，`-no-audio`）**：启动内部音频实时字幕后约 1.5s 自动进入「外部已暂停」并显示停止请求文案；期间 `DEBUG_INJECT_CHUNK` 注入被忽略；关闭自动暂停开关 → 手动暂停 → 恢复 → 注入 chunk 正常输出「已确认」字幕。
- **验证中修复**：错误提示卡与中央控制按钮重叠；Material3 `Slider` 在宽屏下 thumb 越界 → 自绘细轨道进度条；EditorScreen 偏移弹窗括号位置与变量声明顺序。
- 清理：`pm clear` release/debug 包、删除模拟器测试媒体与导出 SRT、删除 ASCII 测试副本与临时脚本、`adb emu kill` 关闭模拟器。

### 12.5 未验证/局限
- 真机 OPPO Find X8 Ultra / ColorOS 16：真实内部音频下的极速档端到端延迟、真实视频 App 暂停/恢复触发的自动暂停与声音自动恢复（`-no-audio` 模拟器无法产生真实声音与播放器状态变化）。
- 播放器「未完成任务暂停即暂停后台生成」仅编译与代码路径验证（演示任务完成太快未形成暂停窗口）；30 min+ 长视频、4K/HDR、MKV/MOV、后台/锁屏播放未在真机验证；真机竖屏退出全屏方向恢复（AVD 面板默认横屏）。
- ASS/VTT/TXT/JSON 导出偏移由单测覆盖（SRT 已在模拟器实测）；实时其它服务商（GLM/Qwen/MiniMax）与 Claude 真实 Key 复测、本地 ASR 真机性能等前版未验证项继续保留。

---

## 13. v1.4.1 播放器交互修复验证（用户反馈 4 项）

### 13.1 根因与修复
1. **不能长按加速**：手势层只有 `detectTapGestures` → 改为统一 `awaitEachGesture` 手势状态机，420ms 未移动即进入临时 2x（或高于当前倍速）并弹出 HUD，松手恢复。
2. **拖不动进度**：原进度条同时挂了 `detectHorizontalDragGestures` 与 `detectTapGestures` 两个 `pointerInput` 互相争抢事件；且视频区无水平拖动 seek → 统一为单层 `awaitEachGesture` 按下/移动/松手处理，新增全画面左右拖动 seek（窗口按视频时长映射，30s–300s）。
3. **倍速难调**：顶栏小下拉难发现 → 改为八档模态弹窗（0.5–3.0x），顶栏与底栏均常驻倍速胶囊，`LaunchedEffect` 同步 `setPlaybackSpeed`。
4. **字幕点击上移遮挡**：字幕 bottomPadding 在 28dp 与 104/132dp 之间跳动 → 固定为 80.dp；底栏压缩为两行（30dp 进度条 + 34dp 按钮行），样式设置移入「字幕与画面」弹窗。
- 附带修复：`currentPosition` 播放结束可超过 `durationMs` 导致显示 `00:32/00:30` → 轮询与显示统一钳制；播放结束后点中央播放按钮从头重播。

### 13.2 单测与构建
- JVM 单测 **116/116** 通过；release v1.4.1（versionCode 7）构建成功；APK 46,532,362 bytes，SHA-256 `3a83ee3d6073e9be12f17bda5220eca97baf45be9c05f5270c5b1ca64e24c37d`，v2 签名通过。

### 13.3 模拟器实测（debug）
- 长按左侧 1.8s：屏幕弹出「2.0x 倍速中 / 松手恢复 1.0x」HUD（截图 `32_player_longpress_boost_left.png`），松手恢复。
- 视频区水平拖动：中央出现时间预览 HUD（截图 `34_player_drag_seek_hud.png`）；从开头向右拖动后退出，数据库 `lastPositionMs = 19603`（真实跳转）。
- 进度条测试：点击进度条 40%（x=588, y=2937）→ `lastPositionMs = 12266`；用 `input motionevent` 从 x=600 拖至 x=1100（约 78%）→ `lastPositionMs = 23769`，精确生效。
- 倍速弹窗：点击底栏 `1.0x` 胶囊 → 弹出「播放倍速」弹窗（截图 `40_player_speed_dialog.png`）→ 点 `1.5x` → 顶栏与底栏均显示 `1.5x`（截图 `41_player_speed_1_5x.png`）。
- 字幕位置：对比隐藏控制栏与显示控制栏截图，字幕文字 y 位置完全一致（固定 80dp 锚点，截图 `31_player_v141_controls_subtitle_fixed.png`）。
- 右侧上下滑：出现「音量 51%」HUD，松手正常消失。
- 清理：`pm clear` debug/release、删除模拟器测试视频与 `/sdcard/ui.xml`、`adb emu kill`、删除 `D:/lumina_test_copy`。
