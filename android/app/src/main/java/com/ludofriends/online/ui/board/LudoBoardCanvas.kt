package com.ludofriends.online.ui.board

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.ludofriends.online.model.GameSnapshot
import com.ludofriends.online.model.PlayerColor
import com.ludofriends.online.ui.theme.LudoBlue
import com.ludofriends.online.ui.theme.LudoGreen
import com.ludofriends.online.ui.theme.LudoRed
import com.ludofriends.online.ui.theme.LudoYellow
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

private data class TokenRenderSpec(
    val key: String,
    val playerId: String,
    val color: PlayerColor,
    val tokenId: Int,
    val step: Int,
    val targetGrid: GridPoint,
    val stackOffsetX: Float,
    val stackOffsetY: Float,
    val stackScale: Float,
    val isSelectable: Boolean
)

private val CANONICAL_COLOR_ORDER = listOf(
    PlayerColor.RED,
    PlayerColor.GREEN,
    PlayerColor.YELLOW,
    PlayerColor.BLUE
)

private fun colorFor(c: PlayerColor): Color = when (c) {
    PlayerColor.RED -> LudoRed
    PlayerColor.GREEN -> LudoGreen
    PlayerColor.YELLOW -> LudoYellow
    PlayerColor.BLUE -> LudoBlue
}

private fun darkColorFor(c: PlayerColor): Color = when (c) {
    PlayerColor.RED -> Color(0xFFB91C1C)
    PlayerColor.GREEN -> Color(0xFF15803D)
    PlayerColor.YELLOW -> Color(0xFFA16207)
    PlayerColor.BLUE -> Color(0xFF1D4ED8)
}

