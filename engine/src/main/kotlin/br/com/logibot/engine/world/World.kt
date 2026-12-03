package br.com.logibot.engine.world

import br.com.logibot.engine.Direction
import br.com.logibot.engine.Pos

enum class SphereColor(private val jsonNames: Set<String>) {
    NONE(setOf("none", "nenhuma")),
    BLUE(setOf("blue", "azul")),
    RED(setOf("red", "vermelho", "vermelha")),
    GREEN(setOf("green", "verde"));

    companion object {
        fun fromJson(s: String?): SphereColor? =
            if (s == null) NONE else entries.firstOrNull { s.trim().lowercase() in it.jsonNames }
    }
}

enum class SphereStatus { ON_BOARD, CARRIED, CONSUMED, FELL }

/**
 * Esfera. [index] é a ordem entre as esferas em `entities` (alvo "sphere:N" e ordem de
 * processamento nos trilhos). Esferas consumidas/caídas continuam na lista (índices estáveis)
 * com a posição onde terminaram.
 */
data class Sphere(
    val index: Int,
    val pos: Pos?,
    val color: SphereColor = SphereColor.NONE,
    val status: SphereStatus = SphereStatus.ON_BOARD,
)

/**
 * Receptor de luz. Uma vez ativo, fica ativo para sempre (regra A.3). Com [color] definido só aceita
 * esferas daquela cor (Ato 3). Um receptor ativo também é FONTE DE SINAL: é a "célula de energia"
 * (elemento 5) que alimenta portas e lâmpadas.
 */
data class Receiver(val id: String, val pos: Pos, val active: Boolean = false, val color: SphereColor? = null) {
    fun accepts(c: SphereColor): Boolean = color == null || color == c
}

/** Alavanca (Ato 2): ACIONAR alterna; fonte de sinal. */
data class Lever(val id: String, val pos: Pos, val on: Boolean = false)

/** Válvula (Ato 2): ACIONAR abre/fecha; enquanto aberta o líquido avança no cano. */
data class Valve(val id: String, val pos: Pos, val open: Boolean = false)

/** Cano: o líquido avança 1 célula por tick em [cells] enquanto a válvula [valve] está aberta. */
data class Pipe(val id: String, val valve: String, val cells: List<Pos>, val filled: Int = 0) {
    val full: Boolean get() = filled >= cells.size
}

/** Tanque na ponta de um cano: cheio (fonte de sinal) quando o cano enche. */
data class Tank(val id: String, val pos: Pos, val pipe: String)

enum class GateOp { AND, OR, NOT }

/** Porta lógica sobre fios: lê os sinais [inputs] e produz o próprio sinal. */
data class Gate(val id: String, val pos: Pos, val op: GateOp, val inputs: List<String>)

/** Porta física: aberta (caminhável) enquanto o sinal [input] for verdadeiro. */
data class Door(val id: String, val pos: Pos, val input: String, val open: Boolean = false)

/** Lâmpada: acesa enquanto o sinal [input] for verdadeiro (pode ser termo do objetivo). */
data class Lamp(val id: String, val pos: Pos, val input: String, val on: Boolean = false)

/** Android. Na v1 há exatamente um; a lista prepara a v2 (dois Androids em lockstep). */
data class Robot(val pos: Pos, val dir: Direction, val carrying: Int? = null) {
    val front: Pos get() = pos + dir
}

/**
 * Estado completo e imutável do mundo em um tick. O [grid] e as partes estáticas (posições,
 * ligações) são compartilhados entre snapshots; as listas só são copiadas quando algo muda nelas.
 */
