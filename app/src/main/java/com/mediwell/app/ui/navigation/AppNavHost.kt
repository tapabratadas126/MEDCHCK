package com.mediwell.app.ui.navigation

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.mediwell.app.AppContainer
import com.mediwell.app.MediwellApplication
import com.mediwell.app.data.auth.AuthRepository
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
import com.mediwell.app.ui.screens.onboarding.OnboardingScreen
import com.mediwell.app.ui.screens.profile.ProfileScreen
import com.mediwell.app.ui.screens.profile.ProfileViewModel
import com.mediwell.app.ui.screens.report.ReportScreen
import com.mediwell.app.ui.screens.report.ReportViewModel
import com.mediwell.app.ui.screens.reports.ReportsListScreen
import com.mediwell.app.ui.screens.vault.PrivateVaultScreen
import com.mediwell.app.ui.theme.ForestGreen
import com.mediwell.app.ui.theme.Ivory
import com.mediwell.app.ui.theme.SageGreen
import com.mediwell.app.ui.theme.TextSecondary
import com.mediwell.app.ui.theme.TextTertiary
import com.mediwell.app.ui.theme.White
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

private data class BottomNavItem(
    val screen: Screen,
    val label: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector = icon
)

private val bottomNavItems = listOf(
    BottomNavItem(Screen.Dashboard, "Home", Icons.Default.Home),
    BottomNavItem(Screen.Prescriptions, "Rx", Icons.Default.Description),
    BottomNavItem(Screen.MedicineLibrary, "Medicines", Icons.Default.Medication),
    BottomNavItem(Screen.Reports, "Reports", Icons.Default.Assessment),
    BottomNavItem(Screen.Profile, "Profile", Icons.Default.Person)
)

