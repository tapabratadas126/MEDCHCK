package com.mediwell.app.ui.screens.reports

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mediwell.app.data.model.SavedReportEntity
import com.mediwell.app.data.model.PatientViewReport
import com.mediwell.app.ui.screens.report.PatientViewContent
import com.mediwell.app.data.repository.ReportRepository
import com.mediwell.app.ui.theme.*
import com.mediwell.app.util.AppResult
import kotlinx.coroutines.launch
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportsListScreen(
    userId: String,
    reportRepository: ReportRepository,
    onViewReport: () -> Unit,
    onBack: () -> Unit
) {
    var reports by remember { mutableStateOf<List<SavedReportEntity>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var selectedReport by remember { mutableStateOf<PatientViewReport?>(null) }
    var detailUnavailable by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<SavedReportEntity?>(null) }
    val scope = rememberCoroutineScope()

    fun refresh() {
        scope.launch {
            loading = true
            error = null
            when (val result = reportRepository.loadSavedReports(userId)) {
                is AppResult.Success -> reports = result.data
                is AppResult.Error -> error = result.message
                else -> Unit
            }
            loading = false
        }
    }

    LaunchedEffect(userId) { refresh() }

    Scaffold(
        containerColor = Ivory,
        topBar = {
            TopAppBar(
                title = { Text(if (selectedReport == null && !detailUnavailable) "Reports" else "Saved Safety Report", fontWeight = FontWeight.SemiBold, color = TextPrimary) },
                navigationIcon = { if (selectedReport != null || detailUnavailable) IconButton(onClick = { selectedReport = null; detailUnavailable = false }) { Icon(Icons.Default.ArrowBack, "Back to reports") } },
                actions = { IconButton(onClick = ::refresh) { Icon(Icons.Default.Refresh, "Refresh reports") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Ivory)
            )
        }
    ) { innerPadding ->
        if (detailUnavailable) {
            Surface(Modifier.fillMaxSize().padding(innerPadding).padding(20.dp), color = SageGreen, shape = RoundedCornerShape(20.dp)) {
                Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("This report is incomplete", style = MaterialTheme.typography.titleLarge, color = ForestGreen)
                    Text("This section isn't available for this older report.", style = MaterialTheme.typography.bodyLarge, color = TextSecondary)
                }
            }
        } else if (selectedReport != null) {
            PatientViewContent(selectedReport!!, Modifier.padding(innerPadding))
        } else Column(
            Modifier.fillMaxSize().padding(innerPadding).padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (loading) {
                CircularProgressIndicator(color = ForestGreen, modifier = Modifier.padding(32.dp))
            } else if (error != null) {
                Text(error.orEmpty(), color = CriticalRed, textAlign = TextAlign.Center, modifier = Modifier.padding(24.dp))
            } else if (reports.isEmpty()) {
                Spacer(Modifier.height(24.dp))
                Icon(Icons.Default.Assessment, null, tint = TextTertiary, modifier = Modifier.size(56.dp))
                Spacer(Modifier.height(16.dp))
                Text("No saved reports yet", fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = TextPrimary)
                Spacer(Modifier.height(8.dp))
                Text("Completed safety checks will be listed here.", fontSize = 13.sp, color = TextTertiary, textAlign = TextAlign.Center)
            } else {
                Text("Saved safety checks", fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = TextPrimary, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
                    items(reports, key = { it.id }) { report ->
                        val summary = runCatching { report.patientViewJson?.jsonObject }.getOrNull()
                        val medicationCount = runCatching { summary?.get("totalMedicationsChecked")?.jsonPrimitive?.intOrNull }.getOrNull() ?: 0
                        val findingCount = runCatching { summary?.get("totalFindings")?.jsonPrimitive?.intOrNull }.getOrNull() ?: 0
                        Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(16.dp), tonalElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
                            Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(
                                    Modifier.weight(1f).clickable {
                                        val decoded = runCatching { reportRepository.decodePatientReport(report) }.getOrNull()
                                        selectedReport = decoded
                                        detailUnavailable = decoded == null
                                    }.padding(vertical = 6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text("Medication safety report", fontWeight = FontWeight.SemiBold, color = ForestGreenDark, style = MaterialTheme.typography.titleMedium)
                                    Text(report.generatedAt ?: "Saved report", fontSize = 12.sp, color = TextTertiary)
                                    Text("$medicationCount medicine(s) checked • $findingCount safety notice(s)", fontSize = 13.sp, color = TextSecondary)
                                }
                                IconButton(onClick = { deleteTarget = report }, modifier = Modifier.size(48.dp)) {
                                    Icon(Icons.Default.DeleteOutline, "Delete report", tint = CriticalRed)
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            Button(
                onClick = onViewReport,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ForestGreen)
            ) {
                Icon(Icons.Default.Add, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Run New Safety Check")
            }
        }
    }
    deleteTarget?.let { target ->
        AlertDialog(onDismissRequest = { deleteTarget = null }, containerColor = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(20.dp), title = { Text("Delete saved report?") }, text = { Text("This report will be permanently deleted.") }, confirmButton = { TextButton(onClick = { scope.launch { when (reportRepository.deleteSavedReport(userId, target.id)) { is AppResult.Success -> { reports = reports.filterNot { it.id == target.id }; deleteTarget = null }; is AppResult.Error -> { error = "Could not delete report"; deleteTarget = null }; else -> Unit } } }) { Text("Delete", color = CriticalRed) } }, dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Cancel") } })
    }
}
