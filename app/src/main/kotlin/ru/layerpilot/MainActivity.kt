package ru.layerpilot

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import ru.layerpilot.ui.locale.Text
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.zIndex
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import ru.layerpilot.data.identity.AppIdentity
import ru.layerpilot.ui.AppViewModel
import ru.layerpilot.ui.screens.AmsScreen
import ru.layerpilot.ui.screens.CameraScreen
import ru.layerpilot.ui.screens.ConnectScreen
import ru.layerpilot.ui.screens.ControlScreen
import ru.layerpilot.ui.screens.DashboardScreen
import ru.layerpilot.ui.screens.FilesScreen
import ru.layerpilot.ui.screens.PrinterInfoScreen
import ru.layerpilot.ui.screens.PrintersScreen
import ru.layerpilot.ui.screens.FarmScreen
import ru.layerpilot.ui.screens.MaintenanceScreen
import ru.layerpilot.ui.screens.HistoryScreen
import ru.layerpilot.ui.screens.CalibrationScreen
import ru.layerpilot.ui.screens.VideoPlayerScreen
import ru.layerpilot.data.files.RemoteFile
import ru.layerpilot.data.model.PrintPhase
import ru.layerpilot.ui.screens.SettingsScreen
import ru.layerpilot.ui.components.LocalWaveStyle
import ru.layerpilot.ui.components.Printer3dIcon
import ru.layerpilot.ui.components.WaveStyle
import ru.layerpilot.ui.locale.Lang
import ru.layerpilot.ui.locale.LocalLang
import ru.layerpilot.ui.theme.BambukHomeTheme
import ru.layerpilot.clawd.ClawdOverlay

class MainActivity : FragmentActivity() {

