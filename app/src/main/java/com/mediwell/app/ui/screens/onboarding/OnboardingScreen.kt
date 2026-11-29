package com.mediwell.app.ui.screens.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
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
import com.mediwell.app.ui.theme.*
import kotlinx.coroutines.launch

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun OnboardingScreen(onFinish: () -> Unit) {
    val pager = rememberPagerState(pageCount = { 3 })
    val scope = rememberCoroutineScope()
    val icons = listOf(Icons.Default.Medication, Icons.Default.VerifiedUser, Icons.Default.Assessment)
    val titles = listOf("Add your medicines", "Understand your safety report", "Keep your health details together")
    val details = listOf("Search the medicine catalogue or enter a medicine manually, including its composition.", "Review medicine composition, interactions and confidence tags in one clear report.", "Save allergies in your profile, revisit reports and compare available medicine options.")
    Column(Modifier.fillMaxSize().background(Ivory).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        TextButton(onClick = onFinish, modifier = Modifier.align(Alignment.End)) { Text("Skip") }
        HorizontalPager(state = pager, modifier = Modifier.weight(1f)) { page ->
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Surface(Modifier.size(112.dp), shape = RoundedCornerShape(36.dp), color = SageGreen) { Box(contentAlignment = Alignment.Center) { Icon(icons[page], null, tint = ForestGreen, modifier = Modifier.size(56.dp)) } }
                Spacer(Modifier.height(28.dp))
                Text(titles[page], fontSize = 25.sp, fontWeight = FontWeight.Bold, color = ForestGreen)
                Spacer(Modifier.height(12.dp))
                Text(details[page], color = TextSecondary, style = MaterialTheme.typography.bodyLarge)
                if (page == 1) Row(Modifier.padding(top = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Composition", "Interactions", "Verified").forEach { label -> Surface(color = White, shape = RoundedCornerShape(12.dp)) { Text(label, modifier = Modifier.padding(10.dp), color = ForestGreen) } }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { repeat(3) { page -> Box(Modifier.size(if (pager.currentPage == page) 20.dp else 7.dp, 7.dp).background(if (pager.currentPage == page) ForestGreen else BorderGray, RoundedCornerShape(50))) } }
        Spacer(Modifier.height(18.dp))
        Button(onClick = { if (pager.currentPage == 2) onFinish() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } }, modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(18.dp), colors = ButtonDefaults.buttonColors(containerColor = ForestGreen)) { Text(if (pager.currentPage == 2) "Get Started" else "Next") }
    }
}
