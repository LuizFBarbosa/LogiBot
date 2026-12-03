package br.com.logibot.screenshots

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import br.com.logibot.editor.EditorTree
import br.com.logibot.engine.sim.Simulator
import br.com.logibot.game.GameUiState
import br.com.logibot.game.Timeline
import br.com.logibot.game.board.BoardCanvas
import br.com.logibot.game.ui.GameContent
import br.com.logibot.testing.FileLevelRepository
import br.com.logibot.ui.theme.LogiBotTheme
import br.com.logibot.engine.level.LocalizedText
import br.com.logibot.game.VictoryInfo
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Screenshot tests básicos (Roborazzi + Robolectric).
 * Gravar referências: `gradlew :app:recordRoborazziDebug`; comparar: `gradlew :app:verifyRoborazziDebug`.
 * No `build` normal apenas renderizam (pegam crashes de desenho).
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xhdpi")
class GameScreenshotTest {

    @get:Rule
    val compose = createComposeRule()

    private val repo = FileLevelRepository()

    private fun stateFor(id: String, index: Int?): GameUiState = runBlocking {
        val level = repo.level(id)!!.level
        val trace = index?.let { Simulator.run(level, level.referenceSolution) }
        GameUiState(
            loading = false,
            level = level,
            tree = EditorTree.fromProgram(level.referenceSolution),
            trace = trace,
            markers = trace?.let(Timeline::markers).orEmpty(),
            index = index ?: 0,
            plan = br.com.logibot.game.PlannedPath.of(Simulator.run(level, level.referenceSolution)),
        )
    }

    @Test
    fun tabuleiro_a1_07_trilho() {
        val level = runBlocking { repo.level("a1-07")!!.level }
        val world = Simulator.run(level, level.referenceSolution).snapshots[4].world
        compose.setContent {
            LogiBotTheme(darkTheme = true) {
                Surface { BoardCanvas(world, world, { 1f }, "tabuleiro", Modifier.size(360.dp, 220.dp)) }
            }
        }
        compose.onRoot().captureRoboImage("src/test/screenshots/board_a1_07.png")
    }

    @Test
    fun tela_a1_06_meio_da_execucao_claro() {
        val s = stateFor("a1-06", index = 7)
        compose.setContent {
            LogiBotTheme(darkTheme = false) { GameContent(s, onEvent = {}, onBack = {}) }
        }
        compose.onRoot().captureRoboImage("src/test/screenshots/game_a1_06_light.png")
    }

    @Test
    fun editor_a1_06_selecao_e_breakpoint() {
        val base = stateFor("a1-06", index = null)
        val rep = base.tree.list(0)[0].id
        val inner = base.tree.list(0)[0].branches[0][1].id
        val s = base.copy(selected = inner, breakpointIds = setOf(rep))
        compose.setContent {
            LogiBotTheme(darkTheme = false) { GameContent(s, onEvent = {}, onBack = {}) }
        }
        compose.onRoot().captureRoboImage("src/test/screenshots/editor_a1_06_selected.png")
    }

    @Test
    fun hud_acima_do_par_e_vitoria() {
        val base = stateFor("a1-04", index = 11)
        val v = VictoryInfo(
            luz = 90, stars = 1, slots = 6, ticks = 11, parSlots = 4, parTicks = 11, slotScore = 4.0 / 6, tickScore = 1.0,
            newBest = true, previousBestLuz = 85, chapter = 1, brilhoBefore = 0.45, brilhoAfter = 0.61, evolvedNow = true,
            newTerminals = listOf(LocalizedText("REGISTRO 0031 — Uma luz.", "LOG 0031 — A light.")), nextLevelId = "a1-05",
        )
        val s = base.copy(victory = v, chapterBrilho = 0.61)
        compose.setContent {
            LogiBotTheme(darkTheme = true) { Surface(Modifier.fillMaxSize()) { GameContent(s, onEvent = {}, onBack = {}) } }
        }
        captureScreenRoboImage("src/test/screenshots/victory_a1_04_dark.png")
    }

    private fun board(id: String, idx: Int, colorblind: Boolean = false) {
        val level = runBlocking { repo.level(id)!!.level }
        val world = Simulator.run(level, level.referenceSolution).snapshots[idx].world
        compose.setContent {
            LogiBotTheme(darkTheme = false) {
                Surface {
                    BoardCanvas(
                        world, world, { 1f }, id, Modifier.size(360.dp, 260.dp),
                        overlay = br.com.logibot.game.board.BoardOverlay(colorblind = colorblind),
                    )
                }
            }
        }
        compose.onRoot().captureRoboImage("src/test/screenshots/board_$id.png")
    }

    /** Alavancas, portas lógicas e lâmpadas. */
    @Test fun tabuleiro_a2_04() = board("a2-04", 5)

    /** Válvula, cano, tanque e porta. */
    @Test fun tabuleiro_a2_03() = board("a2-03", 7)

    /** Esferas e receptores coloridos. */
    @Test fun tabuleiro_a3_02() = board("a3-02", 3)

    /** Modo daltônico: símbolos maiores. */
    @Test fun tabuleiro_a3_04_daltonico() = board("a3-04", 0, colorblind = true)

    @Test
    fun tela_a1_01_vitoria_escuro() {
        val s = stateFor("a1-01", index = 6).copy(inspectorOpen = true)
        compose.setContent {
            LogiBotTheme(darkTheme = true) {
                Surface(Modifier.fillMaxSize()) { GameContent(s, onEvent = {}, onBack = {}) }
            }
        }
        compose.onRoot().captureRoboImage("src/test/screenshots/game_a1_01_solved_dark.png")
    }
}
