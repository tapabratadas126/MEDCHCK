package com.mediwell.app.ui.navigation

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.Color
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.*
import com.mediwell.app.data.auth.AuthRepository
import com.mediwell.app.data.client.GeminiClient
import com.mediwell.app.data.client.RxNormClient
import com.mediwell.app.data.repository.MedicationRepository
import com.mediwell.app.data.repository.ProfileRepository
import com.mediwell.app.data.repository.ReportRepository
import com.mediwell.app.data.repository.SafetyEngineRepository
import com.mediwell.app.ui.screens.auth.AuthScreen
import com.mediwell.app.ui.screens.auth.AuthViewModel
import com.mediwell.app.ui.screens.dashboard.DashboardScreen
import com.mediwell.app.ui.screens.dashboard.DashboardViewModel
import com.mediwell.app.ui.screens.medication.MedicationEntryScreen
import com.mediwell.app.ui.screens.medication.MedicationViewModel
import com.mediwell.app.ui.screens.medicines.MedicineLibraryScreen
import com.mediwell.app.ui.screens.profile.ProfileScreen
import com.mediwell.app.ui.screens.profile.ProfileViewModel
import com.mediwell.app.ui.screens.report.ReportScreen
import com.mediwell.app.ui.screens.report.ReportViewModel
import com.mediwell.app.ui.screens.reports.ReportsListScreen
import com.mediwell.app.ui.screens.onboarding.OnboardingScreen
import com.mediwell.app.ui.theme.*
import kotlinx.coroutines.launch

private data class BottomNavItem(
    val screen: Screen,
    val label: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector = icon
)

