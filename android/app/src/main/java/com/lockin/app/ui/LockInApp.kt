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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.lockin.app.BuildConfig
import com.lockin.app.alarms.CheckpointScheduler
import com.lockin.app.alarms.FocusAlarmScheduler
import com.lockin.app.blocker.DistractionBlockerService
import com.lockin.app.data.TaskStore
import com.lockin.app.model.AppSettings
import com.lockin.app.model.DayStat
import com.lockin.app.model.FocusLogEntry
import com.lockin.app.model.TaskEngine
import com.lockin.app.model.TaskItem
import com.lockin.app.model.Zone
import com.lockin.app.update.AppUpdater
import com.lockin.app.update.UpdateInfo
import com.lockin.app.widget.LockInWidgetProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

private enum class Tab(val label: String) {
    RADAR("Today"), ALL("Tasks"), FOCUS("Focus"), SETUP("Settings")
}

private data class TourStep(val tab: Tab, val title: String, val body: String)

private data class InstalledAppItem(val packageName: String, val label: String)

private val TOUR_STEPS = listOf(
    TourStep(Tab.RADAR, "Welcome to LockIn", "Keep pending tasks visible, finish before deadlines, and stay off distractions."),
    TourStep(Tab.RADAR, "Pin One First Task", "Tap ••• → Pin on any task to lock it at the top as your #1 focus."),
    TourStep(Tab.RADAR, "Focus Gate", "Your daily break budget for Shorts, Reddit, and blocked apps. Once used up, it locks until tomorrow."),
    TourStep(Tab.ALL, "Smart Capture", "Share text from any app straight to LockIn, use the Quick Settings tile, or type \"Lab report fri\"."),
    TourStep(Tab.FOCUS, "Timer & Journal", "Alarms ring even with your screen off. Log one line on what you finished or learned."),
    TourStep(Tab.SETUP, "Protection & Backup", "Pick custom apps to block, enable optional Strict Mode, export JSON backups, and update in-app.")
)

