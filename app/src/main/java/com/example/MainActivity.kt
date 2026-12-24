package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Waves
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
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
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.signOutUser
import com.example.data.HearthRepository
import com.example.security.HearthCrypto
import com.example.security.configureAppCheck
import com.example.ui.HearthViewModel
import com.example.ui.components.FloatingAmbientBar
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.ChatDetailScreen
import com.example.ui.screens.SanctuaryScreen
import com.example.ui.screens.VaultScreen
import com.example.ui.screens.WhispersScreen
import com.example.ui.theme.HearthTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

enum class HearthTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    WHISPERS("Whispers", Icons.Rounded.ChatBubble, Icons.Outlined.ChatBubbleOutline, "tab_whispers"),
    SANCTUARY("Sanctuary", Icons.Rounded.Waves, Icons.Outlined.Waves, "tab_sanctuary"),
    VAULT("Vault", Icons.Rounded.Shield, Icons.Outlined.Shield, "tab_vault")
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        setContent {
            AppContent()
        }
    }
}

@Composable
fun AppContent() {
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
        HearthTheme(darkTheme = true) {
            AuthScreen(
                onAuthSuccess = {
                    currentUser = Firebase.auth.currentUser
                }
            )
        }
    } else {
        key(user.uid) {
            HearthAuthenticatedShell(
                currentUserId = user.uid,
                initialDisplayName = user.displayName ?: "Friend"
            )
        }
    }
}

