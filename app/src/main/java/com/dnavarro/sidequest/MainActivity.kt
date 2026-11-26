package com.dnavarro.sidequest

import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.LocalDate
import java.time.Duration
import com.dnavarro.sidequest.reminders.QuestReminders
import android.os.Build
import android.Manifest
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import com.dnavarro.sidequest.ui.settings.SettingsScreen
import com.dnavarro.sidequest.sound.rememberSoundEffects
import com.dnavarro.sidequest.ui.components.CelebrationHost
import com.dnavarro.sidequest.model.Celebration
import androidx.compose.ui.Modifier
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dnavarro.sidequest.model.QuestDraft
import com.dnavarro.sidequest.model.SkillDraft
import com.dnavarro.sidequest.steps.StepCounterService
import com.dnavarro.sidequest.steps.StepPermissions
import com.dnavarro.sidequest.ui.components.ScrollParchment
import com.dnavarro.sidequest.ui.home.HomeScreen
import com.dnavarro.sidequest.ui.home.HomeTab
import com.dnavarro.sidequest.ui.quest.QuestDetailScreen
import com.dnavarro.sidequest.ui.quest.QuestEditorScreen
import com.dnavarro.sidequest.ui.skill.SkillDetailScreen
import com.dnavarro.sidequest.ui.skill.SkillEditorScreen
import com.dnavarro.sidequest.ui.skill.StepStatus
import com.dnavarro.sidequest.ui.theme.SideQuestTheme

class MainActivity : ComponentActivity() {
    /** Bumped each time a quest reminder is tapped, so the Quests tab opens. */
    private val openQuestsRequests = mutableIntStateOf(0)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(QuestReminders.EXTRA_OPEN_QUESTS, false) == true) {
            intent.removeExtra(QuestReminders.EXTRA_OPEN_QUESTS)
            openQuestsRequests.intValue++
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) handleIntent(intent)
        setContent {
            SideQuestTheme { SideQuestRoot(openQuestsRequests = openQuestsRequests.intValue) }
        }
    }
}

private const val ROUTE_HOME = "home"
private const val ROUTE_NEW = "new"
private const val SKILL_PREFIX = "skill/"
private const val ROUTE_NEW_QUEST = "new-quest"
private const val QUEST_PREFIX = "quest/"
private const val ROUTE_SETTINGS = "settings"

