package hires.vppdangngoan.vthiresaudio
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.offset


import android.os.Bundle

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.BackHandler
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Switch
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.asImageBitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.tooling.preview.Preview
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navDeepLink
import androidx.navigation.navArgument
import androidx.navigation.NavType
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import hires.vppdangngoan.vthiresaudio.playback.mediaservice.PlaybackController
import hires.vppdangngoan.vthiresaudio.playback.mediaservice.PlaybackPresentation
import hires.vppdangngoan.vthiresaudio.playback.mediaservice.UsbAudioPolicy
import hires.vppdangngoan.vthiresaudio.core.database.TrackEntity
import hires.vppdangngoan.vthiresaudio.feature.library.playbackUri
import hires.vppdangngoan.vthiresaudio.feature.library.buildPlaybackQueue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.NavHostController
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import android.content.res.Configuration
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.workDataOf
import hires.vppdangngoan.vthiresaudio.core.database.MusicDatabaseProvider
import hires.vppdangngoan.vthiresaudio.core.database.MusicSourceEntity
import hires.vppdangngoan.vthiresaudio.source.local.LocalScanScheduler
import hires.vppdangngoan.vthiresaudio.source.local.LocalScanWorker
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.content.Intent
import android.net.Uri
import android.Manifest
import android.os.Build
import android.content.pm.PackageManager
import android.provider.DocumentsContract
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import hires.vppdangngoan.vthiresaudio.ui.theme.VTHiresAudioPlayerTheme
import hires.vppdangngoan.vthiresaudio.ui.theme.neumorphism
import hires.vppdangngoan.vthiresaudio.feature.home.HomeScreen
import hires.vppdangngoan.vthiresaudio.feature.library.LibraryScreen
import hires.vppdangngoan.vthiresaudio.feature.library.HistoryScreen
import hires.vppdangngoan.vthiresaudio.feature.library.FavoritesScreen
import hires.vppdangngoan.vthiresaudio.feature.library.StatisticsScreen
import hires.vppdangngoan.vthiresaudio.feature.player.NowPlayingScreen
import hires.vppdangngoan.vthiresaudio.feature.player.BottomPlaybackProgress
import hires.vppdangngoan.vthiresaudio.feature.player.MiniPlayer
import hires.vppdangngoan.vthiresaudio.feature.player.QueueScreen
import hires.vppdangngoan.vthiresaudio.feature.player.LyricsScreen
import hires.vppdangngoan.vthiresaudio.feature.settings.AudioOutputScreen
import hires.vppdangngoan.vthiresaudio.feature.settings.NavidromeSettingsScreen
import hires.vppdangngoan.vthiresaudio.feature.settings.NavidromeSyncWorker
import hires.vppdangngoan.vthiresaudio.feature.settings.OfflineCacheScreen
import hires.vppdangngoan.vthiresaudio.feature.settings.RemoteSourcesScreen
import hires.vppdangngoan.vthiresaudio.feature.settings.RemoteSourceScanWorker
import hires.vppdangngoan.vthiresaudio.feature.settings.SmartCacheWorker
import hires.vppdangngoan.vthiresaudio.feature.settings.TaskControl

