package ru.layerpilot.data.stats

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

private val Context.statsStore: DataStore<Preferences> by preferencesDataStore(name = "print_stats")

data class PrintStats(
    val totalMinutes: Int = 0,
    val printsFinished: Int = 0,
    val lastJob: String = "",
    val lastAt: Long = 0,
) {
    val totalHours: Float get() = totalMinutes / 60f
}

data class PrintEvent(
    val id: Long,
    val name: String,
    val printer: String,
    val startedAt: Long,
    val finishedAt: Long,
    val minutes: Int,
    val success: Boolean,
    val energyKwh: Float,
    val cost: Float,
    val filamentGrams: Float,
)

/**
 * Локальная статистика: сколько печатали и сколько раз завершили.
 * Принтер не отдаёт общий счётчик часов по MQTT, поэтому считаем сами.
 *
 * Запись идёт через conflated-канал: на диск всегда попадает последнее
 * состояние, параллельные изменения не перезаписывают друг друга.
 */
class StatsRepository(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _stats = MutableStateFlow(PrintStats())
    val stats: StateFlow<PrintStats> = _stats
    private val _events = MutableStateFlow<List<PrintEvent>>(emptyList())
    val events: StateFlow<List<PrintEvent>> = _events
    private val dirty = Channel<Unit>(Channel.CONFLATED)

    init {
        scope.launch {
            val prefs = runCatching { context.statsStore.data.first() }.getOrNull()
            if (prefs != null) {
                _stats.value = PrintStats(
                    totalMinutes = prefs[Keys.MINUTES] ?: 0,
                    printsFinished = prefs[Keys.FINISHED] ?: 0,
                    lastJob = prefs[Keys.LAST_JOB] ?: "",
                    lastAt = prefs[Keys.LAST_AT] ?: 0,
                )
                _events.value = parseEvents(prefs[Keys.EVENTS].orEmpty())
            }
        }
        scope.launch {
            while (true) {
                dirty.receive()
                persistNow()
            }
        }
    }

    fun addEvent(event: PrintEvent) {
        _events.value = (_events.value + event).takeLast(MAX_EVENTS)
        markDirty()
    }

    fun clearEvents() {
        _events.value = emptyList()
        markDirty()
    }

    private fun parseEvents(raw: String): List<PrintEvent> = runCatching {
        if (raw.isBlank()) return@runCatching emptyList()
        val arr = JSONArray(raw)
        buildList {
            for (i in 0 until minOf(arr.length(), MAX_EVENTS)) {
                val o = arr.optJSONObject(i) ?: continue
                add(
                    PrintEvent(
                        id = o.optLong("id"), name = o.optString("name").take(120),
                        printer = o.optString("printer").take(120),
                        startedAt = o.optLong("started"), finishedAt = o.optLong("finished"),
                        minutes = o.optInt("minutes").coerceAtLeast(0),
                        success = o.optBoolean("success"),
                        energyKwh = o.optDouble("energy", 0.0).toFloat().coerceAtLeast(0f),
                        cost = o.optDouble("cost", 0.0).toFloat().coerceAtLeast(0f),
                        filamentGrams = o.optDouble("grams", 0.0).toFloat().coerceAtLeast(0f),
                    ),
                )
            }
        }
    }.getOrDefault(emptyList())

    private suspend fun persistNow() {
        val stats = _stats.value
        val arr = JSONArray()
        _events.value.forEach {
            arr.put(
                JSONObject().put("id", it.id).put("name", it.name).put("printer", it.printer)
                    .put("started", it.startedAt).put("finished", it.finishedAt)
                    .put("minutes", it.minutes).put("success", it.success)
                    .put("energy", it.energyKwh.toDouble()).put("cost", it.cost.toDouble())
                    .put("grams", it.filamentGrams.toDouble()),
            )
        }
        runCatching {
            context.statsStore.edit { p ->
                p[Keys.MINUTES] = stats.totalMinutes.coerceAtLeast(0)
                p[Keys.FINISHED] = stats.printsFinished.coerceAtLeast(0)
                p[Keys.LAST_JOB] = stats.lastJob
                p[Keys.LAST_AT] = stats.lastAt
                p[Keys.EVENTS] = arr.toString()
            }
        }
    }

    fun addMinute() {
        _stats.value = _stats.value.copy(totalMinutes = _stats.value.totalMinutes + 1)
        markDirty()
    }

    fun finish(jobName: String) {
        _stats.value = _stats.value.copy(
            printsFinished = _stats.value.printsFinished + 1,
            lastJob = jobName,
            lastAt = System.currentTimeMillis(),
        )
        markDirty()
    }

    /** Ручная правка: часы и число завершённых печатей. */
    fun updateManual(totalMinutes: Int, printsFinished: Int) {
        _stats.value = _stats.value.copy(
            totalMinutes = totalMinutes.coerceAtLeast(0),
            printsFinished = printsFinished.coerceAtLeast(0),
        )
        markDirty()
    }

    fun reset() {
        _stats.value = PrintStats()
        _events.value = emptyList()
        markDirty()
    }

    fun close() {
        scope.cancel()
    }

    private fun markDirty() {
        dirty.trySend(Unit)
    }

    private object Keys {
        val MINUTES = intPreferencesKey("total_minutes")
        val FINISHED = intPreferencesKey("prints_finished")
        val LAST_JOB = stringPreferencesKey("last_job")
        val LAST_AT = longPreferencesKey("last_at")
        val EVENTS = stringPreferencesKey("events")
    }

    private companion object {
        const val MAX_EVENTS = 200
    }
}
