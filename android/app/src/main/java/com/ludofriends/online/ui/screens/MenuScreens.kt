package com.ludofriends.online.ui.screens

import android.widget.Toast
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ludofriends.online.data.MatchHistoryEntity
import com.ludofriends.online.model.AVATAR_EMOJIS
import com.ludofriends.online.model.PlayerColor
import com.ludofriends.online.ui.components.ConnectionBadge
import com.ludofriends.online.ui.components.LudoBackground
import com.ludofriends.online.ui.components.PrimaryGoldButton
import com.ludofriends.online.ui.components.playerColorToCompose
import com.ludofriends.online.ui.theme.GoldAccent
import com.ludofriends.online.ui.theme.LudoBlue
import com.ludofriends.online.ui.theme.LudoGreen
import com.ludofriends.online.ui.theme.LudoRed
import com.ludofriends.online.ui.theme.LudoYellow
import com.ludofriends.online.ui.theme.NavyCard
import com.ludofriends.online.ui.theme.NavyOutline
import com.ludofriends.online.ui.theme.TextMuted
import com.ludofriends.online.ui.theme.TextSecondary
import com.ludofriends.online.vm.LudoUiState
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SplashRoute(onFinished: () -> Unit) {
    val inf = rememberInfiniteTransition(label = "splash")
    val pulse by inf.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(tween(750, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "pulse"
    )
    LaunchedEffect(Unit) {
        delay(1000)
        onFinished()
    }
    LudoBackground {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = Modifier
                        .size(104.dp)
                        .scale(pulse)
                        .clip(RoundedCornerShape(28.dp))
                        .background(
                            Brush.linearGradient(listOf(LudoRed, LudoYellow, LudoGreen, LudoBlue))
                        )
                        .padding(5.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(24.dp))
                            .background(Color(0xFF0F172A)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("🎲", fontSize = 48.sp)
                    }
                }
                Spacer(Modifier.height(20.dp))
                Text(
                    text = "LUDO FRIENDS",
                    color = Color.White,
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 2.sp
                )
                Text(
                    text = "ONLINE",
                    color = GoldAccent,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 6.sp
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "No Ads • Unlimited Free Multiplayer",
                    color = TextSecondary,
                    fontSize = 13.sp
                )
            }
        }
    }
}

