package com.mediwell.app.data.repository

import android.util.Log
import com.mediwell.app.data.client.SupabaseClientProvider
import com.mediwell.app.data.model.AllergyRecord
import com.mediwell.app.data.model.PatientProfile
import com.mediwell.app.util.AppResult
import com.mediwell.app.util.Config
import io.github.jan.supabase.postgrest.from
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
private data class ProfileRow(
    @SerialName("user_id") val userId: String,
    @SerialName("full_name") val fullName: String? = null,
    val phone: String? = null,
    @SerialName("date_of_birth") val dateOfBirth: String? = null,
    val city: String? = null,
    @SerialName("allow_data_use") val allowDataUse: Boolean = false,
    @SerialName("allow_sharing") val allowSharing: Boolean = false,
    @SerialName("has_seen_onboarding") val hasSeenOnboarding: Boolean = false
)

@Serializable
private data class ConditionRow(
    @SerialName("user_id") val userId: String,
    val category: String,
    @SerialName("condition_name") val conditionName: String
)

@Serializable
private data class OtherMedicineRow(
    @SerialName("user_id") val userId: String,
    @SerialName("medicine_name") val medicineName: String
)

@Serializable
private data class AllergyRow(
    @SerialName("id") @EncodeDefault(EncodeDefault.Mode.NEVER) val id: Long = 0,
    @SerialName("user_id") val userId: String,
    @SerialName("allergen_name") val allergenName: String,
    val reaction: String? = null,
    val severity: String = "Not specified",
    @SerialName("created_at") val createdAt: String? = null
)

@Serializable
private data class AllergyWrite(
    @SerialName("user_id") val userId: String,
    @SerialName("allergen_name") val allergenName: String,
    val reaction: String? = null,
    val severity: String = "Not specified"
)

class ProfileRepository {
    private val tag = "ProfileRepository"

    suspend fun fetchProfile(userId: String): AppResult<PatientProfile?> = withContext(Dispatchers.IO) {
        if (!Config.isSupabaseConfigured) return@withContext AppResult.Success(null)
        try {
            val row = SupabaseClientProvider.client.from("patient_profiles")
                .select { filter { eq("user_id", userId) } }
                .decodeSingleOrNull<ProfileRow>()
            val conditions = SupabaseClientProvider.client.from("patient_conditions")
                .select { filter { eq("user_id", userId) } }.decodeList<ConditionRow>()
            val otherMeds = SupabaseClientProvider.client.from("patient_other_medicines")
                .select { filter { eq("user_id", userId) } }.decodeList<OtherMedicineRow>()
            AppResult.Success(row?.let {
                PatientProfile(
                    userId = it.userId,
                    fullName = it.fullName,
                    phone = it.phone,
                    dateOfBirth = it.dateOfBirth,
                    city = it.city,
                    medicalConditions = conditions.filter { c -> c.category == "medical" }.map { c -> c.conditionName },
                    kidneyConditions = conditions.filter { c -> c.category == "kidney" }.map { c -> c.conditionName },
                    liverConditions = conditions.filter { c -> c.category == "liver" }.map { c -> c.conditionName },
                    otherMedicines = otherMeds.map { m -> m.medicineName },
                    consentDataUse = it.allowDataUse,
                    consentShareProfessional = it.allowSharing,
                    hasSeenOnboarding = it.hasSeenOnboarding
                )
            })
        } catch (e: Exception) {
            Log.e(tag, "fetchProfile error: ${e.message}", e)
            AppResult.Error("Failed to load profile: ${e.localizedMessage}", e)
        }
    }

    suspend fun hasSeenOnboarding(userId: String): Boolean = withContext(Dispatchers.IO) {
        if (!Config.isSupabaseConfigured) return@withContext false
        runCatching { SupabaseClientProvider.client.from("patient_profiles").select { filter { eq("user_id", userId) } }.decodeSingleOrNull<ProfileRow>()?.hasSeenOnboarding ?: false }.getOrDefault(false)
    }

    suspend fun markOnboardingSeen(userId: String) = withContext(Dispatchers.IO) {
        val existing = runCatching { SupabaseClientProvider.client.from("patient_profiles").select { filter { eq("user_id", userId) } }.decodeSingleOrNull<ProfileRow>() }.getOrNull()
        if (existing == null) SupabaseClientProvider.client.from("patient_profiles").insert(OnboardingFlagRow(userId, true))
        else SupabaseClientProvider.client.from("patient_profiles").update({ set("has_seen_onboarding", true) }) { filter { eq("user_id", userId) } }
    }

