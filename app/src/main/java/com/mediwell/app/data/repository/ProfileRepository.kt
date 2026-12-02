package com.mediwell.app.data.repository

import com.mediwell.app.data.model.AllergyRecord
import com.mediwell.app.data.model.PatientProfile
import com.mediwell.app.util.AppResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

class ProfileRepository(private val privateVault: PrivateVaultRepository? = null) {
    suspend fun fetchProfile(userId: String): AppResult<PatientProfile?> = withContext(Dispatchers.IO) {
        runCatching { requireNotNull(privateVault).read(userId).profile }
            .fold({ AppResult.Success(it) }, { AppResult.Error("Failed to load profile: ${it.localizedMessage}", it) })
    }

    suspend fun hasSeenOnboarding(userId: String): Boolean = withContext(Dispatchers.IO) {
        runCatching { requireNotNull(privateVault).read(userId).profile?.hasSeenOnboarding == true }.getOrDefault(false)
    }

    suspend fun markOnboardingSeen(userId: String) = withContext(Dispatchers.IO) {
        requireNotNull(privateVault).update(userId) { document ->
            val profile = document.profile ?: PatientProfile(userId = userId)
            document.copy(profile = profile.copy(hasSeenOnboarding = true))
        }
    }

    suspend fun upsertProfile(profile: PatientProfile): AppResult<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            requireNotNull(privateVault).update(profile.userId) { document ->
                document.copy(profile = profile.copy(
                    fullName = profile.fullName?.trim()?.ifBlank { null },
                    phone = profile.phone?.trim()?.ifBlank { null },
                    dateOfBirth = profile.dateOfBirth?.trim()?.ifBlank { null },
                    city = profile.city?.trim()?.ifBlank { null }
                ))
            }
        }.fold({ AppResult.Success(Unit) }, { AppResult.Error("Failed to save profile: ${it.localizedMessage}", it) })
    }

    suspend fun fetchAllergies(userId: String): AppResult<List<AllergyRecord>> = withContext(Dispatchers.IO) {
        runCatching { requireNotNull(privateVault).read(userId).allergies }
            .fold({ AppResult.Success(it) }, { AppResult.Error("Failed to load allergies: ${it.localizedMessage}", it) })
    }

    suspend fun upsertAllergy(record: AllergyRecord): AppResult<AllergyRecord> = withContext(Dispatchers.IO) {
        val name = record.allergenName.trim()
        if (name.isBlank()) return@withContext AppResult.Error("Allergen name cannot be empty.")
        runCatching {
            var saved: AllergyRecord? = null
            requireNotNull(privateVault).update(record.userId) { document ->
                val existing = document.allergies.firstOrNull { it.id == record.id && record.id.isNotBlank() }
                val next = record.copy(
                    id = existing?.id ?: record.id.takeIf { it.isNotBlank() && it.toLongOrNull() == null } ?: UUID.randomUUID().toString(),
                    allergenName = name,
                    reaction = record.reaction?.trim()?.ifBlank { null },
                    createdAt = existing?.createdAt ?: record.createdAt ?: timestamp(),
                    updatedAt = timestamp()
                )
                saved = next
                document.copy(allergies = if (existing == null) document.allergies + next else document.allergies.map { if (it.id == existing.id) next else it })
            }
            saved ?: error("Could not save allergy.")
        }.fold({ AppResult.Success(it) }, { AppResult.Error("Failed to save allergy: ${it.localizedMessage}", it) })
    }

    suspend fun deleteAllergy(allergyId: String, userId: String): AppResult<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            requireNotNull(privateVault).update(userId) { document ->
                document.copy(allergies = document.allergies.filterNot { it.id == allergyId })
            }
        }.fold({ AppResult.Success(Unit) }, { AppResult.Error("Failed to delete allergy: ${it.localizedMessage}", it) })
    }

    private fun timestamp() = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).format(Date())
}