@Composable
fun HearthAuthenticatedShell(
    currentUserId: String,
    initialDisplayName: String
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember { CredentialManager.create(context) }

    val viewModel: HearthViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                val repo = HearthRepository(db = db, crypto = HearthCrypto(app))
                HearthViewModel(
                    repository = repo,
                    currentUserId = currentUserId,
                    initialDisplayName = initialDisplayName
                )
            }
        }
    )

    val userSettings by viewModel.userSettings.collectAsStateWithLifecycle()
    val myProfile by viewModel.myProfile.collectAsStateWithLifecycle()
    val identityKey by viewModel.identityKey.collectAsStateWithLifecycle()
    val provisionError by viewModel.provisionError.collectAsStateWithLifecycle()
    val conversationsState by viewModel.conversationsState.collectAsStateWithLifecycle()
    val activeChat by viewModel.activeChat.collectAsStateWithLifecycle()
    val chatMessagesState by viewModel.chatMessagesState.collectAsStateWithLifecycle()
    val peerLookupBusy by viewModel.peerLookupBusy.collectAsStateWithLifecycle()
    val ambientState by viewModel.ambientState.collectAsStateWithLifecycle()
    val selectedRoomId by viewModel.selectedRoomId.collectAsStateWithLifecycle()
    val seatedRoomId by viewModel.seatedRoomId.collectAsStateWithLifecycle()
    val selectedActivity by viewModel.selectedActivity.collectAsStateWithLifecycle()
    val intentionDraft by viewModel.intentionDraft.collectAsStateWithLifecycle()
    val roomMembersState by viewModel.roomMembersState.collectAsStateWithLifecycle()
    val stickerGenState by viewModel.stickerGenState.collectAsStateWithLifecycle()

    val darkTheme = userSettings?.darkTheme ?: true
    var currentTab by remember { mutableStateOf(HearthTab.WHISPERS) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(viewModel) {
        viewModel.snackbarEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    HearthTheme(darkTheme = darkTheme) {
        val chat = activeChat
        if (chat != null) {
            ChatDetailScreen(
                session = chat,
                messagesState = chatMessagesState,
                ambientPlaying = ambientState.playing,
                activeScene = ambientState.activeScene,
                stickerGenState = stickerGenState,
                onBack = {
                    viewModel.resetStickerGen()
                    viewModel.closeConversation()
                },
                onSendMessage = { viewModel.sendMessage(it) },
                onSendWarmth = { viewModel.sendWarmthInChat() },
                onShareAmbient = { viewModel.shareAmbientInChat(it) },
                onApplyScene = { viewModel.ambientEngine.applyScene(it, autoPlay = true) },
                onGenerateAnimeSticker = { bmp, style -> viewModel.generateAnimeSticker(bmp, style) },
                onResetStickerGen = { viewModel.resetStickerGen() },
                onSendAnimeSticker = { bmp, caption, done -> viewModel.sendAnimeSticker(bmp, caption, done) },
                onSendQuickComfort = { label, note -> viewModel.sendQuickComfortSticker(label, note) },
                onDeleteMessage = { viewModel.deleteMessage(it) }
            )
        } else {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val useRail = maxWidth >= 600.dp

                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    bottomBar = {
                        if (!useRail) {
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surface,
                                windowInsets = WindowInsets.navigationBars,
                                tonalElevation = 2.dp
                            ) {
                                HearthTab.entries.forEach { tab ->
                                    val selected = currentTab == tab
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { currentTab = tab },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                contentDescription = tab.label
                                            )
                                        },
                                        label = { Text(tab.label) },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = MaterialTheme.colorScheme.primary,
                                            selectedTextColor = MaterialTheme.colorScheme.primary,
                                            indicatorColor = MaterialTheme.colorScheme.primaryContainer
                                        ),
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
                            .windowInsetsPadding(WindowInsets.statusBars)
                    ) {
                        if (useRail) {
                            NavigationRail(
                                containerColor = MaterialTheme.colorScheme.surface
                            ) {
                                HearthTab.entries.forEach { tab ->
                                    val selected = currentTab == tab
                                    NavigationRailItem(
                                        selected = selected,
                                        onClick = { currentTab = tab },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                contentDescription = tab.label
                                            )
                                        },
                                        label = { Text(tab.label) },
                                        modifier = Modifier.testTag(tab.testTag)
                                    )
                                }
                            }
                        }

                        Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                            AnimatedContent(
                                targetState = currentTab,
                                transitionSpec = { fadeIn() togetherWith fadeOut() },
                                label = "tab_content"
                            ) { tab ->
                                when (tab) {
                                    HearthTab.WHISPERS -> WhispersScreen(
                                        conversationsState = conversationsState,
                                        myProfile = myProfile,
                                        peerLookupBusy = peerLookupBusy,
                                        provisionError = provisionError,
                                        onRetryProvision = { viewModel.provisionIdentity() },
                                        onOpenConversation = { viewModel.openConversation(it) },
                                        onStartChatByCode = { code, done ->
                                            viewModel.startChatByFriendCode(code, done)
                                        },
                                        onStartChatByPhone = { phone, notFound, done ->
                                            viewModel.startChatByPhoneNumber(phone, notFound, done)
                                        },
                                        onUpdateFeeling = { mood, note, done ->
                                            viewModel.updateFeelingStatus(mood, note, done)
                                        },
                                        onOpenSanctuary = { currentTab = HearthTab.SANCTUARY }
                                    )

                                    HearthTab.SANCTUARY -> SanctuaryScreen(
                                        currentUserId = currentUserId,
                                        ambientState = ambientState,
                                        selectedRoomId = selectedRoomId,
                                        seatedRoomId = seatedRoomId,
                                        selectedActivity = selectedActivity,
                                        intentionDraft = intentionDraft,
                                        roomMembersState = roomMembersState,
                                        onTogglePlay = { viewModel.ambientEngine.togglePlay() },
                                        onSelectScene = { viewModel.ambientEngine.applyScene(it, autoPlay = true) },
                                        onUpdateLayer = { r, h, f, d, m ->
                                            viewModel.ambientEngine.updateLayer(r, h, f, d, m)
                                        },
                                        onSetSleepTimer = { viewModel.ambientEngine.setSleepTimer(it) },
                                        onSelectRoom = { viewModel.selectRoom(it) },
                                        onSelectActivity = { viewModel.updateActivity(it) },
                                        onIntentionChange = { viewModel.updateIntentionDraft(it) },
                                        onSitInRoom = { viewModel.sitInSelectedRoom(syncAudio = true) },
                                        onLeaveRoom = { viewModel.leaveCurrentRoom() },
                                        onSendWarmth = { viewModel.sendRoomWarmth(it) }
                                    )

                                    HearthTab.VAULT -> VaultScreen(
                                        userSettings = userSettings,
                                        myProfile = myProfile,
                                        identityKey = identityKey,
                                        darkTheme = darkTheme,
                                        onSavePreferences = { name, status, dark, scene ->
                                            viewModel.updatePreferences(name, status, dark, scene)
                                        },
                                        onUpdateAvatar = { bmp -> viewModel.updateAvatar(bmp) },
                                        onLinkPhone = { phone -> viewModel.linkPhoneNumber(phone) },
                                        onUnlinkPhone = { viewModel.unlinkPhoneNumber() },
                                        onToggleTheme = { viewModel.toggleTheme() },
                                        onRotateKey = { viewModel.rotateIdentityKey() },
                                        onSignOut = {
                                            signOutUser(
                                                credentialManager = credentialManager,
                                                scope = scope,
                                                onBeforeSignOut = { viewModel.cleanupBeforeSignOut() }
                                            )
                                        },
                                        onNotify = { msg ->
                                            scope.launch { snackbarHostState.showSnackbar(msg) }
                                        }
                                    )
                                }
                            }

                            // Floating ambient mini-player bar visible outside Sanctuary tab
                            if (currentTab != HearthTab.SANCTUARY) {
                                FloatingAmbientBar(
                                    ambientState = ambientState,
                                    onTogglePlay = { viewModel.ambientEngine.togglePlay() },
                                    onOpenSanctuary = { currentTab = HearthTab.SANCTUARY },
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .padding(bottom = 12.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
