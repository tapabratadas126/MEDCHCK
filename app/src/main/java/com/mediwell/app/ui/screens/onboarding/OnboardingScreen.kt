package com.mediwell.app.ui.screens.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mediwell.app.ui.theme.*
import kotlinx.coroutines.launch

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun OnboardingScreen(onFinish: () -> Unit) {
    val pager = rememberPagerState(pageCount = { 3 })
    val scope = rememberCoroutineScope()
    val icons = listOf(Icons.Default.Medication, Icons.Default.VerifiedUser, Icons.Default.Assessment)
    val titles = listOf("Add your medicines", "Understand your safety report", "Keep your health details together")
    val details = listOf("Search the medicine catalogue or enter a medicine manually, including its composition.", "Review medicine composition, interactions and confidence tags in one clear report.", "Record allergies, revisit saved reports and keep your health details together.")
    Column(
        Modifier.fillMaxSize().background(Ivory).padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("MEDCHCK", style = MaterialTheme.typography.titleMedium, color = ForestGreen, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onFinish, modifier = Modifier.heightIn(min = 48.dp)) { Text("Skip", color = TextSecondary) }
        }
        HorizontalPager(
            state = pager,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            pageSpacing = 12.dp
        ) { page ->
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 4.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Surface(
                    modifier = Modifier.size(96.dp),
                    shape = RoundedCornerShape(28.dp),
                    color = SageGreen
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(icons[page], contentDescription = null, tint = ForestGreen, modifier = Modifier.size(42.dp))
                    }
                }
                Spacer(Modifier.height(28.dp))
                Text("${page + 1} of 3", style = MaterialTheme.typography.labelLarge, color = TextTertiary)
                Spacer(Modifier.height(8.dp))
                Text(
                    titles[page],
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = ForestGreenDark
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    details[page],
                    color = TextSecondary,
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
                if (page == 1) {
                    Column(
                        Modifier.fillMaxWidth().padding(top = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("Composition", "Interactions", "Confidence and sources").forEach { label ->
                            Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                                Row(Modifier.padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.CheckCircleOutline, null, tint = ForestGreen, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(10.dp))
                                    Text(label, color = TextPrimary, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
            repeat(3) { page ->
                Box(
                    Modifier.size(if (pager.currentPage == page) 22.dp else 7.dp, 7.dp)
                        .background(if (pager.currentPage == page) ForestGreen else BorderGray, RoundedCornerShape(50))
                )
            }
        }
        Spacer(Modifier.height(18.dp))
        Button(
            onClick = { if (pager.currentPage == 2) onFinish() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } },
            modifier = Modifier.fillMaxWidth().height(52.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = ForestGreen)
        ) { Text(if (pager.currentPage == 2) "Get Started" else "Next") }
    }
}
