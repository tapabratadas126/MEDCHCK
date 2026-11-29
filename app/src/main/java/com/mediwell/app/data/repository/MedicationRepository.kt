package com.mediwell.app.data.repository

import android.util.Log
import com.mediwell.app.data.client.RxNormClient
import com.mediwell.app.data.client.SupabaseClientProvider
import com.mediwell.app.data.model.BrandIngredientMapEntity
import com.mediwell.app.data.model.MedicationEntity
import com.mediwell.app.data.model.MedicationInputForm
import com.mediwell.app.data.model.MedicationItem
import com.mediwell.app.data.model.RxNormCacheEntity
import com.mediwell.app.util.AppResult
import com.mediwell.app.util.Config
import io.github.jan.supabase.postgrest.from
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.util.UUID

class MedicationRepository(
    private val rxNormClient: RxNormClient = RxNormClient()
) {
    private val tag = "MedicationRepository"

    // In-memory cache of user's active medications
    private val _medications = MutableStateFlow<List<MedicationItem>>(emptyList())
    val medications: StateFlow<List<MedicationItem>> = _medications.asStateFlow()

    // Local in-memory cache for RxNorm lookups to avoid redundant API calls
    private val localRxNormCache = mutableMapOf<String, String>()

    suspend fun searchMedicineBrands(query: String): List<BrandIngredientMapEntity> = withContext(Dispatchers.IO) {
        try {
            SupabaseClientProvider.postgrest.from("brand_ingredient_map").select {
                filter { if (query.isNotBlank()) ilike("brand_name", "${query.trim()}%") }
                order("brand_name", io.github.jan.supabase.postgrest.query.Order.ASCENDING)
                limit(20)
            }.decodeList<BrandIngredientMapEntity>()
        } catch (e: Exception) { Log.w(tag, "Brand search failed: ${e.message}"); emptyList() }
    }

    /**
     * Add a medication through the full normalization pipeline:
     * 1. Check rxnorm_cache in Supabase
     * 2. Check brand_ingredient_map in Supabase for Indian brands
     * 3. Call RxNorm API if needed to resolve RxCUI
     * 4. Persist to medications table in Supabase
     */
    suspend fun addMedication(userId: String, form: MedicationInputForm): AppResult<MedicationItem> = withContext(Dispatchers.IO) {
        val rawName = form.name.trim()
        if (rawName.isBlank()) {
            return@withContext AppResult.Error("Medication name cannot be empty")
        }

        try {
            var matchedRxcui: String? = null
            var matchedBrandId: String? = null
            var normalizedIngredient: String? = null
            var isVerified = false

            // Step 1: Check rxnorm_cache in Supabase / memory
            matchedRxcui = checkRxNormCache(rawName)

            // Step 2: Query brand_ingredient_map for Indian brands
            val brandMatch = form.matchedBrandId?.let { findBrandById(it) } ?: lookupIndianBrand(rawName)
            if (brandMatch != null) {
                matchedBrandId = brandMatch.productId
                normalizedIngredient = brandMatch.primaryIngredient ?: brandMatch.activeIngredients
                isVerified = true
                Log.d(tag, "Matched Indian brand: ${brandMatch.brandName} -> ingredient: $normalizedIngredient")
            }

            // Step 3: Call RxNorm API to normalize to an RxCUI if not yet cached
            if (matchedRxcui == null) {
                val queryTerm = normalizedIngredient ?: rawName
                val rxResult = rxNormClient.normalizeDrugName(queryTerm)
                matchedRxcui = rxResult.matchedRxcui
                if (normalizedIngredient == null && rxResult.conceptName != null) {
                    normalizedIngredient = rxResult.conceptName
                }
                if (rxResult.isExact) {
                    isVerified = true
                }
                // Save to cache if found
                if (matchedRxcui != null) {
                    localRxNormCache[rawName.lowercase()] = matchedRxcui
                }
            } else {
                isVerified = true
            }

            // Step 4: Construct entity
            val entity = MedicationEntity(
                id = 0,
                userId = userId,
                rawName = rawName,
                matchedRxcui = matchedRxcui,
                matchedBrandId = matchedBrandId,
                dose = form.dose.trim(),
                frequency = form.frequency.trim(),
                route = form.route.trim(),
                source = form.source
            )

            // Persist to Supabase if configured
            val savedEntity = if (Config.isSupabaseConfigured) {
                try {
                    SupabaseClientProvider.postgrest.from("medications")
                        .insert(entity) { select() }
                        .decodeSingle<MedicationEntity>()
                } catch (e: Exception) {
                    Log.e(tag, "Failed to persist medication to Supabase: ${e.message}", e)
                    return@withContext AppResult.Error("Could not save medicine: ${e.localizedMessage}", e)
                }
            } else entity

            val item = MedicationItem(
                id = savedEntity.id.toString(),
                userId = savedEntity.userId,
                rawName = savedEntity.rawName,
                matchedRxcui = savedEntity.matchedRxcui,
                matchedBrandId = savedEntity.matchedBrandId,
                dose = savedEntity.dose ?: "",
                frequency = savedEntity.frequency ?: "",
                route = savedEntity.route ?: "",
                source = savedEntity.source,
                normalizedIngredient = normalizedIngredient ?: itemIngredient(form),
                isVerified = isVerified,
                compositions = form.compositions.map { it.trim() }.filter { it.isNotBlank() }
            )

            if (Config.isSupabaseConfigured && item.compositions.isNotEmpty()) {
                SupabaseClientProvider.postgrest.from("medication_compositions").insert(item.compositions.map { text ->
                    mapOf("medication_id" to savedEntity.id, "user_id" to userId, "ingredient_text" to text, "source" to "manual")
                })
            }

            _medications.value = _medications.value + item
            AppResult.Success(item)
        } catch (e: Exception) {
            Log.e(tag, "Failed to add medication: ${e.message}", e)
            AppResult.Error("Could not add medication: ${e.message}", e)
        }
    }

    private fun itemIngredient(form: MedicationInputForm) = form.compositions.map { it.trim() }.filter { it.isNotBlank() }.joinToString("; ").ifBlank { form.name.trim() }

    /**
     * Check rxnorm_cache table in Supabase or local cache.
     */
    private suspend fun checkRxNormCache(name: String): String? {
        val key = name.lowercase().trim()
        if (localRxNormCache.containsKey(key)) {
            return localRxNormCache[key]
        }

        if (Config.isSupabaseConfigured) {
            try {
                val result = SupabaseClientProvider.postgrest
                    .from("rxnorm_cache")
                    .select {
                        filter {
                            eq("normalized_name", key)
                        }
                    }
                    .decodeSingleOrNull<RxNormCacheEntity>()

                if (result != null) {
                    localRxNormCache[key] = result.rxcui
                    return result.rxcui
                }
            } catch (e: Exception) {
                Log.d(tag, "Cache miss or error for '$key': ${e.message}")
            }
        }
        return null
    }

    /**
     * Search Indian pharmaceutical products catalogue table `brand_ingredient_map`.
     */
    private suspend fun lookupIndianBrand(name: String): BrandIngredientMapEntity? {
        if (!Config.isSupabaseConfigured) return null

        return try {
            val clean = name.trim()
            val results = SupabaseClientProvider.postgrest
                .from("brand_ingredient_map")
                .select {
                    filter {
                        ilike("brand_name", "$clean%")
                    }
                    limit(1)
                }
                .decodeList<BrandIngredientMapEntity>()

            results.firstOrNull()
        } catch (e: Exception) {
            Log.d(tag, "Brand ingredient map lookup error: ${e.message}")
            null
        }
    }

    /**
     * Load medications for user from Supabase.
     */
    suspend fun loadMedications(userId: String) = withContext(Dispatchers.IO) {
        if (!Config.isSupabaseConfigured) return@withContext

        try {
            val list = SupabaseClientProvider.postgrest
                .from("medications")
                .select {
                    filter {
                        eq("user_id", userId)
                    }
                }
                .decodeList<MedicationEntity>()

            val compositions = SupabaseClientProvider.postgrest.from("medication_compositions").select { filter { eq("user_id", userId) }; order("id", io.github.jan.supabase.postgrest.query.Order.ASCENDING) }.decodeList<Map<String, kotlinx.serialization.json.JsonElement>>().groupBy { it["medication_id"].toString().trim('"') }
            _medications.value = list.map { entity ->
                MedicationItem(
                    id = entity.id.toString(),
                    userId = entity.userId,
                    rawName = entity.rawName,
                    matchedRxcui = entity.matchedRxcui,
                    matchedBrandId = entity.matchedBrandId,
                    dose = entity.dose ?: "",
                    frequency = entity.frequency ?: "",
                    route = entity.route ?: "",
                    source = entity.source,
                    normalizedIngredient = entity.rawName,
                    isVerified = entity.matchedRxcui != null,
                    compositions = compositions[entity.id.toString()].orEmpty().mapNotNull { it["ingredient_text"]?.toString()?.trim('"') }
                )
            }
        } catch (e: Exception) {
            Log.w(tag, "Could not load medications from Supabase: ${e.message}")
        }
    }

    private suspend fun findBrandById(id: String) = try { SupabaseClientProvider.postgrest.from("brand_ingredient_map").select { filter { eq("product_id", id) }; limit(1) }.decodeList<BrandIngredientMapEntity>().firstOrNull() } catch (_: Exception) { null }

    /**
     * Delete a medication by ID.
     */
    suspend fun deleteMedication(id: String) = withContext(Dispatchers.IO) {
        _medications.value = _medications.value.filter { it.id != id }
        if (Config.isSupabaseConfigured) {
            try {
                SupabaseClientProvider.postgrest
                    .from("medications")
                    .delete {
                        filter {
                            eq("id", id)
                        }
                    }
            } catch (e: Exception) {
                Log.w(tag, "Failed to delete medication from Supabase: ${e.message}")
            }
        }
    }

    /**
     * Store scanned prescription OCR results in Supabase `scanned_prescriptions` table.
     */
    suspend fun saveScannedPrescription(
        userId: String,
        rawOcrText: String,
        detectedName: String? = null,
        detectedDose: String? = null,
        detectedFrequency: String? = null
    ): AppResult<com.mediwell.app.data.model.ScannedPrescriptionEntity> = withContext(Dispatchers.IO) {
        val entity = com.mediwell.app.data.model.ScannedPrescriptionEntity(
            id = UUID.randomUUID().toString(),
            userId = userId,
            rawOcrText = rawOcrText,
            detectedMedicationName = detectedName,
            detectedDose = detectedDose,
            detectedFrequency = detectedFrequency,
            createdAt = null
        )

        if (Config.isSupabaseConfigured) {
            try {
                SupabaseClientProvider.postgrest.from("scanned_prescriptions").insert(entity)
                Log.d(tag, "Successfully saved scanned prescription OCR log to Supabase: ${entity.id}")
            } catch (e: Exception) {
                Log.w(tag, "Failed to persist scanned prescription to Supabase: ${e.message}")
            }
        }
        AppResult.Success(entity)
    }

    /**
     * Clear all current medications.
     */
    fun clearAll() {
        _medications.value = emptyList()
    }
}