@Composable
fun LockInApp(
    store: TaskStore,
    blockedBanner: String?,
    openAddTrigger: Int,
    sharedText: String,
    onConsumeSharedText: () -> Unit,
    onClearBlockedBanner: () -> Unit,
    onKeepScreenOn: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf(Tab.RADAR) }
    var tasks by remember { mutableStateOf(store.getAllTasks()) }
    var settings by remember { mutableStateOf(store.getSettings()) }
    var checkedSlots by remember { mutableStateOf(store.getCheckedSlotsToday()) }
    var focusedToday by remember { mutableIntStateOf(store.getFocusedMinutesToday()) }
    var overridesToday by remember { mutableIntStateOf(store.getOverridesToday()) }
    var weekStats by remember { mutableStateOf(store.getWeekStats()) }
    var recentLogs by remember { mutableStateOf(store.getRecentFocusLogs(12)) }
    var streak by remember { mutableIntStateOf(store.getStreak()) }
    var gateUnlockUntil by remember { mutableLongStateOf(store.getGateUnlockUntilMs()) }
    var remainingDailyBreak by remember { mutableIntStateOf(store.getRemainingDailyBreakMinutes()) }
    var strictUnlockAt by remember { mutableLongStateOf(store.getStrictUnlockAtMs()) }

    var availableUpdate by remember { mutableStateOf<UpdateInfo?>(null) }
    var updateStatus by remember { mutableStateOf("v${BuildConfig.VERSION_NAME}") }
    var updateBusy by remember { mutableStateOf(false) }
    var updateProgress by remember { mutableIntStateOf(0) }
    var backupNote by remember { mutableStateOf("") }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    var filterKey by remember { mutableStateOf("open") }
    var searchQuery by remember { mutableStateOf("") }

    var editingTask by remember { mutableStateOf<TaskItem?>(null) }
    var prefillTitle by remember { mutableStateOf("") }
    var showTaskDialog by remember { mutableStateOf(false) }
    var deferTask by remember { mutableStateOf<TaskItem?>(null) }
    var showGateDialog by remember { mutableStateOf(false) }
    var showNightReset by remember { mutableStateOf(false) }
    var pendingLogEntry by remember { mutableStateOf<FocusLogEntry?>(null) }
    var showAppPicker by remember { mutableStateOf(false) }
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
        overridesToday = store.getOverridesToday()
        weekStats = store.getWeekStats()
        recentLogs = store.getRecentFocusLogs(12)
        streak = store.getStreak()
        gateUnlockUntil = store.getGateUnlockUntilMs()
        remainingDailyBreak = store.getRemainingDailyBreakMinutes()
        strictUnlockAt = store.getStrictUnlockAtMs()
        LockInWidgetProvider.updateAll(context)
    }

    fun restoreFocusState() {
        val active = store.getActiveFocus()
        if (active == null) {
            if (focusRunning) {
                focusRunning = false
                focusRemainingSec = focusPresetMins * 60
                refresh()
            }
            return
        }
        val left = ((active.endAtMs - System.currentTimeMillis()) / 1000L).toInt()
        if (left > 0) {
            focusTaskId = active.taskId
            focusPresetMins = active.presetMins
            focusEndAtMs = active.endAtMs
            focusRemainingSec = left
            focusRunning = true
        } else {
            val entry = store.addMinutes(active.taskId, active.presetMins)
            store.clearActiveFocus()
            FocusAlarmScheduler.cancel(context)
            focusRunning = false
            focusRemainingSec = focusPresetMins * 60
            pendingLogEntry = entry
            refresh()
        }
    }

    fun startFocus(task: TaskItem?, mins: Int) {
        val endAt = System.currentTimeMillis() + mins * 60_000L
        focusTaskId = task?.id
        focusPresetMins = mins
        focusRemainingSec = mins * 60
        focusEndAtMs = endAt
        focusRunning = true
        store.saveActiveFocus(task?.id, task?.title ?: "Focus", mins, endAt)
        FocusAlarmScheduler.schedule(context, endAt, task?.title ?: "Focus", mins)
        tab = Tab.FOCUS
    }

    fun pauseFocus() {
        focusRemainingSec = ((focusEndAtMs - System.currentTimeMillis()) / 1000L).toInt().coerceAtLeast(0)
        focusRunning = false
        store.clearActiveFocus()
        FocusAlarmScheduler.cancel(context)
    }

    fun resetFocus() {
        focusRunning = false
        focusRemainingSec = focusPresetMins * 60
        store.clearActiveFocus()
        FocusAlarmScheduler.cancel(context)
    }

    fun checkUpdates(silent: Boolean = false) {
        if (updateBusy) return
        updateBusy = true
        if (!silent) updateStatus = "Checking…"
        scope.launch {
            val token = store.getSettings().updateToken
            val result = withContext(Dispatchers.IO) { AppUpdater.checkForUpdate(token) }
            updateBusy = false
            if (result.ok) {
                availableUpdate = result.update
                if (!silent || result.update != null) updateStatus = result.message
            } else if (!silent) {
                updateStatus = result.message
            }
        }
    }

    fun installAvailableUpdate() {
        val info = availableUpdate ?: return
        if (!AppUpdater.canInstall(context)) {
            updateStatus = "Allow installs, then tap again"
            AppUpdater.openInstallPermissionSettings(context)
            return
        }
        if (updateBusy) return
        updateBusy = true
        updateProgress = 0
        updateStatus = "Downloading…"
        scope.launch {
            val token = store.getSettings().updateToken
            val file = withContext(Dispatchers.IO) {
                AppUpdater.downloadApk(context, info, token) { pct ->
                    scope.launch(Dispatchers.Main) { updateProgress = pct }
                }
            }
            updateBusy = false
            if (file != null) {
                updateStatus = "Opening installer…"
                AppUpdater.launchInstaller(context, file)
            } else {
                updateStatus = "Download failed"
            }
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val data = store.exportBackupJson()
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(data.toByteArray(Charsets.UTF_8))
                    }
                    true
                }.getOrDefault(false)
            }
            backupNote = if (ok) "Exported" else "Export failed"
        }
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val count = withContext(Dispatchers.IO) {
                runCatching {
                    val raw = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                        ?: return@runCatching -1
                    store.importBackupJson(raw)
                }.getOrDefault(-1)
            }
            if (count >= 0) {
                backupNote = "Imported $count"
                refresh()
            } else {
                backupNote = "Invalid file"
            }
        }
    }

    LaunchedEffect(openAddTrigger) {
        if (openAddTrigger > 0) {
            editingTask = null
            prefillTitle = sharedText
            if (sharedText.isNotBlank()) onConsumeSharedText()
            showTaskDialog = true
        }
    }

    LaunchedEffect(Unit) {
        restoreFocusState()
        checkUpdates(silent = true)
        var wasOnBreak = store.getGateUnlockUntilMs() > System.currentTimeMillis()
        while (true) {
            nowMs = System.currentTimeMillis()
            val onBreakNow = store.getGateUnlockUntilMs() > nowMs
            if (wasOnBreak && !onBreakNow) refresh()
            wasOnBreak = onBreakNow
            delay(1000L)
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refresh()
                restoreFocusState()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(focusRunning, focusEndAtMs) {
        onKeepScreenOn(focusRunning)
        if (!focusRunning) return@LaunchedEffect
        while (focusRunning) {
            val left = ((focusEndAtMs - System.currentTimeMillis()) / 1000L).toInt().coerceAtLeast(0)
            focusRemainingSec = left
            if (left <= 0) {
                focusRunning = false
                FocusAlarmScheduler.cancel(context)
                if (store.getActiveFocus() != null) {
                    val entry = store.addMinutes(focusTaskId, focusPresetMins)
                    store.clearActiveFocus()
                    pendingLogEntry = entry
                }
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
    val pinnedTask = remember(pending) { pending.firstOrNull { it.pinned } }
    val done = remember(tasks) { tasks.filter { it.done }.sortedByDescending { it.doneAt } }
    val danger = remember(pending, settings.staleDays) {
        pending.filter { !it.pinned && TaskEngine.classify(it, settings.staleDays).zone == Zone.DANGER }
    }
    val allDanger = remember(pending, settings.staleDays) {
        pending.filter { TaskEngine.classify(it, settings.staleDays).zone == Zone.DANGER }
    }
    val early = remember(pending, settings.staleDays) {
        pending.filter { !it.pinned && TaskEngine.classify(it, settings.staleDays).zone == Zone.EARLY }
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
    val unclearedDanger = remember(allDanger, settings.minWorkPerRedTask) {
        allDanger.filter { TaskEngine.minutesLoggedToday(it) < settings.minWorkPerRedTask }
    }
    val breakRemainingMs = (gateUnlockUntil - nowMs).coerceAtLeast(0L)
    val urgentLocked = unclearedDanger.isNotEmpty()
    val dailyExhausted = !urgentLocked && breakRemainingMs == 0L && remainingDailyBreak <= 0
    val gateLocked = breakRemainingMs == 0L && (urgentLocked || dailyExhausted)
    val strictRuleLocked = settings.strictMode && !(strictUnlockAt > 0L && nowMs >= strictUnlockAt)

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
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(if (gateLocked) LockColors.Danger else LockColors.Green)
                    )
                    Text("LockIn", fontWeight = FontWeight.ExtraBold, fontSize = 21.sp, letterSpacing = (-0.5).sp, color = LockColors.Text)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { tourStep = 0 },
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(LockColors.Surface)
                            .border(1.dp, LockColors.Border, CircleShape)
                    ) {
                        Icon(Icons.Default.Info, contentDescription = "Tour", tint = LockColors.TextSoft, modifier = Modifier.size(17.dp))
                    }
                    Button(
                        onClick = { editingTask = null; prefillTitle = ""; showTaskDialog = true },
                        shape = RoundedCornerShape(999.dp),
                        contentPadding = PaddingValues(horizontal = 15.dp, vertical = 0.dp),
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
                    onClick = { editingTask = null; prefillTitle = ""; showTaskDialog = true },
                    containerColor = LockColors.Text,
                    contentColor = LockColors.Bg,
                    shape = CircleShape,
                    modifier = Modifier.size(54.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = "New task")
                }
            }
        },
        bottomBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(LockColors.Bg)
                    .border(BorderStroke(1.dp, LockColors.Border))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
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
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (active) LockColors.Surface2 else Color.Transparent)
                            .clickable { tab = t }
                            .padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(icon, contentDescription = t.label, tint = if (active) LockColors.Text else LockColors.Muted, modifier = Modifier.size(19.dp))
                        Spacer(Modifier.height(2.dp))
                        Text(t.label, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = if (active) LockColors.Text else LockColors.Muted)
                    }
                }
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            availableUpdate?.let { upd ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(LockColors.GreenBg)
                        .border(1.dp, LockColors.Green.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                        .clickable(enabled = !updateBusy) { installAvailableUpdate() }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        if (updateBusy) "Downloading $updateProgress%" else "Update v${upd.versionName} ready",
                        color = LockColors.Green,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                    Text(if (updateBusy) "…" else "Install", color = LockColors.Text, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            }

            if (!blockedBanner.isNullOrBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(LockColors.DangerBg)
                        .border(1.dp, LockColors.Danger.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(blockedBanner, color = Color(0xFFFFA5A7), fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    IconButton(onClick = onClearBlockedBanner, modifier = Modifier.size(26.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Dismiss", tint = LockColors.Danger, modifier = Modifier.size(15.dp))
                    }
                }
            }

            when (tab) {
                Tab.RADAR -> RadarView(
                    dangerCount = allDanger.size,
                    overdueCount = overdueCount,
                    staleCount = staleCount,
                    pendingCount = pending.size,
                    pinnedTask = pinnedTask,
                    danger = danger,
                    early = early,
                    staleDays = settings.staleDays,
                    gateLocked = gateLocked,
                    urgentLocked = urgentLocked,
                    dailyExhausted = dailyExhausted,
                    unclearedCount = unclearedDanger.size,
                    breakRemainingMs = breakRemainingMs,
                    remainingDailyBreak = remainingDailyBreak,
                    checkpoints = listOf(settings.checkpoint1, settings.checkpoint2, settings.checkpoint3),
                    checkedSlots = checkedSlots,
                    onJumpFilter = { key -> filterKey = key; tab = Tab.ALL },
                    onGateClick = {
                        when {
                            breakRemainingMs > 0L -> {
                                store.endBreakEarly()
                                refresh()
                            }
                            urgentLocked -> showGateDialog = true
                            remainingDailyBreak > 0 -> {
                                store.startDailyBreak()
                                refresh()
                            }
                        }
                    },
                    onCheckSlot = { slot ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        store.markSlotChecked(slot)
                        if (slot == settings.checkpoint3) showNightReset = true
                        refresh()
                    },
                    onEdit = { editingTask = it; prefillTitle = ""; showTaskDialog = true },
                    onFocus = { task ->
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        startFocus(task, 25)
                    },
                    onPlus15 = { task ->
                        pendingLogEntry = store.addMinutes(task.id, 15)
                        refresh()
                    },
                    onDone = { task ->
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        store.completeTask(task)
                        refresh()
                    },
                    onPinToggle = { task ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        store.pinSingleTask(if (task.pinned) null else task.id)
                        refresh()
                    },
                    onDefer = { deferTask = it },
                    onAdd = { editingTask = null; prefillTitle = ""; showTaskDialog = true }
                )

                Tab.ALL -> AllTasksView(
                    pending = pending,
                    danger = allDanger,
                    early = pending.filter { TaskEngine.classify(it, settings.staleDays).zone == Zone.EARLY },
                    later = later,
                    done = done,
                    filterKey = filterKey,
                    searchQuery = searchQuery,
                    staleDays = settings.staleDays,
                    onFilterChange = { filterKey = it },
                    onSearchChange = { searchQuery = it },
                    onEdit = { editingTask = it; prefillTitle = ""; showTaskDialog = true },
                    onFocus = { task -> startFocus(task, 25) },
                    onPlus15 = { task ->
                        pendingLogEntry = store.addMinutes(task.id, 15)
                        refresh()
                    },
                    onDone = { task ->
                        if (task.done) store.reopenTask(task) else store.completeTask(task)
                        refresh()
                    },
                    onPinToggle = { task ->
                        store.pinSingleTask(if (task.pinned) null else task.id)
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
                    streak = streak,
                    weekStats = weekStats,
                    recentLogs = recentLogs,
                    onSelectTask = { focusTaskId = it },
                    onSelectPreset = { mins ->
                        resetFocus()
                        focusPresetMins = mins
                        focusRemainingSec = mins * 60
                    },
                    onToggle = {
                        if (focusRunning) pauseFocus()
                        else {
                            val selected = pending.find { it.id == focusTaskId }
                            val endAt = System.currentTimeMillis() + focusRemainingSec.coerceAtLeast(1) * 1000L
                            focusEndAtMs = endAt
                            focusRunning = true
                            store.saveActiveFocus(selected?.id, selected?.title ?: "Focus", focusPresetMins, endAt)
                            FocusAlarmScheduler.schedule(context, endAt, selected?.title ?: "Focus", focusPresetMins)
                        }
                    },
                    onLogNow = {
                        val elapsed = ((focusPresetMins * 60 - focusRemainingSec) / 60).coerceAtLeast(1)
                        resetFocus()
                        pendingLogEntry = store.addMinutes(focusTaskId, elapsed)
                        refresh()
                    },
                    onReset = { resetFocus() }
                )

                Tab.SETUP -> SetupView(
                    settings = settings,
                    strictRuleLocked = strictRuleLocked,
                    strictUnlockAt = strictUnlockAt,
                    nowMs = nowMs,
                    updateStatus = updateStatus,
                    updateBusy = updateBusy,
                    updateProgress = updateProgress,
                    hasUpdate = availableUpdate != null,
                    backupNote = backupNote,
                    onCheckUpdate = { checkUpdates(silent = false) },
                    onInstallUpdate = { installAvailableUpdate() },
                    onOpenAppPicker = { showAppPicker = true },
                    onRequestStrictUnlock = { store.requestStrictUnlock(); refresh() },
                    onCancelStrictUnlock = { store.clearStrictUnlock(); refresh() },
                    onExportBackup = { exportLauncher.launch("lockin-backup-${TaskEngine.todayIso()}.json") },
                    onImportBackup = { importLauncher.launch(arrayOf("application/json", "*/*")) },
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
            prefillTitle = prefillTitle,
            bufferPercent = settings.bufferPercent,
            onDismiss = { showTaskDialog = false; prefillTitle = "" },
            onSave = { title, deadline, nextAction, category, repeatRule ->
                val existing = editingTask
                if (existing == null) {
                    store.addTask(title, deadline, nextAction, category, repeatRule)
                } else {
                    store.upsertTask(
                        existing.copy(
                            title = title,
                            deadline = deadline,
                            internalDate = if (deadline.isNotBlank()) TaskEngine.computeInternalDate(deadline, settings.bufferPercent) else "",
                            nextAction = nextAction,
                            category = category,
                            repeatRule = repeatRule,
                            lastTouchedAt = System.currentTimeMillis()
                        )
                    )
                }
                showTaskDialog = false
                prefillTitle = ""
                refresh()
            },
            onDelete = { id ->
                store.deleteTask(id)
                showTaskDialog = false
                prefillTitle = ""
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

    pendingLogEntry?.let { entry ->
        SessionNoteDialog(
            entry = entry,
            onDismiss = { pendingLogEntry = null },
            onSave = { note ->
                if (note.isNotBlank()) store.updateFocusLogNote(entry.id, note)
                pendingLogEntry = null
                refresh()
            }
        )
    }

    if (showNightReset) {
        NightResetDialog(
            pending = pending,
            overdueCount = overdueCount,
            onDismiss = { showNightReset = false },
            onPickFirst = { task ->
                store.pinSingleTask(task.id)
                showNightReset = false
                refresh()
            },
            onAddNew = {
                showNightReset = false
                editingTask = null
                prefillTitle = ""
                showTaskDialog = true
            }
        )
    }

    if (showAppPicker) {
        AppPickerDialog(
            selected = settings.customBlockedPackages,
            strictLocked = strictRuleLocked,
            onDismiss = { showAppPicker = false },
            onSave = { nextSet ->
                store.saveSettings(settings.copy(customBlockedPackages = nextSet))
                showAppPicker = false
                refresh()
            }
        )
    }

    if (showGateDialog) {
        val waitSec = TaskEngine.overrideWaitSeconds(overridesToday)
        val canSkip = TaskEngine.canOverrideToday(overridesToday)
        GatePauseDialog(
            waitSeconds = waitSec,
            canSkip = canSkip,
            overridesToday = overridesToday,
            overdueCount = overdueCount,
            dangerCount = allDanger.size,
            topTasks = unclearedDanger.take(3),
            onDismiss = { showGateDialog = false },
            onWork5m = {
                val first = unclearedDanger.firstOrNull() ?: pending.firstOrNull()
                showGateDialog = false
                startFocus(first, 5)
            },
            onOverride = { reason ->
                store.startEmergencyOverride(reason)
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
            shape = RoundedCornerShape(24.dp),
            title = {
                Column {
                    Text("${tourStep + 1} / ${TOUR_STEPS.size}", fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = LockColors.Amber, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { (tourStep + 1).toFloat() / TOUR_STEPS.size },
                        modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(999.dp)),
                        color = LockColors.Text,
                        trackColor = LockColors.Surface3
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(step.title, color = LockColors.Text, fontWeight = FontWeight.ExtraBold, fontSize = 19.sp)
                }
            },
            text = { Text(step.body, color = LockColors.TextSoft, fontSize = 14.sp, lineHeight = 20.sp) },
            dismissButton = {
                Row {
                    TextButton(onClick = { store.setTourDone(true); tourStep = -1; tab = Tab.RADAR }) {
                        Text("Skip", color = LockColors.Muted)
                    }
                    if (tourStep > 0) {
                        TextButton(onClick = { tourStep -= 1 }) { Text("Back", color = LockColors.TextSoft) }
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
                        } else tourStep += 1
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
    pinnedTask: TaskItem?,
    danger: List<TaskItem>,
    early: List<TaskItem>,
    staleDays: Int,
    gateLocked: Boolean,
    urgentLocked: Boolean,
    dailyExhausted: Boolean,
    unclearedCount: Int,
    breakRemainingMs: Long,
    remainingDailyBreak: Int,
    checkpoints: List<String>,
    checkedSlots: Set<String>,
    onJumpFilter: (String) -> Unit,
    onGateClick: () -> Unit,
    onCheckSlot: (String) -> Unit,
    onEdit: (TaskItem) -> Unit,
    onFocus: (TaskItem) -> Unit,
    onPlus15: (TaskItem) -> Unit,
    onDone: (TaskItem) -> Unit,
    onPinToggle: (TaskItem) -> Unit,
    onDefer: (TaskItem) -> Unit,
    onAdd: () -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                StatPill("Urgent", dangerCount, if (dangerCount > 0) LockColors.Danger else LockColors.Text, dangerCount > 0, Modifier.weight(1f)) { onJumpFilter("danger") }
                StatPill("Overdue", overdueCount, if (overdueCount > 0) LockColors.Danger else LockColors.Text, overdueCount > 0, Modifier.weight(1f)) { onJumpFilter("danger") }
                StatPill("Idle", staleCount, if (staleCount > 0) LockColors.Amber else LockColors.Text, staleCount > 0, Modifier.weight(1f)) { onJumpFilter("danger") }
                StatPill("Open", pendingCount, LockColors.Text, false, Modifier.weight(1f)) { onJumpFilter("open") }
            }
        }

        item {
            val gateColor = when {
                breakRemainingMs > 0L -> LockColors.Amber
                gateLocked -> LockColors.Danger
                else -> LockColors.Green
            }
            val gateBg = when {
                breakRemainingMs > 0L -> LockColors.AmberBg
                gateLocked -> LockColors.DangerBg
                else -> LockColors.GreenBg
            }
            val title = when {
                breakRemainingMs > 0L -> "Break · %02d:%02d".format(breakRemainingMs / 60000L, (breakRemainingMs % 60000L) / 1000L)
                urgentLocked -> "Locked · $unclearedCount urgent"
                dailyExhausted -> "Break used today"
                else -> "Ready · ${remainingDailyBreak}m left"
            }
            val actionLabel = when {
                breakRemainingMs > 0L -> "End"
                urgentLocked -> "Open?"
                dailyExhausted -> "0m"
                else -> "Use ${remainingDailyBreak}m"
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(gateBg)
                    .border(1.dp, gateColor.copy(alpha = 0.38f), RoundedCornerShape(20.dp))
                    .padding(horizontal = 16.dp, vertical = 15.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Focus Gate", fontSize = 11.sp, color = LockColors.Muted, fontWeight = FontWeight.Medium)
                    Text(title, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = gateColor)
                }
                OutlinedButton(
                    onClick = onGateClick,
                    enabled = !dailyExhausted,
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, gateColor.copy(alpha = 0.45f)),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                    modifier = Modifier.height(36.dp)
                ) {
                    Text(actionLabel, color = if (dailyExhausted) LockColors.Muted else gateColor, fontWeight = FontWeight.Bold, fontSize = 13.sp)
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
                            .border(1.dp, if (checked) LockColors.Green.copy(alpha = 0.4f) else LockColors.Border, RoundedCornerShape(999.dp))
                            .clickable { onCheckSlot(slot) }
                            .padding(vertical = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            if (checked) "✓ $slot" else slot,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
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
                        .clip(RoundedCornerShape(20.dp))
                        .background(LockColors.Surface)
                        .border(1.dp, LockColors.Border, RoundedCornerShape(20.dp))
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("All clear", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = LockColors.Text)
                    Spacer(Modifier.height(14.dp))
                    Button(
                        onClick = onAdd,
                        colors = ButtonDefaults.buttonColors(containerColor = LockColors.Text, contentColor = LockColors.Bg),
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Text("+ Add Task", fontWeight = FontWeight.Bold)
                    }
                }
            }
        } else {
            if (pinnedTask != null) {
                item { SectionHeader("First", 1, LockColors.Amber) }
                item(key = "pin_${pinnedTask.id}") {
                    TaskCard(pinnedTask, staleDays, true, onEdit, onFocus, onPlus15, onDone, onPinToggle, onDefer)
                }
            }

            item { SectionHeader("Now", danger.size, LockColors.Danger) }
            if (danger.isEmpty()) {
                item { Text("Nothing else urgent.", color = LockColors.Muted, fontSize = 13.sp) }
            } else {
                items(danger, key = { it.id }) { task ->
                    TaskCard(task, staleDays, false, onEdit, onFocus, onPlus15, onDone, onPinToggle, onDefer)
                }
            }

            if (early.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(4.dp))
                    SectionHeader("Soon", early.size, LockColors.Amber)
                }
                items(early, key = { "early_${it.id}" }) { task ->
                    TaskCard(task, staleDays, false, onEdit, onFocus, onPlus15, onDone, onPinToggle, onDefer)
                }
            }
        }
        item { Spacer(Modifier.height(74.dp)) }
    }
}

@Composable
private fun StatPill(label: String, value: Int, valueColor: Color, highlight: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val bg = if (highlight && valueColor == LockColors.Danger) LockColors.DangerBg else if (highlight) LockColors.AmberBg else LockColors.Surface
    val border = if (highlight) valueColor.copy(alpha = 0.4f) else LockColors.Border
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(value.toString(), fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 26.sp, color = valueColor)
        Text(label, fontSize = 11.sp, color = LockColors.Muted, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun SectionHeader(title: String, count: Int, tint: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = LockColors.TextSoft)
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(tint.copy(alpha = 0.14f))
                .padding(horizontal = 8.dp, vertical = 2.dp)
        ) {
            Text(count.toString(), fontFamily = FontFamily.Monospace, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = tint)
        }
    }
}

@Composable
private fun TaskCard(
    task: TaskItem,
    staleDays: Int,
    highlightPinned: Boolean,
    onEdit: (TaskItem) -> Unit,
    onFocus: (TaskItem) -> Unit,
    onPlus15: (TaskItem) -> Unit,
    onDone: (TaskItem) -> Unit,
    onPinToggle: (TaskItem) -> Unit,
    onDefer: (TaskItem) -> Unit
) {
    var expanded by remember(task.id) { mutableStateOf(false) }
    val info = TaskEngine.classify(task, staleDays)
    val accent = when {
        highlightPinned -> LockColors.Amber
        info.zone == Zone.DANGER -> LockColors.Danger
        info.zone == Zone.EARLY -> LockColors.Amber
        else -> LockColors.Green
    }
    val chipText = when {
        task.done -> "Done"
        info.realDays != null && info.realDays < 0 -> "-${-info.realDays}d"
        info.realDays == 0 -> "Today"
        info.realDays != null -> "${info.realDays}d"
        info.isStale -> "Idle"
        else -> "Open"
    }
    val logged = TaskEngine.minutesLoggedToday(task)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(if (highlightPinned) LockColors.Surface2 else LockColors.Surface)
            .border(1.dp, if (highlightPinned) LockColors.Amber.copy(alpha = 0.45f) else LockColors.Border, RoundedCornerShape(20.dp))
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.width(3.dp).height(20.dp).clip(RoundedCornerShape(999.dp)).background(accent))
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
                    .background(accent.copy(alpha = 0.14f))
                    .padding(horizontal = 9.dp, vertical = 4.dp)
            ) {
                Text(chipText, fontFamily = FontFamily.Monospace, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = accent)
            }
        }

        val meta = buildList {
            if (task.pinned && !task.done && !highlightPinned) add("#1")
            if (!task.done && task.internalDate.isNotBlank() && task.internalDate != task.deadline) {
                add("By ${TaskEngine.formatShort(task.internalDate)}")
            } else if (task.deadline.isNotBlank()) {
                add(TaskEngine.formatShort(task.deadline))
            }
            if (task.repeatRule == "daily") add("Daily")
            if (task.repeatRule == "weekly") add("Weekly")
            if (logged > 0) add("${logged}m")
        }.joinToString(" · ")

        if (meta.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            Text(meta, fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = LockColors.Muted, modifier = Modifier.padding(start = 13.dp))
        }

        if (!task.done && task.nextAction.isNotBlank()) {
            Spacer(Modifier.height(9.dp))
            Text(
                task.nextAction,
                fontSize = 13.sp,
                color = LockColors.TextSoft,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (highlightPinned) LockColors.Bg else LockColors.Surface2)
                    .padding(horizontal = 11.dp, vertical = 7.dp)
            )
        }

        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
            if (task.done) {
                SmallChip("Reopen", LockColors.Surface2, LockColors.TextSoft) { onDone(task) }
                SmallChip("Edit", LockColors.Surface2, LockColors.Muted) { onEdit(task) }
            } else {
                SmallChip("Focus", LockColors.Text, LockColors.Bg) { onFocus(task) }
                SmallChip("Done", LockColors.GreenBg, LockColors.Green) { onDone(task) }
                SmallChip(if (expanded) "Less" else "•••", LockColors.Surface2, LockColors.Muted) { expanded = !expanded }
            }
        }

        if (expanded && !task.done) {
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                SmallChip(if (task.pinned) "Unpin" else "Pin #1", LockColors.AmberBg, LockColors.Amber) { onPinToggle(task); expanded = false }
                SmallChip("+15m", LockColors.Surface2, LockColors.TextSoft) { onPlus15(task); expanded = false }
                SmallChip("Later", LockColors.Surface2, LockColors.Muted) { onDefer(task); expanded = false }
                SmallChip("Edit", LockColors.Surface2, LockColors.Muted) { onEdit(task); expanded = false }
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
            .padding(horizontal = 14.dp, vertical = 7.dp)
    ) {
        Text(label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = fg)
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
    onPinToggle: (TaskItem) -> Unit,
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
            it.nextAction.contains(searchQuery, ignoreCase = true)
    }

    LazyColumn(contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text("Search", color = LockColors.Muted) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp)
            )
        }
        item {
            val chips = listOf("open" to "Open", "danger" to "Urgent", "early" to "Soon", "later" to "Later", "done" to "Done")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                chips.forEach { (key, label) ->
                    val active = key == filterKey
                    SmallChip(label, if (active) LockColors.Text else LockColors.Surface, if (active) LockColors.Bg else LockColors.Muted) {
                        onFilterChange(key)
                    }
                }
            }
        }
        if (filtered.isEmpty()) {
            item { Text("No tasks here.", color = LockColors.Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp)) }
        } else {
            items(filtered, key = { it.id }) { task ->
                TaskCard(task, staleDays, false, onEdit, onFocus, onPlus15, onDone, onPinToggle, onDefer)
            }
        }
        item { Spacer(Modifier.height(74.dp)) }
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
    streak: Int,
    weekStats: List<DayStat>,
    recentLogs: List<FocusLogEntry>,
    onSelectTask: (String) -> Unit,
    onSelectPreset: (Int) -> Unit,
    onToggle: () -> Unit,
    onLogNow: () -> Unit,
    onReset: () -> Unit
) {
    val active = pending.find { it.id == selectedTaskId } ?: pending.firstOrNull()
    val total = presetMins * 60f
    val progress = if (total > 0f) ((total - remainingSec) / total).coerceIn(0f, 1f) else 0f
    val weekDone = weekStats.sumOf { it.completed }
    val weekSkips = weekStats.sumOf { it.overrides }
    val maxMins = (weekStats.maxOfOrNull { it.focusMinutes } ?: 0).coerceAtLeast(30)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(LockColors.Surface)
                .border(1.dp, LockColors.Border, RoundedCornerShape(24.dp))
                .padding(22.dp),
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
                                .padding(horizontal = 13.dp, vertical = 7.dp)
                        ) {
                            Text(task.title, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (sel) LockColors.Text else LockColors.Muted, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }

            if (active != null && active.nextAction.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(active.nextAction, color = LockColors.Amber, fontSize = 13.sp)
            }

            Spacer(Modifier.height(22.dp))
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(216.dp)) {
                Canvas(Modifier.fillMaxSize()) {
                    drawCircle(color = LockColors.Surface2, style = Stroke(width = 16f))
                    drawArc(
                        color = if (running) LockColors.Danger else LockColors.Text,
                        startAngle = -90f,
                        sweepAngle = 360f * (1f - progress),
                        useCenter = false,
                        style = Stroke(width = 16f, cap = StrokeCap.Round)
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
                    Text(if (running) "ACTIVE" else "${focusedToday}m today", fontSize = 12.sp, color = LockColors.Muted, fontFamily = FontFamily.Monospace)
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
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = LockColors.Text, contentColor = LockColors.Bg)
                ) {
                    Text(if (running) "Pause" else "Start", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }
                OutlinedButton(onClick = onLogNow, modifier = Modifier.height(50.dp), shape = RoundedCornerShape(999.dp), border = BorderStroke(1.dp, LockColors.BorderStrong)) {
                    Text("Log", color = LockColors.Text)
                }
                OutlinedButton(onClick = onReset, modifier = Modifier.height(50.dp), shape = RoundedCornerShape(999.dp), border = BorderStroke(1.dp, LockColors.Border)) {
                    Text("Reset", color = LockColors.Muted)
                }
            }
        }

        // 7-Day Scoreboard
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(LockColors.Surface)
                .border(1.dp, LockColors.Border, RoundedCornerShape(20.dp))
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                MiniMetric("Streak", "${streak}d", if (streak > 0) LockColors.Green else LockColors.Text)
                MiniMetric("Done", weekDone.toString(), LockColors.Text)
                MiniMetric("Skips", weekSkips.toString(), if (weekSkips > 0) LockColors.Amber else LockColors.Green)
            }
            Row(
                modifier = Modifier.fillMaxWidth().height(72.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                weekStats.forEach { d ->
                    val ratio = (d.focusMinutes.toFloat() / maxMins).coerceIn(0.08f, 1f)
                    val activeBar = d.focusMinutes > 0 || d.completed > 0
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                        Box(
                            modifier = Modifier
                                .width(18.dp)
                                .height((48 * ratio).dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (activeBar) LockColors.Green else LockColors.Surface3)
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(d.label, fontSize = 11.sp, color = LockColors.Muted, fontFamily = FontFamily.Monospace)
                    }
                }
            }
        }

        // Quiet Progress & Learning Journal
        if (recentLogs.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(LockColors.Surface)
                    .border(1.dp, LockColors.Border, RoundedCornerShape(20.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Recent", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = LockColors.TextSoft)
                recentLogs.take(6).forEach { log ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(LockColors.Surface2)
                            .padding(horizontal = 12.dp, vertical = 9.dp)
                    ) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(log.taskTitle, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = LockColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Spacer(Modifier.width(8.dp))
                            Text("${log.minutes}m", fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = LockColors.Green, fontWeight = FontWeight.Bold)
                        }
                        if (log.note.isNotBlank()) {
                            Spacer(Modifier.height(2.dp))
                            Text(log.note, fontSize = 12.sp, color = LockColors.TextSoft)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun MiniMetric(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 22.sp, color = color)
        Text(label, fontSize = 11.sp, color = LockColors.Muted)
    }
}

@Composable
private fun SetupView(
    settings: AppSettings,
    strictRuleLocked: Boolean,
    strictUnlockAt: Long,
    nowMs: Long,
    updateStatus: String,
    updateBusy: Boolean,
    updateProgress: Int,
    hasUpdate: Boolean,
    backupNote: String,
    onCheckUpdate: () -> Unit,
    onInstallUpdate: () -> Unit,
    onOpenAppPicker: () -> Unit,
    onRequestStrictUnlock: () -> Unit,
    onCancelStrictUnlock: () -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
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
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { notifGranted = it }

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
    var updateToken by remember(settings.updateToken) { mutableStateOf(settings.updateToken) }
    val cooldownLeftMs = (strictUnlockAt - nowMs).coerceAtLeast(0L)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(color = LockColors.Surface, shape = RoundedCornerShape(20.dp), border = BorderStroke(1.dp, LockColors.Border)) {
            Row(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("App Tour", fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = LockColors.Text)
                Button(onClick = onStartTour, shape = RoundedCornerShape(999.dp), modifier = Modifier.height(36.dp), contentPadding = PaddingValues(horizontal = 16.dp), colors = ButtonDefaults.buttonColors(containerColor = LockColors.Text, contentColor = LockColors.Bg)) {
                    Text("Start", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            }
        }

        Surface(color = LockColors.Surface, shape = RoundedCornerShape(20.dp), border = BorderStroke(1.dp, LockColors.Border)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text("Permissions", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = LockColors.Text)
                PermRow("Notifications", notifGranted) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
                PermRow("App & Web Blocker", accessibilityEnabled) {
                    context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                }
                PermRow("Exact Alarms", exactAlarmAllowed) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        context.startActivity(
                            Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                                data = Uri.parse("package:${context.packageName}")
                            }
                        )
                    }
                }
                PermRow("No Battery Kill", batteryUnrestricted) {
                    context.startActivity(
                        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                            data = Uri.parse("package:${context.packageName}")
                        }
                    )
                }
                Text("Grayed out? App Info → ⋮ → Allow restricted settings.", fontSize = 11.sp, color = LockColors.Muted)
            }
        }

        Surface(color = LockColors.Surface, shape = RoundedCornerShape(20.dp), border = BorderStroke(1.dp, LockColors.Border)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Blocking", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = LockColors.Text)
                ToggleRow("Shorts (app & browser)", settings.blockShorts) { next ->
                    if (!strictRuleLocked || next) onSaveSettings(settings.copy(blockShorts = next))
                }
                ToggleRow("Reddit (app & browser)", settings.blockReddit) { next ->
                    if (!strictRuleLocked || next) onSaveSettings(settings.copy(blockReddit = next))
                }
                ToggleRow("All YouTube when locked", settings.blockAllYouTubeWhenLocked) { next ->
                    if (!strictRuleLocked || next) onSaveSettings(settings.copy(blockAllYouTubeWhenLocked = next))
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(LockColors.Surface2)
                        .clickable { onOpenAppPicker() }
                        .padding(horizontal = 13.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Custom apps", color = LockColors.TextSoft, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Text("${settings.customBlockedPackages.size} selected", color = LockColors.Muted, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                }
                ToggleRow("Strict mode (10m cooldown)", settings.strictMode) { next ->
                    if (next) {
                        onCancelStrictUnlock()
                        onSaveSettings(settings.copy(strictMode = true))
                    } else if (!strictRuleLocked) {
                        onCancelStrictUnlock()
                        onSaveSettings(settings.copy(strictMode = false))
                    }
                }
                if (settings.strictMode) {
                    if (cooldownLeftMs > 0L) {
                        val m = cooldownLeftMs / 60000L
                        val s = (cooldownLeftMs % 60000L) / 1000L
                        Text("Unlocking in %02d:%02d".format(m, s), fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = LockColors.Amber)
                    } else if (strictRuleLocked) {
                        OutlinedButton(onClick = onRequestStrictUnlock, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(999.dp)) {
                            Text("Start 10m cooldown to edit rules", color = LockColors.TextSoft, fontSize = 13.sp)
                        }
                    } else {
                        Text("Unlocked — toggles editable now", fontSize = 12.sp, color = LockColors.Green)
                    }
                }
            }
        }

        Surface(color = LockColors.Surface, shape = RoundedCornerShape(20.dp), border = BorderStroke(1.dp, LockColors.Border)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Backup", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = LockColors.Text)
                    if (backupNote.isNotBlank()) {
                        Text(backupNote, fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = LockColors.Green)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onExportBackup,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = LockColors.Surface3, contentColor = LockColors.Text)
                    ) { Text("Export", fontWeight = FontWeight.Bold) }
                    OutlinedButton(
                        onClick = onImportBackup,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(1.dp, LockColors.BorderStrong)
                    ) { Text("Import", color = LockColors.TextSoft) }
                }
            }
        }

        Surface(color = LockColors.Surface, shape = RoundedCornerShape(20.dp), border = BorderStroke(1.dp, LockColors.Border)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Updates", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = LockColors.Text)
                    Text(updateStatus, fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = if (hasUpdate) LockColors.Green else LockColors.Muted)
                }
                if (updateBusy && updateProgress > 0) {
                    LinearProgressIndicator(
                        progress = { updateProgress / 100f },
                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(999.dp)),
                        color = LockColors.Green,
                        trackColor = LockColors.Surface3
                    )
                }
                OutlinedTextField(
                    value = updateToken,
                    onValueChange = { updateToken = it },
                    placeholder = { Text("GitHub token (private repo only)", color = LockColors.Muted, fontSize = 13.sp) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            onSaveSettings(settings.copy(updateToken = updateToken.trim()))
                            if (hasUpdate) onInstallUpdate() else onCheckUpdate()
                        },
                        enabled = !updateBusy,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (hasUpdate) LockColors.Green else LockColors.Surface3,
                            contentColor = if (hasUpdate) LockColors.Bg else LockColors.Text
                        )
                    ) {
                        Text(if (updateBusy) "Working…" else if (hasUpdate) "Install Update" else "Check Update", fontWeight = FontWeight.Bold)
                    }
                    if (!AppUpdater.canInstall(context)) {
                        OutlinedButton(
                            onClick = { AppUpdater.openInstallPermissionSettings(context) },
                            shape = RoundedCornerShape(999.dp),
                            border = BorderStroke(1.dp, LockColors.BorderStrong)
                        ) { Text("Allow", color = LockColors.TextSoft, fontSize = 13.sp) }
                    }
                }
            }
        }

        Surface(color = LockColors.Surface, shape = RoundedCornerShape(20.dp), border = BorderStroke(1.dp, LockColors.Border)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Check-ins", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = LockColors.Text)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(cp1, { cp1 = it }, label = { Text("AM") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(cp2, { cp2 = it }, label = { Text("Mid") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(cp3, { cp3 = it }, label = { Text("PM") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Button(
                    onClick = { onSaveSettings(settings.copy(checkpoint1 = cp1.trim(), checkpoint2 = cp2.trim(), checkpoint3 = cp3.trim())) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = LockColors.Surface3, contentColor = LockColors.Text)
                ) { Text("Save Times", fontWeight = FontWeight.Bold) }
                TextButton(onClick = onClearDone, modifier = Modifier.align(Alignment.End)) {
                    Text("Clear Done", color = LockColors.Danger)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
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
            .padding(horizontal = 13.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = LockColors.TextSoft, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        Text(
            if (enabled) "ON" else "OFF",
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
    prefillTitle: String,
    bufferPercent: Int,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, String) -> Unit,
    onDelete: (String) -> Unit
) {
    val context = LocalContext.current
    val today = LocalDate.now()
    var title by remember { mutableStateOf(initial?.title ?: prefillTitle) }
    var deadline by remember { mutableStateOf(initial?.deadline ?: "") }
    var nextAction by remember { mutableStateOf(initial?.nextAction ?: "") }
    var category by remember { mutableStateOf(initial?.category ?: "Work") }
    var repeatRule by remember { mutableStateOf(initial?.repeatRule ?: "") }

    val parsed = remember(title, deadline) {
        if (deadline.isBlank()) TaskEngine.parseNaturalInput(title, today) else null
    }
    val effectiveDeadline = deadline.ifBlank { parsed?.deadlineIso.orEmpty() }
    val early = if (effectiveDeadline.isNotBlank()) TaskEngine.computeInternalDate(effectiveDeadline, bufferPercent, today) else ""

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LockColors.Surface,
        shape = RoundedCornerShape(24.dp),
        title = { Text(if (initial == null) "New Task" else "Edit Task", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    placeholder = { Text("Try: Lab report fri") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    val presets = listOf(
                        "Today" to TaskEngine.todayIso(today),
                        "Tmrw" to TaskEngine.todayIso(today.plusDays(1)),
                        "+3d" to TaskEngine.todayIso(today.plusDays(3)),
                        "+1w" to TaskEngine.todayIso(today.plusDays(7)),
                        "None" to ""
                    )
                    presets.forEach { (label, iso) ->
                        val active = deadline == iso
                        SmallChip(label, if (active) LockColors.Text else LockColors.Surface2, if (active) LockColors.Bg else LockColors.Muted) {
                            deadline = iso
                        }
                    }
                    SmallChip("Pick", LockColors.Surface2, LockColors.TextSoft) {
                        val base = TaskEngine.parseDate(effectiveDeadline) ?: today.plusDays(3)
                        DatePickerDialog(
                            context,
                            { _, y, m, d -> deadline = "%04d-%02d-%02d".format(y, m + 1, d) },
                            base.year,
                            base.monthValue - 1,
                            base.dayOfMonth
                        ).show()
                    }
                }

                if (effectiveDeadline.isNotBlank()) {
                    val autoTag = if (deadline.isBlank() && parsed?.deadlineIso?.isNotBlank() == true) "Auto · " else ""
                    Text("${autoTag}By ${TaskEngine.formatShort(early)} · Due ${TaskEngine.formatShort(effectiveDeadline)}", color = LockColors.Amber, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("" to "Once", "daily" to "Daily", "weekly" to "Weekly").forEach { (rule, label) ->
                        val active = repeatRule == rule
                        SmallChip(label, if (active) LockColors.Text else LockColors.Surface2, if (active) LockColors.Bg else LockColors.Muted) {
                            repeatRule = rule
                        }
                    }
                }

                OutlinedTextField(nextAction, { nextAction = it }, placeholder = { Text("First step (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    listOf("Work", "Study", "Personal", "Errand").forEach { tag ->
                        val active = category == tag
                        SmallChip(tag, if (active) LockColors.Surface3 else LockColors.Surface2, if (active) LockColors.Text else LockColors.Muted) {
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
                onClick = {
                    val finalTitle = if (deadline.isBlank() && parsed?.deadlineIso?.isNotBlank() == true) parsed.title else title.trim()
                    if (finalTitle.isNotBlank()) onSave(finalTitle, effectiveDeadline, nextAction, category, repeatRule)
                },
                colors = ButtonDefaults.buttonColors(containerColor = LockColors.Text, contentColor = LockColors.Bg),
                shape = RoundedCornerShape(999.dp)
            ) { Text("Save", fontWeight = FontWeight.Bold) }
        }
    )
}

@Composable
private fun DeferDialog(task: TaskItem, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var reason by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LockColors.Surface,
        shape = RoundedCornerShape(24.dp),
        title = { Text("Push to Later", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(task.title, color = LockColors.Muted, fontSize = 13.sp)
                OutlinedTextField(reason, { reason = it }, placeholder = { Text("Short reason") }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = LockColors.Muted) } },
        confirmButton = {
            Button(
                onClick = { if (reason.isNotBlank()) onConfirm(reason) },
                colors = ButtonDefaults.buttonColors(containerColor = LockColors.Danger, contentColor = Color.White),
                shape = RoundedCornerShape(999.dp)
            ) { Text("Save", fontWeight = FontWeight.Bold) }
        }
    )
}

@Composable
private fun SessionNoteDialog(entry: FocusLogEntry, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var note by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LockColors.Surface,
        shape = RoundedCornerShape(24.dp),
        title = { Text("+${entry.minutes}m logged", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(entry.taskTitle, color = LockColors.Muted, fontSize = 13.sp)
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    placeholder = { Text("What did you finish or learn?") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Skip", color = LockColors.Muted) } },
        confirmButton = {
            Button(
                onClick = { onSave(note) },
                colors = ButtonDefaults.buttonColors(containerColor = LockColors.Text, contentColor = LockColors.Bg),
                shape = RoundedCornerShape(999.dp)
            ) { Text("Save", fontWeight = FontWeight.Bold) }
        }
    )
}

@Composable
private fun NightResetDialog(
    pending: List<TaskItem>,
    overdueCount: Int,
    onDismiss: () -> Unit,
    onPickFirst: (TaskItem) -> Unit,
    onAddNew: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LockColors.Surface,
        shape = RoundedCornerShape(24.dp),
        title = { Text("Night Reset", fontWeight = FontWeight.ExtraBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "${pending.size} open · $overdueCount overdue. Pick tomorrow's #1:",
                    fontSize = 13.sp,
                    color = LockColors.Muted
                )
                pending.take(5).forEach { task ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (task.pinned) LockColors.AmberBg else LockColors.Surface2)
                            .clickable { onPickFirst(task) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(task.title, color = LockColors.Text, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        if (task.pinned) Text("#1", color = LockColors.Amber, fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Done", color = LockColors.Muted) } },
        confirmButton = {
            Button(
                onClick = onAddNew,
                colors = ButtonDefaults.buttonColors(containerColor = LockColors.Text, contentColor = LockColors.Bg),
                shape = RoundedCornerShape(999.dp)
            ) { Text("+ Add", fontWeight = FontWeight.Bold) }
        }
    )
}

@Composable
private fun AppPickerDialog(
    selected: Set<String>,
    strictLocked: Boolean,
    onDismiss: () -> Unit,
    onSave: (Set<String>) -> Unit
) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var working by remember(selected) { mutableStateOf(selected) }
    val apps = remember { loadInstalledApps(context) }
    val filtered = remember(apps, query) {
        if (query.isBlank()) apps else apps.filter { it.label.contains(query, ignoreCase = true) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LockColors.Surface,
        shape = RoundedCornerShape(24.dp),
        title = { Text("Blocked Apps", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(query, { query = it }, placeholder = { Text("Search apps") }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp))
                Column(modifier = Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState())) {
                    filtered.forEach { app ->
                        val isChecked = app.packageName in working
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    working = if (isChecked) {
                                        if (strictLocked) working else working - app.packageName
                                    } else working + app.packageName
                                }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = isChecked,
                                onCheckedChange = { checked ->
                                    working = if (checked) working + app.packageName else if (strictLocked) working else working - app.packageName
                                },
                                colors = CheckboxDefaults.colors(checkedColor = LockColors.Danger)
                            )
                            Text(app.label, color = LockColors.TextSoft, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = LockColors.Muted) } },
        confirmButton = {
            Button(
                onClick = { onSave(working) },
                colors = ButtonDefaults.buttonColors(containerColor = LockColors.Text, contentColor = LockColors.Bg),
                shape = RoundedCornerShape(999.dp)
            ) { Text("Save", fontWeight = FontWeight.Bold) }
        }
    )
}

@Composable
private fun GatePauseDialog(
    waitSeconds: Int,
    canSkip: Boolean,
    overridesToday: Int,
    overdueCount: Int,
    dangerCount: Int,
    topTasks: List<TaskItem>,
    onDismiss: () -> Unit,
    onWork5m: () -> Unit,
    onOverride: (String) -> Unit
) {
    var secondsLeft by remember(waitSeconds, canSkip) { mutableIntStateOf(if (canSkip) waitSeconds else 0) }
    var reason by remember { mutableStateOf("") }

    LaunchedEffect(waitSeconds, canSkip) {
        if (!canSkip) return@LaunchedEffect
        while (secondsLeft > 0) {
            delay(1000L)
            secondsLeft -= 1
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LockColors.Surface,
        shape = RoundedCornerShape(24.dp),
        title = { Text(if (canSkip) "Pause First" else "No Skips Left", fontWeight = FontWeight.ExtraBold, color = LockColors.Text) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "$overdueCount overdue · $dangerCount urgent · $overridesToday/${TaskEngine.MAX_OVERRIDES_PER_DAY} skips",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    color = LockColors.Danger,
                    fontWeight = FontWeight.Bold
                )
                topTasks.forEach { t ->
                    Text("• ${t.title}", fontSize = 13.sp, color = LockColors.TextSoft)
                }
                if (canSkip) {
                    Text(secondsLeft.toString(), fontFamily = FontFamily.Monospace, fontSize = 42.sp, fontWeight = FontWeight.Bold, color = LockColors.Danger, modifier = Modifier.align(Alignment.CenterHorizontally))
                    LinearProgressIndicator(
                        progress = { (waitSeconds - secondsLeft).toFloat() / waitSeconds.coerceAtLeast(1) },
                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(999.dp)),
                        color = LockColors.Danger,
                        trackColor = LockColors.Surface3
                    )
                    if (secondsLeft == 0) {
                        OutlinedTextField(reason, { reason = it }, placeholder = { Text("Why open now?") }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp))
                    }
                } else {
                    Text("Finish 25m on each urgent task to earn your break.", fontSize = 13.sp, color = LockColors.Muted)
                }
            }
        },
        dismissButton = {
            if (canSkip) {
                TextButton(onClick = { onOverride(reason) }, enabled = secondsLeft == 0) {
                    Text(
                        if (secondsLeft > 0) "Wait ${secondsLeft}s" else "Skip (${TaskEngine.OVERRIDE_WINDOW_MINUTES}m)",
                        color = if (secondsLeft == 0) LockColors.Danger else LockColors.Muted
                    )
                }
            } else {
                TextButton(onClick = onDismiss) { Text("Close", color = LockColors.Muted) }
            }
        },
        confirmButton = {
            Button(onClick = onWork5m, colors = ButtonDefaults.buttonColors(containerColor = LockColors.Text, contentColor = LockColors.Bg), shape = RoundedCornerShape(999.dp)) {
                Text("Work 5m", fontWeight = FontWeight.Bold)
            }
        }
    )
}

private fun loadInstalledApps(context: Context): List<InstalledAppItem> {
    val pm = context.packageManager
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    val resolved = pm.queryIntentActivities(intent, 0)
    val selfPkg = context.packageName
    return resolved
        .map { ri ->
            InstalledAppItem(
                packageName = ri.activityInfo.packageName,
                label = ri.loadLabel(pm).toString()
            )
        }
        .filter { it.packageName != selfPkg && it.packageName != "com.android.settings" }
        .distinctBy { it.packageName }
        .sortedBy { it.label.lowercase() }
}

private fun isAccessibilityEnabled(context: Context): Boolean {
    val enabled = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
    val expected = ComponentName(context, DistractionBlockerService::class.java).flattenToString()
    return TextUtils.SimpleStringSplitter(':').apply { setString(enabled) }.any { it.equals(expected, ignoreCase = true) }
}