data class World(
    val grid: Grid,
    val robots: List<Robot>,
    val spheres: List<Sphere>,
    val receivers: List<Receiver>,
    val levers: List<Lever> = emptyList(),
    val valves: List<Valve> = emptyList(),
    val pipes: List<Pipe> = emptyList(),
    val tanks: List<Tank> = emptyList(),
    val gates: List<Gate> = emptyList(),
    val doors: List<Door> = emptyList(),
    val lamps: List<Lamp> = emptyList(),
) {
    fun sphereIndexAt(p: Pos): Int {
        for (i in spheres.indices) {
            val s = spheres[i]
            if (s.status == SphereStatus.ON_BOARD && s.pos == p) return i
        }
        return -1
    }

    fun receiverIndexAt(p: Pos): Int {
        for (i in receivers.indices) if (receivers[i].pos == p) return i
        return -1
    }

    fun robotIndexAt(p: Pos): Int {
        for (i in robots.indices) if (robots[i].pos == p) return i
        return -1
    }

    fun receiver(id: String): Receiver? = receivers.firstOrNull { it.id == id }
    fun leverIndexAt(p: Pos): Int = levers.indexOfFirst { it.pos == p }
    fun valveIndexAt(p: Pos): Int = valves.indexOfFirst { it.pos == p }
    fun doorAt(p: Pos): Door? = doors.firstOrNull { it.pos == p }

    /** Entidade fixa que ocupa o tile (não dá para andar nem soltar esfera ali). */
    fun hasFixtureAt(p: Pos): Boolean =
        receiverIndexAt(p) >= 0 || leverIndexAt(p) >= 0 || valveIndexAt(p) >= 0 ||
            tanks.any { it.pos == p } || gates.any { it.pos == p } || lamps.any { it.pos == p } ||
            doors.any { it.pos == p && !it.open }

    fun pipe(id: String): Pipe? = pipes.firstOrNull { it.id == id }

    /** Valor de um sinal (alavanca, receptor, tanque ou porta lógica). Ids desconhecidos = falso. */
    fun signal(id: String, depth: Int = 0): Boolean {
        if (depth > MAX_SIGNAL_DEPTH) return false
        levers.firstOrNull { it.id == id }?.let { return it.on }
        receivers.firstOrNull { it.id == id }?.let { return it.active }
        tanks.firstOrNull { it.id == id }?.let { t -> return pipe(t.pipe)?.full == true }
        gates.firstOrNull { it.id == id }?.let { g ->
            val ins = g.inputs.map { signal(it, depth + 1) }
            return when (g.op) {
                GateOp.AND -> ins.isNotEmpty() && ins.all { it }
                GateOp.OR -> ins.any { it }
                GateOp.NOT -> !(ins.firstOrNull() ?: false)
            }
        }
        return false
    }

    /** Termo do objetivo ativo? (receptor ativo, lâmpada acesa ou tanque cheio). */
    fun isActive(id: String): Boolean =
        receivers.firstOrNull { it.id == id }?.active
            ?: lamps.firstOrNull { it.id == id }?.on
            ?: tanks.firstOrNull { it.id == id }?.let { pipe(it.pipe)?.full == true }
            ?: false

    /** Chave compacta do estado dinâmico (o grid e as ligações são estáticos e ficam de fora). */
    fun key(): StateKey {
        val n = robots.size * 4 + spheres.size * 3 + receivers.size + levers.size + valves.size + pipes.size + doors.size + lamps.size
        val data = IntArray(n)
        var k = 0
        for (r in robots) {
            data[k++] = r.pos.x; data[k++] = r.pos.y; data[k++] = r.dir.ordinal; data[k++] = r.carrying ?: -1
        }
        for (s in spheres) {
            data[k++] = s.status.ordinal; data[k++] = s.pos?.x ?: -1; data[k++] = s.pos?.y ?: -1
        }
        for (r in receivers) data[k++] = if (r.active) 1 else 0
        for (l in levers) data[k++] = if (l.on) 1 else 0
        for (v in valves) data[k++] = if (v.open) 1 else 0
        for (p in pipes) data[k++] = p.filled
        for (d in doors) data[k++] = if (d.open) 1 else 0
        for (l in lamps) data[k++] = if (l.on) 1 else 0
        return StateKey(data)
    }

    /** Hash estável entre execuções e plataformas (FNV-1a 64 bits sobre [key]). */
    fun stateHash(): Long = key().hash64

    internal fun withRobot(i: Int, r: Robot): World =
        copy(robots = if (robots.size == 1) listOf(r) else robots.toMutableList().also { it[i] = r })

    internal fun withSphere(i: Int, s: Sphere): World =
        copy(spheres = spheres.toMutableList().also { it[i] = s })

    companion object {
        const val MAX_SIGNAL_DEPTH = 32
    }
}

/** Chave de estado com igualdade por conteúdo (para BFS, memo do solver e hash de snapshot). */
class StateKey(private val data: IntArray) {
    private val h = data.contentHashCode()

    override fun equals(other: Any?): Boolean = other is StateKey && other.h == h && other.data.contentEquals(data)
    override fun hashCode(): Int = h

    val hash64: Long
        get() {
            var x = FNV_OFFSET
            for (v in data) {
                var b = v
                repeat(4) {
                    x = (x xor (b and 0xFF).toLong()) * FNV_PRIME
                    b = b ushr 8
                }
            }
            return x
        }

    override fun toString(): String = data.joinToString(",")

    private companion object {
        const val FNV_OFFSET = -0x340d631b7bdddcdbL // 0xcbf29ce484222325
        const val FNV_PRIME = 0x100000001b3L
    }
}
