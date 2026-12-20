package com.ludofriends.online.ui.components

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.ludofriends.online.model.EmojiReactionEvent
import com.ludofriends.online.model.PlayerColor
import com.ludofriends.online.ui.theme.GoldAccent
import com.ludofriends.online.ui.theme.LudoBlue
import com.ludofriends.online.ui.theme.LudoGreen
import com.ludofriends.online.ui.theme.LudoRed
import com.ludofriends.online.ui.theme.LudoYellow
import com.ludofriends.online.ui.theme.NavyCard
import com.ludofriends.online.ui.theme.NavyDeep
import com.ludofriends.online.ui.theme.NavyOutline
import kotlinx.coroutines.delay
import kotlin.random.Random

fun playerColorToCompose(name: String): Color = when (PlayerColor.fromString(name)) {
    PlayerColor.RED -> LudoRed
    PlayerColor.GREEN -> LudoGreen
    PlayerColor.YELLOW -> LudoYellow
    PlayerColor.BLUE -> LudoBlue
}

@Composable
fun LudoBackground(content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF142147), NavyDeep, Color(0xFF060B1A))
                )
            )
            .safeDrawingPadding()
    ) {
        content()
    }
}

@Composable
fun PrimaryGoldButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .fillMaxWidth()
            .height(54.dp),
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = GoldAccent,
            contentColor = Color(0xFF1A1200),
            disabledContainerColor = GoldAccent.copy(alpha = 0.35f)
        ),
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 6.dp)
    ) {
        Text(text = text, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
    }
}

