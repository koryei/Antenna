package com.koryei.antenna.ui

import android.app.AlertDialog
import android.content.Context
import android.text.InputType
import android.view.KeyEvent
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.Toast
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.Text
import com.koryei.antenna.portal.PortalUrl
import com.koryei.antenna.settings.PortalSettings
import com.koryei.antenna.settings.isTimezone
import com.koryei.antenna.settings.normalizeMac

private class Field(
    val label: String,
    val get: (PortalSettings) -> String,
    /** Returns the updated settings, or null if the text is not acceptable. */
    val set: (PortalSettings, String) -> PortalSettings?,
    val empty: String = "Not set",
    /** What it is for, shown beside the list while it has focus. */
    val about: String,
    val help: (PortalSettings) -> String? = { null },
)

private val portalFields = listOf(
    Field(
        "Portal address", { it.portalUrl },
        { s, v -> if (v.isEmpty() || PortalUrl.normalize(v) != null) s.copy(portalUrl = v) else null },
        help = { s -> PortalUrl.normalize(s.portalUrl)?.let { "Will call ${it.load}" } }, about = "The address your provider gave you. It often ends in /c/."),
    Field(
        "MAC address", { it.mac },
        { s, v -> if (v.isEmpty()) s.copy(mac = "") else normalizeMac(v)?.let { s.copy(mac = it) } }, about = "How your provider recognises this TV. Twelve characters; the colons are optional."),
    Field("Timezone", { it.timezone }, { s, v -> if (isTimezone(v)) s.copy(timezone = v) else null }, about = "Used to read the times in the TV guide."),
    Field("Language", { it.language }, { s, v -> s.copy(language = v) }, about = "The language asked of the portal, and the soundtrack chosen first."),
)

/** Only some providers ask for these. */
private val deviceFields = listOf(
    Field("STB model", { it.model }, { s, v -> s.copy(model = v) }, about = "The set-top box Antenna presents itself as."),
    Field("Serial number", { it.serialNumber }, { s, v -> s.copy(serialNumber = v) }, about = "Leave this alone unless your provider asks for it."),
    Field("Device ID", { it.deviceId }, { s, v -> s.copy(deviceId = v) }, about = "Leave this alone unless your provider asks for it."),
    Field("Device ID 2", { it.deviceId2 }, { s, v -> s.copy(deviceId2 = v) }, about = "Leave this alone unless your provider asks for it."),
    Field("Signature", { it.signature }, { s, v -> s.copy(signature = v) }, about = "Leave this alone unless your provider asks for it."),
)

private val identityFields = listOf(
    Field("User-Agent", { it.userAgent }, { s, v -> s.copy(userAgent = v) }, "Empty", about = "Sent with every request. The default is an assumption, not copied from StbEmu."),
    Field("X-User-Agent", { it.xUserAgent }, { s, v -> s.copy(xUserAgent = v) }, "Empty", about = "Sent with every request. The default is an assumption, not copied from StbEmu."),
    Field("Cookie", { it.cookie }, { s, v -> s.copy(cookie = v) }, "Empty", about = "Sent with every request. The default is an assumption, not copied from StbEmu."),
    Field("Parameters on every request", { it.commonParams }, { s, v -> s.copy(commonParams = v) }, "Empty", about = "Added to every request the app makes."),
    Field("handshake parameters", { it.handshakeParams }, { s, v -> s.copy(handshakeParams = v) }, "Empty", about = "Added when the app introduces itself to the portal."),
    Field("get_profile parameters", { it.profileParams }, { s, v -> s.copy(profileParams = v) }, "Empty", about = "Added when the app signs in."),
    Field("create_link parameters", { it.createLinkParams }, { s, v -> s.copy(createLinkParams = v) }, "Empty", about = "Added when you press play."),
)

