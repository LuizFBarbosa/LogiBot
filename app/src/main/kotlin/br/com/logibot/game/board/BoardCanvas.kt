package br.com.logibot.game.board

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import br.com.logibot.engine.Direction
import br.com.logibot.engine.Pos
import br.com.logibot.engine.world.Grid
import br.com.logibot.engine.world.GateOp
import br.com.logibot.engine.world.Robot
import br.com.logibot.engine.world.SphereColor
import br.com.logibot.engine.world.SphereStatus
import br.com.logibot.engine.world.Tile
import br.com.logibot.engine.world.World
import br.com.logibot.game.PlannedPath
import kotlin.math.abs
import kotlin.math.min

/** Cores do tabuleiro derivadas do tema (claro/escuro). */
@Immutable
data class BoardColors(
    val floor: Color,
    val floorAlt: Color,
    val floorEdge: Color,
    val wallTop: Color,
    val wallFront: Color,
    val voidColor: Color,
    val voidHatch: Color,
    val rail: Color,
    val railArrow: Color,
    val stop: Color,
    val stopStripe: Color,
    val receiver: Color,
    val receiverActive: Color,
    val sphere: Color,
    val sphereHighlight: Color,
    val robotBody: Color,
    val robotOutline: Color,
    val robotLight: Color,
    val shadow: Color,
    val metal: Color,
    val liquid: Color,
    val wireOn: Color,
    val wireOff: Color,
    val red: Color,
    val blue: Color,
    val green: Color,
    val highlight: Color,
    val good: Color,
    val bad: Color,
    val boardBg: Color = Color(0xFF0E1626),
    val path: Color = Color(0xFF34E1F0),
    val pathLabelText: Color = Color(0xFF0B1220),
)

/**
 * Paleta fixa "fábrica à noite": o tabuleiro é sempre escuro e saturado (tema claro ou escuro no
 * resto do app), com grid bem marcado e cores de destaque vivas.
 */
val NightBoardColors = BoardColors(
    floor = Color(0xFF2F4A6E),
    floorAlt = Color(0xFF34527A),
    floorEdge = Color(0xFF5A82B8),
    wallTop = Color(0xFF262B4D),
    wallFront = Color(0xFF171A33),
    voidColor = Color(0xFF04070D),
    voidHatch = Color(0xFF1A2335),
    rail = Color(0xFF17485A),
    railArrow = Color(0xFF34E1F0),
    stop = Color(0xFFF5B83D),
    stopStripe = Color(0xFF3A2A00),
    receiver = Color(0xFF9AAAC6),
    receiverActive = Color(0xFFFFD34D),
    sphere = Color(0xFFD5DEEE),
    sphereHighlight = Color.White.copy(alpha = 0.85f),
    robotBody = AndroidBotArt.BODY,
    robotOutline = Color(0xFFE8EEF8),
    robotLight = AndroidBotArt.BODY,
    shadow = Color.Black.copy(alpha = 0.4f),
    metal = Color(0xFF8C9AB3),
    liquid = Color(0xFF3FB8FF),
    wireOn = Color(0xFFFFD34D),
    wireOff = Color(0xFF56647D),
    red = Color(0xFFFF5A5F),
    blue = Color(0xFF4C8DFF),
    green = Color(0xFF2FD07A),
    highlight = Color(0xFF34E1F0),
    good = Color(0xFF3DDC84),
    bad = Color(0xFFFF5A5F),
)

@Composable
fun rememberBoardColors(): BoardColors = NightBoardColors

/**
 * Camadas extras sobre o tabuleiro: fantasma (etapa 7), tiles escolhíveis/previsão (etapa 10)
 * e modo daltônico (símbolos maiores e contorno reforçado).
 */
@Immutable
data class BoardOverlay(
    val ghost: Robot? = null,
    val ghostLabel: String = "",
    val selectableTiles: Set<Pos> = emptySet(),
    val markedTile: Pos? = null,
    /** null = só marcado (antes da execução); true/false = previsão certa/errada (✓/✗). */
    val markCorrect: Boolean? = null,
    val colorblind: Boolean = false,
    /** Caminho previsto do programa em edição (casas numeradas pelo passo de chegada). */
    val plan: PlannedPath? = null,
    /** Cabeça do Android acesa (0..1): só quando o objetivo foi cumprido. */
    val headLit: Float = 0f,
)

/** Geometria compartilhada entre o desenho e o toque (qual tile foi tocado). */
object BoardGeometry {
    const val DEPTH_FACTOR = 0.22f

    /** Moldura escura em volta do grid, em células. */
    const val MARGIN = 0.2f

    fun cell(size: Size, grid: Grid): Float =
        min(size.width / (grid.width + 2 * MARGIN), size.height / (grid.height + DEPTH_FACTOR + 2 * MARGIN))

    fun origin(size: Size, grid: Grid): Offset {
        val c = cell(size, grid)
        val ox = (size.width - c * grid.width) / 2f
        val oy = (size.height - c * (grid.height + DEPTH_FACTOR)) / 2f + c * DEPTH_FACTOR
        return Offset(ox, oy)
    }

    fun tileAt(p: Offset, size: Size, grid: Grid): Pos? {
        val c = cell(size, grid)
        val o = origin(size, grid)
        val x = ((p.x - o.x) / c).toInt()
        val y = ((p.y - o.y) / c).toInt()
        return Pos(x, y).takeIf { p.x >= o.x && p.y >= o.y && grid.inBounds(it) }
    }
}

