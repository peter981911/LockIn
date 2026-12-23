package com.lockin.app.ui

import android.Manifest
import android.app.AlarmManager
import android.app.DatePickerDialog
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.text.TextUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.lockin.app.alarms.CheckpointScheduler
import com.lockin.app.blocker.DistractionBlockerService
import com.lockin.app.data.TaskStore
import com.lockin.app.model.AppSettings
import com.lockin.app.model.TaskEngine
import com.lockin.app.model.TaskItem
import com.lockin.app.model.Zone
import com.lockin.app.widget.LockInWidgetProvider
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.util.Calendar

private enum class Tab(val label: String) {
    RADAR("Radar"), ALL("All"), FOCUS("Focus"), SETUP("Setup")
}

private data class TourStep(val tab: Tab, val title: String, val body: String)

private val TOUR_STEPS = listOf(
    TourStep(Tab.RADAR, "Welcome to LockIn", "One clean radar for pending tasks, early deadlines, and real YouTube Shorts / Reddit blocking."),
    TourStep(Tab.RADAR, "Live Pending Counts", "Danger = overdue, due ≤3d, early target reached, or untouched 3+ days. Tap any number to jump straight there."),
    TourStep(Tab.RADAR, "Distraction Gate", "Stays locked while Red tasks need work. Reddit and Shorts auto-redirect back here until you earn a break."),
    TourStep(Tab.RADAR, "3× Daily Reality Checks", "Check off 08:30, 14:00, and 21:00. Exact native alarms notify you even when LockIn is closed."),
    TourStep(Tab.ALL, "Every Task in One View", "Search or filter Pending, Danger, 4–7d, Later, and Done so nothing sneaks up near a deadline."),
    TourStep(Tab.FOCUS, "Focus Timer", "Pick a task and run 5m, 25m, or 50m. Logged minutes unlock your Gate once Red tasks reach 25m."),
    TourStep(Tab.SETUP, "Turn On Blocker & Alarms", "Enable Notifications, Accessibility Blocker, and Unrestricted Battery here. Sideloaded APKs need App Info → ⋮ → Allow restricted settings once.")
)

