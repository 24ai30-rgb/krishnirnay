package com.krishinirnay.privacy

import com.krishinirnay.core.designsystem.strings.EnglishStrings
import com.krishinirnay.core.designsystem.strings.HindiStrings
import com.krishinirnay.core.designsystem.strings.MarathiStrings
import com.krishinirnay.core.designsystem.strings.consentLines
import com.krishinirnay.core.privacy.MyData
import com.krishinirnay.core.privacy.PrivacyChoices
import java.time.Instant
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class MyDataTest {
    @Test
    fun `the download holds every stored value, readable`() {
        val file = MyData.exportJson(
            mapOf("language" to "mr", "has_seen_how_it_works" to true, "farm_settings_v1" to """{"pumpHp":5.0}""", "broken" to "{oops"),
            JsonPrimitive("could not be read now"), Instant.EPOCH,
        )
        val phone = file["onThisPhone"]!!.jsonObject
        assertEquals(setOf("broken", "farm_settings_v1", "has_seen_how_it_works", "language"), phone.keys)
        assertEquals("5.0", phone["farm_settings_v1"]!!.jsonObject["pumpHp"]!!.jsonPrimitive.content)
        assertEquals("{oops", phone["broken"]!!.jsonPrimitive.content)
        assertEquals("could not be read now", file["online"]!!.jsonPrimitive.content)
        assertEquals(JsonNull, MyData.exportJson(emptyMap(), null, Instant.EPOCH)["online"])
    }

    @Test
    fun `nothing optional is on before the farmer says so`() {
        val fresh = PrivacyChoices()
        assertNull(fresh.agreedAtMillis)
        assertFalse(fresh.useLocation || fresh.sharePestReports)
    }

    @Test
    fun `consent is complete in all three languages`() {
        val lines = listOf(EnglishStrings, HindiStrings, MarathiStrings).map { it.consentLines }
        assertEquals(listOf(4, 4, 4), lines.map { it.size })
        assertEquals(12, lines.flatten().toSet().size)
    }
}
