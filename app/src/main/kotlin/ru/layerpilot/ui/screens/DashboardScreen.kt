package ru.layerpilot.ui.screens

import ru.layerpilot.data.settings.DashboardSection
import ru.layerpilot.data.settings.dashboardHiddenSections
import ru.layerpilot.data.settings.dashboardSections
import ru.layerpilot.data.settings.encodeDashboardHidden
import ru.layerpilot.data.settings.encodeDashboardOrder
import ru.layerpilot.data.settings.profileList
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.foundation.horizontalScroll
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.Surface
import ru.layerpilot.ui.locale.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.layerpilot.data.model.PrintPhase
import ru.layerpilot.data.model.PrinterSnapshot
import ru.layerpilot.data.model.Spool
import ru.layerpilot.data.printer.ConnectionStatus
import ru.layerpilot.ui.AppViewModel
import ru.layerpilot.ui.components.ConnectionBadge
import ru.layerpilot.ui.components.SpoolDot
import ru.layerpilot.ui.components.StatBlock
import ru.layerpilot.ui.components.StatusChip
import ru.layerpilot.ui.components.TonalCard
import ru.layerpilot.ui.components.WaveGauge
import ru.layerpilot.ui.components.WavyProgress
import ru.layerpilot.ui.components.pressScale
import ru.layerpilot.ui.components.slotLabel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    vm: AppViewModel,
    onSettings: () -> Unit,
    onControl: () -> Unit,
    onAms: () -> Unit,
    onCamera: () -> Unit,
    onFiles: () -> Unit,
    onPrinters: () -> Unit,
    onFarm: () -> Unit = {},
) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    // Не разворачиваем snapshot в состояние на весь экран: каждая карточка
    // читает его сама, поэтому обновление прогресса не перерисовывает камеру,
    // списки и остальные секции.
    val snapshot = vm.snapshot.collectAsStateWithLifecycle()
    val connection by vm.connection.collectAsStateWithLifecycle()
    val transfer by vm.transfer.collectAsStateWithLifecycle()
    val online = connection is ConnectionStatus.Connected
    val demo = settings.demoMode
    val profiles = remember(settings.printersJson, settings.host, settings.activePrinterId) {
        settings.profileList()
    }
    val activeProfileId = settings.activePrinterId.ifBlank { profiles.firstOrNull()?.id.orEmpty() }

    var showStop by remember { mutableStateOf(false) }
    var showPause by remember { mutableStateOf(false) }
    var showSpeed by remember { mutableStateOf(false) }
    var showLayout by remember { mutableStateOf(false) }
    val hiddenSections = remember(settings.dashboardHidden) { settings.dashboardHiddenSections() }
    val sections = remember(settings.dashboardOrder) { settings.dashboardSections() }
    val hasErrors by remember(snapshot) {
        derivedStateOf {
            val s = snapshot.value
            s.errors.isNotEmpty() || s.printError != 0
        }
    }
    var pullRefreshing by remember { mutableStateOf(false) }
    val pullScope = rememberCoroutineScope()

    val cameraAvailable = (settings.demoMode || settings.model.hasCamera) &&
        "camera" !in hiddenSections

    PullToRefreshBox(
        isRefreshing = pullRefreshing,
        onRefresh = {
            pullRefreshing = true
            vm.requestRefresh()
            pullScope.launch {
                delay(1200)
                pullRefreshing = false
            }
        },
    ) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .padding(horizontal = 18.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    settings.printerName,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    if (demo) "демонстрация · без принтера" else settings.host.ifBlank { "адрес не задан" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            ConnectionBadge(connection, onClick = onSettings)
            Spacer(Modifier.width(4.dp))
            if (settings.showFarmQuickAction && profiles.size >= 3) {
                IconButton(onClick = onFarm) {
                    Icon(Icons.Rounded.Storage, "Ферма принтеров",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            IconButton(onClick = { showLayout = true }) {
                Icon(Icons.Rounded.Tune, "Настроить экран",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = onSettings) {
                Icon(Icons.Rounded.Settings, "Настройки", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        if (profiles.size > 12) {
            Surface(
                onClick = onPrinters,
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
            ) {
                Row(Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Print, null, Modifier.size(17.dp),
                        tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "${settings.printerName} · ${profiles.size} принтеров",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Text("Выбрать", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary)
                }
            }
        } else if (profiles.size > 1) {
            Row(
                Modifier.fillMaxWidth().padding(bottom = 10.dp).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                profiles.forEach { profile ->
                    val selected = profile.id == activeProfileId
                    Surface(
                        onClick = {
                            if (selected) onPrinters() else vm.switchPrinter(profile.id)
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.pressScale(),
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        Row(Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier.size(7.dp)
                                    .background(
                                        if (selected) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.outline,
                                        CircleShape,
                                    ),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                profile.name,
                                fontSize = 11.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                }
                Surface(
                    onClick = onPrinters,
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Icon(Icons.Rounded.Add, "Принтеры", Modifier.padding(7.dp).size(16.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        if (!online) {
            OfflineCard(
                message = when (val c = connection) {
                    is ConnectionStatus.Error -> c.message
                    is ConnectionStatus.Reconnecting -> "Переподключение: ${c.reason}"
                    is ConnectionStatus.Connecting -> "Подключаемся к ${settings.host}…"
                    else -> "Принтер не подключён"
                },
                onRetry = { vm.reconnect() },
                onSettings = onSettings,
            )
            Spacer(Modifier.height(14.dp))
        }

        var rendered = 0
        sections.forEach { section ->
            if (section.id in hiddenSections) return@forEach
            if (section == DashboardSection.CAMERA && !cameraAvailable) return@forEach
            if (section == DashboardSection.ERRORS && !hasErrors) return@forEach
            if (rendered > 0) Spacer(Modifier.height(14.dp))
            when (section) {
                DashboardSection.HERO -> HeroCard(
                    snapshot = snapshot,
                    online = online,
                    demo = demo,
                    gaugeWavy = settings.gaugeWavy,
                    gaugeAmplitude = settings.gaugeAmplitude,
                    gaugeSpeed = settings.gaugeSpeed,
                    gaugeThickness = settings.gaugeThickness,
                    onOpenControl = onControl,
                )
                DashboardSection.QUICK -> QuickActionsRow(
                    vm = vm,
                    state = snapshot,
                    online = online,
                    onPause = { showPause = true },
                    onStop = { showStop = true },
                    onSpeed = { showSpeed = true },
                )
                DashboardSection.TEMPS -> TempsRow(
                    state = snapshot,
                    showChamber = settings.model.hasChamber,
                )
                DashboardSection.AMS -> AmsStrip(snapshot = snapshot, onOpen = onAms)
                DashboardSection.ERRORS -> ErrorCard(snapshot = snapshot, onClear = { vm.clearError() })
                DashboardSection.CAMERA -> DashboardCameraSection(
                    vm = vm,
                    onOpen = onCamera,
                )
                DashboardSection.ACTIONS -> OfflineActionsRow(
                    onFiles = onFiles,
                    onControl = onControl,
                )
            }
            rendered++
        }

        transfer?.let {
            Spacer(Modifier.height(14.dp))
            ru.layerpilot.ui.components.ProgressOverlay(it)
        }

        // Нижняя панель теперь занимает место в Scaffold, поэтому большой
        // «пустой» отступ в конце больше не нужен.
        Spacer(Modifier.height(24.dp))
    }
    }

    if (showStop) {
        AlertDialog(
            onDismissRequest = { showStop = false },
            icon = { Icon(Icons.Rounded.ErrorOutline, null) },
            title = { Text("Остановить печать?") },
            text = { Text("Продолжить будет нельзя. Модель останется на столе, принтер освободится.") },
            confirmButton = {
                TextButton(onClick = { showStop = false; vm.stop() }) {
                    Text("Остановить", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { showStop = false }) { Text("Отмена") } },
        )
    }

    if (showPause) {
        AlertDialog(
            onDismissRequest = { showPause = false },
            icon = { Icon(Icons.Rounded.Pause, null) },
            title = { Text("Поставить печать на паузу?") },
            text = {
                Text(
                    "Печать приостановится. Прогресс и модель сохранятся — продолжить можно " +
                        "кнопкой «Продолжить». Не оставляйте принтер без присмотра надолго.",
                )
            },
            confirmButton = {
                TextButton(onClick = { showPause = false; vm.pause() }) {
                    Text("Пауза")
                }
            },
            dismissButton = { TextButton(onClick = { showPause = false }) { Text("Отмена") } },
        )
    }

    if (showSpeed) {
        ModalBottomSheet(
            onDismissRequest = { showSpeed = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 32.dp)) {
                Text("Скорость печати", style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold)
                Text("Меняется на лету, не влияет на уже напечатанные слои",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(12.dp))
                (1..4).forEach { level ->
                    val name = PrinterSnapshot.SPEED_NAMES[level] ?: ""
                    val pct = PrinterSnapshot.SPEED_PERCENT[level] ?: 100
                    Surface(
                        onClick = { vm.setSpeed(level); showSpeed = false },
                        color = if (level == snapshot.value.speedLevel) MaterialTheme.colorScheme.primaryContainer
                        else Color.Transparent,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(Modifier.padding(horizontal = 14.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(name, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                            Text("$pct%", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }

    if (showLayout) {
        DashboardLayoutSheet(
            settings = settings,
            onDismiss = { showLayout = false },
            onSave = { order, hidden ->
                showLayout = false
                vm.updateSettings {
                    it.copy(
                        dashboardOrder = encodeDashboardOrder(order),
                        dashboardHidden = encodeDashboardHidden(hidden),
                    )
                }
            },
        )
    }
}

@Composable
private fun HeroCard(
    snapshot: State<PrinterSnapshot>,
    online: Boolean,
    demo: Boolean,
    gaugeWavy: Boolean,
    gaugeAmplitude: Int,
    gaugeSpeed: Int,
    gaugeThickness: Int,
    onOpenControl: () -> Unit,
) {
    val state = snapshot.value
    val busy = state.phase in listOf(PrintPhase.PRINTING, PrintPhase.PAUSED, PrintPhase.PREPARE)
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusChip(state.phase, demo = demo)
                Spacer(Modifier.weight(1f))
                if (busy) {
                    Text(
                        state.stageLabel.ifBlank { state.speedName },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 10.dp),
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        when {
                            !online -> "Принтер выключен"
                            busy -> state.jobName.ifBlank { "Печать" }
                            state.phase == PrintPhase.FINISHED -> state.jobName.ifBlank { "Печать завершена" }
                            else -> "Принтер свободен"
                        },
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val subtitle = when {
                        !online -> "Проверьте питание и Wi-Fi"
                        busy -> "Слой ${state.layer} из ${state.totalLayers.takeIf { it > 0 } ?: "—"}"
                        state.phase == PrintPhase.FINISHED -> "Можно забирать со стола"
                        else -> null
                    }
                    if (subtitle != null) {
                        Spacer(Modifier.height(5.dp))
                        Text(
                            subtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (busy) {
                        Spacer(Modifier.height(14.dp))
                        StatBlock("Осталось", state.remainingLabel)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "финиш ≈ ${PrinterSnapshot.etaText(state.remainingMin)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                WaveGauge(
                    progress = state.progress / 100f,
                    // 126 dp → 116 dp: и круг, и текст внутри уменьшаются на ~8%.
                    size = 116.dp,
                    animated = busy,
                    wavy = gaugeWavy,
                    amplitudeLevel = gaugeAmplitude,
                    speedLevel = gaugeSpeed,
                    thicknessLevel = gaugeThickness,
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(onClick = onOpenControl)
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (busy) {
                    Text(
                        "Слой ${state.layer} / ${state.totalLayers} · ${state.speedName} ${state.speedPercent}%",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    Spacer(Modifier.weight(1f))
                }
                Icon(Icons.Rounded.Tune, null, Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.primary)
                Text(
                    "Настроить",
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 5.dp),
                )
            }
        }
    }
}

@Composable
private fun QuickActionsRow(
    vm: AppViewModel,
    state: State<PrinterSnapshot>,
    online: Boolean,
    onPause: () -> Unit,
    onStop: () -> Unit,
    onSpeed: () -> Unit,
) {
    val s = state.value
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        QuickAction(
            icon = if (s.phase == PrintPhase.PRINTING) Icons.Rounded.Pause
            else Icons.Rounded.PlayArrow,
            label = if (s.phase == PrintPhase.PRINTING) "Пауза" else "Продолжить",
            enabled = s.phase == PrintPhase.PRINTING || s.phase == PrintPhase.PAUSED,
            onClick = {
                when (s.phase) {
                    PrintPhase.PRINTING -> onPause()
                    PrintPhase.PAUSED -> vm.resume()
                    else -> Unit
                }
            },
            modifier = Modifier.weight(1f),
            container = MaterialTheme.colorScheme.primaryContainer,
            accent = MaterialTheme.colorScheme.onPrimaryContainer,
        )
        QuickAction(
            icon = Icons.Rounded.Stop,
            label = "Стоп",
            enabled = s.phase in listOf(PrintPhase.PRINTING, PrintPhase.PAUSED, PrintPhase.PREPARE),
            accent = MaterialTheme.colorScheme.onErrorContainer,
            container = MaterialTheme.colorScheme.errorContainer,
            onClick = onStop,
            modifier = Modifier.weight(1f),
        )
        QuickAction(
            icon = if (s.lightOn == true) Icons.Rounded.Lightbulb
            else Icons.Outlined.Lightbulb,
            label = if (s.lightOn == true) "Свет вкл" else "Свет",
            enabled = s.lightOn != null || s.phase != PrintPhase.OFFLINE,
            accent = MaterialTheme.colorScheme.onTertiaryContainer,
            container = MaterialTheme.colorScheme.tertiaryContainer,
            onClick = { vm.setLight(s.lightOn != true) },
            modifier = Modifier.weight(1f),
        )
        QuickAction(
            icon = Icons.Rounded.Speed,
            label = s.speedName,
            enabled = online,
            accent = MaterialTheme.colorScheme.onSecondaryContainer,
            container = MaterialTheme.colorScheme.secondaryContainer,
            onClick = onSpeed,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun TempsRow(state: State<PrinterSnapshot>, showChamber: Boolean) {
    val s = state.value
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        TempCard(
            label = "Сопло",
            current = s.nozzle,
            target = s.nozzleTarget,
            accent = MaterialTheme.colorScheme.tertiary,
            modifier = Modifier.weight(1f),
        )
        TempCard(
            label = "Стол",
            current = s.bed,
            target = s.bedTarget,
            accent = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f),
        )
        if (showChamber && (s.chamber ?: 0f) > 0f) {
            val chamber = s.chamber
            Box(Modifier.weight(1f)) {
                TempCard(
                    label = "Камера",
                    current = chamber ?: 0f,
                    target = null,
                    accent = MaterialTheme.colorScheme.secondary,
                    unavailable = chamber == null,
                )
            }
        }
    }
}

@Composable
private fun QuickAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accent: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    container: Color = MaterialTheme.colorScheme.primaryContainer,
) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            onClick = onClick,
            enabled = enabled,
            shape = RoundedCornerShape(21.dp),
            color = if (enabled) container else MaterialTheme.colorScheme.surfaceContainerHigh,
            border = androidx.compose.foundation.BorderStroke(
                1.dp,
                if (enabled) accent.copy(alpha = 0.18f)
                else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
            ),
            modifier = Modifier.size(62.dp).pressScale(),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    icon, null, Modifier.size(26.dp),
                    tint = if (enabled) accent
                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(label, fontSize = 11.sp, lineHeight = 15.sp, maxLines = 1,
            color = if (enabled) MaterialTheme.colorScheme.onSurfaceVariant
            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f))
    }
}

@Composable
private fun TempCard(
    label: String,
    current: Float,
    target: Float?,
    accent: Color,
    modifier: Modifier = Modifier,
    unavailable: Boolean = false,
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier,
    ) {
        Column(Modifier.padding(14.dp)) {
            Text(label.uppercase(), fontSize = 10.sp, lineHeight = 14.sp, letterSpacing = 0.8.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(4.dp))
            Text(
                if (unavailable) "—" else "${current.toInt()}°",
                fontSize = 28.sp, lineHeight = 38.sp,
                fontWeight = FontWeight.Bold,
                color = if (unavailable) MaterialTheme.colorScheme.onSurfaceVariant else accent,
            )
            Text(
                if (target != null && target > 0) "цель ${target.toInt()}°" else "",
                fontSize = 11.sp, lineHeight = 15.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun AmsStrip(snapshot: State<PrinterSnapshot>, onOpen: () -> Unit) {
    val state = snapshot.value
    Surface(
        onClick = onOpen,
        shape = RoundedCornerShape(26.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("AMS", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(8.dp))
                if (state.hasAms) {
                    val unit = state.amsUnits.firstOrNull()
                    Text(
                        "${unit?.humiditySummary ?: "влажность —"} · ${unit?.temp?.toInt() ?: "—"}°",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text("внешняя катушка", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.weight(1f))
                Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(12.dp))
            if (state.hasAms) {
                val used = state.usedFilaments.take(4)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    used.forEach { spool ->
                        SpoolTile(spool, active = spool.slot == state.activeSlot, modifier = Modifier.weight(1f))
                    }
                    repeat(4 - used.size) {
                        EmptySpoolTile(Modifier.weight(1f))
                    }
                }
            } else {
                val spool = state.externalSpool
                Row(verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    SpoolDot(
                        color = spool?.colorCompose ?: MaterialTheme.colorScheme.surfaceContainerHighest,
                        size = 34.dp,
                        active = state.activeSlot == 254,
                    )
                    Column(Modifier.weight(1f)) {
                        Text(spool?.type ?: "Не заряжена",
                            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            if (spool?.remain in 0..100) "осталось ${spool?.remain}%" else "остаток неизвестен",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (state.activeSlot == 254) {
                        Text("АКТИВНА", fontSize = 10.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}

@Composable
private fun SpoolTile(spool: Spool, active: Boolean, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(
                if (active) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                else MaterialTheme.colorScheme.surfaceContainerHigh
            )
            .padding(9.dp),
    ) {
        SpoolDot(spool.colorCompose, size = 20.dp, active = active)
        Spacer(Modifier.height(8.dp))
        Text(spool.type, fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        Text(
            if (spool.remain in 0..100) "${spool.remain}%" else "—",
            fontSize = 10.sp, lineHeight = 14.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun EmptySpoolTile(modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(9.dp),
    ) {
        Box(Modifier.size(20.dp).clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest))
        Spacer(Modifier.height(8.dp))
        Text("пусто", fontSize = 11.sp, lineHeight = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("—", fontSize = 10.sp, lineHeight = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ErrorCard(snapshot: State<PrinterSnapshot>, onClear: () -> Unit) {
    val state = snapshot.value
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.ErrorOutline, null, tint = MaterialTheme.colorScheme.onErrorContainer)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("Ошибка принтера", fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onErrorContainer)
                Text(
                    state.errors.firstOrNull()?.text ?: "Код ${state.printError}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    maxLines = 2,
                )
            }
            IconButton(onClick = onClear) {
                Icon(Icons.Rounded.Close, "Сбросить", tint = MaterialTheme.colorScheme.onErrorContainer)
            }
        }
    }
}

@Composable
private fun DashboardCameraSection(vm: AppViewModel, onOpen: () -> Unit) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val snapshot = vm.snapshot.collectAsStateWithLifecycle()
    val connection by vm.connection.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    var jpeg by remember { mutableStateOf<ByteArray?>(null) }
    var live by remember(settings.dashboardLive) { mutableStateOf(settings.dashboardLive) }
    val available = settings.demoMode || settings.model.hasCamera
    val online = connection is ConnectionStatus.Connected

    LaunchedEffect(available, online, settings.host, live) {
        if (!available || !online || !live) return@LaunchedEffect
        // Снимаем только пока экран реально виден: в фоне камера не должна
        // держать TLS-сокет и тратить батарею.
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                val shot = vm.cameraSnapshot()
                if (shot != null) jpeg = shot
                delay(6_000)
            }
        }
    }

    var bitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(jpeg) {
        val bytes = jpeg
        bitmap = if (bytes == null) null else withContext(Dispatchers.Default) {
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }
    }

    CameraCard(
        bitmap = bitmap,
        state = snapshot,
        live = live,
        onOpen = onOpen,
        onToggleLive = {
            val next = !live
            live = next
            vm.updateSettings { it.copy(dashboardLive = next) }
        },
    )
}

@Composable
private fun CameraCard(
    bitmap: ImageBitmap?,
    state: State<PrinterSnapshot>,
    live: Boolean,
    onOpen: () -> Unit,
    onToggleLive: () -> Unit,
) {
    val subtitle by remember(state) {
        derivedStateOf {
            val s = state.value
            if (s.phase == PrintPhase.PRINTING) "${s.progress}% · ${s.remainingLabel}"
            else "нажмите, чтобы открыть"
        }
    }
    Surface(
        onClick = onOpen,
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(28.dp))) {
            if (bitmap != null) {
                Image(bitmap, contentDescription = "Камера принтера", modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop)
            } else {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Rounded.CameraAlt, null, Modifier.size(34.dp),
                            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f))
                        Spacer(Modifier.height(6.dp))
                        Text("Камера · подключение…", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        0.55f to Color.Transparent,
                        1f to Color.Black.copy(alpha = 0.72f),
                    )
                )
            )
            Surface(
                onClick = onToggleLive,
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.45f),
                modifier = Modifier.align(Alignment.TopStart).padding(12.dp),
            ) {
                Row(
                    Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (live) {
                        Box(Modifier.size(7.dp).clip(CircleShape).background(Color(0xFFFF6E66)))
                        Text("LIVE", fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.Bold,
                            color = Color.White, letterSpacing = 1.sp)
                    } else {
                        Icon(Icons.Rounded.PlayArrow, null, Modifier.size(12.dp), tint = Color.White)
                        Text("ВКЛЮЧИТЬ LIVE", fontSize = 10.sp, lineHeight = 14.sp,
                            fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.9f),
                            letterSpacing = 0.6.sp)
                    }
                }
            }
            if (!live) {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)))
            }
            Row(
                Modifier.align(Alignment.BottomStart).padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Камера", style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold, color = Color.White)
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.8f),
                    )
                }
                Surface(shape = CircleShape, color = Color.White.copy(alpha = 0.16f)) {
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.CameraAlt, null, Modifier.size(16.dp), tint = Color.White)
                        Spacer(Modifier.width(6.dp))
                        Text("Смотреть", fontSize = 12.sp, lineHeight = 17.sp, color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun OfflineCard(message: String, onRetry: () -> Unit, onSettings: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(26.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.WifiOff, null, tint = MaterialTheme.colorScheme.onErrorContainer)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("Нет связи с принтером", fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onErrorContainer)
                    Text(message, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer, maxLines = 2)
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onRetry) { Text("Подключиться снова") }
                TextButton(onClick = onSettings) { Text("Настройки") }
            }
        }
    }
}

@Composable
private fun OfflineActionsRow(onFiles: () -> Unit, onControl: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Surface(
            onClick = onControl,
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.weight(1f),
        ) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Tune, null, Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(10.dp))
                Text("Управление", style = MaterialTheme.typography.bodyMedium)
            }
        }
        Surface(
            onClick = onFiles,
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.weight(1f),
        ) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.FolderOpen, null, Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(10.dp))
                Text("Файлы", style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}


@Composable
private fun DashboardLayoutSheet(
    settings: ru.layerpilot.data.settings.AppSettings,
    onDismiss: () -> Unit,
    onSave: (List<DashboardSection>, Set<String>) -> Unit,
) {
    var order by remember(settings.dashboardOrder) { mutableStateOf(settings.dashboardSections()) }
    var hidden by remember(settings.dashboardHidden) {
        mutableStateOf(settings.dashboardHiddenSections())
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Рабочий стол") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "Двигайте карточки стрелками и скрывайте то, что не нужно. Порядок сохранится.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                order.forEachIndexed { index, section ->
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(section.title, modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium)
                        IconButton(
                            onClick = {
                                if (index > 0) {
                                    order = order.toMutableList().also {
                                        val item = it.removeAt(index)
                                        it.add(index - 1, item)
                                    }
                                }
                            },
                            enabled = index > 0,
                        ) { Icon(Icons.Rounded.KeyboardArrowUp, "Выше", Modifier.size(19.dp)) }
                        IconButton(
                            onClick = {
                                if (index < order.lastIndex) {
                                    order = order.toMutableList().also {
                                        val item = it.removeAt(index)
                                        it.add(index + 1, item)
                                    }
                                }
                            },
                            enabled = index < order.lastIndex,
                        ) { Icon(Icons.Rounded.KeyboardArrowDown, "Ниже", Modifier.size(19.dp)) }
                        IconButton(onClick = {
                            hidden = if (section.id in hidden) hidden - section.id
                            else hidden + section.id
                        }) {
                            Icon(
                                if (section.id in hidden) Icons.Rounded.VisibilityOff
                                else Icons.Rounded.Visibility,
                                if (section.id in hidden) "Показать" else "Скрыть",
                                Modifier.size(19.dp),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(order, hidden) }) { Text("Сохранить") }
        },
        dismissButton = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = {
                    order = DashboardSection.defaultOrder
                    hidden = emptySet()
                }) { Text("Сбросить") }
                TextButton(onClick = onDismiss) { Text("Отмена") }
            }
        },
    )
}
