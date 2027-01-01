package com.glassprint.scanner.app.presentation.settings

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.ImageView
import androidx.fragment.app.Fragment
import com.glassprint.scanner.app.App
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.databinding.FragmentSettingsBinding
import com.glassprint.scanner.app.presentation.language.LanguageBottomSheet
import androidx.core.net.toUri
import com.glassprint.scanner.app.presentation.print.PrintHistoryActivity
import com.glassprint.scanner.app.util.ThemeManager
import com.glassprint.scanner.app.util.ui.OptionPickerBottomSheet
import com.glassprint.scanner.app.util.ui.PickerOption

class SettingsFragment : Fragment() {

    private var _binding: FragmentSettingsBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val items = listOf(
            Triple(binding.itemAppearance.root, R.string.appearance, R.drawable.ic_set_theme),
            Triple(binding.itemPrintHistory.root, R.string.print_history_title, R.drawable.ic_history),
            Triple(binding.itemLanguage.root, R.string.change_language, R.drawable.ic_set_language),
            Triple(binding.itemHowConnect.root, R.string.how_to_connect, R.drawable.ic_set_wifi),
            Triple(binding.itemReportIssue.root, R.string.report_an_issue, R.drawable.ic_set_bug),
            Triple(binding.itemSendLove.root, R.string.send_love, R.drawable.ic_set_heart),
            Triple(binding.itemTerms.root, R.string.terms_of_use, R.drawable.ic_set_doc),
            Triple(binding.itemPrivacy.root, R.string.privacy_policy, R.drawable.ic_set_shield),
            Triple(binding.itemShareApp.root, R.string.share_app, R.drawable.ic_set_share),
            Triple(binding.itemMoreApps.root, R.string.more_apps, R.drawable.ic_set_apps)
        )
        // Rows, tiles and links are different layouts that share the same view ids
        for ((item, stringId, iconId) in items) {
            item.findViewById<TextView>(R.id.tv_settings_label).setText(stringId)
            item.findViewById<ImageView>(R.id.iv_settings_icon).setImageResource(iconId)
        }

        showThemeValue()
        binding.itemPrintHistory.root.setOnClickListener {
            startActivity(Intent(requireContext(), PrintHistoryActivity::class.java))
        }
        binding.itemAppearance.root.setOnClickListener { showThemePicker() }

        binding.itemPrivacy.root.setOnClickListener {
            openUrl("https://sites.google.com/view/hivemindapps/privacy-policy")
        }

        binding.itemTerms.root.setOnClickListener {
            openUrl("https://sites.google.com/view/hivemindapps/terms-and-conditions")
        }

        binding.itemHowConnect.root.setOnClickListener {
            openUrl(getString(R.string.url_how_to_connect))
        }

        binding.itemMoreApps.root.setOnClickListener {
            openUrl(getString(R.string.url_more_apps))
        }

        binding.itemReportIssue.root.setOnClickListener {
            val intent = Intent(Intent.ACTION_SENDTO).apply {
                data = "mailto:".toUri()
                putExtra(Intent.EXTRA_EMAIL, arrayOf(getString(R.string.email_support)))
                putExtra(Intent.EXTRA_SUBJECT, getString(R.string.email_subject_report))
                putExtra(Intent.EXTRA_TEXT, reportBody())
            }
            startActivity(Intent.createChooser(intent, getString(R.string.chooser_send_report)))
        }

        binding.itemSendLove.root.setOnClickListener {
            openPlayStorePage()
        }

        binding.itemShareApp.root.setOnClickListener {
            val packageName = requireContext().packageName
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, getString(R.string.share_app_text, packageName))
            }
            startActivity(Intent.createChooser(intent, null))
        }

        binding.itemLanguage.root.setOnClickListener {
            LanguageBottomSheet().show(childFragmentManager, LanguageBottomSheet.TAG)
        }
    }

    private fun themeLabel(mode: String) = getString(
        when (mode) {
            ThemeManager.MODE_LIGHT -> R.string.theme_light
            ThemeManager.MODE_DARK -> R.string.theme_dark
            else -> R.string.theme_system
        }
    )

    private fun showThemeValue() {
        binding.itemAppearance.tvSettingsValue.text = themeLabel(ThemeManager.savedMode())
        binding.itemAppearance.tvSettingsValue.visibility = View.VISIBLE
    }

    private fun showThemePicker() {
        val pickerTitle = getString(R.string.appearance)
        val pickerSubtitle = getString(R.string.appearance_subtitle)
        val pickerOptions = listOf(
            PickerOption(ThemeManager.MODE_SYSTEM, getString(R.string.theme_system), getString(R.string.theme_system_desc), R.drawable.ic_set_auto),
            PickerOption(ThemeManager.MODE_LIGHT, getString(R.string.theme_light), getString(R.string.theme_light_desc), R.drawable.ic_set_light),
            PickerOption(ThemeManager.MODE_DARK, getString(R.string.theme_dark), getString(R.string.theme_dark_desc), R.drawable.ic_set_dark)
        )
        OptionPickerBottomSheet().apply {
            title = pickerTitle
            subtitle = pickerSubtitle
            options = pickerOptions
            selectedId = ThemeManager.savedMode()
            onSelected = { option ->
                if (option.id != ThemeManager.savedMode()) ThemeManager.setMode(option.id)
                // Nothing is recreated when the look stays the same (system already light, "Light" picked)
                if (this@SettingsFragment.view != null) showThemeValue()
            }
        }.show(childFragmentManager, OptionPickerBottomSheet.TAG)
    }

    private fun reportBody(): String {
        val ctx = requireContext()
        val version = runCatching {
            val info = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
            "${info.versionName} (${androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(info)})"
        }.getOrDefault("?")
        val device = "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}"
        return getString(R.string.email_body_report, version, device, android.os.Build.VERSION.RELEASE)
    }

    private fun openUrl(url: String) {
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }

    private fun openPlayStorePage() {
        val packageName = requireContext().packageName
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$packageName")))
        } catch (_: android.content.ActivityNotFoundException) {
            startActivity(
                Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("https://play.google.com/store/apps/details?id=$packageName")
                )
            )
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
