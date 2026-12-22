package com.lumina.captions.ui.providers

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lumina.captions.di.AppContainer
import com.lumina.captions.domain.model.ConnectionTestResult
import com.lumina.captions.domain.model.ProviderConfig
import com.lumina.captions.provider.redactSecrets
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ProviderEditorState(
    val testing: Boolean = false,
    val testResult: ConnectionTestResult? = null,
    val loadingModels: Boolean = false,
    val models: List<String> = emptyList(),
    val modelError: String? = null,
    val saving: Boolean = false,
    val error: String? = null,
    val finished: Boolean = false,
)

class ProvidersViewModel(container: AppContainer) : ViewModel() {
    private val repository = container.providerRepository
    private val gateway = container.gateway

    val providers: StateFlow<List<ProviderConfig>> = repository.providers

    private val _editorState = MutableStateFlow(ProviderEditorState())
    val editorState: StateFlow<ProviderEditorState> = _editorState.asStateFlow()

    private val _testingIds = MutableStateFlow<Set<Long>>(emptySet())
    val testingIds: StateFlow<Set<Long>> = _testingIds.asStateFlow()

    private val _testResults = MutableStateFlow<Map<Long, ConnectionTestResult>>(emptyMap())
    val testResults: StateFlow<Map<Long, ConnectionTestResult>> = _testResults.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    fun resetEditorState() {
        _editorState.value = ProviderEditorState()
    }

    fun testConnectionDraft(config: ProviderConfig) {
        viewModelScope.launch {
            _editorState.update { it.copy(testing = true, testResult = null, error = null) }
            val result = gateway.testConnection(config)
            _editorState.update { it.copy(testing = false, testResult = result) }
        }
    }

    fun fetchModels(config: ProviderConfig) {
        viewModelScope.launch {
            _editorState.update { it.copy(loadingModels = true, models = emptyList(), modelError = null) }
            gateway.listModels(config)
                .onSuccess { models ->
                    _editorState.update {
                        it.copy(
                            loadingModels = false,
                            models = models,
                            modelError = if (models.isEmpty()) "服务返回了空模型列表，请手动填写模型 ID" else null,
                        )
                    }
                }
                .onFailure { error ->
                    _editorState.update {
                        it.copy(
                            loadingModels = false,
                            modelError = redactSecrets(error.message ?: "获取模型列表失败").take(160),
                        )
                    }
                }
        }
    }

    fun saveProvider(config: ProviderConfig, activate: Boolean) {
        viewModelScope.launch {
            _editorState.update { it.copy(saving = true, error = null) }
            try {
                if (activate && !config.builtInDemo && config.apiKey.isBlank()) {
                    throw IllegalArgumentException("请先填写 API Key，再保存并启用")
                }
                val id = repository.save(config)
                if (activate) repository.activate(id)
                _editorState.update { it.copy(saving = false, finished = true) }
                _message.value = if (activate) "已保存并启用「${config.name}」" else "已保存「${config.name}」"
            } catch (e: Exception) {
                _editorState.update {
                    it.copy(saving = false, error = redactSecrets(e.message ?: "保存失败").take(180))
                }
            }
        }
    }

    fun activate(provider: ProviderConfig) {
        viewModelScope.launch {
            try {
                repository.activate(provider.id)
                _message.value = "已启用「${provider.name}」"
            } catch (e: Exception) {
                _message.value = e.message ?: "启用失败"
            }
        }
    }

    fun testSavedProvider(provider: ProviderConfig) {
        val id = provider.id
        if (id in _testingIds.value) return
        viewModelScope.launch {
            _testingIds.update { it + id }
            val result = gateway.testConnection(provider)
            _testResults.update { it + (id to result) }
            _testingIds.update { it - id }
        }
    }

    fun deleteProvider(provider: ProviderConfig) {
        viewModelScope.launch {
            repository.delete(provider.id)
            _testResults.update { it - provider.id }
            _message.value = "已删除「${provider.name}」"
        }
    }

    fun consumeMessage() {
        _message.value = null
    }
}
