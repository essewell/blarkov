package com.blarkov.game.core

import org.junit.Assert.assertEquals
import org.junit.Test

class WordsTest {
    @Test fun bigPricesGoToFifty() {
        assertEquals(58_500, Words.roundPrice(58_499))
        assertEquals(7_000, Words.roundPrice(7_019))
        assertEquals(1_950, Words.roundPrice(1_950))
    }

    @Test fun smallPricesStayHonest() {
        assertEquals(18, Words.roundPrice(18))
        assertEquals(52, Words.roundPrice(52))
        assertEquals(260, Words.roundPrice(262))
    }

    @Test fun countsReadAsSentences() {
        assertEquals("Bandage", Words.counted(Catalog.BANDAGE, 1))
        assertEquals("3 bandages", Words.counted(Catalog.BANDAGE, 3))
        assertEquals("60 rounds of 5.45 FMJ", Words.counted(Catalog.A545_FMJ, 60))
    }

    @Test fun taskTextSaysPutDownNotLose() {
        val all = Tasks.all.flatMap { t -> t.objectives.map { it.text } }
        assertEquals(emptyList<String>(), all.filter { it.startsWith("Lose") })
    }
}
