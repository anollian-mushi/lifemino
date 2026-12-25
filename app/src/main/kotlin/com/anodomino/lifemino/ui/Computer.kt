package com.anodomino.lifemino.ui

import android.content.Intent
import android.provider.Settings as Android
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.LifecycleStartEffect
import com.anodomino.lifemino.core.LinkKind
import kotlinx.coroutines.*

/** Connects a computer for as long as this page is open. */
@Composable
fun ComputerPage() {
    val core = LocalCore.current; val actions = LocalActions.current; val context = LocalContext.current; val view = LocalView.current
    val state = core.desk.state.seen()
    val diaryOpen = remember { core.lock.open }.seen() ?: true
    var how by rememberSaveable { mutableStateOf<LinkKind?>(null) }
    LifecycleStartEffect(Unit) { actions.run { withContext(Dispatchers.IO) { core.desk.start() } }; onStopOrDispose { core.desk.pause() } }
    // Leaving the page ends the connection. Turning the phone does not.
    DisposableEffect(Unit) { view.keepScreenOn = true; onDispose { view.keepScreenOn = false; if ((context as? android.app.Activity)?.isChangingConfigurations != true) core.desk.stop() } }
    LaunchedEffect(Unit) { while (true) { delay(1500); withContext(Dispatchers.IO) { core.desk.refresh() } } }
    fun openSettings(vararg names: String) { if (names.none { runCatching { context.startActivity(Intent(it)) }.isSuccess }) actions.say("Please open Android's settings yourself.") }

    Page("Use with a computer") {
        if (state == null) return@Page
        if (state.connected) item {
            Tile(color = MaterialTheme.colorScheme.primaryContainer) {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Rounded.Computer, null, Modifier.size(34.dp)); Column { Text("Your computer is connected", style = MaterialTheme.typography.titleLarge); Text("Keep this page open. When you leave it, the connection ends.") } }
                OutlinedButton({ core.desk.disconnect() }, Modifier.padding(top = 12.dp)) { Text("Disconnect") }
            }
        } else {
            if (state.ways.isEmpty()) item { Tile { Text("No computer can reach this phone yet", style = MaterialTheme.typography.titleLarge); Text("Choose below how you want to connect them.", Modifier.padding(top = 4.dp)) } }
            else item {
                Surface(shape = MaterialTheme.shapes.extraLarge, color = Ink, contentColor = androidx.compose.ui.graphics.Color.White) {
                    Column(Modifier.fillMaxWidth().padding(20.dp)) {
                        Text("1. Type this in the computer's browser", style = MaterialTheme.typography.titleSmall)
                        state.ways.forEach { way -> Column(Modifier.padding(top = 10.dp)) {
                            Text("${way.address}:${state.port}", style = MaterialTheme.typography.headlineMedium, color = Sun)
                            Text("over ${if (way.kind == LinkKind.HOTSPOT) "this phone's hotspot" else if (way.kind == LinkKind.CABLE) "the cable" else way.kind.title}", style = MaterialTheme.typography.bodyMedium) } }
                        HorizontalDivider(Modifier.padding(vertical = 18.dp), 2.dp, androidx.compose.ui.graphics.Color.White.copy(alpha = .3f))
                        Text("2. Enter this code there", style = MaterialTheme.typography.titleSmall)
                        Text(state.code.chunked(3).joinToString(" "), Modifier.padding(top = 8.dp).semantics { contentDescription = "Code " + state.code.toList().joinToString(" ") }, style = MaterialTheme.typography.displaySmall.copy(fontSize = 46.sp, lineHeight = 50.sp, letterSpacing = 3.sp), color = Sun)
                    }
                }
            }
        }
        if (!diaryOpen) item { In(Section.DIARY) { Line("Your diary is locked", "Tap to show it on the computer as well", Icons.Rounded.Lock, { (context as? FragmentActivity)?.let { askToUnlock(it, "Show the diary on the computer", actions::say) { core.lock.unlock() } } }) } }
        item { Heading("How to connect") }
        item { Way("Bluetooth", "For Windows and Linux", Icons.Rounded.Bluetooth, how == LinkKind.BLUETOOTH, { how = if (how == LinkKind.BLUETOOTH) null else LinkKind.BLUETOOTH },
            listOf("Pair the phone and the computer in their Bluetooth settings.", "On the phone, switch on Bluetooth tethering.", "Windows: Settings, Bluetooth & devices, Devices, open your phone and press Join next to Personal Area Network. Choose Access point, then Connect.", "Linux: click the Bluetooth sign, choose the phone and connect to its network.", "Come back to this page. The address for Bluetooth appears by itself."),
            "Pictures are slow over Bluetooth. The computer may also use your phone's mobile data while they are connected. Macs cannot do this; use Wi-Fi or a cable.", "Open tethering") { openSettings("android.settings.TETHER_SETTINGS", Android.ACTION_WIRELESS_SETTINGS) } }
        item { Way("Wi-Fi", "The fastest way at home, for every computer", Icons.Rounded.Wifi, how == LinkKind.WIFI, { how = if (how == LinkKind.WIFI) null else LinkKind.WIFI },
            listOf("Connect the phone and the computer to the same Wi-Fi.", "Come back to this page and type the address above into the browser."), "In cafés and hotels, use Bluetooth, a cable or the hotspot instead.", "Open Wi-Fi") { openSettings(Android.ACTION_WIFI_SETTINGS) } }
        item { Way("Hotspot or cable", "Where there is no Wi-Fi", Icons.Rounded.Cable, how == LinkKind.HOTSPOT, { how = if (how == LinkKind.HOTSPOT) null else LinkKind.HOTSPOT },
            listOf("Hotspot: switch it on, and connect the computer to it as to any Wi-Fi.", "Cable: connect the phone, then switch on USB tethering."), "The computer may use your phone's mobile data while they are connected.", "Open tethering") { openSettings("android.settings.TETHER_SETTINGS", Android.ACTION_WIRELESS_SETTINGS) } }
        item { Quiet("Everything stays on this phone: the computer only shows it. What you write there is encrypted on its way here.") }
    }
}

@Composable
private fun Way(title: String, text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, open: Boolean, toggle: () -> Unit, steps: List<String>, note: String, button: String, onButton: () -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Line(title, text, icon, toggle) { Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, if (open) "Hide the steps" else "Show the steps") }
    if (open) Tile {
        steps.forEachIndexed { i, step -> Row(Modifier.padding(vertical = 4.dp), Arrangement.spacedBy(10.dp)) { Text("${i + 1}.", style = MaterialTheme.typography.titleMedium); Text(step, style = MaterialTheme.typography.bodyLarge) } }
        Quiet(note, Modifier.padding(top = 6.dp)); OutlinedButton(onButton, Modifier.padding(top = 10.dp)) { Text(button) }
    }
}
