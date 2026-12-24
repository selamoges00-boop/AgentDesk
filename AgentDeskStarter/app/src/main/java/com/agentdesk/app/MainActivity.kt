package com.agentdesk.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

import androidx.compose.material3.ExperimentalMaterial3Api

import kotlinx.coroutines.launch

private val Ink = Color(0xFF17233B)
private val Blue = Color(0xFF315CE8)
private val Pale = Color(0xFFF4F6FB)
private const val AGENT_PORTAL = "https://agentsystem.admindigi.com/login"
private const val PREFS = "agentdesk_local_accounts"
private const val ITERATIONS = 120_000

private data class AgentProfile(val username: String)
private enum class AuthMode { SIGN_IN, CREATE }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { AgentDeskApp(this) } }
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun AgentDeskApp(context: Context) {
    val scope = rememberCoroutineScope()
    val profiles = remember { mutableStateListOf<AgentProfile>().apply { addAll(loadProfiles(context)) } }
    var activeAgent by remember { mutableStateOf<String?>(null) }
    var adminPreview by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf("Overview") }
    var mode by remember { mutableStateOf(AuthMode.SIGN_IN) }
    var notice by remember { mutableStateOf("Sign in to an AgentDesk account, or open the existing agent portal.") }

    Surface(color = Pale, modifier = Modifier.fillMaxSize()) {
        if (adminPreview) {
            AdminDashboardPreview(onBack = { adminPreview = false })
        } else if (activeAgent == null) {
            AuthScreen(
                profiles = profiles,
                mode = mode,
                notice = notice,
                onAdminPreview = { adminPreview = true },
                onModeChange = { mode = it; notice = "" },
                onPortal = {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(AGENT_PORTAL)))
                    notice = "The official portal opened in your browser. Portal login does not connect this app to its private services."
                },
                onAuth = { username, phone, email, password ->
                    val name = username.trim()

                    scope.launch {
                        try {
                            if (mode == AuthMode.CREATE) {
                                if (name.length < 3 || password.length < 8) {
                                    notice = "Username must be at least 3 characters and password at least 8 characters."
                                } else if (phone.isBlank() || !email.contains("@")) {
                                    notice = "Enter a valid phone number and email address."
                                } else {
                                    val response = ApiClient.api.register(
                                        RegisterRequest(name, phone.trim(), email.trim(), password)
                                    )

                                    notice = if (response.isSuccessful) {
                                        "Registration submitted. Email verification and admin approval are required."
                                    } else {
                                        response.errorBody()?.string() ?: "Registration failed. Please try again."
                                    }
                                }
                            } else {
                                val response = ApiClient.api.login(
                                    LoginRequest(name, password)
                                )

                                if (response.isSuccessful) {
                                    activeAgent = name
                                    notice = ""
                                } else {
                                    notice = response.errorBody()?.string()
                                        ?: "Login failed. Check your details and account status."
                                }
                            }
                        } catch (e: Exception) {
                            notice = "Connection error: ${e.message ?: "Please try again."}"
                        }
                    }
                }
            )
        } else {
            Scaffold(
                containerColor = Pale,
                topBar = {
                    TopAppBar(
                        title = { Column {
                            Text("AgentDesk", fontWeight = FontWeight.Bold)
                            Text("AgentDesk account: $activeAgent", fontSize = 12.sp, color = Color.Gray)
                        } },
                        actions = { IconButton(onClick = { activeAgent = null; mode = AuthMode.SIGN_IN; selected = "Overview" }) { Icon(Icons.Default.SwitchAccount, contentDescription = "Switch agent") } },
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.White)
                    )
                },
                bottomBar = {
                    NavigationBar(containerColor = Color.White) {
                        listOf("Overview", "Player", "Wallet", "Settings").forEach { item ->
                            val icon = when (item) {
                                "Overview" -> Icons.Default.Dashboard
                                "Player" -> Icons.Default.PersonSearch
                                "Wallet" -> Icons.Default.AccountBalanceWallet
                                else -> Icons.Default.Settings
                            }
                            NavigationBarItem(selected == item, onClick = { selected = item }, icon = { Icon(icon, null) }, label = { Text(item) })
                        }
                    }
                }
            ) { pad ->
                when (selected) {
                    "Player" -> PlayerScreen(Modifier.padding(pad))
                    "Wallet" -> WalletScreen(Modifier.padding(pad))
                    "Settings" -> SettingsScreen(Modifier.padding(pad), activeAgent!!) { activeAgent = null; selected = "Overview" }
                    else -> OverviewScreen(Modifier.padding(pad), activeAgent!!) { selected = it }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AuthScreen(
    profiles: List<AgentProfile>, mode: AuthMode, notice: String,
    onModeChange: (AuthMode) -> Unit, onPortal: () -> Unit,
    onAdminPreview: () -> Unit,
    onAuth: (String, String, String, String) -> Unit
) {
    var username by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center) {
        Text("AgentDesk", fontSize = 32.sp, fontWeight = FontWeight.Bold, color = Ink)
        Text("Independent multi-agent workspace", color = Color.Gray)
        Spacer(Modifier.height(22.dp))
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            SegmentedButton(mode == AuthMode.SIGN_IN, { onModeChange(AuthMode.SIGN_IN) }, SegmentedButtonDefaults.itemShape(0, 2)) { Text("Sign in") }
            SegmentedButton(mode == AuthMode.CREATE, { onModeChange(AuthMode.CREATE) }, SegmentedButtonDefaults.itemShape(1, 2)) { Text("Create account") }
        }
        Spacer(Modifier.height(14.dp))
        Text(if (mode == AuthMode.SIGN_IN) "Sign in to your AgentDesk account" else "Create a separate AgentDesk account", fontWeight = FontWeight.SemiBold, color = Ink)
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(username, { username = it }, label = { Text("AgentDesk username") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(password, { password = it }, label = { Text("Password") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
        if (mode == AuthMode.CREATE) {
            OutlinedTextField(
                phone,
                { phone = it },
                label = { Text("Phone number") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(8.dp))

            OutlinedTextField(
                email,
                { email = it },
                label = { Text("Email address") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(8.dp))
        }
        Spacer(Modifier.height(12.dp))
        Button(onClick = { onAuth(username, phone, email, password); password = "" }, enabled = username.isNotBlank() && password.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
            Text(if (mode == AuthMode.SIGN_IN) "Sign in" else "Create account")
        }
        if (notice.isNotBlank()) Text(notice, color = Color.Gray, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
        Spacer(Modifier.height(18.dp))
        OutlinedButton(onClick = onPortal, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.OpenInBrowser, null); Spacer(Modifier.width(8.dp)); Text("Open existing agent-system portal")
        }
        TextButton(onClick = onAdminPreview, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.AdminPanelSettings, null); Spacer(Modifier.width(8.dp)); Text("Preview administrator dashboard")
        }
        Text("Portal access is separate: signing in on the website does not authenticate this app. An approved integration is needed to connect the accounts.", color = Color.Gray, fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp))
        if (profiles.isNotEmpty()) {
            Spacer(Modifier.height(16.dp))
            Text("AgentDesk profiles on this device", fontWeight = FontWeight.SemiBold, color = Ink)
            profiles.forEach { Text("• ${it.username}", color = Color.Gray, modifier = Modifier.padding(top = 4.dp)) }
        }
    }
}

private fun loadProfiles(context: Context): List<AgentProfile> =
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getStringSet("usernames", emptySet())
        ?.sorted()?.map { AgentProfile(it) } ?: emptyList()

private fun accountExists(context: Context, username: String): Boolean =
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).contains("${username.lowercase()}.salt")

private fun createAccount(context: Context, username: String, password: String) {
    val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
    val hash = derive(password, salt)
    val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    val names = prefs.getStringSet("usernames", emptySet()).orEmpty().toMutableSet()
    names.add(username)
    prefs.edit().putStringSet("usernames", names)
        .putString("${username.lowercase()}.salt", salt.toHex())
        .putString("${username.lowercase()}.hash", hash.toHex()).apply()
}

private fun verifyAccount(context: Context, username: String, password: String): Boolean {
    val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    val salt = prefs.getString("${username.lowercase()}.salt", null)?.hexToBytes() ?: return false
    val expected = prefs.getString("${username.lowercase()}.hash", null)?.hexToBytes() ?: return false
    return MessageDigest.isEqual(expected, derive(password, salt))
}

private fun derive(password: String, salt: ByteArray): ByteArray {
    val spec = PBEKeySpec(password.toCharArray(), salt, ITERATIONS, 256)
    return try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded }
    finally { spec.clearPassword() }
}

private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
private fun String.hexToBytes(): ByteArray = chunked(2).map { it.toInt(16).toByte() }.toByteArray()


private data class PreviewAgent(
    val username: String, val phone: String, val email: String,
    val registered: String, val lastLogin: String, val activity: String,
    val status: String
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AdminDashboardPreview(onBack: () -> Unit) {
    val agents = remember {
        mutableStateListOf(
            PreviewAgent("agent_001", "+251 9•• ••• 102", "agent1@example.com", "18 Dec 2026", "Today, 09:42", "12 actions", "PENDING"),
            PreviewAgent("agent_002", "+251 9•• ••• 284", "agent2@example.com", "16 Dec 2026", "Today, 08:15", "38 actions", "APPROVED"),
            PreviewAgent("agent_003", "+251 9•• ••• 517", "agent3@example.com", "12 Dec 2026", "Yesterday", "7 actions", "SUSPENDED")
        )
    }
    var search by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("ALL") }
    var selected by remember { mutableStateOf<PreviewAgent?>(null) }
    val visible = agents.filter {
        (filter == "ALL" || it.status == filter) &&
            (it.username.contains(search, true) || it.phone.contains(search, true) || it.email.contains(search, true))
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Column { Text("Administrator", fontWeight = FontWeight.Bold); Text("Agent management · preview", fontSize = 11.sp, color = Color.Gray) } },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = "Back") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.White)
            )
        }, containerColor = Pale
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).padding(horizontal = 16.dp)) {
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF3D9)), modifier = Modifier.fillMaxWidth()) {
                Text("Preview only — sample records and actions. Real agent data, approval, suspension and audit logging require the secured backend.", Modifier.padding(12.dp), color = Color(0xFF76520A), fontSize = 12.sp)
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricCard("Total", agents.size.toString(), Modifier.weight(1f))
                MetricCard("Pending", agents.count { it.status == "PENDING" }.toString(), Modifier.weight(1f))
                MetricCard("Suspended", agents.count { it.status == "SUSPENDED" }.toString(), Modifier.weight(1f))
            }
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(search, { search = it }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Search username, phone or email") }, leadingIcon = { Icon(Icons.Default.Search, null) })
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                listOf("ALL", "PENDING", "APPROVED", "REJECTED", "SUSPENDED").forEach { item ->
                    FilterChip(selected = filter == item, onClick = { filter = item }, label = { Text(item.lowercase().replaceFirstChar { it.uppercase() }, fontSize = 10.sp) })
                }
            }
            Spacer(Modifier.height(8.dp))
            if (visible.isEmpty()) Text("No agents match this filter.", color = Color.Gray, modifier = Modifier.padding(12.dp))
            else visible.forEach { agent ->
                ElevatedCard(onClick = { selected = agent }, modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                    Column(Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(agent.username, fontWeight = FontWeight.Bold, color = Ink, modifier = Modifier.weight(1f))
                            StatusChip(agent.status)
                        }
                        Text(agent.phone, color = Color.Gray, fontSize = 12.sp)
                        Text(agent.email, color = Color.Gray, fontSize = 12.sp)
                        Spacer(Modifier.height(6.dp))
                        Text("Registered ${agent.registered}  ·  Last login ${agent.lastLogin}", color = Color.Gray, fontSize = 11.sp)
                        Text("Recent activity: ${agent.activity}", color = Color.Gray, fontSize = 11.sp)
                    }
                }
            }
            selected?.let { agent ->
                AlertDialog(
                    onDismissRequest = { selected = null },
                    title = { Text(agent.username) },
                    text = { Column { Text(listOf(agent.phone, agent.email, "Registered: ${agent.registered}", "Last login: ${agent.lastLogin}", "Activity: ${agent.activity}", "Status: ${agent.status}").joinToString("\n")) } },
                    confirmButton = { TextButton(onClick = { selected = null }) { Text("Close") } }
                )
            }
        }
    }
}

