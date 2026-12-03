package br.com.logibot.game

import androidx.lifecycle.SavedStateHandle
import br.com.logibot.data.progress.Achievement
import br.com.logibot.data.progress.HintRules
import br.com.logibot.data.progress.LevelProgress
import br.com.logibot.data.settings.AppSettings
import br.com.logibot.engine.Pos
import br.com.logibot.engine.program.ActionCommand.ANDAR
import br.com.logibot.engine.program.ActionCommand.PEGAR
import br.com.logibot.engine.program.ActionCommand.SOLTAR
import br.com.logibot.engine.program.ProgramJson
import br.com.logibot.engine.sim.Outcome
import br.com.logibot.engine.sim.SurpriseKind
import br.com.logibot.testing.FakeProgressRepository
import br.com.logibot.testing.FakeSettingsRepository
import br.com.logibot.testing.FileLevelRepository
import br.com.logibot.testing.MainDispatcherExtension
import br.com.logibot.ui.levels.Unlocking
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension

/** Etapas 7, 9, 10 e 11 no ViewModel: fantasma, dicas/fusíveis, Prever e conquistas. */
@OptIn(ExperimentalCoroutinesApi::class)
class FeaturesViewModelTest {

    @JvmField
    @RegisterExtension
    val main = MainDispatcherExtension(StandardTestDispatcher())

    private val levels = FileLevelRepository()
    private val progress = FakeProgressRepository(levels)
    private val a101 = listOf(ANDAR, PEGAR, ANDAR, ANDAR, ANDAR, SOLTAR)

    private fun vm(id: String, predict: Boolean = false) = GameViewModel(
        SavedStateHandle(mapOf("levelId" to id)), levels,
        FakeSettingsRepository(AppSettings(predictEnabled = predict)), progress, main.dispatcher,
    )

    private fun GameViewModel.solveA101() = a101.forEach { onEvent(GameEvent.AddCommand(it)) }

    // ---------------------------------------------------------------- Etapa 7

    @Test
    fun `fantasma - so aparece depois de resolver, referencia sem spoiler e sincronizado pelo tick`() = runTest(main.dispatcher) {
        val first = vm("a1-01")
        advanceUntilIdle()
        assertEquals(listOf(GhostMode.OFF), first.state.value.availableGhosts) // sem progresso: nada
        first.solveA101()
        first.onEvent(GameEvent.RunOrPause)
        advanceUntilIdle()

        val vm = vm("a1-01") // nova visita
        advanceUntilIdle()
        assertEquals(listOf(GhostMode.OFF, GhostMode.BEST, GhostMode.REFERENCE), vm.state.value.availableGhosts)
        vm.onEvent(GameEvent.CycleGhost)
        advanceUntilIdle()
        assertEquals(GhostMode.BEST, vm.state.value.ghostMode)
        assertEquals(Pos(0, 1), vm.state.value.ghostRobot!!.pos) // tick 0
        // o fantasma acompanha o tick da execução atual (programa diferente: só ANDAR)
        vm.onEvent(GameEvent.AddCommand(ANDAR))
        vm.onEvent(GameEvent.Step)
        advanceUntilIdle()
        assertEquals(1, vm.state.value.index)
        assertEquals(Pos(1, 1), vm.state.value.ghostRobot!!.pos)
        vm.onEvent(GameEvent.CycleGhost)
        advanceUntilIdle()
        assertEquals(GhostMode.REFERENCE, vm.state.value.ghostMode)
        vm.onEvent(GameEvent.CycleGhost)
        assertNull(vm.state.value.ghostRobot)
    }

    @Test
    fun `fase alterada - fantasma que ainda resolve e revalidado, o que nao resolve e descartado`() = runTest(main.dispatcher) {
        val solves = ProgramJson.decodeFromString("""["ANDAR","PEGAR","ANDAR","ANDAR","ANDAR","SOLTAR"]""")
        val broken = ProgramJson.decodeFromString("""["PEGAR"]""")
        progress.state.value = mapOf(
            "a1-01" to LevelProgress("a1-01", true, 3, 100, 6, 6, solves, "hash-antigo", completedAt = 1),
            "a1-02" to LevelProgress("a1-02", true, 3, 100, 6, 6, broken, "hash-antigo", completedAt = 1),
        )
        val ok = vm("a1-01")
        advanceUntilIdle()
        assertEquals(ok.state.value.levelHash, progress.state.value["a1-01"]!!.levelHash)
        assertFalse(ok.state.value.ghostDiscarded)

        val bad = vm("a1-02")
        advanceUntilIdle()
        assertTrue(bad.state.value.ghostDiscarded)
        assertNull(progress.state.value["a1-02"]!!.bestSolution)
        bad.onEvent(GameEvent.DismissGhostNotice)
        assertFalse(bad.state.value.ghostDiscarded)
    }

