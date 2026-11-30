package com.mediwell.app.ui.screens.dashboard

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mediwell.app.ui.components.SectionHeading
import com.mediwell.app.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    viewModel: DashboardViewModel,
    onUploadRx: () -> Unit,
    onViewProfile: () -> Unit,
    onViewReport: () -> Unit,
    onSignOut: () -> Unit
) {
    val state by viewModel.state.collectAsState()

    Scaffold(
        containerColor = Ivory,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        "MEDCHCK",
                        fontWeight = FontWeight.Bold,
                        color = ForestGreen,
                        fontSize = 18.sp
                    )
                },
                actions = {
                    IconButton(onClick = onSignOut) {
                        Icon(Icons.Default.Logout, "Sign out", tint = TextTertiary)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Ivory)
            )
        }
    ) { innerPadding ->
        if (state.isLoading) {
            Box(
                Modifier.fillMaxSize().padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = ForestGreen)
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // ── Welcome section ───────────────────────────────────────────────
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("Welcome back", style = MaterialTheme.typography.bodyLarge, color = TextSecondary)
                Text(
                    state.displayName.ifBlank { "Patient" },
                    style = MaterialTheme.typography.headlineLarge,
                    color = ForestGreenDark
                )
                Text("Your medication safety overview", style = MaterialTheme.typography.bodyMedium, color = TextTertiary)
            }

            // ── Stats row ─────────────────────────────────────────────────────
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCard(
                    modifier = Modifier.weight(1f),
                    value    = "${state.activeMedicationCount}",
                    label    = "Active Medicines",
                    icon     = Icons.Default.Medication,
                    iconTint = ForestGreen,
                    bgColor  = MaterialTheme.colorScheme.surface
                )
                StatCard(
                    modifier = Modifier.weight(1f),
                    value    = "${state.attentionItemCount}",
                    label    = "Needs Attention",
                    icon     = Icons.Default.Warning,
                    iconTint = ReviewAmber,
                    bgColor  = MaterialTheme.colorScheme.surface
                )
            }

            // ── Profile completion ────────────────────────────────────────────
            if (!state.profileComplete) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = WarningOrangeBg,
                    modifier = Modifier.fillMaxWidth().clickable { onViewProfile() }
                ) {
                    Row(
                        Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.AccountCircle,
                            null,
                            tint = WarningOrange,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                "Complete your health profile",
                                fontWeight = FontWeight.SemiBold,
                                fontSize   = 13.sp,
                                color      = WarningOrange
                            )
                            Text(
                                "Adding allergies and conditions improves your safety analysis",
                                fontSize = 11.sp,
                                color    = TextSecondary
                            )
                        }
                        Icon(Icons.Default.ChevronRight, null, tint = WarningOrange)
                    }
                }
            }

            // ── Quick actions ─────────────────────────────────────────────────
            SectionHeading("Quick actions", supportingText = "Choose where you’d like to continue.")
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 1.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(horizontal = 6.dp)) {
                    QuickActionRow(Icons.Default.DocumentScanner, "Upload a prescription", onUploadRx)
                    HorizontalDivider(color = BorderGray, thickness = .5.dp)
                    QuickActionRow(Icons.Default.Person, "Health profile", onViewProfile)
                    HorizontalDivider(color = BorderGray, thickness = .5.dp)
                    QuickActionRow(Icons.Default.Assessment, "View reports", onViewReport)
                }
            }
            // ── Disclaimer ────────────────────────────────────────────────────
            Surface(
                shape  = RoundedCornerShape(16.dp),
                color  = SageGreen,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.Top) {
                    Icon(Icons.Default.LocalPharmacy, contentDescription = null, tint = ForestGreen, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "Always consult a qualified pharmacist or doctor before changing or stopping any medication.",
                        fontSize = 12.sp,
                        color = ForestGreen,
                        lineHeight = 17.sp
                    )
                }
            }

            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun StatCard(
    modifier: Modifier,
    value: String,
    label: String,
    icon: ImageVector,
    iconTint: androidx.compose.ui.graphics.Color,
    bgColor: androidx.compose.ui.graphics.Color
) {
    Surface(shape = RoundedCornerShape(16.dp), color = bgColor, tonalElevation = 1.dp, modifier = modifier) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Icon(icon, null, tint = iconTint, modifier = Modifier.size(20.dp))
            Text(value, fontWeight = FontWeight.SemiBold, fontSize = 25.sp, color = ForestGreenDark)
            Text(label, fontSize = 12.sp, color = TextSecondary)
        }
    }
}

@Composable
private fun QuickActionRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(SageGreen),
            contentAlignment = Alignment.Center
        ) { Icon(icon, null, tint = ForestGreen, modifier = Modifier.size(20.dp)) }
        Spacer(Modifier.width(12.dp))
        Text(label, modifier = Modifier.weight(1f), fontSize = 14.sp, fontWeight = FontWeight.Medium, color = TextPrimary)
        Icon(Icons.Default.ChevronRight, null, tint = TextTertiary, modifier = Modifier.size(20.dp))
    }
}