@Composable
fun LockInApp(
    store: TaskStore,
    blockedBanner: String?,
    onClearBlockedBanner: () -> Unit,
    onKeepScreenOn: (Boolean) -> Unit
) {
    val context = LocalContext.current
    var tab by remember { mutableStateOf(Tab.RADAR) }
    var tasks by remember { mutableStateOf(store.getAllTasks()) }
    var settings by remember { mutableStateOf(store.getSettings()) }
    var checkedSlots by remember { mutableStateOf(store.getCheckedSlotsToday()) }
    var focusedToday by remember { mutableIntStateOf(store.getFocusedMinutesToday()) }
    var gateUnlockUntil by remember { mutableLongStateOf(store.getGateUnlockUntilMs()) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    var filterKey by remember { mutableStateOf("pending") }
    var searchQuery by remember { mutableStateOf("") }

    var editingTask by remember { mutableStateOf<TaskItem?>(null) }
    var showTaskDialog by remember { mutableStateOf(false) }
    var deferTask by remember { mutableStateOf<TaskItem?>(null) }
    var showGateDialog by remember { mutableStateOf(false) }
    var tourStep by remember { mutableIntStateOf(if (store.isTourDone()) -1 else 0) }

    // Focus timer state
    var focusTaskId by remember { mutableStateOf<String?>(null) }
    var focusPresetMins by remember { mutableIntStateOf(25) }
    var focusRemainingSec by remember { mutableIntStateOf(25 * 60) }
    var focusRunning by remember { mutableStateOf(false) }
    var focusEndAtMs by remember { mutableLongStateOf(0L) }

    fun refresh() {
        tasks = store.getAllTasks()
        settings = store.getSettings()
        checkedSlots = store.getCheckedSlotsToday()
        focusedToday = store.getFocusedMinutesToday()
        gateUnlockUntil = store.getGateUnlockUntilMs()
        LockInWidgetProvider.updateAll(context)
    }

    LaunchedEffect(Unit) {
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(1000L)
        }
    }

    LaunchedEffect(focusRunning, focusEndAtMs) {
        onKeepScreenOn(focusRunning)
        if (!focusRunning) return@LaunchedEffect
        while (focusRunning) {
            val left = ((focusEndAtMs - System.currentTimeMillis()) / 1000L).toInt().coerceAtLeast(0)
            focusRemainingSec = left
            if (left <= 0) {
                focusRunning = false
                store.addMinutes(focusTaskId, focusPresetMins)
                refresh()
                focusRemainingSec = focusPresetMins * 60
                break
            }
            delay(500L)
        }
    }

    val pending = remember(tasks, settings.staleDays) {
        TaskEngine.sortedTasks(tasks.filter { !it.done }, settings.staleDays)
    }
    val done = remember(tasks) { tasks.filter { it.done } }
    val danger = remember(pending, settings.staleDays) {
        pending.filter { TaskEngine.classify(it, settings.staleDays).zone == Zone.DANGER }
    }
    val early = remember(pending, settings.staleDays) {
        pending.filter { TaskEngine.classify(it, settings.staleDays).zone == Zone.EARLY }
    }
    val later = remember(pending, settings.staleDays) {
        pending.filter { TaskEngine.classify(it, settings.staleDays).zone == Zone.LATER }
    }
    val overdueCount = remember(pending, settings.staleDays) {
        pending.count { TaskEngine.classify(it, settings.staleDays).isOverdue }
    }
    val staleCount = remember(pending, settings.staleDays) {
        pending.count { TaskEngine.classify(it, settings.staleDays).isStale }
    }
    val unclearedDanger = remember(danger, settings.minWorkPerRedTask) {
        danger.filter { TaskEngine.minutesLoggedToday(it) < settings.minWorkPerRedTask }
    }
    val breakRemainingMs = (gateUnlockUntil - nowMs).coerceAtLeast(0L)
    val gateLocked = breakRemainingMs == 0L && unclearedDanger.isNotEmpty()

    LaunchedEffect(pending) {
        if (focusTaskId == null || pending.none { it.id == focusTaskId }) {
            focusTaskId = pending.firstOrNull()?.id
        }
    }

    Scaffold(
        containerColor = LockColors.Bg,
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(LockColors.Bg)
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text("LockIn", fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, color = LockColors.Text)
                    Text(
                        if (gateLocked) "Gate locked · ${unclearedDanger.size} Red" else if (breakRemainingMs > 0) "Break open" else "All clear",
                        fontSize = 11.sp,
                        color = if (gateLocked) LockColors.Danger else LockColors.Green,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { tourStep = 0 },
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(LockColors.Surface2)
                    ) {
                        Icon(Icons.Default.Info, contentDescription = "Guided tour", tint = LockColors.TextSoft, modifier = Modifier.size(18.dp))
                    }
                    Button(
                        onClick = { editingTask = null; showTaskDialog = true },
                        shape = RoundedCornerShape(999.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = LockColors.Text, contentColor = LockColors.Bg),
                        modifier = Modifier.height(36.dp)
                    ) {
                        Text("+ New", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }
            }
        },
        floatingActionButton = {
            if (tab == Tab.RADAR || tab == Tab.ALL) {
                FloatingActionButton(
                    onClick = { editingTask = null; showTaskDialog = true },
                    containerColor = LockColors.Danger,
                    contentColor = Color.White,
                    shape = CircleShape
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Add task")
                }
            }
        },
        bottomBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(LockColors.Bg)
                    .border(BorderStroke(1.dp, LockColors.Border))
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                Tab.entries.forEach { t ->
                    val active = tab == t
                    val icon = when (t) {
                        Tab.RADAR -> Icons.Default.CheckCircle
                        Tab.ALL -> Icons.Default.List
                        Tab.FOCUS -> Icons.Default.PlayArrow
                        Tab.SETUP -> Icons.Default.Settings
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (active) LockColors.Surface else Color.Transparent)
                            .clickable { tab = t }
                            .padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(icon, contentDescription = t.label, tint = if (active) LockColors.Text else LockColors.Muted, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.height(2.dp))
                        Text(t.label, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = if (active) LockColors.Text else LockColors.Muted)
                    }
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (!blockedBanner.isNullOrBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(LockColors.DangerBg)
                        .border(1.dp, LockColors.Danger.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(blockedBanner, color = Color(0xFFFFA5A7), fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    IconButton(onClick = onClearBlockedBanner, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Dismiss", tint = LockColors.Danger, modifier = Modifier.size(16.dp))
                    }
                }
            }

            when (tab) {
                Tab.RADAR -> RadarView(
                    dangerCount = danger.size,
                    overdueCount = overdueCount,
                    staleCount = staleCount,
                    pendingCount = pending.size,
                    danger = danger,
                    early = early,
                    staleDays = settings.staleDays,
                    gateLocked = gateLocked,
                    unclearedCount = unclearedDanger.size,
                    breakRemainingMs = breakRemainingMs,
                    minWork = settings.minWorkPerRedTask,
                    earnedMinutes = settings.earnedBreakMinutes,
                    checkpoints = listOf(settings.checkpoint1, settings.checkpoint2, settings.checkpoint3),
                    checkedSlots = checkedSlots,
                    onJumpFilter = { key -> filterKey = key; tab = Tab.ALL },
                    onGateClick = {
                        if (gateLocked) showGateDialog = true
                        else {
                            store.setGateUnlock(settings.earnedBreakMinutes, "Red clear")
                            refresh()
                        }
                    },
                    onCheckSlot = { slot -> store.markSlotChecked(slot); refresh() },
                    onEdit = { editingTask = it; showTaskDialog = true },
                    onFocus = { task ->
                        focusTaskId = task.id
                        focusPresetMins = 25
                        focusRemainingSec = 25 * 60
                        focusEndAtMs = System.currentTimeMillis() + 25 * 60 * 1000L
                        focusRunning = true
                        tab = Tab.FOCUS
                    },
                    onPlus15 = { task -> store.addMinutes(task.id, 15); refresh() },
                    onDone = { task ->
                        store.upsertTask(task.copy(done = true, doneAt = System.currentTimeMillis(), lastTouchedAt = System.currentTimeMillis()))
                        refresh()
                    },
                    onDefer = { deferTask = it },
                    onAdd = { editingTask = null; showTaskDialog = true },
                    onTour = { tourStep = 0 }
                )

                Tab.ALL -> AllTasksView(
                    pending = pending,
                    danger = danger,
                    early = early,
                    later = later,
                    done = done,
                    filterKey = filterKey,
                    searchQuery = searchQuery,
                    staleDays = settings.staleDays,
                    onFilterChange = { filterKey = it },
                    onSearchChange = { searchQuery = it },
                    onEdit = { editingTask = it; showTaskDialog = true },
                    onFocus = { task ->
                        focusTaskId = task.id
                        focusPresetMins = 25
                        focusRemainingSec = 25 * 60
                        focusEndAtMs = System.currentTimeMillis() + 25 * 60 * 1000L
                        focusRunning = true
                        tab = Tab.FOCUS
                    },
                    onPlus15 = { task -> store.addMinutes(task.id, 15); refresh() },
                    onDone = { task ->
                        store.upsertTask(task.copy(done = !task.done, doneAt = if (!task.done) System.currentTimeMillis() else 0L, lastTouchedAt = System.currentTimeMillis()))
                        refresh()
                    },
                    onDefer = { deferTask = it }
                )

                Tab.FOCUS -> FocusView(
                    pending = pending,
                    selectedTaskId = focusTaskId,
                    presetMins = focusPresetMins,
                    remainingSec = focusRemainingSec,
                    running = focusRunning,
                    focusedToday = focusedToday,
                    onSelectTask = { focusTaskId = it },
                    onSelectPreset = { mins ->
                        focusRunning = false
                        focusPresetMins = mins
                        focusRemainingSec = mins * 60
                    },
                    onToggle = {
                        if (focusRunning) {
                            focusRemainingSec = ((focusEndAtMs - System.currentTimeMillis()) / 1000L).toInt().coerceAtLeast(0)
                            focusRunning = false
                        } else {
                            if (focusRemainingSec <= 0) focusRemainingSec = focusPresetMins * 60
                            focusEndAtMs = System.currentTimeMillis() + focusRemainingSec * 1000L
                            focusRunning = true
                        }
                    },
                    onLogNow = {
                        val elapsed = ((focusPresetMins * 60 - focusRemainingSec) / 60).coerceAtLeast(1)
                        focusRunning = false
                        store.addMinutes(focusTaskId, elapsed)
                        focusRemainingSec = focusPresetMins * 60
                        refresh()
                    },
                    onReset = {
                        focusRunning = false
                        focusRemainingSec = focusPresetMins * 60
                    }
                )

                Tab.SETUP -> SetupView(
                    settings = settings,
                    onSaveSettings = { updated ->
                        store.saveSettings(updated)
                        CheckpointScheduler.scheduleAll(context)
                        refresh()
                    },
                    onClearDone = { store.clearCompleted(); refresh() },
                    onStartTour = { tourStep = 0 }
                )
            }
        }
    }

    if (showTaskDialog) {
        TaskEditDialog(
            initial = editingTask,
            bufferPercent = settings.bufferPercent,
            onDismiss = { showTaskDialog = false },
            onSave = { title, deadline, nextAction, category ->
                val existing = editingTask
                if (existing == null) {
                    store.addTask(title, deadline, nextAction, category)
                } else {
                    store.upsertTask(
                        existing.copy(
                            title = title,
                            deadline = deadline,
                            internalDate = if (deadline.isNotBlank()) TaskEngine.computeInternalDate(deadline, settings.bufferPercent) else "",
                            nextAction = nextAction,
                            category = category,
                            lastTouchedAt = System.currentTimeMillis()
                        )
                    )
                }
                showTaskDialog = false
                refresh()
            },
            onDelete = { id ->
                store.deleteTask(id)
                showTaskDialog = false
                refresh()
            }
        )
    }

    deferTask?.let { task ->
        DeferDialog(
            task = task,
            onDismiss = { deferTask = null },
            onConfirm = { reason ->
                store.upsertTask(
                    task.copy(
                        deferCount = task.deferCount + 1,
                        lastDeferReason = reason,
                        lastTouchedAt = System.currentTimeMillis()
                    )
                )
                deferTask = null
                refresh()
            }
        )
    }

    if (showGateDialog) {
        GatePauseDialog(
            overdueCount = overdueCount,
            dangerCount = danger.size,
            pendingCount = pending.size,
            topTasks = unclearedDanger.take(3),
            earnedMinutes = settings.earnedBreakMinutes,
            onDismiss = { showGateDialog = false },
            onWork5m = {
                val first = unclearedDanger.firstOrNull() ?: pending.firstOrNull()
                focusTaskId = first?.id
                focusPresetMins = 5
                focusRemainingSec = 5 * 60
                focusEndAtMs = System.currentTimeMillis() + 5 * 60 * 1000L
                focusRunning = true
                showGateDialog = false
                tab = Tab.FOCUS
            },
            onOverride = { reason ->
                store.setGateUnlock(settings.earnedBreakMinutes, reason.ifBlank { "override" })
                showGateDialog = false
                refresh()
            }
        )
    }

    if (tourStep in TOUR_STEPS.indices) {
        val step = TOUR_STEPS[tourStep]
        LaunchedEffect(tourStep) { tab = step.tab }
        AlertDialog(
            onDismissRequest = { store.setTourDone(true); tourStep = -1; tab = Tab.RADAR },
            containerColor = LockColors.Surface2,
            title = {
                Column {
                    Text("${tourStep + 1} / ${TOUR_STEPS.size}", fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = LockColors.Amber, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { (tourStep + 1).toFloat() / TOUR_STEPS.size },
                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(999.dp)),
                        color = LockColors.Text,
                        trackColor = LockColors.Surface3
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(step.title, color = LockColors.Text, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
                }
            },
            text = { Text(step.body, color = LockColors.TextSoft, fontSize = 14.sp, lineHeight = 20.sp) },
            dismissButton = {
                Row {
                    TextButton(onClick = { store.setTourDone(true); tourStep = -1; tab = Tab.RADAR }) {
                        Text("Skip", color = LockColors.Muted)
                    }
                    if (tourStep > 0) {
                        TextButton(onClick = { tourStep -= 1 }) {
                            Text("Back", color = LockColors.TextSoft)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (tourStep >= TOUR_STEPS.lastIndex) {
                            store.setTourDone(true)
                            tourStep = -1
                            tab = Tab.RADAR
                        } else {
                            tourStep += 1
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = LockColors.Text, contentColor = LockColors.Bg),
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Text(if (tourStep >= TOUR_STEPS.lastIndex) "Done" else "Next", fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}

@Composable
private fun RadarView(
    dangerCount: Int,
    overdueCount: Int,
    staleCount: Int,
    pendingCount: Int,
    danger: List<TaskItem>,
    early: List<TaskItem>,
    staleDays: Int,
    gateLocked: Boolean,
    unclearedCount: Int,
    breakRemainingMs: Long,
    minWork: Int,
    earnedMinutes: Int,
    checkpoints: List<String>,
    checkedSlots: Set<String>,
    onJumpFilter: (String) -> Unit,
    onGateClick: () -> Unit,
    onCheckSlot: (String) -> Unit,
    onEdit: (TaskItem) -> Unit,
    onFocus: (TaskItem) -> Unit,
    onPlus15: (TaskItem) -> Unit,
    onDone: (TaskItem) -> Unit,
    onDefer: (TaskItem) -> Unit,
    onAdd: () -> Unit,
    onTour: () -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                StatPill("Danger", dangerCount, if (dangerCount > 0) LockColors.Danger else LockColors.Text, dangerCount > 0, Modifier.weight(1f)) { onJumpFilter("danger") }
                StatPill("Overdue", overdueCount, if (overdueCount > 0) LockColors.Danger else LockColors.Text, overdueCount > 0, Modifier.weight(1f)) { onJumpFilter("danger") }
                StatPill("Stale", staleCount, if (staleCount > 0) LockColors.Amber else LockColors.Text, staleCount > 0, Modifier.weight(1f)) { onJumpFilter("danger") }
                StatPill("Pending", pendingCount, LockColors.Text, false, Modifier.weight(1f)) { onJumpFilter("pending") }
            }
        }

        item {
            val gateColor = if (gateLocked) LockColors.Danger else LockColors.Green
            val gateBg = if (gateLocked) LockColors.DangerBg else LockColors.GreenBg
            val title = when {
                breakRemainingMs > 0 -> "Open · %02d:%02d".format((breakRemainingMs / 60000L), (breakRemainingMs % 60000L) / 1000L)
                gateLocked -> "Locked · $unclearedCount Red"
                else -> "Clear"
            }
            val sub = when {
                breakRemainingMs > 0 -> "Close Shorts / Reddit at 00:00"
                gateLocked -> "Log ${minWork}m per Red task"
                else -> "$pendingCount pending total"
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(gateBg)
                    .border(1.dp, gateColor.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(Modifier.weight(1f)) {
                    Text("YouTube / Shorts / Reddit", fontSize = 11.sp, color = LockColors.Muted, fontWeight = FontWeight.SemiBold)
                    Text(title, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = gateColor)
                    Text(sub, fontSize = 12.sp, color = LockColors.TextSoft)
                }
                OutlinedButton(
                    onClick = onGateClick,
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, gateColor.copy(alpha = 0.5f)),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Text(if (gateLocked) "Unlock?" else "${earnedMinutes}m", color = gateColor, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                checkpoints.forEach { slot ->
                    val checked = slot in checkedSlots
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (checked) LockColors.GreenBg else LockColors.Surface)
                            .border(1.dp, if (checked) LockColors.Green.copy(alpha = 0.45f) else LockColors.Border, RoundedCornerShape(999.dp))
                            .clickable { onCheckSlot(slot) }
                            .padding(vertical = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            if (checked) "✓ $slot" else slot,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (checked) LockColors.Green else LockColors.Muted
                        )
                    }
                }
            }
        }

        if (pendingCount == 0) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(LockColors.Surface)
                        .border(1.dp, LockColors.BorderStrong, RoundedCornerShape(18.dp))
                        .padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("Clear slate", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = LockColors.Text)
                    Spacer(Modifier.height(6.dp))
                    Text("Add pending tasks with real deadlines.", fontSize = 13.sp, color = LockColors.Muted)
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = onAdd, colors = ButtonDefaults.buttonColors(containerColor = LockColors.Text, contentColor = LockColors.Bg), shape = RoundedCornerShape(12.dp)) {
                            Text("+ Add Task", fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(onClick = onTour, shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, LockColors.BorderStrong)) {
                            Text("Tour", color = LockColors.TextSoft)
                        }
                    }
                }
            }
        } else {
            item {
                SectionHeader("Action Now", danger.size, LockColors.Danger)
            }
            if (danger.isEmpty()) {
                item { Text("All clear right now.", color = LockColors.Muted, fontSize = 13.sp) }
            } else {
                items(danger, key = { it.id }) { task ->
                    TaskCard(task, staleDays, onEdit, onFocus, onPlus15, onDone, onDefer)
                }
            }

            item {
                Spacer(Modifier.height(4.dp))
                SectionHeader("Upcoming 4–7d", early.size, LockColors.Amber)
            }
            if (early.isEmpty()) {
                item { Text("Nothing due soon.", color = LockColors.Muted, fontSize = 13.sp) }
            } else {
                items(early, key = { "early_${it.id}" }) { task ->
                    TaskCard(task, staleDays, onEdit, onFocus, onPlus15, onDone, onDefer)
                }
            }
        }
        item { Spacer(Modifier.height(68.dp)) }
    }
}

