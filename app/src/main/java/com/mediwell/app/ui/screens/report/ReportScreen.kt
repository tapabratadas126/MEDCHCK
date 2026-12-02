package com.mediwell.app.ui.screens.report

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mediwell.app.data.model.*
import com.mediwell.app.ui.components.AppTopBar
import com.mediwell.app.ui.components.ReferralBanner
import com.mediwell.app.ui.components.SectionHeading
import com.mediwell.app.ui.components.SeverityBadge
import com.mediwell.app.ui.theme.*

@Composable
fun ReportScreen(
    viewModel: ReportViewModel,
    onBack: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsState()
    val selectedTab by viewModel.selectedViewTab.collectAsState()

    Scaffold(
        topBar = {
            AppTopBar(
                title = "Safety Report",
                onBackClick = onBack,
                actions = {
                    IconButton(onClick = { viewModel.runAnalysisAndGenerateReport() }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh review", tint = ForestGreen)
                    }
                }
            )
        },
        containerColor = Ivory
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                contentColor = ForestGreen
            ) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { viewModel.selectTab(0) },
                    text = { Text("Patient View", fontWeight = FontWeight.SemiBold) }
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { viewModel.selectTab(1) },
                    text = { Text("Clinician View", fontWeight = FontWeight.SemiBold) }
                )
            }

            when (val state = uiState) {
                is ReportUiState.Loading -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(color = ForestGreen)
                            Spacer(modifier = Modifier.height(16.dp))
                            Text(
                                text = "Reviewing your medicines and safety details...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary
                            )
                        }
                    }
                }
                is ReportUiState.Error -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = Icons.Default.Warning,
                                contentDescription = null,
                                tint = CriticalRed,
                                modifier = Modifier.size(48.dp)
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = state.message,
                                style = MaterialTheme.typography.bodyLarge,
                                color = CriticalRed,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            Button(
                                onClick = { viewModel.runAnalysisAndGenerateReport() },
                                colors = ButtonDefaults.buttonColors(containerColor = ForestGreen)
                            ) {
                                Text("Try Again", color = MaterialTheme.colorScheme.onPrimary)
                            }
                        }
                    }
                }
                is ReportUiState.Ready -> {
                    Surface(
                        color = if (state.savedToVault) SageGreen else ReviewAmberBg,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = if (state.savedToVault) "Report saved to your private vault" else "Report is ready, but could not be saved. Check your connection and try again.",
                            color = if (state.savedToVault) ForestGreen else ReviewAmber,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                    if (selectedTab == 0) {
                        PatientViewContent(report = state.patientView)
                    } else {
                        ClinicianViewContent(report = state.clinicianView)
                    }
                }
            }
        }
    }
}

