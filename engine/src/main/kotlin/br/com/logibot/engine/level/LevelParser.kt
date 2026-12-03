package br.com.logibot.engine.level

import br.com.logibot.engine.Direction
import br.com.logibot.engine.Engine
import br.com.logibot.engine.Pos
import br.com.logibot.engine.metrics.BrainMetrics
import br.com.logibot.engine.program.CommandType
import br.com.logibot.engine.program.Concept
import br.com.logibot.engine.program.Program
import br.com.logibot.engine.program.ProgramFormatException
import br.com.logibot.engine.program.ProgramJson
import br.com.logibot.engine.world.Door
import br.com.logibot.engine.world.Gate
import br.com.logibot.engine.world.GateOp
import br.com.logibot.engine.world.Grid
import br.com.logibot.engine.world.Lamp
import br.com.logibot.engine.world.Lever
import br.com.logibot.engine.world.MachinePhase
import br.com.logibot.engine.world.Pipe
import br.com.logibot.engine.world.Receiver
import br.com.logibot.engine.world.Tank
import br.com.logibot.engine.world.Valve
import br.com.logibot.engine.world.Robot
import br.com.logibot.engine.world.Sphere
import br.com.logibot.engine.world.SphereColor
import br.com.logibot.engine.world.Tile
import br.com.logibot.engine.world.World
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import java.security.MessageDigest

class LevelFormatException(val levelId: String?, val errors: List<String>) :
    IllegalArgumentException("Fase ${levelId ?: "?"} inválida:\n- " + errors.joinToString("\n- "))

@Serializable
internal class TextDto(val pt: String, val en: String)

@Serializable
internal class GridDto(val w: Int, val h: Int, val tiles: List<String>)

@Serializable
internal class EntityDto(
    val type: String,
    val x: Int? = null,
    val y: Int? = null,
    val dir: String? = null,
    val color: String? = null,
    val id: String? = null,
    val on: Boolean = false,
    val open: Boolean = false,
    val op: String? = null,
    val inputs: List<String> = emptyList(),
    val input: String? = null,
    val valve: String? = null,
    val pipe: String? = null,
    val path: List<List<Int>> = emptyList(),
)

@Serializable
internal class GoalDto(val allActive: List<String> = emptyList(), val deliverAll: Boolean = false)

@Serializable
internal class PredictDto(val enabled: Boolean = false, val mode: String? = null, val target: String? = null)

@Serializable
internal class HintsDto(val pt: List<String> = emptyList(), val en: List<String> = emptyList())

@Serializable
internal class LevelDto(
    val schema: Int,
    val id: String,
    val chapter: Int,
    val order: Int,
    val title: TextDto,
    val teaches: List<String> = emptyList(),
    val grid: GridDto,
    val entities: List<EntityDto>,
    val goal: GoalDto,
    val allowedCommands: List<String>,
    val memorySlots: Int,
    val parSlots: Int,
    val parTicks: Int,
    val energyBudget: Int? = null,
    val predict: PredictDto = PredictDto(),
    val referenceSolution: JsonElement,
    val hints: HintsDto,
    val story: TextDto? = null,
)

/** Carregador + validador do JSON de fase (schema 1). Junta todos os erros antes de falhar. */
object LevelParser {
    const val HINTS_PER_LANGUAGE = 3
    private val ID_REGEX = Regex("[a-z0-9][a-z0-9-]*")
    private val json = Json { ignoreUnknownKeys = false }

    fun parse(text: String): Level {
        val dto = try {
            json.decodeFromString(LevelDto.serializer(), text)
        } catch (e: SerializationException) {
            throw LevelFormatException(null, listOf("JSON inválido: ${e.message}"))
        } catch (e: IllegalArgumentException) {
            throw LevelFormatException(null, listOf("JSON inválido: ${e.message}"))
        }
        return build(dto)
    }

