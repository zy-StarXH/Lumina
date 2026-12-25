# PROGRESS — Lumina 字幕

> 更新：2026-12-26 · 当前版本：v1.4.0

## 阶段总览

| 阶段 | 状态 | 完成度 | 说明 |
|---|---|---|---|
| Phase 0 技术调研与可行性验证 | ✅ 完成 | 100% | 环境；ColorOS/Android 16 与 AI API 调研；`docs/on_device_asr.md` 端侧 ASR 调研 |
| Phase 1 基础工程与 UI | ✅ 完成 | 100% | v1.1.0 极简黑白设计系统、全部页面、分段/下拉/详情卡 AI 服务页 |
| Phase 2 实时字幕 | 🟡 实现完成，部分验证 | 90% | 真实内部音频采集/授权/前台服务/黑白悬浮窗在模拟器验证；真实音频与真机待验；本地 ASR 未测真实直播连续会话 |
| Phase 3 视频字幕 | ✅ 实现 + 模拟器验证 | 98% | 30 s MP4 全流程；v1.2.0 本地离线识别；**v1.4.0 内置字幕播放器（硬解/双语/倍速/全屏/偏移/续播/失效重绑）**；长视频/真机待验 |
| Phase 4 完善与优化 | ✅ 完成 | 99% | OpenCode Go、本地 ASR、Claude 截断修复、思考关闭、**v1.4.0 实时低延迟档位/并行流水线/预翻译缓存/外部暂停自动止损**；真机调优待续 |
| Phase 5 测试与交付 | 🟡 部分完成 | 95% | **116 项离线单测**；release v1.4.0 APK（46.5 MB，v2 签名）；模拟器迁移/播放器/偏移导出/实时自动暂停验证；30 张截图；真机/Claude 真实复测待条件 |

## Phase 0 — 调研与验证
- [x] 本机环境、AVD、构建链；`docs/coloros_compatibility.md`、`docs/api_providers.md`、`docs/on_device_asr.md`
- [x] 推荐 Phase A：sherpa-onnx 2.0.4 + SenseVoiceSmall int8；v1.2.0 已按该方案实施并扩展 Whisper Tiny/Base

## Phase 1 — 基础工程与 UI
- [x] 项目配置、Room/DataStore/Keystore/手工 DI
- [x] v1.1.0 极简黑白设计系统、首页/实时/视频/编辑/设置/权限/AI 服务页、纯黑白启动图标与悬浮窗
- [x] v1.2.0：AI 服务 ASR 分段新增本地模型卡片（下载/进度/解压/失败重试/使用/删除）与本地 Provider 详情适配

## Phase 2 — 实时字幕
- [x] AudioPlaybackCapture / MIC 采集、MediaProjection 前后台时序、VAD、RealtimePipeline、静音诊断、黑白悬浮窗
- [x] 模拟器验证：授权、悬浮窗附着/拖动/暂停/悬浮球、静音诊断
- [x] v1.3.0 最终原文先发布、译文完成原地更新（`RealtimeStateBusTest` 3 项）
- [x] v1.4.0 低延迟档位、ASR/MT 并行与预翻译缓存、epoch 取消、VAD 单调时钟（`RealtimePipelineTest` 4、`VadTest` +2）
- [x] v1.4.0 外部暂停自动检测/恢复（`ExternalPauseStateMachineTest` 6）+ 模拟器 `-no-audio` 真实自动暂停与恢复注入验证
- [ ] 真机真实音频采集与真实 API/本地模型连续延迟实测

## Phase 3 — 视频字幕
- [x] 音频提取、并行 ASR、检查点、上下文翻译、WorkManager 前台队列、重启恢复、编辑/单句重处理/导出
- [x] v1.1.0 WAV + OpenCode Go 真实翻译；v1.2.0 WAV + 本地 Whisper Tiny / SenseVoiceSmall 离线识别
- [x] v1.2.0 翻译截断恢复：Anthropic 递归拆分批次 + 单句上限翻倍；VideoProcessor 通用截断二分重试
- [x] v1.4.0 内置播放器（ExoPlayer 硬解 + 自绘黑白控制栏 + 字幕层 + 全屏横屏 + 进度记忆 + 失效重绑 + 偏移/导出偏移）与 Room v1→v2 迁移；模拟器实测
- [ ] 30 min 以上长视频、断网恢复、暂停/继续竞态、真实日语视频与 Claude 真实复测

## Phase 4 — 多 Provider 与本地 ASR
- [x] ASR：OpenAI 兼容、DeepSeek、Deepgram、Azure、Google、阿里云、Mock、**local_sherpa（本地）**
- [x] 翻译：OpenAI 兼容、OpenCode Go、Gemini、Anthropic、Mock；Anthropic 默认 max_tokens 8192 可配 16384
- [x] `LocalModelManager`：OkHttp 流式下载、SHA-256 校验、tar.bz2 白名单解压、状态、卸载保护
- [x] `LocalSherpaAsrProvider`：SenseVoice/Whisper 离线推理、语言映射、单识别器缓存、无 Key/HTTPS/费用
- [x] `ProviderConfig.isLocal/requiresApiKey`、Repository/Gateway/VideoProcessor/UI 全链路兼容
- [x] 本地模型目录（3 个）+ 3 条本地模板幂等种子；编辑器本地适配器/模型选择；旧库升级补齐
- [x] v1.3.0 翻译思考控制：OpenCode Go/OpenAI 兼容 DeepSeek 默认 `thinking: disabled` + 编辑开关 + 400 自动回退 + 「OpenCode Go · DeepSeek 极速」模板（`deepseek-v4.1-flash-fast`）
- [ ] 真机 RTF/内存/发热、Whisper Base、真实日语/中文语音与连续实时会话

