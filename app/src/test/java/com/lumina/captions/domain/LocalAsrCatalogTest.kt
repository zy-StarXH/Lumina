package com.lumina.captions.domain

import com.lumina.captions.domain.model.Adapters
import com.lumina.captions.domain.model.AiKind
import com.lumina.captions.domain.model.LocalAsrEngine
import com.lumina.captions.domain.model.LocalAsrModels
import com.lumina.captions.domain.model.ProviderConfig
import com.lumina.captions.domain.model.ProviderTemplates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalAsrCatalogTest {

    @Test fun catalogOffersMultipleDistinctModelsWithVerifiedDownloads() {
        val models = LocalAsrModels.all
        assertTrue("at least three local ASR choices", models.size >= 3)
        assertEquals(models.size, models.map { it.id }.toSet().size)
        assertEquals(models.size, models.map { it.archiveUrl }.toSet().size)
        assertTrue(models.any { it.engine == LocalAsrEngine.SENSE_VOICE })
        assertTrue(models.any { it.engine == LocalAsrEngine.WHISPER })
        models.forEach { model ->
            assertTrue(model.name.isNotBlank())
            assertTrue(model.archiveUrl.startsWith("https://github.com/k2-fsa/sherpa-onnx/releases/"))
            assertEquals("SHA-256 must be 64 hex chars for ${model.id}", 64, model.sha256.length)
            assertTrue(model.sha256.all { it in "0123456789abcdef" })
            assertTrue(model.archiveSizeBytes > 50_000_000)
            assertTrue(model.requiredFiles.any { it.endsWith(".onnx") })
            assertTrue(model.requiredFiles.any { it.endsWith("tokens.txt") })
            assertTrue(model.downloadLabel.endsWith(" MB"))
        }
        assertEquals(LocalAsrModels.SENSE_VOICE_SMALL, LocalAsrModels.all.first { it.recommended }.id)
    }

    @Test fun knownArchiveHashesMatchOfficialReleaseAssets() {
        assertEquals(
            "7d1efa2138a65b0b488df37f8b89e3d91a60676e416f515b952358d83dfd347e",
            LocalAsrModels.byId(LocalAsrModels.SENSE_VOICE_SMALL)!!.sha256,
        )
        assertEquals(
            "c46116994e539aa165266d96b325252728429c12535eb9d8b6a2b10f129e66b1",
            LocalAsrModels.byId(LocalAsrModels.WHISPER_TINY)!!.sha256,
        )
        assertEquals(
            "911b2083efd7c0dca2ac3b358b75222660dc09fb716d64fbfc417ba6c99ff3de",
            LocalAsrModels.byId(LocalAsrModels.WHISPER_BASE)!!.sha256,
        )
    }

    @Test fun localProviderConfigNeedsNoApiKeyOrHttpsEndpoint() {
        val config = ProviderConfig(
            kind = AiKind.ASR,
            name = "本地 SenseVoiceSmall",
            adapter = Adapters.LOCAL_SHERPA,
            baseUrl = ProviderTemplates.LOCAL_BASE_URL,
            model = LocalAsrModels.SENSE_VOICE_SMALL,
        )
        assertTrue(config.isLocal)
        assertFalse(config.requiresApiKey)
        assertTrue(config.hasKey)
        // Cloud provider still requires a key.
        val cloud = config.copy(adapter = Adapters.OPENAI_ASR, baseUrl = "https://api.example.com/v1")
        assertFalse(cloud.isLocal)
        assertTrue(cloud.requiresApiKey)
        assertFalse(cloud.hasKey)
        // Demo provider needs neither.
        val demo = ProviderTemplates.demo(AiKind.ASR)
        assertFalse(demo.requiresApiKey)
        assertTrue(demo.hasKey)
    }

    @Test fun seededLocalTemplatesCoverEveryCatalogModel() {
        val templates = ProviderTemplates.localAsrTemplates
        assertEquals(LocalAsrModels.all.size, templates.size)
        LocalAsrModels.all.forEach { model ->
            val template = templates.firstOrNull { it.model == model.id }
            assertNotNull("template for ${model.id}", template)
            assertEquals(Adapters.LOCAL_SHERPA, template!!.adapter)
            assertEquals(ProviderTemplates.LOCAL_BASE_URL, template.baseUrl)
            assertTrue(template.maxConcurrency in 1..2)
            assertTrue(ProviderTemplates.defaultsForSeeding().any { it.adapter == Adapters.LOCAL_SHERPA && it.model == model.id })
        }
        assertTrue(Adapters.label(Adapters.LOCAL_SHERPA).contains("sherpa-onnx"))
    }
}