@Composable
private fun StatPill(label: String, value: Int, valueColor: Color, highlight: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val bg = if (highlight && valueColor == LockColors.Danger) LockColors.DangerBg else if (highlight) LockColors.AmberBg else LockColors.Surface
    val border = if (highlight) valueColor.copy(alpha = 0.45f) else LockColors.Border
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(value.toString(), fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 26.sp, color = valueColor)
        Text(label, fontSize = 11.sp, color = LockColors.Muted, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun SectionHeader(title: String, count: Int, tint: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = LockColors.Text)
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(tint.copy(alpha = 0.16f))
                .padding(horizontal = 8.dp, vertical = 2.dp)
        ) {
            Text(count.toString(), fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = tint)
        }
    }
}

@Composable
private fun TaskCard(
    task: TaskItem,
    staleDays: Int,
    onEdit: (TaskItem) -> Unit,
    onFocus: (TaskItem) -> Unit,
    onPlus15: (TaskItem) -> Unit,
    onDone: (TaskItem) -> Unit,
    onDefer: (TaskItem) -> Unit
) {
    val info = TaskEngine.classify(task, staleDays)
    val accent = when (info.zone) {
        Zone.DANGER -> LockColors.Danger
        Zone.EARLY -> LockColors.Amber
        Zone.LATER, Zone.DONE -> LockColors.Green
    }
    val chipText = when {
        task.done -> "DONE"
        info.realDays != null && info.realDays < 0 -> "OVERDUE ${-info.realDays}d"
        info.realDays == 0 -> "TODAY"
        info.realDays != null -> "${info.realDays}d"
        info.isStale -> "STALE ${info.untouchedDays}d"
        else -> "NO DATE"
    }
    val logged = TaskEngine.minutesLoggedToday(task)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(LockColors.Surface)
            .border(1.dp, LockColors.Border, RoundedCornerShape(18.dp))
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.width(3.dp).height(26.dp).clip(RoundedCornerShape(2.dp)).background(accent))
            Text(
                task.title,
                modifier = Modifier.weight(1f).clickable { onEdit(task) },
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (task.done) LockColors.Muted else LockColors.Text,
                textDecoration = if (task.done) TextDecoration.LineThrough else TextDecoration.None
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(accent.copy(alpha = 0.16f))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(chipText, fontFamily = FontFamily.Monospace, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = accent)
            }
        }

        val meta = buildList {
            add(task.category)
            if (!task.done && task.internalDate.isNotBlank() && task.internalDate != task.deadline) {
                add("Target ${TaskEngine.formatShort(task.internalDate)}")
            }
            if (task.deadline.isNotBlank()) add("Due ${TaskEngine.formatShort(task.deadline)}")
            if (logged > 0) add("${logged}m")
            if (task.deferCount > 0 && !task.done) add("×${task.deferCount}")
        }.joinToString(" · ")

        Spacer(Modifier.height(6.dp))
        Text(meta, fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = LockColors.Muted)

        if (!task.done && task.nextAction.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                task.nextAction,
                fontSize = 13.sp,
                color = LockColors.TextSoft,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(LockColors.Surface2)
                    .padding(horizontal = 10.dp, vertical = 7.dp)
            )
        }

        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
            if (task.done) {
                SmallChip("Reopen", LockColors.Surface2, LockColors.TextSoft) { onDone(task) }
                SmallChip("Edit", LockColors.Surface2, LockColors.TextSoft) { onEdit(task) }
            } else {
                SmallChip("Focus", LockColors.Text, LockColors.Bg) { onFocus(task) }
                SmallChip("+15m", LockColors.Surface2, LockColors.TextSoft) { onPlus15(task) }
                SmallChip("Done", LockColors.GreenBg, LockColors.Green) { onDone(task) }
                SmallChip("Defer", LockColors.Surface2, LockColors.Muted) { onDefer(task) }
            }
        }
    }
}