import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var playbackController: PlaybackController

    private var pendingNavigation by mutableStateOf<Intent?>(null)

    private companion object {
        const val KEY_NOTIFICATION_ASKED = "notification_permission_asked"
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleVoiceSearch(intent)
        pendingNavigation = intent
    }

    private fun handleVoiceSearch(intent: Intent?) {
        if (intent?.action == android.provider.MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH) {
            playbackController.playFromSearch(intent.getStringExtra(android.app.SearchManager.QUERY).orEmpty(), intent.extras)
            intent.action = Intent.ACTION_MAIN
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            handleVoiceSearch(intent)
            // NavController handles a cold deep link by itself.
            pendingNavigation = intent.takeIf { it.getBooleanExtra(PlaybackPresentation.EXTRA_OPEN_NOW_PLAYING, false) }
        }
        enableEdgeToEdge()
        setContent {
            val prefs = getSharedPreferences("app_preferences", MODE_PRIVATE)
            var darkTheme by remember { mutableStateOf(prefs.getBoolean("dark_theme", true)) }
            var vietnamese by remember { mutableStateOf(prefs.getBoolean("vietnamese", true)) }
            var visualMode by remember { mutableStateOf(prefs.getBoolean("visual_mode", false)) }
            var dynamicColor by remember { mutableStateOf(prefs.getBoolean("dynamic_color", false)) }
            VTHiresAudioPlayerTheme(darkTheme = darkTheme, visualMode = visualMode, dynamicColor = dynamicColor) {
                val context = LocalContext.current
                val controller = playbackController
                val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
                androidx.compose.runtime.LaunchedEffect(controller) {
                    // Ask once per install: the effect re-runs on every activity re-creation (rotation,
                    // theme change), and a user who said no should not be asked again each time.
                    if (Build.VERSION.SDK_INT >= 33 && !prefs.getBoolean(KEY_NOTIFICATION_ASKED, false) &&
                        androidx.core.content.ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.POST_NOTIFICATIONS,
                        ) != PackageManager.PERMISSION_GRANTED
                    ) {
                        prefs.edit().putBoolean(KEY_NOTIFICATION_ASKED, true).apply()
                        // Do not block startup forever when the media service has no queue
                        // or cannot connect. Notification permission is independent of playback.
                        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
                val artworkData by remember(controller) {
                    controller.snapshot.map { it.artworkData }.distinctUntilChanged { old, new -> old === new }
                }.collectAsStateWithLifecycle(initialValue = null)

                val dominantColor by produceState(Color(0xFF6C52DA), artworkData, visualMode) {
                    value = withContext(Dispatchers.Default) {
                        artworkData?.takeIf { visualMode }?.let { bytes ->
                            val options = android.graphics.BitmapFactory.Options().apply {
                                inJustDecodeBounds = true
                                android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, this)
                                val sample = maxOf(1, maxOf(outWidth, outHeight) / 256)
                                inJustDecodeBounds = false
                                inSampleSize = sample.coerceAtMost(16)
                            }
                            android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.let { bitmap ->
                                try {
                                    val palette = androidx.palette.graphics.Palette.from(bitmap).generate()
                                    val colorInt = palette.getDominantColor(0xFF6C52DA.toInt())
                                    Color(colorInt)
                                } catch(e: Exception) {
                                    Color(0xFF6C52DA)
                                } finally { bitmap.recycle() }
                            }
                        } ?: Color(0xFF6C52DA)
                    }
                }

                // Ambient glow: a soft wash of the artwork colour (visual mode) or the
                // brand accent behind every screen, fading out by mid-height.
                val glowColor = if (visualMode) dominantColor.copy(alpha = if (darkTheme) .42f else .30f) else MaterialTheme.colorScheme.primary.copy(alpha = if (darkTheme) .16f else .10f)
                androidx.compose.foundation.layout.Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                        .background(Brush.verticalGradient(0f to glowColor, .55f to Color.Transparent))
                ) {
                    val navController = rememberNavController()
                    val route by navController.currentBackStackEntryAsState()
                    // The graph only exists once the Scaffold content has been composed.
                    androidx.compose.runtime.LaunchedEffect(pendingNavigation, route != null) {
                        val target = pendingNavigation ?: return@LaunchedEffect
                        if (route == null) return@LaunchedEffect
                        pendingNavigation = null
                        if (target.getBooleanExtra(PlaybackPresentation.EXTRA_OPEN_NOW_PLAYING, false)) {
                            navController.navigate("now-playing") { launchSingleTop = true }
                        } else if (target.data != null) {
                            // With NEW_TASK, handleDeepLink would restart the whole task.
                            navController.handleDeepLink(Intent(target).apply { flags = flags and Intent.FLAG_ACTIVITY_NEW_TASK.inv() })
                        }
                    }
                    val destinations = if (vietnamese) listOf(NavDestination("home", "Trang chủ", Icons.Outlined.Home), NavDestination("library", "Thư viện", Icons.Outlined.LibraryMusic), NavDestination("now-playing", "Đang phát", Icons.Outlined.GraphicEq), NavDestination("statistics", "Thống kê", Icons.Outlined.BarChart), NavDestination("settings", "Cài đặt", Icons.Outlined.Settings)) else listOf(NavDestination("home", "Home", Icons.Outlined.Home), NavDestination("library", "Library", Icons.Outlined.LibraryMusic), NavDestination("now-playing", "Now Playing", Icons.Outlined.GraphicEq), NavDestination("statistics", "Statistics", Icons.Outlined.BarChart), NavDestination("settings", "Settings", Icons.Outlined.Settings))
                    val currentRoute = route?.destination?.route
                    val isMainRoute = currentRoute in setOf("home", "library", "now-playing", "statistics", "settings")
                    BackHandler(enabled = !isMainRoute && currentRoute != null) { navController.popBackStack() }
                    val selectedMainRoute = when (currentRoute) {
                        "history", "favorites" -> "library"
                        "queue", "lyrics" -> "now-playing"
                        in SettingsRoutes.all -> SettingsRoutes.ROOT
                        else -> currentRoute
                    }
                    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
                    Scaffold(containerColor = Color.Transparent, bottomBar = {
                    val navigationBar: @Composable () -> Unit = {
                        val navItemColors = androidx.compose.material3.NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.primary,
                            selectedTextColor = MaterialTheme.colorScheme.primary,
                            indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = .16f),
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        // Frosted bar: translucent container with a hairline top edge instead of a heavy tonal slab.
                        NavigationBar(
                            modifier = (if (isLandscape) Modifier.height(50.dp) else Modifier)
                                .drawBehind { drawLine(if (darkTheme) Color.White.copy(alpha = .08f) else Color.Black.copy(alpha = .06f),Offset.Zero, Offset(size.width, 0f), 1.dp.toPx()) },
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = .92f),
                            tonalElevation = 0.dp,
                        ) { destinations.forEach { destination ->
                            NavigationBarItem(selectedMainRoute == destination.path, {
                                // A bottom-navigation selection must always leave the full-screen
                                // Now Playing destination. Otherwise Navigation Compose can restore
                                // its saved state when switching back to another main destination.
                                if (currentRoute == "now-playing" && destination.path != "now-playing") {
                                    navController.popBackStack()
                                }
                                // Leaving a full-screen player/secondary page collapses it back to the main shell.
                                if (!isMainRoute) navController.popBackStack("home", inclusive = false)
                                if (destination.path == "home") {
                                    // Home must close Now Playing instead of restoring its saved full-screen state.
                                    navController.navigate("home") {
                                        launchSingleTop = true
                                        restoreState = false
                                        popUpTo("home") { inclusive = false; saveState = false }
                                    }
                                } else {
                                    navController.navigate(destination.path) {
                                        launchSingleTop = true
                                        restoreState = false
                                        popUpTo(navController.graph.startDestinationId) { saveState = false }
                                    }
                                }
                            }, icon = {
                                if (isLandscape && currentRoute == "now-playing") {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                                    ) {
                                        Icon(destination.icon, destination.label)
                                        Text(destination.label, maxLines = 1)
                                    }
                                } else {
                                    Icon(destination.icon, destination.label)
                                }
                            }, label = if (isLandscape) null else ({ Text(destination.label, maxLines = 1, style = MaterialTheme.typography.labelSmall) }), colors = navItemColors)
                        } }
                    }
                    Column {
                    if (isLandscape) {
                        BottomPlaybackProgress(controller, visualMode, vietnamese)
                        Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            if (route?.destination?.route != "now-playing") {
                                MiniPlayer(Modifier.weight(0.52f), onClick = { navController.navigate("now-playing") { launchSingleTop = true } }, onOpenQueue = { navController.navigate("queue") { launchSingleTop = true } }, playbackController = controller)
                            }
                            Box(Modifier.weight(if (route?.destination?.route != "now-playing") 0.48f else 1f)) { navigationBar() }
                        }
                    } else {
                        Column {
                            if (route?.destination?.route != "now-playing") MiniPlayer(onClick = { navController.navigate("now-playing") { launchSingleTop = true } }, onOpenQueue = { navController.navigate("queue") { launchSingleTop = true } }, playbackController = controller)
                            BottomPlaybackProgress(controller, visualMode, vietnamese)
                            navigationBar()
                        }
                    }
                    }
                }) { innerPadding ->
                    NavHost(navController, "home", Modifier.padding(top = innerPadding.calculateTopPadding(), bottom = innerPadding.calculateBottomPadding()),
                        enterTransition = { if (visualMode) androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(300)) + androidx.compose.animation.slideInHorizontally(androidx.compose.animation.core.tween(300)) { it / 4 } else androidx.compose.animation.EnterTransition.None },
                        exitTransition = { if (visualMode) androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(300)) + androidx.compose.animation.slideOutHorizontally(androidx.compose.animation.core.tween(300)) { -it / 4 } else androidx.compose.animation.ExitTransition.None },
                        popEnterTransition = { if (visualMode) androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(300)) + androidx.compose.animation.slideInHorizontally(androidx.compose.animation.core.tween(300)) { -it / 4 } else androidx.compose.animation.EnterTransition.None },
                        popExitTransition = { if (visualMode) androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(300)) + androidx.compose.animation.slideOutHorizontally(androidx.compose.animation.core.tween(300)) { it / 4 } else androidx.compose.animation.ExitTransition.None }
                    ) {
                        composable("home") { HomeScreen(vietnamese = vietnamese, playbackController = controller, onNavigateToNowPlaying = { navController.navigate("now-playing") }) }
                        composable("library") { LibraryScreen(vietnamese = vietnamese, navController = navController, playbackController = controller) }
                        composable("now-playing", deepLinks = listOf(navDeepLink { uriPattern = "vthires://now-playing" })) { NowPlayingScreen(onOpenQueue = { navController.navigate("queue") }, onDismiss = { navController.popBackStack() }, onOpenCollection = { kind, value -> navController.navigate("collection/$kind/${Uri.encode(value)}") }, playbackController = controller) }
                        composable("queue", deepLinks = listOf(navDeepLink { uriPattern = "vthires://queue" })) { QueueScreen(playbackController = controller) }
                        composable("lyrics") { LyricsScreen(playbackController = controller) }
                        composable("statistics") { StatisticsScreen() }

                        composable("playlist/{type}/{id}", arguments = listOf(navArgument("type") { type = NavType.StringType }, navArgument("id") { type = NavType.StringType })) { entry ->
                            val type = entry.arguments?.getString("type").orEmpty()
                            val id = entry.arguments?.getString("id").orEmpty()
                            hires.vppdangngoan.vthiresaudio.feature.library.PlaylistDetailScreenRoute(type, id, controller, vietnamese, onDeleted = { navController.popBackStack() })
                        }
                        composable("history") { HistoryScreen() }
                        composable("favorites") { FavoritesScreen() }
                        // ---- Settings tree: root → grouped categories → leaf pages (each with a "‹ parent" bar) ----
                        val settingsLabel = { if (vietnamese) "Cài đặt" else "Settings" }
                        val serversLabel = { if (vietnamese) "Máy chủ mạng" else "Network servers" }
                        // Pop back to the parent; if the page was opened directly (deep link), fall back to the settings root.
                        val settingsBack: () -> Unit = { if (!navController.popBackStack()) navController.navigate(SettingsRoutes.ROOT) }
                        val setDark: (Boolean) -> Unit = { darkTheme = it; prefs.edit().putBoolean("dark_theme", it).apply() }
                        val setVietnamese: (Boolean) -> Unit = { vietnamese = it; prefs.edit().putBoolean("vietnamese", it).apply() }
                        val setVisual: (Boolean) -> Unit = { visualMode = it; prefs.edit().putBoolean("visual_mode", it).apply() }
                        val setDynamic: (Boolean) -> Unit = { dynamicColor = it; prefs.edit().putBoolean("dynamic_color", it).apply() }
                        composable(SettingsRoutes.ROOT) { SettingsOverviewScreen(vietnamese, darkTheme, navController) }
                        composable(SettingsRoutes.APPEARANCE, deepLinks = listOf(navDeepLink { uriPattern = "vthires://settings/appearance" })) { SettingsSubpage(settingsLabel(), settingsBack) { AppearanceSettingsScreen(vietnamese, darkTheme, visualMode, setDark, setVietnamese, setVisual, dynamicColor, setDynamic) } }
                        composable(SettingsRoutes.PLAYBACK) { SettingsSubpage(settingsLabel(), settingsBack) { PlaybackSettingsScreen(vietnamese) } }
                        composable(SettingsRoutes.AUDIO_OUTPUT) { SettingsSubpage(settingsLabel(), settingsBack) { AudioOutputScreen() } }
                        composable(SettingsRoutes.LIBRARY) { SettingsSubpage(settingsLabel(), settingsBack) { SettingsHubScreen(vietnamese, SettingsHubSection.LIBRARY, onOpenDuplicates = { navController.navigate(SettingsRoutes.DUPLICATES) { launchSingleTop = true } }) } }
                        composable(SettingsRoutes.DUPLICATES) { SettingsSubpage(settingsLabel(), settingsBack) { hires.vppdangngoan.vthiresaudio.feature.library.DuplicateReviewScreen(vietnamese) } }
                        composable(SettingsRoutes.SOURCES) { SettingsSubpage(settingsLabel(), settingsBack) { MusicSourcesOverviewScreen(vietnamese, navController) } }
                        composable(SettingsRoutes.NAVIDROME) { SettingsSubpage(serversLabel(), settingsBack) { NavidromeSettingsScreen() } }
                        composable(SettingsRoutes.SMB) { SettingsSubpage(serversLabel(), settingsBack) { RemoteSourcesScreen(protocol = "smb") } }
                        composable(SettingsRoutes.WEBDAV) { SettingsSubpage(serversLabel(), settingsBack) { RemoteSourcesScreen(protocol = "webdav") } }
                        composable(SettingsRoutes.LYRICS) { SettingsSubpage(settingsLabel(), settingsBack) { SettingsHubScreen(vietnamese, SettingsHubSection.LYRICS) } }
                        composable(SettingsRoutes.TASKS) { SettingsSubpage(settingsLabel(), settingsBack) { SettingsHubScreen(vietnamese, SettingsHubSection.TASKS) } }
                        composable(SettingsRoutes.OFFLINE) { SettingsSubpage(settingsLabel(), settingsBack) { OfflineCacheScreen() } }
                        composable(SettingsRoutes.DIAGNOSTICS) { SettingsSubpage(settingsLabel(), settingsBack) { DiagnosticScreen(controller, vietnamese) } }
                        // Legacy routes: the old catch-all page now lands on Background tasks; the combined remote list on Network servers.
                        composable(SettingsRoutes.LEGACY_ADVANCED) { SettingsSubpage(settingsLabel(), settingsBack) { SettingsHubScreen(vietnamese, SettingsHubSection.TASKS) } }
                        composable(SettingsRoutes.LEGACY_REMOTE) { SettingsSubpage(settingsLabel(), settingsBack) { MusicSourcesOverviewScreen(vietnamese, navController) } }
                        composable("collection/{kind}/{value}", deepLinks = listOf(navDeepLink { uriPattern = "vthires://collection/{kind}/{value}" }), arguments = listOf(navArgument("kind") { type = NavType.StringType }, navArgument("value") { type = NavType.StringType })) { entry ->
                            CollectionDetailScreen(entry.arguments?.getString("kind").orEmpty(), entry.arguments?.getString("value").orEmpty(), controller, vietnamese)
                        }
                    }
                }
                }
            }
        }
    }
}