    // ---------------------------------------------------------------- Etapa 9

    @Test
    fun `dicas - 1 livre, 2 apos 45s ou 1 falha, 3 apos 2 falhas com fusivel`() = runTest(main.dispatcher) {
        val vm = vm("a1-02")
        runCurrent()
        assertEquals(HintRules.Availability.FREE, vm.state.value.hintAvailability(1))
        assertEquals(HintRules.Availability.LOCKED, vm.state.value.hintAvailability(2))
        advanceTimeBy(HintRules.SECOND_HINT_DELAY_MS + 1)
        assertEquals(HintRules.Availability.FREE, vm.state.value.hintAvailability(2))
        assertEquals(HintRules.Availability.LOCKED, vm.state.value.hintAvailability(3))

        repeat(2) {
            vm.onEvent(GameEvent.AddCommand(ANDAR)) // falha (bate na esfera / objetivo)
            vm.onEvent(GameEvent.RunOrPause)
            advanceUntilIdle()
        }
        assertEquals(2, vm.state.value.failedAttempts)
        assertNotNull(vm.state.value.diagnosis)
        assertEquals(HintRules.Availability.NEEDS_FUSE, vm.state.value.hintAvailability(3))

        vm.onEvent(GameEvent.ShowHint(true))
        vm.onEvent(GameEvent.ViewHint(3)) // oferta de compra
        vm.onEvent(GameEvent.BuyHint)
        advanceUntilIdle()
        assertEquals(2, vm.state.value.fuses)
        assertEquals(3, progress.state.value["a1-02"]!!.hintMaxUsed)
        assertEquals(HintRules.Availability.FREE, vm.state.value.hintAvailability(3)) // comprada: fica livre
    }

    @Test
    fun `diagnostico leva o scrubber ao tick da falha`() = runTest(main.dispatcher) {
        val vm = vm("a1-01")
        advanceUntilIdle()
        vm.onEvent(GameEvent.AddCommand(ANDAR))
        vm.onEvent(GameEvent.AddCommand(ANDAR))
        vm.onEvent(GameEvent.RunOrPause)
        advanceUntilIdle()
        vm.onEvent(GameEvent.ToStart)
        vm.onEvent(GameEvent.JumpToDiagnosis)
        assertEquals(2, vm.state.value.index)
    }

    // ---------------------------------------------------------------- Etapa 10

    @Test
    fun `prever - pergunta antes de reproduzir, acerto da bonus uma vez e intuicao`() = runTest(main.dispatcher) {
        val vm = vm("a1-01", predict = true)
        advanceUntilIdle()
        vm.solveA101()
        vm.onEvent(GameEvent.RunOrPause)
        advanceUntilIdle()
        val asking = vm.state.value.prediction!!
        assertEquals(PredictionUi.Phase.ASKING, asking.phase)
        assertFalse(vm.state.value.playing)
        assertFalse(asking.canConfirm)
        vm.onEvent(GameEvent.PredictTile(Pos(0, 0))) // parede: não é candidato
        assertNull(vm.state.value.prediction!!.selectedTile)
        vm.onEvent(GameEvent.PredictTile(Pos(5, 1))) // a esfera termina no receptor
        vm.onEvent(GameEvent.ConfirmPrediction)
        advanceUntilIdle()
        val done = vm.state.value.prediction!!
        assertEquals(PredictionUi.Phase.RESULT, done.phase)
        assertTrue(done.result!!.correct)
        assertTrue(done.bonusClaimed)
        assertTrue(progress.state.value["a1-01"]!!.predictionBonusClaimed)
        assertEquals(Outcome.Solved, vm.state.value.outcome)
    }