private val bottomNavItems = listOf(
    BottomNavItem(Screen.Dashboard,     "Home",     Icons.Default.Home),
    BottomNavItem(Screen.Prescriptions, "Rx",       Icons.Default.Description),
    BottomNavItem(Screen.MedicineLibrary,"Medicines",Icons.Default.Medication),
    BottomNavItem(Screen.Reports,       "Reports",  Icons.Default.Assessment),
    BottomNavItem(Screen.Profile,       "Profile",  Icons.Default.Person)
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppNavHost(navController: NavHostController = rememberNavController()) {
    val context         = LocalContext.current
    val coroutineScope  = rememberCoroutineScope()

    val authRepository      = remember { AuthRepository(context) }
    val rxNormClient        = remember { RxNormClient() }
    val medicationRepository= remember { MedicationRepository(rxNormClient) }
    val safetyEngine        = remember { SafetyEngineRepository() }
    val geminiClient        = remember { GeminiClient() }
    val reportRepository    = remember { ReportRepository(geminiClient) }
    val profileRepository   = remember { ProfileRepository() }

    // Observe session changes so protected destinations recompose if the session ends.
    val authenticatedSession by authRepository.currentUserSession.collectAsState(initial = null)
    val currentUserId = authRepository.getCurrentUserId()
        ?.takeIf { authenticatedSession?.userId == null || authenticatedSession?.userId == it }
    val onAuthenticationRequired = {
        navController.navigate(Screen.Auth.route) {
            popUpTo(0) { inclusive = true }
            launchSingleTop = true
        }
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination  = navBackStackEntry?.destination

    // Determine whether bottom bar should be visible
    val showBottomBar = bottomNavItems.any { item ->
        currentDestination?.hierarchy?.any { it.route == item.screen.route } == true
    }

    Box(Modifier.fillMaxSize().background(Ivory)) {
        NavHost(
            navController    = navController,
            startDestination = Screen.Auth.route,
            // Keep the final scroll target clear of the navigation surface and Android system inset.
            modifier         = Modifier.fillMaxSize().padding(bottom = if (showBottomBar) 128.dp else 0.dp)
        ) {
            // ── Auth (pre-login, no bottom bar) ──────────────────────────────
            composable(Screen.Auth.route) {
                val vm: AuthViewModel = viewModel { AuthViewModel(authRepository) }
                AuthScreen(viewModel = vm, onAuthSuccess = {
                    coroutineScope.launch {
                        navController.navigate(Screen.Onboarding.route) { popUpTo(Screen.Auth.route) { inclusive = true } }
                    }
                })
            }

            composable(Screen.Onboarding.route) {
                RequireAuthenticatedUserId(currentUserId, onAuthenticationRequired) { userId ->
                    OnboardingScreen(onFinish = {
                        coroutineScope.launch { runCatching { profileRepository.markOnboardingSeen(userId) }; navController.navigate(Screen.Dashboard.route) { popUpTo(Screen.Onboarding.route) { inclusive = true } } }
                    })
                }
            }

            // ── Dashboard ────────────────────────────────────────────────────
            composable(Screen.Dashboard.route) {
                RequireAuthenticatedUserId(currentUserId, onAuthenticationRequired) { userId ->
                    val vm: DashboardViewModel = viewModel {
                        DashboardViewModel(medicationRepository, reportRepository, profileRepository, userId)
                    }
                    DashboardScreen(
                        viewModel      = vm,
                        onUploadRx     = { navController.navigate(Screen.Prescriptions.route) },
                        onViewProfile  = { navController.navigate(Screen.Profile.route) },
                        onViewReport   = { navController.navigate(Screen.Reports.route) },
                        onSignOut      = {
                            coroutineScope.launch { authRepository.signOut() }
                            navController.navigate(Screen.Auth.route) {
                                popUpTo(0) { inclusive = true }
                            }
                        }
                    )
                }
            }

            // ── Prescriptions / Medication entry ─────────────────────────────
            composable(Screen.Prescriptions.route) {
                RequireAuthenticatedUserId(currentUserId, onAuthenticationRequired) { userId ->
                    val vm: MedicationViewModel = viewModel {
                        MedicationViewModel(medicationRepository, userId)
                    }
                    MedicationEntryScreen(
                        viewModel       = vm,
                        onRunSafetyCheck= { navController.navigate(Screen.Report.route) },
                        onSignOut       = {
                            coroutineScope.launch { authRepository.signOut() }
                            navController.navigate(Screen.Auth.route) {
                                popUpTo(0) { inclusive = true }
                            }
                        }
                    )
                }
            }

            // Legacy route alias kept for existing back-stack entries
            composable(Screen.MedicationEntry.route) {
                RequireAuthenticatedUserId(currentUserId, onAuthenticationRequired) { userId ->
                    val vm: MedicationViewModel = viewModel {
                        MedicationViewModel(medicationRepository, userId)
                    }
                    MedicationEntryScreen(
                        viewModel       = vm,
                        onRunSafetyCheck= { navController.navigate(Screen.Report.route) },
                        onSignOut       = {
                            coroutineScope.launch { authRepository.signOut() }
                            navController.navigate(Screen.Auth.route) {
                                popUpTo(0) { inclusive = true }
                            }
                        }
                    )
                }
            }

            // ── Safety Report (detail) ────────────────────────────────────────
            composable(Screen.Report.route) {
                RequireAuthenticatedUserId(currentUserId, onAuthenticationRequired) { userId ->
                    val currentMedications = medicationRepository.medications.value
                    val vm: ReportViewModel = viewModel {
                        ReportViewModel(safetyEngine, reportRepository, profileRepository, userId, currentMedications)
                    }
                    ReportScreen(viewModel = vm, onBack = { navController.popBackStack() })
                }
            }

            // ── Medicine Library ──────────────────────────────────────────────
            composable(Screen.MedicineLibrary.route) {
                RequireAuthenticatedUserId(currentUserId, onAuthenticationRequired) {
                    MedicineLibraryScreen(
                        medications = medicationRepository.medications.value,
                        onBack      = { navController.popBackStack() }
                    )
                }
            }

            // ── Reports history ───────────────────────────────────────────────
            composable(Screen.Reports.route) {
                RequireAuthenticatedUserId(currentUserId, onAuthenticationRequired) { userId ->
                    ReportsListScreen(
                        userId     = userId,
                        reportRepository = reportRepository,
                        onViewReport= { navController.navigate(Screen.Report.route) },
                        onBack      = { navController.popBackStack() }
                    )
                }
            }

            // ── Profile ───────────────────────────────────────────────────────
            composable(Screen.Profile.route) {
                RequireAuthenticatedUserId(currentUserId, onAuthenticationRequired) { userId ->
                    val vm: ProfileViewModel = viewModel {
                        ProfileViewModel(profileRepository, userId)
                    }
                    ProfileScreen(viewModel = vm)
                }
            }
        }
        if (showBottomBar) {
            val selectedIndex = bottomNavItems.indexOfFirst { item -> currentDestination?.hierarchy?.any { it.route == item.screen.route } == true }.coerceAtLeast(0)
            Box(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 14.dp, vertical = 8.dp)) {
                FloatingBottomNav(selectedIndex) { item -> navController.navigate(item.route) { popUpTo(navController.graph.findStartDestination().id) { saveState = true }; launchSingleTop = true; restoreState = true } }
            }
        }
    }
}

@Composable
private fun RequireAuthenticatedUserId(
    userId: String?,
    onAuthenticationRequired: () -> Unit,
    content: @Composable (String) -> Unit
) {
    if (userId == null) {
        LaunchedEffect(Unit) { onAuthenticationRequired() }
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Your session ended. Please sign in again.", color = TextSecondary)
        }
    } else {
        content(userId)
    }
}

@Composable
private fun FloatingBottomNav(selectedIndex: Int, onSelect: (Screen) -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().height(76.dp).shadow(7.dp, RoundedCornerShape(20.dp)),
        shape = RoundedCornerShape(20.dp),
        color = White.copy(alpha = .97f),
        tonalElevation = 2.dp
    ) {
        Row(Modifier.fillMaxSize().padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            bottomNavItems.forEachIndexed { index, item ->
                val selected = selectedIndex == index
                val indicatorColor by animateColorAsState(
                    targetValue = if (selected) SageGreen else Color.Transparent,
                    animationSpec = tween(durationMillis = 220),
                    label = "nav-indicator-$index"
                )
                val contentColor by animateColorAsState(
                    targetValue = if (selected) ForestGreen else TextTertiary,
                    animationSpec = tween(durationMillis = 180),
                    label = "nav-content-$index"
                )
                Column(
                    modifier = Modifier.weight(1f).fillMaxHeight().selectable(selected = selected, onClick = { onSelect(item.screen) }, role = Role.Tab),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Box(
                        modifier = Modifier.size(width = 38.dp, height = 30.dp).background(indicatorColor, RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(item.icon, contentDescription = item.label, tint = contentColor, modifier = Modifier.size(21.dp))
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = item.label,
                        color = contentColor,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        fontWeight = if (selected) androidx.compose.ui.text.font.FontWeight.SemiBold else androidx.compose.ui.text.font.FontWeight.Medium
                    )
                }
            }
        }
    }
}