@Composable
fun PatientViewContent(report: PatientViewReport, modifier: Modifier = Modifier) {
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Spacer(modifier = Modifier.height(8.dp))
            // Summary Header Card
            val hasFindings = report.totalFindings > 0
            Surface(
                color = if (hasFindings) ReviewAmberBg else VerifiedGreenBg,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (hasFindings) Icons.Default.WarningAmber else Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = if (hasFindings) ReviewAmber else VerifiedGreen,
                        modifier = Modifier.size(32.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = report.title,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            color = TextPrimary
                        )
                        Text(
                            text = if (hasFindings) "${report.totalFindings} safety notice(s) found"
                            else "No known issues found",
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            color = if (hasFindings) ReviewAmber else VerifiedGreen
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Checked ${report.totalMedicationsChecked} medicine(s) against available references.\nGenerated ${report.generatedAt}",
                            fontSize = 13.sp,
                            color = TextSecondary
                        )
                    }
                }
            }
        }

        // Allergy Assessment Status Banner (always explicit: never treats blank as "no allergies")
        item {
            val allergyAssessed = report.allergiesAssessedCount > 0
            Surface(
                color = if (allergyAssessed) SageGreen else InfoBlueBg,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (allergyAssessed) Icons.Default.VerifiedUser else Icons.Default.Info,
                        contentDescription = null,
                        tint = if (allergyAssessed) ForestGreen else InfoBlue,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "Allergy Check",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = if (allergyAssessed) ForestGreen else InfoBlue
                        )
                        Text(
                            text = report.allergyAssessmentNote,
                            fontSize = 12.sp,
                            color = TextSecondary
                        )
                    }
                }
            }
        }

        // Crisp, Structured Findings List
        item {
            SectionHeading("Safety findings (${report.findings.size})")
        }
        if (report.findings.isEmpty()) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "No known interaction matches found",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                            color = TextPrimary
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "None of your current medicines matched known interaction warnings in our reference checks. Always confirm new or changed medicines with your pharmacist or doctor.",
                            fontSize = 13.sp,
                            color = TextSecondary,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        } else {
            itemsIndexed(
                items = report.findings.sortedBy { finding -> when { finding.severityBadge.contains("High", true) -> 0; finding.severityBadge.contains("Warning", true) -> 1; else -> 2 } },
                key = { index, finding -> "finding-$index-${finding.findingKey}" }
            ) { _, finding ->
                PatientFindingItemCard(finding)
            }
        }

        // Per-Medicine Reference Information (Organized & Expandable)
        if (report.medicationDetails.isNotEmpty()) {
            item {
                Spacer(modifier = Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.LocalPharmacy,
                        contentDescription = null,
                        tint = ForestGreen,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Medicine Reference Guides",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "General information from official product labels — follow your personal prescription instructions.",
                    fontSize = 12.sp,
                    color = TextTertiary
                )
            }

            itemsIndexed(
                items = report.medicationDetails,
                key = { index, medInfo -> "medicine-$index-${medInfo.medicineName}" }
            ) { _, medInfo ->
                MedicationLabelCard(medInfo)
            }
        }

        // Fixed Non-Editable Referral Banner
        item {
            ReferralBanner()
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun PatientFindingItemCard(finding: PatientFindingCard) {
    var expanded by remember { mutableStateOf(false) }

    val (sevBg, sevFg) = when {
        finding.severityBadge.contains("High", ignoreCase = true) -> CriticalRedBg to CriticalRed
        finding.severityBadge.contains("Warning", ignoreCase = true) -> ReviewAmberBg to ReviewAmber
        else -> InfoBlueBg to InfoBlue
    }

    val (statusBg, statusFg) = when {
        finding.confidenceBadge.contains("Verified", ignoreCase = true) -> VerifiedGreenBg to VerifiedGreen
        finding.confidenceBadge.contains("Not Assessed", ignoreCase = true) -> InfoBlueBg to InfoBlue
        else -> ReviewAmberBg to ReviewAmber
    }

    Surface(
        color = when {
            finding.severityBadge.contains("High", true) -> CriticalRedBg.copy(alpha = .72f)
            finding.severityBadge.contains("Warning", true) -> ReviewAmberBg.copy(alpha = .76f)
            else -> MaterialTheme.colorScheme.surface
        },
        shape = RoundedCornerShape(16.dp),
        tonalElevation = 1.dp,
        border = when {
            finding.severityBadge.contains("High", true) -> androidx.compose.foundation.BorderStroke(1.dp, CriticalRed.copy(alpha = .38f))
            finding.severityBadge.contains("Warning", true) -> androidx.compose.foundation.BorderStroke(1.dp, ReviewAmber.copy(alpha = .3f))
            else -> null
        },
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            // Header badges
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(shape = RoundedCornerShape(6.dp), color = sevBg) {
                    Text(
                        text = finding.severityBadge,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = sevFg
                    )
                }
                Surface(shape = RoundedCornerShape(6.dp), color = statusBg) {
                    Text(
                        text = finding.confidenceBadge,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = statusFg
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(finding.title, style = MaterialTheme.typography.titleLarge, color = TextPrimary)

            // Crisp structured bullet points
            if (finding.issue.isNotBlank() && !finding.issue.equals(finding.title, ignoreCase = true)) {
                FindingBulletRow(label = "Issue", value = finding.issue, boldValue = true)
            }
            FindingBulletRow(
                label = "Medicines involved",
                value = finding.involvedMedications.joinToString(", ").ifBlank { "Not specified" }
            )
            FindingBulletRow(
                label = "Why it matters",
                value = finding.plainLanguageExplanation
            )
            FindingBulletRow(
                label = "What to do",
                value = finding.whatToDo
            )
            FindingBulletRow(
                label = "Source",
                value = finding.sourceLabel
            )

            // Expandable additional details
            if (finding.additionalDetails.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { expanded = !expanded }
                        .heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (expanded) "Hide additional details" else "Show additional details",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = ForestGreen
                    )
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = null,
                        tint = ForestGreen,
                        modifier = Modifier.size(16.dp)
                    )
                }
                AnimatedVisibility(visible = expanded) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Ivory,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = finding.additionalDetails,
                            modifier = Modifier.padding(10.dp),
                            fontSize = 13.sp,
                            color = TextSecondary,
                            lineHeight = 17.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FindingBulletRow(
    label: String,
    value: String,
    boldValue: Boolean = false
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = "•",
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = ForestGreen,
            modifier = Modifier.padding(end = 6.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextTertiary
            )
            Text(
                text = value,
                fontSize = 13.sp,
                fontWeight = if (boldValue) FontWeight.SemiBold else FontWeight.Normal,
                color = TextPrimary,
                lineHeight = 18.sp
            )
        }
    }
}

@Composable
private fun MedicationLabelCard(info: MedicationLabelInfo) {
    var showWarnings by remember { mutableStateOf(false) }
    var showAgeRestrictions by remember { mutableStateOf(false) }

    // Reference content is kept visually secondary to safety findings and readable in sequence.
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, BorderGray),
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header with larger, bolder medicine name and badge
            info.allergyAlerts.forEach { alert -> Surface(color = CriticalRed.copy(alpha = .12f), shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) { Text(alert, color = CriticalRed, fontWeight = FontWeight.Bold, modifier = Modifier.padding(12.dp)) } }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = info.medicineName,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = ForestGreen
                )
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = SageGreen
                ) {
                    Text(
                        text = "Reference Guide",
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = ForestGreen
                    )
                }
            }

            CompositionSection(info)
            var showAllComposition by remember(info.medicineName) { mutableStateOf(false) }
            SameCompositionSection(info, showAllComposition) { showAllComposition = !showAllComposition }

            // Sub-section 1: General uses (with truncation + Read more)
            ReferenceSectionBlockWithTruncate(
                title = "General uses",
                body = info.purpose
            )

            // Sub-section 2: How to take
            ReferenceSectionBlock(
                title = "How to take",
                body = info.administrationGuide
            )

            // Sub-section 3: Dosage
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(color = SageGreen.copy(alpha = 0.45f), shape = RoundedCornerShape(10.dp))
                    .padding(12.dp)
            ) {
                Text(
                    text = "Dosage",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = ForestGreen
                )
                Text(
                    text = "General reference only — always follow your personal prescription",
                    fontSize = 11.sp,
                    color = ReviewAmber,
                    fontWeight = FontWeight.Medium
                )
                Spacer(modifier = Modifier.height(4.dp))
                TruncatedText(
                    text = info.typicalDosage,
                    maxLines = 3
                )
            }

            // Sub-section 4: Precautions & warnings (collapsible, collapsed by default)
            ExpandableReferenceSection(
                title = "Precautions & warnings",
                expanded = showWarnings,
                onToggle = { showWarnings = !showWarnings },
                body = info.warningsAndPrecautions,
                accentColor = CriticalRed,
                containerColor = CriticalRedBg.copy(alpha = 0.5f)
            )

            // Sub-section 5: Age-related restrictions (collapsible, collapsed by default)
            ExpandableReferenceSection(
                title = "Age-related restrictions",
                expanded = showAgeRestrictions,
                onToggle = { showAgeRestrictions = !showAgeRestrictions },
                body = info.ageRestrictions,
                accentColor = ForestGreen,
                containerColor = SageGreen.copy(alpha = 0.5f)
            )

            HorizontalDivider(color = BorderGray, thickness = 0.5.dp)

            // Muted source and update information at bottom
            Text(
                text = "Source: ${info.source}\nLast updated: ${info.lastUpdated}",
                fontSize = 12.sp,
                color = TextTertiary,
                lineHeight = 15.sp
            )
        }
    }
}

