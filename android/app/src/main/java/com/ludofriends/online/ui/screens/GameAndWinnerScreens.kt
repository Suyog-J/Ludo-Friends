package com.ludofriends.online.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ludofriends.online.model.AVATAR_EMOJIS
import com.ludofriends.online.model.ConnectionStatus
import com.ludofriends.online.model.RoomPlayer
import com.ludofriends.online.ui.board.LudoBoardCanvas
import com.ludofriends.online.ui.components.ConfettiOverlay
import com.ludofriends.online.ui.components.ConnectionBadge
import com.ludofriends.online.ui.components.DiceWidget
import com.ludofriends.online.ui.components.FloatingEmojiOverlay
import com.ludofriends.online.ui.components.LudoBackground
import com.ludofriends.online.ui.components.PrimaryGoldButton
import com.ludofriends.online.ui.components.playerColorToCompose
import com.ludofriends.online.ui.theme.GoldAccent
import com.ludofriends.online.ui.theme.LudoGreen
import com.ludofriends.online.ui.theme.LudoRed
import com.ludofriends.online.ui.theme.NavyCard
import com.ludofriends.online.ui.theme.NavyOutline
import com.ludofriends.online.ui.theme.TextMuted
import com.ludofriends.online.ui.theme.TextSecondary
import com.ludofriends.online.vm.LudoUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LudoGameScreen(
    uiState: LudoUiState,
    onRollDice: () -> Unit,
    onMoveToken: (Int) -> Unit,
    onSendChat: (String) -> Unit,
    onSendEmoji: (String) -> Unit,
    onToggleSound: () -> Unit,
    onClearReaction: () -> Unit,
    onOpenSettings: () -> Unit,
    onRestartMatch: () -> Unit,
    onLeaveMatch: () -> Unit
) {
    val room = uiState.roomState
    val gs = uiState.gameState
    val myId = uiState.settings.playerId
    val isHost = room?.hostPlayerId == myId
    var showPause by remember { mutableStateOf(false) }
    var showRestartConfirm by remember { mutableStateOf(false) }
    var showChat by remember { mutableStateOf(false) }
    var chatInput by remember { mutableStateOf("") }

    // Restrict hardware / gesture Back button so players don't accidentally drop out of a match.
    BackHandler(enabled = true) {
        if (showChat) {
            showChat = false
        } else {
            showPause = true
        }
    }

    val isMyTurn = gs?.currentTurnPlayerId == myId
    val canRoll = isMyTurn && gs?.phase == "WAITING_FOR_ROLL"
    val activeTurnColorName = gs?.currentTurnColor
        ?: room?.players?.firstOrNull { it.playerId == gs?.currentTurnPlayerId }?.color
        ?: room?.players?.firstOrNull { it.playerId == myId }?.color
        ?: "RED"
    val activeTurnColor = playerColorToCompose(activeTurnColorName)
    val anySoundOn = uiState.settings.sfxEnabled || uiState.settings.bgmEnabled

    val turnAnim = rememberInfiniteTransition(label = "turn_pop")
    val arrowBounce by turnAnim.animateFloat(
        initialValue = -6f,
        targetValue = 4f,
        animationSpec = infiniteRepeatable(tween(420, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "arrow_bounce"
    )
    val borderPulse by turnAnim.animateFloat(
        initialValue = 0.55f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(550, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "border_pulse"
    )

    LudoBackground {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val players = room?.players ?: emptyList()
            val isTwoPlayer = players.size == 2
            val hasBanner = uiState.bannerMessage != null
            // Reserve responsive height for top bar, player badges, dice card, and emoji bar
            // so nothing — including the emoji bar — is ever clipped on compact screens!
            val compactMode = maxHeight < 700.dp
            val reservedDp = (if (isTwoPlayer) 248.dp else 218.dp) +
                (if (hasBanner) 30.dp else 0.dp) +
                (if (compactMode) (-16).dp else 0.dp)
            val boardSize = minOf(maxWidth - 18.dp, (maxHeight - reservedDp).coerceAtLeast(210.dp))
            val diceSize = if (compactMode) 56.dp else 66.dp
            val emojiSize = if (compactMode) 34.dp else 40.dp

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = if (compactMode) 4.dp else 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Top action bar
                Row(
                    modifier = Modifier.fillMaxWidth().height(if (compactMode) 38.dp else 44.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ConnectionBadge(
                            connected = uiState.connectionStatus == ConnectionStatus.CONNECTED,
                            text = room?.roomCode ?: "ROOM"
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onToggleSound,
                            modifier = Modifier.size(if (compactMode) 36.dp else 42.dp)
                        ) {
                            Icon(
                                if (anySoundOn) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                                contentDescription = if (anySoundOn) "Mute All Sound" else "Unmute Sound",
                                tint = if (anySoundOn) Color.White else LudoRed
                            )
                        }
                        IconButton(
                            onClick = { showChat = true },
                            modifier = Modifier.size(if (compactMode) 36.dp else 42.dp)
                        ) {
                            Icon(Icons.Default.ChatBubbleOutline, contentDescription = "Chat", tint = GoldAccent)
                        }
                        IconButton(
                            onClick = { showPause = true },
                            modifier = Modifier.size(if (compactMode) 36.dp else 42.dp)
                        ) {
                            Icon(Icons.Default.Pause, contentDescription = "Pause", tint = Color.White)
                        }
                    }
                }

                // Banner notification (reconnect / disconnect)
                uiState.bannerMessage?.let { msg ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(GoldAccent.copy(alpha = 0.2f))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(msg, color = GoldAccent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                    }
                }

                val topPlayers = if (isTwoPlayer) {
                    val opp = players.firstOrNull { it.playerId != myId } ?: players.first()
                    listOf(opp)
                } else {
                    players
                }
                val bottomSelfPlayer = if (isTwoPlayer) {
                    players.firstOrNull { it.playerId == myId } ?: players.last()
                } else {
                    null
                }

                // Strictly diagonal corner alignment in 2P mode:
                //   Bottom-Left (RED)    <-> Top-Right (YELLOW)
                //   Top-Left (GREEN)     <-> Bottom-Right (BLUE)
                val myCornerIsRight = bottomSelfPlayer?.color?.uppercase()?.let {
                    it == "BLUE" || it == "YELLOW"
                } ?: false

                // Player indicators ABOVE board
                if (isTwoPlayer) {
                    val opp = topPlayers.first()
                    val oppGame = gs?.players?.firstOrNull { it.playerId == opp.playerId }
                    val oppActive = gs?.currentTurnPlayerId == opp.playerId
                    val oppAlignEnd = !myCornerIsRight
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                        horizontalArrangement = if (oppAlignEnd) Arrangement.End else Arrangement.Start
                    ) {
                        PlayerChip(
                            player = opp,
                            finishedCount = oppGame?.finishedCount ?: 0,
                            active = oppActive,
                            compact = compactMode,
                            modifier = Modifier.width(if (compactMode) 128.dp else 148.dp)
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        topPlayers.forEach { p ->
                            val pGame = gs?.players?.firstOrNull { it.playerId == p.playerId }
                            val active = gs?.currentTurnPlayerId == p.playerId
                            PlayerChip(
                                player = p,
                                finishedCount = pGame?.finishedCount ?: 0,
                                active = active,
                                compact = compactMode,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                Spacer(Modifier.height(if (compactMode) 2.dp else 4.dp))

                // Responsive square Ludo Board (sized so emojis & dice ALWAYS fit on screen!)
                LudoBoardCanvas(
                    gameState = gs,
                    myPlayerId = myId,
                    onTokenClick = onMoveToken,
                    modifier = Modifier.size(boardSize)
                )

                // Bottom diagonally opposite player badge in 2P mode
                if (bottomSelfPlayer != null) {
                    val myGame = gs?.players?.firstOrNull { it.playerId == bottomSelfPlayer.playerId }
                    val myActive = gs?.currentTurnPlayerId == bottomSelfPlayer.playerId
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 3.dp),
                        horizontalArrangement = if (myCornerIsRight) Arrangement.End else Arrangement.Start
                    ) {
                        PlayerChip(
                            player = bottomSelfPlayer,
                            finishedCount = myGame?.finishedCount ?: 0,
                            active = myActive,
                            compact = compactMode,
                            modifier = Modifier.width(if (compactMode) 128.dp else 148.dp)
                        )
                    }
                }

                Spacer(Modifier.height(if (compactMode) 4.dp else 6.dp))

                // Status text + highlighted rolled number pill + Dice turn area
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            width = if (isMyTurn) 3.dp else 1.5.dp,
                            color = if (isMyTurn) activeTurnColor.copy(alpha = borderPulse) else NavyOutline,
                            shape = RoundedCornerShape(18.dp)
                        ),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (isMyTurn) activeTurnColor.copy(alpha = 0.16f) else NavyCard
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(if (isMyTurn) activeTurnColor.copy(alpha = 0.10f) else Color.Transparent)
                            .padding(horizontal = 12.dp, vertical = if (compactMode) 7.dp else 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            val activePlayer = room?.players?.firstOrNull { it.playerId == gs?.currentTurnPlayerId }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(activeTurnColor)
                                        .border(1.5.dp, Color.White, CircleShape)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = when {
                                        canRoll -> "YOUR TURN!"
                                        isMyTurn && gs?.phase == "WAITING_FOR_MOVE" -> "MOVE TOKEN!"
                                        activePlayer != null -> "${activePlayer.nickname}'s Turn"
                                        else -> "Waiting..."
                                    },
                                    color = if (isMyTurn) GoldAccent else Color.White,
                                    fontWeight = FontWeight.Black,
                                    fontSize = if (compactMode) 14.sp else 15.sp,
                                    maxLines = 1
                                )
                            }
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = when {
                                    canRoll -> "Tap dice • Turn #${gs.turnNumber}"
                                    isMyTurn && gs?.phase == "WAITING_FOR_MOVE" -> "Tap glowing token • Rolled ${gs.lastDice}"
                                    gs?.lastDice != null -> "Last roll: ${gs.lastDice} • Turn #${gs.turnNumber}"
                                    else -> "Turn #${gs?.turnNumber ?: 1}"
                                },
                                color = TextSecondary,
                                fontSize = if (compactMode) 11.sp else 12.sp,
                                maxLines = 1
                            )
                        }

                        // Instant high-contrast rolled dice NUMBER badge so everyone sees the number immediately!
                        gs?.lastDice?.let { rolled ->
                            val isSix = rolled == 6
                            Box(
                                modifier = Modifier
                                    .padding(end = 6.dp)
                                    .size(if (compactMode) 34.dp else 38.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isSix) Color(0xFFDC2626) else Color(0xFF0E1730))
                                    .border(
                                        width = if (isSix) 2.5.dp else 1.5.dp,
                                        color = if (isSix) GoldAccent else activeTurnColor,
                                        shape = RoundedCornerShape(10.dp)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = rolled.toString(),
                                    color = if (isSix) GoldAccent else Color.White,
                                    fontWeight = FontWeight.Black,
                                    fontSize = if (compactMode) 18.sp else 20.sp
                                )
                            }
                        }

                        // Bouncing arrow ONLY for the player whose turn it is to roll!
                        if (canRoll) {
                            Box(
                                modifier = Modifier
                                    .padding(end = 5.dp)
                                    .offset(x = arrowBounce.dp)
                                    .size(if (compactMode) 28.dp else 32.dp)
                                    .clip(CircleShape)
                                    .background(activeTurnColor)
                                    .border(1.5.dp, Color.White, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                    contentDescription = "Roll dice",
                                    tint = if (activeTurnColorName.equals("YELLOW", true)) Color.Black else Color.White,
                                    modifier = Modifier.size(if (compactMode) 16.dp else 18.dp)
                                )
                            }
                        }

                        DiceWidget(
                            value = gs?.lastDice,
                            isRolling = uiState.isDiceRolling,
                            enabled = canRoll,
                            isActiveTurn = canRoll,
                            accentColor = activeTurnColor,
                            onRoll = onRollDice,
                            size = diceSize
                        )
                    }
                }

                Spacer(Modifier.height(if (compactMode) 4.dp else 6.dp))

                // Quick emoji bar — ALWAYS visible & properly sized on small phones!
                LazyRow(
                    modifier = Modifier.fillMaxWidth().height(emojiSize + 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(if (compactMode) 6.dp else 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    items(uiState.allowedEmojis) { emoji ->
                        Box(
                            modifier = Modifier
                                .size(emojiSize)
                                .clip(CircleShape)
                                .background(NavyCard)
                                .border(1.dp, NavyOutline, CircleShape)
                                .clickable { onSendEmoji(emoji) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(emoji, fontSize = if (compactMode) 17.sp else 20.sp)
                        }
                    }
                }

                uiState.errorMessage?.let { err ->
                    Spacer(Modifier.height(2.dp))
                    Text(err, color = LudoRed, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            // Floating emoji overlay
            FloatingEmojiOverlay(
                reaction = uiState.activeReaction,
                onDone = onClearReaction
            )
        }
    }

    if (showPause) {
        AlertDialog(
            onDismissRequest = { showPause = false },
            containerColor = NavyCard,
            title = { Text("Game Paused", color = Color.White, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Your match stays active in the background. Resume to keep playing!",
                        color = TextSecondary
                    )
                    if (isHost) {
                        OutlinedButton(
                            onClick = { showPause = false; showRestartConfirm = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Start Over / Restart Match", color = GoldAccent, fontWeight = FontWeight.Bold)
                        }
                    }
                    OutlinedButton(
                        onClick = { showPause = false; onOpenSettings() },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Settings", color = Color.White)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { showPause = false },
                    colors = ButtonDefaults.buttonColors(containerColor = GoldAccent, contentColor = Color.Black)
                ) { Text("Resume Game", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showPause = false; onLeaveMatch() }) {
                    Text("Leave Match", color = LudoRed)
                }
            }
        )
    }

    if (showRestartConfirm) {
        AlertDialog(
            onDismissRequest = { showRestartConfirm = false },
            containerColor = NavyCard,
            title = { Text("Start Over?", color = Color.White, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "This resets the board to turn 1 for all players in this room.",
                    color = TextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = { showRestartConfirm = false; onRestartMatch() },
                    colors = ButtonDefaults.buttonColors(containerColor = GoldAccent, contentColor = Color.Black)
                ) { Text("Restart Now", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showRestartConfirm = false }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }

    if (showChat) {
        ModalBottomSheet(
            onDismissRequest = { showChat = false },
            containerColor = NavyCard
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text("Room Chat", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(uiState.presetMessages) { preset ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color(0xFF0E1730))
                                .border(1.dp, NavyOutline, RoundedCornerShape(999.dp))
                                .clickable { onSendChat(preset) }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            Text(preset, color = GoldAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().height(190.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(uiState.chatMessages) { c ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF0E1730))
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(playerColorToCompose(c.color))
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "${c.nickname}: ",
                                color = playerColorToCompose(c.color),
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                            Text(c.text, color = Color.White, fontSize = 13.sp)
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = chatInput,
                        onValueChange = { chatInput = it.take(200) },
                        placeholder = { Text("Say something...") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    IconButton(
                        onClick = {
                            if (chatInput.isNotBlank()) {
                                onSendChat(chatInput)
                                chatInput = ""
                            }
                        }
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send", tint = GoldAccent)
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerChip(
    player: RoomPlayer,
    finishedCount: Int,
    active: Boolean,
    compact: Boolean = false,
    modifier: Modifier = Modifier
) {
    val pCol = playerColorToCompose(player.color)
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) pCol.copy(alpha = 0.25f) else NavyCard)
            .border(if (active) 2.dp else 1.dp, if (active) pCol else NavyOutline, RoundedCornerShape(10.dp))
            .padding(horizontal = 6.dp, vertical = if (compact) 3.dp else 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = AVATAR_EMOJIS.getOrElse(player.avatarId) { "🦁" },
            fontSize = if (compact) 14.sp else 17.sp
        )
        Text(
            text = player.nickname.take(9),
            color = if (player.isConnected) Color.White else TextMuted,
            fontWeight = FontWeight.Bold,
            fontSize = if (compact) 9.sp else 10.sp,
            maxLines = 1
        )
        Text(
            text = if (player.isConnected) "$finishedCount/4 🏁" else "Offline",
            color = if (active) GoldAccent else TextSecondary,
            fontSize = 8.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
fun WinnerScreen(
    uiState: LudoUiState,
    onRematch: () -> Unit,
    onRestartNow: () -> Unit,
    onLeaveHome: () -> Unit
) {
    val finished = uiState.gameFinished
    val myId = uiState.settings.playerId
    val iWon = finished?.winnerId == myId
    val room = uiState.roomState
    val isHost = room?.hostPlayerId == myId
    val iRequestedRematch = room?.players?.firstOrNull { it.playerId == myId }?.rematchRequested == true
    val rematchCount = room?.players?.count { it.rematchRequested } ?: 0
    val totalPlayers = room?.players?.size ?: 0
    var showLeaveConfirm by remember { mutableStateOf(false) }

    BackHandler(enabled = true) { showLeaveConfirm = true }

    LudoBackground {
        Box(modifier = Modifier.fillMaxSize()) {
            if (iWon) ConfettiOverlay()

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(if (iWon) "👑" else "🎉", fontSize = 68.sp)
                Spacer(Modifier.height(10.dp))
                Text(
                    text = if (iWon) "VICTORY!" else "MATCH COMPLETE",
                    color = if (iWon) GoldAccent else Color.White,
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 2.sp
                )
                Text(
                    text = "Turns played: ${finished?.turnsCount ?: 0}",
                    color = TextSecondary,
                    fontSize = 14.sp
                )

                Spacer(Modifier.height(22.dp))
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = NavyCard)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        (finished?.results ?: emptyList()).forEach { r ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 7.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (r.rank == 1) GoldAccent.copy(alpha = 0.16f) else Color(0xFF0E1730))
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        "#${r.rank}",
                                        color = if (r.rank == 1) GoldAccent else TextSecondary,
                                        fontWeight = FontWeight.Black,
                                        fontSize = 18.sp
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Box(
                                        modifier = Modifier
                                            .size(12.dp)
                                            .clip(CircleShape)
                                            .background(playerColorToCompose(r.color))
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        r.nickname,
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp
                                    )
                                }
                                Text(
                                    "${r.capturesMade} cap • ${r.sixesRolled} 6s",
                                    color = TextSecondary,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(24.dp))
                if (isHost) {
                    PrimaryGoldButton(
                        text = "START OVER (RESTART MATCH)",
                        onClick = onRestartNow
                    )
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = onRematch,
                        enabled = !iRequestedRematch,
                        modifier = Modifier.fillMaxWidth().height(50.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = LudoGreen,
                            contentColor = Color(0xFF042611)
                        )
                    ) {
                        Text(
                            if (iRequestedRematch) "WAITING FOR REMATCH ($rematchCount/$totalPlayers)" else "VOTE REMATCH ($rematchCount/$totalPlayers)",
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                } else {
                    PrimaryGoldButton(
                        text = if (iRequestedRematch) "WAITING FOR OTHERS ($rematchCount/$totalPlayers)..." else "PLAY AGAIN / REMATCH ($rematchCount/$totalPlayers)",
                        enabled = !iRequestedRematch,
                        onClick = onRematch
                    )
                }
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = { showLeaveConfirm = true },
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Text("BACK TO HOME", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }
    }

    if (showLeaveConfirm) {
        AlertDialog(
            onDismissRequest = { showLeaveConfirm = false },
            containerColor = NavyCard,
            title = { Text("Leave Room?", color = Color.White, fontWeight = FontWeight.Bold) },
            text = { Text("Do you want to leave this room and return to the home screen?", color = TextSecondary) },
            confirmButton = {
                Button(
                    onClick = { showLeaveConfirm = false; onLeaveHome() },
                    colors = ButtonDefaults.buttonColors(containerColor = LudoRed, contentColor = Color.White)
                ) { Text("Leave", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showLeaveConfirm = false }) {
                    Text("Stay", color = GoldAccent)
                }
            }
        )
    }
}
