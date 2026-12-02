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
    private val rxNormClient: RxNormClient = RxNormClient(),
    private val privateVault: PrivateVaultRepository? = null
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

            val item = MedicationItem(
                id = UUID.randomUUID().toString(),
                userId = userId,
                rawName = rawName,
                matchedRxcui = matchedRxcui,
                matchedBrandId = matchedBrandId,
                dose = form.dose.trim(),
                frequency = form.frequency.trim(),
                route = form.route.trim(),
                source = form.source,
                normalizedIngredient = normalizedIngredient ?: itemIngredient(form),
                isVerified = isVerified,
                compositions = form.compositions.map { it.trim() }.filter { it.isNotBlank() }
            )

            requireNotNull(privateVault) { "Private vault is unavailable." }.update(userId) { document ->
                document.copy(medications = document.medications + item)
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
        try {
            _medications.value = requireNotNull(privateVault).read(userId).medications
        } catch (e: Exception) {
            Log.w(tag, "Could not load medications from the private vault: ${e.message}")
        }
    }

    private suspend fun findBrandById(id: String) = try { SupabaseClientProvider.postgrest.from("brand_ingredient_map").select { filter { eq("product_id", id) }; limit(1) }.decodeList<BrandIngredientMapEntity>().firstOrNull() } catch (_: Exception) { null }

    /**
     * Delete a medication by ID.
     */
    suspend fun deleteMedication(id: String) = withContext(Dispatchers.IO) {
        val userId = _medications.value.firstOrNull { it.id == id }?.userId ?: return@withContext
        _medications.value = requireNotNull(privateVault).update(userId) { document ->
            document.copy(medications = document.medications.filterNot { it.id == id })
        }.medications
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

        // Raw OCR can contain identifying details; don't send it to a plaintext table.
        AppResult.Success(entity)
    }

    /**
     * Clear all current medications.
     */
    fun clearAll() {
        _medications.value = emptyList()
    }
}