    @Test
    fun `prever - erro salta para o ponto de surpresa`() = runTest(main.dispatcher) {
        val vm = vm("a1-07", predict = true)
        advanceUntilIdle()
        vm.onEvent(GameEvent.LoadReference)
        vm.onEvent(GameEvent.RunOrPause)
        advanceUntilIdle()
        vm.onEvent(GameEvent.PredictTile(Pos(4, 2))) // a esfera passa por aqui e segue
        vm.onEvent(GameEvent.ConfirmPrediction)
        advanceUntilIdle()
        val p = vm.state.value.prediction!!
        assertFalse(p.result!!.correct)
        assertEquals(SurpriseKind.PASSED_THROUGH, p.result!!.surpriseKind)
        assertEquals(6, vm.state.value.index) // scrubber no ponto de surpresa
        assertFalse(p.bonusClaimed)
    }

    @Test
    fun `prever - pular reproduz sem previsao`() = runTest(main.dispatcher) {
        val vm = vm("a1-01", predict = true)
        advanceUntilIdle()
        vm.solveA101()
        vm.onEvent(GameEvent.RunOrPause)
        advanceUntilIdle()
        vm.onEvent(GameEvent.SkipPrediction)
        advanceUntilIdle()
        assertNull(vm.state.value.prediction)
        assertEquals(Outcome.Solved, vm.state.value.outcome)
    }

    // ---------------------------------------------------------------- Etapa 11

    @Test
    fun `conquistas e desbloqueio sequencial`() = runTest(main.dispatcher) {
        val vm = vm("a1-01")
        advanceUntilIdle()
        vm.solveA101()
        vm.onEvent(GameEvent.RunOrPause)
        advanceUntilIdle()
        val got = vm.state.value.newAchievements
        assertTrue(Achievement.PRIMEIRA_FAISCA in got)
        assertTrue(Achievement.TRES_ESTRELAS in got)
        vm.onEvent(GameEvent.DismissAchievements)
        assertTrue(vm.state.value.newAchievements.isEmpty())

        val ordered = levels.levels().map { it.level }
        val open = Unlocking.unlocked(ordered, progress.state.value)
        assertEquals(setOf("a1-01", "a1-02"), open)
        assertEquals(54, Unlocking.unlocked(ordered, emptyMap(), all = true).size)
    }

    // ---------------------------------------------------------------- Visual 2.0

    @Test
    fun `caminho previsto - numera as casas pelo passo de chegada e some sem programa`() = runTest(main.dispatcher) {
        val v = vm("a1-01")
        advanceUntilIdle()
        assertNull(v.state.value.plan)
        v.solveA101()
        advanceUntilIdle()
        assertNotNull(v.state.value.plan)
        val plan = v.state.value.plan!!
        // ANDAR(1) PEGAR(2) ANDAR(3) ANDAR(4) ANDAR(5) SOLTAR(6): PEGAR e SOLTAR não mudam de casa
        assertEquals(listOf(1, 3, 4, 5), plan.stops.map { it.step })
        assertTrue(plan.solved)
        assertFalse(plan.failed)
        assertEquals(6, plan.steps)
        assertEquals(null, v.state.value.trace) // previsto sem precisar executar
        repeat(a101.size) { v.onEvent(GameEvent.RemoveLast) }
        advanceUntilIdle()
        assertNull(v.state.value.plan)
    }

    @Test
    fun `remover um bloco oferece desfazer, que restaura programa e ponto de parada`() = runTest(main.dispatcher) {
        val v = vm("a1-01")
        advanceUntilIdle()
        v.solveA101()
        val first = v.state.value.tree.list(0)[0].id
        v.onEvent(GameEvent.ToggleBreakpointId(first))
        val before = v.state.value.program
        v.onEvent(GameEvent.DeleteBlock(first))
        assertNotNull(v.state.value.undo)
        assertEquals(a101.size - 1, v.state.value.program.main.size)
        assertTrue(v.state.value.breakpointIds.isEmpty())
        v.onEvent(GameEvent.Undo)
        assertEquals(before, v.state.value.program)
        assertEquals(setOf(first), v.state.value.breakpointIds)
        assertNull(v.state.value.undo)
        // uma edição comum apaga a oferta de desfazer
        v.onEvent(GameEvent.DeleteBlock(first))
        v.onEvent(GameEvent.AddCommand(ANDAR))
        assertNull(v.state.value.undo)
    }
}
