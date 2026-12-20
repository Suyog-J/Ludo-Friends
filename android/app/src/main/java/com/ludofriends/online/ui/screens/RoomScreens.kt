package com.ludofriends.online.ui.screens

import android.content.Intent
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ludofriends.online.model.AVATAR_EMOJIS
import com.ludofriends.online.model.PlayerColor
import com.ludofriends.online.ui.components.ConnectionBadge
import com.ludofriends.online.ui.components.LudoBackground
import com.ludofriends.online.ui.components.PrimaryGoldButton
import com.ludofriends.online.ui.components.QrCodeImage
import com.ludofriends.online.ui.components.playerColorToCompose
import com.ludofriends.online.ui.theme.GoldAccent
import com.ludofriends.online.ui.theme.LudoGreen
import com.ludofriends.online.ui.theme.LudoRed
import com.ludofriends.online.ui.theme.NavyCard
import com.ludofriends.online.ui.theme.NavyOutline
import com.ludofriends.online.ui.theme.TextMuted
import com.ludofriends.online.ui.theme.TextSecondary
import com.ludofriends.online.vm.LudoUiState

@Composable
fun CreateRoomScreen(
    uiState: LudoUiState,
    onCreate: (color: String, maxPlayers: Int, forfeitThreeSixes: Boolean) -> Unit,
    onBack: () -> Unit
) {
    var selectedColor by remember { mutableStateOf("RANDOM") }
    var maxPlayers by remember { mutableIntStateOf(4) }
    var forfeitThreeSixes by remember { mutableStateOf(true) }

    LudoBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp)
        ) {
            TopBar("Create Private Room", onBack)
            Spacer(Modifier.height(14.dp))

            SectionCard("Your Color") {
                Text(
                    "Random picks an open corner automatically; in 2-player rooms, your friend gets the opposite corner.",
                    color = TextSecondary,
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(8.dp))
                val randomSelected = selectedColor.equals("RANDOM", ignoreCase = true)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (randomSelected) GoldAccent else Color(0xFF0F172A))
                        .border(1.dp, if (randomSelected) GoldAccent else NavyOutline, RoundedCornerShape(10.dp))
                        .clickable { selectedColor = "RANDOM" },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "🎲 Random Color (Recommended)",
                        color = if (randomSelected) Color.Black else Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PlayerColor.entries.forEach { pc ->
                        val selected = selectedColor.equals(pc.name, ignoreCase = true)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(pc.hex).copy(alpha = if (selected) 1f else 0.3f))
                                .border(
                                    if (selected) 3.dp else 1.dp,
                                    if (selected) Color.White else Color.Transparent,
                                    RoundedCornerShape(12.dp)
                                )
                                .clickable { selectedColor = pc.name },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                pc.label,
                                color = if (pc == PlayerColor.YELLOW) Color.Black else Color.White,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            SectionCard("Player Count") {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf(2, 3, 4).forEach { count ->
                        val selected = maxPlayers == count
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (selected) GoldAccent else Color(0xFF0F172A))
                                .border(1.dp, if (selected) GoldAccent else NavyOutline, RoundedCornerShape(12.dp))
                                .clickable { maxPlayers = count },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "$count Players",
                                color = if (selected) Color.Black else Color.White,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            SectionCard("House Rules") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Forfeit on 3 consecutive sixes", color = Color.White, fontWeight = FontWeight.SemiBold)
                        Text("Traditional classic rule", color = TextMuted, fontSize = 12.sp)
                    }
                    Switch(checked = forfeitThreeSixes, onCheckedChange = { forfeitThreeSixes = it })
                }
            }

            uiState.errorMessage?.let { err ->
                Spacer(Modifier.height(12.dp))
                Text(err, color = LudoRed, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }

            Spacer(Modifier.height(24.dp))
            if (uiState.isBusy) {
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = GoldAccent)
                }
            } else {
                PrimaryGoldButton(
                    text = "CREATE ROOM & GET CODE",
                    onClick = { onCreate(selectedColor, maxPlayers, forfeitThreeSixes) }
                )
            }
        }
    }
}

