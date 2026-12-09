package ai.omiro.openpocket

import android.app.Activity
import android.content.ClipboardManager
import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import android.text.InputType
import android.view.WindowInsets
import android.view.View
import android.view.WindowManager
import android.widget.*

class MusePairActivity : Activity(), SharedPreferences.OnSharedPreferenceChangeListener {
    companion object {
        @JvmStatic fun connectionLabel(context: android.content.Context): String {
            val prefs = context.getSharedPreferences("muse-pair-screen", MODE_PRIVATE)
            return when {
                MuseVault(context).state().credentials == null -> "Not paired"
                prefs.getBoolean("verified", false) || prefs.getString("status", "") == "Your Muse replied to the test." -> "Paired and verified"
                else -> "Paired · verification pending"
            }
        }
    }
    private lateinit var helper: Button
    private lateinit var openMuse: Button
    private lateinit var disconnect: Button
    private val vault by lazy { MuseVault(this) }
    private val state by lazy { getSharedPreferences("muse-pair-screen", MODE_PRIVATE) }
    private lateinit var token: EditText
    private lateinit var importFile: Button
    private lateinit var paste: Button
    private lateinit var portal: Button
    private lateinit var start: Button
    private lateinit var cancel: Button
    private lateinit var chatSettings: Button
    private lateinit var status: TextView
    private lateinit var instructions: TextView
    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
    override fun onCreate(saved: Bundle?) {
        super.onCreate(saved)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(24), dp(20), dp(24))
        }
        instructions = TextView(this).apply { textSize = 17f }
        token = EditText(this).apply {
            hint = "Pairing token or personal SDK token"
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
            isSaveEnabled = false
        }
        portal = Button(this).apply {
            text = "Open Muse token portal"
            setOnClickListener { startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://gadgets.muse.ai/settings/sdk-tokens"))) }
        }
        paste = Button(this).apply {
            text = "Paste token"
            setOnClickListener {
                val clipboard = getSystemService(ClipboardManager::class.java)
                val value = clipboard.primaryClip?.getItemAt(0)?.text?.toString()?.trim().orEmpty()
                if (value.startsWith("mgst_") || value.startsWith("musepair1.")) token.setText(value)
                else token.error = "Copy a Muse Pair token or a personal SDK token first"
            }
        }
        importFile = Button(this).apply {
            text = "Import pairing file"
            setOnClickListener {
                startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 71)
            }
        }
        start = Button(this).apply { setOnClickListener { proceed() } }
        cancel = Button(this).apply {
            text = "Stop"
            setOnClickListener { stopService(Intent(this@MusePairActivity, MusePairService::class.java)) }
        }
        status = TextView(this).apply { textSize = 16f; accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        val back = Button(this).apply { text = "‹  Back to settings"; setOnClickListener { finish() } }
        openMuse = Button(this).apply {
            text = "Open Muse to pair a device"
            setOnClickListener {
                val intent = packageManager.getLaunchIntentForPackage("com.facebook.aura")
                if (intent != null) startActivity(intent) else Toast.makeText(context, "Open the official Muse app", Toast.LENGTH_LONG).show()
            }
        }
        helper = Button(this).apply {
            text = "Get Muse Pair for your computer"
            setOnClickListener { startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://github.com/OmiroAI/muse-pair/actions/workflows/build.yml"))) }
        }
        disconnect = Button(this).apply {
            text = "Disconnect"
            setOnClickListener {
                android.app.AlertDialog.Builder(this@MusePairActivity).setTitle("Disconnect Muse?")
                    .setMessage("Open Pocket will forget this connection. You can also remove the gadget in Muse’s device settings.")
                    .setNegativeButton("Cancel", null).setPositiveButton("Disconnect") { _, _ ->
                        MuseTranscript.rememberChat(this@MusePairActivity)
                        vault.disconnect()
                        state.edit().clear().apply()
                        render()
                    }.show()
            }
        }
        chatSettings = Button(this).apply {
            text = "Recording chat ID"
            setOnClickListener { editChat() }
        }
        listOf(back, instructions, portal, token, paste, importFile, helper, start, chatSettings, status, openMuse, cancel, disconnect).forEach { content.addView(it) }
        setContentView(ScrollView(this).apply {
            addView(content)
            setOnApplyWindowInsetsListener { view, insets ->
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                insets
            }
        })
    }
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 71 || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        Thread {
            val value = runCatching {
                require(uri.scheme == "content")
                contentResolver.openInputStream(uri)!!.use { stream ->
                    val bytes = ByteArray(MusePairToken.MAX_LENGTH + 2)
                    var length = 0
                    while (length < bytes.size) {
                        val n = stream.read(bytes, length, bytes.size - length)
                        if (n <= 0) break
                        length += n
                    }
                    require(length < bytes.size)
                    String(bytes, 0, length, Charsets.UTF_8).trim().also { MusePairToken.decode(it) }
                }
            }.getOrNull()
            runOnUiThread {
                if (isFinishing || isDestroyed || MusePairService.active || vault.state().credentials != null) return@runOnUiThread
                if (value == null) token.error = "Choose a pairing file saved by Muse Pair"
                else {
                    token.setText(value)
                    proceed()
                }
            }
        }.start()
    }

    private fun proceed() {
        if (MusePairService.active) return
        val paired = vault.state().credentials != null
        if (!paired) {
            val input = token.text.toString().trim()
            if (input.startsWith("musepair1.")) {
                if (runCatching { MusePairToken.decode(input) }.isFailure) {
                    token.error = "Use the complete pairing token from Muse Pair"
                    return
                }
                vault.write("pending-import", input)
                token.text.clear()
                start.isEnabled = false
                startForegroundService(Intent(this, MusePairService::class.java).setAction(MusePairService.IMPORT))
                return
            }
            if (input.isNotEmpty()) {
                if (!Regex("mgst_[A-Za-z0-9_-]{42}[AEIMQUYcgkosw048]").matches(input)) {
                    token.error = "Use the complete token from the Muse Gadgets portal"
                    return
                }
                vault.write("sdk", input)
                token.text.clear()
                val clip = getSystemService(ClipboardManager::class.java)
                if (clip.primaryClip?.takeIf { it.itemCount == 1 }?.getItemAt(0)?.text?.toString() == input) clip.clearPrimaryClip()
            } else if (vault.read("sdk") == null) {
                token.error = "Enter your gadget SDK token"
                return
            }
        }
        start.isEnabled = false
        startForegroundService(Intent(this, MusePairService::class.java).setAction(if (paired) MusePairService.SEND else MusePairService.PAIR))
    }
    override fun onStart() {
        super.onStart()
        state.registerOnSharedPreferenceChangeListener(this)
        render()
    }
    override fun onStop() { state.unregisterOnSharedPreferenceChangeListener(this); super.onStop() }
    override fun onSharedPreferenceChanged(prefs: SharedPreferences, key: String?) = render()
    private fun editChat() {
        val field = EditText(this).apply {
            setSingleLine()
            setText(MuseTranscript.currentChat(context))
            selectAll()
        }
        val dialog = android.app.AlertDialog.Builder(this)
            .setTitle("Recording chat ID")
            .setMessage("Future recording notes will go to this Muse side chat. Enter its UUID or use the Open Pocket default.")
            .setView(field).setNegativeButton("Cancel", null).setNeutralButton("Use default", null)
            .setPositiveButton("Save", null).create()
        dialog.setOnShowListener {
            dialog.getButton(-3).setOnClickListener { field.setText(MuseTranscript.DEFAULT_CHAT_ID) }
            dialog.getButton(-1).setOnClickListener {
                val id = field.text.toString().trim()
                val canonical = runCatching { java.util.UUID.fromString(id).toString() }.getOrNull()
                if (canonical == null || !canonical.equals(id, ignoreCase = true)) {
                    field.error = "Enter a complete UUID"
                } else {
                    getSharedPreferences("muse-notes-chats", MODE_PRIVATE).edit().putString("selected", canonical).apply()
                    dialog.dismiss()
                }
            }
        }
        dialog.show()
    }

    private fun render() {
        chatSettings.isEnabled = !MusePairService.active
        val paired = vault.state().credentials != null
        val active = MusePairService.active
        instructions.text = when {
            paired -> "Muse · " + connectionLabel(this) + "\nOpen Pocket sends recordings to a dedicated side chat. The first connection creates it and sends note-handling instructions."
            active -> "With the pairing helper running, open Muse on your usual device. Choose Settings → Devices → Add a device and approve the name shown below. Return here for confirmation."
            else -> """
                Pair Open Pocket once to send transcripts to your personal Muse.

                On your computer, run Muse Pair and approve the gadget in Muse. Paste the resulting pairing token here or import its file. USB debugging is unnecessary for this option.

                For USB relay setup:
                1. Open the Muse token portal, create a personal Gadget SDK token, and paste it below.
                2. Make Open Pocket discoverable. Tap Continue. If you use the Muse Pair helper, open it on a nearby Bluetooth computer, connect this phone by USB, allow USB debugging for that computer, and choose Connect phone.
                3. Approve Open Pocket. On an existing Muse-enabled device, open Muse → Settings → Devices → Add a device. Select the matching Open Pocket name.
                4. Return here. Open Pocket checks the connection and creates a side chat with instructions for handling your notes. You can unplug the phone and close the helper.
            """.trimIndent()
        }
        helper.visibility = if (!paired) View.VISIBLE else View.GONE
        openMuse.visibility = if (paired || active) View.VISIBLE else View.GONE
        openMuse.text = if (paired) "Open Muse" else "Open Muse to pair a device"
        disconnect.visibility = if (paired && !active) View.VISIBLE else View.GONE
        token.visibility = if (paired || active) View.GONE else View.VISIBLE
        portal.visibility = token.visibility
        importFile.visibility = token.visibility
        paste.visibility = token.visibility
        start.text = if (!paired) "Continue" else if (state.contains("initializedChat")) "Check connection" else "Set up Open Pocket chat"
        start.isEnabled = !active
        cancel.visibility = if (active) View.VISIBLE else View.GONE
        status.text = state.getString("status", "")
    }
}
