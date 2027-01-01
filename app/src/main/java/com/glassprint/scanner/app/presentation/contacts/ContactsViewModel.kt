package com.glassprint.scanner.app.presentation.contacts

import android.content.ContentResolver
import android.provider.ContactsContract
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ContactsViewModel : ViewModel() {

    private val allContacts = mutableListOf<Contact>()
    private var searchQuery = ""

    private val _contacts = MutableLiveData<List<Contact>>(emptyList())
    val contacts: LiveData<List<Contact>> = _contacts

    private val _isLoading = MutableLiveData(false)
    val isLoading: LiveData<Boolean> = _isLoading

    fun loadContacts(contentResolver: ContentResolver) {
        _isLoading.value = true
        viewModelScope.launch(Dispatchers.IO) {
            val fetched = fetchFromDevice(contentResolver)
            withContext(Dispatchers.Main) {
                allContacts.clear()
                allContacts.addAll(fetched)
                _isLoading.value = false
                applyFilter()
            }
        }
    }

    fun search(query: String) {
        searchQuery = query
        applyFilter()
    }

    private fun applyFilter() {
        _contacts.value = if (searchQuery.isBlank()) {
            allContacts.toList()
        } else {
            val q = searchQuery.lowercase()
            allContacts.filter { it.name.lowercase().contains(q) || it.phone.contains(q) }
        }
    }

    private fun fetchFromDevice(cr: ContentResolver): List<Contact> {
        val result = mutableListOf<Contact>()
        val seenIds = mutableSetOf<String>()
        try {
            cr.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER
                ),
                null, null,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
                val nameCol = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val phoneCol = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.NUMBER)
                while (cursor.moveToNext()) {
                    val id = cursor.getString(idCol) ?: continue
                    if (!seenIds.add(id)) continue
                    val name = cursor.getString(nameCol).orEmpty().trim()
                    val phone = cursor.getString(phoneCol).orEmpty().trim()
                    if (name.isNotEmpty()) result.add(Contact(id, name, phone))
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return result
    }
}
