package com.krishinirnay.network

import com.krishinirnay.core.network.OpenMeteoDirect
import com.krishinirnay.core.network.WeatherApiService
import com.krishinirnay.core.network.dto.WeatherResponseDto
import com.krishinirnay.core.network.or
import io.mockk.coEvery
import io.mockk.mockk
import java.io.IOException
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response

/** Weather with and without the KrishiNirnay server. */
class WithoutServerTest {
    private fun file(name: String) = javaClass.getResource("/weather/$name")!!.readText()
    private val raw = file("open_meteo.json")
    private val asked = mutableListOf<HttpUrl>()

    private fun direct(places: String = """{"results":[]}""") = OpenMeteoDirect { url ->
        asked += url
        if (url.host.startsWith("geocoding")) places else raw
    }

    @Test
    fun `the phone reads the weather exactly as the server does`() = runTest {
        val server = Json { ignoreUnknownKeys = true }.decodeFromString<WeatherResponseDto>(file("server_answer.json"))
        assertEquals(server, direct().getWeather("Maharashtra", "Nagpur", 21.1458, 79.0882).body())
    }

    @Test
    fun `only a rounded place leaves the phone`() = runTest {
        direct().getWeather("Maharashtra", "Nagpur", 21.145812, 79.088155)
        val url = asked.single()
        assertEquals("21.15", url.queryParameter("latitude"))
        assertEquals("79.09", url.queryParameter("longitude"))
        assertTrue("Nagpur" !in url.toString())
    }

    @Test
    fun `without coordinates the district is looked up inside the farmer's state`() = runTest {
        val two = """{"results":[{"name":"Aurangabad","admin1":"Bihar","latitude":24.7,"longitude":84.3},
            {"name":"Aurangabad","admin1":"Maharashtra","latitude":19.87,"longitude":75.34}]}"""
        assertEquals("Aurangabad, Maharashtra", direct(two).getWeather("Maharashtra", "Aurangabad").body()!!.location_label)
        assertEquals("19.87", asked.last().queryParameter("latitude"))
        assertThrows(IOException::class.java) { kotlinx.coroutines.runBlocking { direct().getWeather("Maharashtra", "Nowhere") } }
    }

    @Test
    fun `a page that is not weather is an error, not a forecast`() {
        for (page in listOf("<html>Please log in</html>", """{"current":{}}""")) {
            assertThrows(IOException::class.java) { kotlinx.coroutines.runBlocking { OpenMeteoDirect { page }.getWeather("", null, 21.0, 79.0) } }
        }
    }

    @Test
    fun `the phone steps in only when the server cannot be reached`() = runTest {
        val phone = direct()
        val gone = mockk<WeatherApiService> { coEvery { getWeather(any(), any(), any(), any()) } throws IOException("no server") }
        assertEquals("open-meteo.com", gone.or(phone).getWeather("Maharashtra", "Nagpur", 21.1458, 79.0882).body()!!.source)

        asked.clear()
        val refuses = mockk<WeatherApiService> { coEvery { getWeather(any(), any(), any(), any()) } returns Response.error(503, "{}".toResponseBody()) }
        assertEquals(503, refuses.or(phone).getWeather("Maharashtra", "Nagpur", 21.1458, 79.0882).code())
        assertTrue(asked.isEmpty())
    }
}