@Composable
private fun SideQuestRoot(openQuestsRequests: Int = 0, vm: MainViewModel = viewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current

    // ---- Step counting permission ----
    val hasSensor = remember { StepPermissions.hasStepSensor(context) }
    var hasPermission by remember { mutableStateOf(StepPermissions.hasActivityRecognition(context)) }
    var notificationShown by remember { mutableStateOf(StepPermissions.isStepNotificationShown(context)) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        vm.markPermissionPrompted()
        hasPermission = StepPermissions.hasActivityRecognition(context)
        if (hasPermission) StepCounterService.start(context)
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        hasPermission = StepPermissions.hasActivityRecognition(context)
        notificationShown = StepPermissions.isStepNotificationShown(context)
        vm.onResume()
        if (hasPermission) StepCounterService.start(context)
    }
    LaunchedEffect(Unit) {
        // Ask once on first launch; after that the Daily Adventure screen has a button for it.
        if (hasSensor && !hasPermission && !vm.state.value.steps.permissionPrompted) {
            permissionLauncher.launch(StepPermissions.permissionsToRequest())
        }
    }
    val stepStatus = StepStatus(
        hasSensor = hasSensor,
        hasPermission = hasPermission,
        notificationShown = notificationShown,
        onRequestPermission = { permissionLauncher.launch(StepPermissions.permissionsToRequest()) },
        onHideNotification = { context.startActivity(StepPermissions.stepNotificationSettingsIntent(context)) },
        onOpenSettings = {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
            )
        },
    )

    // ---- Navigation ----
    var route by rememberSaveable { mutableStateOf(ROUTE_HOME) }
    BackHandler(enabled = route != ROUTE_HOME) { route = ROUTE_HOME }
    val openSkill = if (route.startsWith(SKILL_PREFIX)) state.skill(route.removePrefix(SKILL_PREFIX)) else null
    val openQuest = if (route.startsWith(QUEST_PREFIX)) state.quest(route.removePrefix(QUEST_PREFIX)) else null
    LaunchedEffect(route, openSkill, openQuest) {
        if (route.startsWith(SKILL_PREFIX) && openSkill == null) route = ROUTE_HOME
        if (route.startsWith(QUEST_PREFIX) && openQuest == null) route = ROUTE_HOME
    }
    var tab by rememberSaveable { mutableStateOf(HomeTab.SKILLS) }
    LaunchedEffect(openQuestsRequests) {
        if (openQuestsRequests > 0) {
            route = ROUTE_HOME
            tab = HomeTab.QUESTS
        }
    }

    // Quests run out at midnight (and Daily Adventure resets), even if the app stays open.
    LaunchedEffect(Unit) {
        while (true) {
            val now = LocalDateTime.now()
            val nextMidnight = now.toLocalDate().plusDays(1).atStartOfDay()
            delay(Duration.between(now, nextMidnight).toMillis() + 1_000)
            vm.onResume()
        }
    }

    // Quest reminders need notifications; ask the first time a due date is set without them.
    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val askForReminders: (LocalDate?) -> Unit = { due ->
        if (due != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !QuestReminders.canPost(context)) {
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    // ---- Fanfare ----
    val celebrations by vm.celebrations.collectAsStateWithLifecycle()
    var celebrationsPlayed by remember { mutableIntStateOf(0) }
    // Bumped after a hero level-up banner closes, so the level badge pulses once you can see it.
    var badgePulses by remember { mutableIntStateOf(0) }
    val sounds = rememberSoundEffects()
    var badgePulsesPlayed by remember { mutableIntStateOf(0) }

    Box(Modifier.fillMaxSize()) {
    ScrollParchment {
        when {
            route == ROUTE_SETTINGS -> SettingsScreen(
                profile = state.profile,
                stepStatus = stepStatus,
                onLevelSettings = vm::setLevelSettings,
                onSound = vm::setSound,
                onBack = { route = ROUTE_HOME },
            )
            route == ROUTE_NEW_QUEST -> QuestEditorScreen(
                heading = "New Quest",
                initial = remember { QuestDraft.newQuest() },
                xpLocked = false,
                onSave = {
                    vm.addQuest(it)
                    askForReminders(it.dueDate)
                    if (state.profile.soundOn) sounds.playNewEntry()
                    route = ROUTE_HOME
                },
                onCancel = { route = ROUTE_HOME },
            )
            openQuest != null -> QuestDetailScreen(
                quest = openQuest,
                onBack = { route = ROUTE_HOME },
                onComplete = {
                    // Back to the list so the quest can be seen sliding into the completed section.
                    vm.completeQuest(openQuest.id)
                    route = ROUTE_HOME
                },
                onUncomplete = { vm.uncompleteQuest(openQuest.id) },
                onSaveEdit = {
                    vm.editQuest(openQuest.id, it)
                    askForReminders(it.dueDate)
                },
                onDelete = {
                    vm.deleteQuest(openQuest.id)
                    route = ROUTE_HOME
                },
            )
            route == ROUTE_NEW -> SkillEditorScreen(
                heading = "New Skill",
                initial = remember { SkillDraft.newSkill() },
                showThresholdHint = false,
                onSave = {
                    vm.addSkill(it)
                    if (state.profile.soundOn) sounds.playNewEntry()
                    route = ROUTE_HOME
                },
                onCancel = { route = ROUTE_HOME },
            )
            openSkill != null -> SkillDetailScreen(
                skill = openSkill,
                stepStatus = stepStatus,
                onBack = { route = ROUTE_HOME },
                onPlus = { vm.gainXp(openSkill.id, it) },
                onMinus = { vm.loseXp(openSkill.id, it) },
                onSaveEdit = { vm.editSkill(openSkill.id, it) },
                onDelete = {
                    vm.deleteSkill(openSkill.id)
                    route = ROUTE_HOME
                },
            )
            else -> HomeScreen(
                state = state,
                tab = tab,
                onTab = {
                    // The pager reports its page on every return to home; only real switches turn a page.
                    if (it != tab) {
                        tab = it
                        if (state.profile.soundOn) sounds.playTabSwitch()
                    }
                },
                onName = vm::setName,
                onTitle = vm::setTitle,
                onCharacter = vm::setCharacter,
                onOpenSettings = { route = ROUTE_SETTINGS },
                onOpenSkill = { route = SKILL_PREFIX + it },
                onNewSkill = { route = ROUTE_NEW },
                onOpenQuest = { route = QUEST_PREFIX + it },
                onToggleQuest = { if (it.isCompleted) vm.uncompleteQuest(it.id) else vm.completeQuest(it.id) },
                onNewQuest = { route = ROUTE_NEW_QUEST },
                badgePulses = badgePulses,
                badgePulsesPlayed = badgePulsesPlayed,
                onBadgePulsed = { badgePulsesPlayed = it },
            )
        }
    }
    val current = celebrations.firstOrNull()
    CelebrationHost(
        playKey = celebrationsPlayed,
        celebration = current,
        onStart = { if (state.profile.soundOn) sounds.play(it) },
        onDone = {
            if (current is Celebration.HeroLevelUp) badgePulses++
            celebrationsPlayed++
            vm.celebrationDone()
        },
    )
    }
}
