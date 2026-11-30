package com.mediwell.app.ui.screens.medicines

import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mediwell.app.data.model.MedicationItem
import com.mediwell.app.ui.components.MedchckOutlinedField
import com.mediwell.app.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MedicineLibraryScreen(
    medications: List<MedicationItem>,
    onBack: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val filtered = medications.filter {
        query.isBlank() ||
        it.rawName.contains(query, ignoreCase = true) ||
        it.dose.contains(query, ignoreCase = true)
    }

    Scaffold(
        containerColor = Ivory,
        topBar = {
            TopAppBar(
                title = { Text("Medicine Library", fontWeight = FontWeight.SemiBold, color = TextPrimary) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Ivory)
            )
        }
    ) { innerPadding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 20.dp)
        ) {
            Spacer(Modifier.height(12.dp))
            MedchckOutlinedField(
                value = query,
                onValueChange = { query = it },
                placeholder = "Search medicines…",
                leadingIcon = { Icon(Icons.Default.Search, null, tint = TextTertiary) },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(16.dp))

            if (filtered.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            Icons.Default.Medication,
                            null,
                            tint     = TextTertiary,
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            if (query.isBlank()) "No medicines added yet"
                            else "No matches for \"$query\"",
                            color = TextTertiary,
                            fontSize = 14.sp
                        )
                        if (query.isBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "Upload a prescription or add medicines manually in the Rx tab",
                                color    = TextTertiary,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(filtered) { med ->
                        MedicineCard(med)
                    }
                    item { Spacer(Modifier.height(16.dp)) }
                }
            }
        }
    }
}

@Composable
private fun MedicineCard(med: MedicationItem) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 13.dp), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(
                    med.rawName,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp,
                    color = ForestGreenDark
                )
                val medicationDetails = listOf(med.dose, med.frequency, med.route).filter { it.isNotBlank() }
                if (medicationDetails.isEmpty()) {
                    Text("No details provided", fontSize = 13.sp, color = TextTertiary)
                } else {
                    medicationDetails.forEach { detail -> Text(detail, fontSize = 13.sp, color = TextSecondary) }
                }
                if (!med.matchedRxcui.isNullOrBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = VerifiedGreenBg
                    ) {
                        Text(
                            "Active ingredient confirmed",
                            modifier  = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            fontSize  = 10.sp,
                            color     = VerifiedGreen,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}
