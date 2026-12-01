package com.mediwell.app

import androidx.compose.material3.Text
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.lifecycle.SavedStateHandle
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mediwell.app.data.preferences.OnboardingStore
import com.mediwell.app.data.repository.MedicationRepository
import com.mediwell.app.data.repository.ProfileRepository
import com.mediwell.app.data.repository.ReportRepository
import com.mediwell.app.data.repository.SafetyEngineRepository
import com.mediwell.app.ui.navigation.MediwellNavHost
import com.mediwell.app.ui.navigation.Screen
import com.mediwell.app.ui.navigation.StartDestinationResolver
import com.mediwell.app.ui.navigation.StartupAuthState
import com.mediwell.app.ui.screens.medication.MedicationViewModel
import com.mediwell.app.ui.theme.MediwellTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PrescriptionsScanNavigationTest {

    @get:Rule
    val composeRule = createComposeRule()

    private class InMemoryOnboardingStore(initialUserId: String) : OnboardingStore {
        private val seen = mutableSetOf(initialUserId)
        override suspend fun hasSeenOnboarding(userId: String): Boolean = userId in seen
        override suspend fun markOnboardingSeen(userId: String) {
            seen.add(userId)
        }
    }

    @Test
    fun returningFromCameraAcrossRecreationKeepsUserInPrescriptionsNeverOnboarding() {
        val userId = "11111111-1111-1111-1111-111111111111"
        val authFlow = MutableStateFlow<StartupAuthState>(StartupAuthState.Loading)
        val resolver = StartDestinationResolver(
            onboardingStore = InMemoryOnboardingStore(userId),
            hasRemoteOnboarding = { false },
            markRemoteOnboarding = {}
        )
        val medicationRepository = MedicationRepository()
        val safetyEngine = SafetyEngineRepository()
        val reportRepository = ReportRepository()
        val profileRepository = ProfileRepository()

        var activeNavController: NavHostController? = null
        val restorationTester = StateRestorationTester(composeRule)

        restorationTester.setContent {
            val navController = rememberNavController()
            activeNavController = navController
            MediwellTheme {
                MediwellNavHost(
                    navController = navController,
                    authStateFlow = authFlow,
                    initialAuthState = authFlow.value,
                    resolveCurrentUserId = { (authFlow.value as? StartupAuthState.Authenticated)?.userId },
                    onSignOutAction = {},
                    authRepository = null,
                    medicationRepository = medicationRepository,
                    safetyEngine = safetyEngine,
                    reportRepository = reportRepository,
                    profileRepository = profileRepository,
                    startDestinationResolver = resolver,
                    prescriptionsContent = { _, _, _ ->
                        Text("Prescriptions Scan Screen")
                    }
                )
            }
        }

        // Session finishes loading -> already-onboarded user starts on Dashboard, not Onboarding.
        authFlow.value = StartupAuthState.Authenticated(userId)
        composeRule.waitForIdle()
        assertEquals(Screen.Dashboard.route, activeNavController?.currentDestination?.route)

        // Navigate into Prescriptions scan flow.
        composeRule.runOnUiThread {
            activeNavController?.navigate(Screen.Prescriptions.route)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Prescriptions Scan Screen").assertIsDisplayed()
        assertEquals(Screen.Prescriptions.route, activeNavController?.currentDestination?.route)

        // Simulate Activity/process recreation while camera is open:
        // session transiently returns to Loading before storage restores Authenticated.
        authFlow.value = StartupAuthState.Loading
        restorationTester.emulateSavedInstanceStateRestore()
        composeRule.waitForIdle()

        // Session finishes restoring after process restart.
        authFlow.value = StartupAuthState.Authenticated(userId)
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Prescriptions Scan Screen").assertIsDisplayed()
        assertEquals(Screen.Prescriptions.route, activeNavController?.currentDestination?.route)
        composeRule.onNodeWithText("Get Started").assertDoesNotExist()
    }

    @Test
    fun medicationViewModelRestoresPendingPhotoUriAndFormFromSavedStateHandle() {
        val userId = "11111111-1111-1111-1111-111111111111"
        val savedStateHandle = SavedStateHandle()
        val repository = MedicationRepository()
        val expectedUri = "content://com.mediwell.app.fileprovider/prescription_images/rx_scan_1.jpg"

        composeRule.runOnUiThread {
            val initialVm = MedicationViewModel(repository, userId, savedStateHandle)
            initialVm.setPendingPhotoUri(expectedUri)
            initialVm.updateName("Metformin")
            initialVm.updateDose("500 mg")
            initialVm.updateFrequency("Twice daily")

            val restoredVm = MedicationViewModel(repository, userId, savedStateHandle)
            assertEquals(expectedUri, restoredVm.getPendingPhotoUri())
            assertEquals("Metformin", restoredVm.form.value.name)
            assertEquals("500 mg", restoredVm.form.value.dose)
            assertEquals("Twice daily", restoredVm.form.value.frequency)
        }
    }
}