@Composable
fun JoinRoomScreen(
    uiState: LudoUiState,
    onJoin: (code: String, preferredColor: String?) -> Unit,
    onBack: () -> Unit
) {
    var code by remember(uiState.pendingJoinCode) {
        mutableStateOf(uiState.pendingJoinCode)
    }

    LudoBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(20.dp)
        ) {
            TopBar("Join Private Room", onBack)
            Spacer(Modifier.height(14.dp))

            SectionCard("Enter Room Code") {
                Text(
                    "Ask your friend for their 6-character code or tap their invite link.",
                    color = TextSecondary,
                    fontSize = 13.sp
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it.uppercase().filter { ch -> ch.isLetterOrDigit() }.take(8) },
                    label = { Text("Room Code") },
                    placeholder = { Text("ABC234") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = GoldAccent,
                        unfocusedBorderColor = NavyOutline,
                        focusedTextColor = GoldAccent,
                        unfocusedTextColor = Color.White
                    )
                )
            }

            uiState.errorMessage?.let { err ->
                Spacer(Modifier.height(12.dp))
                Text(err, color = LudoRed, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }

            Spacer(Modifier.height(24.dp))
            if (uiState.isBusy) {
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = LudoGreen)
                }
            } else {
                Button(
                    onClick = { onJoin(code, null) },
                    enabled = code.length >= 4,
                    modifier = Modifier.fillMaxWidth().height(54.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = LudoGreen, contentColor = Color(0xFF042611))
                ) {
                    Text("JOIN LOBBY", fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                }
            }
        }
    }
}

