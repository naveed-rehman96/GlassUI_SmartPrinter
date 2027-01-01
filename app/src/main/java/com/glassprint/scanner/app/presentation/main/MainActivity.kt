package com.glassprint.scanner.app.presentation.main

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.View
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.fragment.app.Fragment
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.databinding.ActivityMainBinding
import com.glassprint.scanner.app.presentation.home.HomeFragment
import com.glassprint.scanner.app.presentation.scanned.ScannedFragment
import com.glassprint.scanner.app.presentation.settings.SettingsFragment
import com.glassprint.scanner.app.presentation.tools.ToolsFragment
import com.glassprint.scanner.app.util.ExitAppDialog
import com.glassprint.scanner.app.util.HomeActivityVMCallbacks
import com.glassprint.scanner.app.util.ui.FeedbackKind
import com.glassprint.scanner.app.util.ui.ScreenUtil
import com.glassprint.scanner.app.util.ui.UiFeedback
import kotlin.system.exitProcess

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding

    private lateinit var homeFragment: Fragment
    private lateinit var toolsFragment: Fragment
    private lateinit var scannedFragment: Fragment
    private lateinit var settingsFragment: Fragment

    private lateinit var activeFragment: Fragment

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ScreenUtil.applyOrientationPolicy(this)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.bottomNav) { v, insets ->
            v.setPadding(v.paddingLeft, v.paddingTop, v.paddingRight, 0)
            insets
        }

        // Lists scroll underneath the floating navigation but can always be scrolled clear of it.
        binding.root.viewTreeObserver.addOnGlobalLayoutListener { keepContentClearOfNavigation() }

        val fm = supportFragmentManager
        if (savedInstanceState == null) {
            homeFragment = HomeFragment()
            toolsFragment = ToolsFragment()
            scannedFragment = ScannedFragment()
            settingsFragment = SettingsFragment()
            fm.beginTransaction().apply {
                add(R.id.fragment_container, homeFragment, TAG_HOME)
                add(R.id.fragment_container, toolsFragment, TAG_TOOLS)
                add(R.id.fragment_container, scannedFragment, TAG_SCANNED)
                add(R.id.fragment_container, settingsFragment, TAG_SETTINGS)
                hide(toolsFragment)
                hide(scannedFragment)
                hide(settingsFragment)
            }.commit()
            activeFragment = homeFragment
        } else {
            // After recreation (theme / language change, rotation) the FragmentManager already holds
            // the fragments; reuse those instances and keep whichever tab was visible.
            homeFragment = fm.findFragmentByTag(TAG_HOME) ?: HomeFragment()
            toolsFragment = fm.findFragmentByTag(TAG_TOOLS) ?: ToolsFragment()
            scannedFragment = fm.findFragmentByTag(TAG_SCANNED) ?: ScannedFragment()
            settingsFragment = fm.findFragmentByTag(TAG_SETTINGS) ?: SettingsFragment()
            activeFragment = listOf(homeFragment, toolsFragment, scannedFragment, settingsFragment)
                .firstOrNull { it.isAdded && !it.isHidden } ?: homeFragment
        }

        binding.bottomNav.setOnItemSelectedListener { item ->
            val target = when (item.itemId) {
                R.id.nav_home -> homeFragment
                R.id.nav_tools -> toolsFragment
                R.id.nav_scanned -> scannedFragment
                R.id.nav_settings -> settingsFragment
                else -> return@setOnItemSelectedListener false
            }
            if (target !== activeFragment) {
                supportFragmentManager.beginTransaction()
                    .hide(activeFragment)
                    .show(target)
                    .commit()
                activeFragment = target
            }
            true
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (activeFragment !== homeFragment) {
                    binding.bottomNav.selectedItemId = R.id.nav_home
                } else {
                    //isEnabled = false
                    handleBackPressed()

                }
            }
        })
        showHomeMessage(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // Sent by homeIntent(): back to Home, with the result of what was just saved.
        binding.bottomNav.selectedItemId = R.id.nav_home
        showHomeMessage(intent)
    }

    private fun keepContentClearOfNavigation() {
        val container = binding.fragmentContainer
        val gap = resources.getDimensionPixelSize(R.dimen.space_m)
        val covered = (container.bottom - binding.navPanel.top + gap).coerceAtLeast(0)
        for (i in 0 until container.childCount) {
            val scroller = container.getChildAt(i).findViewWithTag<View>(TAG_UNDER_NAVIGATION) ?: continue
            if (scroller.paddingBottom != covered) {
                scroller.setPadding(scroller.paddingLeft, scroller.paddingTop, scroller.paddingRight, covered)
            }
        }
    }

    private fun showHomeMessage(intent: Intent) {
        val message = intent.getStringExtra(EXTRA_HOME_MESSAGE) ?: return
        intent.removeExtra(EXTRA_HOME_MESSAGE)
        binding.root.post { UiFeedback.show(this, message, FeedbackKind.SUCCESS) }
    }


    private fun handleBackPressed() {
        Log.d("handleBackPressed11", "handleBackPressed: ")
        try {

            val closeAppDialog = ExitAppDialog(this@MainActivity)
            closeAppDialog.exitAppDialogCallbacks = object : HomeActivityVMCallbacks {
                override fun getCloseAppDialog() {
                    finish()
                    exitProcess(0)
                }

                override fun notExitApp() {
                    // The dialog closes itself; nothing else to do.
                }
            }
            closeAppDialog.showDialog()

        } catch (ex: Exception) {
            Log.e("MainActivity", "Error showing exit dialog: ${ex.message}")
            ex.printStackTrace()
        }
    }

    companion object {
        private const val EXTRA_HOME_MESSAGE = "extra_home_message"

        /**
         * Takes the user back to the Home tab and closes every screen above it. Used after a
         * document has been saved, so the flow always ends in the same place.
         */
        fun homeIntent(context: Context, message: String? = null): Intent =
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .apply { if (message != null) putExtra(EXTRA_HOME_MESSAGE, message) }
        /** android:tag of the scrolling view in each tab, see [keepContentClearOfNavigation]. */
        private const val TAG_UNDER_NAVIGATION = "under_navigation"
        private const val TAG_HOME = "frag_home"
        private const val TAG_TOOLS = "frag_tools"
        private const val TAG_SCANNED = "frag_scanned"
        private const val TAG_SETTINGS = "frag_settings"
    }


    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            com.glassprint.scanner.app.presentation.clipboard.ClipboardStorageManager(this)
                .autoCaptureFromSystemClipboard(this)
        }
    }
}
