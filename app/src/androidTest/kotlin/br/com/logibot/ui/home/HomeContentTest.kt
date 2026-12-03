package br.com.logibot.ui.home

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import br.com.logibot.R
import br.com.logibot.ui.theme.LogiBotTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HomeContentTest {

    @get:Rule
    val rule = createComposeRule()

    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun mostraMenuEDisparaJogar() {
        var plays = 0
        rule.setContent {
            LogiBotTheme { HomeContent(HomeUiState(loading = false), onPlay = { plays++ }, onChapters = {}, onSettings = {}) }
        }
        rule.onNodeWithContentDescription(ctx.getString(R.string.cd_brain_logo)).assertExists()
        rule.onNodeWithText(ctx.getString(R.string.home_play)).assertIsEnabled().performClick()
        assertEquals(1, plays)
    }

    @Test
    fun jogarDesabilitadoEnquantoCarrega() {
        rule.setContent {
            LogiBotTheme { HomeContent(HomeUiState(loading = true), {}, {}, {}) }
        }
        rule.onNodeWithText(ctx.getString(R.string.home_play)).assertIsNotEnabled()
    }
}