@Composable
fun SettingsScreen(
    settings: PortalSettings,
    onChange: ((PortalSettings) -> PortalSettings) -> Unit,
    onDone: () -> Unit,
    onReload: () -> Unit,
    onCheck: () -> Unit,
    onPhone: () -> Unit,
    updates: Boolean,
    version: String,
    onUpdates: (Boolean) -> Unit,
    onCheckUpdate: () -> Unit,
    sound: Boolean,
    onSound: (Boolean) -> Unit,
    onWalkthrough: () -> Unit,
    onCredits: () -> Unit,
) {
    val context = LocalContext.current

    fun edit(field: Field) = prompt(context, field.label, field.get(settings)) { text ->
        val updated = field.set(settings, text.trim())
        if (updated == null) {
            Toast.makeText(context, "That is not a valid ${field.label}", Toast.LENGTH_LONG).show()
        } else {
            onChange { updated }
        }
    }

    val connect = {
        if (settings.isComplete) onDone()
        else Toast.makeText(context, "Enter the portal address and MAC address first", Toast.LENGTH_LONG).show()
    }

    var about by remember { mutableStateOf("") }
    fun Modifier.tells(text: String) = onFocusChanged { if (it.isFocused) about = text }

    Row(Modifier.fillMaxSize().padding(horizontal = SideMargin)) {
        // What this is, and what the row in focus is for, so the rows themselves stay short.
        Column(Modifier.width(268.dp).fillMaxHeight().padding(top = 40.dp, bottom = 40.dp)) {
            Text("Settings", style = HeroType)
            Text(about, Modifier.padding(top = 14.dp), style = BodyType)
            Spacer(Modifier.weight(1f))
            Text("Antenna $version\nYour details are stored encrypted on this TV.", color = Muted, style = SmallType)
        }
        Spacer(Modifier.width(44.dp))
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxHeight(),
            contentPadding = PaddingValues(top = 40.dp, bottom = 80.dp, start = 8.dp, end = 8.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            item {
                // First on a new install, so the long details need not be typed with the remote.
                SettingRow(
                    "Set up with your phone", "",
                    Modifier.restorable("phone", isDefault = !settings.isComplete)
                        .tells("Scan a code and type the details on your phone instead of with the remote."),
                    onPhone,
                )
            }

            item { Heading("Your portal") }
            items(portalFields.size) { index ->
                val field = portalFields[index]
                val text = listOfNotNull(field.about, field.help(settings)).joinToString("\n\n")
                SettingRow(
                    field.label, field.get(settings).ifEmpty { field.empty },
                    Modifier.restorable("field:${field.label}", isDefault = index == 0 && settings.isComplete).tells(text),
                ) { edit(field) }
            }
            item {
                // Coming from the fields lands on Save, not on whatever sits nearest the middle.
                val save = remember { FocusRequester() }
                Actions(save) {
                    PillButton(
                        "Save and connect", connect,
                        Modifier.focusRequester(save).restorable("done").tells("Changes are kept as you make them. This signs in with them."),
                    )
                    if (settings.isComplete) {
                        PillButton("Reload channels", onReload, Modifier.restorable("reload").tells("Fetches the channel list now. It is otherwise fetched once a day."))
                        PillButton("Check", onCheck, Modifier.restorable("check").tells("Tries a few small requests and writes a report that is safe to share."))
                    }
                }
            }

            item { Heading("This app") }
            item {
                SettingRow(
                    "Open into the last channel", if (settings.openLastChannel) "On" else "Off",
                    Modifier.restorable("openLast").tells("Starts playing the channel you watched last as soon as the app opens."),
                ) { onChange { it.copy(openLastChannel = !it.openLastChannel) } }
            }
            item {
                SettingRow("How to use Antenna", "", Modifier.restorable("walkthrough").tells("Plays the walkthrough shown on the first start."), onWalkthrough)
            }
            item {
                SettingRow(
                    "Opening sound", if (sound) "On" else "Off",
                    Modifier.restorable("sound").tells("The sound of the intro and of the walkthrough's voice."),
                ) { onSound(!sound) }
            }
            item {
                SettingRow(
                    "Check for updates", if (updates) "Ask me first" else "Off",
                    Modifier.restorable("updates").tells("Asks about once a week. Nothing is requested until you say yes."),
                ) { onUpdates(!updates) }
            }
            item {
                SettingRow("Update now", "", Modifier.restorable("updateNow").tells("Asks GitHub for the latest release."), onCheckUpdate)
            }
            item {
                SettingRow("Credits", "", Modifier.restorable("credits").tells("Who made the pictures, sounds and typeface in Antenna."), onCredits)
            }

            item { Heading("Device details") }
            items(deviceFields.size) { index ->
                val field = deviceFields[index]
                SettingRow(field.label, field.get(settings).ifEmpty { field.empty }, Modifier.restorable("field:${field.label}").tells(field.about)) { edit(field) }
            }

            item { Heading("Advanced request identity") }
            items(identityFields.size) { index ->
                val field = identityFields[index]
                SettingRow(field.label, field.get(settings).ifEmpty { field.empty }, Modifier.restorable("field:${field.label}").tells(field.about)) { edit(field) }
            }
            item {
                val save = remember { FocusRequester() }
                Actions(save) {
                    PillButton("Save and connect", connect, Modifier.focusRequester(save).restorable("done2").tells("Signs in with the details above."))
                    PillButton(
                        "Reset to defaults", { onChange { it.withDefaultIdentity() } },
                        Modifier.restorable("reset").tells("Puts the advanced request identity back as it was. Your portal details stay."),
                    )
                }
            }
        }
    }
}

