package com.lorenzomarci.sosring

import android.Manifest
import android.content.res.ColorStateList
import android.content.DialogInterface
import android.content.pm.PackageManager
import android.os.Bundle
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.google.android.material.chip.Chip
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.timepicker.MaterialTimePicker
import com.google.android.material.timepicker.TimeFormat
import com.lorenzomarci.sosring.databinding.FragmentSettingsBinding
import java.util.Calendar

class SettingsFragment : Fragment() {

    private var _binding: FragmentSettingsBinding? = null
    private val binding get() = _binding!!
    private lateinit var prefs: PrefsManager
    private val quietRules = mutableListOf<QuietRule>()
    private var pendingExportPassword: String? = null

    private val exportLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) exportConfig(uri)
    }

    private val importLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) importConfig(uri)
    }

    private val contactsPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        prefs.ringSavedContacts = granted
        if (!granted) {
            Toast.makeText(requireContext(), getString(R.string.saved_contacts_perm_needed), Toast.LENGTH_LONG).show()
        }
        if (_binding != null) bindSavedContacts()
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        prefs = PrefsManager(requireContext())
        setupAppearance()
        setupVolumeSlider()
        CallAlertSettingsUi.bind(binding.callAlertSettings.root, prefs)
        bindSavedContacts()
        setupRespectDnd()
        setupSoundType()
        setupMessageAlerts()
        setupQuietHours()
        setupLocationSharing()
        setupMap()
        setupBackup()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private fun setupAppearance() {
        val swatches = mapOf(
            AppPalette.CORALLO to binding.swatchCorallo,
            AppPalette.PETROLIO to binding.swatchPetrolio,
            AppPalette.GRAFITE to binding.swatchGrafite,
            AppPalette.LAGUNA to binding.swatchLaguna,
            AppPalette.CIPRIA to binding.swatchCipria
        )
        val density = resources.displayMetrics.density
        val selectedWidth = (3 * density).toInt()
        val defaultWidth = (1 * density).toInt()
        val selectedColor = ThemeManager.color(requireContext(), com.google.android.material.R.attr.colorPrimary)
        val defaultColor = ThemeManager.color(requireContext(), com.google.android.material.R.attr.colorOutlineVariant)

        swatches.forEach { (palette, card) ->
            val selected = palette == prefs.themePalette
            card.isChecked = selected
            card.strokeWidth = if (selected) selectedWidth else defaultWidth
            card.strokeColor = if (selected) selectedColor else defaultColor
            card.setOnClickListener {
                if (palette != prefs.themePalette) {
                    prefs.themePalette = palette
                    requireActivity().recreate()
                }
            }
        }

        val checkedMode = when (prefs.themeMode) {
            AppCompatDelegate.MODE_NIGHT_NO -> R.id.btnModeLight
            AppCompatDelegate.MODE_NIGHT_YES -> R.id.btnModeDark
            else -> R.id.btnModeSystem
        }
        binding.toggleThemeMode.check(checkedMode)
        binding.toggleThemeMode.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            val mode = when (checkedId) {
                R.id.btnModeLight -> AppCompatDelegate.MODE_NIGHT_NO
                R.id.btnModeDark -> AppCompatDelegate.MODE_NIGHT_YES
                else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
            }
            if (mode != prefs.themeMode) {
                prefs.themeMode = mode
                ThemeManager.applyNightMode(mode)
            }
        }
    }

    private fun setupVolumeSlider() {
        binding.sliderCallRamp.setMinSeparationValue(CallVolumeRampPolicy.STEP_PERCENT.toFloat())
        bindCallVolume()
        binding.sliderVolume.addOnChangeListener { _, value, _ ->
            prefs.volumePercent = value.toInt()
            renderCallVolume()
            CallAlertSettingsUi.refreshVolume(binding.callAlertSettings.root, prefs)
        }
        binding.sliderCallRamp.addOnChangeListener { slider, _, fromUser ->
            if (!fromUser) return@addOnChangeListener
            prefs.callRamp = CallVolumeRamp(slider.values[0].toInt(), slider.values[1].toInt())
            renderCallVolume()
        }
        binding.switchCallRamp.setOnCheckedChangeListener { _, enabled ->
            prefs.callRampEnabled = enabled
            renderCallVolume()
            CallAlertSettingsUi.refreshVolume(binding.callAlertSettings.root, prefs)
        }
    }

    private fun bindCallVolume() {
        val ramp = prefs.callRamp
        binding.sliderVolume.value = prefs.volumePercent.toFloat()
        binding.sliderCallRamp.values = listOf(ramp.startPercent.toFloat(), ramp.endPercent.toFloat())
        binding.switchCallRamp.isChecked = prefs.callRampEnabled
        renderCallVolume()
    }

    private fun renderCallVolume() {
        val rampEnabled = prefs.callRampEnabled
        val ramp = prefs.callRamp
        binding.tvVolumeValue.text = if (rampEnabled) {
            getString(R.string.call_ramp_value, ramp.startPercent, ramp.endPercent)
        } else {
            "${prefs.volumePercent}%"
        }
        binding.tvCallRampHint.text = getString(R.string.call_ramp_hint, CallVolumeRampPolicy.DURATION_MS / 1000)
        binding.tvCallRampHint.visibility = if (rampEnabled) View.VISIBLE else View.GONE
        binding.sliderCallRamp.visibility = if (rampEnabled) View.VISIBLE else View.GONE
        binding.sliderVolume.visibility = if (rampEnabled) View.GONE else View.VISIBLE
    }

    private fun hasContactsPermission(): Boolean =
        ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED

    private fun bindSavedContacts() {
        binding.switchSavedContacts.setOnCheckedChangeListener(null)
        binding.switchSavedContacts.isChecked = prefs.ringSavedContacts && hasContactsPermission()
        binding.switchSavedContacts.setOnCheckedChangeListener { _, enabled -> setRingSavedContacts(enabled) }
    }

    private fun setRingSavedContacts(enabled: Boolean) {
        if (enabled && !hasContactsPermission()) {
            contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
        } else {
            prefs.ringSavedContacts = enabled
        }
    }

    private fun setupRespectDnd() {
        binding.switchRespectDnd.isChecked = prefs.respectDnd
        binding.switchRespectDnd.setOnCheckedChangeListener { _, enabled -> prefs.respectDnd = enabled }
    }

    private fun setupSoundType() {
        when (prefs.overrideSoundType) {
            PrefsManager.SOUND_TYPE_NOTIFICATION -> binding.rbNotification.isChecked = true
            else -> binding.rbRingtone.isChecked = true
        }

        binding.rgSoundType.setOnCheckedChangeListener { _, checkedId ->
            prefs.overrideSoundType = when (checkedId) {
                R.id.rbNotification -> PrefsManager.SOUND_TYPE_NOTIFICATION
                else -> PrefsManager.SOUND_TYPE_RINGTONE
            }
        }
    }

    private fun setupMessageAlerts() {
        if (!VipMessageAlerts.supported) {
            binding.cardMessageAlerts.visibility = View.GONE
            return
        }
        binding.cardMessageAlerts.visibility = View.VISIBLE
        binding.switchMessageSound.isChecked = prefs.messageSoundEnabled
        updateMessageSoundControls(prefs.messageSoundEnabled)
        binding.switchMessageSound.setOnCheckedChangeListener { _, enabled ->
            prefs.messageSoundEnabled = enabled
            updateMessageSoundControls(enabled)
            if (!enabled) CallMonitorService.getInstance()?.suspendMessageAlert()
        }
        binding.sliderMessageVolume.value = prefs.messageVolumePercent.toFloat()
        binding.tvMessageVolumeValue.text = "${prefs.messageVolumePercent}%"
        binding.sliderMessageVolume.addOnChangeListener { _, value, _ ->
            prefs.messageVolumePercent = value.toInt()
            binding.tvMessageVolumeValue.text = "${value.toInt()}%"
        }
        when (prefs.messageSoundType) {
            PrefsManager.MESSAGE_SOUND_CONTACT -> binding.rbMessageContactSound.isChecked = true
            else -> binding.rbMessageDefaultSound.isChecked = true
        }
        binding.rgMessageSoundType.setOnCheckedChangeListener { _, checkedId ->
            prefs.messageSoundType = when (checkedId) {
                R.id.rbMessageContactSound -> PrefsManager.MESSAGE_SOUND_CONTACT
                else -> PrefsManager.MESSAGE_SOUND_DEFAULT
            }
        }
    }

    private fun updateMessageSoundControls(enabled: Boolean) {
        binding.sliderMessageVolume.isEnabled = enabled
        binding.rgMessageSoundType.isEnabled = enabled
        binding.rbMessageDefaultSound.isEnabled = enabled
        binding.rbMessageContactSound.isEnabled = enabled
        binding.tvMessageVolumeValue.alpha = if (enabled) 1f else 0.45f
        binding.sliderMessageVolume.alpha = if (enabled) 1f else 0.45f
        binding.rgMessageSoundType.alpha = if (enabled) 1f else 0.45f
    }

    private fun setupQuietHours() {
        loadQuietRules()

        binding.btnAddQuietRule.setOnClickListener {
            if (quietRules.size >= PrefsManager.MAX_QUIET_RULES) {
                Toast.makeText(requireContext(), getString(R.string.quiet_max_rules), Toast.LENGTH_SHORT).show()
            } else {
                showAddQuietRuleDialog()
            }
        }
    }

    private fun setupMap() {
        val summary = TrackMapProvider.settingsSummary(requireContext())
        binding.cardMap.visibility = if (summary == null) View.GONE else View.VISIBLE
        binding.tvMapProvider.text = summary
        binding.cardMap.setOnClickListener {
            TrackMapProvider.openSettings(requireContext()) { if (_binding != null) setupMap() }
        }
    }

    private fun setupLocationSharing() {
        if (!Push.supportsServerConfig) {
            binding.cardLocation.visibility = View.GONE
            return
        }
        binding.cardLocation.visibility = View.VISIBLE
        binding.tvLocationServer.text = getString(R.string.location_server_label, prefs.ntfyServerUrl)
        updateLocationNumberUI()

        binding.btnSaveNumber.setOnClickListener {
            if (prefs.ownPhoneNumber.isNotBlank() && !binding.etOwnNumber.isEnabled) {
                binding.etOwnNumber.isEnabled = true
                binding.etOwnNumber.requestFocus()
                binding.btnSaveNumber.text = getString(R.string.location_save)
            } else {
                val number = binding.etOwnNumber.text.toString().trim()
                if (number.startsWith("+") && number.length >= 10) {
                    prefs.ownPhoneNumber = number
                    Toast.makeText(requireContext(), getString(R.string.location_number_saved), Toast.LENGTH_SHORT).show()
                    updateLocationNumberUI()
                    if (prefs.isServiceEnabled) {
                        CallMonitorService.stop(requireContext())
                        CallMonitorService.start(requireContext())
                    }
                    checkNtfyHealth()
                } else {
                    Toast.makeText(requireContext(), getString(R.string.location_number_invalid), Toast.LENGTH_LONG).show()
                }
            }
        }

        binding.etNtfyServer.setText(prefs.ntfyServerUrl)
        binding.btnSaveServer.setOnClickListener {
            val url = binding.etNtfyServer.text.toString().trim()
            if (url.startsWith("http://") || url.startsWith("https://")) {
                prefs.ntfyServerUrl = url
                Toast.makeText(requireContext(), getString(R.string.location_server_saved), Toast.LENGTH_SHORT).show()
                binding.tvLocationServer.text = getString(R.string.location_server_label, url)
                checkNtfyHealth()
                Push.restart(requireContext())
            } else {
                Toast.makeText(requireContext(), getString(R.string.location_server_invalid), Toast.LENGTH_LONG).show()
            }
        }

        binding.etNtfyToken.setText(prefs.ntfyAuthToken)
        binding.btnSaveToken.setOnClickListener {
            prefs.ntfyAuthToken = binding.etNtfyToken.text.toString().trim()
            CallMonitorService.getInstance()?.pushEngine?.resubscribe()
            Toast.makeText(requireContext(), getString(R.string.location_token_saved), Toast.LENGTH_SHORT).show()
            checkNtfyHealth()
        }
    }

    private fun setupBackup() {
        if (!Push.supportsServerConfig) {
            addBackupNoPairingsNote()
        }
        binding.btnExportConfig.setOnClickListener {
            promptExportPassword { password ->
                pendingExportPassword = password
                val timestamp = java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US)
                    .format(java.util.Date())
                exportLauncher.launch("sosring-backup-$timestamp.json")
            }
        }

        binding.btnImportConfig.setOnClickListener {
            com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.backup_import_confirm_title)
                .setMessage(R.string.backup_import_confirm)
                .setPositiveButton(R.string.btn_continue) { _, _ ->
                    importLauncher.launch(arrayOf("application/json", "*/*"))
                }
                .setNegativeButton(R.string.btn_cancel, null)
                .show()
        }
    }

    private fun addBackupNoPairingsNote() {
        val exportButton = binding.btnExportConfig
        val parent = exportButton.parent as? LinearLayout ?: return
        val density = resources.displayMetrics.density
        val note = TextView(requireContext()).apply {
            text = getString(R.string.backup_no_pairings_note)
            textSize = 12f
            setTextColor(requireContext().getColor(R.color.status_missing))
            val bottom = (8 * density).toInt()
            setPadding(0, 0, 0, bottom)
        }
        val index = parent.indexOfChild(exportButton)
        parent.addView(note, index)
    }

    private fun exportConfig(uri: android.net.Uri) {
        val password = pendingExportPassword
        pendingExportPassword = null
        if (password.isNullOrEmpty()) return
        try {
            val config = ConfigExporter.buildConfig(
                passphrase = prefs.userPassphrase,
                passphraseCreatedAt = prefs.passphraseCreatedAt,
                ownPhoneNumber = prefs.ownPhoneNumber,
                ntfyServerUrl = prefs.ntfyServerUrl,
                ntfyAuthToken = prefs.ntfyAuthToken,
                volumePercent = prefs.volumePercent,
                overrideSoundType = prefs.overrideSoundType,
                messageVolumePercent = prefs.messageVolumePercent,
                messageSoundEnabled = prefs.messageSoundEnabled,
                messageSoundType = prefs.messageSoundType,
                contacts = prefs.getContacts(),
                quietRules = prefs.getQuietRules(),
                callAlertMode = prefs.callAlertMode,
                repeatCallWindowMinutes = prefs.repeatCallWindowMinutes,
                escalateCallVolume = prefs.escalateCallVolume,
                callRampEnabled = prefs.callRampEnabled,
                callRamp = prefs.callRamp,
                ringSavedContacts = prefs.ringSavedContacts,
                respectDnd = prefs.respectDnd
            )
            val envelope = ConfigCrypto.encrypt(ConfigExporter.export(config), password)
            requireContext().contentResolver.openOutputStream(uri)?.use { os ->
                os.write(envelope.toByteArray(Charsets.UTF_8))
            }
            Toast.makeText(requireContext(), getString(R.string.backup_export_success), Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(requireContext(), getString(R.string.backup_export_failed, e.message ?: "unknown"), Toast.LENGTH_LONG).show()
        }
    }

    private fun promptExportPassword(onConfirmed: (String) -> Unit) {
        val ctx = requireContext()
        val pad = (24 * resources.displayMetrics.density).toInt()
        val passField = TextInputEditText(ctx).apply {
            hint = getString(R.string.backup_password_hint)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val confirmField = TextInputEditText(ctx).apply {
            hint = getString(R.string.backup_password_confirm_hint)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val container = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, 0)
            addView(passField)
            addView(confirmField)
        }
        val dialog = MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.backup_export_confirm_title)
            .setMessage(R.string.backup_export_confirm)
            .setView(container)
            .setPositiveButton(R.string.backup_export, null)
            .setNegativeButton(R.string.btn_cancel, null)
            .show()
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener {
            val p = passField.text?.toString().orEmpty()
            val c = confirmField.text?.toString().orEmpty()
            when {
                p.isEmpty() -> Toast.makeText(ctx, R.string.backup_password_empty, Toast.LENGTH_SHORT).show()
                p != c -> Toast.makeText(ctx, R.string.backup_password_mismatch, Toast.LENGTH_SHORT).show()
                else -> {
                    dialog.dismiss()
                    onConfirmed(p)
                }
            }
        }
    }

    private fun promptImportPassword(onEntered: (String) -> Unit) {
        val ctx = requireContext()
        val pad = (24 * resources.displayMetrics.density).toInt()
        val passField = TextInputEditText(ctx).apply {
            hint = getString(R.string.backup_password_hint)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val container = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, 0)
            addView(passField)
        }
        MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.backup_import_password_title)
            .setMessage(R.string.backup_import_password_message)
            .setView(container)
            .setPositiveButton(R.string.btn_save) { _, _ -> onEntered(passField.text?.toString().orEmpty()) }
            .setNegativeButton(R.string.btn_cancel, null)
            .show()
    }

    private fun importConfig(uri: android.net.Uri) {
        try {
            val text = requireContext().contentResolver.openInputStream(uri)?.use { isr ->
                isr.bufferedReader(Charsets.UTF_8).readText()
            } ?: return

            if (!ConfigCrypto.isEncryptedEnvelope(text)) {
                Toast.makeText(requireContext(), getString(R.string.backup_import_legacy_rejected), Toast.LENGTH_LONG).show()
                return
            }

            promptImportPassword { password ->
                Thread {
                    val plaintext = ConfigCrypto.decrypt(text, password)
                    val config = plaintext?.let { ConfigExporter.import(it) }
                    activity?.runOnUiThread {
                        if (_binding == null) return@runOnUiThread
                        when {
                            plaintext == null -> Toast.makeText(requireContext(), getString(R.string.backup_import_wrong_password), Toast.LENGTH_LONG).show()
                            config == null -> Toast.makeText(requireContext(), getString(R.string.backup_import_failed), Toast.LENGTH_LONG).show()
                            else -> applyImportedConfig(config)
                        }
                    }
                }.start()
            }
        } catch (e: Exception) {
            Toast.makeText(requireContext(), getString(R.string.backup_import_failed), Toast.LENGTH_LONG).show()
        }
    }

    private fun applyImportedConfig(config: AppConfig) {
        config.passphrase?.let { prefs.userPassphrase = it }
        if (config.passphraseCreatedAt > 0) prefs.passphraseCreatedAt = config.passphraseCreatedAt
        if (config.ownPhoneNumber.isNotBlank()) prefs.ownPhoneNumber = config.ownPhoneNumber
        if (config.ntfyServerUrl.isNotBlank()) prefs.ntfyServerUrl = config.ntfyServerUrl
        prefs.ntfyAuthToken = config.ntfyAuthToken
        prefs.volumePercent = config.volumePercent
        prefs.overrideSoundType = config.overrideSoundType
        prefs.messageVolumePercent = config.messageVolumePercent
        prefs.messageSoundEnabled = config.messageSoundEnabled
        prefs.messageSoundType = config.messageSoundType
        prefs.callAlertMode = config.callAlertMode
        prefs.repeatCallWindowMinutes = config.repeatCallWindowMinutes
        prefs.escalateCallVolume = config.escalateCallVolume
        config.callRampEnabled?.let { prefs.callRampEnabled = it }
        config.callRamp?.let { prefs.callRamp = it }
        if (config.callRampEnabled != null) prefs.callRampPromptPending = false
        bindCallVolume()
        CallAlertSettingsUi.bind(binding.callAlertSettings.root, prefs)
        setRingSavedContacts(config.ringSavedContacts)
        bindSavedContacts()
        prefs.respectDnd = config.respectDnd
        binding.switchRespectDnd.isChecked = config.respectDnd
        prefs.saveContacts(config.contacts)
        LastPositionStore(requireContext()).keepOnly(config.contacts.map { it.number })
        prefs.saveQuietRules(config.quietRules)

        Toast.makeText(requireContext(), getString(R.string.backup_import_success), Toast.LENGTH_SHORT).show()

        if (prefs.isServiceEnabled) {
            CallMonitorService.stop(requireContext())
            CallMonitorService.start(requireContext())
        }
    }

    private fun updateLocationNumberUI() {
        val saved = prefs.ownPhoneNumber
        if (saved.isNotBlank()) {
            binding.etOwnNumber.setText(saved)
            binding.etOwnNumber.isEnabled = false
            binding.btnSaveNumber.text = getString(R.string.location_edit)
            checkNtfyHealth()
        } else {
            binding.etOwnNumber.setText("")
            binding.etOwnNumber.isEnabled = true
            binding.btnSaveNumber.text = getString(R.string.location_save)
            binding.layoutLocationStatus.visibility = View.GONE
        }
    }

    private fun checkNtfyHealth() {
        binding.layoutLocationStatus.visibility = View.VISIBLE
        binding.tvLocationStatus.text = getString(R.string.location_status_checking)
        binding.ivLocationStatus.setImageResource(android.R.drawable.ic_popup_sync)
        binding.ivLocationStatus.imageTintList = ColorStateList.valueOf(
            ThemeManager.color(requireContext(), R.attr.tokenAccent)
        )

        Thread {
            val status = Push.verifySetup(requireContext())
            activity?.runOnUiThread {
                if (_binding == null) return@runOnUiThread
                renderNtfyStatus(status)
            }
        }.start()
    }

    private fun renderNtfyStatus(status: PushSetupStatus) {
        val keyMissing = !CryptoHelper.isConfigured()
        val success = status == PushSetupStatus.CONNECTED_AUTH ||
            status == PushSetupStatus.CONNECTED_NO_AUTH

        binding.ivLocationStatus.setImageResource(
            if (success && !keyMissing) android.R.drawable.presence_online else android.R.drawable.presence_busy
        )
        binding.ivLocationStatus.imageTintList = ColorStateList.valueOf(
            ThemeManager.color(
                requireContext(),
                if (success && !keyMissing) R.attr.tokenStatusOk else com.google.android.material.R.attr.colorError
            )
        )
        binding.tvLocationStatus.setTextColor(
            ThemeManager.color(
                requireContext(),
                if (success && !keyMissing) R.attr.tokenStatusOk else com.google.android.material.R.attr.colorError
            )
        )

        binding.tvLocationStatus.text = when {
            status == PushSetupStatus.CONNECTED_NO_AUTH_TOKEN_IGNORED && keyMissing -> getString(R.string.location_status_token_ignored_key_missing)
            status == PushSetupStatus.CONNECTED_NO_AUTH_TOKEN_IGNORED -> getString(R.string.location_status_token_ignored)
            status == PushSetupStatus.CONNECTED_AUTH && keyMissing -> getString(R.string.location_status_ok_auth_key_missing)
            status == PushSetupStatus.CONNECTED_NO_AUTH && keyMissing -> getString(R.string.location_status_ok_no_auth_key_missing)
            status == PushSetupStatus.CONNECTED_AUTH -> getString(R.string.location_status_ok_auth)
            status == PushSetupStatus.CONNECTED_NO_AUTH -> getString(R.string.location_status_ok_no_auth)
            status == PushSetupStatus.RATE_LIMITED -> getString(R.string.location_status_rate_limited)
            status == PushSetupStatus.TOKEN_REQUIRED -> getString(R.string.location_status_token_required)
            status == PushSetupStatus.TOKEN_REJECTED -> getString(R.string.location_status_token_rejected)
            status == PushSetupStatus.MISSING_OWN_NUMBER -> getString(R.string.location_no_number)
            status == PushSetupStatus.INVALID_URL -> getString(R.string.location_server_invalid)
            status == PushSetupStatus.SERVER_UNREACHABLE -> getString(R.string.location_status_fail)
            else -> getString(R.string.location_status_fail)
        }
    }

    private fun loadQuietRules() {
        quietRules.clear()
        quietRules.addAll(prefs.getQuietRules())
        refreshQuietRulesUI()
    }

    private fun refreshQuietRulesUI() {
        val container = binding.quietRulesContainer
        container.removeAllViews()

        quietRules.forEachIndexed { index, rule ->
            val itemView = LayoutInflater.from(requireContext()).inflate(R.layout.item_quiet_rule, container, false)
            val tvDays = itemView.findViewById<TextView>(R.id.tvRuleDays)
            val tvTime = itemView.findViewById<TextView>(R.id.tvRuleTime)
            val btnDelete = itemView.findViewById<ImageButton>(R.id.btnDeleteRule)

            tvDays.text = formatRuleDays(rule)
            tvTime.text = formatRuleTime(rule)
            btnDelete.setOnClickListener { deleteQuietRule(index, rule) }
            container.addView(itemView)
        }

        binding.btnAddQuietRule.isEnabled = quietRules.size < PrefsManager.MAX_QUIET_RULES
    }

    private fun formatRuleDays(rule: QuietRule): String {
        if (rule.days.size == 7) return getString(R.string.quiet_every_day)
        val dayNames = mapOf(
            Calendar.MONDAY to getString(R.string.day_mon),
            Calendar.TUESDAY to getString(R.string.day_tue),
            Calendar.WEDNESDAY to getString(R.string.day_wed),
            Calendar.THURSDAY to getString(R.string.day_thu),
            Calendar.FRIDAY to getString(R.string.day_fri),
            Calendar.SATURDAY to getString(R.string.day_sat),
            Calendar.SUNDAY to getString(R.string.day_sun)
        )
        val orderedDays = listOf(
            Calendar.MONDAY, Calendar.TUESDAY, Calendar.WEDNESDAY,
            Calendar.THURSDAY, Calendar.FRIDAY, Calendar.SATURDAY, Calendar.SUNDAY
        )
        val sorted = orderedDays.filter { it in rule.days }
        if (sorted.size >= 2) {
            val first = orderedDays.indexOf(sorted.first())
            val last = orderedDays.indexOf(sorted.last())
            if (last - first + 1 == sorted.size) {
                return "${dayNames[sorted.first()]}-${dayNames[sorted.last()]}"
            }
        }
        return sorted.mapNotNull { dayNames[it] }.joinToString(", ")
    }

    private fun formatRuleTime(rule: QuietRule): String {
        val from = String.format("%02d:%02d", rule.startHour, rule.startMinute)
        val to = String.format("%02d:%02d", rule.endHour, rule.endMinute)
        val crossMidnight = rule.endHour * 60 + rule.endMinute <= rule.startHour * 60 + rule.startMinute
        return if (crossMidnight) "$from - $to ${getString(R.string.quiet_next_day)}" else "$from - $to"
    }

    private fun deleteQuietRule(index: Int, rule: QuietRule) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(getString(R.string.quiet_delete_title))
            .setMessage(getString(R.string.quiet_delete_msg,
                formatRuleDays(rule),
                String.format("%02d:%02d", rule.startHour, rule.startMinute),
                String.format("%02d:%02d", rule.endHour, rule.endMinute)))
            .setPositiveButton(getString(R.string.btn_remove)) { _, _ ->
                quietRules.removeAt(index)
                prefs.saveQuietRules(quietRules)
                refreshQuietRulesUI()
            }
            .setNegativeButton(getString(R.string.btn_cancel), null)
            .show()
    }

    private fun showAddQuietRuleDialog() {
        val view = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_quiet_rule, null)
        val chipMap = mapOf(
            Calendar.MONDAY to view.findViewById<Chip>(R.id.chipMon),
            Calendar.TUESDAY to view.findViewById<Chip>(R.id.chipTue),
            Calendar.WEDNESDAY to view.findViewById<Chip>(R.id.chipWed),
            Calendar.THURSDAY to view.findViewById<Chip>(R.id.chipThu),
            Calendar.FRIDAY to view.findViewById<Chip>(R.id.chipFri),
            Calendar.SATURDAY to view.findViewById<Chip>(R.id.chipSat),
            Calendar.SUNDAY to view.findViewById<Chip>(R.id.chipSun)
        )
        val btnFrom = view.findViewById<com.google.android.material.button.MaterialButton>(R.id.btnFromTime)
        val btnTo = view.findViewById<com.google.android.material.button.MaterialButton>(R.id.btnToTime)
        val tvHint = view.findViewById<TextView>(R.id.tvCrossMidnightHint)
        var fromHour = 9; var fromMinute = 0
        var toHour = 18; var toMinute = 0
        btnFrom.text = String.format("%02d:%02d", fromHour, fromMinute)
        btnTo.text = String.format("%02d:%02d", toHour, toMinute)

        fun updateHint() {
            val startMin = fromHour * 60 + fromMinute
            val endMin = toHour * 60 + toMinute
            tvHint.visibility = if (endMin <= startMin) View.VISIBLE else View.GONE
        }

        btnFrom.setOnClickListener {
            MaterialTimePicker.Builder()
                .setTimeFormat(TimeFormat.CLOCK_24H)
                .setHour(fromHour).setMinute(fromMinute)
                .setTitleText(getString(R.string.quiet_from))
                .build().apply {
                    addOnPositiveButtonClickListener {
                        fromHour = hour; fromMinute = minute
                        btnFrom.text = String.format("%02d:%02d", hour, minute)
                        updateHint()
                    }
                }.show(childFragmentManager, "from_time")
        }

        btnTo.setOnClickListener {
            MaterialTimePicker.Builder()
                .setTimeFormat(TimeFormat.CLOCK_24H)
                .setHour(toHour).setMinute(toMinute)
                .setTitleText(getString(R.string.quiet_to))
                .build().apply {
                    addOnPositiveButtonClickListener {
                        toHour = hour; toMinute = minute
                        btnTo.text = String.format("%02d:%02d", hour, minute)
                        updateHint()
                    }
                }.show(childFragmentManager, "to_time")
        }

        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(getString(R.string.quiet_new_rule_title))
            .setView(view)
            .setPositiveButton(getString(R.string.btn_save), null)
            .setNegativeButton(getString(R.string.btn_cancel), null)
            .show()

        dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener {
            val selectedDays = chipMap.filter { it.value.isChecked }.keys
            if (!QuietRuleValidator.isValid(selectedDays, fromHour, fromMinute, toHour, toMinute)) {
                Toast.makeText(requireContext(), getString(R.string.quiet_invalid_rule), Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val rule = QuietRule(selectedDays, fromHour, fromMinute, toHour, toMinute)
            quietRules.add(rule)
            prefs.saveQuietRules(quietRules)
            if (prefs.isInQuietPeriod()) CallMonitorService.getInstance()?.suspendActiveAlert()
            refreshQuietRulesUI()
            dialog.dismiss()
        }
    }
}