/**
 * Tabuleiro em Canvas, vista 3/4 (pseudo-isométrica): paredes são blocos com face frontal.
 * Interpola entre [from] e [to] conforme [progress] (lido só no desenho: sem recomposição por frame).
 */
@Composable
fun BoardCanvas(
    from: World,
    to: World,
    progress: () -> Float,
    description: String,
    modifier: Modifier = Modifier,
    overlay: BoardOverlay = BoardOverlay(),
    onTileTap: ((Pos) -> Unit)? = null,
    colors: BoardColors = rememberBoardColors(),
) {
    val painter = remember { BoardPainter() }
    val measurer = rememberTextMeasurer(cacheSize = 64)
    val labelStyle = TextStyle(color = colors.robotOutline, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    val tap by rememberUpdatedState(onTileTap)
    val grid = to.grid
    val tapModifier = if (onTileTap == null) Modifier else Modifier.pointerInput(grid) {
        detectTapGestures { off ->
            BoardGeometry.tileAt(off, Size(size.width.toFloat(), size.height.toFloat()), grid)?.let { tap?.invoke(it) }
        }
    }
    Canvas(modifier.then(tapModifier).semantics { contentDescription = description }) {
        painter.draw(this, from, to, progress().coerceIn(0f, 1f), colors, overlay, measurer, labelStyle)
    }
}

/**
 * Versão com estado: anima de um snapshot ao próximo quando o índice muda em ±1
 * (passo a passo / reprodução); saltos do scrubber e "reduzir animações" trocam na hora.
 */
@Composable
fun AnimatedBoard(
    worlds: List<World>?,
    fallback: World,
    index: Int,
    animationMs: Int,
    reduceMotion: Boolean,
    description: String,
    modifier: Modifier = Modifier,
    overlay: BoardOverlay = BoardOverlay(),
    onTileTap: ((Pos) -> Unit)? = null,
) {
    val target = worlds?.getOrNull(index) ?: fallback
    var from by remember { mutableStateOf(target) }
    var lastIndex by remember { mutableStateOf(index) }
    var lastWorlds by remember { mutableStateOf(worlds) }
    val anim = remember { Animatable(1f) }
    LaunchedEffect(worlds, index) {
        val adjacent = worlds != null && worlds === lastWorlds && abs(index - lastIndex) == 1
        if (adjacent && !reduceMotion) {
            from = worlds!![lastIndex]
            anim.snapTo(0f)
            lastIndex = index
            lastWorlds = worlds
            anim.animateTo(1f, tween(animationMs, easing = LinearEasing))
        } else {
            from = target
            lastIndex = index
            lastWorlds = worlds
            anim.snapTo(1f)
        }
    }
    BoardCanvas(
        from = from, to = target, progress = { anim.value }, description = description,
        modifier = modifier, overlay = overlay, onTileTap = onTileTap,
    )
}

/** Desenho do tabuleiro. Reaproveita objetos entre frames (sem alocar Paths no desenho). */
class BoardPainter {
    private val path = Path()
    private val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))

    fun draw(
        scope: DrawScope,
        from: World,
        to: World,
        t: Float,
        c: BoardColors,
        overlay: BoardOverlay = BoardOverlay(),
        measurer: TextMeasurer? = null,
        labelStyle: TextStyle = TextStyle.Default,
    ) = with(scope) {
        val grid = to.grid
        val cols = grid.width
        val rows = grid.height
        val cell = BoardGeometry.cell(size, grid)
        val depth = cell * BoardGeometry.DEPTH_FACTOR
        val o = BoardGeometry.origin(size, grid)
        val ox = o.x
        val oy = o.y

        fun left(x: Float) = ox + x * cell
        fun top(y: Float) = oy + y * cell
        fun center(p: Pos) = Offset(left(p.x.toFloat()) + cell / 2, top(p.y.toFloat()) + cell / 2)

        clipRect {
            // 0) Moldura escura do tabuleiro
            val m = cell * BoardGeometry.MARGIN
            drawRoundRect(
                c.boardBg, Offset(ox - m, oy - depth - m), Size(cols * cell + 2 * m, (rows + BoardGeometry.DEPTH_FACTOR) * cell + 2 * m),
                CornerRadius(cell * 0.3f),
            )
            // 1) Pisos, trilhos, vazios e batentes (todas as linhas)
            for (y in 0 until rows) for (x in 0 until cols) {
                val tile = grid[x, y]
                val l = left(x.toFloat()); val tp = top(y.toFloat())
                when {
                    tile == Tile.WALL -> Unit
                    tile == Tile.VOID -> drawVoid(l, tp, cell, c)
                    else -> {
                        // casa com vão entre as vizinhas: o grid fica nítido
                        val g = cell * 0.045f
                        val fs = Size(cell - 2 * g, cell - 2 * g)
                        drawRoundRect(if ((x + y) % 2 == 0) c.floor else c.floorAlt, Offset(l + g, tp + g), fs, CornerRadius(cell * 0.12f))
                        drawRoundRect(c.floorEdge, Offset(l + g, tp + g), fs, CornerRadius(cell * 0.12f), style = Stroke(cell * 0.025f))
                        if (tile.isRail) drawRail(l, tp, cell, tile.railDirection!!, c)
                        if (tile == Tile.STOP) drawStop(l, tp, cell, c)
                    }
                }
            }

            // 1b) Tiles escolhíveis (Modo Prever): moldura tracejada
            for (p in overlay.selectableTiles) {
                drawRect(
                    c.highlight, Offset(left(p.x.toFloat()) + cell * 0.06f, top(p.y.toFloat()) + cell * 0.06f),
                    Size(cell * 0.88f, cell * 0.88f), style = Stroke(cell * 0.05f, pathEffect = dash),
                )
            }

            // 1c) Fios (sinal ligado = linha cheia grossa; desligado = tracejada fina)
            drawWires(to, c, cell, ::center)

            // 1d) Canos sobre o chão
            for (p in to.pipes) drawPipe(p.cells, p.filled, from.pipe(p.id)?.filled ?: p.filled, t, c, cell, ::center, grid, depth, wallsOnly = false)

            // 1e) Caminho previsto: linha tracejada + número do passo em cada casa
            overlay.plan?.let { drawPlan(it, c, cell, ::center, measurer) }

            // 2) Linha a linha: peças fixas, paredes e entidades (pintor: de cima para baixo)
            val robot = to.robots.firstOrNull()
            val robotFrom = from.robots.firstOrNull() ?: robot
            val rx = if (robot != null && robotFrom != null) lerpF(robotFrom.pos.x.toFloat(), robot.pos.x.toFloat(), t) else 0f
            val ry = if (robot != null && robotFrom != null) lerpF(robotFrom.pos.y.toFloat(), robot.pos.y.toFloat(), t) else 0f

            for (y in 0 until rows) {
                for (r in to.receivers) if (r.pos.y == y) {
                    val wasActive = from.receiver(r.id)?.active ?: r.active
                    val glow = when {
                        r.active && wasActive -> 1f
                        r.active -> t
                        else -> 0f
                    }
                    drawReceiver(left(r.pos.x.toFloat()), top(r.pos.y.toFloat()), cell, glow, r.color, c, overlay.colorblind)
                }
                for (l in to.levers) if (l.pos.y == y) drawLever(center(l.pos), cell, l.on, c)
                for (v in to.valves) if (v.pos.y == y) drawValve(center(v.pos), cell, v.open, c)
                for (tk in to.tanks) if (tk.pos.y == y) {
                    val p = to.pipe(tk.pipe)
                    drawTank(center(tk.pos), cell, if (p == null || p.cells.isEmpty()) 0f else p.filled.toFloat() / p.cells.size, c)
                }
                for (g in to.gates) if (g.pos.y == y) drawGate(center(g.pos), cell, g.op, to.signal(g.id), c)
                for (d in to.doors) if (d.pos.y == y) drawDoor(left(d.pos.x.toFloat()), top(d.pos.y.toFloat()), cell, d.open, c)
                for (k in to.lamps) if (k.pos.y == y) drawLamp(center(k.pos), cell, k.on, c)

                for (x in 0 until cols) if (grid[x, y] == Tile.WALL) drawWall(left(x.toFloat()), top(y.toFloat()), cell, depth, c)
                // canos que passam por cima das paredes desta linha
                for (p in to.pipes) if (p.cells.any { it.y == y && grid[it] == Tile.WALL }) {
                    drawPipe(p.cells.filter { it.y == y }, p.filled, from.pipe(p.id)?.filled ?: p.filled, t, c, cell, ::center, grid, depth, wallsOnly = true, all = p.cells)
                }

                // Esferas no tabuleiro (interpoladas)
                for (i in to.spheres.indices) {
                    val s1 = to.spheres[i]
                    val s0 = from.spheres.getOrNull(i) ?: s1
                    val p0 = s0.pos
                    val p1 = s1.pos
                    val col = s1.color
                    when {
                        s1.status == SphereStatus.CARRIED && s0.status == SphereStatus.ON_BOARD && p0 != null && robot != null -> {
                            if (p0.y == y) drawSphere(lerpF(p0.x.toFloat(), rx, t), lerpF(p0.y.toFloat(), ry, t) - 0.35f * t, cell, 1f, ox, oy, col, c, overlay.colorblind)
                        }
                        s1.status == SphereStatus.ON_BOARD && p1 != null -> {
                            val start = if (s0.status == SphereStatus.ON_BOARD && p0 != null) p0 else robotFrom?.pos ?: p1
                            val lift = if (s0.status == SphereStatus.CARRIED) 0.35f * (1 - t) else 0f
                            val fy = lerpF(start.y.toFloat(), p1.y.toFloat(), t)
                            if (rowOf(fy) == y) drawSphere(lerpF(start.x.toFloat(), p1.x.toFloat(), t), fy - lift, cell, 1f, ox, oy, col, c, overlay.colorblind)
                        }
                        (s1.status == SphereStatus.CONSUMED || s1.status == SphereStatus.FELL) && p1 != null &&
                            (s0.status == SphereStatus.ON_BOARD || s0.status == SphereStatus.CARRIED) -> {
                            val start = p0 ?: robotFrom?.pos ?: p1
                            val fy = lerpF(start.y.toFloat(), p1.y.toFloat(), t)
                            if (rowOf(fy) == y) drawSphere(lerpF(start.x.toFloat(), p1.x.toFloat(), t), fy, cell, 1f - t, ox, oy, col, c, overlay.colorblind)
                        }
                    }
                }

                // Fantasma (Melhor/Referência): contorno tracejado, 40% de opacidade, com rótulo
                val gh = overlay.ghost
                if (gh != null && gh.pos.y == y) {
                    drawGhost(left(gh.pos.x.toFloat()), top(gh.pos.y.toFloat()), cell, gh.dir, c)
                    if (measurer != null && overlay.ghostLabel.isNotEmpty()) {
                        val layout = measurer.measure(overlay.ghostLabel, labelStyle)
                        drawText(
                            layout,
                            topLeft = Offset(left(gh.pos.x.toFloat()) + cell / 2 - layout.size.width / 2f, top(gh.pos.y.toFloat()) - layout.size.height),
                            alpha = 0.85f,
                        )
                    }
                }

                // Android
                if (robot != null && rowOf(ry) == y) {
                    val dirFrom = robotFrom?.dir ?: robot.dir
                    val carried = robot.carrying != null && from.robots.firstOrNull()?.carrying != null
                    val carriedColor = robot.carrying?.let { to.spheres.getOrNull(it)?.color } ?: SphereColor.NONE
                    val moving = robotFrom != null && robotFrom.pos != robot.pos
                    drawRobot(left(rx), top(ry), cell, dirFrom, robot.dir, t, carried, carriedColor, c, overlay.colorblind, overlay.headLit, moving)
                }
            }

            // 3) Previsão marcada: alvo com ✓/✗ quando já se sabe o resultado
            overlay.markedTile?.let { p ->
                val cc = center(p)
                val col = when (overlay.markCorrect) { true -> c.good; false -> c.bad; null -> c.highlight }
                drawCircle(col, cell * 0.42f, cc, style = Stroke(cell * 0.07f))
                drawCircle(col, cell * 0.08f, cc)
                when (overlay.markCorrect) {
                    true -> {
                        path.reset()
                        path.moveTo(cc.x - cell * 0.2f, cc.y); path.lineTo(cc.x - cell * 0.05f, cc.y + cell * 0.15f); path.lineTo(cc.x + cell * 0.22f, cc.y - cell * 0.15f)
                        drawPath(path, col, style = Stroke(cell * 0.08f))
                    }
                    false -> {
                        drawLine(col, Offset(cc.x - cell * 0.18f, cc.y - cell * 0.18f), Offset(cc.x + cell * 0.18f, cc.y + cell * 0.18f), cell * 0.08f)
                        drawLine(col, Offset(cc.x + cell * 0.18f, cc.y - cell * 0.18f), Offset(cc.x - cell * 0.18f, cc.y + cell * 0.18f), cell * 0.08f)
                    }
                    null -> Unit
                }
            }
        }
    }

    private fun rowOf(fy: Float): Int = (fy + 0.5f).toInt()

    private fun lerpF(a: Float, b: Float, t: Float) = a + (b - a) * t

    private fun colorOf(sc: SphereColor?, c: BoardColors): Color? = when (sc) {
        SphereColor.RED -> c.red
        SphereColor.BLUE -> c.blue
        SphereColor.GREEN -> c.green
        else -> null
    }

    /** Símbolo de cada cor (vermelho ■, azul ▲, verde ●): nunca depender só da cor. */
    private fun DrawScope.drawColorSymbol(sc: SphereColor?, cx: Float, cy: Float, r: Float, col: Color, filled: Boolean) {
        val style = if (filled) androidx.compose.ui.graphics.drawscope.Fill else Stroke(r * 0.35f)
        when (sc) {
            SphereColor.RED -> drawRect(col, Offset(cx - r, cy - r), Size(2 * r, 2 * r), style = style)
            SphereColor.BLUE -> {
                path.reset(); path.moveTo(cx, cy - r * 1.1f); path.lineTo(cx + r * 1.1f, cy + r * 0.9f); path.lineTo(cx - r * 1.1f, cy + r * 0.9f); path.close()
                drawPath(path, col, style = style)
            }
            SphereColor.GREEN -> drawCircle(col, r, Offset(cx, cy), style = style)
            else -> Unit
        }
    }

    private fun DrawScope.drawVoid(l: Float, t: Float, cell: Float, c: BoardColors) {
        drawRect(c.voidColor, Offset(l, t), Size(cell, cell))
        // hachura diagonal: o vazio é identificável sem depender de cor
        val step = cell / 4f
        var k = step
        while (k < cell * 2) {
            val x0 = l + k.coerceAtMost(cell); val y0 = t + (k - cell).coerceAtLeast(0f)
            val x1 = l + (k - cell).coerceAtLeast(0f); val y1 = t + k.coerceAtMost(cell)
            drawLine(c.voidHatch, Offset(x0, y0), Offset(x1, y1), strokeWidth = cell * 0.03f)
            k += step
        }
    }

    private fun DrawScope.drawRail(l: Float, t: Float, cell: Float, dir: Direction, c: BoardColors) {
        val inset = cell * 0.18f
        drawRoundRect(c.rail, Offset(l + inset, t + inset), Size(cell - 2 * inset, cell - 2 * inset), CornerRadius(cell * 0.08f))
        val cx = l + cell / 2; val cy = t + cell / 2
        for (k in CHEVRONS) {
            val ax = cx + dir.dx * k * cell; val ay = cy + dir.dy * k * cell
            val tipX = ax + dir.dx * cell * 0.12f; val tipY = ay + dir.dy * cell * 0.12f
            val px = -dir.dy.toFloat(); val py = dir.dx.toFloat()
            path.reset()
            path.moveTo(ax - dir.dx * cell * 0.06f + px * cell * 0.14f, ay - dir.dy * cell * 0.06f + py * cell * 0.14f)
            path.lineTo(tipX, tipY)
            path.lineTo(ax - dir.dx * cell * 0.06f - px * cell * 0.14f, ay - dir.dy * cell * 0.06f - py * cell * 0.14f)
            drawPath(path, c.railArrow, style = Stroke(width = cell * 0.07f))
        }
    }

    private fun DrawScope.drawStop(l: Float, t: Float, cell: Float, c: BoardColors) {
        val inset = cell * 0.2f
        drawRect(c.stop, Offset(l + inset, t + inset), Size(cell - 2 * inset, cell - 2 * inset))
        val s = cell - 2 * inset
        var k = 0f
        while (k < s * 2) {
            drawLine(
                c.stopStripe,
                Offset(l + inset + k.coerceAtMost(s), t + inset + (k - s).coerceAtLeast(0f)),
                Offset(l + inset + (k - s).coerceAtLeast(0f), t + inset + k.coerceAtMost(s)),
                strokeWidth = cell * 0.05f,
            )
            k += s / 3f
        }
    }

    private fun DrawScope.drawWall(l: Float, t: Float, cell: Float, depth: Float, c: BoardColors) {
        val g = cell * 0.03f
        drawRoundRect(c.wallFront, Offset(l + g, t + cell - depth - g), Size(cell - 2 * g, depth + g), CornerRadius(cell * 0.1f))
        drawRoundRect(c.wallTop, Offset(l + g, t - depth + g), Size(cell - 2 * g, cell - g), CornerRadius(cell * 0.1f))
        // brilho na borda de cima: dá volume ao bloco
        drawLine(
            Color.White.copy(alpha = 0.1f), Offset(l + cell * 0.15f, t - depth + g * 2.5f), Offset(l + cell * 0.85f, t - depth + g * 2.5f),
            strokeWidth = cell * 0.04f,
        )
    }

    private fun DrawScope.drawWires(w: World, c: BoardColors, cell: Float, center: (Pos) -> Offset) {
        fun posOf(id: String): Pos? =
            w.levers.firstOrNull { it.id == id }?.pos ?: w.receivers.firstOrNull { it.id == id }?.pos
                ?: w.tanks.firstOrNull { it.id == id }?.pos ?: w.gates.firstOrNull { it.id == id }?.pos
        fun wire(from: String, to: Pos) {
            val a = posOf(from) ?: return
            val on = w.signal(from)
            if (on) drawLine(c.wireOn, center(a), center(to), strokeWidth = cell * 0.07f)
            else drawLine(c.wireOff, center(a), center(to), strokeWidth = cell * 0.035f, pathEffect = dash)
        }
        for (g in w.gates) for (i in g.inputs) wire(i, g.pos)
        for (d in w.doors) wire(d.input, d.pos)
        for (k in w.lamps) wire(k.input, k.pos)
    }

    /** Cano: vazio = contorno; cheio = preenchido com marcas de onda (forma, não só cor). */
    private fun DrawScope.drawPipe(
        cells: List<Pos>, filledTo: Int, filledFrom: Int, t: Float, c: BoardColors, cell: Float,
        center: (Pos) -> Offset, grid: Grid, depth: Float, wallsOnly: Boolean, all: List<Pos> = cells,
    ) {
        val filled = lerpF(filledFrom.toFloat(), filledTo.toFloat(), t)
        for ((i, p) in all.withIndex()) {
            if (p !in cells) continue
            val onWall = grid[p] == Tile.WALL
            if (onWall != wallsOnly) continue
            val lift = if (onWall) depth else 0f
            val cc = center(p) - Offset(0f, lift)
            val r = cell * 0.16f
            val frac = (filled - i).coerceIn(0f, 1f)
            // ligação com a célula anterior
            all.getOrNull(i - 1)?.let { prev ->
                val pc = center(prev) - Offset(0f, if (grid[prev] == Tile.WALL) depth else 0f)
                val mid = Offset((pc.x + cc.x) / 2, (pc.y + cc.y) / 2)
                drawLine(c.metal, mid, cc, strokeWidth = r * 2.2f)
                if (frac > 0f) drawLine(c.liquid, mid, cc, strokeWidth = r * 1.3f)
            }
            all.getOrNull(i + 1)?.let { next ->
                val nc = center(next) - Offset(0f, if (grid[next] == Tile.WALL) depth else 0f)
                val mid = Offset((nc.x + cc.x) / 2, (nc.y + cc.y) / 2)
                drawLine(c.metal, cc, mid, strokeWidth = r * 2.2f)
                if (frac >= 1f) drawLine(c.liquid, cc, mid, strokeWidth = r * 1.3f)
            }
            drawCircle(c.metal, r * 1.2f, cc)
            if (frac > 0f) {
                drawCircle(c.liquid, r * 0.8f * frac.coerceAtLeast(0.4f), cc)
                drawLine(Color.White.copy(alpha = 0.7f), cc + Offset(-r * 0.5f, 0f), cc + Offset(r * 0.5f, 0f), strokeWidth = r * 0.25f)
            } else {
                drawCircle(c.floor, r * 0.7f, cc)
            }
        }
    }

    private fun DrawScope.drawLever(cc: Offset, cell: Float, on: Boolean, c: BoardColors) {
        drawRoundRect(c.metal, Offset(cc.x - cell * 0.28f, cc.y + cell * 0.12f), Size(cell * 0.56f, cell * 0.18f), CornerRadius(cell * 0.05f))
        val tip = Offset(cc.x + (if (on) 0.24f else -0.24f) * cell, cc.y - cell * 0.28f)
        drawLine(c.robotOutline, Offset(cc.x, cc.y + cell * 0.14f), tip, strokeWidth = cell * 0.07f)
        drawCircle(if (on) c.wireOn else c.metal, cell * 0.1f, tip)
        drawCircle(c.robotOutline, cell * 0.1f, tip, style = Stroke(cell * 0.03f))
    }

    private fun DrawScope.drawValve(cc: Offset, cell: Float, open: Boolean, c: BoardColors) {
        val r = cell * 0.3f
        drawCircle(c.metal, r, cc, style = Stroke(cell * 0.07f))
        rotate(if (open) 45f else 0f, cc) {
            drawLine(c.metal, Offset(cc.x - r, cc.y), Offset(cc.x + r, cc.y), strokeWidth = cell * 0.06f)
            drawLine(c.metal, Offset(cc.x, cc.y - r), Offset(cc.x, cc.y + r), strokeWidth = cell * 0.06f)
        }
        drawCircle(if (open) c.liquid else c.metal, cell * 0.09f, cc)
    }

    private fun DrawScope.drawTank(cc: Offset, cell: Float, frac: Float, c: BoardColors) {
        val w = cell * 0.6f; val h = cell * 0.7f
        val tl = Offset(cc.x - w / 2, cc.y - h / 2)
        drawRoundRect(c.floorEdge, tl, Size(w, h), CornerRadius(cell * 0.08f))
        val fh = h * frac
        if (fh > 0f) drawRoundRect(c.liquid, Offset(tl.x, tl.y + h - fh), Size(w, fh), CornerRadius(cell * 0.06f))
        drawRoundRect(c.metal, tl, Size(w, h), CornerRadius(cell * 0.08f), style = Stroke(cell * 0.05f))
        if (frac >= 1f) drawLine(Color.White, Offset(tl.x + w * 0.2f, tl.y + h * 0.3f), Offset(tl.x + w * 0.8f, tl.y + h * 0.3f), strokeWidth = cell * 0.04f)
    }

    /** Símbolos clássicos: AND = "D", OR = escudo, NOT = triângulo com bolinha. Saída ligada = preenchido. */
    private fun DrawScope.drawGate(cc: Offset, cell: Float, op: GateOp, on: Boolean, c: BoardColors) {
        val s = cell * 0.3f
        path.reset()
        when (op) {
            GateOp.AND -> {
                path.moveTo(cc.x - s, cc.y - s); path.lineTo(cc.x, cc.y - s)
                path.quadraticTo(cc.x + s * 1.3f, cc.y, cc.x, cc.y + s); path.lineTo(cc.x - s, cc.y + s); path.close()
            }
            GateOp.OR -> {
                path.moveTo(cc.x - s, cc.y - s); path.quadraticTo(cc.x + s * 0.6f, cc.y - s, cc.x + s, cc.y)
                path.quadraticTo(cc.x + s * 0.6f, cc.y + s, cc.x - s, cc.y + s); path.quadraticTo(cc.x - s * 0.4f, cc.y, cc.x - s, cc.y - s); path.close()
            }
            GateOp.NOT -> {
                path.moveTo(cc.x - s, cc.y - s); path.lineTo(cc.x + s * 0.6f, cc.y); path.lineTo(cc.x - s, cc.y + s); path.close()
            }
        }
        drawPath(path, if (on) c.wireOn else c.floor)
        drawPath(path, c.robotOutline, style = Stroke(cell * 0.05f))
        if (op == GateOp.NOT) drawCircle(c.robotOutline, s * 0.22f, Offset(cc.x + s * 0.85f, cc.y), style = Stroke(cell * 0.04f))
    }

    private fun DrawScope.drawDoor(l: Float, t: Float, cell: Float, open: Boolean, c: BoardColors) {
        val inset = cell * 0.08f
        drawRect(c.metal, Offset(l + inset, t + inset), Size(cell - 2 * inset, cell - 2 * inset), style = Stroke(cell * 0.07f))
        if (!open) {
            for (k in 1..3) {
                val x = l + inset + (cell - 2 * inset) * k / 4f
                drawLine(c.metal, Offset(x, t + inset), Offset(x, t + cell - inset), strokeWidth = cell * 0.08f)
            }
        }
    }

    private fun DrawScope.drawLamp(cc: Offset, cell: Float, on: Boolean, c: BoardColors) {
        val r = cell * 0.22f
        if (on) {
            drawCircle(c.receiverActive.copy(alpha = 0.3f), r * 2f, cc)
            for (k in 0 until 8) {
                val a = Math.toRadians(k * 45.0)
                val dx = kotlin.math.cos(a).toFloat(); val dy = kotlin.math.sin(a).toFloat()
                drawLine(c.receiverActive, Offset(cc.x + dx * r * 1.3f, cc.y + dy * r * 1.3f), Offset(cc.x + dx * r * 1.8f, cc.y + dy * r * 1.8f), cell * 0.05f)
            }
            drawCircle(c.receiverActive, r, cc)
        } else {
            drawCircle(c.receiver, r, cc, style = Stroke(cell * 0.06f))
        }
    }

    private fun DrawScope.drawReceiver(l: Float, t: Float, cell: Float, glow: Float, color: SphereColor?, c: BoardColors, colorblind: Boolean) {
        val cx = l + cell / 2; val cy = t + cell / 2
        val tint = colorOf(color, c)
        if (glow > 0f) drawCircle((tint ?: c.receiverActive).copy(alpha = 0.35f * glow), radius = cell * 0.48f, center = Offset(cx, cy))
        drawCircle(lerp(tint ?: c.receiver, c.receiverActive, if (tint == null) glow else 0f), radius = cell * 0.34f, center = Offset(cx, cy), style = Stroke(cell * if (colorblind) 0.1f else 0.07f))
        if (tint != null) {
            drawColorSymbol(color, cx, cy, cell * (if (colorblind) 0.15f else 0.12f), tint, filled = glow > 0f)
            return
        }
        path.reset()
        val r = cell * 0.17f
        path.moveTo(cx, cy - r); path.lineTo(cx + r, cy); path.lineTo(cx, cy + r); path.lineTo(cx - r, cy); path.close()
        if (glow > 0f) {
            drawPath(path, c.receiverActive.copy(alpha = glow))
            path.reset()
            path.moveTo(cx - r * 0.55f, cy); path.lineTo(cx - r * 0.1f, cy + r * 0.45f); path.lineTo(cx + r * 0.6f, cy - r * 0.45f)
            drawPath(path, c.floor.copy(alpha = glow), style = Stroke(cell * 0.05f))
        } else {
            drawPath(path, c.receiver, style = Stroke(cell * 0.05f))
        }
    }

    private fun DrawScope.drawSphere(fx: Float, fy: Float, cell: Float, scale: Float, ox: Float, oy: Float, color: SphereColor, c: BoardColors, colorblind: Boolean) {
        if (scale <= 0.01f) return
        val cx = ox + fx * cell + cell / 2
        val cy = oy + fy * cell + cell / 2
        val r = cell * 0.26f * scale
        drawOval(c.shadow, Offset(cx - r, cy + r * 0.6f), Size(2 * r, r * 0.7f))
        val body = colorOf(color, c) ?: c.sphere
        drawCircle(body, radius = r, center = Offset(cx, cy - r * 0.2f))
        drawCircle(c.sphereHighlight, radius = r * 0.3f, center = Offset(cx - r * 0.35f, cy - r * 0.55f))
        if (color != SphereColor.NONE) drawColorSymbol(color, cx, cy - r * 0.15f, r * (if (colorblind) 0.5f else 0.38f), Color.White, filled = true)
    }

    private fun DrawScope.drawGhost(l: Float, t: Float, cell: Float, dir: Direction, c: BoardColors) {
        val cx = l + cell / 2; val cy = t + cell / 2
        val w = cell * 0.62f; val h = cell * 0.56f
        val top = cy - h * 0.62f
        drawRoundRect(c.robotBody.copy(alpha = 0.4f), Offset(cx - w / 2, top), Size(w, h), CornerRadius(w * 0.22f))
        drawRoundRect(c.robotOutline.copy(alpha = 0.7f), Offset(cx - w / 2, top), Size(w, h), CornerRadius(w * 0.22f), style = Stroke(cell * 0.04f, pathEffect = dash))
        val bx = cx + dir.dx * cell * 0.42f; val by = cy - h * 0.1f + dir.dy * cell * 0.36f
        drawCircle(c.robotOutline.copy(alpha = 0.6f), cell * 0.06f, Offset(bx, by))
    }

    private fun DrawScope.drawRobot(
        l: Float, t: Float, cell: Float, d0: Direction, d1: Direction, p: Float, carrying: Boolean,
        carriedColor: SphereColor, c: BoardColors, colorblind: Boolean, headLit: Float, moving: Boolean,
    ) {
        val cx = l + cell / 2; val cy = t + cell / 2
        val a0 = angleOf(d0); var a1 = angleOf(d1)
        if (a1 - a0 > 180f) a1 -= 360f
        if (a0 - a1 > 180f) a1 += 360f
        val ang = Math.toRadians((a0 + (a1 - a0) * p).toDouble())
        val dx = kotlin.math.cos(ang).toFloat(); val dy = kotlin.math.sin(ang).toFloat()

        val u = cell * 0.44f
        val feet = Offset(cx, cy + cell * 0.3f)
        drawOval(c.shadow, Offset(cx - u * 0.75f, feet.y - u * 0.12f), Size(u * 1.5f, u * 0.3f))
        // seta no chão para onde está virado; virado para cima ela fica por cima do robô
        val arrowOnTop = dy < -0.5f
        if (!arrowOnTop) drawFacingArrow(cx, cy, dx, dy, cell, c)
        val bob = if (moving) kotlin.math.sin(p * Math.PI).toFloat() * cell * 0.06f else 0f
        with(AndroidBotArt) {
            drawAndroidBot(botPath, feet, u, headLit, lookX = dx, lookY = dy, back = dy < -0.7f, bob = bob)
        }
        if (arrowOnTop) drawFacingArrow(cx, cy, dx, dy, cell, c)
        if (carrying) {
            val r = cell * 0.17f
            val sc = Offset(cx, feet.y - u * 0.62f - bob)
            drawCircle(colorOf(carriedColor, c) ?: c.sphere, radius = r, center = sc)
            drawCircle(c.sphereHighlight, radius = r * 0.3f, center = Offset(sc.x - r * 0.35f, sc.y - r * 0.35f))
            if (carriedColor != SphereColor.NONE) drawColorSymbol(carriedColor, sc.x, sc.y, r * (if (colorblind) 0.5f else 0.38f), Color.White, filled = true)
        }
    }

    private fun DrawScope.drawFacingArrow(cx: Float, cy: Float, dx: Float, dy: Float, cell: Float, c: BoardColors) {
        val ax = cx + dx * cell * 0.4f; val ay = cy + dy * cell * 0.4f
        val px = -dy; val py = dx
        path.reset()
        path.moveTo(ax + dx * cell * 0.1f, ay + dy * cell * 0.1f)
        path.lineTo(ax - dx * cell * 0.04f + px * cell * 0.13f, ay - dy * cell * 0.04f + py * cell * 0.13f)
        path.lineTo(ax - dx * cell * 0.04f - px * cell * 0.13f, ay - dy * cell * 0.04f - py * cell * 0.13f)
        path.close()
        drawPath(path, c.highlight)
    }

    /** Caminho previsto: linha tracejada pelas casas e um selo com o passo de chegada em cada uma. */
    private fun DrawScope.drawPlan(plan: PlannedPath, c: BoardColors, cell: Float, center: (Pos) -> Offset, measurer: TextMeasurer?) {
        if (plan.stops.isEmpty() && !plan.failed) return
        path.reset()
        val s0 = center(plan.start)
        path.moveTo(s0.x, s0.y)
        for (st in plan.stops) {
            val p = center(st.pos)
            path.lineTo(p.x, p.y)
        }
        drawPath(
            path, c.path.copy(alpha = 0.6f),
            style = Stroke(cell * 0.07f, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = planDash(cell)),
        )
        val visits = HashMap<Pos, Int>()
        val style = TextStyle(color = c.pathLabelText, fontSize = (cell * 0.2f).toSp(), fontWeight = FontWeight.Bold)
        // Selos só onde importa: curvas, retornos e a chegada final (ou em todas, se o caminho é curto).
        val all = plan.stops.size <= SHORT_PATH
        for ((i, st) in plan.stops.withIndex()) {
            val prev = if (i == 0) plan.start else plan.stops[i - 1].pos
            val next = plan.stops.getOrNull(i + 1)?.pos
            val turn = next != null && (next.x - st.pos.x != st.pos.x - prev.x || next.y - st.pos.y != st.pos.y - prev.y)
            if (!all && !turn && next != null) continue
            val k = visits.getOrDefault(st.pos, 0)
            visits[st.pos] = k + 1
            val off = LABEL_SLOTS[k % LABEL_SLOTS.size]
            val lc = center(st.pos) + Offset(off.x * cell, off.y * cell)
            drawCircle(c.path, cell * 0.15f, lc)
            if (measurer != null) {
                val layout = measurer.measure(st.step.toString(), style)
                drawText(layout, topLeft = Offset(lc.x - layout.size.width / 2f, lc.y - layout.size.height / 2f))
            }
        }
        if (plan.failed) {
            val end = plan.stops.lastOrNull()?.pos ?: plan.start
            val xc = center(end) + Offset(cell * 0.3f, -cell * 0.3f)
            val r = cell * 0.15f
            drawCircle(c.bad, r, xc)
            drawLine(Color.White, Offset(xc.x - r * 0.5f, xc.y - r * 0.5f), Offset(xc.x + r * 0.5f, xc.y + r * 0.5f), cell * 0.04f)
            drawLine(Color.White, Offset(xc.x + r * 0.5f, xc.y - r * 0.5f), Offset(xc.x - r * 0.5f, xc.y + r * 0.5f), cell * 0.04f)
        }
    }

    private val botPath = Path()
    private var dashCell = -1f
    private var dashEffect: PathEffect? = null

    private fun planDash(cell: Float): PathEffect {
        val cached = dashEffect
        if (cell == dashCell && cached != null) return cached
        dashCell = cell
        return PathEffect.dashPathEffect(floatArrayOf(cell * 0.14f, cell * 0.12f)).also { dashEffect = it }
    }

    private companion object {
        val CHEVRONS = floatArrayOf(-0.14f, 0.12f)

        /** Até quantas casas o caminho é numerado inteiro. */
        const val SHORT_PATH = 6

        /** Onde fica o selo do passo dentro da casa (1ª, 2ª, 3ª e 4ª visita). */
        val LABEL_SLOTS = listOf(Offset(0.27f, 0.27f), Offset(-0.27f, 0.27f), Offset(-0.27f, -0.27f), Offset(0.27f, -0.27f))
    }

    private fun angleOf(d: Direction): Float = when (d) {
        Direction.E -> 0f
        Direction.S -> 90f
        Direction.W -> 180f
        Direction.N -> 270f
    }
}

/** Posição em linguagem natural (linha/coluna começando em 1) para TalkBack. */
fun Pos.humanRowCol(): Pair<Int, Int> = (y + 1) to (x + 1)
