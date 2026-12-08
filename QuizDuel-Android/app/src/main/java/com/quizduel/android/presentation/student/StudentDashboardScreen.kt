package com.quizduel.android.presentation.student

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.quizduel.android.core.theme.*
import com.quizduel.android.data.model.BattleRow
import com.quizduel.android.data.model.BattleSeries
import com.quizduel.android.data.model.SectionDto
import com.quizduel.android.presentation.common.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudentDashboardScreen(
    viewModel: StudentViewModel,
    onNavigateToBattles: () -> Unit,
    onNavigateToPlayBattle: (battleId: Long) -> Unit,
    onNavigateToLeaderboard: () -> Unit,
    onNavigateToSettings: () -> Unit
) {
    val state by viewModel.uiState.collectAsState()
    var showJoinDialog by remember { mutableStateOf(false) }
    var joinCodeInput by remember { mutableStateOf("") }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.loadData()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            shape = CircleShape,
                            color = PrimaryBlue,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = (state.user?.name?.firstOrNull() ?: 'S').toString().uppercase(),
                                    fontWeight = FontWeight.Bold,
                                    color = PureWhite
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = state.user?.name ?: "Student",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = state.user?.school?.takeIf { it.isNotBlank() } ?: "Student",
                                style = MaterialTheme.typography.labelSmall,
                                color = Slate500
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.loadData() }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = Slate700)
                    }
                    IconButton(onClick = onNavigateToLeaderboard) {
                        Icon(Icons.Default.Leaderboard, contentDescription = "Leaderboard", tint = Slate700)
                    }
                    IconButton(onClick = onNavigateToSettings) {
                        Icon(Icons.Default.AccountCircle, contentDescription = "Settings", tint = Slate700)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Slate50)
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    joinCodeInput = ""
                    showJoinDialog = true
                },
                containerColor = Slate900,
                contentColor = PureWhite,
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text("Join Class", fontWeight = FontWeight.SemiBold) }
            )
        },
        containerColor = Slate50
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                if (state.isLoading) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                Spacer(modifier = Modifier.height(4.dp))
                if (state.errorMessage != null) {
                    NoticeBanner(
                        text = state.errorMessage,
                        type = NoticeType.ERROR,
                        onDismiss = { viewModel.clearMessages() }
                    )
                }
                if (state.successMessage != null) {
                    NoticeBanner(
                        text = state.successMessage,
                        type = NoticeType.SUCCESS,
                        onDismiss = { viewModel.clearMessages() }
                    )
                }
            }

            // Stats Row
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    StatCard(
                        title = "Points",
                        value = "${state.totalPoints}",
                        icon = Icons.Default.EmojiEvents,
                        modifier = Modifier.weight(1f)
                    )
                    StatCard(
                        title = "Streak",
                        value = "${state.user?.streak ?: 0}d",
                        icon = Icons.Default.LocalFireDepartment,
                        modifier = Modifier.weight(1f)
                    )
                    StatCard(
                        title = "Classes",
                        value = "${state.sections.size}",
                        icon = Icons.Default.Class,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Today's Battle Banner / Highlight
            item {
                val pendingBattle = state.todaysBattles.firstOrNull { (it.isPending || it.isInProgress) && !it.isPaused }
                if (pendingBattle != null) {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onNavigateToPlayBattle(pendingBattle.id) },
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = Slate900),
                        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                    ) {
                        Column(modifier = Modifier.padding(18.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = PrimaryBlue,
                                    modifier = Modifier.padding(bottom = 6.dp)
                                ) {
                                    Text(
                                        text = "TODAY'S BATTLE",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = PureWhite,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                                Text(
                                    text = pendingBattle.battleTime ?: "Daily",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Slate300
                                )
                            }
                            pendingBattle.setName?.takeIf { it.isNotBlank() }?.let {
                                Text(
                                    text = it,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Slate300
                                )
                            }
                            Text(
                                text = pendingBattle.topic ?: "Daily Quiz Battle",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = PureWhite
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "vs ${pendingBattle.opponentName(state.user?.name)}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Slate300
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                            Button(
                                onClick = { onNavigateToPlayBattle(pendingBattle.id) },
                                colors = ButtonDefaults.buttonColors(containerColor = PureWhite, contentColor = Slate900),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Play Battle Now", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            // Today's Battles Section
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Today's Battles",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Slate900
                    )
                    TextButton(onClick = onNavigateToBattles) {
                        Text("View All", color = PrimaryBlue, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            if (state.todaysBattles.isEmpty()) {
                item {
                    EmptyStateView(
                        title = "No Battles Today Yet",
                        subtitle = "Your teacher will generate today's match. Check back soon!",
                        icon = Icons.Default.SportsEsports
                    )
                }
            } else {
                items(state.todaysBattles.take(3)) { battle ->
                    StudentBattleCard(
                        battle = battle,
                        onPlayClick = { onNavigateToPlayBattle(battle.id) }
                    )
                }
            }

            // Repeating battles: upcoming / paused / finalized
            if (state.upcoming.isNotEmpty()) {
                item {
                    Text(
                        text = "Battle Schedule",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Slate900,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
                items(state.upcoming) { series ->
                    UpcomingSeriesCard(series = series)
                }
            }

            // Joined Sections Section
            item {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "My Enrolled Classes",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Slate900
                    )
                }
            }

            if (state.sections.isEmpty()) {
                item {
                    EmptyStateView(
                        title = "Not in any classes yet",
                        subtitle = "Tap 'Join Class' below and enter the join code provided by your teacher.",
                        icon = Icons.Default.School
                    )
                }
            } else {
                items(state.sections) { section ->
                    StudentSectionCard(section = section)
                }
            }

            item {
                Spacer(modifier = Modifier.height(84.dp))
            }
        }
    }

    // Join Section Dialog
    if (showJoinDialog) {
        AlertDialog(
            onDismissRequest = { showJoinDialog = false },
            title = { Text("Join a Class", fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text(
                        "Enter the 6-character class code given by your teacher (e.g. MABINI):",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Slate600
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    OutlinedTextField(
                        value = joinCodeInput,
                        onValueChange = { joinCodeInput = it.uppercase() },
                        label = { Text("Class Join Code") },
                        placeholder = { Text("MABINI") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.joinSection(joinCodeInput)
                        showJoinDialog = false
                    },
                    enabled = joinCodeInput.isNotBlank() && !state.isJoiningSection,
                    colors = ButtonDefaults.buttonColors(containerColor = Slate900)
                ) {
                    Text("Join")
                }
            },
            dismissButton = {
                TextButton(onClick = { showJoinDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
fun StudentBattleCard(
    battle: BattleRow,
    onPlayClick: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = PureWhite),
        border = CardDefaults.outlinedCardBorder()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                battle.setName?.takeIf { it.isNotBlank() }?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = PrimaryBlue,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = battle.topic ?: "Daily Match",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = battle.matchupLabel(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Slate600
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = when {
                            battle.isCompleted -> SuccessGreenLight
                            battle.isInProgress -> WarningAmberLight
                            else -> Slate100
                        }
                    ) {
                        Text(
                            text = battle.statusLabel ?: battle.status.uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = when {
                                battle.isCompleted -> SuccessGreen
                                battle.isInProgress -> WarningAmber
                                else -> Slate700
                            },
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    if (battle.isPaused) {
                        Spacer(modifier = Modifier.width(6.dp))
                        SeriesStatusBadge(status = "paused")
                    } else if (battle.isFinalized) {
                        Spacer(modifier = Modifier.width(6.dp))
                        SeriesStatusBadge(status = "finalized")
                    }
                    if (battle.isCompleted && battle.winner != null) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Winner: ${battle.winner}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = Slate700
                        )
                    }
                }
            }

            if (battle.isCompleted) {
                OutlinedButton(
                    onClick = onPlayClick,
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text("Score: ${battle.player1Score}–${battle.player2Score}", fontSize = 12.sp)
                }
            } else if (battle.isPaused) {
                Button(
                    onClick = {},
                    enabled = false,
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Default.Pause, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Paused", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            } else {
                Button(
                    onClick = onPlayClick,
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Slate900),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Text("Play", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            }
        }
    }
}

/** Small pill for a repeating battle's state: Upcoming, Paused or Finalized. */
@Composable
fun SeriesStatusBadge(status: String) {
    val (label, bg, fg) = when (status.lowercase()) {
        "paused" -> Triple("PAUSED", WarningAmberLight, WarningAmber)
        "finalized" -> Triple("FINALIZED", Slate200, Slate700)
        else -> Triple("UPCOMING", PrimaryBlueLight, PrimaryBlue)
    }
    Surface(shape = RoundedCornerShape(4.dp), color = bg) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = fg,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

private val DAY_LABELS = mapOf(
    "MON" to "Mon", "TUE" to "Tue", "WED" to "Wed", "THU" to "Thu",
    "FRI" to "Fri", "SAT" to "Sat", "SUN" to "Sun"
)

private fun describeDays(days: List<String>): String {
    val set = days.map { it.uppercase() }.toSet()
    return when {
        set.isEmpty() -> "One time"
        set.size == 7 -> "Every day"
        set == setOf("MON", "TUE", "WED", "THU", "FRI") -> "Weekdays"
        set == setOf("SAT", "SUN") -> "Weekends"
        else -> DAY_LABELS.keys.filter { it in set }.joinToString(", ") { DAY_LABELS.getValue(it) }
    }
}

private fun prettyDate(iso: String?): String? {
    if (iso.isNullOrBlank()) return null
    return try {
        val d = java.time.LocalDate.parse(iso)
        val today = java.time.LocalDate.now()
        when (d) {
            today -> "Today"
            today.plusDays(1) -> "Tomorrow"
            else -> d.format(java.time.format.DateTimeFormatter.ofPattern("EEE, MMM d"))
        }
    } catch (e: Exception) {
        iso
    }
}

@Composable
fun UpcomingSeriesCard(series: BattleSeries) {
    val accent = when {
        series.isPaused -> WarningAmber
        series.isFinalized -> Slate400
        else -> PrimaryBlue
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = PureWhite),
        border = CardDefaults.outlinedCardBorder()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(shape = CircleShape, color = accent.copy(alpha = 0.12f), modifier = Modifier.size(40.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = when {
                            series.isPaused -> Icons.Default.Pause
                            series.isFinalized -> Icons.Default.Flag
                            else -> Icons.Default.Event
                        },
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = series.name?.takeIf { it.isNotBlank() } ?: "Battle",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    SeriesStatusBadge(status = series.status)
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = listOfNotNull(
                        series.sectionName,
                        series.topic?.takeIf { it.isNotBlank() } ?: "Random topic"
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = Slate600,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val detail = when {
                    series.isPaused -> "Paused by your teacher · ${describeDays(series.repeatDays)}"
                    series.isFinalized -> "Finalized · no new battles" +
                        (prettyDate(series.lastRunDate)?.let { " (last: $it)" } ?: "")
                    else -> listOfNotNull(
                        prettyDate(series.nextDate)?.let { "Next: $it" },
                        series.battleTime,
                        describeDays(series.repeatDays)
                    ).joinToString(" · ")
                }
                Text(
                    text = detail,
                    style = MaterialTheme.typography.labelSmall,
                    color = accent,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
fun StudentSectionCard(section: SectionDto) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = PureWhite),
        border = CardDefaults.outlinedCardBorder()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = section.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = Slate900,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                )
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = Slate100
                ) {
                    Text(
                        text = "CODE: ${section.joinCode}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = Slate700,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "${section.gradeLevel} • ${section.subject}",
                style = MaterialTheme.typography.bodyMedium,
                color = Slate500
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Battle Time: ${section.battleTime} ${if (section.weekendBattles) "(Weekend Active)" else ""}",
                style = MaterialTheme.typography.labelSmall,
                color = Slate600
            )
        }
    }
}
