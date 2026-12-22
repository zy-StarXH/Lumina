package com.lumina.captions.ui.providers

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lumina.captions.domain.model.Adapters
import com.lumina.captions.domain.model.AiKind
import com.lumina.captions.domain.model.ConnectionTestResult
import com.lumina.captions.domain.model.ProviderConfig
import com.lumina.captions.domain.model.ProviderTemplates
import com.lumina.captions.provider.translate.AnthropicTranslator
import com.lumina.captions.ui.components.BannerMessage
import com.lumina.captions.ui.components.BannerSeverity
import com.lumina.captions.ui.components.GlassButton
import com.lumina.captions.ui.components.GlassButtonStyle
import com.lumina.captions.ui.components.GlassCard
import com.lumina.captions.ui.components.GlassChip
import com.lumina.captions.ui.components.GlassDialog
import com.lumina.captions.ui.components.GlassIconButton
import com.lumina.captions.ui.components.GlassSelectField
import com.lumina.captions.ui.components.GlassTextField
import com.lumina.captions.ui.components.LuminaTopBar
import com.lumina.captions.ui.components.SecondaryFillColor
import com.lumina.captions.ui.components.SectionTitle
import com.lumina.captions.ui.components.ToggleRow
import com.lumina.captions.ui.theme.LocalLuminaExtra
import com.lumina.captions.ui.theme.LocalReduceMotion
import com.lumina.captions.ui.theme.LuminaTheme

