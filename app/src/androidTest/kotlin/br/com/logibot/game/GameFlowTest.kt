package br.com.logibot.game

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.lifecycle.SavedStateHandle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import br.com.logibot.R
import br.com.logibot.data.levels.AssetLevelRepository
import br.com.logibot.data.settings.AppSettings
import br.com.logibot.data.settings.SettingsRepository
import br.com.logibot.game.ui.GameScreen
import br.com.logibot.testing.MemoryProgress
import br.com.logibot.testing.StaticSettings
import br.com.logibot.ui.theme.LogiBotTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Fluxo completo: montar → Executar → arrastar o scrubber → vitória. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class GameFlowTest {

    @get:Rule
    val rule = createComposeRule()

    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun montarExecutarArrastarEVencer() {
        val vm = GameViewModel(
            SavedStateHandle(mapOf("levelId" to "a1-01")),
            AssetLevelRepository(ctx), StaticSettings(), MemoryProgress(AssetLevelRepository(ctx)),
            Dispatchers.Default,
        )
        rule.setContent { LogiBotTheme { GameScreen(onBack = {}, viewModel = vm) } }
        rule.waitUntilAtLeastOneExists(hasTestTag("palette-ANDAR"), 5_000)

        // montar: ANDAR, PEGAR, ANDAR ×3, SOLTAR
        for (c in listOf("ANDAR", "PEGAR", "ANDAR", "ANDAR", "ANDAR", "SOLTAR")) {
            rule.onNodeWithTag("palette-$c").performClick()
        }
        rule.waitUntil(2_000) { vm.state.value.slotsUsed == 6 }

        // executar e arrastar a linha do tempo (de volta ao início e depois até o fim)
        rule.onNodeWithTag("run").performClick()
        rule.waitUntil(5_000) { vm.state.value.trace != null }
        rule.onNodeWithTag("timeline").performTouchInput { swipeLeft() }
        rule.waitUntil(2_000) { vm.state.value.index == 0 }
        rule.onNodeWithTag("timeline").performTouchInput { swipeRight() }

        // vitória
        rule.waitUntilAtLeastOneExists(hasText(ctx.getString(R.string.outcome_solved)), 5_000)
    }
}
