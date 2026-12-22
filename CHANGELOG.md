# Changelog

All notable changes to Lumina 字幕 are documented here. Format follows Keep a Changelog; versions use SemVer.

## [1.0.0] — 2026-12-22

### Added
- **实时字幕**：MediaProjection + AudioPlaybackCapture 内部音频采集（Android 10+）、麦克风备选、自适应 VAD 分段、临时/确认字幕流水线、上下文翻译、术语表/自定义提示词、延迟测量、8.5 秒静音诊断。
- **液态玻璃悬浮窗**：拖动、宽度缩放、字号/不透明度/行数/主题、锁定、点击穿透、悬浮球、暂停/恢复、模式切换、安全区与横竖屏适配。
- **视频字幕**：SAF/分享导入、MediaExtractor/MediaCodec 本地音频提取与 16 kHz WAV 分段、WorkManager 后台队列与进度通知、暂停/继续/取消/断点续跑/重启恢复、并行 ASR、批量上下文翻译。
- **字幕编辑器**：Media3 播放器同步叠加预览、搜索、时间轴/原文/译文编辑、单句重新翻译、单句重新识别（原视频音频截取）。
- **多格式导出**：SRT / ASS / WebVTT / TXT / JSON × 仅原文 / 仅译文 / 双语。
- **Provider 体系**：OpenAI 兼容 ASR（OpenAI/Groq/硅基流动/自定义）、Deepgram、Azure Fast Transcription、Google Speech v1、阿里云百炼 Qwen-ASR；OpenAI 兼容 Chat（DeepSeek/OpenAI/通义千问/智谱/MiniMax/OpenRouter/硅基流动/自定义）、Gemini 原生、Anthropic Claude 原生；离线演示 Provider。
- **弹性与成本**：401/402/403/429/5xx 错误分类、限流退避与 Retry-After、备用 Provider 自动切换、用量/费用估算、每月消费上限、模型列表获取与连接测试。
- **安全**：Android Keystore AES-256-GCM 密钥库、HTTPS-only、自定义请求头校验、日志/错误脱敏、备份排除。
- **UI**：Liquid Glass 主题（深/浅/跟随系统）、首页/实时/视频/编辑/AI 服务/设置/权限引导、底部玻璃导航、按压光晕与弹性动效、进度流光、实时波形、高刷新率与低功耗/减少动画选项。
- **文档与测试**：63 项 JVM 单元测试；ColorOS/Android 16 与 AI API 调研文档；架构/UI/测试/用户指南；24 张模拟器实机截图；release APK。

### Changed
- 按 2026-12 官方文档更新 Provider 模板与适配器：Gemini `systemInstruction` + `responseJsonSchema`、Anthropic `anthropic-version: 2026-10-21` + `output_config` 回退/Bearer 回退、DeepSeek `deepseek-flash`、OpenAI `gpt-6-luna`（及 `gpt-transcribe` ASR 模板）、Gemini `gemini-3.5-flash-lite`、Claude `claude-haiku-5-5`、GLM `glm-5.3-flash`、MiniMax `api.minimax.cn/v1` + `MiniMax-M4-Highspeed`、Azure `2025-10-15`、Google `x-goog-api-key` 头、Deepgram `language=multi`。
- WorkManager 前台服务在 manifest 显式声明 `dataSync` 类型以兼容 Android 14+。

### Fixed
- 首页渐变标题使用离屏合成避免渲染为纯色块。
- 悬浮窗 StaticLayout 文本改为左对齐画笔以正确居中，修复左侧裁切。
- 只读下拉字段叠加透明点击层，修复下拉不展开。
- Provider 保存写库与密钥库顺序，修复保存后卡片不刷新 Key 状态。
- 编辑器忙碌状态改用只读输入框，避免灰色实心禁用样式。
- 视频任务取消/暂停后不再被在途网络任务的结果覆盖为 RUNNING。

### Known limitations / Not verified in 1.0.0
- 未在 ColorOS 16 真机与实际播放媒体上验证内部音频采集与后台保活。
- 未使用有效 API Key 验证真实 ASR/翻译质量；仅完成真实 Groq 端点 401 错误路径测试。
- 30 分钟以上长视频、断网恢复、暂停竞态与麦克风拾音尚未实测。
- release 交付 APK 使用 debug keystore 签名；上架前需替换。
- 完整英文 UI 国际化、实时 WebSocket 流式 ASR、字幕烧录进视频未包含在本版本。