@Composable
private fun StatusChip(status: String) {
    val tint = when (status) { "APPROVED" -> Color(0xFF16794A); "PENDING" -> Color(0xFF9A6500); "SUSPENDED" -> Color(0xFFB3261E); else -> Color.Gray }
    Surface(color = tint.copy(alpha = 0.10f), shape = MaterialTheme.shapes.small) {
        Text(status, color = tint, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
    }
}

@Composable
private fun Page(title: String, subtitle: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxSize().padding(20.dp)) { Text(title, fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Ink); Text(subtitle, color = Color.Gray, modifier = Modifier.padding(top = 4.dp, bottom = 20.dp)); content() }
}

@Composable
private fun OverviewScreen(modifier: Modifier, agent: String, onNavigate: (String) -> Unit) = Page("Overview", "Workspace for $agent", modifier) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { MetricCard("Agent", agent, Modifier.weight(1f)); MetricCard("Connection", "Not linked", Modifier.weight(1f)) }
    Spacer(Modifier.height(14.dp)); Text("Quick actions", fontWeight = FontWeight.SemiBold, color = Ink)
    listOf("Player", "Wallet").forEach { label ->
        ElevatedCard(onClick = { onNavigate(label) }, modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(if (label == "Player") Icons.Default.PersonSearch else Icons.Default.AccountBalanceWallet, null, tint = Blue)
                Text(label, modifier = Modifier.weight(1f).padding(start = 12.dp), fontWeight = FontWeight.Medium); Icon(Icons.Default.ChevronRight, null)
            }
        }
    }
}