@Composable
fun ProvidersScreen(
    viewModel: ProvidersViewModel,
    onBack: () -> Unit,
) {
    val providers by viewModel.providers.collectAsStateWithLifecycle()
    val testingIds by viewModel.testingIds.collectAsStateWithLifecycle()
    val testResults by viewModel.testResults.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val extra = LocalLuminaExtra.current

    var selectedKind by remember { mutableStateOf(AiKind.ASR) }
    var selectedId by remember { mutableStateOf<Long?>(null) }
    var editingConfig by remember { mutableStateOf<ProviderConfig?>(null) }
    var editingIsNew by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<ProviderConfig?>(null) }

    LaunchedEffect(message) {
        val text = message
        if (text != null) {
            Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
            viewModel.consumeMessage()
        }
    }

    val asrList = providers.filter { it.kind == AiKind.ASR }
        .sortedWith(compareByDescending<ProviderConfig> { it.isActive }.thenByDescending { it.builtInDemo }.thenBy { it.id })
    val translationList = providers.filter { it.kind == AiKind.TRANSLATION }
        .sortedWith(compareByDescending<ProviderConfig> { it.isActive }.thenByDescending { it.builtInDemo }.thenBy { it.id })
    val currentList = if (selectedKind == AiKind.ASR) asrList else translationList
    val selected = currentList.firstOrNull { it.id == selectedId }
        ?: currentList.firstOrNull { it.isActive }
        ?: currentList.firstOrNull()

    LaunchedEffect(selected?.id) {
        val id = selected?.id
        if (id != null && selectedId != id) selectedId = id
    }

    val openNew: (AiKind) -> Unit = { kind ->
        viewModel.resetEditorState()
        editingIsNew = true
        editingConfig = ProviderConfig(
            kind = kind,
            name = "",
            adapter = if (kind == AiKind.ASR) Adapters.OPENAI_ASR else Adapters.OPENAI_CHAT,
            baseUrl = "",
            model = "",
            timeoutSeconds = 90,
            maxConcurrency = if (kind == AiKind.ASR) 2 else 4,
            audioSegmentSeconds = 25,
            maxRetries = 2,
        )
    }

    fun displayName(provider: ProviderConfig): String = when {
        provider.isActive -> "${provider.name} · 使用中"
        provider.builtInDemo -> "${provider.name} · 离线演示"
        else -> provider.name
    }

    Column(Modifier.fillMaxSize()) {
        LuminaTopBar(
            title = "AI 服务",
            subtitle = "语音识别与字幕翻译独立配置",
            onBack = onBack,
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Segmented switch: ASR / Translation
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(SecondaryFillColor())
                    .padding(3.dp),
            ) {
                AiKind.entries.forEach { kind ->
                    val active = kind == selectedKind
                    val shape = RoundedCornerShape(9.dp)
                    val thumb = if (active) {
                        if (extra.dark) Color(0xFF3A3A3C) else Color.White
                    } else Color.Transparent
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                            .clip(shape)
                            .background(thumb)
                            .then(
                                if (active && !extra.dark) Modifier.border(0.8.dp, Color.Black.copy(alpha = 0.06f), shape)
                                else Modifier
                            )
                            .clickable {
                                if (!active) {
                                    selectedKind = kind
                                    selectedId = null
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = kind.labelZh,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (active) colors.onSurface else colors.onSurfaceVariant,
                        )
                    }
                }
            }

            SectionTitle(
                title = "选择${selectedKind.labelZh}服务",
                subtitle = if (selectedKind == AiKind.ASR) "共 ${asrList.size} 个配置 · 用于实时与视频转写"
                else "共 ${translationList.size} 个配置 · 用于字幕翻译",
                trailing = {
                    GlassChip(
                        text = "添加",
                        icon = Icons.Rounded.Add,
                        onClick = { openNew(selectedKind) },
                        selected = true,
                    )
                },
            )

            GlassSelectField(
                label = "当前${selectedKind.labelZh}服务",
                selectedText = selected?.let { displayName(it) } ?: "暂无配置",
                options = currentList.map { displayName(it) },
                onSelect = { index -> selectedId = currentList.getOrNull(index)?.id },
                enabled = currentList.isNotEmpty(),
            )

            if (selected == null) {
                GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(18.dp)) {
                    Text(
                        "还没有${selectedKind.labelZh}服务配置。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    GlassButton(
                        text = "添加${selectedKind.labelZh}服务",
                        onClick = { openNew(selectedKind) },
                        leadingIcon = Icons.Rounded.Add,
                        style = GlassButtonStyle.Primary,
                        height = 42.dp,
                    )
                }
            } else {
                ProviderDetailCard(
                    provider = selected,
                    testing = selected.id in testingIds,
                    testResult = testResults[selected.id],
                    onActivate = { viewModel.activate(selected) },
                    onTest = { viewModel.testSavedProvider(selected) },
                    onEdit = {
                        viewModel.resetEditorState()
                        editingIsNew = false
                        editingConfig = selected.copy()
                    },
                    onDelete = { deleteTarget = selected },
                )
            }

            BannerMessage(
                text = "识别与翻译可自由组合；一个 Key 可同时配置 ASR 与翻译。所有请求强制 HTTPS，API Key 仅由 Android Keystore 加密保存。",
                severity = BannerSeverity.Info,
            )
        }
    }

    editingConfig?.let { initial ->
        ProviderEditorDialog(
            initial = initial,
            isNew = editingIsNew,
            allProviders = providers,
            viewModel = viewModel,
            onDismiss = { editingConfig = null },
        )
    }

    deleteTarget?.let { provider ->
        GlassDialog(onDismissRequest = { deleteTarget = null }) {
            Text("删除服务配置", style = MaterialTheme.typography.titleLarge, color = colors.onSurface)
            Spacer(Modifier.height(10.dp))
            Text(
                "将删除「${provider.name}」及其加密保存的 API Key" +
                    if (provider.isActive) "。当前正在使用该服务，删除后会自动切回离线演示模式。" else "。",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
            )
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                GlassButton(
                    text = "取消",
                    onClick = { deleteTarget = null },
                    modifier = Modifier.weight(1f),
                    style = GlassButtonStyle.Secondary,
                )
                GlassButton(
                    text = "确认删除",
                    onClick = {
                        viewModel.deleteProvider(provider)
                        deleteTarget = null
                    },
                    modifier = Modifier.weight(1f),
                    style = GlassButtonStyle.Danger,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProviderDetailCard(
    provider: ProviderConfig,
    testing: Boolean,
    testResult: ConnectionTestResult?,
    onActivate: () -> Unit,
    onTest: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val extra = LocalLuminaExtra.current
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        contentPadding = PaddingValues(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(SecondaryFillColor()),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = when {
                        provider.builtInDemo -> Icons.Rounded.AutoAwesome
                        provider.kind == AiKind.ASR -> Icons.Rounded.Mic
                        else -> Icons.Rounded.Translate
                    },
                    contentDescription = null,
                    tint = colors.onSurface,
                    modifier = Modifier.size(21.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        provider.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (provider.isActive) {
                        Spacer(Modifier.width(8.dp))
                        GlassChip(text = "使用中", selected = true, accent = extra.success, leadingDot = true)
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    Adapters.label(provider.adapter) + " · " + provider.model,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Spacer(Modifier.height(14.dp))
        DetailRow("接口地址", if (provider.builtInDemo) "本地离线演示 · 不发起网络请求" else provider.baseUrl.ifBlank { "未填写 Base URL" })
        DetailRow("模型", provider.model.ifBlank { "—" })
        DetailRow(
            "密钥状态",
            when {
                provider.builtInDemo -> "内置词库，无需 API Key"
                provider.apiKey.isNotBlank() -> "已由 Keystore 加密保存"
                else -> "尚未填写 API Key"
            },
            valueColor = if (!provider.builtInDemo && provider.apiKey.isBlank()) colors.error else colors.onSurface,
        )
        if (provider.backupProviderId != null) {
            DetailRow("备用服务", "主服务重试失败后自动切换（ID ${provider.backupProviderId}）")
        }

        testResult?.let { result ->
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(SecondaryFillColor())
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(7.dp)
                        .clip(RoundedCornerShape(50))
                        .background(if (result.ok) extra.success else colors.error)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    buildString {
                        append(result.message)
                        if (result.latencyMs > 0) append(" · ${result.latencyMs} ms")
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurface,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        Spacer(Modifier.height(14.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (!provider.isActive) {
                GlassButton(
                    text = "启用",
                    onClick = onActivate,
                    leadingIcon = Icons.Rounded.CheckCircle,
                    style = GlassButtonStyle.Primary,
                    height = 38.dp,
                )
            }
            if (!provider.builtInDemo) {
                GlassButton(
                    text = "测试连接",
                    onClick = onTest,
                    leadingIcon = Icons.Rounded.NetworkCheck,
                    style = GlassButtonStyle.Secondary,
                    loading = testing,
                    height = 38.dp,
                )
                GlassButton(
                    text = "编辑",
                    onClick = onEdit,
                    leadingIcon = Icons.Rounded.Edit,
                    style = GlassButtonStyle.Secondary,
                    height = 38.dp,
                )
                GlassButton(
                    text = "删除",
                    onClick = onDelete,
                    leadingIcon = Icons.Rounded.DeleteOutline,
                    style = GlassButtonStyle.Danger,
                    height = 38.dp,
                )
            }
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String, valueColor: Color = MaterialTheme.colorScheme.onSurface) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = colors.onSurfaceVariant,
            modifier = Modifier.width(72.dp),
        )
        Text(
            value,
            style = MaterialTheme.typography.bodySmall,
            color = valueColor,
            modifier = Modifier.weight(1f),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProviderEditorDialog(
    initial: ProviderConfig,
    isNew: Boolean,
    allProviders: List<ProviderConfig>,
    viewModel: ProvidersViewModel,
    onDismiss: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val extra = LocalLuminaExtra.current
    val editorState by viewModel.editorState.collectAsStateWithLifecycle()
    val reduceMotion = LocalReduceMotion.current
    val kind = initial.kind
    val templates = if (kind == AiKind.ASR) ProviderTemplates.asr else ProviderTemplates.translation
    val adapterOptions = if (kind == AiKind.ASR) {
        listOf(
            Adapters.OPENAI_ASR,
            Adapters.DEEPSEEK_ASR,
            Adapters.DEEPGRAM_ASR,
            Adapters.AZURE_FAST_ASR,
            Adapters.GOOGLE_V1_ASR,
            Adapters.ALIYUN_QWEN_ASR,
        )
    } else {
        listOf(Adapters.OPENAI_CHAT, Adapters.OPENCODE_GO_CHAT, Adapters.GEMINI_CHAT, Adapters.ANTHROPIC_CHAT)
    }

    var selectedTemplateTitle by remember(initial) {
        mutableStateOf(
            if (isNew) "空白自定义"
            else templates.firstOrNull { it.title == initial.name }?.title ?: "空白自定义"
        )
    }
    var name by remember(initial) { mutableStateOf(initial.name) }
    var adapter by remember(initial) { mutableStateOf(initial.adapter) }
    var baseUrl by remember(initial) { mutableStateOf(initial.baseUrl) }
    var model by remember(initial) { mutableStateOf(initial.model) }
    var apiKey by remember(initial) { mutableStateOf(initial.apiKey) }
    var prompt by remember(initial) { mutableStateOf(initial.prompt) }
    var backupId by remember(initial) { mutableStateOf(initial.backupProviderId) }
    var extras by remember(initial) { mutableStateOf(initial.extra) }
    var headersText by remember(initial) {
        mutableStateOf(initial.customHeaders.entries.joinToString("\n") { "${it.key}: ${it.value}" })
    }
    var timeoutText by remember(initial) { mutableStateOf(initial.timeoutSeconds.toString()) }
    var concurrencyText by remember(initial) { mutableStateOf(initial.maxConcurrency.toString()) }
    var retriesText by remember(initial) { mutableStateOf(initial.maxRetries.toString()) }
    var segmentText by remember(initial) { mutableStateOf(initial.audioSegmentSeconds.toString()) }
    var maxTokensText by remember(initial) { mutableStateOf(initial.extra[ProviderTemplates.KEY_MAX_TOKENS] ?: "2048") }
    var audioCostText by remember(initial) { mutableStateOf(initial.audioCostPerMinute.formatted()) }
    var inputCostText by remember(initial) { mutableStateOf(initial.inputCostPerMillion.formatted()) }
    var outputCostText by remember(initial) { mutableStateOf(initial.outputCostPerMillion.formatted()) }
    var showAdvanced by remember { mutableStateOf(false) }
    var apiKeyVisible by remember { mutableStateOf(false) }
    var localError by remember { mutableStateOf<String?>(null) }

    val chevron by animateFloatAsState(
        targetValue = if (showAdvanced) 180f else 0f,
        animationSpec = tween(if (reduceMotion) 0 else 220),
        label = "advancedChevron",
    )

    fun applyTemplate(title: String) {
        selectedTemplateTitle = title
        localError = null
        if (title == "空白自定义") {
            name = ""
            adapter = if (kind == AiKind.ASR) Adapters.OPENAI_ASR else Adapters.OPENAI_CHAT
            baseUrl = ""
            model = ""
            apiKey = ""
            prompt = ""
            backupId = null
            extras = emptyMap()
            headersText = ""
            timeoutText = "90"
            concurrencyText = if (kind == AiKind.ASR) "2" else "4"
            retriesText = "2"
            segmentText = "25"
            maxTokensText = "2048"
            audioCostText = "0"
            inputCostText = "0"
            outputCostText = "0"
        } else {
            val template = templates.firstOrNull { it.title == title } ?: return
            val cfg = ProviderTemplates.templateToConfig(template)
            name = cfg.name
            adapter = cfg.adapter
            baseUrl = cfg.baseUrl
            model = cfg.model
            apiKey = ""
            prompt = cfg.prompt
            backupId = null
            extras = cfg.extra
            headersText = ""
            timeoutText = cfg.timeoutSeconds.toString()
            concurrencyText = cfg.maxConcurrency.toString()
            retriesText = cfg.maxRetries.toString()
            segmentText = cfg.audioSegmentSeconds.toString()
            maxTokensText = cfg.extra[ProviderTemplates.KEY_MAX_TOKENS] ?: "2048"
            audioCostText = "0"
            inputCostText = "0"
            outputCostText = "0"
        }
    }

    fun buildConfig(): ProviderConfig? {
        localError = null
        val timeout = timeoutText.trim().toIntOrNull()
        val concurrency = concurrencyText.trim().toIntOrNull()
        val retries = retriesText.trim().toIntOrNull()
        val segment = segmentText.trim().toIntOrNull()
        val audioCost = audioCostText.trim().ifBlank { "0" }.toDoubleOrNull()
        val inputCost = inputCostText.trim().ifBlank { "0" }.toDoubleOrNull()
        val outputCost = outputCostText.trim().ifBlank { "0" }.toDoubleOrNull()
        val headers = parseCustomHeaders(headersText)
        val nowExtras = extras.toMutableMap()
        when {
            timeout == null || timeout !in 10..600 -> localError = "请求超时需为 10–600 之间的整数（秒）"
            concurrency == null || concurrency !in 1..16 -> localError = "最大并发需为 1–16 之间的整数"
            retries == null || retries !in 0..5 -> localError = "失败重试次数需为 0–5 之间的整数"
            segment == null || segment !in 10..60 -> localError = "音频分段长度需为 10–60 之间的整数（秒）"
            audioCost == null || audioCost < 0 -> localError = "音频单价需为不小于 0 的数字"
            inputCost == null || inputCost < 0 -> localError = "输入单价需为不小于 0 的数字"
            outputCost == null || outputCost < 0 -> localError = "输出单价需为不小于 0 的数字"
            headers == null -> localError = "自定义请求头格式应为每行「Header-Name: value」"
        }
        if (localError != null) return null
        if (adapter == Adapters.OPENAI_ASR) {
            nowExtras[ProviderTemplates.KEY_RESPONSE_FORMAT] = extras[ProviderTemplates.KEY_RESPONSE_FORMAT] ?: "verbose_json"
            nowExtras[ProviderTemplates.KEY_TIMESTAMP_GRANULARITIES] =
                (extras[ProviderTemplates.KEY_TIMESTAMP_GRANULARITIES]?.toBooleanStrictOrNull() ?: true).toString()
            nowExtras[ProviderTemplates.KEY_MINIMAL_FIELDS] =
                (extras[ProviderTemplates.KEY_MINIMAL_FIELDS]?.toBooleanStrictOrNull() ?: false).toString()
        }
        if (adapter == Adapters.OPENAI_CHAT || adapter == Adapters.OPENCODE_GO_CHAT) {
            nowExtras[ProviderTemplates.KEY_JSON_MODE] =
                (extras[ProviderTemplates.KEY_JSON_MODE]?.toBooleanStrictOrNull() ?: true).toString()
            val maxTokens = maxTokensText.trim().toIntOrNull()
            if (maxTokens == null || maxTokens !in 256..8192) {
                localError = "最大输出 tokens 需为 256–8192 之间的整数"
                return null
            }
            nowExtras[ProviderTemplates.KEY_MAX_TOKENS] = maxTokens.toString()
            nowExtras[ProviderTemplates.KEY_MAX_TOKENS_PARAM] =
                extras[ProviderTemplates.KEY_MAX_TOKENS_PARAM] ?: "max_tokens"
        }
        if (adapter == Adapters.AZURE_FAST_ASR) {
            nowExtras[ProviderTemplates.KEY_API_VERSION] =
                extras[ProviderTemplates.KEY_API_VERSION]?.takeIf { it.isNotBlank() } ?: "2025-10-15"
        }
        if (adapter == Adapters.ANTHROPIC_CHAT) {
            nowExtras[ProviderTemplates.KEY_ANTHROPIC_VERSION] =
                extras[ProviderTemplates.KEY_ANTHROPIC_VERSION]?.takeIf { it.isNotBlank() } ?: AnthropicTranslator.ANTHROPIC_VERSION
        }
        val validBackup = backupId?.takeIf { id -> allProviders.any { it.id == id && it.kind == kind && !it.builtInDemo } }
        return initial.copy(
            name = name.trim(),
            adapter = adapter,
            baseUrl = baseUrl.trim().trimEnd('/'),
            model = model.trim().ifBlank { if (adapter == Adapters.AZURE_FAST_ASR) "fast-transcription" else "" },
            apiKey = apiKey.trim(),
            prompt = prompt.trim(),
            timeoutSeconds = timeout ?: 90,
            maxConcurrency = concurrency ?: 2,
            maxRetries = retries ?: 2,
            audioSegmentSeconds = segment ?: 25,
            backupProviderId = validBackup,
            customHeaders = headers ?: emptyMap(),
            audioCostPerMinute = audioCost ?: 0.0,
            inputCostPerMillion = inputCost ?: 0.0,
            outputCostPerMillion = outputCost ?: 0.0,
            extra = nowExtras,
            builtInDemo = false,
        )
    }

    LaunchedEffect(editorState.finished) {
        if (editorState.finished) onDismiss()
    }

    GlassDialog(onDismissRequest = { if (!editorState.saving) onDismiss() }) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f)) {
                Text(
                    if (isNew) "添加${kind.labelZh}服务" else "编辑「${initial.name}」",
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    if (kind == AiKind.ASR) "语音识别 API 配置" else "字幕翻译 API 配置",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                )
            }
            GlassIconButton(
                icon = Icons.Rounded.Close,
                contentDescription = "关闭",
                onClick = onDismiss,
                size = 36.dp,
                enabled = !editorState.saving,
            )
        }
        Spacer(Modifier.height(14.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (isNew) {
                GlassSelectField(
                    label = "从模板开始",
                    selectedText = selectedTemplateTitle,
                    options = listOf("空白自定义") + templates.map { it.title },
                    onSelect = { index ->
                        if (index == 0) applyTemplate("空白自定义")
                        else applyTemplate(templates[index - 1].title)
                    },
                )
                templates.firstOrNull { it.title == selectedTemplateTitle }?.let { template ->
                    Text(template.subtitle, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                }
            }

            GlassTextField(
                value = name,
                onValueChange = { name = it },
                label = "配置名称",
                placeholder = "例如：Groq 日语识别",
                modifier = Modifier.fillMaxWidth(),
                enabled = !editorState.saving,
            )
            GlassSelectField(
                label = "适配器协议",
                selectedText = Adapters.label(adapter),
                options = adapterOptions.map { Adapters.label(it) },
                onSelect = { index ->
                    adapter = adapterOptions[index]
                    localError = null
                },
                enabled = !editorState.saving,
            )
            GlassTextField(
                value = baseUrl,
                onValueChange = { baseUrl = it; localError = null },
                label = "Base URL",
                placeholder = "https://api.example.com/v1",
                modifier = Modifier.fillMaxWidth(),
                enabled = !editorState.saving,
                supportingText = when (adapter) {
                    Adapters.AZURE_FAST_ASR -> "请填写资源自定义域名，如 https://你的资源名.cognitiveservices.azure.com（替换模板中的 YOUR-RESOURCE）"
                    Adapters.DEEPSEEK_ASR -> "默认 https://api.deepseek.com（也可填 .../v1，适配器会自动拼接 /tools/asr）"
                    Adapters.GOOGLE_V1_ASR -> "默认 https://speech.googleapis.com"
                    Adapters.ANTHROPIC_CHAT -> "默认 https://api.anthropic.com"
                    Adapters.OPENCODE_GO_CHAT -> "默认 https://opencode.ai/inference/go/openai/v1（填 .../inference/go 也会自动补全）"
                    Adapters.GEMINI_CHAT -> "默认 https://generativelanguage.googleapis.com"
                    else -> "必须为 https:// 开头；OpenAI 兼容服务通常以 /v1 结尾"
                },
            )
            GlassTextField(
                value = model,
                onValueChange = { model = it; localError = null },
                label = "模型 ID",
                placeholder = if (kind == AiKind.ASR) "如 whisper-large-v3-turbo" else "如 deepseek-flash",
                modifier = Modifier.fillMaxWidth(),
                enabled = !editorState.saving,
                supportingText = when (adapter) {
                    Adapters.AZURE_FAST_ASR -> "Azure 快速转录不使用模型字段，保留默认值即可"
                    Adapters.DEEPSEEK_ASR -> "DeepSeek ASR 接口不使用模型字段（无 model 参数），保留默认值即可"
                    else -> null
                },
            )
            if (adapter != Adapters.AZURE_FAST_ASR && adapter != Adapters.DEEPSEEK_ASR) {
                GlassButton(
                    text = "获取模型列表",
                    onClick = { buildConfig()?.let { viewModel.fetchModels(it) } ?: localError?.let { } },
                    style = GlassButtonStyle.Tonal,
                    loading = editorState.loadingModels,
                    leadingIcon = Icons.Rounded.AutoAwesome,
                    enabled = !editorState.saving && baseUrl.startsWith("https://") && (apiKey.isNotBlank()),
                    height = 40.dp,
                )
                if (editorState.modelError != null) {
                    Text(editorState.modelError ?: "", style = MaterialTheme.typography.labelSmall, color = colors.error)
                }
                if (editorState.models.isNotEmpty()) {
                    Text(
                        "点击选择模型（共 ${editorState.models.size} 个）：",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        editorState.models.take(18).forEach { item ->
                            GlassChip(
                                text = item.take(34),
                                selected = item == model,
                                onClick = { model = item },
                            )
                        }
                    }
                }
            }
            GlassTextField(
                value = apiKey,
                onValueChange = { apiKey = it; localError = null },
                label = "API Key",
                placeholder = "粘贴服务商 API Key（sk-…）",
                modifier = Modifier.fillMaxWidth(),
                enabled = !editorState.saving,
                visualTransformation = if (apiKeyVisible) VisualTransformation.None else PasswordVisualTransformation(),
                supportingText = "使用 Android Keystore AES-256-GCM 加密保存；不写入数据库、日志或系统备份",
                trailingIcon = {
                    Icon(
                        imageVector = if (apiKeyVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = if (apiKeyVisible) "隐藏 API Key" else "显示 API Key",
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier
                            .clickable { apiKeyVisible = !apiKeyVisible }
                            .padding(6.dp),
                    )
                },
            )

            // Advanced settings
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { showAdvanced = !showAdvanced }
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("高级设置", style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
                    Text(
                        "超时、并发、分段、重试、备用服务、提示词、请求头与费用估算",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                    )
                }
                Icon(
                    Icons.Rounded.ExpandMore,
                    contentDescription = if (showAdvanced) "收起高级设置" else "展开高级设置",
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.graphicsLayer { rotationZ = chevron },
                )
            }
            AnimatedVisibility(visible = showAdvanced) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        GlassTextField(
                            value = timeoutText,
                            onValueChange = { timeoutText = it.filter { ch -> ch.isDigit() }.take(3) },
                            label = "超时（秒）",
                            modifier = Modifier.weight(1f),
                            enabled = !editorState.saving,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        )
                        GlassTextField(
                            value = concurrencyText,
                            onValueChange = { concurrencyText = it.filter { ch -> ch.isDigit() }.take(2) },
                            label = "最大并发",
                            modifier = Modifier.weight(1f),
                            enabled = !editorState.saving,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        )
                        GlassTextField(
                            value = retriesText,
                            onValueChange = { retriesText = it.filter { ch -> ch.isDigit() }.take(1) },
                            label = "重试次数",
                            modifier = Modifier.weight(1f),
                            enabled = !editorState.saving,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        )
                    }
                    if (kind == AiKind.ASR) {
                        GlassTextField(
                            value = segmentText,
                            onValueChange = { segmentText = it.filter { ch -> ch.isDigit() }.take(2) },
                            label = "音频分段长度（秒）",
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !editorState.saving,
                            supportingText = "10–60 秒；越短时间轴越细但请求数更多",
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        )
                    }
                    if (kind == AiKind.ASR && adapter == Adapters.OPENAI_ASR) {
                        val responseFormat = extras[ProviderTemplates.KEY_RESPONSE_FORMAT] ?: "verbose_json"
                        val timestampGranularity = extras[ProviderTemplates.KEY_TIMESTAMP_GRANULARITIES]
                            ?.toBooleanStrictOrNull() ?: (responseFormat == "verbose_json")
                        val minimalFields = extras[ProviderTemplates.KEY_MINIMAL_FIELDS]
                            ?.toBooleanStrictOrNull() ?: false
                        GlassSelectField(
                            label = "response_format",
                            selectedText = responseFormat,
                            options = listOf("verbose_json", "json"),
                            onSelect = { index ->
                                val value = listOf("verbose_json", "json")[index]
                                extras = extras + (ProviderTemplates.KEY_RESPONSE_FORMAT to value)
                            },
                            enabled = !editorState.saving,
                        )
                        ToggleRow(
                            title = "请求时间戳分段",
                            subtitle = "仅 verbose_json 生效；发送 timestamp_granularities[]=segment",
                            checked = timestampGranularity,
                            onCheckedChange = { value ->
                                extras = extras + (ProviderTemplates.KEY_TIMESTAMP_GRANULARITIES to value.toString())
                            },
                            enabled = !editorState.saving && responseFormat == "verbose_json",
                        )
                        ToggleRow(
                            title = "仅发送 file + model",
                            subtitle = "SiliconFlow 等仅文档化这两个字段的服务；关闭 response_format、prompt 等附加字段",
                            checked = minimalFields,
                            onCheckedChange = { value ->
                                extras = extras + (ProviderTemplates.KEY_MINIMAL_FIELDS to value.toString())
                            },
                            enabled = !editorState.saving,
                        )
                    }
                    if (kind == AiKind.ASR && adapter == Adapters.AZURE_FAST_ASR) {
                        val apiVersion = extras[ProviderTemplates.KEY_API_VERSION] ?: "2025-10-15"
                        GlassTextField(
                            value = apiVersion,
                            onValueChange = { value -> extras = extras + (ProviderTemplates.KEY_API_VERSION to value) },
                            label = "api-version",
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !editorState.saving,
                            supportingText = "默认 2025-10-15（支持 phraseList）",
                        )
                    }
                    if (kind == AiKind.ASR && adapter == Adapters.DEEPSEEK_ASR) {
                        Text(
                            "DeepSeek ASR：POST /v1/tools/asr，multipart 仅发送 file 字段（16-bit PCM WAV 或 Ogg Opus），无 model/language 参数，自动检测语言且不返回语言标签；不支持流式与时间戳，字幕按音频分片对齐。单文件 ≤120 秒且 ≤8 MiB，按音频秒计费，429 表示并发请求过多（账号上限 50）。",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    if (kind == AiKind.ASR && adapter == Adapters.GOOGLE_V1_ASR) {
                        Text(
                            "Google Speech v1 不支持自动检测源语言：请在实时字幕/视频任务中明确选择源语言。服务端按同步识别约 60 秒上限处理，默认 25 秒分段可安全使用。",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    if (kind == AiKind.ASR && adapter == Adapters.ALIYUN_QWEN_ASR) {
                        Text(
                            "qwen3-asr-flash 通过 OpenAI 兼容 chat 接口发送音频 Data URI，仅返回整段文本、无时间戳，字幕按音频分片对齐。单段需 ≤ 10 MB 且 ≤ 5 分钟。",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    if (kind == AiKind.TRANSLATION && (adapter == Adapters.OPENAI_CHAT || adapter == Adapters.OPENCODE_GO_CHAT)) {
                        val jsonMode = extras[ProviderTemplates.KEY_JSON_MODE]?.toBooleanStrictOrNull() ?: true
                        val tokenParam = extras[ProviderTemplates.KEY_MAX_TOKENS_PARAM] ?: "max_tokens"
                        ToggleRow(
                            title = "JSON Object 模式",
                            subtitle = "发送 response_format={\"type\":\"json_object\"}；若服务拒绝会自动回退",
                            checked = jsonMode,
                            onCheckedChange = { value -> extras = extras + (ProviderTemplates.KEY_JSON_MODE to value.toString()) },
                            enabled = !editorState.saving,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            GlassTextField(
                                value = maxTokensText,
                                onValueChange = { maxTokensText = it.filter { ch -> ch.isDigit() }.take(4) },
                                label = "最大输出 tokens",
                                modifier = Modifier.weight(1f),
                                enabled = !editorState.saving,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            )
                            GlassSelectField(
                                label = "tokens 参数名",
                                selectedText = tokenParam,
                                options = listOf("max_tokens", "max_completion_tokens"),
                                onSelect = { index ->
                                    extras = extras + (ProviderTemplates.KEY_MAX_TOKENS_PARAM to listOf("max_tokens", "max_completion_tokens")[index])
                                },
                                enabled = !editorState.saving,
                                modifier = Modifier.weight(1.25f),
                            )
                        }
                    }
                    if (kind == AiKind.TRANSLATION && adapter == Adapters.OPENCODE_GO_CHAT) {
                        Text(
                            "OpenCode Go：原生 OpenAI 兼容推理网关，Base URL 默认 https://opencode.ai/inference/go/openai/v1，使用 oc_sk_… Key。适配器自动附加 User-Agent 与 x-opencode-session（可在自定义请求头覆盖），支持 /models、JSON Object 输出与 400 自动回退。",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    if (kind == AiKind.TRANSLATION && adapter == Adapters.ANTHROPIC_CHAT) {
                        val version = extras[ProviderTemplates.KEY_ANTHROPIC_VERSION] ?: AnthropicTranslator.ANTHROPIC_VERSION
                        GlassTextField(
                            value = version,
                            onValueChange = { value -> extras = extras + (ProviderTemplates.KEY_ANTHROPIC_VERSION to value) },
                            label = "anthropic-version",
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !editorState.saving,
                            supportingText = "默认 2026-10-21；401 时会自动回退 Authorization: Bearer",
                        )
                    }
                    if (kind == AiKind.TRANSLATION && adapter == Adapters.GEMINI_CHAT) {
                        Text(
                            "使用原生 generateContent，自动附加 responseMimeType=application/json 与 responseJsonSchema 约束输出结构。",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                        )
                    }

                    // Backup provider
                    val backupOptions = allProviders.filter {
                        it.kind == kind && !it.builtInDemo && it.id != initial.id
                    }
                    GlassSelectField(
                        label = "备用服务（主服务重试失败后自动切换）",
                        selectedText = backupOptions.firstOrNull { it.id == backupId }?.name ?: "不设置",
                        options = listOf("不设置") + backupOptions.map { it.name },
                        onSelect = { index ->
                            backupId = if (index == 0) null else backupOptions[index - 1].id
                        },
                        enabled = !editorState.saving,
                    )

                    GlassTextField(
                        value = prompt,
                        onValueChange = { prompt = it },
                        label = if (kind == AiKind.ASR) "识别提示词（专有名词 / 上下文提示）" else "附加翻译指令",
                        placeholder = if (kind == AiKind.ASR) "例如：以下是关于机器学习的技术讲座，涉及术语：Transformer、量化。" else "例如：保留角色称呼；语气口语化，适合中文字幕。",
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = false,
                        minLines = 2,
                        enabled = !editorState.saving,
                        supportingText = if (kind == AiKind.TRANSLATION) "会和内置字幕翻译提示词、术语表（在设置中维护）一起发送" else "作为 ASR prompt 发送，部分服务限制长度",
                    )
                    GlassTextField(
                        value = headersText,
                        onValueChange = { headersText = it; localError = null },
                        label = "自定义请求头（每行一个 Header: value）",
                        placeholder = "HTTP-Referer: https://example.com\nX-Title: Lumina Captions",
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = false,
                        minLines = 2,
                        enabled = !editorState.saving,
                        supportingText = "鉴权类请求头（Authorization、x-api-key 等）由适配器管理，此处填写会被忽略",
                    )

                    if (kind == AiKind.ASR) {
                        GlassTextField(
                            value = audioCostText,
                            onValueChange = { audioCostText = it.filter { ch -> ch.isDigit() || ch == '.' }.take(10) },
                            label = "音频单价（美元 / 分钟）",
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !editorState.saving,
                            supportingText = "用于估算费用与消费上限，0 表示不计价；以服务商账单为准",
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        )
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            GlassTextField(
                                value = inputCostText,
                                onValueChange = { inputCostText = it.filter { ch -> ch.isDigit() || ch == '.' }.take(10) },
                                label = "输入 $/百万 tokens",
                                modifier = Modifier.weight(1f),
                                enabled = !editorState.saving,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            )
                            GlassTextField(
                                value = outputCostText,
                                onValueChange = { outputCostText = it.filter { ch -> ch.isDigit() || ch == '.' }.take(10) },
                                label = "输出 $/百万 tokens",
                                modifier = Modifier.weight(1f),
                                enabled = !editorState.saving,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            )
                        }
                        Text(
                            "费用按服务返回的 token usage 估算；未返回时使用字符数近似并在用量记录中标注。",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                }
            }

            localError?.let { error ->
                BannerMessage(text = error, severity = BannerSeverity.Error)
            }
            editorState.error?.let { error ->
                BannerMessage(text = error, severity = BannerSeverity.Error)
            }
            editorState.testResult?.let { result ->
                BannerMessage(
                    text = buildString {
                        append(if (result.ok) "连接测试成功：" else "连接测试未通过：")
                        append(result.message)
                        if (result.latencyMs > 0) append("（${result.latencyMs} ms）")
                        if (result.models.isNotEmpty()) append(" · 返回 ${result.models.size} 个模型")
                    },
                    severity = if (result.ok) BannerSeverity.Success else BannerSeverity.Error,
                )
            }
            GlassButton(
                text = "测试连接",
                onClick = { buildConfig()?.let { viewModel.testConnectionDraft(it) } },
                modifier = Modifier.fillMaxWidth(),
                style = GlassButtonStyle.Secondary,
                loading = editorState.testing,
                leadingIcon = Icons.Rounded.NetworkCheck,
                height = 44.dp,
            )
        }

        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            GlassButton(
                text = "取消",
                onClick = onDismiss,
                modifier = Modifier.weight(1f),
                style = GlassButtonStyle.Ghost,
                enabled = !editorState.saving,
                height = 44.dp,
            )
            GlassButton(
                text = "保存",
                onClick = { buildConfig()?.let { viewModel.saveProvider(it, activate = false) } },
                modifier = Modifier.weight(1f),
                style = GlassButtonStyle.Secondary,
                loading = editorState.saving && !editorState.finished,
                enabled = !editorState.saving,
                height = 44.dp,
            )
            GlassButton(
                text = "保存并启用",
                onClick = { buildConfig()?.let { viewModel.saveProvider(it, activate = true) } },
                modifier = Modifier.weight(1.35f),
                style = GlassButtonStyle.Primary,
                enabled = !editorState.saving,
                leadingIcon = Icons.Rounded.CheckCircle,
                height = 44.dp,
            )
        }
    }
}

private fun parseCustomHeaders(text: String): Map<String, String>? {
    if (text.isBlank()) return emptyMap()
    val result = LinkedHashMap<String, String>()
    for (rawLine in text.lines()) {
        val line = rawLine.trim()
        if (line.isEmpty() || line.startsWith("#")) continue
        val idx = line.indexOf(':')
        if (idx <= 0) return null
        val key = line.substring(0, idx).trim()
        val value = line.substring(idx + 1).trim()
        if (key.isEmpty() || key.any { it.isWhitespace() }) return null
        result[key] = value
    }
    return result
}

private fun Double.formatted(): String =
    if (this == 0.0) "0" else java.math.BigDecimal.valueOf(this).stripTrailingZeros().toPlainString()