@Composable
private fun CompositionSection(info: MedicationLabelInfo) {
    val ingredientLines = remember(info.medicineName, info.composition, info.parsedIngredients) {
        compositionDisplayLines(info)
    }
    Column(
        modifier = Modifier.fillMaxWidth().background(SageGreen.copy(alpha = .52f), RoundedCornerShape(14.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Composition", style = MaterialTheme.typography.titleMedium, color = ForestGreenDark)
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, BorderGray),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                ingredientLines.forEachIndexed { index, line ->
                    if (index > 0) HorizontalDivider(color = BorderGray.copy(alpha = .7f), thickness = .5.dp)
                    Text(line, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                }
            }
        }
    }
}

private fun compositionDisplayLines(info: MedicationLabelInfo): List<String> {
    val structured = info.parsedIngredients.mapNotNull { (name, strength) ->
        name.trim().takeIf { it.isNotEmpty() }?.let { ingredient ->
            listOf(ingredient, strength?.trim()?.takeIf { it.isNotEmpty() }).filterNotNull().joinToString(" — ")
        }
    }
    if (structured.isNotEmpty()) return structured

    val raw = info.composition.trim()
    val blocks = Regex("""\{([^{}]*)\}""").findAll(raw).map { it.groupValues[1] }
    val namePattern = Regex("""['"]name['"]\s*:\s*(['"])(.*?)\1""")
    val strengthPattern = Regex("""['"]strength['"]\s*:\s*(['"])(.*?)\1""")
    val descriptionPattern = Regex("""['"]full_description['"]\s*:\s*(['"])(.*?)\1""")
    val extracted = blocks.mapNotNull { block ->
        val name = namePattern.find(block)?.groupValues?.getOrNull(2)?.trim().orEmpty()
        val strength = strengthPattern.find(block)?.groupValues?.getOrNull(2)?.trim().orEmpty()
        val description = descriptionPattern.find(block)?.groupValues?.getOrNull(2)?.trim().orEmpty()
        when {
            name.isNotEmpty() && strength.isNotEmpty() -> "$name — $strength"
            name.isNotEmpty() -> name
            description.isNotEmpty() -> description
            else -> null
        }
    }.toList()
    if (extracted.isNotEmpty()) return extracted
    if (raw.isBlank()) return listOf("Composition details are not available.")
    if (raw.trimStart().startsWith("[") || raw.contains("{'")) {
        return listOf("Composition details are not available in a readable format.")
    }
    return listOf(raw)
}

