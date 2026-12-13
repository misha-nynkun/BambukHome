package ru.layerpilot.data.printer

import android.app.Notification
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import ru.layerpilot.LayerPilotApp
import ru.layerpilot.MainActivity
import ru.layerpilot.R
import ru.layerpilot.data.maintenance.HmsCatalog
import ru.layerpilot.data.model.PrintPhase
import ru.layerpilot.data.model.PrinterSnapshot
import ru.layerpilot.data.settings.AppSettings
import ru.layerpilot.data.settings.SettingsRepository
import ru.layerpilot.data.stats.PrintEvent
import ru.layerpilot.data.stats.StatsRepository
import ru.layerpilot.notifications.PrintMonitorService
import ru.layerpilot.notifications.PrintNotifications
import ru.layerpilot.notifications.PrintState
import ru.layerpilot.widget.WidgetUpdater

/**
 * Живёт в Application, а не в Activity: связь с принтером и уведомления
 * продолжают работать, когда экран приложения свёрнут.
 */
class PrinterMonitor(
    private val app: android.app.Application,
    private val settingsRepo: SettingsRepository,
    private val statsRepo: StatsRepository,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val printer = PrinterRepository()
    val snapshot = printer.snapshot
    val connection = printer.connection

    private var lastConnectionKey = "none"
    private var statsTicker: Job? = null
    private var jobStartedAt = 0L
    private var jobStartName = ""
    private var lastWidgetKey = ""
    private var lastWidgetAt = 0L
    private var activePrintSeen = false
    private var lastPauseKey = ""
    @Volatile
    private var serviceRunning = false

    private val settings: AppSettings
        get() = settingsRepo.settings.value
    private val notifPrefs by lazy {
        app.getSharedPreferences("notification_state", android.content.Context.MODE_PRIVATE)
    }

    init {
        scope.launch {
            settingsRepo.settings.collectLatest { s ->
                val key = connectionKey(s)
                if (key != lastConnectionKey) {
                    lastConnectionKey = key
                    if (!s.isConfigured) {
                        printer.disconnect()
                    } else {
                        printer.connect(
                            PrinterConfig(s.host, s.accessCode, s.serial, s.model, s.printerName),
                            demoMode = s.demoMode,
                            demoWithAms = s.demoAms,
                        )
                    }
                }
                updateForeground(s)
            }
        }
        scope.launch { observeEvents() }
    }

    fun reconnect() {
        val s = settings
        if (!s.isConfigured) return
        lastConnectionKey = connectionKey(s)
        printer.connect(
            PrinterConfig(s.host, s.accessCode, s.serial, s.model, s.printerName),
            s.demoMode,
            s.demoAms,
        )
    }

    /** Вызывается из Activity.onStart: гарантирует FGS после возврата из фона. */
    fun ensureForeground() {
        updateForeground(settings)
    }

    private suspend fun observeEvents() {
        var previous: PrinterSnapshot? = null
        printer.snapshot.collect { now ->
            val before = previous
            previous = now
            val s = settings
            updateForeground(s, now)
            if (before == null) return@collect

            val finishKey = "finish|${s.serial.ifBlank { s.host }}|${now.jobName}|${now.totalLayers}"
            val activeNow = now.phase == PrintPhase.PRINTING || now.phase == PrintPhase.PREPARE
            if (activeNow && !activePrintSeen) {
                notifPrefs.edit().remove("finish_key").apply()
                lastPauseKey = ""
            }
            if (activeNow) activePrintSeen = true
            if (now.phase == PrintPhase.IDLE || now.phase == PrintPhase.OFFLINE ||
                now.phase == PrintPhase.FAILED
            ) {
                activePrintSeen = false
            }

            // RemoteViews и IPC дорогие: виджет обновляем не чаще раза в 10 секунд.
            val widgetKey = "${now.phase}|${now.jobName}|${now.progress / 5}|${now.remainingMin / 5}"
            val nowMs = System.currentTimeMillis()
            if (widgetKey != lastWidgetKey || nowMs - lastWidgetAt > 10_000L) {
                lastWidgetKey = widgetKey
                lastWidgetAt = nowMs
                runCatching { WidgetUpdater.save(app, now, s) }
            }

            if (now.phase == PrintPhase.PRINTING && before.phase != PrintPhase.PRINTING) {
                jobStartedAt = System.currentTimeMillis()
                jobStartName = now.jobName
            }
            if (jobStartedAt > 0 &&
                (now.phase == PrintPhase.FINISHED || now.phase == PrintPhase.FAILED) &&
                before.phase != now.phase
            ) {
                val end = System.currentTimeMillis()
                val minutes = ((end - jobStartedAt) / 60_000L).toInt().coerceAtLeast(1)
                val energy = minutes / 60f * 0.08f
                statsRepo.addEvent(
                    PrintEvent(
                        id = end,
                        name = jobStartName.ifBlank { "Модель" },
                        printer = settings.printerName,
                        startedAt = jobStartedAt,
                        finishedAt = end,
                        minutes = minutes,
                        success = now.phase == PrintPhase.FINISHED,
                        energyKwh = energy,
                        cost = energy * settings.energyPricePerKwh,
                        filamentGrams = 0f,
                    ),
                )
                jobStartedAt = 0L
                jobStartName = ""
            }

            if (now.phase == PrintPhase.PRINTING) {
                if (statsTicker == null) {
                    statsTicker = scope.launch {
                        while (true) {
                            delay(60_000)
                            statsRepo.addMinute()
                        }
                    }
                }
            } else {
                statsTicker?.cancel()
                statsTicker = null
            }
            if (now.phase == PrintPhase.FINISHED && before.phase != PrintPhase.FINISHED) {
                statsRepo.finish(now.jobName)
            }

            if (!s.notifications) return@collect
            when {
                now.phase == PrintPhase.FINISHED && before.phase != PrintPhase.FINISHED &&
                    s.notifyFinish && activePrintSeen &&
                    notifPrefs.getString("finish_key", "") != finishKey -> {
                    activePrintSeen = false
                    notifPrefs.edit().putString("finish_key", finishKey).apply()
                    notify("Печать завершена", "«${now.jobName.ifBlank { "Модель" }}» готова. Заберите со стола.")
                }
                now.phase == PrintPhase.PAUSED && before.phase != PrintPhase.PAUSED && s.notifyPause &&
                    !(s.liveNotification && s.notifications) && activePrintSeen -> {
                    val pauseKey = "pause|${s.serial.ifBlank { s.host }}|${now.jobName}|${now.layer}"
                    if (pauseKey != lastPauseKey) {
                        lastPauseKey = pauseKey
                        notify(
                            "Печать на паузе",
                            now.stageLabel.ifBlank { now.jobName.ifBlank { "Принтер ждёт" } },
                            silent = true,
                        )
                    }
                }
                else -> {
                    val activePrint = now.phase == PrintPhase.PRINTING ||
                        now.phase == PrintPhase.PAUSED
                    val notified = notifPrefs.getStringSet("error_codes", emptySet())
                        ?.toMutableSet() ?: mutableSetOf()
                    if (now.errors.isEmpty() && notified.isNotEmpty()) {
                        notifPrefs.edit().remove("error_codes").apply()
                        notified.clear()
                    }
                    val fresh = now.errors.filter { e ->
                        val filamentSensor = e.code.startsWith("07FF-2000-0002") ||
                            e.code.startsWith("07FF-7000-0002")
                        before.errors.none { it.code == e.code } &&
                            e.code !in notified &&
                            (activePrint || !filamentSensor)
                    }
                    if (fresh.isNotEmpty() && s.notifyError) {
                        val info = HmsCatalog.explain(fresh.last().code)
                        notified.addAll(fresh.map { it.code })
                        notifPrefs.edit().putStringSet("error_codes", notified).apply()
                        notify(
                            "Ошибка: ${info.title}",
                            "${info.cause} ${info.actions.firstOrNull().orEmpty()}",
                        )
                    }
                }
            }
        }
    }

    private fun updateForeground(s: AppSettings, state: PrinterSnapshot = printer.snapshot.value) {
        val active = state.phase == PrintPhase.PRINTING ||
            state.phase == PrintPhase.PAUSED || state.phase == PrintPhase.PREPARE
        val live = s.notifications && s.liveNotification && active
        val monitoring = s.notifications && s.backgroundMonitoring
        val shouldRun = s.isConfigured && (monitoring || live) &&
            PrintNotifications.allowed(app)
        if (shouldRun) {
            if (PrintMonitorService.isRunning) {
                serviceRunning = true
            } else {
                serviceRunning = PrintMonitorService.start(app)
            }
            if (serviceRunning) PrintState.set(state, s.printerName)
        } else {
            PrintState.clear()
            if (serviceRunning || PrintMonitorService.isRunning) {
                PrintMonitorService.stop(app)
            }
            serviceRunning = false
        }
    }

    private fun notify(title: String, text: String, silent: Boolean = false) {
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(app, android.Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return
        val s = settings
        val pending = PendingIntent.getActivity(
            app, 0, Intent(app, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val channel = if (silent) LayerPilotApp.CHANNEL_PROGRESS else LayerPilotApp.CHANNEL_PRINTER
        val builder = Notification.Builder(app, channel)
            .setSmallIcon(R.drawable.ic_stat_layerpilot)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setGroup("bambu_${s.serial.ifBlank { s.host }}")
            .setTimeoutAfter(3_600_000L)
        val id = when {
            title.startsWith("Печать завершена") -> 7101
            title.startsWith("Печать на паузе") -> 7102
            title.startsWith("Ошибка") -> 7103
            else -> 7104
        }
        runCatching { NotificationManagerCompat.from(app).notify(id, builder.build()) }
    }

    private fun connectionKey(s: AppSettings): String = listOf(
        s.activePrinterId, s.host, s.accessCode, s.serial, s.model, s.demoMode,
        if (s.demoMode) s.demoAms else true,
    ).joinToString("|")

    fun close() {
        scope.cancel()
        printer.close()
    }
}
