package br.com.logibot.engine

/**
 * Direção cardinal no grid. Convenção de coordenadas: x cresce para Leste, y cresce para Sul
 * (linha 0 é a primeira string de `tiles` no JSON).
 */
public enum class Direction(public val dx: Int, public val dy: Int) {
    N(0, -1),
    E(1, 0),
    S(0, 1),
    W(-1, 0);

    /** Gira 90° no sentido horário (GIRAR_DIR). */
    public fun turnRight(): Direction = entries[(ordinal + 1) % entries.size]

    /** Gira 90° no sentido anti-horário (GIRAR_ESQ). */
    public fun turnLeft(): Direction = entries[(ordinal + entries.size - 1) % entries.size]

    public fun opposite(): Direction = entries[(ordinal + 2) % entries.size]

    public companion object {
        /** Converte o código usado no JSON de fase ("N", "E", "S", "W"). */
        public fun fromCode(code: String): Direction =
            entries.firstOrNull { it.name == code.uppercase() }
                ?: throw IllegalArgumentException("Direção inválida: '$code' (use N, E, S ou W)")
    }
}
