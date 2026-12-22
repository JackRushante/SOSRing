package com.lorenzomarci.sosring

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.fragment.app.Fragment
import com.lorenzomarci.sosring.databinding.FragmentLocationLogBinding

class LocationLogFragment : Fragment() {

    private var _binding: FragmentLocationLogBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentLocationLogBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        loadLogs()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private fun loadLogs() {
        val prefs = PrefsManager(requireContext())
        val container = binding.locationLogContainer
        container.removeAllViews()

        val logs = prefs.getLocationLogs().filter { it.type in SHOWN_TYPES }
        val dateFormat = java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.getDefault())

        if (logs.isEmpty()) {
            val empty = TextView(requireContext()).apply {
                text = getString(R.string.location_log_empty)
                textSize = 14f
                setTextColor(requireContext().getColor(android.R.color.darker_gray))
                setPadding(0, 16, 0, 16)
            }
            container.addView(empty)
        } else {
            logs.take(50).forEach { entry ->
                val date = dateFormat.format(java.util.Date(entry.timestamp))
                val label = if (entry.type == "incoming_denied") {
                    getString(R.string.location_log_denied, entry.name)
                } else if (entry.type == "incoming_failed") {
                    getString(R.string.location_log_failed, entry.name)
                } else if (entry.type == "followed") {
                    getString(R.string.location_log_followed, entry.name)
                } else {
                    "\u2B07 ${getString(R.string.location_log_incoming, entry.name)}"
                }
                val tv = TextView(requireContext()).apply {
                    text = "$label\n     $date"
                    textSize = 14f
                    setPadding(0, 8, 0, 8)
                }
                container.addView(tv)
            }
        }
        showClosures(dateFormat)
    }

    private fun showClosures(dateFormat: java.text.DateFormat) {
        val closures = AppExitLog.recent(requireContext(), MAX_CLOSURES)
        if (closures.isEmpty()) return
        addClosureRow(getString(R.string.app_exit_title), 24, bold = true)
        closures.forEach { exit ->
            addClosureRow("${getString(closureText(exit.cause))}\n     ${dateFormat.format(java.util.Date(exit.timestamp))}", 8)
        }
    }

    private fun addClosureRow(label: String, topPadding: Int, bold: Boolean = false) {
        binding.locationLogContainer.addView(TextView(requireContext()).apply {
            text = label
            textSize = 14f
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(0, topPadding, 0, 8)
        })
    }

    private fun closureText(cause: ExitCause): Int = when (cause) {
        ExitCause.SYSTEM_MEMORY -> R.string.app_exit_memory
        ExitCause.CRASH -> R.string.app_exit_crash
        ExitCause.NOT_RESPONDING -> R.string.app_exit_not_responding
        ExitCause.STOPPED_BY_USER -> R.string.app_exit_user
        ExitCause.STOPPED_BY_SYSTEM -> R.string.app_exit_system
        ExitCause.UPDATED -> R.string.app_exit_updated
        ExitCause.OTHER -> R.string.app_exit_other
    }

    companion object {
        private const val MAX_CLOSURES = 10

        // "incoming_failed": the request arrived but no position reached the requester.
        private val SHOWN_TYPES = setOf("incoming", "incoming_denied", "incoming_failed", "followed")
    }
}
