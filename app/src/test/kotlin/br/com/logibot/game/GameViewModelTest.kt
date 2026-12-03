package br.com.logibot.game

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import br.com.logibot.data.settings.AppSettings
import br.com.logibot.data.settings.PlaybackSpeed
import br.com.logibot.engine.program.ActionCommand.ANDAR
import br.com.logibot.engine.program.ActionCommand.GIRAR_DIR
import br.com.logibot.engine.program.ActionCommand.PEGAR
import br.com.logibot.engine.program.ActionCommand.SOLTAR
import br.com.logibot.engine.program.BlockPath
import br.com.logibot.engine.sim.FailureReason
import br.com.logibot.engine.sim.Outcome
import br.com.logibot.testing.FakeProgressRepository
import br.com.logibot.testing.FakeSettingsRepository
import br.com.logibot.testing.FileLevelRepository
import br.com.logibot.testing.MainDispatcherExtension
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

@OptIn(ExperimentalCoroutinesApi::class)
class GameViewModelTest {

    @JvmField
    @RegisterExtension
    val main = MainDispatcherExtension(StandardTestDispatcher())

    private val a101 = listOf(ANDAR, PEGAR, ANDAR, ANDAR, ANDAR, SOLTAR)

    private val levels = FileLevelRepository()

    // Prever desligado: estes testes cobrem a reprodução (o Prever tem testes próprios).
    private fun vm(levelId: String = "a1-01", settings: AppSettings = AppSettings(predictEnabled = false)) = GameViewModel(
        SavedStateHandle(mapOf("levelId" to levelId)),
        levels,
        FakeSettingsRepository(settings),
        FakeProgressRepository(levels),
        main.dispatcher,
    )

    private fun GameViewModel.add(vararg cmds: br.com.logibot.engine.program.ActionCommand) =
        cmds.forEach { onEvent(GameEvent.AddCommand(it)) }

    @Test
    fun `carrega a fase e a paleta permitida`() = runTest(main.dispatcher) {
        val vm = vm()
        advanceUntilIdle()
        val s = vm.state.value
        assertFalse(s.loading)
        assertEquals("a1-01", s.level!!.id)
        assertEquals(listOf(ANDAR, PEGAR, SOLTAR), s.paletteCommands)
        assertNull(s.trace)
    }

    @Test
    fun `fase inexistente`() = runTest(main.dispatcher) {
        val vm = vm("zz-99")
        advanceUntilIdle()
        assertTrue(vm.state.value.notFound)
    }

    @Test
    fun `paleta respeita comandos permitidos e limite de memoria`() = runTest(main.dispatcher) {
        val vm = vm()
        advanceUntilIdle()
        vm.add(GIRAR_DIR) // não permitido em a1-01
        assertEquals(0, vm.state.value.slotsUsed)
        repeat(10) { vm.add(ANDAR) }
        assertEquals(8, vm.state.value.slotsUsed)
        assertFalse(vm.state.value.canAddBlock)
        vm.onEvent(GameEvent.RemoveLast)
        assertEquals(7, vm.state.value.slotsUsed)
    }