    suspend fun upsertProfile(profile: PatientProfile): AppResult<Unit> = withContext(Dispatchers.IO) {
        if (!Config.isSupabaseConfigured) return@withContext AppResult.Error("Backend is not configured.")
        try {
            SupabaseClientProvider.client.from("patient_profiles").upsert(
                ProfileRow(
                    userId = profile.userId,
                    fullName = profile.fullName?.trim()?.ifBlank { null },
                    phone = profile.phone?.trim()?.ifBlank { null },
                    dateOfBirth = profile.dateOfBirth?.trim()?.ifBlank { null },
                    city = profile.city?.trim()?.ifBlank { null },
                    allowDataUse = profile.consentDataUse,
                    allowSharing = profile.consentShareProfessional,
                    hasSeenOnboarding = profile.hasSeenOnboarding
                )
            ) { onConflict = "user_id" }

            val conditions = buildList {
                profile.medicalConditions.forEach { add(ConditionRow(profile.userId, "medical", it.trim())) }
                profile.kidneyConditions.forEach { add(ConditionRow(profile.userId, "kidney", it.trim())) }
                profile.liverConditions.forEach { add(ConditionRow(profile.userId, "liver", it.trim())) }
            }.filter { it.conditionName.isNotBlank() }
            SupabaseClientProvider.client.from("patient_conditions").delete { filter { eq("user_id", profile.userId) } }
            if (conditions.isNotEmpty()) SupabaseClientProvider.client.from("patient_conditions").insert(conditions)

            val otherMeds = profile.otherMedicines.map { it.trim() }.filter { it.isNotBlank() }
                .map { OtherMedicineRow(profile.userId, it) }
            SupabaseClientProvider.client.from("patient_other_medicines").delete { filter { eq("user_id", profile.userId) } }
            if (otherMeds.isNotEmpty()) SupabaseClientProvider.client.from("patient_other_medicines").insert(otherMeds)

            AppResult.Success(Unit)
        } catch (e: Exception) {
            Log.e(tag, "upsertProfile error: ${e.message}", e)
            AppResult.Error("Failed to save profile: ${e.localizedMessage}", e)
        }
    }

    suspend fun fetchAllergies(userId: String): AppResult<List<AllergyRecord>> = withContext(Dispatchers.IO) {
        if (!Config.isSupabaseConfigured) return@withContext AppResult.Success(emptyList())
        try {
            val records = SupabaseClientProvider.client.from("patient_allergies")
                .select { filter { eq("user_id", userId) } }.decodeList<AllergyRow>()
            AppResult.Success(records.map { it.toDomain() })
        } catch (e: Exception) {
            Log.e(tag, "fetchAllergies error: ${e.message}", e)
            AppResult.Error("Failed to load allergies: ${e.localizedMessage}", e)
        }
    }

    suspend fun upsertAllergy(record: AllergyRecord): AppResult<AllergyRecord> = withContext(Dispatchers.IO) {
        if (!Config.isSupabaseConfigured) return@withContext AppResult.Error("Backend is not configured.")
        val name = record.allergenName.trim()
        if (name.isBlank()) return@withContext AppResult.Error("Allergen name cannot be empty.")
        try {
            val payload = AllergyWrite(record.userId, name, record.reaction?.trim()?.ifBlank { null }, record.severity)
            val id = record.id.toLongOrNull()
            if (id == null) {
                SupabaseClientProvider.client.from("patient_allergies").insert(payload)
            } else {
                SupabaseClientProvider.client.from("patient_allergies").update({
                    set("allergen_name", name)
                    set("reaction", payload.reaction)
                    set("severity", payload.severity)
                }) { filter { eq("id", id); eq("user_id", record.userId) } }
            }
            val saved = SupabaseClientProvider.client.from("patient_allergies")
                .select { filter { eq("user_id", record.userId); eq("allergen_name", name) } }
                .decodeList<AllergyRow>().lastOrNull()
                ?: return@withContext AppResult.Error("Allergy was not returned after saving.")
            AppResult.Success(saved.toDomain())
        } catch (e: Exception) {
            Log.e(tag, "upsertAllergy error: ${e.message}", e)
            AppResult.Error("Failed to save allergy: ${e.localizedMessage}", e)
        }
    }

    suspend fun deleteAllergy(allergyId: String, userId: String): AppResult<Unit> = withContext(Dispatchers.IO) {
        if (!Config.isSupabaseConfigured) return@withContext AppResult.Error("Backend is not configured.")
        val id = allergyId.toLongOrNull() ?: return@withContext AppResult.Error("Invalid allergy record.")
        try {
            SupabaseClientProvider.client.from("patient_allergies").delete {
                filter { eq("id", id); eq("user_id", userId) }
            }
            AppResult.Success(Unit)
        } catch (e: Exception) {
            Log.e(tag, "deleteAllergy error: ${e.message}", e)
            AppResult.Error("Failed to delete allergy: ${e.localizedMessage}", e)
        }
    }

    private fun AllergyRow.toDomain() = AllergyRecord(
        id = id.toString(), userId = userId, allergenName = allergenName,
        reaction = reaction, severity = severity, createdAt = createdAt
    )
}

@Serializable
private data class OnboardingFlagRow(@SerialName("user_id") val userId: String, @SerialName("has_seen_onboarding") val hasSeen: Boolean)