/** The buttons that end a group. [first] is where focus arrives from above or below. */
@Composable
private fun Actions(first: FocusRequester, content: @Composable () -> Unit) = GlideGroup {
    Row(
        Modifier.padding(top = 8.dp).focusRestorer(first).focusGroup(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) { content() }
}

@Composable
private fun Heading(text: String) = Text(text, Modifier.padding(start = 18.dp, top = 24.dp, bottom = 5.dp), color = Muted, style = BodyType, fontWeight = FontWeight.SemiBold)

/** A name and its value. OK edits it, or switches it where there are only two choices. */
@Composable
private fun SettingRow(label: String, value: String, modifier: Modifier, onClick: () -> Unit) {
    FocusSurface(
        onClick, modifier.fillMaxWidth(),
        container = Panel, focusedContainer = Color.White, focusedContent = Color.Black, ring = false, scale = 1.02f,
    ) {
        Row(Modifier.padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.padding(end = 24.dp), fontWeight = FontWeight.Medium, maxLines = 1)
            Text(
                value, Modifier.weight(1f), color = LocalContentColor.current.copy(alpha = 0.72f),
                textAlign = TextAlign.End, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** A platform dialog: its text field works reliably with the Fire TV keyboard. */
private fun prompt(context: Context, title: String, current: String, onSave: (String) -> Unit) {
    val input = EditText(context).apply {
        setText(current)
        setSelection(current.length)
        isSingleLine = true
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI
    }
    val padding = (24 * context.resources.displayMetrics.density).toInt()
    val frame = FrameLayout(context).apply {
        setPadding(padding, 0, padding, 0)
        addView(input)
    }
    val dialog = AlertDialog.Builder(context, android.R.style.Theme_Material_Dialog_Alert)
        .setTitle(title)
        .setView(frame)
        .setPositiveButton("Save") { _, _ -> onSave(input.text.toString()) }
        .setNegativeButton("Cancel", null)
        .create()
    // The on-screen keyboard reports "done"; a hardware or remote-app keyboard sends Enter instead.
    input.setOnEditorActionListener { _, actionId, event ->
        val enter = event?.keyCode == KeyEvent.KEYCODE_ENTER || event?.keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER
        if (actionId != EditorInfo.IME_ACTION_DONE && !enter) return@setOnEditorActionListener false
        // Act on release, so the key-up does not reach the screen behind and reopen the box.
        if (event == null || event.action == KeyEvent.ACTION_UP) {
            onSave(input.text.toString())
            dialog.dismiss()
        }
        true
    }
    dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
    dialog.show()
    input.requestFocus()
}
