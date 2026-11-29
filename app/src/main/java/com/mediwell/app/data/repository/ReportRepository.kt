package com.mediwell.app.data.repository

import android.util.Log
import com.mediwell.app.data.client.GeminiClient
import com.mediwell.app.data.client.OpenFdaClient
import com.mediwell.app.data.client.SupabaseClientProvider
import com.mediwell.app.data.model.AllergyRecord
import com.mediwell.app.data.model.BrandIngredientMapEntity
import com.mediwell.app.data.model.CacheFindingsEntity
import com.mediwell.app.data.model.ClinicianFindingItem
import com.mediwell.app.data.model.ClinicianMedicationItem
import com.mediwell.app.data.model.ClinicianViewReport
import com.mediwell.app.data.model.ConfidenceLevel
import com.mediwell.app.data.model.FindingSeverity
import com.mediwell.app.data.model.FindingType
import com.mediwell.app.data.model.MedicationItem
import com.mediwell.app.data.model.PatientFindingCard
import com.mediwell.app.data.model.PatientViewReport
import com.mediwell.app.data.model.ReportEntity
import com.mediwell.app.data.model.ReportGenerationResult
import com.mediwell.app.data.model.SavedReportEntity
import com.mediwell.app.data.model.SafetyFinding
import com.mediwell.app.util.AppResult
import com.mediwell.app.util.Config
import io.github.jan.supabase.postgrest.from
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