@Composable
private fun MetricCard(label: String, value: String, modifier: Modifier = Modifier) {
    ElevatedCard(modifier) { Column(Modifier.padding(14.dp)) { Text(label, color = Color.Gray); Spacer(Modifier.height(8.dp)); Text(value, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Ink) } }
}

@Composable
private fun PlayerScreen(modifier: Modifier) = Page("Player lookup", "Ready for an authorized service connection", modifier) {
    var playerId by remember { mutableStateOf("") }
    OutlinedTextField(playerId, { playerId = it }, label = { Text("Player ID / external ID") }, modifier = Modifier.fillMaxWidth())
    Spacer(Modifier.height(12.dp)); Button(onClick = { }, enabled = playerId.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text("Look up player") }
    Text("Demo screen only: no player data is requested or retrieved.", color = Color.Gray, fontSize = 12.sp, modifier = Modifier.padding(top = 12.dp))
}

@Composable
private fun WalletScreen(modifier: Modifier) = Page("Wallet", "Deposit and withdrawal workspace", modifier) {
    var playerId by remember { mutableStateOf("") }; var amount by remember { mutableStateOf("") }; var mode by remember { mutableStateOf("Deposit") }
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        listOf("Deposit", "Withdrawal").forEachIndexed { i, s -> SegmentedButton(mode == s, { mode = s }, SegmentedButtonDefaults.itemShape(i, 2)) { Text(s) } }
    }
    Spacer(Modifier.height(12.dp)); OutlinedTextField(playerId, { playerId = it }, label = { Text("Player ID") }, modifier = Modifier.fillMaxWidth())
    Spacer(Modifier.height(8.dp)); OutlinedTextField(amount, { amount = it }, label = { Text("Amount") }, modifier = Modifier.fillMaxWidth())
    Spacer(Modifier.height(12.dp)); Button(onClick = { }, enabled = playerId.isNotBlank() && amount.toDoubleOrNull()?.let { it > 0 } == true, modifier = Modifier.fillMaxWidth()) { Text("Review $mode") }
    Text("Demo only: this screen does not submit or process transactions. Live money movement requires approved API access and server-side controls.", color = Color.Gray, fontSize = 12.sp, modifier = Modifier.padding(top = 12.dp))
}

@Composable
private fun SettingsScreen(modifier: Modifier, agent: String, onSwitch: () -> Unit) = Page("Settings", "Current AgentDesk profile", modifier) {
    Text("AgentDesk account: $agent", color = Ink, fontWeight = FontWeight.Medium)
    Text("Authentication: local prototype", color = Color.Gray, modifier = Modifier.padding(top = 6.dp))
    Spacer(Modifier.height(16.dp)); OutlinedButton(onClick = onSwitch) { Icon(Icons.Default.SwitchAccount, null); Spacer(Modifier.width(8.dp)); Text("Switch agent / sign out") }
}