    private fun build(dto: LevelDto): Level {
        val errors = mutableListOf<String>()
        fun err(m: String) { errors += m }

        if (dto.schema != Engine.LEVEL_SCHEMA_VERSION) err("schema ${dto.schema} não suportado (esperado ${Engine.LEVEL_SCHEMA_VERSION})")
        if (!ID_REGEX.matches(dto.id)) err("id '${dto.id}' inválido (use minúsculas, dígitos e '-')")
        if (dto.chapter < 1) err("chapter deve ser >= 1")
        if (dto.order < 1) err("order deve ser >= 1")

        // Grid
        var grid: Grid? = null
        when {
            dto.grid.tiles.size != dto.grid.h -> err("grid.h=${dto.grid.h}, mas há ${dto.grid.tiles.size} linhas em tiles")
            dto.grid.tiles.any { it.length != dto.grid.w } -> err("todas as linhas de tiles devem ter grid.w=${dto.grid.w} colunas")
            else -> try { grid = Grid.parse(dto.grid.tiles) } catch (e: IllegalArgumentException) { err("grid: ${e.message}") }
        }

        // Comandos
        val allowed = LinkedHashSet<CommandType>()
        for (c in dto.allowedCommands) {
            val t = CommandType.fromJson(c)
            when {
                t == null -> err("allowedCommands: comando desconhecido '$c'")
                !allowed.add(t) -> err("allowedCommands: '$c' repetido")
            }
        }

        // Entidades
        val robots = mutableListOf<Robot>()
        val spheres = mutableListOf<Sphere>()
        val receivers = mutableListOf<Receiver>()
        val levers = mutableListOf<Lever>()
        val valves = mutableListOf<Valve>()
        val pipes = mutableListOf<Pipe>()
        val tanks = mutableListOf<Tank>()
        val gates = mutableListOf<Gate>()
        val doors = mutableListOf<Door>()
        val lamps = mutableListOf<Lamp>()
        val ids = HashSet<String>()
        if (grid != null) {
            val occupied = HashMap<Pos, String>()
            dto.entities.forEachIndexed { i, e ->
                val where = "entities[$i] (${e.type}${e.id?.let { " $it" } ?: ""})"
                fun needId(): String? {
                    val id = e.id
                    return when {
                        id.isNullOrBlank() -> { err("$where: precisa de \"id\""); null }
                        !ids.add(id) -> { err("$where: id '$id' repetido"); null }
                        else -> id
                    }
                }
                if (e.type == "pipe") {
                    val id = needId() ?: return@forEachIndexed
                    val cells = e.path.mapNotNull { c -> if (c.size == 2) Pos(c[0], c[1]) else null }
                    val valve = e.valve
                    when {
                        cells.size != e.path.size || cells.isEmpty() -> err("$where: \"path\" deve ser uma lista não vazia de [x,y]")
                        cells.any { !grid.inBounds(it) } -> err("$where: célula do cano fora do grid")
                        cells.zipWithNext().any { (a, b) -> kotlin.math.abs(a.x - b.x) + kotlin.math.abs(a.y - b.y) != 1 } ->
                            err("$where: células do cano devem ser vizinhas em sequência")
                        valve == null -> err("$where: cano precisa de \"valve\"")
                        else -> pipes += Pipe(id, valve, cells)
                    }
                    return@forEachIndexed
                }
                val ex = e.x
                val ey = e.y
                if (ex == null || ey == null) { err("$where: precisa de x e y"); return@forEachIndexed }
                val p = Pos(ex, ey)
                if (!grid.inBounds(p)) { err("$where: fora do grid"); return@forEachIndexed }
                occupied[p]?.let { err("$where: tile ($ex,$ey) já ocupado por $it") }
                occupied[p] = e.type
                val tile = grid[p]
                fun needFloor() { if (tile != Tile.FLOOR) err("$where: deve estar em chão '.'") }
                when (e.type) {
                    "android" -> {
                        needFloor()
                        val dir = runCatching { Direction.fromCode(e.dir ?: "") }.getOrNull()
                        if (dir == null) err("$where: \"dir\" deve ser N, E, S ou W") else robots += Robot(p, dir)
                    }
                    "sphere" -> {
                        if (tile != Tile.FLOOR && !tile.isRail) err("$where: esfera deve estar em chão ou trilho")
                        val color = SphereColor.fromJson(e.color)
                        if (color == null) err("$where: cor '${e.color}' inválida")
                        spheres += Sphere(spheres.size, p, color ?: SphereColor.NONE)
                    }
                    "receiver" -> {
                        needFloor()
                        val color = e.color?.let { SphereColor.fromJson(it) ?: run { err("$where: cor '${e.color}' inválida"); null } }
                        needId()?.let { receivers += Receiver(it, p, color = color?.takeIf { c -> c != SphereColor.NONE }) }
                    }
                    "lever" -> { needFloor(); needId()?.let { levers += Lever(it, p, e.on) } }
                    "valve" -> { needFloor(); needId()?.let { valves += Valve(it, p, e.open) } }
                    "tank" -> {
                        needFloor()
                        val pipe = e.pipe
                        if (pipe == null) err("$where: tanque precisa de \"pipe\"")
                        needId()?.let { if (pipe != null) tanks += Tank(it, p, pipe) }
                    }
                    "gate" -> {
                        needFloor()
                        val op = GateOp.entries.firstOrNull { it.name == e.op?.uppercase() }
                        when {
                            op == null -> err("$where: \"op\" deve ser AND, OR ou NOT")
                            op == GateOp.NOT && e.inputs.size != 1 -> err("$where: NOT tem exatamente 1 entrada")
                            op != GateOp.NOT && e.inputs.size < 2 -> err("$where: ${op.name} precisa de 2+ entradas")
                        }
                        needId()?.let { if (op != null) gates += Gate(it, p, op, e.inputs) }
                    }
                    "door" -> {
                        needFloor()
                        val input = e.input
                        if (input == null) err("$where: porta precisa de \"input\"")
                        needId()?.let { if (input != null) doors += Door(it, p, input) }
                    }
                    "lamp" -> {
                        needFloor()
                        val input = e.input
                        if (input == null) err("$where: lâmpada precisa de \"input\"")
                        needId()?.let { if (input != null) lamps += Lamp(it, p, input) }
                    }
                    else -> err("$where: tipo de entidade desconhecido")
                }
            }
            if (robots.size != 1) err("a v1 exige exatamente 1 android (há ${robots.size})")

            // Ligações: entradas apontam para sinais existentes e não formam ciclos
            val signalIds = levers.map { it.id } + receivers.map { it.id } + tanks.map { it.id } + gates.map { it.id }
            for (g in gates) g.inputs.filter { it !in signalIds }
                .forEach { err("porta lógica ${g.id}: entrada '$it' não é um sinal (alavanca, receptor, tanque ou porta lógica)") }
            for (d in doors) if (d.input !in signalIds) err("porta ${d.id}: entrada '${d.input}' não é um sinal")
            for (l in lamps) if (l.input !in signalIds) err("lâmpada ${l.id}: entrada '${l.input}' não é um sinal")
            for (pp in pipes) if (valves.none { it.id == pp.valve }) err("cano ${pp.id}: válvula '${pp.valve}' não existe")
            for (t in tanks) if (pipes.none { it.id == t.pipe }) err("tanque ${t.id}: cano '${t.pipe}' não existe")
            fun cyclic(id: String, path: Set<String>): Boolean {
                if (id in path) return true
                val g = gates.firstOrNull { it.id == id } ?: return false
                return g.inputs.any { cyclic(it, path + id) }
            }
            gates.filter { cyclic(it.id, emptySet()) }.forEach { err("porta lógica ${it.id}: ligação em ciclo") }
        }

        // Objetivo
        if (dto.goal.allActive.isEmpty() && !dto.goal.deliverAll) err("goal.allActive não pode ser vazio (ou use deliverAll)")
        if (dto.goal.deliverAll && spheres.isEmpty()) err("goal.deliverAll exige ao menos uma esfera")
        val goalIds = receivers.map { it.id } + lamps.map { it.id } + tanks.map { it.id }
        dto.goal.allActive.filter { it !in goalIds }
            .forEach { err("goal.allActive: '$it' não é receptor, lâmpada nem tanque") }

        // Números
        if (dto.memorySlots < 1) err("memorySlots deve ser >= 1")
        if (dto.parSlots < 1 || dto.parSlots > dto.memorySlots) err("parSlots deve estar em 1..memorySlots")
        if (dto.parTicks < 1) err("parTicks deve ser >= 1")
        val energy = dto.energyBudget ?: BrainMetrics.defaultEnergyBudget(dto.parTicks)
        if (energy < 1) err("energyBudget deve ser >= 1")

        // Solução de referência
        var reference: Program? = null
        try {
            reference = ProgramJson.parse(dto.referenceSolution)
        } catch (e: ProgramFormatException) {
            err("referenceSolution: ${e.message}")
        }
        reference?.commandTypes()?.filter { it !in allowed }?.takeIf { it.isNotEmpty() }
            ?.let { err("referenceSolution usa comandos fora de allowedCommands: ${it.joinToString { c -> c.name }}") }

        // Conceitos ensinados precisam estar disponíveis
        for (c in dto.teaches.mapNotNull(Concept::fromJson)) {
            if (allowed.none { c in it.concepts }) err("teaches '${c.jsonName}' mas nenhum comando desse conceito está em allowedCommands")
        }

        // Prever
        var predict = PredictConfig.DISABLED
        if (dto.predict.enabled) {
            val mode = dto.predict.mode?.let(PredictMode::fromJson)
            if (mode == null) err("predict.mode deve ser sphereFinalTile ou receiversActive")
            if (mode == PredictMode.SPHERE_FINAL_TILE) {
                val idx = dto.predict.target?.removePrefix("sphere:")?.toIntOrNull()
                if (dto.predict.target?.startsWith("sphere:") != true || idx == null || idx !in spheres.indices) {
                    err("predict.target deve ser \"sphere:N\" com N entre 0 e ${spheres.size - 1}")
                }
            }
            predict = PredictConfig(true, mode, dto.predict.target)
        }

        // Dicas
        for ((lang, list) in listOf("pt" to dto.hints.pt, "en" to dto.hints.en)) {
            if (list.size != HINTS_PER_LANGUAGE) err("hints.$lang deve ter $HINTS_PER_LANGUAGE dicas (há ${list.size})")
            if (list.any { it.isBlank() }) err("hints.$lang tem dica vazia")
        }

        if (errors.isNotEmpty() || grid == null || reference == null) throw LevelFormatException(dto.id, errors)

        return Level(
            id = dto.id,
            chapter = dto.chapter,
            order = dto.order,
            title = LocalizedText(dto.title.pt, dto.title.en),
            teaches = dto.teaches,
            initialWorld = MachinePhase.step(
                World(grid, robots.toList(), spheres.toList(), receivers.toList(), levers, valves, pipes, tanks, gates, doors, lamps),
                null,
            ),
            goal = Goal(dto.goal.allActive, dto.goal.deliverAll, spheres.size),
            allowedCommands = allowed,
            memorySlots = dto.memorySlots,
            parSlots = dto.parSlots,
            parTicks = dto.parTicks,
            energyBudget = energy,
            predict = predict,
            referenceSolution = reference,
            hints = Hints(dto.hints.pt, dto.hints.en),
            story = dto.story?.let { LocalizedText(it.pt, it.en) },
        )
    }
}

/** Hash do conteúdo da fase (JSON canônico, ignora espaços). Usado no lock e para invalidar fantasmas. */
object LevelHash {
    fun of(jsonText: String): String {
        val canonical = Json.parseToJsonElement(jsonText).toString()
        val digest = MessageDigest.getInstance("SHA-256").digest(canonical.toByteArray(Charsets.UTF_8))
        return digest.take(8).joinToString("") { "%02x".format(it) }
    }
}
