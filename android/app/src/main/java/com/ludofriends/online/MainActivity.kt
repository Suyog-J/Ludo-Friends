package com.ludofriends.online

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.ludofriends.online.ui.screens.CreateRoomScreen
import com.ludofriends.online.ui.screens.HomeScreen
import com.ludofriends.online.ui.screens.HowToPlayScreen
import com.ludofriends.online.ui.screens.JoinRoomScreen
import com.ludofriends.online.ui.screens.LobbyScreen
import com.ludofriends.online.ui.screens.LudoGameScreen
import com.ludofriends.online.ui.screens.ProfileSetupScreen
import com.ludofriends.online.ui.screens.SettingsScreen
import com.ludofriends.online.ui.screens.SplashRoute
import com.ludofriends.online.ui.screens.StatsScreen
import com.ludofriends.online.ui.screens.WinnerScreen
import com.ludofriends.online.ui.theme.LudoFriendsTheme
import com.ludofriends.online.vm.GameViewModel

object Routes {
    const val SPLASH = "splash"
    const val ONBOARD = "onboard"
    const val HOME = "home"
    const val PROFILE = "profile"
    const val CREATE_ROOM = "create_room"
    const val JOIN_ROOM = "join_room"
    const val LOBBY = "lobby"
    const val GAME = "game"
    const val WINNER = "winner"
    const val SETTINGS = "settings"
    const val STATS = "stats"
    const val RULES = "rules"
}

class MainActivity : ComponentActivity() {
    private val viewModel: GameViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableImmersiveFullscreen()
        handleDeepLink(intent)