    @Test
    fun `executar reproduz tick a tick ate a vitoria (Turbine)`() = runTest(main.dispatcher) {
        val vm = vm()
        advanceUntilIdle()
        vm.add(*a101.toTypedArray())
        vm.state.test {
            assertNull(awaitItem().trace)
            vm.onEvent(GameEvent.RunOrPause)
            val indices = mutableListOf<Int>()
            var s = awaitItem()
            while (!(s.atEnd && !s.playing)) {
                if (s.trace != null) indices += s.index
                s = awaitItem()
            }
            assertEquals(Outcome.Solved, s.outcome)
            assertEquals((0..6).toList(), (indices + s.index).distinct())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `intervalo entre ticks depende da velocidade`() = runTest(main.dispatcher) {
        val vm = vm(settings = AppSettings(defaultSpeed = PlaybackSpeed.X4, predictEnabled = false))
        advanceUntilIdle()
        vm.add(*a101.toTypedArray())
        vm.onEvent(GameEvent.RunOrPause)
        runCurrent()
        assertTrue(vm.state.value.playing)
        assertEquals(0, vm.state.value.index)
        advanceTimeBy(GameViewModel.tickIntervalMs(PlaybackSpeed.X4) + 1)
        assertEquals(1, vm.state.value.index)
        vm.onEvent(GameEvent.CycleSpeed) // 4x -> 0,5x
        assertEquals(PlaybackSpeed.X0_5, vm.state.value.speed)
    }

    @Test
    fun `passo, voltar, buscar, fim e eventos`() = runTest(main.dispatcher) {
        val vm = vm()
        advanceUntilIdle()
        vm.add(*a101.toTypedArray())
        vm.onEvent(GameEvent.Step) // simula e avança 1
        advanceUntilIdle()
        assertEquals(1, vm.state.value.index)
        assertFalse(vm.state.value.playing)
        vm.onEvent(GameEvent.StepBack)
        assertEquals(0, vm.state.value.index)
        vm.onEvent(GameEvent.NextEvent)
        assertEquals(2, vm.state.value.index) // esfera pega
        vm.onEvent(GameEvent.Seek(99))
        assertEquals(6, vm.state.value.index)
        assertEquals(Outcome.Solved, vm.state.value.outcome)
        vm.onEvent(GameEvent.ToStart)
        assertEquals(0, vm.state.value.index)
        vm.onEvent(GameEvent.ToEnd)
        assertEquals(6, vm.state.value.index)
    }

    @Test
    fun `editar invalida o trace`() = runTest(main.dispatcher) {
        val vm = vm()
        advanceUntilIdle()
        vm.add(*a101.toTypedArray())
        vm.onEvent(GameEvent.Step)
        advanceUntilIdle()
        assertNotNull(vm.state.value.trace)
        vm.onEvent(GameEvent.RemoveLast)
        val s = vm.state.value
        assertNull(s.trace)
        assertEquals(0, s.index)
        assertTrue(s.markers.isEmpty())
        vm.onEvent(GameEvent.Seek(3)) // scrubber desabilitado
        assertEquals(0, vm.state.value.index)
    }

    @Test
    fun `falha leva ao bloco responsavel com o motivo`() = runTest(main.dispatcher) {
        val vm = vm()
        advanceUntilIdle()
        vm.add(ANDAR, ANDAR) // segundo ANDAR bate na esfera
        vm.onEvent(GameEvent.RunOrPause)
        advanceUntilIdle()
        val s = vm.state.value
        val o = s.outcome as Outcome.Failed
        assertEquals(FailureReason.BLOQUEADO, o.reason)
        assertEquals(2, o.tick)
        assertEquals(BlockPath(0, listOf(1)), s.activeBlock)
        assertEquals(2, s.index)
    }

    @Test
    fun `breakpoint pausa antes do bloco e retomar nao repausa no mesmo lugar`() = runTest(main.dispatcher) {
        val vm = vm()
        advanceUntilIdle()
        vm.add(*a101.toTypedArray())
        val bp = BlockPath(0, listOf(3)) // 4º bloco (ANDAR) produz o snapshot 4
        vm.onEvent(GameEvent.ToggleBreakpoint(bp))
        vm.onEvent(GameEvent.RunOrPause)
        advanceUntilIdle()
        assertEquals(3, vm.state.value.index)
        assertEquals(bp, vm.state.value.pausedAt)
        assertFalse(vm.state.value.playing)

        vm.onEvent(GameEvent.RunOrPause)
        advanceUntilIdle()
        assertEquals(6, vm.state.value.index)
        assertEquals(Outcome.Solved, vm.state.value.outcome)
    }

    @Test
    fun `breakpoint dentro de REPETIR pausa a cada volta`() = runTest(main.dispatcher) {
        val vm = vm("a1-04")
        advanceUntilIdle()
        vm.onEvent(GameEvent.LoadReference) // PEGAR, REPETIR 9 { ANDAR }, SOLTAR
        vm.onEvent(GameEvent.ToggleBreakpoint(BlockPath(0, listOf(1, 0))))
        vm.onEvent(GameEvent.RunOrPause)
        advanceUntilIdle()
        assertEquals(1, vm.state.value.index)
        vm.onEvent(GameEvent.RunOrPause)
        advanceUntilIdle()
        assertEquals(2, vm.state.value.index)
        // remover o breakpoint e seguir até o fim
        vm.onEvent(GameEvent.ToggleBreakpoint(BlockPath(0, listOf(1, 0))))
        vm.onEvent(GameEvent.RunOrPause)
        advanceUntilIdle()
        assertEquals(Outcome.Solved, vm.state.value.outcome)
    }

    @Test
    fun `executar de novo no fim recomeca do zero`() = runTest(main.dispatcher) {
        val vm = vm()
        advanceUntilIdle()
        vm.add(*a101.toTypedArray())
        vm.onEvent(GameEvent.RunOrPause)
        advanceUntilIdle()
        assertTrue(vm.state.value.atEnd)
        vm.onEvent(GameEvent.RunOrPause)
        runCurrent()
        assertEquals(0, vm.state.value.index)
        assertTrue(vm.state.value.playing)
        vm.onEvent(GameEvent.RunOrPause) // pausa
        assertFalse(vm.state.value.playing)
    }

    @Test
    fun `inspetor e dica alternam`() = runTest(main.dispatcher) {
        val vm = vm()
        advanceUntilIdle()
        vm.onEvent(GameEvent.ToggleInspector)
        assertTrue(vm.state.value.inspectorOpen)
        vm.onEvent(GameEvent.ShowHint(true))
        assertTrue(vm.state.value.hintOpen)
        vm.onEvent(GameEvent.ShowHint(false))
        assertFalse(vm.state.value.hintOpen)
    }
}
