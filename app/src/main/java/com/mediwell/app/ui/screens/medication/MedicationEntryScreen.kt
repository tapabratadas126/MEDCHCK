package com.mediwell.app.ui.screens.medication

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import com.mediwell.app.data.ocr.ImageUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.mediwell.app.data.model.MedicationItem
import com.mediwell.app.ui.components.AppTopBar
import com.mediwell.app.ui.components.MedchckOutlinedField
import com.mediwell.app.ui.theme.TealContainer
import com.mediwell.app.ui.theme.TealOnContainer
import com.mediwell.app.ui.theme.TealPrimary
import com.mediwell.app.ui.theme.ForestGreenDark
import com.mediwell.app.ui.theme.SageGreen
import com.mediwell.app.ui.theme.TextTertiary
import com.mediwell.app.ui.theme.VerifiedGreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MedicationEntryScreen(
    viewModel: MedicationViewModel,
    onRunSafetyCheck: () -> Unit,
    onSignOut: () -> Unit
) {
    val medications by viewModel.medications.collectAsState()
    val form by viewModel.form.collectAsState()
    val brandSuggestions by viewModel.brands.collectAsState()
    val entryState by viewModel.entryState.collectAsState()

    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var pendingPhotoUriString by rememberSaveable { mutableStateOf<String?>(null) }

    // Camera capture launcher backed by a FileProvider URI saved across recreation/process death.
    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { captured ->
        val uriString = viewModel.getPendingPhotoUri() ?: pendingPhotoUriString
        viewModel.clearPendingPhotoUri()
        pendingPhotoUriString = null

        val photoUri = uriString?.let { runCatching { Uri.parse(it) }.getOrNull() }
        if (!captured) {
            if (photoUri != null) {
                coroutineScope.launch(Dispatchers.IO) {
                    runCatching { context.contentResolver.delete(photoUri, null, null) }
                }
            }
            return@rememberLauncherForActivityResult
        }

        if (photoUri == null) {
            coroutineScope.launch {
                snackbarHostState.showSnackbar("Unable to locate captured photo. Please try again.")
            }
            return@rememberLauncherForActivityResult
        }

        coroutineScope.launch {
            try {
                val base64 = withContext(Dispatchers.IO) {
                    try {
                        ImageUtils.uriToBase64(context, photoUri)
                    } finally {
                        runCatching { context.contentResolver.delete(photoUri, null, null) }
                    }
                }
                if (!base64.isNullOrBlank()) {
                    viewModel.processOcr(base64)
                } else {
                    snackbarHostState.showSnackbar("Failed to process captured image")
                }
            } catch (e: Throwable) {
                Log.e("MedicationEntry", "Camera capture error", e)
                snackbarHostState.showSnackbar("Unable to process camera image: ${e.message ?: "Unknown error"}")
            }
        }
    }

    val launchCameraCapture: () -> Unit = {
        try {
            val photoUri = createPrescriptionCaptureUri(context)
            viewModel.setPendingPhotoUri(photoUri.toString())
            pendingPhotoUriString = photoUri.toString()
            cameraLauncher.launch(photoUri)
        } catch (e: Throwable) {
            viewModel.clearPendingPhotoUri()
            pendingPhotoUriString = null
            Log.e("MedicationEntry", "Error launching camera", e)
            coroutineScope.launch {
                snackbarHostState.showSnackbar("Could not open camera: ${e.message ?: "Unknown error"}")
            }
        }
    }

    // Photo Picker launcher for gallery images (requires no dangerous storage permissions on modern Android)
    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        coroutineScope.launch {
            try {
                val base64 = withContext(Dispatchers.IO) { ImageUtils.uriToBase64(context, uri) }
                if (!base64.isNullOrBlank()) {
                    viewModel.processOcr(base64)
                } else {
                    snackbarHostState.showSnackbar("Failed to decode prescription image")
                }
            } catch (e: Throwable) {
                Log.e("MedicationEntry", "Gallery photo picker error", e)
                snackbarHostState.showSnackbar("Unable to read selected photo: ${e.message ?: "Unknown error"}")
            }
        }
    }

    // Runtime Permission Launcher for CAMERA
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            launchCameraCapture()
        } else {
            coroutineScope.launch {
                snackbarHostState.showSnackbar("Camera permission is required to scan prescriptions")
            }
        }
    }

    LaunchedEffect(entryState) {
        when (entryState) {
            is MedicationEntryState.Success -> {
                snackbarHostState.showSnackbar((entryState as MedicationEntryState.Success).message)
                viewModel.clearState()
            }
            is MedicationEntryState.Error -> {
                snackbarHostState.showSnackbar((entryState as MedicationEntryState.Error).message)
                viewModel.clearState()
            }
            else -> Unit
        }
    }

    Scaffold(
        topBar = {
            AppTopBar(
                title = "My Medications",
                actions = {
                    Text(
                        text = "Sign out",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier
                            .clickable { onSignOut() }
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Header Explanation
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "Add Your Active Prescriptions",
                            style = MaterialTheme.typography.titleMedium,
                            color = TealOnContainer,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Enter each medicine name, dose, frequency, and route, or scan your prescription. MEDCHCK checks medicine details and potential interactions.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TealOnContainer
                        )
                    }
                }
            }

            // OCR Scanning Actions (Camera & Photo Picker)
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Camera Button
                    OutlinedButton(
                        onClick = {
                            try {
                                val hasPermission = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.CAMERA
                                ) == PackageManager.PERMISSION_GRANTED

                                if (hasPermission) {
                                    launchCameraCapture()
                                } else {
                                    permissionLauncher.launch(Manifest.permission.CAMERA)
                                }
                            } catch (e: Throwable) {
                                Log.e("MedicationEntry", "Camera click error", e)
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar("Unable to start camera: ${e.message}")
                                }
                            }
                        },
                        enabled = entryState !is MedicationEntryState.ScanningOcr && entryState !is MedicationEntryState.Normalizing,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        if (entryState is MedicationEntryState.ScanningOcr) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                color = TealPrimary,
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Scanning...", fontSize = 13.sp)
                        } else {
                            Icon(Icons.Default.CameraAlt, contentDescription = "Camera", tint = TealPrimary)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Scan Camera", color = TealPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        }
                    }

                    // Gallery / Photo Picker Button
                    OutlinedButton(
                        onClick = {
                            try {
                                galleryLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            } catch (e: Throwable) {
                                Log.e("MedicationEntry", "Gallery click error", e)
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar("Unable to open photo picker: ${e.message}")
                                }
                            }
                        },
                        enabled = entryState !is MedicationEntryState.ScanningOcr && entryState !is MedicationEntryState.Normalizing,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.Image, contentDescription = "Gallery", tint = TealPrimary)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Pick Photo", color = TealPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    }
                }
            }

            // Quick Example Chips
            item {
                Column {
                    Text(
                        text = "Example medication entries",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PresetChip("Warfarin 5mg") { viewModel.setQuickFill("Warfarin", "5 mg", "Once daily evening", "Oral") }
                        PresetChip("Aspirin 75mg") { viewModel.setQuickFill("Aspirin", "75 mg", "Once daily", "Oral") }
                        PresetChip("Crocin 650mg") { viewModel.setQuickFill("Crocin", "650 mg", "Every 6 hours as needed", "Oral") }
                        PresetChip("Dolo 650mg") { viewModel.setQuickFill("Dolo", "650 mg", "Thrice daily", "Oral") }
                        PresetChip("Simvastatin 20mg") { viewModel.setQuickFill("Simvastatin", "20 mg", "At bedtime", "Oral") }
                        PresetChip("Clarithromycin 500mg") { viewModel.setQuickFill("Clarithromycin", "500 mg", "Twice daily", "Oral") }
                    }
                }
            }

            // Form Entry Card
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(16.dp),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp)
                    ) {
                        Text(
                            text = "Medication Details",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(12.dp))

                        // Medication Name Field
                        ExposedDropdownMenuBox(expanded = brandSuggestions.isNotEmpty(), onExpandedChange = {}) {
                        MedchckOutlinedField(
                            value = form.name,
                            onValueChange = { viewModel.updateName(it) },
                            label = "Medicine name",
                            placeholder = "Brand or generic name",
                            leadingIcon = {
                                Icon(Icons.Default.Medication, contentDescription = null, tint = TealPrimary)
                            },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryEditable)
                        )
                        ExposedDropdownMenu(expanded = brandSuggestions.isNotEmpty(), onDismissRequest = { }) {
                            brandSuggestions.forEach { row -> DropdownMenuItem(text = { Text(row.brandName) }, onClick = { viewModel.chooseBrand(row) }) }
                        }
                        }

                        Text("Composition", fontWeight = FontWeight.SemiBold, color = ForestGreenDark, fontSize = 14.sp)
                        form.compositions.forEachIndexed { index, ingredient ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                MedchckOutlinedField(value = ingredient, onValueChange = { viewModel.updateComposition(index, it) }, label = "Ingredient", modifier = Modifier.weight(1f))
                                if (index == form.compositions.lastIndex) IconButton(onClick=viewModel::addComposition) { Icon(Icons.Default.Add, contentDescription="Add ingredient") }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        // Dose Field
                        MedchckOutlinedField(
                            value = form.dose,
                            onValueChange = { viewModel.updateDose(it) },
                            label = "Dose & strength",
                            placeholder = "e.g. 500 mg, 1 tablet, 10 ml",
                            modifier = Modifier.fillMaxWidth()
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        // Frequency Dropdown
                        FrequencyDropdown(
                            selected = form.frequency,
                            onSelect = { viewModel.updateFrequency(it) }
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        // Route Dropdown
                        RouteDropdown(
                            selected = form.route,
                            onSelect = { viewModel.updateRoute(it) }
                        )

                        Spacer(modifier = Modifier.height(16.dp))

                        // Add Button
                        Button(
                            onClick = { viewModel.addMedication() },
                            enabled = form.isValid && entryState !is MedicationEntryState.Normalizing && entryState !is MedicationEntryState.ScanningOcr,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = TealPrimary)
                        ) {
                            if (entryState is MedicationEntryState.Normalizing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    color = Color.White,
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Checking medicine details...")
                            } else {
                                Icon(Icons.Default.Add, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Add to Medication List")
                            }
                        }
                    }
                }
            }

            // Active Medication List Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Active Medications (${medications.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Medication Cards
            if (medications.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No medications entered yet.\nAdd at least 2 medications to check for interactions.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.secondary,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                }
            } else {
                items(medications, key = { it.id }) { med ->
                    MedicationCard(
                        item = med,
                        onDelete = { viewModel.deleteMedication(med.id) }
                    )
                }
            }

            // Run Safety Check CTA
            item {
                Spacer(modifier = Modifier.height(8.dp))
                Button(
                    onClick = onRunSafetyCheck,
                    enabled = medications.isNotEmpty(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = TealPrimary)
                ) {
                    Icon(Icons.Default.Search, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (medications.size >= 2) "Run Safety Review (${medications.size} Meds)" else "Review Medication Details",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun MedicationCard(
    item: MedicationItem,
    onDelete: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(14.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = item.rawName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    if (item.matchedRxcui != null) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.Default.Verified,
                            contentDescription = "RxCUI Resolved",
                            tint = VerifiedGreen,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = item.displaySubtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.secondary
                )

                if (item.matchedRxcui != null) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "RxCUI: ${item.matchedRxcui} • Ingredient: ${item.normalizedIngredient ?: item.rawName}",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextTertiary
                    )
                }
            }

            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Default.DeleteOutline,
                    contentDescription = "Remove",
                    tint = TextTertiary
                )
            }
        }
    }
}

