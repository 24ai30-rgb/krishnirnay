package com.krishinirnay.strings

import com.krishinirnay.core.designsystem.strings.EnglishStrings
import com.krishinirnay.core.designsystem.strings.HindiStrings
import com.krishinirnay.core.designsystem.strings.MarathiStrings
import com.krishinirnay.core.designsystem.strings.diseaseName
import com.krishinirnay.core.designsystem.strings.pestName
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every name the server's models can answer must be readable for a Hindi and a Marathi farmer. */
class ScanNamesTest {
    private val devanagari = Regex("[\\u0900-\\u097F]")

    /** The class lists come from the server's own source, so a new class without a translation fails here. */
    private fun names(file: String, pattern: String): Set<String> =
        Regex(pattern).findAll(File("../server/app/services/$file").readText()).map { it.groupValues[1] }.toSet()

    @Test
    fun `all pests have a Hindi and a Marathi name`() {
        val pests = names("pest_model.py", "\\d: \"([a-z_]+)\"")
        assertEquals(10, pests.size)
        pests.forEach { assertTrue(it, devanagari in HindiStrings.pestName(it) && devanagari in MarathiStrings.pestName(it)) }
    }

    @Test
    fun `all diseases have a Hindi and a Marathi name`() {
        val diseases = names("disease_ai/disease_model.py", "\"((?:Apple|Corn|Pepper|Potato|Tomato|Soybean|Wheat)_[^\"]+)\"")
        assertEquals(23 + 4 + 3, diseases.size)
        diseases.forEach { assertTrue(it, devanagari in HindiStrings.diseaseName(it) && devanagari in MarathiStrings.diseaseName(it)) }
    }

    @Test
    fun `both spellings of a result give the same name`() {
        assertEquals("Tomato: late blight", EnglishStrings.diseaseName("Tomato — late blight"))
        assertEquals("Tomato: late blight", EnglishStrings.diseaseName("Tomato_late_blight"))
        assertEquals("टमाटर: पछेती झुलसा", HindiStrings.diseaseName("Tomato_late_blight"))
    }

    @Test
    fun `an unknown name is shown as it is`() = assertEquals("Tomato new thing", HindiStrings.diseaseName("Tomato_new_thing"))
}