@Composable
private fun SameCompositionSection(info: MedicationLabelInfo, expanded: Boolean, onToggle: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(14.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Same Composition", style = MaterialTheme.typography.titleMedium, color = ForestGreenDark)
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, BorderGray),
            modifier = Modifier.fillMaxWidth()
        ) {
            if (info.sameComposition.isEmpty()) {
                Text("No other exact composition matches found", modifier = Modifier.padding(12.dp), style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
            } else {
                val matches = if (expanded) info.sameComposition else info.sameComposition.take(3)
                Column(Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                    matches.forEachIndexed { index, (brand, manufacturer) ->
                        if (index > 0) HorizontalDivider(color = BorderGray.copy(alpha = .7f), thickness = .5.dp)
                        Column(Modifier.fillMaxWidth().padding(vertical = 9.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(brand, style = MaterialTheme.typography.bodyLarge, color = TextPrimary, fontWeight = FontWeight.Medium)
                            if (!manufacturer.isNullOrBlank()) Text(manufacturer, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                        }
                    }
                }
            }
        }
        if (info.sameComposition.size > 3) {
            TextButton(onClick = onToggle, modifier = Modifier.heightIn(min = 44.dp)) {
                Text(if (expanded) "Show fewer matches" else "View all (${info.sameComposition.size})", color = ForestGreen)
            }
        }
    }
}

@Composable
private fun ReferenceSectionBlock(title: String, body: String) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(
            text = title,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = ForestGreen
        )
        Text(
            text = body,
            fontSize = 13.sp,
            color = TextSecondary,
            lineHeight = 19.sp
        )
    }
}

@Composable
private fun ReferenceSectionBlockWithTruncate(title: String, body: String) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(
            text = title,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = ForestGreen
        )
        TruncatedText(
            text = body,
            maxLines = 3
        )
    }
}

@Composable
private fun TruncatedText(
    text: String,
    maxLines: Int = 3
) {
    var isExpanded by remember { mutableStateOf(false) }
    var hasOverflow by remember { mutableStateOf(false) }

    Column {
        Text(
            text = text,
            fontSize = 13.sp,
            color = TextSecondary,
            lineHeight = 19.sp,
            maxLines = if (isExpanded) Int.MAX_VALUE else maxLines,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            onTextLayout = { textLayoutResult ->
                if (!isExpanded && textLayoutResult.hasVisualOverflow) {
                    hasOverflow = true
                }
            }
        )
        if (hasOverflow || isExpanded) {
            TextButton(onClick = { isExpanded = !isExpanded }, modifier = Modifier.heightIn(min = 44.dp)) {
                Text(if (isExpanded) "Show less" else "Read more", fontWeight = FontWeight.SemiBold, color = ForestGreen)
            }
        }
    }
}

