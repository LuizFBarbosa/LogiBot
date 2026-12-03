package br.com.logibot.engine

/**
 * Constantes globais do motor de simulação.
 *
 * Os limites vêm da especificação (seção 3) e são centralizados aqui para que o
 * interpretador, o verificador (:levelcheck) e a UI usem exatamente os mesmos valores.
 */
public object Engine {
    /** Versão do formato JSON de fase suportada por este motor. */
    public const val LEVEL_SCHEMA_VERSION: Int = 1

    /** Máximo de ticks de programa antes de [Timeout]. */
    public const val MAX_PROGRAM_TICKS: Int = 1_000

    /** Máximo de passos de controle (0 tick) consecutivos sem comando de ação. */
    public const val MAX_CONTROL_STEPS: Int = 10_000

    /** Máximo de ticks de "assentamento" do mundo após o programa terminar. */
    public const val MAX_SETTLE_TICKS: Int = 200

    /** Profundidade máxima de chamadas de função (recursão a partir do Ato 2). */
    public const val MAX_CALL_DEPTH: Int = 32
}
