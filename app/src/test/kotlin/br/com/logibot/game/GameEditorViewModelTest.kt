package br.com.logibot.game

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import br.com.logibot.editor.InsertPoint
import br.com.logibot.editor.NewBlock
import br.com.logibot.engine.program.Act
import br.com.logibot.engine.program.ActionCommand.ANDAR
import br.com.logibot.engine.program.ActionCommand.GIRAR_DIR
import br.com.logibot.engine.program.ActionCommand.PEGAR
import br.com.logibot.engine.program.ActionCommand.SOLTAR
import br.com.logibot.engine.program.BlockPath
import br.com.logibot.engine.program.Call
import br.com.logibot.engine.program.Program
import br.com.logibot.engine.program.Repeat
import br.com.logibot.engine.sim.Outcome
import br.com.logibot.testing.FakeProgressRepository
import br.com.logibot.testing.FakeSettingsRepository
import br.com.logibot.testing.FileLevelRepository
import br.com.logibot.testing.MainDispatcherExtension
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension

/** Editor de blocos no ViewModel (etapa 5). */
@OptIn(ExperimentalCoroutinesApi::class)
class GameEditorViewModelTest {

    @JvmField
    @RegisterExtension
    val main = MainDispatcherExtension(StandardTestDispatcher())

    /** Fase de teste com funções liberadas (o Ato 1 não tem F1..F3). */
    private val fnLevel = """
        {"schema":1,"id":"t-fn","chapter":9,"order":1,"title":{"pt":"F","en":"F"},
         "grid":{"w":6,"h":3,"tiles":["######","......","######"]},
         "entities":[{"type":"android","x":0,"y":1,"dir":"E"},{"type":"sphere","x":1,"y":1},{"type":"receiver","x":5,"y":1,"id":"r1"}],
         "goal":{"allActive":["r1"]},
         "allowedCommands":["ANDAR","PEGAR","SOLTAR","REPETIR","F1","F2"],
         "memorySlots":8,"parSlots":6,"parTicks":6,"energyBudget":30,
         "referenceSolution":{"main":["PEGAR","F1","F1","SOLTAR"],"functions":{"F1":["ANDAR","ANDAR"]}},
         "hints":{"pt":["a","b","c"],"en":["a","b","c"]}}
    """.trimIndent()

    private val levels by lazy { FileLevelRepository(listOf(fnLevel)) }

    private fun vm(levelId: String) = GameViewModel(
        SavedStateHandle(mapOf("levelId" to levelId)),
        levels,
        FakeSettingsRepository(br.com.logibot.data.settings.AppSettings(predictEnabled = false)),
        FakeProgressRepository(levels),
        main.dispatcher,
    )

    @Test
    fun `inserir REPETIR leva o cursor para dentro do corpo`() = runTest(main.dispatcher) {
        val vm = vm("a1-04")
        advanceUntilIdle()
        vm.onEvent(GameEvent.AddCommand(PEGAR))
        vm.onEvent(GameEvent.Insert(NewBlock.RepeatN))
        vm.onEvent(GameEvent.AddCommand(ANDAR))
        assertEquals(Program.of(Act(PEGAR), Repeat(2, listOf(Act(ANDAR)))), vm.state.value.program)

        // volta o cursor para o fim do programa e termina a solução
        vm.onEvent(GameEvent.SetCaret(InsertPoint(0, null, 0, 2)))
        vm.onEvent(GameEvent.AddCommand(SOLTAR))
        val rep = vm.state.value.tree.list(0)[1].id
        repeat(10) { vm.onEvent(GameEvent.ChangeTimes(rep, +1)) } // limitado a 9
        assertEquals(Program.of(Act(PEGAR), Repeat(9, listOf(Act(ANDAR))), Act(SOLTAR)), vm.state.value.program)
        assertEquals(4, vm.state.value.slotsUsed)

        vm.onEvent(GameEvent.RunOrPause)
        advanceUntilIdle()
        assertEquals(Outcome.Solved, vm.state.value.outcome)
    }

    @Test
    fun `selecionar poe o cursor depois do bloco e mover reordena`() = runTest(main.dispatcher) {
        val vm = vm("a1-01")
        advanceUntilIdle()
        listOf(PEGAR, ANDAR, SOLTAR).forEach { vm.onEvent(GameEvent.AddCommand(it)) }
        val first = vm.state.value.tree.list(0)[0].id
        vm.onEvent(GameEvent.SelectBlock(first))
        assertEquals(first, vm.state.value.selected)
        assertEquals(InsertPoint(0, null, 0, 1), vm.state.value.effectiveCaret)
        vm.onEvent(GameEvent.AddCommand(ANDAR)) // entra depois do PEGAR
        assertEquals(listOf(PEGAR, ANDAR, ANDAR, SOLTAR), vm.state.value.program.main.map { (it as Act).command })

        vm.onEvent(GameEvent.Shift(first, +1))
        assertEquals(listOf(ANDAR, PEGAR, ANDAR, SOLTAR), vm.state.value.program.main.map { (it as Act).command })
        vm.onEvent(GameEvent.Shift(first, -1))
        vm.onEvent(GameEvent.Shift(first, -1)) // já é o primeiro: nada muda
        assertEquals(listOf(PEGAR, ANDAR, ANDAR, SOLTAR), vm.state.value.program.main.map { (it as Act).command })

        val last = vm.state.value.tree.list(0)[3].id
        vm.onEvent(GameEvent.MoveBlock(last, InsertPoint(0, null, 0, 0)))
        assertEquals(SOLTAR, (vm.state.value.program.main[0] as Act).command)
        vm.onEvent(GameEvent.DeleteBlock(last))
        assertEquals(3, vm.state.value.slotsUsed)
        assertNull(vm.state.value.selected)
    }

