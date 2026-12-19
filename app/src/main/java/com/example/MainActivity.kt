package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.Biotech
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Biotech
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.core.configureAppCheck
import com.example.core.isVerifiedOwner
import com.example.data.model.OwnerNote
import com.example.data.repository.MedicalAiRepository
import com.example.data.repository.SehatiRepository
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.signOutUser
import com.example.ui.components.NoteDetailSheet
import com.example.ui.screens.AnalysisScreen
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.KnowledgeScreen
import com.example.ui.screens.OwnerDashboardScreen
import com.example.ui.theme.SehatiLibiTheme
import com.example.ui.viewmodel.SehatiViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure App Check with launch intent before any UI, ViewModel, or Firebase call
        configureAppCheck(this, intent)

        enableEdgeToEdge()

        setContent {
            SehatiLibiTheme {
                SehatiAppRoot()
            }
        }
    }
}

private enum class AppTab(
    val labelAr: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
) {
    CHAT(
        "الدردشة",
        Icons.AutoMirrored.Rounded.Chat,
        Icons.AutoMirrored.Outlined.Chat,
        "nav_chat"
    ),
    ANALYSIS(
        "التحاليل",
        Icons.Rounded.Biotech,
        Icons.Outlined.Biotech,
        "nav_analysis"
    ),
    KNOWLEDGE(
        "المعرفة",
        Icons.Rounded.MenuBook,
        Icons.Outlined.MenuBook,
        "nav_knowledge"
    ),
    OWNER(
        "المالك",
        Icons.Rounded.AdminPanelSettings,
        Icons.Outlined.AdminPanelSettings,
        "nav_owner"
    ),
}