@Composable
fun DiceWidget(
    value: Int?,
    isRolling: Boolean,
    enabled: Boolean,
    isActiveTurn: Boolean = enabled,
    accentColor: Color,
    onRoll: () -> Unit,
    size: Dp = 70.dp
) {
    val infinite = rememberInfiniteTransition(label = "dice_spin")
    val spin by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(240, easing = LinearEasing)),
        label = "spin"
    )
    val glow by infinite.animateFloat(
        initialValue = 1f,
        targetValue = if (enabled) 1.12f else 1.04f,
        animationSpec = infiniteRepeatable(tween(480, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "glow"
    )
    val diceBg = when {
        enabled -> Brush.linearGradient(listOf(Color(0xFFFFFFFF), accentColor.copy(alpha = 0.25f)))
        isActiveTurn -> Brush.linearGradient(listOf(Color(0xFFF8FAFC), accentColor.copy(alpha = 0.20f)))
        else -> Brush.linearGradient(listOf(Color(0xFFCBD5E1), Color(0xFF94A3B8)))
    }

    Box(
        modifier = Modifier
            .size(size)
            .scale(if (isActiveTurn && !isRolling) glow else 1f)
            .rotate(if (isRolling) spin else 0f)
            .shadow(
                elevation = if (enabled) 14.dp else if (isActiveTurn) 8.dp else 2.dp,
                shape = RoundedCornerShape(18.dp),
                ambientColor = if (isActiveTurn) accentColor else Color.Black,
                spotColor = if (isActiveTurn) accentColor else Color.Black
            )
            .clip(RoundedCornerShape(18.dp))
            .background(diceBg)
            .border(
                width = if (enabled) 4.dp else if (isActiveTurn) 3.dp else 1.5.dp,
                color = if (isActiveTurn) accentColor else Color(0xFF64748B),
                shape = RoundedCornerShape(18.dp)
            )
            .clickable(enabled = enabled && !isRolling) { onRoll() },
        contentAlignment = Alignment.Center
    ) {
        val displayVal = value ?: 6
        Canvas(modifier = Modifier.fillMaxSize().padding(9.dp)) {
            val w = this.size.width
            val h = this.size.height
            val r = w * 0.145f
            val pipColor = Color(0xFF0B1120)

            fun pip(fx: Float, fy: Float) {
                drawCircle(
                    color = if (displayVal == 6) Color(0xFFDC2626) else pipColor,
                    radius = r,
                    center = Offset(w * fx, h * fy)
                )
            }

            when (displayVal) {
                1 -> pip(0.5f, 0.5f)
                2 -> { pip(0.22f, 0.22f); pip(0.78f, 0.78f) }
                3 -> { pip(0.22f, 0.22f); pip(0.5f, 0.5f); pip(0.78f, 0.78f) }
                4 -> {
                    pip(0.22f, 0.22f); pip(0.78f, 0.22f)
                    pip(0.22f, 0.78f); pip(0.78f, 0.78f)
                }
                5 -> {
                    pip(0.22f, 0.22f); pip(0.78f, 0.22f)
                    pip(0.5f, 0.5f)
                    pip(0.22f, 0.78f); pip(0.78f, 0.78f)
                }
                else -> {
                    pip(0.24f, 0.18f); pip(0.76f, 0.18f)
                    pip(0.24f, 0.50f); pip(0.76f, 0.50f)
                    pip(0.24f, 0.82f); pip(0.76f, 0.82f)
                }
            }
        }
    }
}

@Composable
fun QrCodeImage(content: String, sizeDp: Dp = 180.dp) {
    val bitmap = remember(content) {
        runCatching {
            val sizePx = 512
            val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx)
            val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.RGB_565)
            for (x in 0 until sizePx) {
                for (y in 0 until sizePx) {
                    bmp.setPixel(x, y, if (matrix[x, y]) AndroidColor.BLACK else AndroidColor.WHITE)
                }
            }
            bmp
        }.getOrNull()
    }
    Box(
        modifier = Modifier
            .size(sizeDp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White)
            .padding(10.dp),
        contentAlignment = Alignment.Center
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = "Room QR Code",
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text("QR", color = Color.Black, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun FloatingEmojiOverlay(reaction: EmojiReactionEvent?, onDone: () -> Unit) {
    if (reaction == null) return
    val progress = remember(reaction.timestampMs) { Animatable(0f) }
    LaunchedEffect(reaction.timestampMs) {
        progress.animateTo(1f, tween(1800, easing = FastOutSlowInEasing))
        delay(100)
        onDone()
    }
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .offset(y = (-progress.value * 140).dp)
                .alpha(1f - (progress.value * progress.value))
                .scale(0.9f + progress.value * 0.45f)
        ) {
            Text(text = reaction.emoji, fontSize = 54.sp)
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(NavyCard.copy(alpha = 0.9f))
                    .border(1.dp, playerColorToCompose(reaction.color), RoundedCornerShape(999.dp))
                    .padding(horizontal = 10.dp, vertical = 3.dp)
            ) {
                Text(
                    text = reaction.nickname,
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
fun ConfettiOverlay() {
    val particles = remember {
        val rng = Random(7)
        val palette = listOf(LudoRed, LudoGreen, LudoYellow, LudoBlue, GoldAccent, Color.White)
        List(45) {
            Triple(
                rng.nextFloat(),
                rng.nextFloat() * 0.6f,
                palette[rng.nextInt(palette.size)]
            )
        }
    }
    val infinite = rememberInfiniteTransition(label = "confetti")
    val fall by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(3400, easing = LinearEasing)),
        label = "fall"
    )
    Canvas(modifier = Modifier.fillMaxSize()) {
        particles.forEachIndexed { idx, (fx, offsetY, col) ->
            val x = fx * size.width
            val y = ((fall + offsetY + (idx % 5) * 0.08f) % 1f) * size.height
            drawCircle(color = col.copy(alpha = 0.85f), radius = 6f + (idx % 4) * 2f, center = Offset(x, y))
        }
    }
}

@Composable
fun ConnectionBadge(connected: Boolean, text: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(NavyCard)
            .border(1.dp, if (connected) LudoGreen.copy(alpha = 0.6f) else NavyOutline, RoundedCornerShape(999.dp))
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(if (connected) LudoGreen else LudoRed)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = text,
            color = Color.White,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}
