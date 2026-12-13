package ru.layerpilot

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import ru.layerpilot.data.printer.PrinterMonitor
import ru.layerpilot.data.security.PrinterTls
import ru.layerpilot.data.settings.SettingsRepository
import ru.layerpilot.data.stats.StatsRepository

class LayerPilotApp : Application() {

    /** Живут весь процесс: записи настроек и статистики не теряются при смене Activity. */
    lateinit var settingsRepo: SettingsRepository
        private set
    lateinit var statsRepo: StatsRepository
        private set
    lateinit var printerMonitor: PrinterMonitor
        private set

    override fun onCreate() {
        super.onCreate()
        PrinterTls.init(this)
        createNotificationChannel()
        settingsRepo = SettingsRepository(this)
        statsRepo = StatsRepository(this)
        printerMonitor = PrinterMonitor(this, settingsRepo, statsRepo)
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        val events = NotificationChannel(
            CHANNEL_PRINTER,
            getString(R.string.app_name) + " · события",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Завершение печати и ошибки (со звуком)"
            setShowBadge(true)
        }
        val progress = NotificationChannel(
            CHANNEL_PROGRESS,
            getString(R.string.app_name) + " · прогресс",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Тихий прогресс печати в шторке"
            setShowBadge(false)
            setSound(null, null)
            enableVibration(false)
            enableLights(false)
        }
        manager.createNotificationChannels(listOf(events, progress))
    }

    companion object {
        const val CHANNEL_PRINTER = "printer_events"
        const val CHANNEL_PROGRESS = "print_progress"
    }
}