@Composable
fun AppNavHost(navController: NavHostController = rememberNavController()) {
    val context = LocalContext.current
    val container = remember(context) {
        (context.applicationContext as? MediwellApplication)?.container ?: AppContainer(context)
    }
    val authRepository = remember(context) { AuthRepository(context) }
    val authStateFlow = remember(authRepository) { authRepository.observeAuthState() }
    val initialAuthState = remember(authRepository) { authRepository.currentAuthStateSnapshot() }
    val authState by authStateFlow.collectAsState(initial = initialAuthState)
    var vaultUnlockedUserId by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(authState) {
        val userId = (authState as? StartupAuthState.Authenticated)?.userId
        if (userId == null) {
            container.privateVaultRepository.lock()
            vaultUnlockedUserId = null
        } else if (vaultUnlockedUserId != userId) {
            vaultUnlockedUserId = if (runCatching { container.privateVaultRepository.tryAutoUnlock(userId) }.getOrDefault(false)) userId else null
        }
    }

    val authenticatedUserId = (authState as? StartupAuthState.Authenticated)?.userId
    if (authenticatedUserId != null && vaultUnlockedUserId != authenticatedUserId) {
        PrivateVaultScreen(
            userId = authenticatedUserId,
            vaultRepository = container.privateVaultRepository,
            onUnlocked = { vaultUnlockedUserId = authenticatedUserId }
        )
        return
    }

    MediwellNavHost(
        navController = navController,
        authStateFlow = authStateFlow,
        initialAuthState = initialAuthState,
        resolveCurrentUserId = { authRepository.getCurrentUserId() },
        onSignOutAction = { authRepository.signOut() },
        authRepository = authRepository,
        medicationRepository = container.medicationRepository,
        safetyEngine = container.safetyEngine,
        reportRepository = container.reportRepository,
        profileRepository = container.profileRepository,
        startDestinationResolver = container.startDestinationResolver
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MediwellNavHost(
    navController: NavHostController,
    authStateFlow: Flow<StartupAuthState>,
    initialAuthState: StartupAuthState,
    resolveCurrentUserId: () -> String?,
    onSignOutAction: suspend () -> Unit,
    authRepository: AuthRepository?,
    medicationRepository: MedicationRepository,
    safetyEngine: SafetyEngineRepository,
    reportRepository: ReportRepository,
    profileRepository: ProfileRepository,
    startDestinationResolver: StartDestinationResolver,
    prescriptionsContent: (@Composable (userId: String, onRunSafetyCheck: () -> Unit, onSignOut: () -> Unit) -> Unit)? = null
) {
    val coroutineScope = rememberCoroutineScope()
    val authState by authStateFlow.collectAsState(initial = initialAuthState)

    // Latch the initial start destination only after persisted session & onboarding state load.
    // Saving it in rememberSaveable prevents NavHost from resetting to Auth on Activity recreation.
    var resolvedStartDestination by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(authState) {
        if (resolvedStartDestination == null) {
            resolvedStartDestination = startDestinationResolver.resolveStartRoute(authState)
        }
    }

    val startDestination = resolvedStartDestination
    if (startDestination == null) {
        Box(
            modifier = Modifier.fillMaxSize().background(Ivory),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(color = ForestGreen)
        }
        return
    }

    val onAuthenticationRequired: () -> Unit = {
        navController.navigate(Screen.Auth.route) {
            popUpTo(0) { inclusive = true }
            launchSingleTop = true
        }
    }

    val performSignOut: () -> Unit = {
        coroutineScope.launch {
            onSignOutAction()
            medicationRepository.clearAll()
            navController.navigate(Screen.Auth.route) {
                popUpTo(0) { inclusive = true }
                launchSingleTop = true
            }
        }
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination

    val showBottomBar = bottomNavItems.any { item ->
        currentDestination?.hierarchy?.any { it.route == item.screen.route } == true
    }

    Box(Modifier.fillMaxSize().background(Ivory)) {
        NavHost(
            navController = navController,
            startDestination = startDestination,
            // Keep the final scroll target clear of the navigation surface and Android system inset.
            modifier = Modifier.fillMaxSize().padding(bottom = if (showBottomBar) 128.dp else 0.dp)
        ) {
            // ── Auth (pre-login, no bottom bar) ──────────────────────────────
            composable(Screen.Auth.route) {
                val repo = authRepository ?: error("AuthRepository is required for AuthScreen")
                val vm: AuthViewModel = viewModel { AuthViewModel(repo) }
                AuthScreen(viewModel = vm, onAuthSuccess = {
                    val userId = (authState as? StartupAuthState.Authenticated)?.userId
                        ?: resolveCurrentUserId()
                    if (userId != null) {
                        coroutineScope.launch {
                            val next = startDestinationResolver.resolvePostAuthRoute(userId)
                            navController.navigate(next) {
                                popUpTo(Screen.Auth.route) { inclusive = true }
                                launchSingleTop = true
                            }
                        }
                    }
                })
            }

            composable(Screen.Onboarding.route) {
                RequireAuthenticatedUserId(authState, onAuthenticationRequired) { userId ->
                    OnboardingScreen(onFinish = {
                        coroutineScope.launch {
                            startDestinationResolver.markOnboardingCompleted(userId)
                            navController.navigate(Screen.Dashboard.route) {
                                popUpTo(Screen.Onboarding.route) { inclusive = true }
                                launchSingleTop = true
                            }
                        }
                    })
                }
            }

            // ── Dashboard ────────────────────────────────────────────────────
            composable(Screen.Dashboard.route) {
                RequireAuthenticatedUserId(authState, onAuthenticationRequired) { userId ->
                    val vm: DashboardViewModel = viewModel {
                        DashboardViewModel(medicationRepository, reportRepository, profileRepository, userId)
                    }
                    DashboardScreen(
                        viewModel = vm,
                        onUploadRx = { navController.navigate(Screen.Prescriptions.route) },
                        onViewProfile = { navController.navigate(Screen.Profile.route) },
                        onViewReport = { navController.navigate(Screen.Reports.route) },
                        onSignOut = performSignOut
                    )
                }
            }

            // ── Prescriptions / Medication entry ─────────────────────────────
            composable(Screen.Prescriptions.route) {
                RequireAuthenticatedUserId(authState, onAuthenticationRequired) { userId ->
                    if (prescriptionsContent != null) {
                        prescriptionsContent(
                            userId,
                            { navController.navigate(Screen.Report.route) },
                            performSignOut
                        )
                    } else {
                        val vm: MedicationViewModel = viewModel {
                            MedicationViewModel(medicationRepository, userId, createSavedStateHandle())
                        }
                        MedicationEntryScreen(
                            viewModel = vm,
                            onRunSafetyCheck = { navController.navigate(Screen.Report.route) },
                            onSignOut = performSignOut
                        )
                    }
                }
            }

            // Legacy route alias kept for existing back-stack entries
            composable(Screen.MedicationEntry.route) {
                RequireAuthenticatedUserId(authState, onAuthenticationRequired) { userId ->
                    if (prescriptionsContent != null) {
                        prescriptionsContent(
                            userId,
                            { navController.navigate(Screen.Report.route) },
                            performSignOut
                        )
                    } else {
                        val vm: MedicationViewModel = viewModel {
                            MedicationViewModel(medicationRepository, userId, createSavedStateHandle())
                        }
                        MedicationEntryScreen(
                            viewModel = vm,
                            onRunSafetyCheck = { navController.navigate(Screen.Report.route) },
                            onSignOut = performSignOut
                        )
                    }
                }
            }

            // ── Safety Report (detail) ────────────────────────────────────────
            composable(Screen.Report.route) {
                RequireAuthenticatedUserId(authState, onAuthenticationRequired) { userId ->
                    val currentMedications = medicationRepository.medications.value
                    val vm: ReportViewModel = viewModel {
                        ReportViewModel(safetyEngine, reportRepository, profileRepository, userId, currentMedications)
                    }
                    ReportScreen(viewModel = vm, onBack = { navController.popBackStack() })
                }
            }

            // ── Medicine Library ──────────────────────────────────────────────
            composable(Screen.MedicineLibrary.route) {
                RequireAuthenticatedUserId(authState, onAuthenticationRequired) {
                    MedicineLibraryScreen(
                        medications = medicationRepository.medications.value,
                        onBack = { navController.popBackStack() }
                    )
                }
            }

            // ── Reports history ───────────────────────────────────────────────
            composable(Screen.Reports.route) {
                RequireAuthenticatedUserId(authState, onAuthenticationRequired) { userId ->
                    ReportsListScreen(
                        userId = userId,
                        reportRepository = reportRepository,
                        onViewReport = { navController.navigate(Screen.Report.route) },
                        onBack = { navController.popBackStack() }
                    )
                }
            }

            // ── Profile ───────────────────────────────────────────────────────
            composable(Screen.Profile.route) {
                RequireAuthenticatedUserId(authState, onAuthenticationRequired) { userId ->
                    val vm: ProfileViewModel = viewModel {
                        ProfileViewModel(profileRepository, userId)
                    }
                    ProfileScreen(viewModel = vm)
                }
            }
        }
        if (showBottomBar) {
            val selectedIndex = bottomNavItems.indexOfFirst { item ->
                currentDestination?.hierarchy?.any { it.route == item.screen.route } == true
            }.coerceAtLeast(0)
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                FloatingBottomNav(selectedIndex) { item ->
                    navController.navigate(item.route) {
                        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                }
            }
        }
    }
}

@Composable
private fun RequireAuthenticatedUserId(
    authState: StartupAuthState,
    onAuthenticationRequired: () -> Unit,
    content: @Composable (String) -> Unit
) {
    when (authState) {
        StartupAuthState.Loading -> {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = ForestGreen)
            }
        }
        StartupAuthState.Unauthenticated -> {
            LaunchedEffect(Unit) { onAuthenticationRequired() }
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Your session ended. Please sign in again.", color = TextSecondary)
            }
        }
        is StartupAuthState.Authenticated -> {
            content(authState.userId)
        }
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
        Row(
            Modifier.fillMaxSize().padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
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
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .selectable(selected = selected, onClick = { onSelect(item.screen) }, role = Role.Tab),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 38.dp, height = 30.dp)
                            .background(indicatorColor, RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            item.icon,
                            contentDescription = item.label,
                            tint = contentColor,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = item.label,
                        color = contentColor,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                    )
                }
            }
        }
    }
}
