package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberDrawerState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.auth.isFirebaseReady
import com.example.auth.signOutFromErp
import com.example.data.AccessStatus
import com.example.data.AiSettingsRepository
import com.example.data.ErpConstants
import com.example.data.ErpDestination
import com.example.data.ErpRepository
import com.example.ui.components.BadgeTone
import com.example.ui.components.GvplCard
import com.example.ui.components.StatusBadge
import com.example.ui.icons.GvplIcons
import com.example.ui.screens.AccountMasterScreen
import com.example.ui.screens.AiAssistantDialog
import com.example.ui.screens.AiSettingsScreen
import com.example.ui.screens.AuthSignInScreen
import com.example.ui.screens.ConfigurationScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.ItemMasterScreen
import com.example.ui.screens.OutsourceScreen
import com.example.ui.screens.PackingDispatchScreen
import com.example.ui.screens.PendingApprovalScreen
import com.example.ui.screens.ProductionScreen
import com.example.ui.screens.PurchaseScreen
import com.example.ui.screens.QrScannerDialog
import com.example.ui.screens.QualityNdtScreen
import com.example.ui.screens.StoreScreen
import com.example.ui.screens.UserMasterScreen
import com.example.ui.theme.CrispCardSurface
import com.example.ui.theme.DeepCharcoalInk
import com.example.ui.theme.GvplBlueBorder
import com.example.ui.theme.GvplBlueContainer
import com.example.ui.theme.GvplRoyalBlue
import com.example.ui.theme.MutedCrimson
import com.example.ui.theme.MutedSlateInk
import com.example.ui.theme.SlatePaperBg
import com.example.ui.theme.StructuralBorder
import com.example.ui.theme.TableHeaderSurface
import com.example.viewmodel.ErpViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import kotlinx.coroutines.launch

import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import com.example.auth.saveAndInitializeFirebaseJson

@Composable
fun ErpRootApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember { CredentialManager.create(context) }
    var firebaseReady by remember(context) { mutableStateOf(isFirebaseReady(context)) }

    if (!firebaseReady) {
        FirebaseSetupMissingScreen(
            onConfigured = { firebaseReady = isFirebaseReady(context) }
        )
        return
    }

    var currentUserUid by remember {
        mutableStateOf(
            try {
                Firebase.auth.currentUser?.uid
            } catch (_: Exception) {
                null
            }
        )
    }

    DisposableEffect(Unit) {
        val auth = try {
            Firebase.auth
        } catch (_: Exception) {
            null
        }
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            currentUserUid = firebaseAuth.currentUser?.uid
        }
        auth?.addAuthStateListener(listener)
        onDispose { auth?.removeAuthStateListener(listener) }
    }

    val uid = currentUserUid
    if (uid == null) {
        AuthSignInScreen(
            onSignedIn = {
                currentUserUid = try {
                    Firebase.auth.currentUser?.uid
                } catch (_: Exception) {
                    null
                }
            }
        )
    } else {
        key(uid) {
            val viewModel: ErpViewModel = viewModel(
                key = uid,
                factory = object : ViewModelProvider.Factory {
                    @Suppress("UNCHECKED_CAST")
                    override fun <T : ViewModel> create(modelClass: Class<T>): T {
                        return ErpViewModel(
                            repository = ErpRepository(context.applicationContext),
                            aiRepository = AiSettingsRepository(context.applicationContext)
                        ) as T
                    }
                }
            )
            AuthenticatedErpHost(
                viewModel = viewModel,
                onSignOut = {
                    signOutFromErp(context, credentialManager, scope) {
                        currentUserUid = null
                    }
                }
            )
        }
    }
}

