package br.com.logibot.engine.metrics

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

/** Tabela de exemplos das fórmulas da seção 9 (a mesma de DECISIONS.md). */
class BrainMetricsTest {

    @ParameterizedTest(name = "par {0}/{1}, usado {2}/{3} -> Luz {4}, ⭐{5}")
    @CsvSource(
        // parSlots, parTicks, slots, ticks, luz, estrelas
        "6, 6, 6, 6, 100, 3",      // no par
        "6, 6, 8, 6, 93, 1",       // S=0.75 -> 92.5 arredonda para 93
        "6, 6, 6, 9, 93, 2",       // T=2/3 -> 93.33
        "9, 24, 12, 18, 93, 1",    // a1-06 com 3 laços soltos: menos ticks não compensa slots
        "9, 24, 18, 18, 85, 1",    // a1-06 sem laços: S=0.5 -> 85
        "9, 24, 9, 24, 100, 3",    // a1-06 com aninhamento (regra A.7 garante ⭐3)
        "4, 11, 11, 11, 81, 1",    // a1-04 sem laço (se coubesse): 80.9
        "10, 14, 20, 28, 75, 1",   // S=T=0.5
        "3, 3, 300, 300, 51, 1",   // 50.5 arredonda para cima (meio para cima, aritmética exata)
        "3, 3, 600, 600, 50, 1",   // piso tende a 50
        "6, 6, 4, 4, 100, 3",      // abaixo do par: limitado a 1
    )
    fun `luz e estrelas`(ps: Int, pt: Int, s: Int, t: Int, luz: Int, stars: Int) {
        assertEquals(luz, BrainMetrics.luz(ps, pt, s, t))
        assertEquals(stars, BrainMetrics.stars(ps, pt, s, t))
    }

    @Test
    fun `luz 100 equivale a 3 estrelas`() {
        for (s in 1..20) for (t in 1..30) {
            val luz = BrainMetrics.luz(6, 10, s, t)
            assertEquals(luz == 100, BrainMetrics.stars(6, 10, s, t) == 3, "s=$s t=$t")
            assertTrue(luz in 50..100)
        }
    }

    @Test
    fun `bonus prever e luz maxima`() {
        assertEquals(110, BrainMetrics.luzWithBonus(100, true))
        assertEquals(100, BrainMetrics.luzWithBonus(100, false))
        assertEquals(110, BrainMetrics.maxLuz(true))
        assertEquals(100, BrainMetrics.maxLuz(false))
    }

    @Test
    fun `zonas de memoria`() {
        assertEquals(MemoryZone.OPTIMAL, BrainMetrics.memoryZone(6, 6, 8))
        assertEquals(MemoryZone.ABOVE_PAR, BrainMetrics.memoryZone(7, 6, 8))
        assertEquals(MemoryZone.ABOVE_PAR, BrainMetrics.memoryZone(8, 6, 8))
        assertEquals(MemoryZone.BLOCKED, BrainMetrics.memoryZone(9, 6, 8))
        assertEquals(0.75, BrainMetrics.memoryFraction(6, 8))
    }

    @Test
    fun `bateria e brilho`() {
        assertEquals(1.0, BrainMetrics.battery(0, 30))
        assertEquals(0.5, BrainMetrics.battery(15, 30))
        assertEquals(0.0, BrainMetrics.battery(40, 30))
        assertEquals(0.5, BrainMetrics.brilho(1, 2))
        assertEquals(0.0, BrainMetrics.brilho(0, 0))
        assertEquals(30, BrainMetrics.defaultEnergyBudget(6))
        assertEquals(96, BrainMetrics.defaultEnergyBudget(24))
    }

    @Test
    fun `brilho do capitulo e evolucao em 0,60`() {
        val allMin = List(8) { LevelLuz(50, 100) }
        assertEquals(0.5, BrainMetrics.chapterBrilho(allMin))
        assertFalse(BrainMetrics.moduleEvolved(BrainMetrics.chapterBrilho(allMin)))

        // a1-01 e a1-07 têm Prever (máx. 110): 2×110 + 6×100 = 820; 60% = 492
        val maxes = listOf(110, 100, 100, 100, 100, 100, 110, 100)
        val some = maxes.mapIndexed { i, m -> LevelLuz(if (i < 4) 100 else 23, m) } // 400 + 92 = 492
        assertEquals(0.6, BrainMetrics.chapterBrilho(some), 1e-12)
        assertTrue(BrainMetrics.moduleEvolved(BrainMetrics.chapterBrilho(some)))
        assertEquals(0.0, BrainMetrics.chapterBrilho(emptyList()))
    }
}
