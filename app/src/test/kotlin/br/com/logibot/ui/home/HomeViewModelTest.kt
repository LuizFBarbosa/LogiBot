package br.com.logibot.ui.home

import app.cash.turbine.test
import br.com.logibot.data.progress.SolveResult
import br.com.logibot.engine.Engine
import br.com.logibot.engine.program.Program
import br.com.logibot.testing.FakeProgressRepository
import br.com.logibot.testing.FakeSettingsRepository
import br.com.logibot.testing.FileLevelRepository
import br.com.logibot.testing.MainDispatcherExtension
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension

class HomeViewModelTest {

    @JvmField
    @RegisterExtension
    val mainDispatcher = MainDispatcherExtension()

    private val levels = FileLevelRepository()

    @Test
    fun `estado inicial e carregando`() {
        val vm = HomeViewModel(FakeSettingsRepository(), FakeProgressRepository(levels), levels)
        assertTrue(vm.uiState.value.loading)
        assertEquals(Engine.LEVEL_SCHEMA_VERSION, vm.uiState.value.engineSchema)
    }

    @Test
    fun `reflete configuracoes, Luz total e brilho do capitulo`() = runTest {
        val settings = FakeSettingsRepository()
        val progress = FakeProgressRepository(levels)
        val vm = HomeViewModel(settings, progress, levels)

        vm.uiState.test {
            var item = awaitItem()
            while (item.loading) item = awaitItem()
            assertFalse(item.reduceMotion)
            assertEquals(0, item.totalLuz)

            settings.update { it.copy(reduceMotion = true) }
            assertTrue(awaitItem().reduceMotion)

            progress.recordSolved(SolveResult("a1-02", "h", Program.EMPTY, 6, 6, 100, 3))
            // perfil e brilho chegam em emissões separadas do combine
            var after = awaitItem()
            while (after.brainGlow == 0f || after.totalLuz == 0) after = awaitItem()
            assertEquals(100, after.totalLuz)
            assertEquals(100f / 2020f, after.brainGlow, 1e-6f) // 20 fases no capítulo 1 + 2 bônus do Prever
            cancelAndIgnoreRemainingEvents()
        }
    }
}
