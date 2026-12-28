package com.example.ui.navigation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ChildCare
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ChildCare
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.HealthAndSafety
import androidx.compose.material.icons.outlined.MarkEmailRead
import androidx.compose.material.icons.outlined.MarkEmailUnread
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.model.AiAssistantScope
import com.example.model.UiState
import com.example.model.UserRole
import com.example.ui.ai.AiAssistantScreen
import com.example.ui.children.ChildrenDashboardScreen
import com.example.ui.placeholders.MedicalRecordsScreen
import com.example.ui.share.ShareTabScreen
import com.example.ui.theme.VerifiedGreen
import com.example.ui.theme.WarningAmber
import com.example.viewmodel.AiAssistantViewModel
import com.example.viewmodel.ChildrenViewModel
import com.example.viewmodel.ShareViewModel

enum class PediVaultTab(
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
) {
    CHILDREN(
        labelRes = R.string.nav_children,
        selectedIcon = Icons.Filled.ChildCare,
        unselectedIcon = Icons.Outlined.ChildCare,
        testTag = "nav_tab_children",
    ),
    RECORDS(
        labelRes = R.string.nav_records,
        selectedIcon = Icons.Filled.Description,
        unselectedIcon = Icons.Outlined.Description,
        testTag = "nav_tab_records",
    ),
    SHARE(
        labelRes = R.string.nav_share,
        selectedIcon = Icons.Filled.QrCode2,
        unselectedIcon = Icons.Outlined.QrCode2,
        testTag = "nav_tab_share",
    ),
    AI_ASSISTANT(
        labelRes = R.string.nav_ai,
        selectedIcon = Icons.Filled.AutoAwesome,
        unselectedIcon = Icons.Outlined.AutoAwesome,
        testTag = "nav_tab_ai",
    ),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScaffold(
    currentUserId: String,
    childrenViewModel: ChildrenViewModel,
    shareViewModel: ShareViewModel,
    aiAssistantViewModel: AiAssistantViewModel,
    fallbackRole: UserRole,
    isEmailVerified: Boolean,
    onOpenVerificationStatus: () -> Unit,
    onSecureLogout: () -> Unit,
) {
    var selectedTab by rememberSaveable { mutableStateOf(PediVaultTab.CHILDREN) }
    var showAddChildSheet by rememberSaveable { mutableStateOf(false) }
    var showLogoutDialog by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    val childrenState by childrenViewModel.childrenState.collectAsStateWithLifecycle()
    val actionState by childrenViewModel.actionState.collectAsStateWithLifecycle()
    val userProfile by childrenViewModel.userProfile.collectAsStateWithLifecycle()
    val shareUiState by shareViewModel.uiState.collectAsStateWithLifecycle()
    val aiUiState by aiAssistantViewModel.uiState.collectAsStateWithLifecycle()
    val effectiveRole = userProfile?.parsedRole ?: fallbackRole
    val ownedChildren = (childrenState as? UiState.Success)?.data.orEmpty()
    val activeAiScope = if (effectiveRole == UserRole.VIEWER || shareUiState.isDoctorViewSelected) {
        AiAssistantScope.DOCTOR_VIEWER
    } else {
        AiAssistantScope.PARENT
    }

    LaunchedEffect(
        activeAiScope,
        currentUserId,
        ownedChildren,
        shareUiState.activeDoctorView,
        shareUiState.doctorSessionEndReason,
    ) {
        aiAssistantViewModel.syncContext(
            scope = activeAiScope,
            parentId = currentUserId,
            children = ownedChildren,
            doctorView = shareUiState.activeDoctorView,
            doctorSessionEndReason = shareUiState.doctorSessionEndReason,
        )
    }

    LaunchedEffect(actionState.statusMessage) {
        actionState.statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            childrenViewModel.clearStatusMessage()
        }
    }

    if (showLogoutDialog) {
        AlertDialog(
            onDismissRequest = { showLogoutDialog = false },
            title = { Text(stringResource(R.string.action_sign_out)) },
            text = { Text("Are you sure you want to close your secure PediVault session?") },
            confirmButton = {
                Button(
                    onClick = {
                        showLogoutDialog = false
                        onSecureLogout()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("confirm_logout_button"),
                ) {
                    Text(stringResource(R.string.action_sign_out))
                }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= 600.dp

        Scaffold(
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        titleContentColor = MaterialTheme.colorScheme.onBackground,
                    ),
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.HealthAndSafety,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(24.dp),
                            )
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.titleLarge,
                            )
                            Surface(
                                shape = RoundedCornerShape(100.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer,
                            ) {
                                Text(
                                    text = if (effectiveRole == UserRole.PARENT) "Parent" else "Viewer",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = onOpenVerificationStatus,
                            modifier = Modifier.testTag("topbar_verification_status_button"),
                        ) {
                            Icon(
                                imageVector = if (isEmailVerified) {
                                    Icons.Outlined.MarkEmailRead
                                } else {
                                    Icons.Outlined.MarkEmailUnread
                                },
                                contentDescription = stringResource(R.string.cd_account_status),
                                tint = if (isEmailVerified) VerifiedGreen else WarningAmber,
                            )
                        }
                        IconButton(
                            onClick = { showLogoutDialog = true },
                            modifier = Modifier.testTag("topbar_logout_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Logout,
                                contentDescription = stringResource(R.string.cd_logout),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                )
            },
            snackbarHost = { SnackbarHost(snackbarHostState) },
            floatingActionButton = {
                if (selectedTab == PediVaultTab.CHILDREN && effectiveRole == UserRole.PARENT) {
                    ExtendedFloatingActionButton(
                        onClick = {
                            childrenViewModel.clearFieldErrors()
                            showAddChildSheet = true
                        },
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                        text = { Text(stringResource(R.string.children_add)) },
                        modifier = Modifier.testTag("fab_add_child"),
                    )
                }
            },
            bottomBar = {
                if (!useNavigationRail) {
                    NavigationBar(
                        windowInsets = WindowInsets.navigationBars,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    ) {
                        PediVaultTab.entries.forEach { tab ->
                            val selected = tab == selectedTab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { selectedTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes),
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                modifier = Modifier.testTag(tab.testTag),
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (useNavigationRail) {
                    NavigationRail(
                        modifier = Modifier.fillMaxHeight(),
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    ) {
                        Spacer(Modifier.weight(0.2f))
                        PediVaultTab.entries.forEach { tab ->
                            val selected = tab == selectedTab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { selectedTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes),
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                modifier = Modifier.testTag(tab.testTag),
                            )
                        }
                        Spacer(Modifier.weight(1f))
                    }
                    Spacer(Modifier.width(4.dp))
                }

                Column(modifier = Modifier.weight(1f)) {
                    when (selectedTab) {
                        PediVaultTab.CHILDREN -> ChildrenDashboardScreen(
                            childrenState = childrenState,
                            actionState = actionState,
                            userRole = effectiveRole,
                            showAddSheet = showAddChildSheet,
                            onOpenAddSheet = {
                                childrenViewModel.clearFieldErrors()
                                showAddChildSheet = true
                            },
                            onCloseSheet = { showAddChildSheet = false },
                            onSaveChild = { editingId, input, onSuccess ->
                                childrenViewModel.saveChild(
                                    editingChildId = editingId,
                                    input = input,
                                    fallbackRole = effectiveRole,
                                    onSuccess = onSuccess,
                                )
                            },
                            onDeleteChild = { childId -> childrenViewModel.deleteChild(childId) },
                            onAskAiForChild = { childId ->
                                shareViewModel.setDoctorViewVisible(false)
                                if (!childId.isNullOrBlank()) {
                                    aiAssistantViewModel.selectParentChild(childId)
                                }
                                selectedTab = PediVaultTab.AI_ASSISTANT
                            },
                            onClearFieldErrors = { childrenViewModel.clearFieldErrors() },
                        )

                        PediVaultTab.RECORDS -> MedicalRecordsScreen()
                        PediVaultTab.SHARE -> ShareTabScreen(
                            shareViewModel = shareViewModel,
                            children = ownedChildren,
                            userRole = effectiveRole,
                            onAskAiFromDoctorView = {
                                selectedTab = PediVaultTab.AI_ASSISTANT
                            },
                        )
                        PediVaultTab.AI_ASSISTANT -> AiAssistantScreen(
                            uiState = aiUiState,
                            parentChildren = ownedChildren,
                            activeDoctorView = shareUiState.activeDoctorView,
                            doctorRemainingSeconds = shareUiState.doctorRemainingSeconds,
                            onSelectParentChild = aiAssistantViewModel::selectParentChild,
                            onPromptInputChange = aiAssistantViewModel::updatePromptInput,
                            onSendPrompt = { override ->
                                aiAssistantViewModel.sendPrompt(
                                    promptOverride = override,
                                    parentChildren = ownedChildren,
                                    doctorView = shareUiState.activeDoctorView,
                                )
                            },
                            onClearChat = aiAssistantViewModel::clearChat,
                            onNavigateToShare = { selectedTab = PediVaultTab.SHARE },
                        )
                    }
                }
            }
        }
    }
}