@Composable
private fun FirebaseSetupMissingScreen(
    onConfigured: () -> Unit
) {
    val context = LocalContext.current
    var jsonInput by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SlatePaperBg)
            .safeDrawingPadding()
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        GvplCard(contentPadding = PaddingValues(20.dp)) {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = GvplBlueContainer,
                        border = BorderStroke(1.dp, GvplBlueBorder),
                        modifier = Modifier.size(48.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.gvpl_logo),
                            contentDescription = "GVPL Logo",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.padding(6.dp)
                        )
                    }
                    Column {
                        Text("GVPL Nexus ERP", style = MaterialTheme.typography.titleLarge, color = DeepCharcoalInk)
                        StatusBadge(label = "CONNECT FIREBASE", tone = BadgeTone.WARNING)
                    }
                }
                Text(
                    text = "This GitHub-built APK does not have app/google-services.json bundled yet. Paste your google-services.json below to connect immediately, or add GOOGLE_SERVICES_JSON in GitHub Actions Secrets.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MutedSlateInk
                )
                OutlinedTextField(
                    value = jsonInput,
                    onValueChange = {
                        jsonInput = it
                        errorText = null
                    },
                    label = { Text("Paste app/google-services.json") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("firebase_json_input"),
                    minLines = 4,
                    maxLines = 8,
                    shape = RoundedCornerShape(6.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = GvplRoyalBlue,
                        unfocusedBorderColor = StructuralBorder
                    )
                )
                if (errorText != null) {
                    Text(
                        text = errorText.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MutedCrimson
                    )
                }
                Button(
                    onClick = {
                        val res = saveAndInitializeFirebaseJson(context, jsonInput)
                        res.fold(
                            onSuccess = { onConfigured() },
                            onFailure = { errorText = "Invalid google-services.json: ${it.localizedMessage}" }
                        )
                    },
                    enabled = jsonInput.isNotBlank(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("firebase_connect_btn"),
                    shape = RoundedCornerShape(6.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = GvplRoyalBlue)
                ) {
                    Text("Connect Firebase & Continue")
                }
            }
        }
    }
}

