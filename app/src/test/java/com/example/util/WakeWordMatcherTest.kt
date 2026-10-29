package com.example.util

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class WakeWordMatcherTest {

    @Test
    fun testAcceptedCases() {
        val accepted = listOf(
            "oye adis", "oye adi", "oye adif", "oye adish", "oye adih", "oye adit", "oye adin", 
            "oye agis", "oye agif", "oye agih", "oie adif", "hey adis", "hey agis",
            "oye a dis", "oye a dif", "oye a gis", "oyeadis", "oyeadif", "oyeagis", 
            "¡Oye, Adis!", "oye adiós", "oye adif llama a Juan", "oye agis llama a Juan",
            "oie adis", "hey adis", "ey adis", "oi adis", "eh adis", "ohe adis", "oyeh adis",
            "oye adiz", "oye adiss", "oye adics", "oie agis", "hey adiz", "oye a dios",
            "oye ady", "oye adys", "oyeadios", "oieadios",
            "hola adis", "ok adis"
        )
        for (phrase in accepted) {
            val result = WakeWordMatcher.match(phrase)
            assertTrue("Debería aceptar '$phrase'", result.matched)
        }
    }

    @Test
    fun testRejectedCases() {
        val rejected = listOf(
            "oye agus", "oye adus", "oye adonis", "oye adivina", "oye adidas", "oye adivinar", 
            "oye agustin", "oye agil", "oye ana", 
            "ayer le dije oye adis a mi hermano", "adis", "oye", 
            "hola", "chispa", "oye ad", "oye adiosito", "oye adiestrado"
        )
        for (phrase in rejected) {
            val result = WakeWordMatcher.match(phrase)
            assertFalse("Debería rechazar '$phrase'", result.matched)
        }
    }
}
