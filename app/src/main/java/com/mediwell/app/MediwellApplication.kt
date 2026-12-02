package com.mediwell.app

import android.app.Application
import android.content.Context
import android.util.Log
import com.mediwell.app.data.client.GeminiClient
import com.mediwell.app.data.client.RxNormClient
import com.mediwell.app.data.preferences.DataStoreOnboardingStore
import com.mediwell.app.data.preferences.OnboardingStore
import com.mediwell.app.data.repository.MedicationRepository
import com.mediwell.app.data.repository.ProfileRepository
import com.mediwell.app.data.repository.PrivateVaultRepository
import com.mediwell.app.data.repository.ReportRepository
import com.mediwell.app.data.repository.SafetyEngineRepository
import com.mediwell.app.ui.navigation.StartDestinationResolver

/**
 * Process-scoped dependency container so repositories survive Activity recreation.
 */
class AppContainer(context: Context) {
    val privateVaultRepository: PrivateVaultRepository by lazy { PrivateVaultRepository(context) }
    val rxNormClient: RxNormClient by lazy { RxNormClient() }
    val medicationRepository: MedicationRepository by lazy { MedicationRepository(rxNormClient, privateVaultRepository) }
    val safetyEngine: SafetyEngineRepository by lazy { SafetyEngineRepository() }
    val geminiClient: GeminiClient by lazy { GeminiClient() }
    val reportRepository: ReportRepository by lazy { ReportRepository(geminiClient, privateVault = privateVaultRepository) }
    val profileRepository: ProfileRepository by lazy { ProfileRepository(privateVaultRepository) }
    val onboardingStore: OnboardingStore by lazy { DataStoreOnboardingStore(context) }
    val startDestinationResolver: StartDestinationResolver by lazy {
        StartDestinationResolver(
            onboardingStore = onboardingStore,
            hasRemoteOnboarding = { userId -> profileRepository.hasSeenOnboarding(userId) },
            markRemoteOnboarding = { userId -> profileRepository.markOnboardingSeen(userId) }
        )
    }
}

class MediwellApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        Log.i("Mediwell", "Mediwell Application initialized.")
    }
}