class ReportRepository(
    private val geminiClient: GeminiClient = GeminiClient(),
    private val openFdaClient: OpenFdaClient = OpenFdaClient()
) {
    private val tag = "ReportRepository"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    private val localFindingSentenceCache = mutableMapOf<String, String>()

    suspend fun generateSafetyReport(
        userId: String,
        medications: List<MedicationItem>,
        rawFindings: List<SafetyFinding>,
        allergies: List<AllergyRecord> = emptyList()
    ): AppResult<ReportGenerationResult> = withContext(Dispatchers.IO) {
        try {
            val dateFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
            val timestamp = dateFormat.format(Date())

            val processedFindings = rawFindings.map { finding ->
                val findingKey = computeFindingKey(finding)
                val (sentence, rephrasedBy) = getOrRephraseSentence(finding, findingKey)

                finding.copy(
                    findingKey = findingKey,
                    plainLanguageSentence = sentence,
                    rephrasedBy = rephrasedBy
                )
            }

            // Assemble structured, readable Patient View cards (no technical buzzwords)
            val patientFindingCards = processedFindings.map { finding ->
                val involved = when (finding.type) {
                    FindingType.ALLERGY_MATCH -> listOf(finding.drugName1)
                    else -> listOfNotNull(finding.drugName1, finding.drugName2)
                }

                val issueTitle = when (finding.type) {
                    FindingType.ALLERGY_MATCH ->
                        "Possible allergy match (${finding.drugName2 ?: "recorded allergy"})"
                    FindingType.DUPLICATE_INGREDIENT ->
                        "Duplicate active ingredient"
                    FindingType.DRUG_INTERACTION ->
                        "Medicine interaction detected"
                    FindingType.QT_RISK ->
                        "Heart rhythm precaution"
                    FindingType.UNKNOWN ->
                        "Medication safety notice"
                }

                val severityLabel = when (finding.severity) {
                    FindingSeverity.CRITICAL -> "High Risk"
                    FindingSeverity.WARNING -> "Warning"
                    FindingSeverity.INFO -> "Informational"
                }

                val statusLabel = when (finding.confidence) {
                    ConfidenceLevel.VERIFIED -> "Verified"
                    ConfidenceLevel.NEEDS_REVIEW -> "Needs Confirmation"
                }

                val sourceLabel = when (finding.type) {
                    FindingType.ALLERGY_MATCH -> "Your saved allergy profile"
                    else -> "Reference information found"
                }

                val whatToDo = when (finding.type) {
                    FindingType.ALLERGY_MATCH ->
                        "Do not take this medicine until you confirm it with your doctor or pharmacist."
                    else ->
                        "Discuss this finding with your doctor or pharmacist before changing any medicine."
                }

                PatientFindingCard(
                    findingKey = finding.findingKey,
                    title = issueTitle,
                    issue = issueTitle,
                    plainLanguageExplanation = finding.plainLanguageSentence,
                    whatToDo = whatToDo,
                    confidenceBadge = statusLabel,
                    severityBadge = severityLabel,
                    sourceLabel = sourceLabel,
                    additionalDetails = finding.mechanismOrDetail,
                    involvedMedications = involved
                )
            }

            val allergyMatchesCount = processedFindings.count { it.type == FindingType.ALLERGY_MATCH }
            val allergyNote = when {
                allergies.isEmpty() ->
                    "Not assessed — no allergies recorded in your profile."
                allergyMatchesCount > 0 ->
                    "Checked against ${allergies.size} recorded allergy/allergies — $allergyMatchesCount potential match(es) found."
                else ->
                    "Checked against ${allergies.size} recorded allergy/allergies — no relevant match found."
            }

            val medicationLabelDetails = medications.map { med ->
                val label = openFdaClient.fetchMedicationLabel(med.normalizedIngredient ?: med.rawName)
                val brandText = fetchComposition(med)
                val ingredients = parseComposition(brandText)
                val alerts = ingredients.mapNotNull { (name, _) -> allergies.firstOrNull { it.allergenName.equals(name, true) }?.let { "⚠ Contains $name, which matches your recorded allergy to ${it.allergenName}" } }
                label.copy(composition = brandText, parsedIngredients = ingredients, allergyAlerts = alerts, sameComposition = fetchSameComposition(med))
            }

            val patientView = PatientViewReport(
                title = "Medication Safety Summary",
                generatedAt = timestamp,
                totalMedicationsChecked = medications.size,
                totalFindings = processedFindings.size,
                allergiesAssessedCount = allergies.size,
                allergyAssessmentNote = allergyNote,
                findings = patientFindingCards,
                medicationDetails = medicationLabelDetails,
                fixedReferralNotice = Config.FIXED_REFERRAL_DISCLAIMER
            )

            // Clinician View preserves RxCUIs, formal mechanisms, and technical citations
            val clinicianMeds = medications.map { med ->
                ClinicianMedicationItem(
                    name = med.rawName,
                    rxcui = med.matchedRxcui,
                    activeIngredients = med.normalizedIngredient,
                    dose = med.dose,
                    frequency = med.frequency,
                    route = med.route
                )
            }

            val clinicianFindings = processedFindings.map { f ->
                ClinicianFindingItem(
                    drugA = f.drugName1,
                    drugB = f.drugName2,
                    type = f.type.dbValue,
                    severity = f.severity.dbValue,
                    mechanism = f.mechanismOrDetail,
                    sourceCitation = f.sourceCitation,
                    confidence = f.confidence.dbValue
                )
            }

            val clinicianView = ClinicianViewReport(
                generatedAt = timestamp,
                medications = clinicianMeds,
                findings = clinicianFindings,
                recordedAllergies = allergies,
                medicationDetails = medicationLabelDetails,
                disclaimer = Config.FIXED_REFERRAL_DISCLAIMER
            )

            val savedToSupabase = if (Config.isSupabaseConfigured) {
                try {
                    val reportEntity = ReportEntity(
                        userId = userId,
                        generatedAt = timestamp,
                        patientViewJson = json.parseToJsonElement(json.encodeToString(patientView)),
                        clinicianViewJson = json.parseToJsonElement(json.encodeToString(clinicianView))
                    )
                    SupabaseClientProvider.postgrest.from("reports").insert(reportEntity)
                    true
                } catch (e: Exception) {
                    Log.w(tag, "Failed to persist report to Supabase: ${e.message}")
                    false
                }
            } else false

            AppResult.Success(ReportGenerationResult(patientView, clinicianView, savedToSupabase))
        } catch (e: Exception) {
            Log.e(tag, "Report generation failed: ${e.message}", e)
            AppResult.Error("Failed to generate report: ${e.message}", e)
        }
    }

    private suspend fun fetchSameComposition(med: MedicationItem): List<Pair<String, String?>> {
        val id = med.matchedBrandId ?: return emptyList()
        return try {
            val table = SupabaseClientProvider.postgrest.from("brand_ingredient_map")
            val selected = table.select { filter { eq("product_id", id) }; limit(1) }.decodeList<BrandIngredientMapEntity>().firstOrNull() ?: return emptyList()
            val composition = selected.activeIngredients?.takeIf { it.isNotBlank() } ?: return emptyList()
            table.select { filter { eq("active_ingredients", composition); neq("product_id", id) }; order("brand_name", io.github.jan.supabase.postgrest.query.Order.ASCENDING); limit(50) }
                .decodeList<BrandIngredientMapEntity>().map { it.brandName to it.manufacturer }
        } catch (e: Exception) { Log.w(tag, "Same composition lookup failed: ${e.message}"); emptyList() }
    }

    private fun parseComposition(raw: String): List<Pair<String, String?>> {
        val entry = Regex("""['\"]name['\"]\s*:\s*['\"]([^'\"]+)['\"](?:.*?['\"]strength['\"]\s*:\s*['\"]([^'\"]+)['\"])?""", RegexOption.DOT_MATCHES_ALL)
        return entry.findAll(raw).map { it.groupValues[1].trim() to it.groupValues.getOrNull(2)?.trim()?.takeIf(String::isNotBlank) }.toList()
    }

    suspend fun deleteSavedReport(userId: String, reportId: Long): AppResult<Unit> = withContext(Dispatchers.IO) {
        try { SupabaseClientProvider.postgrest.from("reports").delete { filter { eq("user_id", userId); eq("id", reportId) } }; AppResult.Success(Unit) }
        catch (e: Exception) { AppResult.Error("Could not delete report: ${e.localizedMessage}", e) }
    }

    fun decodePatientReport(report: SavedReportEntity): PatientViewReport =
        json.decodeFromJsonElement(report.patientViewJson ?: error("Saved patient report is missing"))

    suspend fun loadSavedReports(userId: String): AppResult<List<SavedReportEntity>> = withContext(Dispatchers.IO) {
        if (!Config.isSupabaseConfigured) return@withContext AppResult.Success(emptyList())
        try {
            val reports = SupabaseClientProvider.postgrest.from("reports")
                .select {
                    filter { eq("user_id", userId) }
                    order("generated_at", io.github.jan.supabase.postgrest.query.Order.DESCENDING)
                    limit(50)
                }.decodeList<SavedReportEntity>()
            AppResult.Success(reports)
        } catch (e: Exception) {
            Log.e(tag, "Failed to load saved reports: ${e.message}", e)
            AppResult.Error("Failed to load saved reports: ${e.localizedMessage}", e)
        }
    }

    private suspend fun fetchComposition(medication: MedicationItem): String {
        if (!Config.isSupabaseConfigured) return medication.normalizedIngredient ?: "Composition unavailable"
        return try {
            val table = SupabaseClientProvider.postgrest.from("brand_ingredient_map")
            val byId = medication.matchedBrandId?.let { productId ->
                table.select { filter { eq("product_id", productId) }; limit(1) }
                    .decodeList<BrandIngredientMapEntity>().firstOrNull()
            }
            val match = byId ?: table.select {
                filter { ilike("brand_name", "${medication.rawName.trim()}%") }
                limit(1)
            }.decodeList<BrandIngredientMapEntity>().firstOrNull()
            match?.let { brand ->
                brand.activeIngredients?.takeIf { it.isNotBlank() }
                    ?: listOfNotNull(brand.primaryIngredient, brand.primaryStrength).joinToString(" ").ifBlank { null }
            } ?: medication.normalizedIngredient?.takeIf { it.isNotBlank() } ?: "Composition not found in the medicine catalogue."
        } catch (e: Exception) {
            Log.w(tag, "Failed to fetch medicine composition: ${e.message}")
            medication.normalizedIngredient?.takeIf { it.isNotBlank() } ?: "Composition could not be loaded."
        }
    }

    private fun computeFindingKey(finding: SafetyFinding): String {
        val d1 = finding.drugName1.lowercase().replace(Regex("[^a-z0-9]"), "")
        val d2 = (finding.drugName2 ?: "none").lowercase().replace(Regex("[^a-z0-9]"), "")
        val drugs = listOf(d1, d2).sorted().joinToString("_")
        return "fnd_${finding.type.dbValue}_${finding.severity.dbValue}_$drugs"
    }

    private suspend fun getOrRephraseSentence(
        finding: SafetyFinding,
        findingKey: String
    ): Pair<String, String> {
        localFindingSentenceCache[findingKey]?.let {
            return Pair(it, "cache")
        }

        if (Config.isSupabaseConfigured) {
            try {
                val cached = SupabaseClientProvider.postgrest
                    .from("cache_findings")
                    .select {
                        filter { eq("finding_key", findingKey) }
                    }
                    .decodeSingleOrNull<CacheFindingsEntity>()

                if (cached != null && cached.sentence.isNotBlank()) {
                    localFindingSentenceCache[findingKey] = cached.sentence
                    return Pair(cached.sentence, cached.generatedBy)
                }
            } catch (e: Exception) {
                Log.d(tag, "Supabase cache_findings lookup error: ${e.message}")
            }
        }

        val generatedSentence = geminiClient.rephraseFinding(finding)
        val generator = if (Config.isGeminiConfigured) "gemini" else "deterministic_template"

        localFindingSentenceCache[findingKey] = generatedSentence

        if (Config.isSupabaseConfigured) {
            try {
                val cacheEntry = CacheFindingsEntity(
                    findingKey = findingKey,
                    sentence = generatedSentence,
                    generatedBy = generator
                )
                SupabaseClientProvider.postgrest.from("cache_findings").upsert(cacheEntry)
            } catch (e: Exception) {
                Log.d(tag, "Could not write to cache_findings: ${e.message}")
            }
        }

        return Pair(generatedSentence, generator)
    }
}