@Composable
fun HomeScreen(
    uiState: LudoUiState,
    onResumeMatch: () -> Unit,
    onCreateRoom: () -> Unit,
    onJoinRoom: () -> Unit,
    onProfile: () -> Unit,
    onStats: () -> Unit,
    onHowToPlay: () -> Unit,
    onSettings: () -> Unit,
    onRefreshServer: () -> Unit
) {
    LaunchedEffect(Unit) { onRefreshServer() }
    val s = uiState.settings
    val avatarEmoji = AVATAR_EMOJIS.getOrElse(s.avatarId) { "🦁" }

    LudoBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top bar: profile pill + server status + settings
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(NavyCard)
                        .border(1.dp, NavyOutline, RoundedCornerShape(999.dp))
                        .clickable { onProfile() }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(avatarEmoji, fontSize = 20.sp)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = s.nickname.ifBlank { "Set Nickname" },
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    ConnectionBadge(
                        connected = uiState.serverOnline == true,
                        text = when (uiState.serverOnline) {
                            true -> "Server Online"
                            false -> "Server Offline"
                            null -> "Checking..."
                        }
                    )
                    IconButton(onClick = onRefreshServer) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = TextSecondary)
                    }
                }
            }

            Spacer(Modifier.height(26.dp))

            // Brand emblem
            Box(
                modifier = Modifier
                    .size(92.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(Brush.linearGradient(listOf(LudoGreen, LudoYellow, LudoRed, LudoBlue)))
                    .padding(4.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(22.dp))
                        .background(Color(0xFF0E1730)),
                    contentAlignment = Alignment.Center
                ) {
                    Text("🎲", fontSize = 44.sp)
                }
            }

            Spacer(Modifier.height(14.dp))
            Text(
                text = "Ludo Friends Online",
                color = Color.White,
                fontSize = 28.sp,
                fontWeight = FontWeight.Black
            )
            Text(
                text = "Play with friends across any Wi-Fi or mobile data",
                color = TextSecondary,
                fontSize = 13.sp,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(LudoGreen.copy(alpha = 0.16f))
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Text(
                    "FREE FOREVER • NO ADS • 2–4 PLAYERS",
                    color = LudoGreen,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }

            Spacer(Modifier.height(22.dp))

            // Resume active match / lobby shortcut if one exists
            uiState.roomState?.let { activeRoom ->
                val isPlaying = uiState.gameState != null && uiState.gameFinished == null
                Button(
                    onClick = onResumeMatch,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = LudoBlue,
                        contentColor = Color.White
                    )
                ) {
                    Text(
                        if (isPlaying) "RESUME ACTIVE MATCH (${activeRoom.roomCode})" else "RETURN TO LOBBY (${activeRoom.roomCode})",
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 15.sp
                    )
                }
                Spacer(Modifier.height(12.dp))
            }

            // Main CTAs
            PrimaryGoldButton(
                text = "CREATE PRIVATE ROOM",
                onClick = onCreateRoom
            )
            Spacer(Modifier.height(14.dp))
            Button(
                onClick = onJoinRoom,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = LudoGreen,
                    contentColor = Color(0xFF042611)
                )
            ) {
                Icon(Icons.AutoMirrored.Filled.Login, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("JOIN WITH ROOM CODE", fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
            }

            Spacer(Modifier.height(22.dp))

            // Secondary tile grid
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                QuickTile("Profile", Icons.Default.Person, LudoBlue, Modifier.weight(1f), onProfile)
                QuickTile("Stats", Icons.Default.BarChart, LudoYellow, Modifier.weight(1f), onStats)
            }
            Spacer(Modifier.height(12.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                QuickTile("Rules", Icons.AutoMirrored.Filled.HelpOutline, LudoRed, Modifier.weight(1f), onHowToPlay)
                QuickTile("Settings", Icons.Default.Settings, GoldAccent, Modifier.weight(1f), onSettings)
            }

            Spacer(Modifier.weight(1f))
            Text(
                text = "Server: ${s.serverUrl}",
                color = TextMuted,
                fontSize = 11.sp,
                modifier = Modifier.clickable { onSettings() }
            )
        }
    }
}

@Composable
private fun QuickTile(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Card(
        modifier = modifier
            .height(74.dp)
            .clickable { onClick() },
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = NavyCard)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(tint.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = title, tint = tint)
            }
            Spacer(Modifier.width(12.dp))
            Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        }
    }
}

