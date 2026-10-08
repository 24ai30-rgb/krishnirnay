package com.krishinirnay.data

import com.krishinirnay.core.data.firebase.FarmerCloudProfileRepository
import com.krishinirnay.core.data.local.FarmerProfileRepositoryImpl
import com.krishinirnay.core.data.local.FarmerProfileStore
import com.krishinirnay.core.data.model.FarmerProfile
import com.krishinirnay.core.data.repository.AuthRepository
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A farmer who has not entered anything yet must never be shown somebody else's
 * data. The repository used to seed a demo farmer ("Sanjay Patil, Kolhapur, 2
 * acres") — which leaked into Onboarding and the dashboard for any new user who
 * logged in on a fresh install without a cloud profile (RegisterViewModel already
 * seeds a blank profile for the same reason).
 */
class FarmerProfileRepositoryDefaultTest {

    private fun repoWith(saved: FarmerProfile?): FarmerProfileRepositoryImpl {
        val store = mockk<FarmerProfileStore>(relaxed = true)
        coEvery { store.load() } returns saved
        return FarmerProfileRepositoryImpl(
            scope = CoroutineScope(UnconfinedTestDispatcher()),
            store = store,
            authRepository = mockk(relaxed = true),
            cloudProfileRepository = mockk<FarmerCloudProfileRepository>(relaxed = true),
        )
    }

    @Test
    fun `a fresh install has no farmer data at all`() = runTest(UnconfinedTestDispatcher()) {
        val profile = repoWith(saved = null).profile.value

        assertEquals("", profile.name)
        assertEquals("", profile.phone)
        assertEquals("", profile.location)
        assertEquals(0f, profile.farmSizeAcres)
        assertTrue(profile.crops.isEmpty())
        assertFalse(profile.farmLocation.isUsable())
    }

    @Test
    fun `a saved profile still replaces the empty default`() = runTest(UnconfinedTestDispatcher()) {
        val saved = FarmerProfile(name = "Ramesh", phone = "9000000000", location = "Pune, Maharashtra", farmSizeAcres = 3f, crops = listOf("Wheat"))

        assertEquals("Ramesh", repoWith(saved).profile.value.name)
    }
}