@Composable
private fun PresetChip(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .background(color = SageGreen, shape = RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = TealPrimary,
            fontWeight = FontWeight.Medium
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FrequencyDropdown(selected: String, onSelect: (String) -> Unit) {
    val options = listOf("Once daily", "Twice daily", "Thrice daily", "Four times daily", "Every 6 hours as needed", "Once weekly", "As directed")
    var expanded by remember { mutableStateOf(false) }

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = !expanded },
        modifier = Modifier.fillMaxWidth()
    ) {
        MedchckOutlinedField(
            value = selected,
            onValueChange = {},
            readOnly = true,
            label = "Frequency",
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                .fillMaxWidth()
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option) },
                    onClick = {
                        onSelect(option)
                        expanded = false
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RouteDropdown(selected: String, onSelect: (String) -> Unit) {
    val routes = listOf("Oral", "Inhalation", "Topical", "Sublingual", "Subcutaneous", "Intramuscular", "Ophthalmic")
    var expanded by remember { mutableStateOf(false) }

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = !expanded },
        modifier = Modifier.fillMaxWidth()
    ) {
        MedchckOutlinedField(
            value = selected,
            onValueChange = {},
            readOnly = true,
            label = "Route",
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                .fillMaxWidth()
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            routes.forEach { route ->
                DropdownMenuItem(
                    text = { Text(route) },
                    onClick = {
                        onSelect(route)
                        expanded = false
                    }
                )
            }
        }
    }
}

private fun createPrescriptionCaptureUri(context: Context): Uri {
    val capturesDir = File(context.cacheDir, "prescriptions").apply { mkdirs() }
    val photoFile = File.createTempFile("rx_scan_", ".jpg", capturesDir)
    return FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        photoFile
    )
}