@Composable
private fun SmallChip(label: String, bg: Color, fg: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(bg)
            .border(1.dp, LockColors.Border, RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 7.dp)
    ) {
        Text(label, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = fg)
    }
}

@Composable
private fun AllTasksView(
    pending: List<TaskItem>,
    danger: List<TaskItem>,
    early: List<TaskItem>,
    later: List<TaskItem>,
    done: List<TaskItem>,
    filterKey: String,
    searchQuery: String,
    staleDays: Int,
    onFilterChange: (String) -> Unit,
    onSearchChange: (String) -> Unit,
    onEdit: (TaskItem) -> Unit,
    onFocus: (TaskItem) -> Unit,
    onPlus15: (TaskItem) -> Unit,
    onDone: (TaskItem) -> Unit,
    onDefer: (TaskItem) -> Unit
) {
    val base = when (filterKey) {
        "danger" -> danger
        "early" -> early
        "later" -> later
        "done" -> done
        else -> pending
    }
    val filtered = if (searchQuery.isBlank()) base else base.filter {
        it.title.contains(searchQuery, ignoreCase = true) ||
            it.nextAction.contains(searchQuery, ignoreCase = true) ||
            it.category.contains(searchQuery, ignoreCase = true)
    }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text("Search tasks…", color = LockColors.Muted) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            )
        }
        item {
            val chips = listOf("pending" to "Pending", "danger" to "Danger", "early" to "4–7d", "later" to "Later", "done" to "Done")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                chips.forEach { (key, label) ->
                    val active = key == filterKey
                    SmallChip(label, if (active) LockColors.Text else LockColors.Surface, if (active) LockColors.Bg else LockColors.Muted) {
                        onFilterChange(key)
                    }
                }
            }
        }
        item {
            Text(
                "${filtered.size} shown · ${pending.size} pending · ${done.size} done",
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
                color = LockColors.Muted
            )
        }
        items(filtered, key = { it.id }) { task ->
            TaskCard(task, staleDays, onEdit, onFocus, onPlus15, onDone, onDefer)
        }
        item { Spacer(Modifier.height(68.dp)) }
    }
}