@Composable
fun LobbyScreen(
    uiState: LudoUiState,
    onSelectColor: (String) -> Unit,
    onToggleReady: (Boolean) -> Unit,
    onStartGame: () -> Unit,
    onLeave: () -> Unit
) {
    val room = uiState.roomState
    val myId = uiState.settings.playerId
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    var showLeaveLobbyConfirm by remember { mutableStateOf(false) }

    BackHandler(enabled = true) { showLeaveLobbyConfirm = true }

    LudoBackground {
        if (room == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = GoldAccent)
            }
            return@LudoBackground
        }
        val me = room.players.firstOrNull { it.playerId == myId }
        val isHost = room.hostPlayerId == myId
        val inviteText = "Join my Ludo Friends Online room!\nCode: ${room.roomCode}\nLink: ${room.inviteUrl}"

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TopBar("Room Lobby", { showLeaveLobbyConfirm = true })
                ConnectionBadge(
                    connected = uiState.connectionStatus.name == "CONNECTED",
                    text = uiState.connectionStatus.name.lowercase().replaceFirstChar { it.uppercase() }
                )
            }

            Spacer(Modifier.height(10.dp))

            // Room code + QR card
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = NavyCard)
            ) {
                Column(
                    modifier = Modifier.padding(18.dp).fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("ROOM CODE", color = TextSecondary, fontSize = 11.sp, letterSpacing = 2.sp)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        room.roomCode,
                        color = GoldAccent,
                        fontSize = 36.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 6.sp
                    )
                    Spacer(Modifier.height(10.dp))
                    QrCodeImage(content = room.inviteUrl.ifBlank { "ludofriends://join/${room.roomCode}" }, sizeDp = 156.dp)
                    Spacer(Modifier.height(12.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = { clipboard.setText(AnnotatedString(room.roomCode)) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Copy Code", fontSize = 12.sp)
                        }
                        Button(
                            onClick = {
                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, inviteText)
                                }
                                context.startActivity(Intent.createChooser(sendIntent, "Invite Friends"))
                            },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = LudoGreen, contentColor = Color(0xFF042611))
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Share", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // Color selector for available colors (first-come, first-served; taken colors locked!)
            SectionCard(
                if (room.maxPlayers == 2) "Switch Color (2P stays diagonally opposite)"
                else "Switch Color (Taken colors are locked)"
            ) {
                val otherInTwoPlayer = if (room.maxPlayers == 2) {
                    room.players.firstOrNull { it.playerId != myId }
                } else null
                val requiredOppositeName = otherInTwoPlayer?.color?.uppercase()?.let {
                    when (it) {
                        "RED" -> "YELLOW"
                        "YELLOW" -> "RED"
                        "GREEN" -> "BLUE"
                        "BLUE" -> "GREEN"
                        else -> null
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PlayerColor.entries.forEach { pc ->
                        val mine = me?.color.equals(pc.name, ignoreCase = true)
                        val takenOwner = room.players.firstOrNull { it.color.equals(pc.name, ignoreCase = true) && it.playerId != myId }
                        val takenByOther = takenOwner != null
                        val blockedNonDiagonal = requiredOppositeName != null && !pc.name.equals(requiredOppositeName, true) && !takenByOther
                        val enabled = !takenByOther && !blockedNonDiagonal
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(pc.hex).copy(alpha = if (!enabled) 0.14f else if (mine) 1f else 0.5f))
                                .border(
                                    if (mine) 2.5.dp else 1.dp,
                                    if (mine) Color.White else if (!enabled) NavyOutline else Color.Transparent,
                                    RoundedCornerShape(10.dp)
                                )
                                .clickable(enabled = enabled) { onSelectColor(pc.name) },
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    when {
                                        takenByOther -> "🔒 Locked"
                                        blockedNonDiagonal -> "Side"
                                        else -> pc.label
                                    },
                                    color = if (mine && pc == PlayerColor.YELLOW) Color.Black else if (!enabled) TextMuted else Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                if (takenOwner != null) {
                                    Text(
                                        takenOwner.nickname.take(6),
                                        color = TextMuted,
                                        fontSize = 9.sp,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            SectionCard("Players (${room.players.size}/${room.maxPlayers})") {
                room.players.forEach { p ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF0E1730))
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(playerColorToCompose(p.color)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(AVATAR_EMOJIS.getOrElse(p.avatarId) { "🦁" }, fontSize = 20.sp)
                            }
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(
                                    p.nickname + (if (p.playerId == myId) " (You)" else ""),
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp
                                )
                                Text(
                                    (if (p.isHost) "HOST • " else "") + p.color + (if (!p.isConnected) " • Offline" else ""),
                                    color = if (p.isHost) GoldAccent else TextMuted,
                                    fontSize = 11.sp
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (p.isReady) LudoGreen.copy(alpha = 0.22f) else NavyOutline)
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                if (p.isReady) "READY" else "WAITING",
                                color = if (p.isReady) LudoGreen else TextSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }
            }

            uiState.errorMessage?.let { err ->
                Spacer(Modifier.height(10.dp))
                Text(err, color = LudoRed, fontSize = 13.sp, textAlign = TextAlign.Center)
            }

            Spacer(Modifier.height(18.dp))
            if (isHost) {
                PrimaryGoldButton(
                    text = if (room.players.size < 2) "WAITING FOR FRIENDS (MIN 2)" else "START GAME (${room.players.size} PLAYERS)",
                    enabled = room.players.size >= 2,
                    onClick = onStartGame
                )
            } else {
                val ready = me?.isReady == true
                Button(
                    onClick = { onToggleReady(!ready) },
                    modifier = Modifier.fillMaxWidth().height(54.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (ready) NavyOutline else LudoGreen,
                        contentColor = if (ready) Color.White else Color(0xFF042611)
                    )
                ) {
                    Text(if (ready) "CANCEL READY" else "I'M READY!", fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                }
            }
        }
    }

    if (showLeaveLobbyConfirm) {
        AlertDialog(
            onDismissRequest = { showLeaveLobbyConfirm = false },
            containerColor = NavyCard,
            title = { Text("Leave Lobby?", color = Color.White, fontWeight = FontWeight.Bold) },
            text = { Text("Are you sure you want to leave room ${room?.roomCode.orEmpty()}?", color = TextSecondary) },
            confirmButton = {
                Button(
                    onClick = { showLeaveLobbyConfirm = false; onLeave() },
                    colors = ButtonDefaults.buttonColors(containerColor = LudoRed, contentColor = Color.White)
                ) { Text("Leave", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showLeaveLobbyConfirm = false }) {
                    Text("Stay", color = GoldAccent)
                }
            }
        )
    }
}