    @Test
    fun `apagar antes do cursor`() = runTest(main.dispatcher) {
        val vm = vm("a1-01")
        advanceUntilIdle()
        listOf(PEGAR, ANDAR, SOLTAR).forEach { vm.onEvent(GameEvent.AddCommand(it)) }
        vm.onEvent(GameEvent.SetCaret(InsertPoint(0, null, 0, 1)))
        vm.onEvent(GameEvent.RemoveLast) // apaga o PEGAR
        assertEquals(listOf(ANDAR, SOLTAR), vm.state.value.program.main.map { (it as Act).command })
        vm.onEvent(GameEvent.RemoveLast) // cursor no início: nada a apagar
        assertEquals(2, vm.state.value.slotsUsed)
    }

    @Test
    fun `breakpoint acompanha o bloco quando o programa muda`() = runTest(main.dispatcher) {
        val vm = vm("a1-01")
        advanceUntilIdle()
        listOf(ANDAR, PEGAR).forEach { vm.onEvent(GameEvent.AddCommand(it)) }
        vm.onEvent(GameEvent.ToggleBreakpoint(BlockPath(0, listOf(1)))) // PEGAR
        vm.onEvent(GameEvent.SetCaret(InsertPoint(0, null, 0, 0)))
        vm.onEvent(GameEvent.AddCommand(ANDAR)) // insere antes: PEGAR vai para o índice 2
        assertEquals(setOf(BlockPath(0, listOf(2))), vm.state.value.breakpoints)
        val pegar = vm.state.value.tree.list(0)[2].id
        vm.onEvent(GameEvent.DeleteBlock(pegar))
        assertTrue(vm.state.value.breakpoints.isEmpty())
    }

    @Test
    fun `memoria cheia bloqueia todos os itens da paleta`() = runTest(main.dispatcher) {
        val vm = vm("a1-04") // memorySlots 8
        advanceUntilIdle()
        repeat(4) { vm.onEvent(GameEvent.Insert(NewBlock.RepeatN)) } // aninhados: 4 slots
        repeat(10) { vm.onEvent(GameEvent.AddCommand(ANDAR)) }
        assertEquals(8, vm.state.value.slotsUsed)
        assertFalse(vm.state.value.canAddBlock)
        vm.onEvent(GameEvent.Insert(NewBlock.RepeatN))
        assertEquals(8, vm.state.value.slotsUsed)
    }

    @Test
    fun `comandos nao permitidos nao entram`() = runTest(main.dispatcher) {
        val vm = vm("a1-01")
        advanceUntilIdle()
        vm.onEvent(GameEvent.Insert(NewBlock.RepeatN)) // a1-01 não libera REPETIR
        vm.onEvent(GameEvent.AddCommand(GIRAR_DIR))
        vm.onEvent(GameEvent.Insert(NewBlock.CallFn(1)))
        assertEquals(0, vm.state.value.slotsUsed)
        assertEquals(listOf(0), vm.state.value.tabs)
    }

    @Test
    fun `abas de funcao - editar F1 e chamar da principal (Turbine)`() = runTest(main.dispatcher) {
        val vm = vm("t-fn")
        advanceUntilIdle()
        assertEquals(listOf(0, 1, 2), vm.state.value.tabs)
        vm.onEvent(GameEvent.SelectTab(1))
        vm.onEvent(GameEvent.AddCommand(ANDAR))
        vm.onEvent(GameEvent.AddCommand(ANDAR))
        vm.onEvent(GameEvent.SelectTab(0))
        vm.onEvent(GameEvent.AddCommand(PEGAR))
        vm.onEvent(GameEvent.Insert(NewBlock.CallFn(1)))
        vm.onEvent(GameEvent.Insert(NewBlock.CallFn(1)))
        vm.onEvent(GameEvent.AddCommand(SOLTAR))
        val p = vm.state.value.program
        assertEquals(listOf(Act(PEGAR), Call(1), Call(1), Act(SOLTAR)), p.main)
        assertEquals(listOf(Act(ANDAR), Act(ANDAR)), p.functions[1])
        assertEquals(6, p.slots) // corpos de função contam

        vm.state.test {
            skipItems(1)
            vm.onEvent(GameEvent.RunOrPause)
            var s = awaitItem()
            while (s.outcome == null) s = awaitItem()
            assertEquals(Outcome.Solved, s.outcome)
            cancelAndIgnoreRemainingEvents()
        }
        vm.onEvent(GameEvent.SelectTab(3)) // F3 não liberada
        assertEquals(0, vm.state.value.tab)
    }

    @Test
    fun `editar so a selecao nao invalida o trace`() = runTest(main.dispatcher) {
        val vm = vm("a1-01")
        advanceUntilIdle()
        listOf(ANDAR, PEGAR, ANDAR, ANDAR, ANDAR, SOLTAR).forEach { vm.onEvent(GameEvent.AddCommand(it)) }
        vm.onEvent(GameEvent.RunOrPause)
        advanceUntilIdle()
        vm.onEvent(GameEvent.SelectBlock(vm.state.value.tree.list(0)[0].id))
        assertEquals(Outcome.Solved, vm.state.value.outcome)
        vm.onEvent(GameEvent.Shift(vm.state.value.tree.list(0)[0].id, -1)) // não muda o programa
        assertEquals(Outcome.Solved, vm.state.value.outcome)
    }
}