@Composable
private fun FocusView(
    pending: List<TaskItem>,
    selectedTaskId: String?,
    presetMins: Int,
    remainingSec: Int,
    running: Boolean,
    focusedToday: Int,
    onSelectTask: (String) -> Unit,
    onSelectPreset: (Int) -> Unit,
    onToggle: () -> Unit,
    onLogNow: () -> Unit,
    onReset: () -> Unit
) {
    val active = pending.find { it.id == selectedTaskId } ?: pending.firstOrNull()
    val total = presetMins * 60f
    val progress = if (total > 0f) ((total - remainingSec) / total).coerceIn(0f, 1f) else 0f

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(LockColors.Surface)
                .border(1.dp, LockColors.Border, RoundedCornerShape(22.dp))
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (pending.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    pending.take(6).forEach { task ->
                        val sel = task.id == active?.id
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (sel) LockColors.Surface3 else LockColors.Surface2)
                                .border(1.dp, if (sel) LockColors.Text else LockColors.Border, RoundedCornerShape(999.dp))
                                .clickable { onSelectTask(task.id) }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            Text(task.title, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (sel) LockColors.Text else LockColors.Muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            } else {
                Text("No pending tasks", color = LockColors.Muted, fontSize = 13.sp)
            }

            if (active != null && active.nextAction.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(active.nextAction, color = LockColors.Amber, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }

            Spacer(Modifier.height(22.dp))
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(220.dp)) {
                Canvas(Modifier.fillMaxSize()) {
                    drawCircle(color = LockColors.Surface2, style = Stroke(width = 18f))
                    drawArc(
                        color = LockColors.Danger,
                        startAngle = -90f,
                        sweepAngle = 360f * (1f - progress),
                        useCenter = false,
                        style = Stroke(width = 18f, cap = StrokeCap.Round)
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        "%02d:%02d".format(remainingSec / 60, remainingSec % 60),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 46.sp,
                        fontWeight = FontWeight.Bold,
                        color = LockColors.Text
                    )
                    Text(if (running) "LOCKED IN" else "READY", fontSize = 11.sp, letterSpacing = 2.sp, color = LockColors.Muted, fontWeight = FontWeight.Bold)
                }
            }

            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                listOf(5, 25, 50).forEach { m ->
                    val sel = m == presetMins
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (sel) LockColors.Surface3 else LockColors.Surface2)
                            .border(1.dp, if (sel) LockColors.Text else LockColors.Border, RoundedCornerShape(999.dp))
                            .clickable { onSelectPreset(m) }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("${m}m", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = if (sel) LockColors.Text else LockColors.Muted)
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = onToggle,
                    modifier = Modifier.weight(1f).height(50.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = LockColors.Text, contentColor = LockColors.Bg)
                ) {
                    Text(if (running) "Pause" else "Start", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }
                OutlinedButton(onClick = onLogNow, modifier = Modifier.height(50.dp), shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, LockColors.BorderStrong)) {
                    Text("Log", color = LockColors.Text)
                }
                OutlinedButton(onClick = onReset, modifier = Modifier.height(50.dp), shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, LockColors.Border)) {
                    Text("Reset", color = LockColors.Muted)
                }
            }

            Spacer(Modifier.height(18.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(LockColors.Surface2)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Focused today", color = LockColors.Muted, fontSize = 14.sp)
                Text("${focusedToday}m", color = LockColors.Green, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            }
        }
    }
}

