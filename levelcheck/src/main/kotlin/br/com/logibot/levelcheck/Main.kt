package br.com.logibot.levelcheck

import java.io.File
import kotlin.system.exitProcess

/**
 * Ponto de entrada das tarefas `:levelcheck:verifyLevels` e `:levelcheck:updateLevelsLock`.
 * Args: <assetsDir> <reportFile> <verify|update> [timeoutSegundos]
 */
fun main(args: Array<String>) {
    require(args.size >= 3) { "Uso: levelcheck <assetsDir> <reportFile> <verify|update> [timeoutSeg]" }
    val assets = File(args[0])
    val report = File(args[1])
    val mode = args[2]
    val timeoutMs = (args.getOrNull(3)?.toLongOrNull() ?: 60L) * 1000

    val result = LevelChecker(assets, LevelAnalyzer(timeoutMs), log = ::println).run()

    val lockFile = File(assets, "levels.lock.json")
    val lockErrors = mutableListOf<String>()
    when (mode) {
        "update" -> if (result.ok) {
            lockFile.writeText(result.lock.toJson())
            println("lock atualizado: ${lockFile.absolutePath}")
        } else {
            println("lock NÃO atualizado: corrija os erros primeiro")
        }
        "verify" -> {
            val fix = "rode: gradlew :levelcheck:updateLevelsLock"
            if (!lockFile.exists()) {
                lockErrors += "levels.lock.json ausente — $fix"
            } else {
                val diff = result.lock.diff(LevelLock.parse(lockFile.readText()))
                if (diff.isNotEmpty()) lockErrors += "levels.lock.json desatualizado ($fix): " + diff.joinToString("; ")
            }
        }
        else -> error("modo desconhecido: $mode")
    }

    report.parentFile?.mkdirs()
    report.writeText(result.toMarkdown(lockErrors))

    val errors = result.errors + lockErrors
    println("levelcheck: ${result.reports.size} fase(s), ${errors.size} erro(s), ${result.warnings.size} alerta(s)")
    println("relatório: ${report.absolutePath}")
    result.warnings.forEach { println("AVISO: $it") }
    if (errors.isNotEmpty()) {
        errors.forEach { System.err.println("ERRO: $it") }
        exitProcess(1)
    }
}
