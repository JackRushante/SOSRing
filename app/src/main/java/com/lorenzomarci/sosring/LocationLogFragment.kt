package com.lorenzomarci.sosring

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.google.android.material.textview.MaterialTextView
import com.lorenzomarci.sosring.databinding.FragmentLocationLogBinding
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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
        binding.locationLogContainer.removeAllViews()
        val logs = PrefsManager(requireContext()).getLocationLogs().filter { it.type in SHOWN_TYPES }
        val dateFormat = SimpleDateFormat("dd/MM HH:mm", Locale.getDefault())
        if (logs.isEmpty()) addRow(getString(R.string.location_log_empty), null)
        logs.take(MAX_REQUESTS).forEach { entry ->
            addRow(getString(labelOf(entry.type), entry.name), dateFormat.format(Date(entry.timestamp)))
        }
        showClosures(dateFormat)
    }

    private fun labelOf(type: String): Int = when (type) {
        "incoming_denied" -> R.string.location_log_denied
        "incoming_failed" -> R.string.location_log_failed
        "followed" -> R.string.location_log_followed
        else -> R.string.location_log_incoming
    }

    private fun showClosures(dateFormat: SimpleDateFormat) {
        val closures = AppExitLog.recent(requireContext(), MAX_CLOSURES)
        if (closures.isEmpty()) return
        addText(getString(R.string.app_exit_title), R.style.TextAppearance_SOSRing_Section, topDp = 20)
        closures.forEach { addRow(getString(AppExitLog.labelOf(it.cause)), dateFormat.format(Date(it.timestamp))) }
    }

    private fun addRow(label: String, date: String?) {
        addText(label, R.style.TextAppearance_SOSRing_Row, topDp = 10)
        if (date != null) addText(date, R.style.TextAppearance_SOSRing_Detail, topDp = 1)
    }

    private fun addText(content: String, style: Int, topDp: Int) {
        val view = MaterialTextView(requireContext())
        view.setTextAppearance(style)
        view.text = content
        view.setPadding(0, (topDp * resources.displayMetrics.density).toInt(), 0, 0)
        binding.locationLogContainer.addView(view)
    }

    companion object {
        private const val MAX_REQUESTS = 50
        private const val MAX_CLOSURES = 10

        // "incoming_failed": the request arrived but no position reached the requester.
        private val SHOWN_TYPES = setOf("incoming", "incoming_denied", "incoming_failed", "followed")
    }
}
