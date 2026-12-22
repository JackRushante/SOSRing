package com.lorenzomarci.sosring

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.widget.EditText
import android.widget.Toast
import androidx.core.view.isVisible
import androidx.localbroadcastmanager.content.LocalBroadcastManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.lorenzomarci.sosring.databinding.ActivityContactBinding

class ContactActivity : BaseActivity() {

    override val statusBarAttribute: Int = R.attr.tokenHeroBg

    private lateinit var binding: ActivityContactBinding
    private lateinit var prefs: PrefsManager
    private lateinit var messageSwitches: Map<MessageApp, MaterialSwitch>
    private var number = ""
    private var rendering = true
    private var pairingAwaitingAccess: MessageApp? = null

    private val refreshHandler = Handler(Looper.getMainLooper())
    private val refreshRunnable = object : Runnable {
        override fun run() {
            Push.liveEngine()?.heartbeat(System.currentTimeMillis())
            render()
            refreshHandler.postDelayed(this, REFRESH_MS)
        }
    }
    private val updates = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = render()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityContactBinding.inflate(layoutInflater)
        setContentView(binding.root)
        prefs = PrefsManager(this)
        number = savedInstanceState?.getString(STATE_NUMBER) ?: intent.getStringExtra(EXTRA_NUMBER).orEmpty()
        pairingAwaitingAccess = MessageApp.fromStorageId(savedInstanceState?.getString(STATE_PAIRING))
        messageSwitches = mapOf(
            MessageApp.WHATSAPP to binding.switchWhatsapp,
            MessageApp.SMS to binding.switchSms,
            MessageApp.TELEGRAM to binding.switchTelegram
        )
        binding.rbCallSecond.text = getString(R.string.call_mode_second, prefs.repeatCallWindowMinutes)
        setupListeners()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_NUMBER, number)
        outState.putString(STATE_PAIRING, pairingAwaitingAccess?.storageId)
    }

    override fun onResume() {
        super.onResume()
        LocalBroadcastManager.getInstance(this)
            .registerReceiver(updates, IntentFilter(Push.ACTION_CONTACTS_UPDATED))
        refreshHandler.post(refreshRunnable)
        resumePairingAfterAccessSettings()
    }

    override fun onPause() {
        refreshHandler.removeCallbacks(refreshRunnable)
        LocalBroadcastManager.getInstance(this).unregisterReceiver(updates)
        super.onPause()
    }

    private fun contact(): VipContact? = prefs.getContacts().find { it.number == number }

    private fun setupListeners() {
        binding.btnBack.setOnClickListener { finish() }
        binding.btnEdit.setOnClickListener { contact()?.let(::showEditDialog) }
        binding.btnDelete.setOnClickListener { contact()?.let(::confirmDelete) }
        binding.btnPosition.setOnClickListener { contact()?.let { ContactPosition.open(this, it) } }
        binding.btnFollow.setOnClickListener { contact()?.let(::followOrStop) }
        binding.rgCallMode.setOnCheckedChangeListener { _, checkedId ->
            val mode = when (checkedId) {
                R.id.rbCallFirst -> CallAlertMode.FIRST
                R.id.rbCallSecond -> CallAlertMode.SECOND
                else -> CallAlertMode.INHERIT
            }
            if (!rendering) update { it.copy(callAlertMode = mode) }
        }
        messageSwitches.forEach { (app, switch) ->
            switch.setOnCheckedChangeListener { _, _ ->
                if (!rendering) contact()?.let { handleMessageAlert(it, app) }
            }
        }
        binding.switchReachable.setOnCheckedChangeListener { _, watched ->
            if (!rendering) contact()?.let { Push.setWatched(this, it, watched) }
        }
    }

    private fun render() {
        val contact = contact()
        if (contact == null) {
            finish()
            return
        }
        rendering = true
        renderHeader(contact)
        binding.rgCallMode.check(
            when (contact.callAlertMode) {
                CallAlertMode.INHERIT -> R.id.rbCallInherit
                CallAlertMode.FIRST -> R.id.rbCallFirst
                CallAlertMode.SECOND -> R.id.rbCallSecond
            }
        )
        binding.tvMessagesTitle.isVisible = VipMessageAlerts.supported
        binding.cardMessages.isVisible = VipMessageAlerts.supported
        if (VipMessageAlerts.supported) messageSwitches.forEach { (app, switch) -> renderMessageSwitch(contact, app, switch) }
        renderReachable(contact)
        rendering = false
    }

    private fun renderHeader(contact: VipContact) {
        val summary = ContactViews.summaryOf(this, contact)
        val following = summary.kind == SummaryKind.FOLLOWING
        binding.tvAvatar.text = ContactViews.initials(contact.name)
        binding.tvName.text = contact.name
        binding.tvNumber.text = contact.number
        binding.summaryRow.isVisible = summary.kind != SummaryKind.NUMBER
        binding.tvSummary.text = ContactViews.text(this, contact, summary, System.currentTimeMillis())
        ContactViews.showBattery(binding.tvBattery, summary.battery, summary.charging)
        binding.locationActions.visibility =
            if (Push.canRequestLocation(this, contact.number)) View.VISIBLE else View.GONE
        binding.btnPosition.setText(if (following) R.string.contact_open_map else R.string.gps_icon_desc)
        binding.btnFollow.isVisible = Push.supportsLiveTracking
        binding.btnFollow.setText(if (following) R.string.live_stop_short else R.string.position_follow)
        binding.btnFollow.setIconResource(if (following) R.drawable.ic_stop else R.drawable.ic_follow)
    }

    private fun renderMessageSwitch(contact: VipContact, app: MessageApp, switch: MaterialSwitch) {
        val state = VipMessageAlerts.state(this, contact, app)
        switch.isChecked = state != MessageAlertState.UNPAIRED
        switch.text = if (state == MessageAlertState.PAIRING) {
            getString(R.string.contact_message_waiting, messageAppName(app))
        } else {
            messageAppName(app)
        }
    }

    private fun renderReachable(contact: VipContact) {
        val available = Push.supportsContactStatus && contact.locationEnabled
        binding.cardReachable.isVisible = available
        if (!available) return
        binding.switchReachable.isChecked = Push.isWatched(this, contact)
        val signal = Push.contactSignal(this, contact)
        val lastSignal = signal?.let {
            getString(R.string.contact_signal, AgeText.format(this, it.seenAtMs, System.currentTimeMillis()))
        }
        binding.tvReachable.text = listOfNotNull(
            getString(R.string.contact_watch_rule),
            lastSignal ?: getString(R.string.contact_signal_none),
            signal?.lastExit?.let { getString(R.string.contact_last_exit, it) }
        ).joinToString("\n")
    }

    private fun followOrStop(contact: VipContact) {
        val engine = Push.liveEngine()
        if (engine != null && engine.liveContactNumber == contact.number) {
            engine.stopLiveTracking()
            Toast.makeText(this, R.string.location_live_stopped, Toast.LENGTH_SHORT).show()
            render()
            return
        }
        ContactPosition.follow(this, contact) { ContactPosition.openFollowed(this, contact) }
    }

    private fun update(change: (VipContact) -> VipContact) {
        ContactBook.save(this, ContactListPolicy.changeFirst(prefs.getContacts(), number, change))
    }

    private fun resumePairingAfterAccessSettings() {
        val app = pairingAwaitingAccess ?: return
        pairingAwaitingAccess = null
        val contact = contact() ?: return
        if (VipMessageAlerts.hasNotificationAccess(this)) {
            beginMessagePairing(contact, app)
        } else {
            VipMessageAlerts.cancelPairing(this)
            render()
            Toast.makeText(this, R.string.message_pair_access_missing, Toast.LENGTH_LONG).show()
        }
    }

    private fun handleMessageAlert(contact: VipContact, app: MessageApp) {
        val appName = messageAppName(app)
        when (VipMessageAlerts.state(this, contact, app)) {
            MessageAlertState.PAIRED -> {
                VipMessageAlerts.unpair(this, contact, app)
                Toast.makeText(
                    this,
                    getString(R.string.message_unpaired, appName, contact.name),
                    Toast.LENGTH_SHORT
                ).show()
                render()
            }
            MessageAlertState.PAIRING -> {
                VipMessageAlerts.cancelPairing(this)
                Toast.makeText(
                    this,
                    getString(R.string.message_pair_cancelled, appName),
                    Toast.LENGTH_SHORT
                ).show()
                render()
            }
            MessageAlertState.UNPAIRED -> {
                if (VipMessageAlerts.hasNotificationAccess(this)) {
                    beginMessagePairing(contact, app)
                } else {
                    MaterialAlertDialogBuilder(this)
                        .setTitle(getString(R.string.message_access_title))
                        .setMessage(getString(R.string.message_access_message))
                        .setPositiveButton(getString(R.string.btn_open_settings)) { _, _ ->
                            VipMessageAlerts.beginPairing(this, contact, app)
                            pairingAwaitingAccess = app
                            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                        }
                        .setNegativeButton(getString(R.string.btn_cancel), null)
                        .setOnDismissListener { render() }
                        .show()
                }
            }
        }
    }

    private fun beginMessagePairing(contact: VipContact, app: MessageApp) {
        val appName = messageAppName(app)
        VipMessageAlerts.beginPairing(this, contact, app)
        render()
        val instructions = if (app == MessageApp.SMS) {
            getString(R.string.message_pair_sms_message, contact.name)
        } else {
            getString(R.string.message_pair_message, appName, contact.name)
        }
        val message = if (VipMessageAlerts.isListenerConnected(this)) {
            instructions
        } else {
            instructions + "\n\n" + getString(R.string.message_listener_not_connected)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(getString(R.string.message_pair_title, appName))
            .setMessage(message)
            .setPositiveButton(getString(R.string.btn_continue), null)
            .setNegativeButton(getString(R.string.btn_cancel)) { _, _ ->
                VipMessageAlerts.cancelPairing(this)
                render()
            }
            .show()
    }

    private fun messageAppName(app: MessageApp): String = getString(
        when (app) {
            MessageApp.WHATSAPP -> R.string.message_app_whatsapp
            MessageApp.SMS -> R.string.message_app_google_messages
            MessageApp.TELEGRAM -> R.string.message_app_telegram
        }
    )

    private fun showEditDialog(contact: VipContact) {
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_add_number, null)
        val nameField = view.findViewById<EditText>(R.id.etDialogName)
        val numberField = view.findViewById<EditText>(R.id.etDialogNumber)
        nameField.setText(contact.name)
        numberField.setText(contact.number)
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.edit_contact_title)
            .setView(view)
            .setPositiveButton(R.string.btn_save) { _, _ ->
                val newName = nameField.text.toString().trim()
                val newNumber = numberField.text.toString().trim()
                if (ContactListPolicy.isTaken(prefs.getContacts(), newNumber, editing = contact.number)) {
                    Toast.makeText(this, R.string.contact_number_taken, Toast.LENGTH_LONG).show()
                } else if (newName.isNotEmpty() && newNumber.length > MIN_NUMBER_LENGTH) {
                    VipMessageAlerts.onContactChanged(this, contact.number, newNumber)
                    update { it.copy(name = newName, number = newNumber) }
                    number = newNumber
                    render()
                } else {
                    Toast.makeText(this, R.string.contact_invalid_input, Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton(R.string.btn_cancel, null)
            .show()
    }

    private fun confirmDelete(contact: VipContact) {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.remove_contact_title)
            .setMessage(getString(R.string.remove_contact_msg, contact.name, contact.number))
            .setPositiveButton(R.string.btn_remove) { _, _ ->
                val remaining = ContactListPolicy.removeFirst(prefs.getContacts(), contact.number)
                if (remaining.none { it.number == contact.number }) VipMessageAlerts.onContactRemoved(this, contact.number)
                ContactBook.save(this, remaining)
                finish()
            }
            .setNegativeButton(R.string.btn_cancel, null)
            .show()
    }

    companion object {
        private const val EXTRA_NUMBER = "number"
        private const val STATE_NUMBER = "number"
        private const val STATE_PAIRING = "pairing"
        private const val REFRESH_MS = 10_000L
        private const val MIN_NUMBER_LENGTH = 3

        fun intent(context: Context, number: String): Intent =
            Intent(context, ContactActivity::class.java).putExtra(EXTRA_NUMBER, number)
    }
}