@Composable
fun LudoBoardCanvas(
    gameState: GameSnapshot?,
    myPlayerId: String,
    onTokenClick: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = "board_pulse")
    val pulse by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(620, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_val"
    )
    val spinAngle by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(2200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ring_spin"
    )

    val isMyMoveTurn = gameState != null &&
        gameState.phase == "WAITING_FOR_MOVE" &&
        gameState.currentTurnPlayerId == myPlayerId

    // Build stable canonical list (never reordered across recompositions!) so state NEVER shuffles.
    val tokenSpecs: List<TokenRenderSpec> = remember(gameState, isMyMoveTurn, myPlayerId) {
        if (gameState == null) return@remember emptyList()

        val flat = mutableListOf<Triple<String, Pair<PlayerColor, Int>, Int>>()
        gameState.players
            .sortedBy { CANONICAL_COLOR_ORDER.indexOf(PlayerColor.fromString(it.color)) }
            .forEach { p ->
                val color = PlayerColor.fromString(p.color)
                p.tokens.sortedBy { it.tokenId }.forEach { t ->
                    flat.add(Triple(p.playerId, color to t.tokenId, t.step))
                }
            }

        val grouped = flat.groupBy { (_, ct, step) ->
            when {
                step < 0 || step >= BoardGeometry.FINISH_STEP -> "UNIQUE_${ct.first}_${ct.second}"
                step < BoardGeometry.HOME_LANE_START_STEP -> {
                    val trackIdx = (BoardGeometry.START_INDEX.getValue(ct.first) + step) % 52
                    "TRACK_$trackIdx"
                }
                else -> "LANE_${ct.first}_$step"
            }
        }

        val offsetByKey = mutableMapOf<String, Triple<Float, Float, Float>>()
        grouped.values.forEach { group ->
            val count = group.size
            group.forEachIndexed { idx, (_, ct, _) ->
                val key = "${ct.first.name}_${ct.second}"
                if (count == 1) {
                    offsetByKey[key] = Triple(0f, 0f, 1f)
                } else {
                    val angle = (2 * PI * idx / count).toFloat()
                    val radius = if (count == 2) 0.17f else 0.21f
                    val sc = if (count >= 4) 0.68f else 0.78f
                    offsetByKey[key] = Triple(cos(angle) * radius, sin(angle) * radius, sc)
                }
            }
        }

        flat.map { (pid, ct, step) ->
            val (color, tokenId) = ct
            val key = "${color.name}_$tokenId"
            val (ox, oy, sc) = offsetByKey[key] ?: Triple(0f, 0f, 1f)
            val selectable = isMyMoveTurn &&
                pid == myPlayerId &&
                gameState.legalTokenIds.contains(tokenId)
            TokenRenderSpec(
                key = key,
                playerId = pid,
                color = color,
                tokenId = tokenId,
                step = step,
                targetGrid = BoardGeometry.tokenGridPoint(color, tokenId, step),
                stackOffsetX = ox,
                stackOffsetY = oy,
                stackScale = sc,
                isSelectable = selectable
            )
        }
    }

    // Per-token persistent animators keyed strictly by token.key (fixes the shuffling bug!).
    // Also tracks displayed step so tokens hop cell-by-cell along their actual board path.
    val posAnimators = remember { mutableMapOf<String, Animatable<Offset, *>>() }
    val hopAnimators = remember { mutableMapOf<String, Animatable<Float, *>>() }
    val activeMoveJobs = remember { mutableMapOf<String, Job>() }
    val displayedSteps = remember { mutableStateMapOf<String, Int>() }
    val renderedPositions = remember { mutableStateMapOf<String, Offset>() }
    val renderedHops = remember { mutableStateMapOf<String, Float>() }

    // Clear caches only if a completely different room/game starts
    val currentRoomKey = gameState?.roomCode.orEmpty()
    LaunchedEffect(currentRoomKey) {
        if (currentRoomKey.isEmpty()) {
            activeMoveJobs.values.forEach { it.cancel() }
            activeMoveJobs.clear()
            posAnimators.clear()
            hopAnimators.clear()
            displayedSteps.clear()
            renderedPositions.clear()
            renderedHops.clear()
        }
    }

    // Animate each token along its exact step path whenever its authoritative step or stack offset changes
    val stepSignature = remember(tokenSpecs) {
        tokenSpecs.map { "${it.key}:${it.step}:${it.stackOffsetX}:${it.stackOffsetY}" }
    }
    LaunchedEffect(stepSignature) {
        tokenSpecs.forEach { spec ->
            val targetOffset = Offset(
                spec.targetGrid.col + spec.stackOffsetX,
                spec.targetGrid.row + spec.stackOffsetY
            )
            val posAnim = posAnimators.getOrPut(spec.key) {
                Animatable(targetOffset, Offset.VectorConverter)
            }
            val hopAnim = hopAnimators.getOrPut(spec.key) {
                Animatable(0f)
            }
            val prevStep = displayedSteps[spec.key]

            if (prevStep == null) {
                // First appearance (e.g. initial load or reconnect): snap immediately to exact cell.
                posAnim.snapTo(targetOffset)
                displayedSteps[spec.key] = spec.step
                renderedPositions[spec.key] = targetOffset
                renderedHops[spec.key] = 0f
            } else if (prevStep == spec.step) {
                // Same cell, only stacking offset changed: quick gentle settle.
                if (posAnim.targetValue != targetOffset) {
                    launch {
                        posAnim.animateTo(
                            targetOffset,
                            animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing)
                        )
                    }
                }
            } else if (prevStep < 0 && spec.step == 0) {
                // Token leaving base yard -> pop onto start square
                displayedSteps[spec.key] = spec.step
                activeMoveJobs[spec.key]?.cancel()
                activeMoveJobs[spec.key] = launch {
                    launch {
                        hopAnim.snapTo(0f)
                        hopAnim.animateTo(1f, tween(130, easing = FastOutSlowInEasing))
                        hopAnim.animateTo(0f, tween(130, easing = FastOutSlowInEasing))
                    }
                    posAnim.animateTo(
                        targetOffset,
                        animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing)
                    )
                }
            } else if (spec.step > prevStep && prevStep >= 0 && (spec.step - prevStep) <= 12) {
                // True step-by-step hop along the board path! Never cuts across the board.
                val startStep = prevStep
                val endStep = spec.step
                displayedSteps[spec.key] = endStep
                activeMoveJobs[spec.key]?.cancel()
                activeMoveJobs[spec.key] = launch {
                    for (s in (startStep + 1)..endStep) {
                        val isFinal = (s == endStep)
                        val pt = if (isFinal) {
                            targetOffset
                        } else {
                            val gp = BoardGeometry.tokenGridPoint(spec.color, spec.tokenId, s)
                            Offset(gp.col, gp.row)
                        }
                        val hopJob = launch {
                            hopAnim.snapTo(0f)
                            hopAnim.animateTo(1f, tween(70, easing = FastOutSlowInEasing))
                            hopAnim.animateTo(0f, tween(75, easing = FastOutSlowInEasing))
                        }
                        posAnim.animateTo(
                            pt,
                            animationSpec = tween(durationMillis = 145, easing = FastOutSlowInEasing)
                        )
                        hopJob.join()
                    }
                }
            } else if (spec.step < 0 && prevStep >= 0) {
                // Captured! Return smoothly back to home base yard along a slightly slower return arc
                displayedSteps[spec.key] = spec.step
                activeMoveJobs[spec.key]?.cancel()
                activeMoveJobs[spec.key] = launch {
                    launch {
                        hopAnim.snapTo(0f)
                        hopAnim.animateTo(1.2f, tween(180, easing = FastOutSlowInEasing))
                        hopAnim.animateTo(0f, tween(180, easing = FastOutSlowInEasing))
                    }
                    posAnim.animateTo(
                        targetOffset,
                        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing)
                    )
                }
            } else {
                // Fallback (e.g., rematch reset or large state jump)
                displayedSteps[spec.key] = spec.step
                activeMoveJobs[spec.key]?.cancel()
                activeMoveJobs[spec.key] = launch {
                    posAnim.animateTo(
                        targetOffset,
                        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing)
                    )
                }
            }
        }
    }

    var lastCellPx by remember { mutableFloatStateOf(1f) }

    // Draw non-selectable tokens first, selectable tokens LAST so they sit cleanly on top
    // (only reordered for drawing, NEVER affecting animator ownership!).
    val drawOrder = remember(tokenSpecs) {
        tokenSpecs.sortedBy { if (it.isSelectable) 1 else 0 }
    }

    Canvas(
        modifier = modifier
            .aspectRatio(1f)
            .shadow(16.dp, RoundedCornerShape(18.dp))
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFFFDFCF8))
            .padding(4.dp)
            .pointerInput(tokenSpecs, isMyMoveTurn) {
                detectTapGestures { tapOffset ->
                    if (!isMyMoveTurn) return@detectTapGestures
                    val cell = lastCellPx
                    if (cell <= 1f) return@detectTapGestures
                    var bestToken: TokenRenderSpec? = null
                    var bestDist = cell * 0.92f
                    tokenSpecs.filter { it.isSelectable }.forEach { tok ->
                        val gridPos = posAnimators[tok.key]?.value
                            ?: Offset(tok.targetGrid.col + tok.stackOffsetX, tok.targetGrid.row + tok.stackOffsetY)
                        val px = Offset(gridPos.x * cell, gridPos.y * cell)
                        val d = hypot(tapOffset.x - px.x, tapOffset.y - px.y)
                        if (d < bestDist) {
                            bestDist = d
                            bestToken = tok
                        }
                    }
                    bestToken?.let { onTokenClick(it.tokenId) }
                }
            }
    ) {
        val cell = size.width / BoardGeometry.GRID_SIZE
        lastCellPx = cell

        // 1. Crisp board background
        drawRect(Color(0xFFFDFCF8))

        // 2. Corner bases (6x6 each)
        drawBaseYard(0, 0, LudoGreen, darkColorFor(PlayerColor.GREEN), cell)
        drawBaseYard(9, 0, LudoYellow, darkColorFor(PlayerColor.YELLOW), cell)
        drawBaseYard(0, 9, LudoRed, darkColorFor(PlayerColor.RED), cell)
        drawBaseYard(9, 9, LudoBlue, darkColorFor(PlayerColor.BLUE), cell)

        // 3. Common track cells
        BoardGeometry.COMMON_TRACK.forEachIndexed { idx, (col, row) ->
            val bg = when (idx) {
                BoardGeometry.START_INDEX[PlayerColor.RED] -> LudoRed.copy(alpha = 0.85f)
                BoardGeometry.START_INDEX[PlayerColor.GREEN] -> LudoGreen.copy(alpha = 0.85f)
                BoardGeometry.START_INDEX[PlayerColor.YELLOW] -> LudoYellow.copy(alpha = 0.85f)
                BoardGeometry.START_INDEX[PlayerColor.BLUE] -> LudoBlue.copy(alpha = 0.85f)
                else -> Color.White
            }
            val topLeft = Offset(col * cell, row * cell)
            drawRect(bg, topLeft, Size(cell, cell))
            drawRect(Color(0xFFCBD5E1), topLeft, Size(cell, cell), style = Stroke(width = cell * 0.04f))

            if (idx in BoardGeometry.STAR_TRACK_INDICES) {
                drawStar(
                    center = Offset((col + 0.5f) * cell, (row + 0.5f) * cell),
                    outerRadius = cell * 0.30f,
                    color = Color(0xFF64748B)
                )
            } else if (idx in BoardGeometry.START_INDEX.values) {
                drawStar(
                    center = Offset((col + 0.5f) * cell, (row + 0.5f) * cell),
                    outerRadius = cell * 0.28f,
                    color = Color.White.copy(alpha = 0.92f)
                )
            }
        }

        // 4. Home lanes
        BoardGeometry.HOME_LANES.forEach { (pColor, cells) ->
            val fill = colorFor(pColor)
            cells.forEach { (col, row) ->
                val topLeft = Offset(col * cell, row * cell)
                drawRect(fill.copy(alpha = 0.92f), topLeft, Size(cell, cell))
                drawRect(Color.White.copy(alpha = 0.65f), topLeft, Size(cell, cell), style = Stroke(width = cell * 0.04f))
            }
        }

        // 5. Center finishing triangles
        drawCenterHome(cell)

        // 6. Active player glowing base outline
        gameState?.currentTurnColor?.let { activeColorStr ->
            val activeColor = PlayerColor.fromString(activeColorStr)
            val (bx, by) = when (activeColor) {
                PlayerColor.GREEN -> 0 to 0
                PlayerColor.YELLOW -> 9 to 0
                PlayerColor.RED -> 0 to 9
                PlayerColor.BLUE -> 9 to 9
            }
            drawRoundRect(
                color = colorFor(activeColor).copy(alpha = 0.45f + pulse * 0.50f),
                topLeft = Offset(bx * cell + cell * 0.06f, by * cell + cell * 0.06f),
                size = Size(cell * 6 - cell * 0.12f, cell * 6 - cell * 0.12f),
                cornerRadius = CornerRadius(cell * 0.4f),
                style = Stroke(width = cell * 0.14f)
            )
            drawRoundRect(
                color = Color.White.copy(alpha = 0.35f + pulse * 0.5f),
                topLeft = Offset(bx * cell + cell * 0.06f, by * cell + cell * 0.06f),
                size = Size(cell * 6 - cell * 0.12f, cell * 6 - cell * 0.12f),
                cornerRadius = CornerRadius(cell * 0.4f),
                style = Stroke(width = cell * 0.05f)
            )
        }

        // 7. Tokens
        drawOrder.forEach { token ->
            val gridOffset = posAnimators[token.key]?.value
                ?: renderedPositions[token.key]
                ?: Offset(token.targetGrid.col + token.stackOffsetX, token.targetGrid.row + token.stackOffsetY)
            val hop = hopAnimators[token.key]?.value ?: renderedHops[token.key] ?: 0f

            val baseRadius = cell * 0.35f * token.stackScale * (1f + hop * 0.24f)
            val bobOffsetY = if (token.isSelectable) -pulse * cell * 0.10f else 0f
            val hopOffsetY = -hop * cell * 0.22f
            val center = Offset(gridOffset.x * cell, gridOffset.y * cell + bobOffsetY + hopOffsetY)

            // Dim non-movable tokens slightly while it's your move turn so legal tokens POP unmistakably!
            val tokenAlpha = if (isMyMoveTurn && !token.isSelectable) 0.52f else 1f

            // High-contrast selectable halo (visible on white, colored, AND yellow squares!)
            if (token.isSelectable) {
                val outerHaloR = baseRadius * (1.38f + pulse * 0.32f)
                // Dark navy contrast backing ring
                drawCircle(
                    color = Color(0xFF0F172A).copy(alpha = 0.85f),
                    radius = outerHaloR,
                    center = center,
                    style = Stroke(width = cell * 0.13f)
                )
                // Bright electric gold/cyan animated ring
                drawCircle(
                    color = Color(0xFFFFD600).copy(alpha = 0.95f),
                    radius = outerHaloR,
                    center = center,
                    style = Stroke(width = cell * 0.075f)
                )
                // Soft glowing aura fill
                drawCircle(
                    color = Color(0xFFFFE57F).copy(alpha = 0.28f + pulse * 0.25f),
                    radius = baseRadius * (1.32f + pulse * 0.20f),
                    center = center
                )
                // Rotating dashed sparkles around the selectable token
                val orbitR = baseRadius * 1.48f
                for (k in 0 until 4) {
                    val ang = Math.toRadians((spinAngle + k * 90f).toDouble())
                    val sx = center.x + (cos(ang) * orbitR).toFloat()
                    val sy = center.y + (sin(ang) * orbitR).toFloat()
                    drawCircle(Color.White, radius = cell * 0.075f, center = Offset(sx, sy))
                }
            }

            // Drop shadow
            drawCircle(
                color = Color.Black.copy(alpha = (0.32f * tokenAlpha)),
                radius = baseRadius * (0.98f - hop * 0.12f),
                center = Offset(gridOffset.x * cell, gridOffset.y * cell + cell * 0.08f)
            )
            // Dark crisp outer rim so even yellow tokens stand out on white squares
            drawCircle(
                color = Color(0xFF0F172A).copy(alpha = tokenAlpha),
                radius = baseRadius * 1.07f,
                center = center
            )
            // White metallic rim
            drawCircle(
                color = Color.White.copy(alpha = tokenAlpha),
                radius = baseRadius,
                center = center
            )
            // Glossy token body
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(colorFor(token.color).copy(alpha = tokenAlpha), darkColorFor(token.color).copy(alpha = tokenAlpha)),
                    center = center - Offset(baseRadius * 0.26f, baseRadius * 0.26f),
                    radius = baseRadius * 1.25f
                ),
                radius = baseRadius * 0.80f,
                center = center
            )
            // Specular highlight
            drawCircle(
                color = Color.White.copy(alpha = 0.50f * tokenAlpha),
                radius = baseRadius * 0.28f,
                center = center - Offset(baseRadius * 0.20f, baseRadius * 0.22f)
            )

            // Bouncing downward arrow above every movable token!
            if (token.isSelectable) {
                val tipY = center.y - baseRadius * 1.32f - pulse * cell * 0.16f
                val arrowH = cell * 0.30f
                val arrowW = cell * 0.24f
                val arrowPath = Path().apply {
                    moveTo(center.x, tipY)
                    lineTo(center.x - arrowW, tipY - arrowH)
                    lineTo(center.x + arrowW, tipY - arrowH)
                    close()
                }
                drawPath(arrowPath, color = Color(0xFF0F172A), style = Stroke(width = cell * 0.10f))
                drawPath(arrowPath, color = Color(0xFFFFD600))
            }
        }
    }
}

