package com.lorenzomarci.sosring

import android.Manifest
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.ContactsContract
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.ListView
import android.widget.NumberPicker
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.lorenzomarci.sosring.databinding.FragmentHomeBinding

class HomeFragment : Fragment() {

    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!
    private lateinit var prefs: PrefsManager
    private lateinit var adapter: VipNumbersAdapter
    private val contacts = mutableListOf<VipContact>()
    private var pairingAwaitingAccess: Pair<VipContact, MessageApp>? = null

    private val countdownHandler = Handler(Looper.getMainLooper())
    private val countdownRunnable = object : Runnable {
        override fun run() {
            updateMuteTimerUI()
            if (prefs.isMuted) {
                countdownHandler.postDelayed(this, 60_000)
            }
        }
    }

    private val liveRefreshHandler = Handler(Looper.getMainLooper())
    private val liveRefreshRunnable = object : Runnable {
        override fun run() {
            if (_binding != null && ::adapter.isInitialized) {
                // chiude le sessioni scadute prima di ridisegnare le icone
                Push.liveEngine()?.heartbeat(System.currentTimeMillis())
                adapter.notifyDataSetChanged()
                liveRefreshHandler.postDelayed(this, 10_000)
            }
        }
    }

    private val runtimePermissions = buildList {
        add(Manifest.permission.READ_PHONE_STATE)
        add(Manifest.permission.READ_CALL_LOG)
        add(Manifest.permission.READ_CONTACTS)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            add(Manifest.permission.POST_NOTIFICATIONS)
        }
        add(Manifest.permission.ACCESS_COARSE_LOCATION)
        add(Manifest.permission.ACCESS_FINE_LOCATION)
    }.toTypedArray()

    private val contactPickerLauncher = registerForActivityResult(
        ActivityResultContracts.PickContact()
    ) { uri: Uri? ->
        uri?.let { handleContactPicked(it) }
    }

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        updatePermissionStatus()
        val allGranted = results.values.all { it }
        if (allGranted) {
            Toast.makeText(requireContext(), getString(R.string.perm_all_granted), Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(requireContext(), getString(R.string.perm_some_missing), Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentHomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        prefs = PrefsManager(requireContext())
        setupRecyclerView()
        setupListeners()
        loadContacts()
    }

    override fun onResume() {
        super.onResume()
        refresh()
        resumePairingAfterAccessSettings()
    }

    fun refresh() {
        if (_binding == null) return
        updatePermissionStatus()
        binding.switchService.isChecked = prefs.isServiceEnabled
        updateServiceHero(binding.switchService.isChecked)
        updateCallModeSummary()
        loadContacts()
        updateMuteTimerUI()
        countdownHandler.removeCallbacks(countdownRunnable)
        if (prefs.isMuted) {
            countdownHandler.post(countdownRunnable)
        }
        liveRefreshHandler.removeCallbacks(liveRefreshRunnable)
        liveRefreshHandler.post(liveRefreshRunnable)
    }

    /** Back from the notification-access screen: go on with the pairing, or say why it cannot start. */
    private fun resumePairingAfterAccessSettings() {
        val (contact, app) = pairingAwaitingAccess ?: return
        pairingAwaitingAccess = null
        if (VipMessageAlerts.hasNotificationAccess(requireContext())) {
            beginMessagePairing(contact, app)
        } else {
            VipMessageAlerts.cancelPairing(requireContext())
            adapter.notifyDataSetChanged()
            Toast.makeText(requireContext(), getString(R.string.message_pair_access_missing), Toast.LENGTH_LONG).show()
        }
    }

    override fun onPause() {
        super.onPause()
        countdownHandler.removeCallbacks(countdownRunnable)
        liveRefreshHandler.removeCallbacks(liveRefreshRunnable)
        (binding.imgHeroPulse.drawable as? android.graphics.drawable.Animatable)?.stop()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        countdownHandler.removeCallbacks(countdownRunnable)
        liveRefreshHandler.removeCallbacks(liveRefreshRunnable)
        _binding = null
    }

private fun setupRecyclerView() {
        adapter = VipNumbersAdapter(
            onEdit = { position, contact -> showEditDialog(position, contact) },
            onCallMode = { contact -> showContactCallMode(contact) },
            onDelete = { position -> deleteContact(position) },
            onTrackTap = { contact -> showTrackChoiceDialog(contact) },
            onStop = { contact -> stopLiveTrackingFor(contact) },
            onViewPath = { contact -> viewContactPath(contact) },
            onMessageAlertTap = { contact, app -> handleMessageAlert(contact, app) },
            liveTrackingNumber = {
                Push.liveEngine()?.liveContactNumber
            }
        )
        binding.rvContacts.layoutManager = LinearLayoutManager(requireContext())
        binding.rvContacts.adapter = adapter
    }

    private fun handleMessageAlert(contact: VipContact, app: MessageApp) {
        val appName = messageAppName(app)
        when (VipMessageAlerts.state(requireContext(), contact, app)) {
            MessageAlertState.PAIRED -> {
                VipMessageAlerts.unpair(requireContext(), contact, app)
                Toast.makeText(
                    requireContext(),
                    getString(R.string.message_unpaired, appName, contact.name),
                    Toast.LENGTH_SHORT
                ).show()
                adapter.notifyDataSetChanged()
            }
            MessageAlertState.PAIRING -> {
                VipMessageAlerts.cancelPairing(requireContext())
                Toast.makeText(
                    requireContext(),
                    getString(R.string.message_pair_cancelled, appName),
                    Toast.LENGTH_SHORT
                ).show()
                adapter.notifyDataSetChanged()
            }
            MessageAlertState.UNPAIRED -> {
                if (VipMessageAlerts.hasNotificationAccess(requireContext())) {
                    beginMessagePairing(contact, app)
                } else {
                    MaterialAlertDialogBuilder(requireContext())
                        .setTitle(getString(R.string.message_access_title))
                        .setMessage(getString(R.string.message_access_message))
                        .setPositiveButton(getString(R.string.btn_open_settings)) { _, _ ->
                            VipMessageAlerts.beginPairing(requireContext(), contact, app)
                            pairingAwaitingAccess = contact to app
                            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                        }
                        .setNegativeButton(getString(R.string.btn_cancel), null)
                        .show()
                }
            }
        }
    }

    private fun beginMessagePairing(contact: VipContact, app: MessageApp) {
        val appName = messageAppName(app)
        VipMessageAlerts.beginPairing(requireContext(), contact, app)
        adapter.notifyDataSetChanged()
        val instructions = if (app == MessageApp.SMS) {
            getString(R.string.message_pair_sms_message, contact.name)
        } else {
            getString(R.string.message_pair_message, appName, contact.name)
        }
        val message = if (VipMessageAlerts.isListenerConnected(requireContext())) {
            instructions
        } else {
            instructions + "\n\n" + getString(R.string.message_listener_not_connected)
        }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(getString(R.string.message_pair_title, appName))
            .setMessage(message)
            .setPositiveButton(getString(R.string.btn_continue), null)
            .setNegativeButton(getString(R.string.btn_cancel)) { _, _ ->
                VipMessageAlerts.cancelPairing(requireContext())
                adapter.notifyDataSetChanged()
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

    private fun showTrackChoiceDialog(contact: VipContact) {
        if (!Push.supportsLiveTracking) {
            requestContactLocation(contact)
            return
        }
        val options = arrayOf(
            getString(R.string.track_choice_single),
            getString(R.string.track_choice_follow)
        )
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(getString(R.string.track_choice_title, contact.name))
            .setItems(options) { _, which ->
                when (which) {
                    0 -> requestContactLocation(contact)
                    1 -> startLiveFollow(contact)
                }
            }
            .show()
    }

    private fun startLiveFollow(contact: VipContact) {
        val engine = Push.liveEngine()
        if (engine == null && Push.supportsServerConfig) {
            showLocationShareUnavailable()
            return
        }
        val activeNumber = engine?.liveContactNumber
        if (activeNumber != null && activeNumber != contact.number) {
            Toast.makeText(requireContext(), getString(R.string.live_track_already_active), Toast.LENGTH_LONG).show()
            return
        }
        val ctx = requireContext()
        val view = LayoutInflater.from(ctx).inflate(R.layout.dialog_live_track_duration, null)
        val npDuration = view.findViewById<NumberPicker>(R.id.npDuration)
        npDuration.minValue = LiveTrackingUiPolicy.MIN_DURATION_MINUTES
        npDuration.maxValue = LiveTrackingUiPolicy.MAX_DURATION_MINUTES
        npDuration.value = LiveTrackingUiPolicy.DEFAULT_DURATION_MINUTES
        npDuration.wrapSelectorWheel = false
        view.findViewById<android.widget.TextView>(R.id.tvDurationLabel).text =
            getString(R.string.live_track_duration_label)
        MaterialAlertDialogBuilder(ctx)
            .setTitle(getString(R.string.live_track_dialog_title))
            .setView(view)
            .setMessage(getString(R.string.live_track_dialog_message, npDuration.value))
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val minutes = npDuration.value
                if (Push.startLiveTracking(ctx, contact, minutes)) {
                    Toast.makeText(ctx, getString(R.string.live_track_started, minutes), Toast.LENGTH_SHORT).show()
                    adapter.notifyDataSetChanged()
                } else if (Push.supportsServerConfig) {
                    Toast.makeText(ctx, getString(R.string.live_track_already_active), Toast.LENGTH_LONG).show()
                } else {
                    Toast.makeText(ctx, getString(R.string.location_service_not_running), Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton(getString(R.string.btn_cancel), null)
            .show()
    }

    private fun stopLiveTrackingFor(contact: VipContact) {
        val ntfy = Push.liveEngine() ?: return
        if (ntfy.liveContactNumber == contact.number) {
            ntfy.stopLiveTracking()
            Toast.makeText(requireContext(), getString(R.string.location_live_stopped), Toast.LENGTH_SHORT).show()
            adapter.notifyDataSetChanged()
        }
    }

    private fun viewContactPath(contact: VipContact) {
        val ntfy = Push.liveEngine()
        val activeSession = ntfy?.getLiveSessionId()
        if (activeSession == null || ntfy.liveContactNumber != contact.number) {
            Toast.makeText(requireContext(), getString(R.string.live_track_no_session), Toast.LENGTH_SHORT).show()
            return
        }
        startActivity(LiveMapActivity.intent(requireContext(), activeSession, contact.name, true))
    }

    private fun setupListeners() {
        binding.btnCallModeSummary.setOnClickListener {
            CallAlertSettingsUi.show(requireContext(), prefs) { updateCallModeSummary() }
        }
        binding.switchService.setOnCheckedChangeListener { _, isChecked ->
            updateServiceHero(isChecked)
            if (isChecked) {
                if (checkAllPermissions()) {
                    startMonitoring()
                } else {
                    binding.switchService.isChecked = false
                    Toast.makeText(requireContext(), getString(R.string.grant_perms_first), Toast.LENGTH_LONG).show()
                }
            } else {
                stopMonitoring()
            }
        }

        binding.btnRequestRuntime.setOnClickListener {
            if (hasForegroundLocationPermission() && !hasBackgroundLocationPermission()) {
                Toast.makeText(requireContext(), getString(R.string.location_bg_perm_needed), Toast.LENGTH_LONG).show()
                openAppSettings()
            } else {
                permissionLauncher.launch(runtimePermissions)
            }
        }

        binding.btnRequestDnd.setOnClickListener {
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(getString(R.string.dnd_dialog_title))
                .setMessage(getString(R.string.dnd_dialog_msg))
                .setPositiveButton(getString(R.string.btn_open_settings)) { _, _ ->
                    startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
                }
                .setNegativeButton(getString(R.string.btn_cancel), null)
                .show()
        }

        binding.fabAdd.setOnClickListener {
            showAddChoiceDialog()
        }

        binding.btnMuteTimer.setOnClickListener {
            if (prefs.isMuted) {
                prefs.muteUntilTimestamp = 0L
                BootReceiver.cancelMuteAlarm(requireContext())
                Toast.makeText(requireContext(), getString(R.string.mute_cancelled), Toast.LENGTH_SHORT).show()
                updateMuteTimerUI()
                countdownHandler.removeCallbacks(countdownRunnable)
            } else {
                showMuteTimerDialog()
            }
        }
        binding.cardMuteTimer.setOnClickListener {
            binding.btnMuteTimer.performClick()
        }
    }

    private fun updateServiceHero(isActive: Boolean) {
        val context = requireContext()
        binding.tvServiceState.setText(
            if (isActive) R.string.home_service_state_on else R.string.home_service_state_off
        )

        val backgroundColor = if (isActive) {
            ThemeManager.color(context, R.attr.tokenHeroBg)
        } else {
            ContextCompat.getColor(context, R.color.hero_off_bg)
        }
        val stateColor = ContextCompat.getColor(
            context,
            if (isActive) R.color.hero_on else R.color.hero_off_on
        )
        val labelColor = if (isActive) {
            ThemeManager.color(context, R.attr.tokenFaded)
        } else {
            ContextCompat.getColor(context, R.color.hero_off_muted)
        }
        val bellBackground = if (isActive) R.drawable.bg_hero_dot else R.drawable.bg_hero_dot_off
        val bellIcon = if (isActive) R.drawable.ic_bell else R.drawable.ic_bell_off
        val bellTint = if (isActive) {
            ThemeManager.color(context, R.attr.tokenHeroBg)
        } else {
            ContextCompat.getColor(context, R.color.hero_off_badge_icon)
        }

        binding.cardService.setCardBackgroundColor(backgroundColor)
        binding.tvServiceState.setTextColor(stateColor)
        binding.tvHeroLabel.setTextColor(labelColor)
        binding.imgHeroBell.setBackgroundResource(bellBackground)
        binding.imgHeroBell.setImageResource(bellIcon)
        binding.imgHeroBell.imageTintList = ColorStateList.valueOf(bellTint)
        binding.chipBypass.isVisible = isActive
        binding.tvHeroHint.isVisible = !isActive

        val pulse = binding.imgHeroPulse.drawable as? android.graphics.drawable.Animatable
        if (isActive) {
            binding.imgHeroPulse.alpha = 1f
            pulse?.start()
        } else {
            pulse?.stop()
            binding.imgHeroPulse.alpha = 0f
        }
    }

    private fun showMuteTimerDialog() {
        val picker = NumberPicker(requireContext()).apply {
            minValue = 1
            maxValue = 12
            value = 1
            wrapSelectorWheel = false
        }

        MaterialAlertDialogBuilder(requireContext())
            .setTitle(getString(R.string.mute_dialog_title))
            .setMessage(getString(R.string.mute_dialog_message))
            .setView(picker)
            .setPositiveButton(getString(R.string.btn_save)) { _, _ ->
                val hours = picker.value
                val muteUntil = System.currentTimeMillis() + hours * 3600_000L
                prefs.muteUntilTimestamp = muteUntil
                CallMonitorService.getInstance()?.suspendActiveAlert()
                BootReceiver.scheduleMuteAlarm(requireContext(), muteUntil)
                Toast.makeText(requireContext(), getString(R.string.mute_activated, hours), Toast.LENGTH_SHORT).show()
                updateMuteTimerUI()
                countdownHandler.post(countdownRunnable)
            }
            .setNegativeButton(getString(R.string.btn_cancel), null)
            .show()
    }

    private fun updateMuteTimerUI() {
        if (prefs.isMuted) {
            val remaining = prefs.muteUntilTimestamp - System.currentTimeMillis()
            val hours = (remaining / 3600_000).toInt()
            val minutes = ((remaining % 3600_000) / 60_000).toInt()
            binding.tvMuteCountdown.text = getString(R.string.mute_countdown, hours, minutes)
            binding.tvMuteCountdown.visibility = View.VISIBLE
            binding.btnMuteTimer.text = getString(R.string.mute_button_cancel)
        } else {
            binding.tvMuteCountdown.visibility = View.GONE
            binding.btnMuteTimer.text = getString(R.string.mute_button)
        }
    }

    private fun loadContacts() {
        contacts.clear()
        contacts.addAll(prefs.getContacts())
        adapter.submitList(contacts.toList())
    }

    private fun requestContactLocation(contact: VipContact) {
        val block = Push.locationBlock(requireContext(), contact)
        if (block != null) {
            Toast.makeText(requireContext(), block, Toast.LENGTH_LONG).show()
            return
        }
        if (Push.requestLocation(requireContext(), contact)) {
            if (!Push.supportsServerConfig) {
                Toast.makeText(requireContext(), getString(R.string.location_request_sent, contact.name), Toast.LENGTH_SHORT).show()
            }
        } else {
            Toast.makeText(requireContext(), getString(R.string.location_service_not_running), Toast.LENGTH_LONG).show()
        }
    }

    private fun locationShareBlockReason(): LocationShareBlockReason {
        return LocationShareReadiness.check(
            ownPhoneNumber = prefs.ownPhoneNumber,
            serverUrl = prefs.ntfyServerUrl,
            encryptionConfigured = CryptoHelper.isConfigured()
        )
    }

    private fun showLocationShareUnavailable() {
        val blocker = locationShareBlockReason()
        if (blocker != LocationShareBlockReason.NONE) {
            Toast.makeText(requireContext(), locationShareBlockMessage(blocker), Toast.LENGTH_LONG).show()
            return
        }

        Thread {
            val status = Push.verifySetup(requireContext())
            activity?.runOnUiThread {
                if (_binding == null) return@runOnUiThread
                Toast.makeText(
                    requireContext(),
                    liveUnavailableMessageFor(status),
                    Toast.LENGTH_LONG
                ).show()
            }
        }.start()
    }

    private fun liveUnavailableMessageFor(status: PushSetupStatus): String {
        return when (status) {
            PushSetupStatus.TOKEN_REQUIRED -> getString(R.string.location_status_token_required)
            PushSetupStatus.TOKEN_REJECTED -> getString(R.string.location_status_token_rejected)
            PushSetupStatus.INVALID_URL -> getString(R.string.location_server_invalid)
            PushSetupStatus.MISSING_OWN_NUMBER -> getString(R.string.location_no_number)
            PushSetupStatus.SERVER_UNREACHABLE -> getString(R.string.location_status_fail)
            PushSetupStatus.CONNECTED_NO_AUTH_TOKEN_IGNORED -> getString(R.string.location_status_token_ignored)
            PushSetupStatus.RATE_LIMITED -> getString(R.string.location_status_rate_limited)
            else -> getString(R.string.grant_perms_first)
        }
    }

    private fun locationShareBlockMessage(reason: LocationShareBlockReason): String {
        return when (reason) {
            LocationShareBlockReason.MISSING_OWN_NUMBER -> getString(R.string.location_no_number)
            LocationShareBlockReason.MISSING_SERVER -> getString(R.string.location_server_missing)
            LocationShareBlockReason.MISSING_KEY -> getString(R.string.location_key_missing)
            LocationShareBlockReason.NONE -> getString(R.string.location_status_ok)
        }
    }

    private fun showAddChoiceDialog() {
        val options = arrayOf(getString(R.string.choice_from_contacts), getString(R.string.choice_manual))
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(getString(R.string.add_choice_title))
            .setItems(options) { _, which ->
                when (which) {
                    0 -> pickFromContacts()
                    1 -> showManualAddDialog()
                }
            }
            .show()
    }

    private fun pickFromContacts() {
        if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.READ_CONTACTS)
            != PackageManager.PERMISSION_GRANTED) {
            permissionLauncher.launch(arrayOf(Manifest.permission.READ_CONTACTS))
            return
        }
        try {
            contactPickerLauncher.launch(null)
        } catch (e: ActivityNotFoundException) {
            showContactList()
        } catch (e: SecurityException) {
            showContactList()
        }
    }

    private fun handleContactPicked(contactUri: Uri) {
        val entry = try {
            readPickedContact(contactUri)
        } catch (e: SecurityException) {
            null
        } catch (e: IllegalArgumentException) {
            null
        }
        if (entry == null) showContactList() else importContact(entry)
    }

    private fun readPickedContact(contactUri: Uri): ContactEntry? =
        requireContext().contentResolver.query(
            contactUri, arrayOf(ContactsContract.Contacts.DISPLAY_NAME, ContactsContract.Contacts._ID),
            null, null, null
        )?.use {
            if (!it.moveToFirst()) return@use null
            val id = it.getString(it.getColumnIndexOrThrow(ContactsContract.Contacts._ID)).orEmpty()
            val name = it.getString(it.getColumnIndexOrThrow(ContactsContract.Contacts.DISPLAY_NAME)).orEmpty()
            if (id.isBlank()) null else ContactEntry(id, name)
        }

    private fun importContact(entry: ContactEntry) {
        val phoneOptions = readContactPhones(entry.id)
        when (phoneOptions.size) {
            0 -> Toast.makeText(requireContext(), getString(R.string.no_phone_found), Toast.LENGTH_LONG).show()
            1 -> showContactConfirmation(entry.name, phoneOptions.single().number)
            else -> showContactNumberSelection(entry.name, phoneOptions)
        }
    }

    private fun readContactEntries(): List<ContactEntry> {
        val rows = mutableListOf<ContactEntry>()
        try {
            requireContext().contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME
                ),
                null, null, null
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    rows += ContactEntry(cursor.getString(0).orEmpty(), cursor.getString(1).orEmpty())
                }
            }
        } catch (e: SecurityException) {
            rows.clear()
        }
        return ContactImportPolicy.contactEntries(rows)
    }

    private fun showContactList() {
        val entries = readContactEntries()
        if (entries.isEmpty()) {
            Toast.makeText(requireContext(), getString(R.string.contact_list_empty), Toast.LENGTH_LONG).show()
            showManualAddDialog()
            return
        }

        val view = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_contact_list, null)
        val list = view.findViewById<ListView>(R.id.lvContacts)
        var shown = entries
        val names = ArrayAdapter(
            requireContext(), android.R.layout.simple_list_item_1, shown.map { it.name }.toMutableList()
        )
        list.adapter = names
        view.findViewById<EditText>(R.id.etContactSearch).doAfterTextChanged { text ->
            shown = ContactImportPolicy.filterEntries(entries, text?.toString().orEmpty())
            names.clear()
            names.addAll(shown.map { it.name })
        }

        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(getString(R.string.choice_from_contacts))
            .setView(view)
            .setNegativeButton(getString(R.string.btn_cancel), null)
            .show()
        list.setOnItemClickListener { _, _, position, _ ->
            dialog.dismiss()
            importContact(shown[position])
        }
    }

    private fun readContactPhones(contactId: String): List<ContactPhoneOption> {
        if (contactId.isBlank()) return emptyList()
        val raw = mutableListOf<ContactPhoneOption>()
        requireContext().contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(
                ContactsContract.CommonDataKinds.Phone.NUMBER,
                ContactsContract.CommonDataKinds.Phone.TYPE,
                ContactsContract.CommonDataKinds.Phone.LABEL
            ),
            "${ContactsContract.CommonDataKinds.Phone.CONTACT_ID} = ?",
            arrayOf(contactId),
            ContactsContract.CommonDataKinds.Phone.IS_PRIMARY + " DESC"
        )?.use { cursor ->
            val numberIndex = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.NUMBER)
            val typeIndex = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.TYPE)
            val labelIndex = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.LABEL)
            while (cursor.moveToNext()) {
                val number = cursor.getString(numberIndex).orEmpty()
                val type = cursor.getInt(typeIndex)
                val customLabel = cursor.getString(labelIndex)
                val label = ContactsContract.CommonDataKinds.Phone.getTypeLabel(
                    resources,
                    type,
                    customLabel
                ).toString()
                raw += ContactPhoneOption(number, label)
            }
        }
        return ContactImportPolicy.uniqueOptions(raw)
    }

    private fun showContactNumberSelection(name: String, options: List<ContactPhoneOption>) {
        val checked = BooleanArray(options.size) { true }
        val labels = options.map { option ->
            if (option.label.isBlank()) option.number
            else getString(R.string.contact_number_option, option.label, option.number)
        }.toTypedArray()

        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(getString(R.string.contact_numbers_title, name))
            .setMultiChoiceItems(labels, checked) { _, which, selected -> checked[which] = selected }
            .setPositiveButton(getString(R.string.btn_add), null)
            .setNegativeButton(getString(R.string.btn_cancel), null)
            .show()

        dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener {
            val selected = options.filterIndexed { index, _ -> checked[index] }
            if (selected.isEmpty()) {
                Toast.makeText(requireContext(), R.string.contact_numbers_none_selected, Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val additions = ContactImportPolicy.createVipContacts(
                contactName = name,
                selected = selected,
                existing = contacts,
                includeLabels = true
            )
            if (additions.isEmpty()) {
                Toast.makeText(requireContext(), R.string.contact_numbers_already_added, Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            contacts.addAll(additions)
            saveAndRefresh()
            Toast.makeText(
                requireContext(),
                resources.getQuantityString(R.plurals.contact_numbers_added, additions.size, additions.size),
                Toast.LENGTH_SHORT
            ).show()
            dialog.dismiss()
        }
    }

    private fun showContactConfirmation(name: String, phone: String) {
        val ctx = requireContext()

        val view = LayoutInflater.from(ctx).inflate(R.layout.dialog_add_number, null)
        val etName = view.findViewById<EditText>(R.id.etDialogName)
        val etNumber = view.findViewById<EditText>(R.id.etDialogNumber)
        etName.setText(name)
        etNumber.setText(phone)

        MaterialAlertDialogBuilder(ctx)
            .setTitle(getString(R.string.confirm_contact_title))
            .setView(view)
            .setPositiveButton(getString(R.string.btn_add)) { _, _ ->
                val finalName = etName.text.toString().trim()
                val finalNumber = etNumber.text.toString().trim()
                if (finalName.isNotEmpty() && finalNumber.length > 3) {
                    contacts.add(VipContact(finalName, finalNumber))
                    saveAndRefresh()
                } else {
                    Toast.makeText(requireContext(), getString(R.string.contact_invalid_input), Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton(getString(R.string.btn_cancel), null)
            .show()
    }

    private fun showManualAddDialog() {
        val view = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_add_number, null)
        val etName = view.findViewById<EditText>(R.id.etDialogName)
        val etNumber = view.findViewById<EditText>(R.id.etDialogNumber)
        etNumber.setText("+")

        MaterialAlertDialogBuilder(requireContext())
            .setTitle(getString(R.string.add_choice_title))
            .setView(view)
            .setPositiveButton(getString(R.string.btn_add)) { _, _ ->
                val name = etName.text.toString().trim()
                val number = etNumber.text.toString().trim()
                if (name.isNotEmpty() && number.length > 3) {
                    contacts.add(VipContact(name, number))
                    saveAndRefresh()
                } else {
                    Toast.makeText(requireContext(), getString(R.string.contact_invalid_input), Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton(getString(R.string.btn_cancel), null)
            .show()
    }

    private fun updateCallModeSummary() {
        binding.btnCallModeSummary.text = CallAlertSettingsUi.summary(requireContext(), prefs)
    }

    private fun showContactCallMode(contact: VipContact) {
        val options = arrayOf(getString(R.string.call_mode_inherit), getString(R.string.call_mode_first),
            getString(R.string.call_mode_second, prefs.repeatCallWindowMinutes))
        val modes = listOf(CallAlertMode.INHERIT, CallAlertMode.FIRST, CallAlertMode.SECOND)
        MaterialAlertDialogBuilder(requireContext()).setTitle(getString(R.string.call_mode_contact, contact.name))
            .setSingleChoiceItems(options, modes.indexOf(contact.callAlertMode)) { dialog, index ->
                val position = contacts.indexOfFirst { it.number == contact.number }
                if (position >= 0) {
                    contacts[position] = contacts[position].copy(callAlertMode = modes[index])
                    saveAndRefresh()
                }
                dialog.dismiss()
            }.setNegativeButton(R.string.btn_cancel, null).show()
    }

    private fun showEditDialog(position: Int, contact: VipContact) {
        val view = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_add_number, null)
        val etName = view.findViewById<EditText>(R.id.etDialogName)
        val etNumber = view.findViewById<EditText>(R.id.etDialogNumber)
        etName.setText(contact.name)
        etNumber.setText(contact.number)

        MaterialAlertDialogBuilder(requireContext())
            .setTitle(getString(R.string.edit_contact_title))
            .setView(view)
            .setPositiveButton(getString(R.string.btn_save)) { _, _ ->
                val name = etName.text.toString().trim()
                val number = etNumber.text.toString().trim()
                if (name.isNotEmpty() && number.length > 3) {
                    VipMessageAlerts.onContactChanged(requireContext(), contact.number, number)
                    contacts[position] = contact.copy(name = name, number = number)
                    saveAndRefresh()
                } else {
                    Toast.makeText(requireContext(), getString(R.string.contact_invalid_input), Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton(getString(R.string.btn_cancel), null)
            .show()
    }

    private fun deleteContact(position: Int) {
        val contact = contacts[position]
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(getString(R.string.remove_contact_title))
            .setMessage(getString(R.string.remove_contact_msg, contact.name, contact.number))
            .setPositiveButton(getString(R.string.btn_remove)) { _, _ ->
                VipMessageAlerts.onContactRemoved(requireContext(), contact.number)
                contacts.removeAt(position)
                saveAndRefresh()
            }
            .setNegativeButton(getString(R.string.btn_cancel), null)
            .show()
    }

    private fun saveAndRefresh() {
        prefs.saveContacts(contacts)
        adapter.submitList(contacts.toList())
        CallMonitorService.getInstance()?.refreshNotification()
    }

    private fun startMonitoring() {
        prefs.isServiceEnabled = true
        CallMonitorService.start(requireContext())
        Toast.makeText(requireContext(), getString(R.string.monitoring_on), Toast.LENGTH_SHORT).show()
    }

    private fun stopMonitoring() {
        prefs.isServiceEnabled = false
        CallMonitorService.stop(requireContext())
        Toast.makeText(requireContext(), getString(R.string.monitoring_off), Toast.LENGTH_SHORT).show()
    }

    private fun checkAllPermissions(): Boolean {
        val ctx = requireContext()
        val phoneOk = ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_PHONE_STATE) ==
            PackageManager.PERMISSION_GRANTED
        val callLogOk = ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CALL_LOG) ==
            PackageManager.PERMISSION_GRANTED
        val notifOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else true
        val dndOk = (ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
            .isNotificationPolicyAccessGranted
        return ServiceEnableGate.canEnable(phoneOk, callLogOk, dndOk, notifOk)
    }

    private fun updatePermissionStatus() {
        val ctx = requireContext()
        val phoneOk = ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_PHONE_STATE) ==
                PackageManager.PERMISSION_GRANTED
        val callLogOk = ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CALL_LOG) ==
                PackageManager.PERMISSION_GRANTED
        val notifOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) ==
                    PackageManager.PERMISSION_GRANTED
        } else true
        val dndOk = (ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
            .isNotificationPolicyAccessGranted
        val allOk = ServiceEnableGate.canEnable(phoneOk, callLogOk, dndOk, notifOk)
        val allRuntimePermissionsGranted = runtimePermissions.all {
            ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED
        }

        binding.tvRuntimeStatus.text = getString(if (allRuntimePermissionsGranted) R.string.status_granted else R.string.status_missing)
        binding.tvRuntimeStatus.setTextColor(
            ThemeManager.color(
                ctx,
                if (allRuntimePermissionsGranted) R.attr.tokenStatusOk else com.google.android.material.R.attr.colorError
            )
        )
        binding.btnRequestRuntime.isEnabled = !allRuntimePermissionsGranted
        binding.imgRuntimeOk.isVisible = allRuntimePermissionsGranted
        binding.btnRequestRuntime.isVisible = !allRuntimePermissionsGranted

        binding.tvDndStatus.text = getString(if (dndOk) R.string.status_granted else R.string.status_missing)
        binding.tvDndStatus.setTextColor(
            ThemeManager.color(ctx, if (dndOk) R.attr.tokenStatusOk else com.google.android.material.R.attr.colorError)
        )
        binding.btnRequestDnd.isEnabled = !dndOk
        binding.imgDndOk.isVisible = dndOk
        binding.btnRequestDnd.isVisible = !dndOk

        binding.switchService.isEnabled = allOk || prefs.isServiceEnabled
        updateWarningBanner()
    }

    private fun updateWarningBanner() {
        val ctx = requireContext()
        val callLogOk = ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED
        val phoneStateOk = ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED
        val dndOk = (ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).isNotificationPolicyAccessGranted
        val criticalMissing = PermissionHealth.criticalMissing(callLogOk, phoneStateOk, dndOk).isNotEmpty()
        val autoRevokeActive = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            !ctx.packageManager.isAutoRevokeWhitelisted
        } else false
        val powerManager = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
        val batteryOptimizationActive = !powerManager.isIgnoringBatteryOptimizations(ctx.packageName)
        val warning = HomeWarningPolicy.decide(
            prefs.isServiceEnabled,
            criticalMissing,
            autoRevokeActive,
            batteryOptimizationActive,
            prefs.autoRevokeWarningDismissed
        )
        when (warning) {
            HomeWarning.PERMISSIONS_REVOKED -> {
                binding.tvWarning.text = getString(R.string.home_warn_perms_revoked)
                binding.warningBanner.visibility = View.VISIBLE
            }
            HomeWarning.AUTO_REVOKE -> {
                binding.tvWarning.text = getString(R.string.home_warn_auto_revoke)
                binding.warningBanner.visibility = View.VISIBLE
            }
            HomeWarning.BATTERY_UNRESTRICTED_NEEDED -> {
                binding.tvWarning.text = getString(R.string.home_warn_battery_unrestricted)
                binding.warningBanner.visibility = View.VISIBLE
            }
            HomeWarning.NONE -> binding.warningBanner.visibility = View.GONE
        }
        binding.btnWarningAction.setOnClickListener {
            when (warning) {
                HomeWarning.BATTERY_UNRESTRICTED_NEEDED ->
                    startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                HomeWarning.AUTO_REVOKE -> showAutoRevokeGuide(ctx)
                else -> openAppSettings()
            }
        }
    }

    private fun showAutoRevokeGuide(ctx: Context) {
        MaterialAlertDialogBuilder(ctx)
            .setTitle(getString(R.string.home_auto_revoke_title))
            .setMessage(getString(R.string.home_auto_revoke_steps))
            .setPositiveButton(getString(R.string.home_auto_revoke_open)) { _, _ -> openAppSettings() }
            .setNeutralButton(getString(R.string.home_auto_revoke_dismiss)) { _, _ ->
                prefs.autoRevokeWarningDismissed = true
                updatePermissionStatus()
            }
            .setNegativeButton(getString(R.string.btn_cancel), null)
            .show()
    }

    private fun hasForegroundLocationPermission(): Boolean {
        val ctx = requireContext()
        return ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
    }

    private fun hasBackgroundLocationPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_BACKGROUND_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    private fun openAppSettings() {
        val uri = Uri.parse("package:${requireContext().packageName}")
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, uri))
    }
}
