package it.atm.app.ui.home

import androidx.browser.customtabs.CustomTabsIntent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ConfirmationNumber
import androidx.compose.material.icons.outlined.DirectionsBus
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.SaveAlt
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ConfirmationNumber
import androidx.compose.material.icons.rounded.DirectionsBus
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHostState
import it.atm.app.ui.theme.AtmTheme
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.material3.SnackbarVisuals
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import it.atm.app.data.remote.rest.Ticket
import it.atm.app.ui.home.tab.AccountTab
import it.atm.app.ui.home.tab.AccountSwitcherPage
import it.atm.app.ui.home.tab.SubscriptionsTab
import it.atm.app.ui.home.tab.TicketsTab
import it.atm.app.ui.login.LoginViewModel
import it.atm.app.ui.qrcode.SubscriptionPage
import it.atm.app.ui.qrcode.QrCodeViewModel
import it.atm.app.ui.ticket.TicketQrScreen
import it.atm.app.ui.ticket.TicketQrViewModel
import it.atm.app.auth.AccountManager
import androidx.core.net.toUri

private const val BUY_TICKETS_URL = "https://giromilano.atm.it/#!/shopping"

@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    isOffline: Boolean,
    onLogout: () -> Unit
) {
    val subscriptions by viewModel.subscriptions.collectAsState()
    val tickets by viewModel.tickets.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    val isTicketsLoading by viewModel.isTicketsLoading.collectAsState()
    val snackbarMessage by viewModel.snackbar.collectAsState()
    val profile by viewModel.profile.collectAsState()
    val isProfileSyncing by viewModel.isProfileSyncing.collectAsState()
    val isProfileUpdating by viewModel.isProfileUpdating.collectAsState()
    val accounts by viewModel.accounts.collectAsState()
    val activeAccountId by viewModel.activeAccountId.collectAsState()
    val loggedOut by viewModel.loggedOut.collectAsState()
    val openPassOnNfc by viewModel.openPassOnNfc.collectAsState()
    val artwork by viewModel.artwork.collectAsState()
    val isImportingArtwork by viewModel.isImportingArtwork.collectAsState()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var showAddAccountSheet by remember { mutableStateOf(false) }
    val addAccountReady by viewModel.addAccountReady.collectAsState()
    var showAccountSwitcher by remember { mutableStateOf(false) }
    var showTransferConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(addAccountReady) {
        if (addAccountReady) showAddAccountSheet = true
    }
    var showQrForIndex by remember { mutableStateOf<Int?>(null) }
    var showTicketDetail by remember { mutableStateOf<Ticket?>(null) }

    val exportFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        uri?.let { viewModel.exportSession(context, it) }
    }

    val artworkPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? -> uri?.let(viewModel::importArtwork) }

    LaunchedEffect(snackbarMessage) {
        snackbarMessage?.let { msg ->
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(HomeSnackbarVisuals(msg.text, msg.isError))
            viewModel.clearSnackbar()
        }
    }

    LaunchedEffect(loggedOut) {
        if (loggedOut) onLogout()
    }

    var bottomBarPadding by remember { mutableStateOf(0.dp) }

    Box {
        Scaffold(
            bottomBar = {
                NavigationBar {
                    NavigationBarItem(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        icon = {
                            Icon(
                                if (selectedTab == 0) Icons.Rounded.ConfirmationNumber
                                else Icons.Outlined.ConfirmationNumber,
                                contentDescription = null
                            )
                        },
                        label = { Text("Subscriptions") }
                    )
                    NavigationBarItem(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        icon = {
                            Icon(
                                if (selectedTab == 1) Icons.Rounded.DirectionsBus
                                else Icons.Outlined.DirectionsBus,
                                contentDescription = null
                            )
                        },
                        label = { Text("Tickets") }
                    )
                    NavigationBarItem(
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        icon = {
                            Icon(
                                if (selectedTab == 2) Icons.Rounded.Person
                                else Icons.Outlined.Person,
                                contentDescription = null
                            )
                        },
                        label = { Text("Account") }
                    )
                }
            },
            floatingActionButton = {
                when (selectedTab) {
                    0 -> ExtendedFloatingActionButton(
                        onClick = { if (!isOffline) showTransferConfirm = true },
                        icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                        text = { Text("Add Subscription") },
                        shape = MaterialTheme.shapes.extraLarge,
                        containerColor = if (isOffline) MaterialTheme.colorScheme.surfaceContainerHighest
                            else MaterialTheme.colorScheme.primaryContainer,
                        contentColor = if (isOffline) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                            else MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    1 -> ExtendedFloatingActionButton(
                        onClick = { if (!isOffline) {
                            CustomTabsIntent.Builder().build()
                                .launchUrl(context, BUY_TICKETS_URL.toUri())
                        } },
                        icon = { Icon(Icons.Outlined.ShoppingCart, contentDescription = null) },
                        text = { Text("Buy Tickets") },
                        shape = MaterialTheme.shapes.extraLarge,
                        containerColor = if (isOffline) MaterialTheme.colorScheme.surfaceContainerHighest
                            else MaterialTheme.colorScheme.primaryContainer,
                        contentColor = if (isOffline) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                            else MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    2 -> ExtendedFloatingActionButton(
                        onClick = { exportFilePicker.launch("atm_session.json") },
                        icon = { Icon(Icons.Outlined.SaveAlt, contentDescription = null) },
                        text = { Text("Export Session") },
                        shape = MaterialTheme.shapes.extraLarge
                    )
                }
            }
        ) { paddingValues ->
            bottomBarPadding = paddingValues.calculateBottomPadding()
            when (selectedTab) {
                0 -> SubscriptionsTab(
                    subscriptions = subscriptions,
                    isLoading = isLoading,
                    isOffline = isOffline,
                    onRefresh = { viewModel.refresh() },
                    onSubscriptionClick = { index -> showQrForIndex = index },
                    modifier = Modifier.padding(paddingValues)
                )
                1 -> TicketsTab(
                    tickets = tickets,
                    isLoading = isTicketsLoading,
                    isOffline = isOffline,
                    onRefresh = { viewModel.refreshTickets() },
                    onTicketClick = { ticket -> showTicketDetail = ticket },
                    modifier = Modifier.padding(paddingValues)
                )
                2 -> AccountTab(
                    profile = profile,
                    isSyncing = isProfileSyncing,
                    isUpdating = isProfileUpdating,
                    accounts = accounts,
                    activeAccountId = activeAccountId,
                    isOffline = isOffline,
                    onUpdateProfile = { updated -> viewModel.updateProfile(updated) },
                    onLogout = { accountId -> viewModel.removeAccount(accountId) },
                    onSwitchAccount = { accountId -> viewModel.switchAccount(accountId) },
                    onAddAccount = { viewModel.prepareAddAccount() },
                    onShowAccountSwitcher = { showAccountSwitcher = true },
                    onRefresh = { viewModel.refreshProfile() },
                    openPassOnNfc = openPassOnNfc,
                    onOpenPassOnNfcChange = viewModel::setOpenPassOnNfc,
                    hasArtwork = artwork.fileCount > 0,
                    isImportingArtwork = isImportingArtwork,
                    // File managers disagree on the type of APK bundles, so any file can be picked.
                    onImportArtwork = { artworkPicker.launch(arrayOf("*/*")) },
                    onRemoveArtwork = viewModel::removeArtwork,
                    modifier = Modifier.padding(paddingValues)
                )
            }
        }

        HomeSnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 16.dp, vertical = bottomBarPadding)
        )
    }

    if (showAddAccountSheet) {
        val addAccountLoginViewModel: LoginViewModel = hiltViewModel(key = "add_account_${viewModel.addAccountKey}")
        val addAccountUiState by addAccountLoginViewModel.uiState.collectAsState()

        LaunchedEffect(addAccountUiState.isAuthenticated) {
            if (addAccountUiState.isAuthenticated) {
                showAddAccountSheet = false
                showAccountSwitcher = false
                viewModel.addNewAccountCompleted()
            }
        }

        LaunchedEffect(addAccountUiState.error) {
            addAccountUiState.error?.let { error ->
                addAccountLoginViewModel.clearError()
                viewModel.showSnackbar(error)
            }
        }

        var addAccountEmail by remember { mutableStateOf("") }
        var addAccountPassword by remember { mutableStateOf("") }

        val addAccountFilePicker = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.OpenDocument()
        ) { uri: Uri? ->
            uri?.let {
                try {
                    val json = context.contentResolver.openInputStream(it)
                        ?.bufferedReader()?.use { r -> r.readText() }
                    if (json != null) addAccountLoginViewModel.importSession(json)
                    else addAccountLoginViewModel.reportError("Could not open the selected file")
                } catch (e: Exception) {
                    addAccountLoginViewModel.reportError("Could not read the selected file: ${e.message}")
                }
            }
        }

        AlertDialog(
            onDismissRequest = {
                if (!addAccountUiState.isLoading) {
                    showAddAccountSheet = false
                    viewModel.cancelAddAccount()
                }
            },
            title = {
                Text(
                    text = "Add account",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                if (addAccountUiState.isLoading) {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        OutlinedTextField(
                            value = addAccountEmail,
                            onValueChange = { addAccountEmail = it },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            label = { Text("Email") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email)
                        )

                        OutlinedTextField(
                            value = addAccountPassword,
                            onValueChange = { addAccountPassword = it },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            label = { Text("Password") },
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
                        )

                        Button(
                            onClick = {
                                addAccountLoginViewModel.clearError()
                                addAccountLoginViewModel.login(addAccountEmail, addAccountPassword)
                            },
                            modifier = Modifier.fillMaxWidth().height(56.dp),
                            enabled = addAccountEmail.isNotBlank() && addAccountPassword.isNotBlank(),
                            shape = MaterialTheme.shapes.large
                        ) {
                            Icon(Icons.Outlined.Person, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Log in")
                        }

                        OutlinedButton(
                            onClick = {
                                addAccountLoginViewModel.clearError()
                                addAccountFilePicker.launch(arrayOf("application/json", "*/*"))
                            },
                            modifier = Modifier.fillMaxWidth().height(56.dp),
                            shape = MaterialTheme.shapes.large
                        ) {
                            Icon(Icons.Outlined.SaveAlt, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Import session")
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(
                    onClick = {
                        showAddAccountSheet = false
                        viewModel.cancelAddAccount()
                    },
                    enabled = !addAccountUiState.isLoading
                ) { Text("Cancel") }
            }
        )
    }

    if (showTransferConfirm) {
        AlertDialog(
            onDismissRequest = { showTransferConfirm = false },
            title = {
                Text(
                    text = "Move subscription to this phone?",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    "Your digital pass is bound to one device. Continuing moves it off any other " +
                        "phone using this account, and that phone will stop showing the pass.\n\n" +
                        "If you share the pass, import the session exported from the phone that " +
                        "already has it instead."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showTransferConfirm = false
                        viewModel.transferSubscriptions()
                    }
                ) { Text("Move here") }
            },
            dismissButton = {
                TextButton(onClick = { showTransferConfirm = false }) { Text("Cancel") }
            }
        )
    }

    showQrForIndex?.let { index ->
        val qrViewModel: QrCodeViewModel = hiltViewModel(key = "qr_$index")
        DisposableEffect(index) {
            qrViewModel.loadSubscription(index)
            onDispose { qrViewModel.stop() }
        }
        SubscriptionPage(
            viewModel = qrViewModel,
            onDismiss = { showQrForIndex = null }
        )
    }

    showTicketDetail?.let { ticket ->
        val ticketQrViewModel: TicketQrViewModel = hiltViewModel(key = "ticket_qr_${ticket.ticketId}")
        DisposableEffect(ticket.ticketId) {
            ticketQrViewModel.loadTicket(ticket)
            onDispose { ticketQrViewModel.stop() }
        }
        TicketQrScreen(
            viewModel = ticketQrViewModel,
            onDismiss = {
                showTicketDetail = null
                viewModel.refreshTickets()
            }
        )
    }

    if (showAccountSwitcher) {
        val switcherActiveId = if (activeAccountId == AccountManager.PENDING_ACCOUNT_ID)
            viewModel.previousAccountId else activeAccountId
        AccountSwitcherPage(
            accounts = accounts.filter { it.id != AccountManager.PENDING_ACCOUNT_ID },
            activeAccountId = switcherActiveId,
            isOffline = isOffline,
            onDismiss = { showAccountSwitcher = false },
            onLogout = { id -> showAccountSwitcher = false; viewModel.removeAccount(id) },
            onSwitchAccount = { id -> showAccountSwitcher = false; viewModel.switchAccount(id) },
            onAddAccount = { viewModel.prepareAddAccount() }
        )
    }
}

private class HomeSnackbarVisuals(
    override val message: String,
    val isError: Boolean
) : SnackbarVisuals {
    override val actionLabel: String? = null
    override val withDismissAction = false
    override val duration = SnackbarDuration.Short
}

/** Colours come from each snackbar's own visuals, so they hold while it animates out. */
@Composable
private fun HomeSnackbarHost(hostState: SnackbarHostState, modifier: Modifier = Modifier) {
    SnackbarHost(hostState, modifier) { data ->
        val isError = (data.visuals as? HomeSnackbarVisuals)?.isError != false
        Snackbar(
            snackbarData = data,
            shape = MaterialTheme.shapes.medium,
            containerColor = if (isError) MaterialTheme.colorScheme.errorContainer
                else MaterialTheme.colorScheme.primaryContainer,
            contentColor = if (isError) MaterialTheme.colorScheme.onErrorContainer
                else MaterialTheme.colorScheme.onPrimaryContainer
        )
    }
}

@Composable
private fun SnackbarPreview(text: String, isError: Boolean) {
    val hostState = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { hostState.showSnackbar(HomeSnackbarVisuals(text, isError)) }
    AtmTheme(dynamicColor = false) { HomeSnackbarHost(hostState) }
}

@Preview
@Composable
private fun SuccessSnackbarPreview() = SnackbarPreview("Official artwork imported", isError = false)

@Preview
@Composable
private fun ErrorSnackbarPreview() =
    SnackbarPreview("No official artwork found in that file", isError = true)