@Composable
private fun SetupView(
    settings: AppSettings,
    onSaveSettings: (AppSettings) -> Unit,
    onClearDone: () -> Unit,
    onStartTour: () -> Unit
) {
    val context = LocalContext.current
    var notifGranted by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        )
    }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        notifGranted = it
    }
    var permTick by remember { mutableIntStateOf(0) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) permTick += 1
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val accessibilityEnabled = remember(permTick) { isAccessibilityEnabled(context) }
    val batteryUnrestricted = remember(permTick) {
        (context.getSystemService(Context.POWER_SERVICE) as PowerManager)
            .isIgnoringBatteryOptimizations(context.packageName)
    }
    val exactAlarmAllowed = remember(permTick) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).canScheduleExactAlarms()
        } else true
    }

    var cp1 by remember(settings.checkpoint1) { mutableStateOf(settings.checkpoint1) }
    var cp2 by remember(settings.checkpoint2) { mutableStateOf(settings.checkpoint2) }
    var cp3 by remember(settings.checkpoint3) { mutableStateOf(settings.checkpoint3) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(color = LockColors.Surface, shape = RoundedCornerShape(18.dp), border = BorderStroke(1.dp, LockColors.BorderStrong)) {
            Row(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f)) {
                    Text("Guided Tour", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = LockColors.Text)
                    Text("Walk through every feature.", fontSize = 13.sp, color = LockColors.Muted)
                }
                Button(onClick = onStartTour, shape = RoundedCornerShape(999.dp), colors = ButtonDefaults.buttonColors(containerColor = LockColors.Text, contentColor = LockColors.Bg)) {
                    Text("Start", fontWeight = FontWeight.Bold)
                }
            }
        }

        Surface(color = LockColors.Surface, shape = RoundedCornerShape(18.dp), border = BorderStroke(1.dp, LockColors.Border)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Android Protection", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = LockColors.Text)
                PermRow("Notifications", notifGranted) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
                PermRow("Shorts & Reddit Blocker", accessibilityEnabled) {
                    context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                }
                PermRow("Exact Daily Alarms", exactAlarmAllowed) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        context.startActivity(
                            Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                                data = Uri.parse("package:${context.packageName}")
                            }
                        )
                    }
                }
                PermRow("Unrestricted Battery", batteryUnrestricted) {
                    context.startActivity(
                        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                            data = Uri.parse("package:${context.packageName}")
                        }
                    )
                }
                Text(
                    "Sideload tip: if Accessibility is grayed out, open App Info → ⋮ → Allow restricted settings.",
                    fontSize = 12.sp,
                    color = LockColors.Muted
                )
            }
        }

        Surface(color = LockColors.Surface, shape = RoundedCornerShape(18.dp), border = BorderStroke(1.dp, LockColors.Border)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Blocker Rules", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = LockColors.Text)
                ToggleRow("Block YouTube Shorts", settings.blockShorts) { onSaveSettings(settings.copy(blockShorts = it)) }
                ToggleRow("Block Reddit app", settings.blockReddit) { onSaveSettings(settings.copy(blockReddit = it)) }
                ToggleRow("Block ALL YouTube when locked", settings.blockAllYouTubeWhenLocked) { onSaveSettings(settings.copy(blockAllYouTubeWhenLocked = it)) }
            }
        }

        Surface(color = LockColors.Surface, shape = RoundedCornerShape(18.dp), border = BorderStroke(1.dp, LockColors.Border)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Daily Checkpoints", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = LockColors.Text)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(cp1, { cp1 = it }, label = { Text("AM") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(cp2, { cp2 = it }, label = { Text("Noon") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(cp3, { cp3 = it }, label = { Text("PM") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Button(
                    onClick = { onSaveSettings(settings.copy(checkpoint1 = cp1.trim(), checkpoint2 = cp2.trim(), checkpoint3 = cp3.trim())) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = LockColors.Surface3, contentColor = LockColors.Text)
                ) {
                    Text("Save Alarms", fontWeight = FontWeight.Bold)
                }
                TextButton(onClick = onClearDone, modifier = Modifier.align(Alignment.End)) {
                    Text("Clear Completed Tasks", color = LockColors.Danger)
                }
            }
        }
    }
}