@Composable
private fun SehatiAppRoot() {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
    } else {
        val uid = user.uid
        val isOwner = user.isVerifiedOwner()
        key(uid) {
            SehatiMainShell(
                uid = uid,
                isOwner = isOwner,
                onSignedOut = { currentUser = null }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SehatiMainShell(
    uid: String,
    isOwner: Boolean,
    onSignedOut: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val vm: SehatiViewModel = viewModel(
        key = uid,
        factory = viewModelFactory {
            initializer {
                SehatiViewModel(
                    repository = SehatiRepository(context.applicationContext),
                    aiRepository = MedicalAiRepository(),
                    isOwner = isOwner
                )
            }
        }
    )

    val tabs = remember(isOwner) {
        if (isOwner) AppTab.entries else AppTab.entries.filterNot { it == AppTab.OWNER }
    }

    var activeTab by remember { mutableStateOf(AppTab.CHAT) }
    var selectedNote by remember { mutableStateOf<OwnerNote?>(null) }
    var showSignOutDialog by remember { mutableStateOf(false) }

    val publishedNotesState by vm.publishedNotesState.collectAsStateWithLifecycle()
    val ownerNotesState by vm.ownerNotesState.collectAsStateWithLifecycle()
    val savedState by vm.savedConsultationsState.collectAsStateWithLifecycle()
    val chatMessages by vm.chatMessages.collectAsStateWithLifecycle()
    val isChatSending by vm.isChatSending.collectAsStateWithLifecycle()
    val analysisState by vm.analysisState.collectAsStateWithLifecycle()
    val lastAnalysisSaved by vm.lastAnalysisSaved.collectAsStateWithLifecycle()
    val ownerActionBusy by vm.ownerActionBusy.collectAsStateWithLifecycle()
    val aiDraftBusy by vm.aiDraftBusy.collectAsStateWithLifecycle()
    val toastMessage by vm.toastMessage.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(toastMessage) {
        val msg = toastMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        vm.consumeToast()
    }

    // Back press on secondary tabs returns smoothly to the main Chat dashboard
    BackHandler(enabled = activeTab != AppTab.CHAT) {
        activeTab = AppTab.CHAT
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.HealthAndSafety,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(26.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "صحتي بالليبي",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                            if (isOwner) {
                                Spacer(Modifier.width(8.dp))
                                Surface(
                                    color = MaterialTheme.colorScheme.tertiaryContainer,
                                    shape = RoundedCornerShape(999.dp)
                                ) {
                                    Text(
                                        text = "المالك",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    },
                    actions = {
                        if (activeTab == AppTab.CHAT && chatMessages.isNotEmpty() && !isChatSending) {
                            IconButton(
                                onClick = { vm.clearChat() },
                                modifier = Modifier.testTag("clear_chat_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteSweep,
                                    contentDescription = "بدء محادثة جديدة"
                                )
                            }
                        }
                        IconButton(
                            onClick = { showSignOutDialog = true },
                            modifier = Modifier.testTag("sign_out_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Logout,
                                contentDescription = "تسجيل الخروج"
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    )
                )
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                        tabs.forEach { tab ->
                            val selected = activeTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { activeTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.labelAr
                                    )
                                },
                                label = { Text(tab.labelAr) },
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                        tabs.forEach { tab ->
                            val selected = activeTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { activeTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.labelAr
                                    )
                                },
                                label = { Text(tab.labelAr) },
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }

                when (activeTab) {
                    AppTab.CHAT -> ChatScreen(
                        messages = chatMessages,
                        isSending = isChatSending,
                        publishedNotesState = publishedNotesState,
                        isOwner = isOwner,
                        onSendMessage = { text, bmp -> vm.sendChatMessage(text, bmp) },
                        onSaveMessage = { vm.saveChatAnswer(it) },
                        onNoteClick = { selectedNote = it },
                        onOpenOwnerDashboard = { activeTab = AppTab.OWNER },
                        onNotify = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
                        modifier = Modifier.weight(1f)
                    )

                    AppTab.ANALYSIS -> AnalysisScreen(
                        analysisState = analysisState,
                        isSaved = lastAnalysisSaved,
                        onAnalyze = { kind, text, bmp -> vm.analyzeReport(kind, text, bmp) },
                        onSaveResult = { vm.saveLastAnalysis() },
                        onNotify = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
                        modifier = Modifier.weight(1f)
                    )

                    AppTab.KNOWLEDGE -> KnowledgeScreen(
                        savedState = savedState,
                        onAskAiTopic = { prompt ->
                            activeTab = AppTab.CHAT
                            vm.sendChatMessage(prompt, null)
                        },
                        onDeleteSaved = { vm.deleteSavedConsultation(it) },
                        modifier = Modifier.weight(1f)
                    )

                    AppTab.OWNER -> OwnerDashboardScreen(
                        ownerNotesState = ownerNotesState,
                        isSaving = ownerActionBusy,
                        isAiPolishing = aiDraftBusy,
                        onSaveNote = { draft, onDone -> vm.saveOwnerNote(draft, onDone) },
                        onTogglePublished = { vm.toggleNotePublished(it) },
                        onTogglePinned = { vm.toggleNotePinned(it) },
                        onDeleteNote = { vm.deleteOwnerNote(it) },
                        onPolishDraft = { title, body, onPolished ->
                            vm.polishOwnerDraftWithAi(title, body, onPolished)
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }

    selectedNote?.let { note ->
        NoteDetailSheet(
            note = note,
            onDismiss = { selectedNote = null }
        )
    }

    if (showSignOutDialog) {
        AlertDialog(
            onDismissRequest = { showSignOutDialog = false },
            title = { Text("تسجيل الخروج") },
            text = { Text("هل تريد تسجيل الخروج من حسابك في صحتي بالليبي؟") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showSignOutDialog = false
                        signOutUser(
                            credentialManager = credentialManager,
                            scope = scope,
                            onSignOutComplete = onSignedOut
                        )
                    }
                ) {
                    Text("خروج")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSignOutDialog = false }) {
                    Text("إلغاء")
                }
            }
        )
    }
}