@Composable
fun ProfileSetupScreen(
    uiState: LudoUiState,
    isOnboarding: Boolean,
    onSave: (String, Int, String) -> Unit,
    onBack: (() -> Unit)? = null
) {
    var nickname by remember(uiState.settings.nickname) {
        mutableStateOf(uiState.settings.nickname)
    }
    var avatarId by remember(uiState.settings.avatarId) {
        mutableIntStateOf(uiState.settings.avatarId)
    }
    var preferredColor by remember(uiState.settings.preferredColor) {
        mutableStateOf(uiState.settings.preferredColor)
    }

    LudoBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(20.dp)
        ) {
            TopBar(title = if (isOnboarding) "Welcome Player!" else "Player Profile", onBack = onBack)
            Spacer(Modifier.height(10.dp))
            Text(
                text = "Pick a nickname, avatar, and favorite color. No account or password needed!",
                color = TextSecondary,
                fontSize = 13.sp
            )
            Spacer(Modifier.height(18.dp))

            OutlinedTextField(
                value = nickname,
                onValueChange = { nickname = it.take(20) },
                label = { Text("Nickname") },
                placeholder = { Text("e.g., Aarav") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = GoldAccent,
                    unfocusedBorderColor = NavyOutline,
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedLabelColor = GoldAccent
                )
            )

            Spacer(Modifier.height(20.dp))
            Text("Choose Avatar", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Spacer(Modifier.height(10.dp))
            LazyVerticalGrid(
                columns = GridCells.Fixed(4),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.height(210.dp)
            ) {
                itemsIndexed(AVATAR_EMOJIS) { idx, emoji ->
                    val selected = avatarId == idx
                    Box(
                        modifier = Modifier
                            .height(60.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (selected) GoldAccent.copy(alpha = 0.25f) else NavyCard)
                            .border(
                                width = if (selected) 2.dp else 1.dp,
                                color = if (selected) GoldAccent else NavyOutline,
                                shape = RoundedCornerShape(14.dp)
                            )
                            .clickable { avatarId = idx },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(emoji, fontSize = 28.sp)
                    }
                }
            }

            Spacer(Modifier.height(18.dp))
            Text("Preferred Color", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Spacer(Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PlayerColor.entries.forEach { pc ->
                    val selected = preferredColor.equals(pc.name, ignoreCase = true)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(pc.hex).copy(alpha = if (selected) 1f else 0.35f))
                            .border(
                                width = if (selected) 3.dp else 1.dp,
                                color = if (selected) Color.White else Color.Transparent,
                                shape = RoundedCornerShape(14.dp)
                            )
                            .clickable { preferredColor = pc.name },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            pc.label,
                            color = if (pc == PlayerColor.YELLOW) Color(0xFF1F1600) else Color.White,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 12.sp
                        )
                    }
                }
            }

            Spacer(Modifier.weight(1f))
            PrimaryGoldButton(
                text = if (isOnboarding) "SAVE & PLAY" else "SAVE PROFILE",
                enabled = nickname.trim().isNotEmpty(),
                onClick = { onSave(nickname.trim(), avatarId, preferredColor) }
            )
        }
    }
}

