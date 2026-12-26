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
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.koryei.antenna.portal.PortalUrl
import com.koryei.antenna.settings.PortalSettings
import com.koryei.antenna.settings.normalizeMac

private class Field(
    val label: String,
    val get: (PortalSettings) -> String,
    /** Returns the updated settings, or null if the text is not acceptable. */
    val set: (PortalSettings, String) -> PortalSettings?,
    val empty: String = "Not set",
    val help: (PortalSettings) -> String? = { null },
)

private val portalFields = listOf(
    Field(
        "Portal URL", { it.portalUrl },
        { s, v -> if (v.isEmpty() || PortalUrl.normalize(v) != null) s.copy(portalUrl = v) else null },
        help = { s -> PortalUrl.normalize(s.portalUrl)?.let { "Will call ${it.load}" } },
    ),
    Field(
        "MAC address", { it.mac },
        { s, v -> if (v.isEmpty()) s.copy(mac = "") else normalizeMac(v)?.let { s.copy(mac = it) } },
        help = { "12 characters; the colons are optional" },
    ),
    Field("STB model", { it.model }, { s, v -> s.copy(model = v) }),
    Field("Timezone", { it.timezone }, { s, v -> s.copy(timezone = v) }),
    Field("Language", { it.language }, { s, v -> s.copy(language = v) }),
    Field("Serial number (optional)", { it.serialNumber }, { s, v -> s.copy(serialNumber = v) }),
    Field("Device ID (optional)", { it.deviceId }, { s, v -> s.copy(deviceId = v) }),
    Field("Device ID 2 (optional)", { it.deviceId2 }, { s, v -> s.copy(deviceId2 = v) }),
    Field("Signature (optional)", { it.signature }, { s, v -> s.copy(signature = v) }),
)

private val identityFields = listOf(
    Field("User-Agent", { it.userAgent }, { s, v -> s.copy(userAgent = v) }, "Empty"),
    Field("X-User-Agent", { it.xUserAgent }, { s, v -> s.copy(xUserAgent = v) }, "Empty"),
    Field("Cookie", { it.cookie }, { s, v -> s.copy(cookie = v) }, "Empty"),
    Field("Parameters on every request", { it.commonParams }, { s, v -> s.copy(commonParams = v) }, "Empty"),
    Field("handshake parameters", { it.handshakeParams }, { s, v -> s.copy(handshakeParams = v) }, "Empty"),
    Field("get_profile parameters", { it.profileParams }, { s, v -> s.copy(profileParams = v) }, "Empty"),
    Field("create_link parameters", { it.createLinkParams }, { s, v -> s.copy(createLinkParams = v) }, "Empty"),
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

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 48.dp, end = 48.dp, top = 27.dp, bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        item { Heading("Settings") }
        item {
            // First on a new install, so the long details need not be typed with the remote.
            PillButton(
                "Set up with your phone",
                onPhone,
                Modifier.padding(bottom = 8.dp).restorable("phone", isDefault = !settings.isComplete),
            )
        }
        items(portalFields.size) { index ->
            val field = portalFields[index]
            SettingRow(field, settings, Modifier.restorable("field:${field.label}", isDefault = index == 0 && settings.isComplete)) { edit(field) }
        }
        item {
            ChoiceRow(
                "Open into the last channel",
                if (settings.openLastChannel) "On" else "Off",
                Modifier.restorable("openLast"),
            ) { onChange { it.copy(openLastChannel = !it.openLastChannel) } }
        }
        item {
            ChoiceRow(
                "Check for updates",
                (if (updates) "Ask me first" else "Off") + "   ·   this is version $version",
                Modifier.restorable("updates"),
            ) { onUpdates(!updates) }
        }
        item {
            // Coming from the fields lands on Save, not on whatever sits nearest the middle.
            val saveFocus = remember { FocusRequester() }
            GlideGroup {
            Row(
                Modifier.padding(top = 8.dp).focusRestorer(saveFocus).focusGroup(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PillButton(
                    "Save and connect",
                    {
                        if (settings.isComplete) onDone()
                        else Toast.makeText(context, "Enter the portal URL and MAC address first", Toast.LENGTH_LONG).show()
                    },
                    Modifier.focusRequester(saveFocus).restorable("done"),
                )
                if (settings.isComplete) {
                    PillButton("Reload channels", onReload, Modifier.restorable("reload"), quiet = true)
                    PillButton("Connection check", onCheck, Modifier.restorable("check"), quiet = true)
                }
                PillButton("Update now", onCheckUpdate, Modifier.restorable("updateNow"), quiet = true)
            }
            }
        }
        item {
            Column(Modifier.padding(top = 24.dp)) {
                Heading("Advanced request identity")
                Text("These defaults are assumptions, not copied from StbEmu.", color = Muted)
            }
        }
        items(identityFields.size) { index ->
            val field = identityFields[index]
            SettingRow(field, settings, Modifier.restorable("field:${field.label}")) { edit(field) }
        }
        item {
            PillButton("Reset advanced to defaults", { onChange { it.withDefaultIdentity() } }, Modifier.restorable("reset"))
        }
    }
}

@Composable
private fun Heading(text: String) {
    Text(text, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
}

@Composable
private fun SettingRow(field: Field, settings: PortalSettings, modifier: Modifier, onClick: () -> Unit) {
    FocusSurface(onClick, modifier.fillMaxWidth(), container = Panel) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(field.label, fontSize = 14.sp, modifier = Modifier.width(230.dp))
            Column {
                Text(field.get(settings).ifEmpty { field.empty }, color = Muted, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                field.help(settings)?.let { Text(it, color = Muted, fontSize = 11.sp) }
            }
        }
    }
}

/** A setting that OK switches, with no dialog. */
@Composable
private fun ChoiceRow(label: String, value: String, modifier: Modifier, onClick: () -> Unit) {
    FocusSurface(onClick, modifier.fillMaxWidth(), container = Panel) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, fontSize = 14.sp, modifier = Modifier.width(230.dp))
            Text(value, color = Muted, fontSize = 14.sp)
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
