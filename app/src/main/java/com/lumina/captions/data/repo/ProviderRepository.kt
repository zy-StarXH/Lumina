package com.lumina.captions.data.repo

import com.lumina.captions.data.db.ProviderDao
import com.lumina.captions.data.db.ProviderEntity
import com.lumina.captions.data.security.SecretVault
import com.lumina.captions.domain.model.Adapters
import com.lumina.captions.domain.model.AiKind
import com.lumina.captions.domain.model.LocalAsrModels
import com.lumina.captions.domain.model.ProviderConfig
import com.lumina.captions.domain.model.ProviderTemplates
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class ProviderRepository(
    private val dao: ProviderDao,
    private val vault: SecretVault,
    scope: CoroutineScope,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val seedMutex = Mutex()

    val providers: StateFlow<List<ProviderConfig>> = dao.observeAll()
        .map { list -> list.map { it.toDomain() } }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    suspend fun ensureSeeded() {
        seedMutex.withLock {
            if (dao.count() == 0) {
                ProviderTemplates.defaultsForSeeding().forEach { dao.insert(it.toEntity()) }
            }
            // Existing installations upgrading from a pre-local-ASR build get the three
            // on-device provider templates once. Skip when any local provider already exists so
            // user deletions are respected instead of being recreated on every launch.
            val existing = dao.getAll()
            if (existing.none { it.adapter == Adapters.LOCAL_SHERPA }) {
                ProviderTemplates.localAsrTemplates.forEach { template ->
                    dao.insert(ProviderTemplates.templateToConfig(template).toEntity())
                }
            }
        }
    }

    suspend fun getById(id: Long): ProviderConfig? = dao.getById(id)?.toDomain()

    suspend fun getActive(kind: AiKind): ProviderConfig? = dao.getActive(kind.name)?.toDomain()

    suspend fun findDemo(kind: AiKind): ProviderConfig? = dao.getDemo(kind.name)?.toDomain()

    /**
     * Inserts or updates a provider. API keys go straight to [SecretVault]; Room never sees them.
     * A blank key clears the stored secret (except for built-in offline demo providers).
     */
    suspend fun save(config: ProviderConfig): Long {
        validate(config)
        val plainKey = config.apiKey.trim().takeIf { !config.builtInDemo && !config.isLocal && it.isNotEmpty() }
        return if (config.id == 0L) {
            val newId = dao.insert(config.toEntity())
            val secretName = secretName(newId)
            if (plainKey == null) vault.remove(secretName) else vault.putSecret(secretName, plainKey)
            // Room invalidation from the insert can fire before the secret is written; a follow-up
            // update guarantees the provider list re-reads the vault and shows the key as saved.
            dao.update(config.copy(id = newId).toEntity())
            newId
        } else {
            val secretName = secretName(config.id)
            // Write the vault first so observers reacting to the Room update see a consistent key.
            if (plainKey == null) vault.remove(secretName) else vault.putSecret(secretName, plainKey)
            dao.update(config.toEntity())
            config.id
        }
    }

    suspend fun activate(id: Long) {
        val entity = dao.getById(id)
        requireNotNull(entity) { "服务配置不存在" }
        if (!entity.builtInDemo && entity.adapter != Adapters.LOCAL_SHERPA &&
            vault.getSecret(secretName(id)).isNullOrBlank()
        ) {
            throw IllegalStateException("请先填写并保存 API Key，再启用该服务")
        }
        dao.activate(id, entity.kind)
    }

    suspend fun deactivate(kind: AiKind) {
        dao.deactivateKind(kind.name)
    }

    suspend fun delete(id: Long) {
        val entity = dao.getById(id) ?: return
        dao.clearBackupReferences(id)
        dao.delete(entity)
        vault.remove(secretName(id))
        if (entity.isActive) {
            val demo = dao.getDemo(entity.kind)
            if (demo != null && demo.id != id) dao.activate(demo.id, entity.kind)
        }
    }

    /** Wipes the Keystore key, all ciphertexts and falls back to offline demo services. */
    suspend fun clearAllApiKeys() {
        val snapshot = providers.value
        snapshot.forEach { vault.remove(secretName(it.id)) }
        vault.wipe()
        snapshot.forEach { config ->
            if (!config.builtInDemo && !config.isLocal && config.isActive) {
                dao.setActiveFlag(config.id, false)
            }
        }
        snapshot.filter { it.builtInDemo }.forEach { demo ->
            dao.activate(demo.id, demo.kind.name)
        }
    }

    private fun validate(config: ProviderConfig) {
        if (config.builtInDemo) return
        require(config.name.isNotBlank()) { "请填写配置名称" }
        if (config.isLocal) {
            require(config.model in LocalAsrModels.all.map { it.id }) { "请选择有效的本地识别模型" }
        } else {
            require(config.baseUrl.startsWith("https://")) { "Base URL 必须以 https:// 开头" }
            require(config.model.isNotBlank()) { "请填写模型 ID" }
        }
        require(config.timeoutSeconds in 10..600) { "超时时间需在 10–600 秒之间" }
        require(config.maxConcurrency in 1..16) { "最大并发需在 1–16 之间" }
        require(config.maxRetries in 0..5) { "重试次数需在 0–5 之间" }
        require(config.audioSegmentSeconds in 10..60) { "音频分段长度需在 10–60 秒之间" }
        config.customHeaders.keys.forEach { key ->
            require(key.isNotBlank() && key.none { it == '\n' || it == '\r' || it == ':' }) {
                "自定义请求头名称不合法：$key"
            }
        }
    }

    private fun ProviderEntity.toDomain(): ProviderConfig = ProviderConfig(
        id = id,
        kind = runCatching { AiKind.valueOf(kind) }.getOrDefault(AiKind.ASR),
        name = name,
        adapter = adapter,
        baseUrl = baseUrl,
        model = model,
        apiKey = if (builtInDemo) "" else vault.getSecret(secretName(id)).orEmpty(),
        isActive = isActive,
        timeoutSeconds = timeoutSeconds,
        maxConcurrency = maxConcurrency,
        customHeaders = decodeMap(headersJson),
        prompt = prompt,
        audioSegmentSeconds = audioSegmentSeconds,
        maxRetries = maxRetries,
        inputCostPerMillion = inputCostPerMillion,
        outputCostPerMillion = outputCostPerMillion,
        audioCostPerMinute = audioCostPerMinute,
        backupProviderId = backupProviderId,
        extra = decodeMap(extraJson),
        builtInDemo = builtInDemo,
    )

    private fun ProviderConfig.toEntity(): ProviderEntity = ProviderEntity(
        id = id,
        kind = kind.name,
        name = name,
        adapter = adapter,
        baseUrl = baseUrl.trim().trimEnd('/'),
        model = model.trim(),
        isActive = isActive,
        timeoutSeconds = timeoutSeconds,
        maxConcurrency = maxConcurrency,
        headersJson = json.encodeToString(customHeaders),
        prompt = prompt,
        audioSegmentSeconds = audioSegmentSeconds,
        maxRetries = maxRetries,
        inputCostPerMillion = inputCostPerMillion,
        outputCostPerMillion = outputCostPerMillion,
        audioCostPerMinute = audioCostPerMinute,
        backupProviderId = backupProviderId,
        extraJson = json.encodeToString(extra),
        builtInDemo = builtInDemo,
        createdAt = System.currentTimeMillis(),
    )

    private fun decodeMap(raw: String): Map<String, String> =
        runCatching { json.decodeFromString<Map<String, String>>(raw) }.getOrDefault(emptyMap())

    companion object {
        fun secretName(providerId: Long): String = "provider_api_key_$providerId"
    }
}