@Composable
fun SettingsScreen(
    uiState: LudoUiState,
    onSaveServerUrl: (String) -> Unit,
    onSaveAudio: (Boolean, Boolean, Float, Float, Boolean, Boolean) -> Unit,
    onBack: () -> Unit
) {
    val s = uiState.settings
    val context = LocalContext.current
    var serverUrl by remember(s.serverUrl) { mutableStateOf(s.serverUrl) }
    var lastNotifiedBanner by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(uiState.bannerMessage) {
        val msg = uiState.bannerMessage
        if (msg != null && msg != lastNotifiedBanner &&
            (msg.contains("Online", ignoreCase = true) || msg.contains("Offline", ignoreCase = true))
        ) {
            lastNotifiedBanner = msg
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        }
    }
    var sfxEnabled by remember(s.sfxEnabled) { mutableStateOf(s.sfxEnabled) }
    var bgmEnabled by remember(s.bgmEnabled) { mutableStateOf(s.bgmEnabled) }
    var sfxVol by remember(s.sfxVolume) { mutableFloatStateOf(s.sfxVolume) }
    var bgmVol by remember(s.bgmVolume) { mutableFloatStateOf(s.bgmVolume) }
    var vibration by remember(s.vibrationEnabled) { mutableStateOf(s.vibrationEnabled) }
    var chatMuted by remember(s.chatMuted) { mutableStateOf(s.chatMuted) }

    LudoBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp)
        ) {
            TopBar("Settings", onBack)
            Spacer(Modifier.height(14.dp))

            SectionCard("Online Server Endpoint") {
                Text(
                    "Connect to your public HTTPS backend to play with friends anywhere over Wi-Fi or mobile data.",
                    color = TextSecondary,
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = serverUrl,
                    onValueChange = { serverUrl = it },
                    label = { Text("Backend URL (HTTPS recommended)") },
                    placeholder = { Text("https://your-server.com") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = GoldAccent,
                        unfocusedBorderColor = NavyOutline,
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    )
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { serverUrl = "http://10.0.2.2:8000" },
                        modifier = Modifier.weight(1f)
                    ) { Text("Emulator", fontSize = 12.sp) }
                    Button(
                        onClick = { onSaveServerUrl(serverUrl) },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = GoldAccent, contentColor = Color.Black)
                    ) { Text("Apply URL", fontWeight = FontWeight.Bold, fontSize = 12.sp) }
                }
                Spacer(Modifier.height(10.dp))
                val isOnline = uiState.serverOnline == true
                val isChecking = uiState.serverOnline == null && uiState.bannerMessage == "Checking server connection..."
                val statusColor = when {
                    isChecking -> GoldAccent
                    isOnline -> LudoGreen
                    uiState.serverOnline == false -> LudoRed
                    else -> TextMuted
                }
                val statusText = when {
                    isChecking -> "Checking server..."
                    uiState.bannerMessage != null && uiState.bannerMessage.contains("Server", ignoreCase = true) -> uiState.bannerMessage
                    isOnline -> "Server is Online!"
                    uiState.serverOnline == false -> "Server is Offline — check URL"
                    else -> "Tap Apply URL to save & test connection"
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(statusColor.copy(alpha = 0.14f))
                        .border(1.dp, statusColor.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(statusColor)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = statusText,
                        color = statusColor,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                }
            }

            Spacer(Modifier.height(14.dp))
            SectionCard("Audio & Haptics") {
                ToggleRow("Sound Effects", sfxEnabled) {
                    sfxEnabled = it
                    onSaveAudio(sfxEnabled, bgmEnabled, sfxVol, bgmVol, vibration, chatMuted)
                }
                Text("SFX Volume (${(sfxVol * 100).toInt()}%)", color = TextSecondary, fontSize = 12.sp)
                Slider(
                    value = sfxVol,
                    onValueChange = { sfxVol = it },
                    onValueChangeFinished = { onSaveAudio(sfxEnabled, bgmEnabled, sfxVol, bgmVol, vibration, chatMuted) },
                    colors = SliderDefaults.colors(thumbColor = GoldAccent, activeTrackColor = GoldAccent)
                )
                ToggleRow("Background Music", bgmEnabled) {
                    bgmEnabled = it
                    onSaveAudio(sfxEnabled, bgmEnabled, sfxVol, bgmVol, vibration, chatMuted)
                }
                Text("Music Volume (${(bgmVol * 100).toInt()}%)", color = TextSecondary, fontSize = 12.sp)
                Slider(
                    value = bgmVol,
                    onValueChange = { bgmVol = it },
                    onValueChangeFinished = { onSaveAudio(sfxEnabled, bgmEnabled, sfxVol, bgmVol, vibration, chatMuted) },
                    colors = SliderDefaults.colors(thumbColor = LudoGreen, activeTrackColor = LudoGreen)
                )
                ToggleRow("Vibration / Haptics", vibration) {
                    vibration = it
                    onSaveAudio(sfxEnabled, bgmEnabled, sfxVol, bgmVol, vibration, chatMuted)
                }
                ToggleRow("Mute In-Game Chat & Emojis", chatMuted) {
                    chatMuted = it
                    onSaveAudio(sfxEnabled, bgmEnabled, sfxVol, bgmVol, vibration, chatMuted)
                }
            }

            Spacer(Modifier.height(14.dp))
            SectionCard("About") {
                Text("Ludo Friends Online v1.0.0", color = Color.White, fontWeight = FontWeight.Bold)
                Text(
                    "Independent, ad-free, open multiplayer Ludo built with Jetpack Compose and FastAPI.",
                    color = TextSecondary,
                    fontSize = 12.sp
                )
            }
        }
    }
}