    private var pendingShortcut by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        pendingShortcut = intent?.getStringExtra("shortcut")
        setContent {
            val vm: AppViewModel = viewModel()
            val settings by vm.settings.collectAsStateWithLifecycle()
            val notificationPermission = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission(),
            ) { }
            LaunchedEffect(Unit) {
                if (android.os.Build.VERSION.SDK_INT >= 33) {
                    val prefs = getSharedPreferences("ui", MODE_PRIVATE)
                    val granted = androidx.core.content.ContextCompat.checkSelfPermission(
                        this@MainActivity, android.Manifest.permission.POST_NOTIFICATIONS,
                    ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                    if (!granted && !prefs.getBoolean("notif_asked", false)) {
                        prefs.edit().putBoolean("notif_asked", true).apply()
                        notificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
            }
            val loaded by vm.settingsLoaded.collectAsStateWithLifecycle()
            val systemLanguage = java.util.Locale.getDefault().language
            val appLanguage = settings.language.ifBlank {
                if (systemLanguage in Lang.supported) systemLanguage else "ru"
            }
            LaunchedEffect(appLanguage) { Lang.setCode(appLanguage) }
            LaunchedEffect(settings.keepScreenOn) {
                window.decorView.keepScreenOn = settings.keepScreenOn
            }

            val view = LocalView.current
            val systemDark = isSystemInDarkTheme()
            val darkTheme = when (settings.themeMode) {
                ru.layerpilot.data.model.ThemeMode.DARK -> true
                ru.layerpilot.data.model.ThemeMode.LIGHT -> false
                else -> systemDark
            }
            SideEffect {
                val activityWindow = (view.context as? android.app.Activity)?.window ?: return@SideEffect
                WindowCompat.getInsetsController(activityWindow, view).apply {
                    isAppearanceLightStatusBars = !darkTheme
                    isAppearanceLightNavigationBars = !darkTheme
                }
            }

            BambukHomeTheme(settings = settings) {
                CompositionLocalProvider(
                    LocalLang provides appLanguage,
                    LocalWaveStyle provides WaveStyle(
                        thickness = settings.waveThickness,
                        amplitude = settings.waveAmplitude,
                        animated = settings.waveAnimation,
                    ),
                ) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    BiometricGate(enabled = settings.biometricLock) {
                    when {
                        !loaded -> Splash()
                        !settings.isConfigured -> ConnectScreen(vm = vm, onConnected = { })
                        else -> MainScaffold(
                            vm = vm,
                            pendingShortcut = pendingShortcut,
                            onShortcutConsumed = { pendingShortcut = null },
                        )
                    }
                    }
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        // При возврате из фона гарантируем foreground-сервис, даже если
        // система успела его остановить.
        runCatching { (application as LayerPilotApp).printerMonitor.ensureForeground() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // Внешнее приложение может открыть MainActivity, но не должно
        // получать возможность останавливать печать. Управление — только
        // после явного нажатия внутри приложения.
        pendingShortcut = intent.getStringExtra("shortcut")
    }


}

@Composable
private fun BiometricGate(enabled: Boolean, content: @Composable () -> Unit) {
    if (!enabled) { content(); return }
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    var unlocked by remember(enabled) { mutableStateOf(false) }
    var error by remember(enabled) { mutableStateOf<String?>(null) }
    fun prompt() {
        if (activity == null) {
            error = "Не удалось открыть проверку личности"
            return
        }
        val manager = BiometricManager.from(context)
        val biometric = BiometricManager.Authenticators.BIOMETRIC_WEAK
        val deviceCredential = BiometricManager.Authenticators.DEVICE_CREDENTIAL
        var authenticators = biometric or deviceCredential
        var can = runCatching { manager.canAuthenticate(authenticators) }
            .getOrDefault(BiometricManager.BIOMETRIC_ERROR_UNSUPPORTED)
        if (can != BiometricManager.BIOMETRIC_SUCCESS) {
            // На старых прошивках комбинация с PIN может быть недоступна,
            // но биометрия работает отдельно.
            authenticators = biometric
            can = runCatching { manager.canAuthenticate(authenticators) }
                .getOrDefault(BiometricManager.BIOMETRIC_ERROR_UNSUPPORTED)
        }
        if (can != BiometricManager.BIOMETRIC_SUCCESS) {
            // Fail closed: если биометрия/PIN недоступны, контент не открываем.
            error = "Биометрия или PIN недоступны. Настройте блокировку экрана."
            return
        }
        error = null
        runCatching {
            BiometricPrompt(
                activity,
                ContextCompat.getMainExecutor(context),
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(
                        result: BiometricPrompt.AuthenticationResult,
                    ) {
                        unlocked = true
                        error = null
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        error = errString.toString()
                    }

                    override fun onAuthenticationFailed() {
                        error = "Не удалось распознать. Попробуйте ещё раз."
                    }
                },
            ).authenticate(
                BiometricPrompt.PromptInfo.Builder()
                    .setTitle("BambukHome")
                    .setSubtitle("Подтвердите личность")
                    .setAllowedAuthenticators(authenticators)
                    .build(),
            )
        }.onFailure {
            error = it.message ?: "Не удалось открыть проверку личности"
        }
    }
    LaunchedEffect(enabled) { if (enabled) prompt() }
    if (unlocked) content() else {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("BambukHome", style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.primary)
                error?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                androidx.compose.material3.TextButton(onClick = { prompt() }) {
                    Text("Открыть по биометрии")
                }
                androidx.compose.material3.TextButton(onClick = {
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_SECURITY_SETTINGS)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }
                }) {
                    Text("Настройки безопасности")
                }
            }
        }
    }
}

@Composable
private fun Splash() {
    Box(Modifier.fillMaxSize(), contentAlignment = androidx.compose.ui.Alignment.Center) {
        Text("BambukHome", style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.primary)
    }
}

private data class Tab(
    val route: String,
    val label: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val inactiveIcon: androidx.compose.ui.graphics.vector.ImageVector = icon,
)

