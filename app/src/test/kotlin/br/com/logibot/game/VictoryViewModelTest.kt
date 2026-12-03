package br.com.logibot.game

import androidx.lifecycle.SavedStateHandle
import br.com.logibot.engine.program.ActionCommand
import br.com.logibot.engine.program.ActionCommand.ANDAR
import br.com.logibot.engine.program.ActionCommand.GIRAR_DIR
import br.com.logibot.engine.program.ActionCommand.PEGAR
import br.com.logibot.engine.program.ActionCommand.SOLTAR
import br.com.logibot.engine.sim.Outcome
import br.com.logibot.testing.FakeProgressRepository
import br.com.logibot.testing.FakeSettingsRepository
import br.com.logibot.testing.FileLevelRepository
import br.com.logibot.testing.MainDispatcherExtension
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension

/** Etapa 6: Luz, estrelas, recorde, Brilho do capítulo, terminais e tela de vitória. */
@OptIn(ExperimentalCoroutinesApi::class)
class VictoryViewModelTest {

    @JvmField
    @RegisterExtension
    val main = MainDispatcherExtension(StandardTestDispatcher())

    private val levels = FileLevelRepository()
    private val progress = FakeProgressRepository(levels)

    private fun vm(id: String) = GameViewModel(
        SavedStateHandle(mapOf("levelId" to id)), levels,
        FakeSettingsRepository(br.com.logibot.data.settings.AppSettings(predictEnabled = false)), progress, main.dispatcher,
    )

    private fun GameViewModel.program(vararg c: ActionCommand) = c.forEach { onEvent(GameEvent.AddCommand(it)) }

    @Test
    fun `resolver no par da Luz 100, 3 estrelas e mostra a vitoria no fim da reproducao`() = runTest(main.dispatcher) {
        val vm = vm("a1-01")
        advanceUntilIdle()
        vm.program(ANDAR, PEGAR, ANDAR, ANDAR, ANDAR, SOLTAR)
        vm.onEvent(GameEvent.RunOrPause)
        runCurrent()
        // já gravou, mas a tela só aparece quando a reprodução termina
        assertEquals(100, vm.state.value.victory?.luz)
        assertFalse(vm.state.value.showVictory)
        advanceUntilIdle()
        val s = vm.state.value
        assertTrue(s.showVictory)
        val v = s.victory!!
        assertEquals(3, v.stars)
        assertTrue(v.newBest)
        assertNull(v.previousBestLuz)
        assertEquals("a1-02", v.nextLevelId)
        assertEquals(BrainMood.MAX_LUZ, s.brainMood)
        assertEquals(100.0 / 2020.0, s.chapterBrilho, 1e-9) // 100 de 2020 possíveis no capítulo 1 (20 fases + 2 bônus do Prever)
        assertEquals(100, progress.state.value["a1-01"]!!.bestLuz)

        vm.onEvent(GameEvent.DismissVictory)
        assertFalse(vm.state.value.showVictory)
    }

    @Test
    fun `falha nao grava progresso`() = runTest(main.dispatcher) {
        val vm = vm("a1-02")
        advanceUntilIdle()
        vm.program(PEGAR, ANDAR, ANDAR, GIRAR_DIR, ANDAR) // falta SOLTAR
        vm.onEvent(GameEvent.RunOrPause)
        advanceUntilIdle()
        assertTrue(vm.state.value.outcome is Outcome.Failed)
        assertNull(vm.state.value.victory)
        assertNull(progress.state.value["a1-02"])
    }

    @Test
    fun `segunda vitoria pior mostra que o recorde continua`() = runTest(main.dispatcher) {
        val vm = vm("a1-04") // par 4/11
        advanceUntilIdle()
        vm.onEvent(GameEvent.LoadReference)
        vm.onEvent(GameEvent.RunOrPause)
        advanceUntilIdle()
        assertEquals(100, vm.state.value.victory!!.luz)

        // versão com dois laços (5 slots, mesmos ticks): Luz menor
        vm.onEvent(GameEvent.ClearProgram)
        vm.onEvent(GameEvent.AddCommand(PEGAR))
        vm.onEvent(GameEvent.Insert(br.com.logibot.editor.NewBlock.RepeatN))
        vm.onEvent(GameEvent.AddCommand(ANDAR))
        vm.onEvent(GameEvent.SetCaret(br.com.logibot.editor.InsertPoint(0, null, 0, 2)))
        vm.onEvent(GameEvent.Insert(br.com.logibot.editor.NewBlock.RepeatN))
        vm.onEvent(GameEvent.AddCommand(ANDAR))
        vm.onEvent(GameEvent.SetCaret(br.com.logibot.editor.InsertPoint(0, null, 0, 3)))
        vm.onEvent(GameEvent.AddCommand(SOLTAR))
        val reps = vm.state.value.tree.list(0).filter { it.branches.isNotEmpty() }
        repeat(3) { vm.onEvent(GameEvent.ChangeTimes(reps[0].id, +1)) } // 5
        repeat(2) { vm.onEvent(GameEvent.ChangeTimes(reps[1].id, +1)) } // 4  → 9 passos
        vm.onEvent(GameEvent.RunOrPause)
        advanceUntilIdle()
        val v = vm.state.value.victory!!
        assertEquals(Outcome.Solved, vm.state.value.outcome)
        assertEquals(6, v.slots)
        assertEquals(11, v.ticks)
        assertEquals(90, v.luz) // S = 4/6, T = 1 → 50 + 20 + 20
        assertFalse(v.newBest)
        assertEquals(100, v.previousBestLuz)
        assertEquals(1, v.stars)
    }

    @Test
    fun `terminal desbloqueado ao concluir a fase que o libera`() = runTest(main.dispatcher) {
        val vm = vm("a1-02") // t1-1 é liberado por a1-02
        advanceUntilIdle()
        vm.onEvent(GameEvent.LoadReference)
        vm.onEvent(GameEvent.RunOrPause)
        advanceUntilIdle()
        val v = vm.state.value.victory!!
        assertEquals(1, v.newTerminals.size)
        assertTrue(v.newTerminals.single().pt.startsWith("REGISTRO 0001"))

        // resolver de novo (outra visita à fase) não "desbloqueia" de novo
        val again = vm("a1-02")
        advanceUntilIdle()
        again.onEvent(GameEvent.LoadReference)
        again.onEvent(GameEvent.RunOrPause)
        advanceUntilIdle()
        assertTrue(again.state.value.victory!!.newTerminals.isEmpty())
        assertFalse(again.state.value.victory!!.newBest) // mesma Luz e mesmos ticks
    }

    @Test
    fun `acima do par a cabeca mostra aviso`() = runTest(main.dispatcher) {
        val vm = vm("a1-01") // par 6
        advanceUntilIdle()
        repeat(7) { vm.onEvent(GameEvent.AddCommand(ANDAR)) }
        assertEquals(BrainMood.ABOVE_PAR, vm.state.value.brainMood)
    }
}