@Composable
fun StatsScreen(
    totalMatches: Int,
    totalWins: Int,
    totalCaptures: Int,
    recentMatches: List<MatchHistoryEntity>,
    onBack: () -> Unit
) {
    val losses = (totalMatches - totalWins).coerceAtLeast(0)
    val winPct = if (totalMatches > 0) (totalWins * 100 / totalMatches) else 0
    val dateFmt = remember { SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()) }

    LudoBackground {
        Column(modifier = Modifier.fillMaxSize().padding(20.dp)) {
            TopBar("Match Statistics", onBack)
            Spacer(Modifier.height(14.dp))

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatCard("Matches", totalMatches.toString(), LudoBlue, Modifier.weight(1f))
                StatCard("Wins", totalWins.toString(), LudoGreen, Modifier.weight(1f))
                StatCard("Losses", losses.toString(), LudoRed, Modifier.weight(1f))
            }
            Spacer(Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatCard("Win Rate", "$winPct%", GoldAccent, Modifier.weight(1f))
                StatCard("Captures", totalCaptures.toString(), LudoYellow, Modifier.weight(1f))
            }

            Spacer(Modifier.height(18.dp))
            Text("Recent Matches", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Spacer(Modifier.height(10.dp))
            if (recentMatches.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(NavyCard),
                    contentAlignment = Alignment.Center
                ) {
                    Text("No completed matches yet. Start a room!", color = TextSecondary)
                }
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(recentMatches) { m ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(NavyCard)
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(14.dp)
                                        .clip(CircleShape)
                                        .background(playerColorToCompose(m.color))
                                )
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text(
                                        if (m.won) "Victory! (#1 of ${m.playerCount})" else "Rank #${m.rank} of ${m.playerCount}",
                                        color = if (m.won) LudoGreen else Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp
                                    )
                                    Text(
                                        "Room ${m.roomCode} • ${dateFmt.format(Date(m.timestampMs))}",
                                        color = TextMuted,
                                        fontSize = 11.sp
                                    )
                                }
                            }
                            Text(
                                "${m.capturesMade} cap • ${m.sixesRolled} 6s",
                                color = TextSecondary,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun HowToPlayScreen(onBack: () -> Unit) {
    val rules = listOf(
        "1. Start Your Tokens" to "Roll a 6 to move a token out of your base onto your colored start square.",
        "2. Bonus Turns" to "Rolling a 6, capturing an opponent's token, or getting a token home grants an extra roll.",
        "3. Three Sixes Rule" to "Rolling three consecutive 6s forfeits your turn (enabled by default in room creation).",
        "4. Safe Squares" to "Start squares and star squares protect tokens from capture.",
        "5. Capturing" to "Landing on an opponent's token on a non-safe square sends it back to their base!",
        "6. Winning" to "Move all 4 tokens through your home lane into the center triangle with an exact dice roll.",
        "7. Remote Multiplayer" to "Share the 6-character room code or QR code. Friends can join from any Wi-Fi or mobile data."
    )
    LudoBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp)
        ) {
            TopBar("How to Play", onBack)
            Spacer(Modifier.height(14.dp))
            rules.forEach { (title, body) ->
                SectionCard(title) {
                    Text(body, color = TextSecondary, fontSize = 13.sp, lineHeight = 19.sp)
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}

@Composable
fun TopBar(title: String, onBack: (() -> Unit)?) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
            }
            Spacer(Modifier.width(4.dp))
        }
        Text(title, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 22.sp)
    }
}

@Composable
fun SectionCard(title: String, content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = NavyCard)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(title, color = GoldAccent, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Spacer(Modifier.height(8.dp))
            content()
        }
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun StatCard(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = NavyCard)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(value, color = color, fontWeight = FontWeight.Black, fontSize = 26.sp)
            Text(label, color = TextSecondary, fontSize = 12.sp)
        }
    }
}