@Composable
private fun ExpandableReferenceSection(
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    body: String,
    accentColor: Color,
    containerColor: Color
) {
    Surface(
        color = containerColor,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggle)
                    .heightIn(min = 48.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = accentColor
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = if (expanded) "Hide" else "Show",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = accentColor
                    )
                    Icon(
                        imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = if (expanded) "Hide" else "Show",
                        tint = accentColor,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            AnimatedVisibility(visible = expanded) {
                Column(modifier = Modifier.padding(top = 8.dp)) {
                    Text(
                        text = body,
                        fontSize = 13.sp,
                        color = TextPrimary,
                        lineHeight = 19.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun ClinicianViewContent(report: ClinicianViewReport) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Clinical Overview & Ontologies",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
            Text(
                text = "Generated at: ${report.generatedAt}",
                style = MaterialTheme.typography.bodySmall,
                color = TextTertiary
            )
            Text("${report.medications.size} medicines checked", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
            Text("${report.findings.size} findings", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
        }

        // Recorded Allergies in Clinician View
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = White),
                shape = RoundedCornerShape(16.dp),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Patient Recorded Allergies (${report.recordedAllergies.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    if (report.recordedAllergies.isEmpty()) {
                        Text(
                            text = "No allergies recorded (Not assessed — do not assume negative).",
                            fontSize = 13.sp,
                            color = TextTertiary
                        )
                    } else {
                        report.recordedAllergies.forEach { allergy ->
                            Text(
                                text = "• ${allergy.allergenName} (${allergy.severity})${allergy.reaction?.let { " — $it" } ?: ""}",
                                fontSize = 13.sp,
                                color = TextSecondary
                            )
                        }
                    }
                }
            }
        }

        // Medication Table with RxCUI codes
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = White),
                shape = RoundedCornerShape(16.dp),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Active Medication Concept Mappings",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    report.medications.forEach { med ->
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                                Text(
                                    text = med.name,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 15.sp,
                                    color = ForestGreenDark
                                )
                                Text(
                                    text = "Active ingredients: ${med.activeIngredients ?: "Not mapped"}",
                                    fontSize = 13.sp,
                                    color = TextSecondary
                                )
                                Text("RxCUI: ${med.rxcui ?: "Unmatched"}", fontSize = 12.sp, color = TextTertiary)
                                Text("Dose: ${med.dose ?: "Not recorded"}", fontSize = 12.sp, color = TextSecondary)
                                Text("Frequency: ${med.frequency ?: "Not recorded"}", fontSize = 12.sp, color = TextSecondary)
                                Text("Route: ${med.route ?: "Not recorded"}", fontSize = 12.sp, color = TextSecondary)
                        }
                        HorizontalDivider(color = BorderGray, thickness = 0.5.dp)
                    }
                }
            }
        }

        // Formal Findings
        item {
            Text(
                text = "Pharmacological & Allergy Findings (${report.findings.size})",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        }

        items(report.findings) { finding ->
            ClinicianFindingCard(finding)
        }

        if (report.medicationDetails.isNotEmpty()) {
            item { SectionHeading("Medicine reference guides") }
            itemsIndexed(
                items = report.medicationDetails,
                key = { index, detail -> "clinician-medicine-$index-${detail.medicineName}" }
            ) { _, detail -> MedicationLabelCard(detail) }
        }

        item {
            if (report.disclaimer.isNotBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(report.disclaimer, modifier = Modifier.padding(14.dp), style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                }
                Spacer(Modifier.height(8.dp))
            }
            ReferralBanner()
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun ClinicianFindingCard(finding: ClinicianFindingItem) {
    Card(
        colors = CardDefaults.cardColors(containerColor = when (finding.severity.lowercase()) {
            "critical", "high", "high risk" -> CriticalRedBg.copy(alpha = .72f)
            "warning", "moderate" -> ReviewAmberBg.copy(alpha = .76f)
            else -> MaterialTheme.colorScheme.surface
        }),
        shape = RoundedCornerShape(16.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${finding.drugA} ↔ ${finding.drugB ?: "N/A"}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                val sev = FindingSeverity.from(finding.severity)
                SeverityBadge(sev)
            }

            Spacer(modifier = Modifier.height(6.dp))

            Text("Finding type: ${finding.type}", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)

            Text(
                text = "Mechanism / Clinical Detail:",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = TextSecondary
            )
            Text(
                text = finding.mechanism,
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary
            )

            Spacer(modifier = Modifier.height(8.dp))

            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Source: ${finding.sourceCitation}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextTertiary,
                )
                Text(
                    text = "Confidence: ${finding.confidence}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (finding.confidence.contains("verified", ignoreCase = true)) VerifiedGreen else ReviewAmber
                )
            }
        }
    }
}
