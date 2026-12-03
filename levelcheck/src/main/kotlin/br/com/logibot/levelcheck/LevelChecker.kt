package br.com.logibot.levelcheck

import br.com.logibot.engine.Engine
import br.com.logibot.engine.level.ChapterParser
import br.com.logibot.engine.level.Level
import br.com.logibot.engine.level.LevelFormatException
import br.com.logibot.engine.level.LevelHash
import br.com.logibot.engine.level.LevelParser
import br.com.logibot.engine.level.UnlockRule
import br.com.logibot.engine.program.ProgramText
import java.io.File

/** Resultado da verificação de todas as fases e capítulos. */
data class CheckResult(
    val reports: List<LevelReport>,
    val errors: List<String>,
    val warnings: List<String>,
    val lock: LevelLock,
    val chapters: Int,
) {
    val ok: Boolean get() = errors.isEmpty()

    fun toMarkdown(extraErrors: List<String> = emptyList()): String = buildString {
        val allErrors = errors + extraErrors
        appendLine("# LogiBot — relatório do levelcheck")
        appendLine()
        appendLine("- Schema de fase: ${Engine.LEVEL_SCHEMA_VERSION} · fases: ${reports.size} · capítulos: $chapters")
        appendLine("- Erros: ${allErrors.size} · Alertas: ${warnings.size}")
        appendLine("- Par = programa de menos slots; desempate por menos ticks (regra A.7).")
        appendLine()
        appendLine("| Fase | Slots (decl./solver) | Ticks (decl./solver) | Ticks mín. BFS | minimalProven | Portão | Tempo | Status |")
        appendLine("|---|---|---|---|---|---|---|---|")
        if (reports.isEmpty()) appendLine("| (nenhuma) | | | | | | | |")
        for (r in reports) {
            val slots = "${r.declaredSlots} / ${r.solverSlots ?: "—"}"
            val ticks = "${r.declaredTicks} / ${r.solverTicks ?: "—"}"
            val status = when {
                !r.ok -> "❌ erro"
                r.solverSlots != null && (r.solverSlots < r.declaredSlots ||
                    (r.solverSlots == r.declaredSlots && (r.solverTicks ?: 0) < r.declaredTicks)) -> "⚠ par menor"
                r.warnings.isNotEmpty() -> "⚠ alerta"
                else -> "✅ ok"
            }
            appendLine("| ${r.id} | $slots | $ticks | ${r.bfsTicks ?: "—"} | ${if (r.minimalProven) "sim" else "não"} | ${r.gate} | ${"%.2f".format(java.util.Locale.ROOT, r.millis / 1000.0)}s | $status |")
        }
        val divergent = reports.filter { it.solverProgram != null && (it.solverSlots != it.declaredSlots || it.solverTicks != it.declaredTicks) }
        if (divergent.isNotEmpty()) {
            appendLine()
            appendLine("## Divergências de par (aguardando aprovação — regra A.10)")
            divergent.forEach {
                appendLine("- **${it.id}**: declarado ${it.declaredSlots}/${it.declaredTicks}, solver ${it.solverSlots}/${it.solverTicks}: `${ProgramText.format(it.solverProgram!!)}`")
            }
        }
        if (allErrors.isNotEmpty()) {
            appendLine()
            appendLine("## Erros")
            allErrors.forEach { appendLine("- $it") }
        }
        if (warnings.isNotEmpty()) {
            appendLine()
            appendLine("## Alertas")
            warnings.forEach { appendLine("- $it") }
        }
    }
}

/**
 * Verificador de fases (seção 6.2). Lê `assets/levels/ **.json` e `assets/chapters/ *.json`,
 * roda [LevelAnalyzer] em cada fase e monta o [LevelLock].
 */
class LevelChecker(
    private val assetsDir: File,
    private val analyzer: LevelAnalyzer = LevelAnalyzer(),
    private val log: (String) -> Unit = {},
) {
    fun run(): CheckResult {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()
        val levelsDir = File(assetsDir, "levels")
        if (!levelsDir.isDirectory) {
            return CheckResult(emptyList(), listOf("diretório de fases não encontrado: $levelsDir"), emptyList(), LevelLock(levels = emptyList()), 0)
        }

        val files = levelsDir.walkTopDown()
            .filter { it.isFile && it.extension == "json" }
            .sortedBy { it.relativeTo(levelsDir).invariantSeparatorsPath }
            .toList()

        val levels = mutableListOf<Level>()
        val reports = mutableListOf<LevelReport>()
        for (f in files) {
            val rel = f.relativeTo(levelsDir).invariantSeparatorsPath
            val text = f.readText()
            val level = try {
                LevelParser.parse(text)
            } catch (e: LevelFormatException) {
                errors += e.errors.map { "$rel: $it" }
                continue
            }
            if (f.nameWithoutExtension != level.id) errors += "$rel: o arquivo deve se chamar ${level.id}.json"
            if (levels.any { it.id == level.id }) { errors += "$rel: id '${level.id}' repetido"; continue }
            levels += level
            log("verificando ${level.id}…")
            val r = analyzer.analyze(level, rel, LevelHash.of(text))
            log("  ${level.id}: ${r.solverSlots}/${r.solverTicks} em ${r.millis} ms")
            reports += r
            errors += r.errors.map { "${r.id}: $it" }
            warnings += r.warnings.map { "${r.id}: $it" }
        }

        // Ordem dentro de cada capítulo deve ser única
        levels.groupBy { it.chapter to it.order }.filter { it.value.size > 1 }
            .forEach { (k, v) -> errors += "capítulo ${k.first}, order ${k.second} repetido em ${v.joinToString { it.id }}" }

        // Capítulos
        var chapters = 0
        File(assetsDir, "chapters").takeIf { it.isDirectory }?.listFiles { f -> f.extension == "json" }?.sortedBy { it.name }?.forEach { f ->
            try {
                val ch = ChapterParser.parse(f.readText())
                chapters++
                for (t in ch.terminals) {
                    val rule = t.unlock
                    if (rule is UnlockRule.LevelCompleted && levels.none { it.id == rule.levelId }) {
                        errors += "chapters/${f.name}: terminal ${t.id} depende da fase inexistente '${rule.levelId}'"
                    }
                }
                if (levels.none { it.chapter == ch.number }) warnings += "chapters/${f.name}: capítulo ${ch.number} sem fases"
            } catch (e: LevelFormatException) {
                errors += e.errors.map { "chapters/${f.name}: $it" }
            }
        }

        val lock = LevelLock(levels = reports.map { LockEntry(it.id, it.hash, it.declaredSlots, it.declaredTicks) }.sortedBy { it.id })
        return CheckResult(reports, errors, warnings, lock, chapters)
    }
}