private fun androidx.navigation.NavHostController.openTab(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

private fun androidx.navigation.NavHostController.backToDashboard() {
    if (!popBackStack("dashboard", inclusive = false)) {
        navigate("dashboard") { launchSingleTop = true }
    }
}

private fun tabsFor(): List<Tab> = listOf(
    Tab("dashboard", "Печать", Printer3dIcon, Printer3dIcon),
    Tab("ams", "Пластик", Icons.Rounded.Science, Icons.Outlined.Science),
    Tab("files", "Файлы", Icons.Rounded.Folder, Icons.Outlined.Folder),
)

@Composable
private fun TabIcon(tab: Tab, selected: Boolean) {
    Icon(
        if (selected) tab.icon else tab.inactiveIcon,
        tab.label,
        Modifier.size(24.dp),
    )
}

/**
 * Компактная плавающая капсула внизу: 3 вкладки с иконкой и подписью,
 * выбранная вкладка подсвечена «пилюлей», которая плавно скользит.
 * Ripple при нажатии берётся из темы Material 3.
 */
@Composable
private fun AppBottomBar(
    tabs: List<Tab>,
    route: String,
    onSelect: (String) -> Unit,
) {
    val selectedIndex = tabs.indexOfFirst { it.route == route }.coerceAtLeast(0)
    Surface(
        shape = RoundedCornerShape(32.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        shadowElevation = 10.dp,
        tonalElevation = 0.dp,
        modifier = Modifier
            .navigationBarsPadding()
            .padding(start = 24.dp, end = 24.dp, bottom = 12.dp)
            .fillMaxWidth(),
    ) {
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .height(64.dp),
        ) {
            val itemWidth = maxWidth / tabs.size
            val targetOffset = itemWidth * selectedIndex
            val offset by animateDpAsState(
                targetValue = targetOffset,
                animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
                label = "tab-pill",
            )
            Box(
                Modifier
                    .offset { IntOffset(offset.toPx().roundToInt(), 0) }
                    .width(itemWidth)
                    .fillMaxHeight()
                    .padding(horizontal = 6.dp, vertical = 8.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(MaterialTheme.colorScheme.secondaryContainer),
            )
            Row(Modifier.fillMaxSize().zIndex(1f)) {
                tabs.forEachIndexed { index, tab ->
                    val selected = index == selectedIndex
                    Column(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .padding(horizontal = 4.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .clickable(onClickLabel = tab.label) { onSelect(tab.route) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            if (selected) tab.icon else tab.inactiveIcon,
                            contentDescription = null,
                            modifier = Modifier.size(24.dp),
                            tint = if (selected) MaterialTheme.colorScheme.onSecondaryContainer
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            tab.label,
                            fontSize = 11.sp,
                            lineHeight = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MainScaffold(
    vm: AppViewModel,
    pendingShortcut: String?,
    onShortcutConsumed: () -> Unit,
) {
    val nav = rememberNavController()
    val settings by vm.settings.collectAsStateWithLifecycle()
    // Слушаем только фазу печати, а не весь snapshot: иначе каждый пакет
    // MQTT пересобирал бы весь Scaffold вместе с NavHost.
    val phase by remember(vm) {
        vm.snapshot.map { it.phase }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = PrintPhase.OFFLINE)
    val context = LocalContext.current
    val view = LocalView.current
    val wide = LocalConfiguration.current.screenWidthDp >= 720
    val official = remember { AppIdentity.isOfficial(context) }
    var showUnofficial by remember { mutableStateOf(!official) }
    val tabs = remember { tabsFor() }
    val tabRoutes = remember(tabs) { tabs.map { it.route }.toSet() }
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route ?: "dashboard"
    val showBar = tabs.any { it.route == route }
    var tabForward by remember { mutableStateOf(true) }
    fun selectTab(target: String) {
        val from = tabs.indexOfFirst { it.route == route }
        val to = tabs.indexOfFirst { it.route == target }
        if (from >= 0 && to >= 0) tabForward = to > from
        nav.openTab(target)
    }
    fun isTabTransition(from: String?, to: String?): Boolean =
        from != null && to != null && from in tabRoutes && to in tabRoutes
    var announcedPhase by remember { mutableStateOf(phase) }
    LaunchedEffect(phase) {
        if (phase != announcedPhase) {
            val text = when (phase) {
                PrintPhase.PRINTING -> "Печать началась"
                PrintPhase.PAUSED -> "Печать приостановлена"
                PrintPhase.FINISHED -> "Печать завершена"
                PrintPhase.FAILED -> "Ошибка печати"
                else -> null
            }
            if (text != null) view.announceForAccessibility(text)
            announcedPhase = phase
        }
    }
    DisposableEffect(route, settings.hideCameraInRecents) {
        val activity = context as? android.app.Activity
        val secure = route == "camera" && settings.hideCameraInRecents
        if (secure) activity?.window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        else activity?.window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        onDispose {
            if (secure) activity?.window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        }
    }
    var video by remember { mutableStateOf<RemoteFile?>(null) }
    LaunchedEffect(pendingShortcut) {
        when (pendingShortcut) {
            "farm" -> nav.navigate("farm") { launchSingleTop = true }
            "camera" -> nav.navigate("camera") { launchSingleTop = true }
            "control" -> nav.navigate("control") { launchSingleTop = true }
        }
        if (pendingShortcut != null) onShortcutConsumed()
    }

    Box(Modifier.fillMaxSize()) {
    Scaffold(
        containerColor = Color.Transparent,
        bottomBar = {
            if (showBar && !wide) {
                AppBottomBar(
                    tabs = tabs,
                    route = route,
                    onSelect = { selectTab(it) },
                )
            }
        },
    ) { padding ->
        Row(Modifier.fillMaxSize().padding(padding)) {
            if (showBar && wide) {
                NavigationRail(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    tabs.forEach { tab ->
                        NavigationRailItem(
                            selected = route == tab.route,
                            onClick = { selectTab(tab.route) },
                            icon = {
                                TabIcon(
                                    tab = tab,
                                    selected = route == tab.route,
                                )
                            },
                            label = { Text(tab.label, fontSize = 11.sp, maxLines = 1) },
                        )
                    }
                }
            }
        NavHost(
            navController = nav,
            startDestination = "dashboard",
            modifier = Modifier.weight(1f).fillMaxSize(),
            enterTransition = {
                val tabSwitch = isTabTransition(
                    initialState.destination.route,
                    targetState.destination.route,
                )
                val direction = if (tabSwitch) {
                    if (tabForward) AnimatedContentTransitionScope.SlideDirection.Left
                    else AnimatedContentTransitionScope.SlideDirection.Right
                } else {
                    AnimatedContentTransitionScope.SlideDirection.Left
                }
                slideIntoContainer(direction, tween(280)) + fadeIn(tween(280))
            },
            exitTransition = {
                val tabSwitch = isTabTransition(
                    initialState.destination.route,
                    targetState.destination.route,
                )
                val direction = if (tabSwitch) {
                    if (tabForward) AnimatedContentTransitionScope.SlideDirection.Left
                    else AnimatedContentTransitionScope.SlideDirection.Right
                } else {
                    AnimatedContentTransitionScope.SlideDirection.Left
                }
                slideOutOfContainer(direction, tween(280)) + fadeOut(tween(280))
            },
            popEnterTransition = {
                val tabSwitch = isTabTransition(
                    initialState.destination.route,
                    targetState.destination.route,
                )
                val direction = if (tabSwitch) {
                    if (tabForward) AnimatedContentTransitionScope.SlideDirection.Left
                    else AnimatedContentTransitionScope.SlideDirection.Right
                } else {
                    AnimatedContentTransitionScope.SlideDirection.Right
                }
                slideIntoContainer(direction, tween(280)) + fadeIn(tween(280))
            },
            popExitTransition = {
                val tabSwitch = isTabTransition(
                    initialState.destination.route,
                    targetState.destination.route,
                )
                val direction = if (tabSwitch) {
                    if (tabForward) AnimatedContentTransitionScope.SlideDirection.Left
                    else AnimatedContentTransitionScope.SlideDirection.Right
                } else {
                    AnimatedContentTransitionScope.SlideDirection.Right
                }
                slideOutOfContainer(direction, tween(280)) + fadeOut(tween(280))
            },
        ) {
            composable("dashboard") {
                DashboardScreen(
                    vm = vm,
                    onSettings = { nav.navigate("settings") },
                    onControl = { nav.navigate("control") },
                    onAms = { selectTab("ams") },
                    onCamera = { nav.navigate("camera") },
                    onFiles = { selectTab("files") },
                    onPrinters = { nav.navigate("printers") },
                    onFarm = { nav.navigate("farm") },
                )
            }
            composable("ams") { AmsScreen(vm, onBack = { nav.backToDashboard() }) }
            composable("files") {
                FilesScreen(
                    vm,
                    onBack = { nav.backToDashboard() },
                    onPlayVideo = { video = it },
                )
            }
            composable("control") { ControlScreen(vm, onBack = { nav.popBackStack() }) }
            composable("camera") { CameraScreen(vm, onBack = { nav.popBackStack() }) }
            composable("printer_info") { PrinterInfoScreen(vm, onBack = { nav.popBackStack() }) }
            composable("printers") {
                PrintersScreen(
                    vm,
                    onBack = { nav.popBackStack() },
                    onFarm = { nav.navigate("farm") },
                )
            }
            composable("history") {
                HistoryScreen(vm = vm, onBack = { nav.popBackStack() })
            }
            composable("maintenance") {
                MaintenanceScreen(
                    vm = vm,
                    onBack = { nav.popBackStack() },
                    onCalibration = { nav.navigate("calibration") },
                )
            }
            composable("calibration") { CalibrationScreen(onBack = { nav.popBackStack() }) }
            composable("farm") {
                FarmScreen(
                    vm = vm,
                    onBack = { nav.popBackStack() },
                    onOpenPrinter = { id ->
                        vm.switchPrinter(id)
                        nav.navigate("dashboard") { launchSingleTop = true }
                    },
                    onPrinters = { nav.navigate("printers") { launchSingleTop = true } },
                )
            }
            composable("settings") {
                SettingsScreen(
                    vm = vm,
                    onBack = { nav.popBackStack() },
                    onEditConnection = { nav.navigate("connect") },
                    onPrinterInfo = { nav.navigate("printer_info") },
                    onPrinters = { nav.navigate("printers") },
                    onMaintenance = { nav.navigate("maintenance") },
                    onHistory = { nav.navigate("history") },
                    onFarm = { nav.navigate("farm") },
                )
            }
            composable("connect") {
                Box(Modifier.fillMaxSize()) {
                    ConnectScreen(vm = vm, onConnected = { nav.popBackStack() }, onBack = { nav.popBackStack() })
                }
            }
        }
        }
    }
        if (settings.clawdEnabled && showBar) {
            ClawdOverlay(vm = vm, settings = settings)
        }
        video?.let { target ->
            VideoPlayerScreen(vm = vm, remote = target, onClose = { video = null })
        }
    }

    if (showUnofficial) {
        AlertDialog(
            onDismissRequest = { showUnofficial = false },
            title = { Text("Неофициальная сборка") },
            text = {
                Text(
                    "Подпись приложения не совпадает с оригинальной. " +
                        "Оригинал и поддержка: ${AppIdentity.TELEGRAM_CHANNEL}. " +
                        "Если вы купили это приложение — вас обманули.",
                )
            },
            confirmButton = {
                TextButton(onClick = { showUnofficial = false }) { Text("Понятно") }
            },
        )
    }
}