@Composable
private fun PermRow(label: String, enabled: Boolean, onTap: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(LockColors.Surface2)
            .clickable(onClick = onTap)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = LockColors.TextSoft, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        Text(
            if (enabled) "ON" else "ENABLE",
            color = if (enabled) LockColors.Green else LockColors.Danger,
            fontFamily = FontFamily.Monospace,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = LockColors.TextSoft, fontSize = 14.sp)
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedTrackColor = LockColors.Danger, checkedThumbColor = Color.White)
        )
    }
}

@Composable
private fun TaskEditDialog(
    initial: TaskItem?,
    bufferPercent: Int,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String) -> Unit,
    onDelete: (String) -> Unit
) {
    val context = LocalContext.current
    var title by remember { mutableStateOf(initial?.title ?: "") }
    var deadline by remember { mutableStateOf(initial?.deadline ?: "") }
    var nextAction by remember { mutableStateOf(initial?.nextAction ?: "") }
    var category by remember { mutableStateOf(initial?.category ?: "Work") }

    val early = if (deadline.isNotBlank()) TaskEngine.computeInternalDate(deadline, bufferPercent) else ""

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LockColors.Surface,
        title = { Text(if (initial == null) "New Task" else "Edit Task", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(title, { title = it }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(
                        onClick = {
                            val base = TaskEngine.parseDate(deadline) ?: LocalDate.now().plusDays(3)
                            DatePickerDialog(
                                context,
                                { _, y, m, d -> deadline = "%04d-%02d-%02d".format(y, m + 1, d) },
                                base.year,
                                base.monthValue - 1,
                                base.dayOfMonth
                            ).show()
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(if (deadline.isBlank()) "Pick Deadline" else "Due $deadline", color = LockColors.Text, fontSize = 13.sp)
                    }
                    if (deadline.isNotBlank()) {
                        IconButton(onClick = { deadline = "" }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear date", tint = LockColors.Muted)
                        }
                    }
                }
                if (early.isNotBlank()) {
                    Text("Early target: ${TaskEngine.formatShort(early)}", color = LockColors.Amber, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                }
                OutlinedTextField(nextAction, { nextAction = it }, label = { Text("First 5-min step") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    listOf("Work", "Study", "Personal", "Errand").forEach { tag ->
                        val active = category == tag
                        SmallChip(tag, if (active) LockColors.Text else LockColors.Surface2, if (active) LockColors.Bg else LockColors.Muted) {
                            category = tag
                        }
                    }
                }
            }
        },
        dismissButton = {
            Row {
                if (initial != null) {
                    IconButton(onClick = { onDelete(initial.id) }) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete", tint = LockColors.Danger)
                    }
                }
                TextButton(onClick = onDismiss) { Text("Cancel", color = LockColors.Muted) }
            }
        },
        confirmButton = {
            Button(
                onClick = { if (title.isNotBlank()) onSave(title, deadline, nextAction, category) },
                colors = ButtonDefaults.buttonColors(containerColor = LockColors.Text, contentColor = LockColors.Bg),
                shape = RoundedCornerShape(999.dp)
            ) {
                Text("Save", fontWeight = FontWeight.Bold)
            }
        }
    )
}

@Composable
private fun DeferDialog(task: TaskItem, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var reason by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LockColors.Surface,
        title = { Text("Postpone Task", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(task.title, color = LockColors.Muted, fontSize = 13.sp)
                OutlinedTextField(reason, { reason = it }, label = { Text("Honest reason") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = LockColors.Muted) } },
        confirmButton = {
            Button(
                onClick = { if (reason.isNotBlank()) onConfirm(reason) },
                colors = ButtonDefaults.buttonColors(containerColor = LockColors.Danger, contentColor = Color.White),
                shape = RoundedCornerShape(999.dp)
            ) { Text("Defer", fontWeight = FontWeight.Bold) }
        }
    )
}

@Composable
private fun GatePauseDialog(
    overdueCount: Int,
    dangerCount: Int,
    pendingCount: Int,
    topTasks: List<TaskItem>,
    earnedMinutes: Int,
    onDismiss: () -> Unit,
    onWork5m: () -> Unit,
    onOverride: (String) -> Unit
) {
    var secondsLeft by remember { mutableIntStateOf(15) }
    var reason by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        while (secondsLeft > 0) {
            delay(1000L)
            secondsLeft -= 1
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LockColors.Surface,
        title = { Text("Pause First", fontWeight = FontWeight.ExtraBold, color = LockColors.Text) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "$overdueCount overdue · $dangerCount danger · $pendingCount pending",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    color = LockColors.Danger,
                    fontWeight = FontWeight.Bold
                )
                topTasks.forEach { t ->
                    Text("• ${t.title}", fontSize = 13.sp, color = LockColors.TextSoft)
                }
                Text(secondsLeft.toString(), fontFamily = FontFamily.Monospace, fontSize = 40.sp, fontWeight = FontWeight.Bold, color = LockColors.Danger, modifier = Modifier.align(Alignment.CenterHorizontally))
                LinearProgressIndicator(
                    progress = { (15 - secondsLeft) / 15f },
                    modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(999.dp)),
                    color = LockColors.Danger,
                    trackColor = LockColors.Surface3
                )
                if (secondsLeft == 0) {
                    OutlinedTextField(reason, { reason = it }, label = { Text("Reason to unlock") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            }
        },
        dismissButton = {
            TextButton(onClick = { onOverride(reason) }, enabled = secondsLeft == 0) {
                Text(if (secondsLeft > 0) "Wait ${secondsLeft}s" else "Unlock ${earnedMinutes}m", color = if (secondsLeft == 0) LockColors.Danger else LockColors.Muted)
            }
        },
        confirmButton = {
            Button(onClick = onWork5m, colors = ButtonDefaults.buttonColors(containerColor = LockColors.Text, contentColor = LockColors.Bg), shape = RoundedCornerShape(999.dp)) {
                Text("Work 5m", fontWeight = FontWeight.Bold)
            }
        }
    )
}

private fun isAccessibilityEnabled(context: Context): Boolean {
    val enabled = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
    val expected = ComponentName(context, DistractionBlockerService::class.java).flattenToString()
    return TextUtils.SimpleStringSplitter(':').apply { setString(enabled) }.any { it.equals(expected, ignoreCase = true) }
}
