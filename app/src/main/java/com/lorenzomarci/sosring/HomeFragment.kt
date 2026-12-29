package com.lorenzomarci.sosring

import android.Manifest
import android.annotation.SuppressLint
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
import android.util.Log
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
    }

    fun refresh() {
        if (_binding == null) return
        updatePermissionStatus()
        binding.switchService.isChecked = prefs.isServiceEnabled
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

    override fun onPause() {
        super.onPause()
        countdownHandler.removeCallbacks(countdownRunnable)
        liveRefreshHandler.removeCallbacks(liveRefreshRunnable)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        countdownHandler.removeCallbacks(countdownRunnable)
        liveRefreshHandler.removeCallbacks(liveRefreshRunnable)
        _binding = null
    }

    private fun setupRecyclerView() {
        adapter = VipNumbersAdapter(
            onOpen = { contact -> startActivity(ContactActivity.intent(requireContext(), contact.number)) },
            onPosition = { contact -> showPosition(contact) }
        )
        binding.rvContacts.layoutManager = LinearLayoutManager(requireContext())
        binding.rvContacts.adapter = adapter
    }

    private fun setupListeners() {
        binding.rowCallMode.setOnClickListener {
            CallAlertSettingsUi.show(requireContext(), prefs) { updateCallModeSummary() }
        }
        binding.switchService.setOnCheckedChangeListener { _, isChecked ->
            updateHero()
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
            updateWarningBanner()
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

        binding.rowMute.setOnClickListener {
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
    }

    private fun updateHero() {
        val context = requireContext()
        val isOn = binding.switchService.isChecked
        val isActive = isOn && !prefs.isMuted
        val people = contacts.size
        val primary = if (isActive) ThemeManager.color(context, R.attr.tokenHeroOn) else context.getColor(R.color.ink)
        val secondary =
            if (isActive) ThemeManager.color(context, R.attr.tokenHeroMuted) else context.getColor(R.color.ink_secondary)

        binding.heroCard.setBackgroundResource(if (isActive) R.drawable.bg_hero else R.drawable.bg_hero_off)
        binding.imgHeroRings.isVisible = isActive
        binding.imgHeroBell.setBackgroundResource(if (isActive) R.drawable.bg_hero_dot else R.drawable.bg_hero_dot_off)
        binding.imgHeroBell.setImageResource(if (isActive) R.drawable.ic_bell else R.drawable.ic_bell_off)
        binding.imgHeroBell.imageTintList = ColorStateList.valueOf(
            if (isActive) ThemeManager.color(context, R.attr.tokenOnAction) else secondary
        )
        binding.tvServiceState.setText(
            when {
                isActive -> R.string.home_service_state_on
                isOn -> R.string.home_service_state_muted
                else -> R.string.home_service_state_off
            }
        )
        binding.tvServiceState.setTextColor(primary)
        binding.tvHeroLine.setTextColor(secondary)
        binding.tvHeroHint.setTextColor(secondary)
        binding.tvHeroLine.text = when {
            isOn && !isActive -> getString(R.string.home_mute_resumes, remainingMute())
            people == 0 -> getString(R.string.home_people_none)
            isActive -> resources.getQuantityString(R.plurals.home_people, people, people)
            else -> getString(R.string.home_people_off)
        }
        binding.tvHeroHint.setText(
            when {
                isActive && prefs.respectDnd -> R.string.home_service_hint_on_respect_dnd
                isActive -> R.string.home_service_hint_on
                isOn -> R.string.home_service_hint_muted
                else -> R.string.home_service_hint_off
            }
        )
    }

    private fun remainingMute(): String {
        val minutes = ((prefs.muteUntilTimestamp - System.currentTimeMillis()) / 60_000L).toInt().coerceAtLeast(1)
        return if (minutes < 60) {
            getString(R.string.live_map_duration_min, minutes)
        } else {
            getString(R.string.live_map_duration_h, minutes / 60, minutes % 60)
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
        binding.tvMuteTitle.setText(if (prefs.isMuted) R.string.mute_button_cancel else R.string.mute_button)
        binding.tvMuteSubtitle.text =
            if (prefs.isMuted) getString(R.string.mute_remaining, remainingMute()) else getString(R.string.mute_subtitle)
        updateHero()
    }

    private fun loadContacts() {
        contacts.clear()
        contacts.addAll(prefs.getContacts())
        adapter.submitList(contacts.toList())
        updateHero()
    }

    private fun showPosition(contact: VipContact) = ContactPosition.open(requireContext(), contact)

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
                if (ContactListPolicy.isTaken(contacts, finalNumber)) {
                    Toast.makeText(requireContext(), R.string.contact_number_taken, Toast.LENGTH_LONG).show()
                } else if (finalName.isNotEmpty() && finalNumber.length > 3) {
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
                if (ContactListPolicy.isTaken(contacts, number)) {
                    Toast.makeText(requireContext(), R.string.contact_number_taken, Toast.LENGTH_LONG).show()
                } else if (name.isNotEmpty() && number.length > 3) {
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
        binding.tvCallModeSubtitle.text = CallAlertSettingsUi.summary(requireContext(), prefs)
    }

    private fun saveAndRefresh() {
        ContactBook.save(requireContext(), contacts)
        adapter.submitList(contacts.toList())
        updateHero()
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

        binding.rowRuntime.isVisible = !allRuntimePermissionsGranted
        binding.rowDnd.isVisible = !dndOk
        binding.cardPermissions.isVisible = !allRuntimePermissionsGranted || !dndOk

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
                HomeWarning.BATTERY_UNRESTRICTED_NEEDED -> requestBatteryExemption()
                HomeWarning.AUTO_REVOKE -> showAutoRevokeGuide(ctx)
                else -> openAppSettings()
            }
        }
    }

    @SuppressLint("BatteryLife")
    private fun requestBatteryExemption() {
        val packageUri = Uri.parse("package:${requireContext().packageName}")
        startFirstAvailable(
            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, packageUri),
            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri)
        )
    }

    private fun startFirstAvailable(vararg intents: Intent) {
        for (intent in intents) {
            try {
                startActivity(intent)
                return
            } catch (e: ActivityNotFoundException) {
                Log.w("HomeFragment", "No screen for ${intent.action}: ${e.message}")
            } catch (e: SecurityException) {
                Log.w("HomeFragment", "Screen refused for ${intent.action}: ${e.message}")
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
