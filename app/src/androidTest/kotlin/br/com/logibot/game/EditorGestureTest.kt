package br.com.logibot.game

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.SavedStateHandle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import br.com.logibot.data.levels.AssetLevelRepository
import br.com.logibot.data.settings.AppSettings
import br.com.logibot.data.settings.SettingsRepository
import br.com.logibot.engine.program.Act
import br.com.logibot.engine.program.ActionCommand.ANDAR
import br.com.logibot.engine.program.ActionCommand.PEGAR
import br.com.logibot.engine.program.Program
import br.com.logibot.engine.program.Repeat
import br.com.logibot.game.ui.GameScreen
import br.com.logibot.testing.MemoryProgress
import br.com.logibot.testing.StaticSettings
import br.com.logibot.ui.theme.LogiBotTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Gestos do editor: inserir aninhado, toque longo (breakpoint) e arrastar para a lixeira. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class EditorGestureTest {

    @get:Rule
    val rule = createComposeRule()

    private lateinit var vm: GameViewModel


    @Before
    fun setUp() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        vm = GameViewModel(SavedStateHandle(mapOf("levelId" to "a1-04")), AssetLevelRepository(ctx), StaticSettings(), MemoryProgress(AssetLevelRepository(ctx)), Dispatchers.Default)
        rule.setContent { LogiBotTheme { GameScreen(onBack = {}, viewModel = vm) } }
        rule.waitUntilAtLeastOneExists(hasTestTag("palette-REPETIR"), 5_000)
    }

    @Test
    fun repetirRecebeOsBlocosSeguintes() {
        // a paleta mostra todos os comandos (quebra linha): nada a rolar
        rule.onNodeWithTag("palette-PEGAR").performClick()
        rule.onNodeWithTag("palette-REPETIR").performClick()
        rule.onNodeWithTag("palette-ANDAR").performClick()
        rule.waitForIdle()
        assertEquals(Program.of(Act(PEGAR), Repeat(2, listOf(Act(ANDAR)))), vm.state.value.program)
    }

    @Test
    fun toqueLongoSemArrastarCriaBreakpoint() {
        rule.onNodeWithTag("palette-PEGAR").performClick()
        rule.onNodeWithTag("block-1").performTouchInput { longClick() }
        rule.waitForIdle()
        assertEquals(1, vm.state.value.breakpointIds.size)
    }

    @Test
    fun arrastarParaALixeiraRemove() {
        rule.onNodeWithTag("palette-PEGAR").performClick()
        rule.onNodeWithTag("palette-ANDAR").performClick()
        rule.waitForIdle()
        val block = rule.onNodeWithTag("block-1")
        val blockBounds = block.fetchSemanticsNode().boundsInRoot

        // segura até virar arraste e mexe um pouco: a paleta vira lixeira
        block.performTouchInput {
            down(center)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 200)
            moveBy(Offset(0f, 40f))
        }
        rule.waitUntilAtLeastOneExists(hasTestTag("trash"), 2_000)
        val trash = rule.onNodeWithTag("trash").fetchSemanticsNode().boundsInRoot

        // leva o dedo até o centro da lixeira (coordenadas locais do bloco) e solta
        block.performTouchInput {
            moveTo(Offset(trash.center.x - blockBounds.left, trash.center.y - blockBounds.top))
            up()
        }
        rule.waitForIdle()
        assertEquals(Program.of(Act(ANDAR)), vm.state.value.program)
        assertTrue(vm.state.value.breakpointIds.isEmpty())
    }

    @Test
    fun xDoBlocoRemoveEDesfazerTrazDeVolta() {
        rule.onNodeWithTag("palette-PEGAR").performClick()
        rule.onNodeWithTag("palette-ANDAR").performClick()
        rule.onNodeWithTag("delete-1").performClick()
        rule.waitForIdle()
        assertEquals(Program.of(Act(ANDAR)), vm.state.value.program)
        rule.onNodeWithTag("undo").performClick()
        rule.waitForIdle()
        assertEquals(Program.of(Act(PEGAR), Act(ANDAR)), vm.state.value.program)
    }
}