        setContent {
            LudoFriendsTheme {
                val nav = rememberNavController()
                val uiState by viewModel.uiState.collectAsState()
                val recentMatches by viewModel.recentMatches.collectAsState()
                val totalMatches by viewModel.totalMatches.collectAsState()
                val totalWins by viewModel.totalWins.collectAsState()
                val totalCaptures by viewModel.totalCaptures.collectAsState()

                // Auto-navigate to game when host starts or rematch starts
                LaunchedEffect(uiState.gameState?.phase, uiState.gameFinished) {
                    val currentRoute = nav.currentDestination?.route
                    if (uiState.gameFinished != null && currentRoute == Routes.GAME) {
                        nav.navigate(Routes.WINNER) {
                            popUpTo(Routes.GAME) { inclusive = true }
                        }
                    } else if (uiState.gameState?.phase == "WAITING_FOR_ROLL" &&
                        (currentRoute == Routes.LOBBY || currentRoute == Routes.WINNER)
                    ) {
                        nav.navigate(Routes.GAME) {
                            popUpTo(Routes.HOME)
                        }
                    }
                }

                // Auto-open Join screen if opened via invite deep link
                LaunchedEffect(uiState.pendingJoinCode) {
                    val currentRoute = nav.currentDestination?.route
                    if (uiState.pendingJoinCode.isNotBlank() &&
                        currentRoute != null &&
                        currentRoute != Routes.SPLASH &&
                        currentRoute != Routes.JOIN_ROOM
                    ) {
                        nav.navigate(Routes.JOIN_ROOM)
                    }
                }

                NavHost(navController = nav, startDestination = Routes.SPLASH) {
                    composable(Routes.SPLASH) {
                        SplashRoute(onFinished = {
                            val next = if (uiState.settings.nickname.isBlank()) Routes.ONBOARD else Routes.HOME
                            nav.navigate(next) {
                                popUpTo(Routes.SPLASH) { inclusive = true }
                            }
                        })
                    }

                    composable(Routes.ONBOARD) {
                        ProfileSetupScreen(
                            uiState = uiState,
                            isOnboarding = true,
                            onSave = { name, avatar, color ->
                                viewModel.saveProfile(name, avatar, color) {
                                    nav.navigate(Routes.HOME) {
                                        popUpTo(Routes.ONBOARD) { inclusive = true }
                                    }
                                }
                            }
                        )
                    }

                    composable(Routes.HOME) {
                        HomeScreen(
                            uiState = uiState,
                            onResumeMatch = {
                                viewModel.playClick()
                                val target = when {
                                    uiState.gameFinished != null -> Routes.WINNER
                                    uiState.gameState != null -> Routes.GAME
                                    else -> Routes.LOBBY
                                }
                                nav.navigate(target) { popUpTo(Routes.HOME) }
                            },
                            onCreateRoom = { viewModel.playClick(); nav.navigate(Routes.CREATE_ROOM) },
                            onJoinRoom = { viewModel.playClick(); nav.navigate(Routes.JOIN_ROOM) },
                            onProfile = { viewModel.playClick(); nav.navigate(Routes.PROFILE) },
                            onStats = { viewModel.playClick(); nav.navigate(Routes.STATS) },
                            onHowToPlay = { viewModel.playClick(); nav.navigate(Routes.RULES) },
                            onSettings = { viewModel.playClick(); nav.navigate(Routes.SETTINGS) },
                            onRefreshServer = { viewModel.checkServerHealth() }
                        )
                    }

                    composable(Routes.PROFILE) {
                        ProfileSetupScreen(
                            uiState = uiState,
                            isOnboarding = false,
                            onSave = { name, avatar, color ->
                                viewModel.saveProfile(name, avatar, color) { nav.popBackStack() }
                            },
                            onBack = { nav.popBackStack() }
                        )
                    }

                    composable(Routes.CREATE_ROOM) {
                        CreateRoomScreen(
                            uiState = uiState,
                            onCreate = { color, maxPlayers, forfeitThreeSixes ->
                                viewModel.createPrivateRoom(color, maxPlayers, forfeitThreeSixes) {
                                    nav.navigate(Routes.LOBBY) {
                                        popUpTo(Routes.HOME)
                                    }
                                }
                            },
                            onBack = { viewModel.clearError(); nav.popBackStack() }
                        )
                    }

                    composable(Routes.JOIN_ROOM) {
                        JoinRoomScreen(
                            uiState = uiState,
                            onJoin = { code, color ->
                                viewModel.joinPrivateRoom(code, color) {
                                    nav.navigate(Routes.LOBBY) {
                                        popUpTo(Routes.HOME)
                                    }
                                }
                            },
                            onBack = { viewModel.clearError(); nav.popBackStack() }
                        )
                    }

                    composable(Routes.LOBBY) {
                        LobbyScreen(
                            uiState = uiState,
                            onSelectColor = { viewModel.selectColor(it) },
                            onToggleReady = { viewModel.toggleReady(it) },
                            onStartGame = { viewModel.startGame() },
                            onLeave = {
                                viewModel.leaveRoom()
                                nav.navigate(Routes.HOME) { popUpTo(Routes.HOME) { inclusive = true } }
                            }
                        )
                    }

                    composable(Routes.GAME) {
                        LudoGameScreen(
                            uiState = uiState,
                            onRollDice = { viewModel.rollDice() },
                            onMoveToken = { viewModel.moveToken(it) },
                            onSendChat = { viewModel.sendChat(it) },
                            onSendEmoji = { viewModel.sendEmoji(it) },
                            onToggleSound = {
                                val s = uiState.settings
                                val muteAll = s.sfxEnabled || s.bgmEnabled
                                viewModel.saveAudioSettings(
                                    sfxEnabled = !muteAll,
                                    bgmEnabled = !muteAll,
                                    sfxVolume = s.sfxVolume,
                                    bgmVolume = s.bgmVolume,
                                    vibrationEnabled = s.vibrationEnabled,
                                    chatMuted = s.chatMuted
                                )
                            },
                            onClearReaction = { viewModel.clearReaction() },
                            onOpenSettings = { nav.navigate(Routes.SETTINGS) },
                            onRestartMatch = { viewModel.restartMatch() },
                            onLeaveMatch = {
                                viewModel.leaveRoom()
                                nav.navigate(Routes.HOME) { popUpTo(Routes.HOME) { inclusive = true } }
                            }
                        )
                    }

                    composable(Routes.WINNER) {
                        WinnerScreen(
                            uiState = uiState,
                            onRematch = { viewModel.requestRematch() },
                            onRestartNow = { viewModel.restartMatch() },
                            onLeaveHome = {
                                viewModel.leaveRoom()
                                nav.navigate(Routes.HOME) { popUpTo(Routes.HOME) { inclusive = true } }
                            }
                        )
                    }

                    composable(Routes.SETTINGS) {
                        SettingsScreen(
                            uiState = uiState,
                            onSaveServerUrl = { viewModel.saveServerUrl(it) },
                            onSaveAudio = { sfx, bgm, sv, bv, vib, mute ->
                                viewModel.saveAudioSettings(sfx, bgm, sv, bv, vib, mute)
                            },
                            onBack = { nav.popBackStack() }
                        )
                    }

                    composable(Routes.STATS) {
                        StatsScreen(
                            totalMatches = totalMatches,
                            totalWins = totalWins,
                            totalCaptures = totalCaptures,
                            recentMatches = recentMatches,
                            onBack = { nav.popBackStack() }
                        )
                    }

                    composable(Routes.RULES) {
                        HowToPlayScreen(onBack = { nav.popBackStack() })
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleDeepLink(intent)
    }

    override fun onResume() {
        super.onResume()
        enableImmersiveFullscreen()
        viewModel.onAppResumed()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            enableImmersiveFullscreen()
        }
    }

    private fun enableImmersiveFullscreen() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.navigationBars())
    }

    override fun onPause() {
        viewModel.onAppPaused()
        super.onPause()
    }

    private fun handleDeepLink(intent: Intent?) {
        val uri = intent?.data ?: return
        val code = when {
            uri.scheme == "ludofriends" && uri.host == "join" -> uri.lastPathSegment
            uri.scheme == "https" && uri.path?.startsWith("/join/") == true -> uri.lastPathSegment
            else -> null
        }
        if (!code.isNullOrBlank()) {
            viewModel.setPendingJoinCode(code)
        }
    }
}