private fun DrawScope.drawBaseYard(
    startCol: Int,
    startRow: Int,
    color: Color,
    darkColor: Color,
    cell: Float
) {
    val origin = Offset(startCol * cell, startRow * cell)
    val yardSize = cell * 6f
    drawRect(
        brush = Brush.linearGradient(
            colors = listOf(color, darkColor),
            start = origin,
            end = origin + Offset(yardSize, yardSize)
        ),
        topLeft = origin,
        size = Size(yardSize, yardSize)
    )
    val pad = cell * 0.95f
    drawRoundRect(
        color = Color(0xFFFDFCF8),
        topLeft = origin + Offset(pad, pad),
        size = Size(yardSize - pad * 2, yardSize - pad * 2),
        cornerRadius = CornerRadius(cell * 0.55f)
    )
    val slots = listOf(
        1.85f to 1.85f, 4.15f to 1.85f,
        1.85f to 4.15f, 4.15f to 4.15f
    )
    slots.forEach { (cx, cy) ->
        val c = Offset((startCol + cx) * cell, (startRow + cy) * cell)
        drawCircle(color.copy(alpha = 0.22f), cell * 0.62f, c)
        drawCircle(color, cell * 0.50f, c, style = Stroke(width = cell * 0.08f))
    }
}

private fun DrawScope.drawCenterHome(cell: Float) {
    val left = 6f * cell
    val top = 6f * cell
    val right = 9f * cell
    val bottom = 9f * cell
    val cx = 7.5f * cell
    val cy = 7.5f * cell

    fun tri(p1: Offset, p2: Offset, color: Color) {
        val path = Path().apply {
            moveTo(cx, cy)
            lineTo(p1.x, p1.y)
            lineTo(p2.x, p2.y)
            close()
        }
        drawPath(path, color)
        drawPath(path, Color.White, style = Stroke(width = cell * 0.04f))
    }

    tri(Offset(left, top), Offset(right, top), LudoYellow)
    tri(Offset(right, top), Offset(right, bottom), LudoBlue)
    tri(Offset(right, bottom), Offset(left, bottom), LudoRed)
    tri(Offset(left, bottom), Offset(left, top), LudoGreen)

    drawCircle(Color.White, cell * 0.34f, Offset(cx, cy))
    drawStar(Offset(cx, cy), cell * 0.24f, Color(0xFFF59E0B))
}

private fun DrawScope.drawStar(center: Offset, outerRadius: Float, color: Color) {
    val innerRadius = outerRadius * 0.44f
    val path = Path()
    for (i in 0 until 10) {
        val r = if (i % 2 == 0) outerRadius else innerRadius
        val angle = (-PI / 2.0 + i * PI / 5.0).toFloat()
        val x = center.x + cos(angle) * r
        val y = center.y + sin(angle) * r
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    drawPath(path, color)
}
