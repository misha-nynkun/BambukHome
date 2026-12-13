package ru.layerpilot.widget

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import ru.layerpilot.MainActivity
import ru.layerpilot.R

/** Плитка в быстрых настройках: статус и быстрый вход в BambukHome. */
class PrinterTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        val tile = qsTile ?: return
        val p = getSharedPreferences("widget", MODE_PRIVATE)
        val phase = p.getString("phase", "IDLE") ?: "IDLE"
        val progress = p.getInt("progress", 0)
        tile.state = when (phase) {
            "PRINTING", "PAUSED", "PREPARE" -> Tile.STATE_ACTIVE
            else -> Tile.STATE_INACTIVE
        }
        tile.label = when (phase) {
            "PRINTING" -> "Печать $progress%"
            "PAUSED" -> "Пауза $progress%"
            "FINISHED" -> "Готово"
            "FAILED" -> "Ошибка"
            else -> "BambuHome"
        }
        tile.icon = android.graphics.drawable.Icon.createWithResource(this, R.drawable.ic_stat_bambuk)
        tile.updateTile()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    override fun onClick() {
        super.onClick()
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (Build.VERSION.SDK_INT >= 34) {
            val pending = PendingIntent.getActivity(
                this, 0, intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            startActivityAndCollapse(pending)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}
