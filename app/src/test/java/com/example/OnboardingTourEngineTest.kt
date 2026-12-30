package com.example

import com.example.data.ErpDestination
import com.example.data.OnboardingTourEngine
import com.example.data.OnboardingTourProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OnboardingTourEngineTest {

    @Test
    fun resolveTourProfile_mapsAdminAndDepartmentsAccurately() {
        assertEquals(
            OnboardingTourProfile.ADMIN,
            OnboardingTourEngine.resolveTourProfile(role = "staff", department = "Store", isAdmin = true)
        )
        assertEquals(
            OnboardingTourProfile.ADMIN,
            OnboardingTourEngine.resolveTourProfile(role = "Admin", department = "")
        )
        assertEquals(
            OnboardingTourProfile.STORE,
            OnboardingTourEngine.resolveTourProfile(role = "staff", department = "Warehouse & Store")
        )
        assertEquals(
            OnboardingTourProfile.PRODUCTION,
            OnboardingTourEngine.resolveTourProfile(role = "operator", department = "Machining Shop")
        )
        assertEquals(
            OnboardingTourProfile.QUALITY,
            OnboardingTourEngine.resolveTourProfile(role = "staff", department = "QC & NDT Testing")
        )
        assertEquals(
            OnboardingTourProfile.ACCOUNTS,
            OnboardingTourEngine.resolveTourProfile(role = "staff", department = "Finance & GST Billing")
        )
        assertEquals(
            OnboardingTourProfile.GENERAL,
            OnboardingTourEngine.resolveTourProfile(role = "viewer", department = "Dispatch Coordination")
        )
    }

    @Test
    fun buildTourSteps_returnsUniqueNonEmptyStepsForEveryProfile() {
        OnboardingTourProfile.entries.forEach { profile ->
            val steps = OnboardingTourEngine.buildTourSteps(profile)
            assertTrue("Profile $profile should have 4-5 steps", steps.size in 4..5)
            assertEquals("Step IDs must be unique for $profile", steps.size, steps.map { it.id }.toSet().size)
            steps.forEach { step ->
                assertTrue(step.title.isNotBlank())
                assertTrue(step.description.isNotBlank())
                assertTrue(step.actionLabel.isNotBlank())
                assertTrue(step.shortcutHint.isNotBlank())
            }
        }
        assertEquals(
            ErpDestination.USER_MASTER,
            OnboardingTourEngine.buildTourSteps(OnboardingTourProfile.ADMIN)[1].targetDestination
        )
    }

    @Test
    fun stepNavigation_clampsBounds() {
        assertEquals(0, OnboardingTourEngine.prevStepIndex(0))
        assertEquals(1, OnboardingTourEngine.prevStepIndex(2))
        assertEquals(1, OnboardingTourEngine.nextStepIndex(0, 4))
        assertEquals(3, OnboardingTourEngine.nextStepIndex(3, 4))
        assertEquals(0, OnboardingTourEngine.nextStepIndex(2, 0))
    }

    @Test
    fun completedUidsSerialization_roundTripsCleanly() {
        val raw = OnboardingTourEngine.serializeCompletedUids(setOf("u2", " u1 ", "", "u1"))
        assertEquals("u1,u2", raw)
        val parsed = OnboardingTourEngine.parseCompletedUids(raw)
        assertTrue(parsed.contains("u1"))
        assertTrue(parsed.contains("u2"))
        assertFalse(parsed.contains("u3"))
    }
}