@Composable
private fun AuthenticatedErpHost(
    viewModel: ErpViewModel,
    onSignOut: () -> Unit
) {
    val session by viewModel.session.collectAsStateWithLifecycle()

    when (session.status) {
        AccessStatus.LOADING -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(SlatePaperBg),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator(color = GvplRoyalBlue)
                    Text("Connecting to GVPL Nexus Cloud Workspace...", style = MaterialTheme.typography.bodyMedium, color = MutedSlateInk)
                }
            }
        }
        AccessStatus.PENDING_APPROVAL, AccessStatus.ERROR -> {
            PendingApprovalScreen(
                member = session.member,
                errorMessage = session.errorMessage,
                onRefresh = { viewModel.refreshSession() },
                onSignOut = onSignOut
            )
        }
        AccessStatus.AUTHORIZED -> {
            AdaptiveErpShell(
                viewModel = viewModel,
                onSignOut = onSignOut
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AdaptiveErpShell(
    viewModel: ErpViewModel,
    onSignOut: () -> Unit
) {
    val activeDestination by viewModel.activeDestination.collectAsStateWithLifecycle()
    val company by viewModel.companyInfo.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()
    val snackbarMsg by viewModel.snackbarMessage.collectAsStateWithLifecycle()
    val streamError by viewModel.streamError.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    var showQrScanner by remember { mutableStateOf(false) }
    var showAiAssistant by remember { mutableStateOf(false) }
    var qrLookupQuery by remember { mutableStateOf("") }
    var showFyDropdown by remember { mutableStateOf(false) }
    var desktopSidebarExpanded by remember { mutableStateOf(true) }

    // Hardware back navigation from sub-modules returns to Dashboard
    BackHandler(enabled = activeDestination != ErpDestination.DASHBOARD) {
        viewModel.navigateTo(ErpDestination.DASHBOARD)
    }

    LaunchedEffect(snackbarMsg) {
        if (!snackbarMsg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(snackbarMsg!!)
            viewModel.clearSnackbar()
        }
    }

    LaunchedEffect(streamError) {
        if (!streamError.isNullOrBlank()) {
            snackbarHostState.showSnackbar("Sync notice: $streamError")
        }
    }

    val navigateAndCloseDrawer: (ErpDestination) -> Unit = { dest ->
        viewModel.navigateTo(dest)
        scope.launch { if (drawerState.isOpen) drawerState.close() }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWideScreen = maxWidth >= 840.dp

        val mainScaffold: @Composable () -> Unit = {
            Scaffold(
                containerColor = SlatePaperBg,
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                topBar = {
                    Surface(
                        color = CrispCardSurface,
                        shadowElevation = 0.dp
                    ) {
                        Column {
                            TopAppBar(
                                colors = TopAppBarDefaults.topAppBarColors(
                                    containerColor = CrispCardSurface,
                                    titleContentColor = DeepCharcoalInk
                                ),
                                navigationIcon = {
                                    IconButton(
                                        onClick = {
                                            if (isWideScreen) {
                                                desktopSidebarExpanded = !desktopSidebarExpanded
                                            } else {
                                                scope.launch { drawerState.open() }
                                            }
                                        },
                                        modifier = Modifier.testTag("nav_drawer_toggle_btn")
                                    ) {
                                        Icon(
                                            imageVector = GvplIcons.MenuDrawer,
                                            contentDescription = "Open ERP navigation menu",
                                            tint = DeepCharcoalInk,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                },
                                title = {
                                    Column {
                                        Text(
                                            text = activeDestination.title,
                                            style = MaterialTheme.typography.titleLarge,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "GVPL Nexus ERP",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = GvplRoyalBlue
                                        )
                                    }
                                },
                                actions = {
                                    // Financial Year Switcher
                                    Box {
                                        Surface(
                                            modifier = Modifier
                                                .clickable { showFyDropdown = true }
                                                .testTag("fy_selector_btn"),
                                            shape = RoundedCornerShape(6.dp),
                                            color = TableHeaderSurface,
                                            border = BorderStroke(1.dp, StructuralBorder)
                                        ) {
                                            Text(
                                                text = "FY ${company.financialYear}",
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                                color = DeepCharcoalInk,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                                            )
                                        }
                                        DropdownMenu(
                                            expanded = showFyDropdown,
                                            onDismissRequest = { showFyDropdown = false },
                                            containerColor = CrispCardSurface
                                        ) {
                                            ErpConstants.FINANCIAL_YEARS.forEach { fy ->
                                                DropdownMenuItem(
                                                    text = { Text("FY $fy") },
                                                    onClick = {
                                                        showFyDropdown = false
                                                        viewModel.updateFinancialYear(fy)
                                                    }
                                                )
                                            }
                                        }
                                    }
                                    IconButton(
                                        onClick = { showQrScanner = true },
                                        modifier = Modifier.testTag("topbar_qr_btn")
                                    ) {
                                        Icon(
                                            imageVector = GvplIcons.QrScan,
                                            contentDescription = "Scan PRC QR code",
                                            tint = DeepCharcoalInk,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = { showAiAssistant = true },
                                        modifier = Modifier.testTag("topbar_ai_btn")
                                    ) {
                                        Icon(
                                            imageVector = GvplIcons.AiAssistant,
                                            contentDescription = "Open AI Operational Assistant",
                                            tint = GvplRoyalBlue,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            )
                            HorizontalDivider(color = StructuralBorder)
                        }
                    }
                },
                bottomBar = {
                    if (!isWideScreen) {
                        Column {
                            HorizontalDivider(color = StructuralBorder)
                            NavigationBar(
                                containerColor = CrispCardSurface,
                                windowInsets = WindowInsets.navigationBars,
                                tonalElevation = 0.dp
                            ) {
                                val bottomItems = listOf(
                                    Triple(ErpDestination.DASHBOARD, "Dashboard", GvplIcons.Dashboard),
                                    Triple(ErpDestination.STORE, "Store", GvplIcons.Store),
                                    Triple(ErpDestination.PRODUCTION, "Production", GvplIcons.Production),
                                    Triple(ErpDestination.QUALITY_NDT, "Quality", GvplIcons.QualityNdt)
                                )
                                bottomItems.forEach { (dest, label, icon) ->
                                    val selected = activeDestination == dest
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { viewModel.navigateTo(dest) },
                                        modifier = Modifier.testTag("bottom_nav_${dest.name.lowercase()}"),
                                        icon = {
                                            Icon(icon, contentDescription = label, modifier = Modifier.size(20.dp))
                                        },
                                        label = {
                                            Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = GvplRoyalBlue,
                                            selectedTextColor = GvplRoyalBlue,
                                            indicatorColor = GvplBlueContainer,
                                            unselectedIconColor = MutedSlateInk,
                                            unselectedTextColor = MutedSlateInk
                                        )
                                    )
                                }
                                NavigationBarItem(
                                    selected = activeDestination !in listOf(
                                        ErpDestination.DASHBOARD,
                                        ErpDestination.STORE,
                                        ErpDestination.PRODUCTION,
                                        ErpDestination.QUALITY_NDT
                                    ),
                                    onClick = { scope.launch { drawerState.open() } },
                                    modifier = Modifier.testTag("bottom_nav_more"),
                                    icon = {
                                        Icon(GvplIcons.MoreGrid, contentDescription = "More modules", modifier = Modifier.size(20.dp))
                                    },
                                    label = {
                                        Text("More", style = MaterialTheme.typography.labelSmall)
                                    },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = GvplRoyalBlue,
                                        selectedTextColor = GvplRoyalBlue,
                                        indicatorColor = GvplBlueContainer,
                                        unselectedIconColor = MutedSlateInk,
                                        unselectedTextColor = MutedSlateInk
                                    )
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    when (activeDestination) {
                        ErpDestination.DASHBOARD -> DashboardScreen(
                            viewModel = viewModel,
                            onOpenAiAssistant = { showAiAssistant = true },
                            onOpenQrScanner = { showQrScanner = true }
                        )
                        ErpDestination.CONFIGURATION -> ConfigurationScreen(viewModel)
                        ErpDestination.ACCOUNT_MASTER -> AccountMasterScreen(viewModel)
                        ErpDestination.ITEM_MASTER -> ItemMasterScreen(viewModel)
                        ErpDestination.USER_MASTER -> UserMasterScreen(viewModel)
                        ErpDestination.PURCHASE -> PurchaseScreen(viewModel)
                        ErpDestination.STORE -> StoreScreen(viewModel, onOpenQrScanner = { showQrScanner = true })
                        ErpDestination.PRODUCTION -> ProductionScreen(
                            viewModel = viewModel,
                            initialQrQuery = qrLookupQuery,
                            onClearQrQuery = { qrLookupQuery = "" },
                            onOpenQrScanner = { showQrScanner = true }
                        )
                        ErpDestination.OUTSOURCE -> OutsourceScreen(viewModel)
                        ErpDestination.QUALITY_NDT -> QualityNdtScreen(viewModel)
                        ErpDestination.PACKING_DISPATCH -> PackingDispatchScreen(viewModel)
                        ErpDestination.AI_SETTINGS -> AiSettingsScreen(
                            viewModel = viewModel,
                            onOpenAiAssistant = { showAiAssistant = true }
                        )
                    }
                }
            }
        }

        if (isWideScreen) {
            Row(modifier = Modifier.fillMaxSize()) {
                if (desktopSidebarExpanded) {
                    ErpSidebarContent(
                        activeDestination = activeDestination,
                        userName = session.member?.displayName ?: "GVPL Staff",
                        userRole = session.member?.role ?: "staff",
                        onSelect = navigateAndCloseDrawer,
                        onSignOut = onSignOut,
                        modifier = Modifier
                            .width(264.dp)
                            .fillMaxHeight()
                    )
                    VerticalDivider(color = StructuralBorder)
                }
                Box(modifier = Modifier.weight(1f)) {
                    mainScaffold()
                }
            }
        } else {
            ModalNavigationDrawer(
                drawerState = drawerState,
                drawerContent = {
                    ModalDrawerSheet(
                        drawerContainerColor = CrispCardSurface,
                        modifier = Modifier.width(292.dp)
                    ) {
                        ErpSidebarContent(
                            activeDestination = activeDestination,
                            userName = session.member?.displayName ?: "GVPL Staff",
                            userRole = session.member?.role ?: "staff",
                            onSelect = navigateAndCloseDrawer,
                            onSignOut = onSignOut,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            ) {
                mainScaffold()
            }
        }
    }

    if (showQrScanner) {
        QrScannerDialog(
            onCodeResolved = { code ->
                showQrScanner = false
                qrLookupQuery = code
                viewModel.navigateTo(ErpDestination.PRODUCTION)
                viewModel.showMessage("Resolved code: $code")
            },
            onDismiss = { showQrScanner = false }
        )
    }

    if (showAiAssistant) {
        AiAssistantDialog(
            viewModel = viewModel,
            onOpenSettings = { viewModel.navigateTo(ErpDestination.AI_SETTINGS) },
            onDismiss = { showAiAssistant = false }
        )
    }
}

@Composable
private fun ErpSidebarContent(
    activeDestination: ErpDestination,
    userName: String,
    userRole: String,
    onSelect: (ErpDestination) -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .background(CrispCardSurface)
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = GvplBlueContainer,
                border = BorderStroke(1.dp, GvplBlueBorder),
                modifier = Modifier.size(44.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.gvpl_logo),
                    contentDescription = "GVPL Logo",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.padding(6.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("GVPL Nexus ERP", style = MaterialTheme.typography.titleMedium, color = DeepCharcoalInk)
                Text("Ghanshyam Valves Pvt Ltd", style = MaterialTheme.typography.labelSmall, color = GvplRoyalBlue, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        HorizontalDivider(color = StructuralBorder)
        Spacer(Modifier.height(6.dp))

        val grouped = ErpDestination.entries.groupBy { it.group }
        grouped.forEach { (groupTitle, destinations) ->
            Text(
                text = groupTitle.uppercase(),
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MutedSlateInk,
                modifier = Modifier.padding(start = 8.dp, top = 8.dp, bottom = 4.dp)
            )
            destinations.forEach { dest ->
                val selected = dest == activeDestination
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 44.dp)
                        .clickable { onSelect(dest) }
                        .testTag("drawer_nav_${dest.name.lowercase()}"),
                    shape = RoundedCornerShape(6.dp),
                    color = if (selected) GvplBlueContainer else Color.Transparent,
                    border = if (selected) BorderStroke(1.dp, GvplBlueBorder) else null
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = iconForDestination(dest),
                            contentDescription = null,
                            tint = if (selected) GvplRoyalBlue else MutedSlateInk,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = dest.title,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                            ),
                            color = if (selected) GvplRoyalBlue else DeepCharcoalInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        HorizontalDivider(color = StructuralBorder)
        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(userName, style = MaterialTheme.typography.labelMedium, color = DeepCharcoalInk, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("Role: ${userRole.uppercase()}", style = MaterialTheme.typography.labelSmall, color = MutedSlateInk)
            }
            IconButton(
                onClick = onSignOut,
                modifier = Modifier.testTag("drawer_sign_out_btn")
            ) {
                Icon(GvplIcons.SignOut, contentDescription = "Sign out", tint = MutedCrimson, modifier = Modifier.size(18.dp))
            }
        }
    }
}

private fun iconForDestination(dest: ErpDestination): ImageVector = when (dest) {
    ErpDestination.DASHBOARD -> GvplIcons.Dashboard
    ErpDestination.CONFIGURATION -> GvplIcons.Configuration
    ErpDestination.ACCOUNT_MASTER -> GvplIcons.Accounts
    ErpDestination.ITEM_MASTER -> GvplIcons.ItemMaster
    ErpDestination.USER_MASTER -> GvplIcons.UserMaster
    ErpDestination.PURCHASE -> GvplIcons.Purchase
    ErpDestination.STORE -> GvplIcons.Store
    ErpDestination.PRODUCTION -> GvplIcons.Production
    ErpDestination.OUTSOURCE -> GvplIcons.Outsource
    ErpDestination.QUALITY_NDT -> GvplIcons.QualityNdt
    ErpDestination.PACKING_DISPATCH -> GvplIcons.PackingDispatch
    ErpDestination.AI_SETTINGS -> GvplIcons.AiAssistant
}
