package com.glassprint.scanner.app.presentation.contacts

import com.glassprint.scanner.app.util.ui.UiFeedback
import com.glassprint.scanner.app.util.ui.FeedbackKind
import com.glassprint.scanner.app.util.ui.PermissionHelper
import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DividerItemDecoration
import androidx.recyclerview.widget.LinearLayoutManager
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.databinding.ActivityContactsBinding
import com.glassprint.scanner.app.util.showSavePdfDialog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ContactsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityContactsBinding
    private val viewModel: ContactsViewModel by viewModels()
    private lateinit var adapter: ContactsAdapter

    // Prevents the Select All checkbox listener from firing when we set it programmatically
    private var updatingSelectAll = false

    private val requestPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            loadContacts()
        } else {
            showEmpty(getString(R.string.contacts_permission_denied))
            if (PermissionHelper.isPermanentlyDenied(this, Manifest.permission.READ_CONTACTS)) {
                PermissionHelper.showOpenSettings(this, R.string.perm_contacts_denied)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityContactsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnBack.setOnClickListener { finish() }

        setupRecyclerView()
        setupSearch()
        setupSelectAll()
        setupPrintButton()
        observeViewModel()
        checkPermissionAndLoad()

    }

    private fun setupRecyclerView() {
        adapter = ContactsAdapter { selectedCount, totalCount ->
            updateSelectionUi(selectedCount, totalCount)
        }
        binding.rvContacts.layoutManager = LinearLayoutManager(this)
        binding.rvContacts.addItemDecoration(
            DividerItemDecoration(this, DividerItemDecoration.VERTICAL)
        )
        binding.rvContacts.adapter = adapter
    }

    private fun setupSearch() {
        binding.etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                viewModel.search(s?.toString().orEmpty())
            }
        })
    }

    private fun setupSelectAll() {
        binding.checkboxSelectAll.setOnCheckedChangeListener { _, isChecked ->
            if (updatingSelectAll) return@setOnCheckedChangeListener
            adapter.selectAll(isChecked)
        }
    }

    private fun setupPrintButton() {
        binding.btnPrintContacts.setOnClickListener {
            val selected = adapter.getSelectedContacts()
            if (selected.isEmpty()) {
                UiFeedback.show(this, R.string.toast_select_contact, FeedbackKind.WARNING)
                return@setOnClickListener
            }

            generateAndPreview(selected)
        }
    }

    private fun observeViewModel() {
        viewModel.isLoading.observe(this) { loading ->
            binding.progressLoading.visibility = if (loading) View.VISIBLE else View.GONE
            if (loading) {
                binding.rvContacts.visibility = View.GONE
                binding.layoutEmpty.visibility = View.GONE
            }
        }

        viewModel.contacts.observe(this) { contacts ->
            adapter.submitList(contacts)
            if (viewModel.isLoading.value == true) return@observe
            if (contacts.isEmpty()) {
                binding.rvContacts.visibility = View.GONE
                binding.layoutEmpty.visibility = View.VISIBLE
            } else {
                binding.rvContacts.visibility = View.VISIBLE
                binding.layoutEmpty.visibility = View.GONE
            }
        }
    }

    private fun checkPermissionAndLoad() {
        PermissionHelper.requestWithRationale(
            this, Manifest.permission.READ_CONTACTS, requestPermission,
            R.string.perm_contacts_title, R.string.perm_contacts_msg, R.drawable.ic_person
        ) { loadContacts() }
    }

    private fun loadContacts() {
        viewModel.loadContacts(contentResolver)
    }

    private fun updateSelectionUi(selectedCount: Int, totalCount: Int) {
        binding.tvSelectedCount.text = if (selectedCount == 0) {
            getString(R.string.select_all)
        } else {
            getString(R.string.contacts_selected_of_total, selectedCount, totalCount)
        }

        updatingSelectAll = true
        binding.checkboxSelectAll.isChecked = totalCount > 0 && selectedCount == totalCount
        updatingSelectAll = false
    }

    private fun showEmpty(message: String) {
        binding.progressLoading.visibility = View.GONE
        binding.rvContacts.visibility = View.GONE
        binding.layoutEmpty.visibility = View.VISIBLE
        binding.layoutEmpty.setTitle(message)
        binding.layoutEmpty.setMessage(null as CharSequence?)
        binding.layoutEmpty.setAction(R.string.perm_open_settings) { PermissionHelper.openAppSettings(this) }
    }

    private fun generateAndPreview(contacts: List<Contact>) {
        binding.btnPrintContacts.isEnabled = false
        CoroutineScope(Dispatchers.IO).launch {
            val file = try {
                ContactsPdfGenerator.generate(this@ContactsActivity, contacts)
            } catch (_: Exception) { null }
            withContext(Dispatchers.Main) {
                binding.btnPrintContacts.isEnabled = true
                if (file != null) {
                    startActivity(com.glassprint.scanner.app.presentation.pdf.PdfPreviewActivity.createIntent(this@ContactsActivity, file, "Contacts"))
                } else {
                    UiFeedback.show(this@ContactsActivity, R.string.pdf_generation_failed, FeedbackKind.ERROR)
                }
            }
        }
    }
}
