package com.yamtrack.app.ui.settings

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import com.yamtrack.app.BuildConfig
import com.yamtrack.app.R
import com.yamtrack.app.data.model.Result
import com.yamtrack.app.data.model.UserStats
import com.yamtrack.app.databinding.DialogStatsBinding
import com.yamtrack.app.databinding.FragmentSettingsBinding
import com.yamtrack.app.ui.lists.ListsActivity
import com.yamtrack.app.ui.login.LoginActivity
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class SettingsFragment : Fragment() {

    @javax.inject.Inject lateinit var preferencesManager: com.yamtrack.app.data.repository.PreferencesManager
    @javax.inject.Inject lateinit var repository: com.yamtrack.app.data.repository.YamtrackRepository

    /** The account's preferences, once read; null on servers without them. */
    private var accountPreferences: com.yamtrack.app.data.model.AccountPreferences? = null


    private var _binding: FragmentSettingsBinding? = null
    private val binding get() = _binding!!

    private val viewModel: SettingsViewModel by viewModels()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setupUI()
        observeViewModel()
    }

    private fun setupUI() {
        // Server Settings
        binding.layoutServerUrl.setOnClickListener { showServerUrlDialog() }

        // App Settings
        binding.switchDarkMode.isChecked = true
        binding.switchDarkMode.isEnabled = false

        binding.switchAdultContent.setOnCheckedChangeListener { _, isChecked ->
            viewModel.setShowAdultContent(isChecked)
        }

        binding.switchNotifications.setOnCheckedChangeListener { _, isChecked ->
            viewModel.setNotificationsEnabled(isChecked)
        }

        binding.switchHideUnwatched.setOnCheckedChangeListener { _, isChecked ->
            viewModel.setHideUnwatchedEpisodeInfo(isChecked)
        }

        // Which sites' ratings a title's page shows, and where-to-watch prices:
        // the account's on servers that have them, so they match the web.
        updateRatingsSummary()
        binding.layoutRatings.setOnClickListener { showRatingsDialog() }
        binding.layoutPriceQuality.setOnClickListener { showPriceQualityDialog() }
        viewLifecycleOwner.lifecycleScope.launch {
            accountPreferences = repository.getAccountPreferences(refresh = true)
            if (_binding == null) return@launch
            updateRatingsSummary()
            updatePriceQualityRow()
        }
        binding.tvRatingsCredit.setOnClickListener {
            com.yamtrack.app.links.ProviderLauncher.openInBrowser(requireContext(), "https://mdblist.com")
        }

        // Stats
        binding.layoutStats.setOnClickListener { showStatsDialog() }
        binding.layoutLists.setOnClickListener {
            startActivity(Intent(requireContext(), ListsActivity::class.java))
        }

        // Logout
        binding.btnLogout.setOnClickListener { showLogoutConfirmation() }

        // About
        binding.tvVersion.text = getString(R.string.version_format, BuildConfig.VERSION_NAME)
    }

    private fun observeViewModel() {
        viewModel.serverUrl.observe(viewLifecycleOwner) { url ->
            binding.tvServerUrl.text = url
        }

        viewModel.showAdultContent.observe(viewLifecycleOwner) { show ->
            binding.switchAdultContent.isChecked = show
        }

        viewModel.hideUnwatchedEpisodeInfo.observe(viewLifecycleOwner) { hide ->
            if (binding.switchHideUnwatched.isChecked != hide) {
                binding.switchHideUnwatched.isChecked = hide
            }
        }

        viewModel.notificationsEnabled.observe(viewLifecycleOwner) { enabled ->
            binding.switchNotifications.isChecked = enabled
        }

        viewModel.logoutComplete.observe(viewLifecycleOwner) { complete ->
            if (complete) navigateToLogin()
        }
    }

    private fun showServerUrlDialog() {
        val editText = EditText(requireContext()).apply {
            setText(viewModel.serverUrl.value)
            hint = "https://yamtrack.example.com"
            setPadding(48, 32, 48, 32)
        }

        AlertDialog.Builder(requireContext())
            .setTitle(R.string.server_url)
            .setMessage(R.string.server_change_warning)
            .setView(editText)
            .setPositiveButton(R.string.save) { _, _ ->
                val newUrl = editText.text.toString().trim()
                if (newUrl.isNotEmpty()) {
                    viewModel.setServerUrl(newUrl)
                    Toast.makeText(
                        requireContext(),
                        "Server URL updated. Please login again.",
                        Toast.LENGTH_LONG
                    ).show()
                    viewModel.logout()
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .setNeutralButton(R.string.reset_to_default) { _, _ ->
                viewModel.setServerUrl(BuildConfig.DEFAULT_SERVER_URL)
                Toast.makeText(
                    requireContext(),
                    "Server URL reset. Please login again.",
                    Toast.LENGTH_LONG
                ).show()
                viewModel.logout()
            }
            .show()
    }

    private fun showStatsDialog() {
        val dialogBinding = DialogStatsBinding.inflate(layoutInflater)
        val dialog = AlertDialog.Builder(requireContext())
            .setTitle(R.string.stats_title)
            .setView(dialogBinding.root)
            .setPositiveButton(R.string.close, null)
            .create()
        dialog.show()

        val observer = androidx.lifecycle.Observer<Result<UserStats>> { result ->
            when (result) {
                is Result.Loading -> {
                    dialogBinding.progressBar.visibility = View.VISIBLE
                    dialogBinding.tvLoading.visibility = View.VISIBLE
                    dialogBinding.groupContent.visibility = View.GONE
                    dialogBinding.tvError.visibility = View.GONE
                }
                is Result.Success -> {
                    dialogBinding.progressBar.visibility = View.GONE
                    dialogBinding.tvLoading.visibility = View.GONE
                    dialogBinding.tvError.visibility = View.GONE
                    dialogBinding.groupContent.visibility = View.VISIBLE
                    val stats = result.data
                    // /statistics/ has no media_type param, so stats are
                    // shown overall only — no per-type filter.
                    dialogBinding.tvTotal.text = stats.total.toString()
                    dialogBinding.tvCompleted.text = stats.completed.toString()
                    dialogBinding.tvInProgress.text = stats.inProgress.toString()
                    dialogBinding.tvPlanning.text = stats.planning.toString()
                    dialogBinding.tvPaused.text = stats.paused.toString()
                    dialogBinding.tvDropped.text = stats.dropped.toString()
                }
                is Result.Error -> {
                    dialogBinding.progressBar.visibility = View.GONE
                    dialogBinding.tvLoading.visibility = View.GONE
                    dialogBinding.groupContent.visibility = View.GONE
                    dialogBinding.tvError.visibility = View.VISIBLE
                    dialogBinding.tvError.text = result.message
                }
            }
        }
        viewModel.stats.observe(viewLifecycleOwner, observer)
        dialog.setOnDismissListener { viewModel.stats.removeObserver(observer) }

        viewModel.loadStats()
    }

    private fun ratingChoice() = com.yamtrack.app.ui.details.RatingChoice(
        accountPreferences?.ratingSources,
        preferencesManager.hiddenRatingSources(),
    )

    /** "All sites", "None", or the names of the sites shown. */
    private fun updateRatingsSummary() {
        val choice = ratingChoice()
        val shown = choice.shownKnown()
        val summary = when {
            !choice.fromServer && preferencesManager.hiddenRatingSources().isEmpty() ->
                getString(R.string.ratings_all_sites)
            shown.isEmpty() -> getString(R.string.ratings_none)
            else -> shown.joinToString(", ") { it.second }
        }
        binding.tvRatingsSummary.text =
            if (choice.fromServer) getString(R.string.ratings_synced, summary) else summary
    }

    /**
     * Tick the sites whose ratings a title's page shows. Saved to the account
     * on servers that have the preference, else on this phone.
     */
    private fun showRatingsDialog() {
        val sources = com.yamtrack.app.ui.details.RatingFormat.knownSources
        val choice = ratingChoice()
        val checked = BooleanArray(sources.size) { choice.shows(sources[it].first) }
        AlertDialog.Builder(requireContext())
            .setTitle(R.string.ratings_to_show)
            .setMultiChoiceItems(sources.map { it.second }.toTypedArray(), checked) { _, which, isChecked ->
                checked[which] = isChecked
            }
            .setPositiveButton(R.string.save) { _, _ ->
                val ticked = sources.filterIndexed { i, _ -> checked[i] }.map { it.first }.toSet()
                if (choice.fromServer) {
                    saveAccountPreferences(
                        com.yamtrack.app.data.model.AccountPreferencesUpdate(
                            ratingSources = choice.withKnownTicked(ticked)
                        )
                    )
                } else {
                    // Keep any site hidden earlier that this app version doesn't list.
                    val hidden = preferencesManager.hiddenRatingSources()
                    val unlisted = hidden - sources.map { it.first }.toSet()
                    val newlyHidden = sources.map { it.first }.filter { it !in ticked }
                    preferencesManager.setHiddenRatingSources(unlisted + newlyHidden)
                    updateRatingsSummary()
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    /** The account's price qualities, as the server names them, and their labels. */
    private fun priceQualities() = listOf(
        "lowest" to getString(R.string.price_quality_lowest),
        "SD" to "SD",
        "HD" to "HD",
        "4K" to "4K",
    )

    /** Shown only on servers whose preferences have the price quality. */
    private fun updatePriceQualityRow() {
        val quality = accountPreferences?.watchPriceQuality
        val visibility = if (quality != null) View.VISIBLE else View.GONE
        binding.layoutPriceQuality.visibility = visibility
        binding.dividerPriceQuality.visibility = visibility
        binding.tvPriceQualitySummary.text = priceQualities().firstOrNull { it.first == quality }?.second ?: quality
    }

    private fun showPriceQualityDialog() {
        val qualities = priceQualities()
        val current = qualities.indexOfFirst { it.first == accountPreferences?.watchPriceQuality }
        AlertDialog.Builder(requireContext())
            .setTitle(R.string.price_quality_title)
            .setSingleChoiceItems(qualities.map { it.second }.toTypedArray(), current) { dialog, which ->
                dialog.dismiss()
                saveAccountPreferences(
                    com.yamtrack.app.data.model.AccountPreferencesUpdate(watchPriceQuality = qualities[which].first)
                )
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    /** Saves to the account, then shows what the server kept, or why it failed. */
    private fun saveAccountPreferences(update: com.yamtrack.app.data.model.AccountPreferencesUpdate) {
        viewLifecycleOwner.lifecycleScope.launch {
            when (val result = repository.updateAccountPreferences(update)) {
                is Result.Success -> accountPreferences = result.data
                is Result.Error -> Toast.makeText(
                    requireContext(),
                    getString(R.string.settings_save_failed, result.message),
                    Toast.LENGTH_LONG,
                ).show()
                else -> {}
            }
            if (_binding == null) return@launch
            updateRatingsSummary()
            updatePriceQualityRow()
        }
    }

    private fun showLogoutConfirmation() {
        AlertDialog.Builder(requireContext())
            .setTitle(R.string.logout)
            .setMessage(R.string.logout_confirm_message)
            .setPositiveButton(R.string.logout) { _, _ -> viewModel.logout() }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun navigateToLogin() {
        val intent = Intent(requireContext(), LoginActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        startActivity(intent)
        activity?.finish()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
