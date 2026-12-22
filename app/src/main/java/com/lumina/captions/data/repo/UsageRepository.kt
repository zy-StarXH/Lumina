package com.lumina.captions.data.repo

import com.lumina.captions.data.db.UsageDao
import com.lumina.captions.data.db.UsageEntity
import com.lumina.captions.domain.model.AiKind
import com.lumina.captions.domain.model.UsageRecord
import com.lumina.captions.domain.model.UsageSummary
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import java.time.ZoneId

class UsageRepository(
    private val dao: UsageDao,
    scope: CoroutineScope,
) {
    val records: StateFlow<List<UsageRecord>> = dao.observeAll()
        .map { list -> list.map { it.toDomain() } }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    fun summarize(records: List<UsageRecord>, now: Long = System.currentTimeMillis()): UsageSummary {
        val monthStart = startOfMonth(now)
        return UsageSummary(
            totalCostUsd = records.sumOf { it.costUsd },
            monthCostUsd = records.filter { it.timestamp >= monthStart }.sumOf { it.costUsd },
            totalCalls = records.size,
            asrSeconds = records.filter { it.kind == AiKind.ASR }.sumOf { it.units },
            translationTokens = records.filter { it.kind == AiKind.TRANSLATION }.sumOf { it.units },
            records = records,
        )
    }

    suspend fun record(
        kind: AiKind,
        providerName: String,
        model: String,
        units: Double,
        unitLabel: String,
        costUsd: Double,
        note: String = "",
    ) {
        dao.insert(
            UsageEntity(
                timestamp = System.currentTimeMillis(),
                kind = kind.name,
                providerName = providerName,
                model = model,
                units = units,
                unitLabel = unitLabel,
                costUsd = costUsd.coerceAtLeast(0.0),
                note = note,
            )
        )
    }

    suspend fun monthCostUsd(now: Long = System.currentTimeMillis()): Double =
        dao.getCostSince(startOfMonth(now))

    suspend fun clear() = dao.clear()

    suspend fun pruneOlderThan(days: Int) {
        val cutoff = System.currentTimeMillis() - days.toLong() * 24L * 60L * 60L * 1000L
        dao.deleteBefore(cutoff)
    }

    private fun UsageEntity.toDomain(): UsageRecord = UsageRecord(
        id = id,
        timestamp = timestamp,
        kind = runCatching { AiKind.valueOf(kind) }.getOrDefault(AiKind.TRANSLATION),
        providerName = providerName,
        model = model,
        units = units,
        unitLabel = unitLabel,
        costUsd = costUsd,
        note = note,
    )

    companion object {
        fun startOfMonth(now: Long = System.currentTimeMillis()): Long {
            val zone = ZoneId.systemDefault()
            val date = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
            return LocalDate.of(date.year, date.monthValue, 1)
                .atStartOfDay(zone)
                .toInstant()
                .toEpochMilli()
        }
    }
}