## Phase 5 — 测试交付
- [x] 离线 JVM 测试 **116/116** 通过（ASCII 副本）：Vad 11、SubtitleFormatter 12、DeepSeekAsr 10、ProviderParsing 16、TranslationParser 13、ProviderHttp 15、OpenCodeGo 12、AnthropicTruncation 4、LocalAsrCatalog 4、RealtimeStateBus 3、PlayerCueLookup 6、ExternalPauseStateMachine 6、RealtimePipeline 4
- [x] OpenCode Go live 1/1（v1.1.0）+ DeepSeek live 4/4（v1.0.1，历史）
- [x] Release APK v1.4.0：46,521,678 bytes，versionCode 6，v2 签名通过，SHA-256 `0c3ae7deca6ecaf59727fa4bfd0e729cda18f30e0232838ec23fe101630fe596`；旧版 v1.3.0 保留
- [x] v1.3.0 翻译延迟实测：OpenCode Go 8 句默认 4.83/10.18 s（reasoning 143/242）→ thinking disabled 3.08/4.22 s（0）；fast 1.46–3.96 s；生产适配器 live 2.57–6.86 s，8 条有效 417/160 tokens
- [x] 模拟器 debug：实际下载/安装 SenseVoiceSmall（163 MB）与 Whisper Tiny（116 MB），均离线识别 12.8 s 英文 WAV；重启保留模型/Provider
- [x] 模拟器 release：下载/校验/解压 Whisper Tiny → 使用 → WAV 视频任务完成 → 编辑器显示英文字幕（截图 11–14）
- [x] 清理模拟器应用数据/测试 WAV；截图 18 张；文档更新
- [ ] 真机（OPPO Find X8 Ultra / ColorOS 16）验收
- [ ] Claude 真实 Key 复测原失败视频；其他 Provider 有效 Key 实测；真实直播延迟

## 验收标准对照

| 验收项 | 状态 | 证据/说明 |
|---|---|---|
| 翻译延迟优化（OpenCode Go/DeepSeek 思考关闭） | ✅ 直连探针 + 适配器 live + 单测 | 默认 DeepSeek `thinking: disabled`（0 reasoning）；fast 1.5–4 s，非 fast 2.6–4.3 s；真机/直播端到端未测；实时先原文后译文 3 项单测，界面未复测 |
| 本地 ASR 多模型可选/下载/安装/使用 | ✅ 模拟器 debug + release | 3 个目录模型；SenseVoiceSmall 与 Whisper Tiny 真实下载+SHA-256+解压+离线识别；截图 11–15；Whisper Base 未实测 |
| Claude max_tokens 截断修复 | ✅ 单测（真实复测待做） | 默认 8192/可配 16384、递归二分批次、单句翻倍、VideoProcessor 通用拆分；4 项 MockWebServer 测试 |
| 实时音频采集/悬浮窗 | 🟡 流程已验，真实音频待真机 | 静音诊断 + 黑白悬浮窗；`-no-audio` 无法验证真实媒体音频 |
| 实时语音识别/翻译（真实 API） | 🟡 文件链路已验证，直播未测 | DeepSeek ASR/翻译、OpenCode Go 翻译、本地 Whisper/SenseVoice 文件链路通过；直播链路未测 |
| 视频导入/处理/编辑/导出 | ✅ 模拟器 | 30 s MP4 全流程 + v1.2.0 本地 ASR 视频任务；30 min 待测 |
| AI 服务下拉配置 | ✅ 模拟器 | 分段/下拉/详情卡；ASR 13 配置、翻译 11 配置 |
| UI 极简黑白 | ✅ 模拟器 | 19 张截图 |
| 隐私安全 | ✅ | Keystore 密文、DB 无明文、HTTPS-only、脱敏；本地离线识别不上传音频 |
| APK 可构建安装 | ✅ | `dist/lumina-captions-v1.3.0.apk`（46.4 MB，v2，SHA-256 `ec148f04…7da0`） |

## 阻塞与所需条件
1. **Claude 真实复测**：用户需提供/在真机填入可用 Anthropic Key，重试原 15:38 日语视频；修复已通过模拟服务端单测。
2. **真机测试**：OPPO Find X8 Ultra / ColorOS 16 权限/后台/真实内部音频/本地模型 RTF/功耗/发热。
3. **其他 Provider 与真实日语/中文语音**：仍需有效 Key/素材；保持未验证声明。
4. **许可/分发**：SenseVoice FunASR 模型许可 1.1、APK 体积 46.4 MB（含 arm64+x86_64 运行库，压缩打包）；商店发布前确认许可与签名。
