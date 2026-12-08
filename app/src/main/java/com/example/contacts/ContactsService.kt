package com.example.contacts

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import com.example.data.model.RecentContact
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class DeviceContact(
    val id: String,
    val displayName: String,
    val phoneNumber: String,
    val initials: String,
    val phoneLabel: String = "Mobile"
)

sealed interface ContactResolutionResult {
    data class ExactSingleMatch(val contact: DeviceContact) : ContactResolutionResult
    data class AmbiguousMatches(val query: String, val candidates: List<DeviceContact>) : ContactResolutionResult
    data class NotFound(val query: String) : ContactResolutionResult
}

class ContactsService(private val context: Context) {

    fun hasContactsPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED

    suspend fun loadDeviceContacts(): List<DeviceContact> = withContext(Dispatchers.IO) {
        if (!hasContactsPermission()) return@withContext emptyList()

        val contacts = mutableListOf<DeviceContact>()
        val seenKeys = HashSet<String>()

        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
            ContactsContract.CommonDataKinds.Phone.TYPE,
            ContactsContract.CommonDataKinds.Phone.LABEL
        )

        context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            projection,
            null,
            null,
            "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"
        )?.use { cursor ->
            val idIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
            val nameIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
            val numberIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.NUMBER)
            val typeIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.TYPE)
            val labelIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.LABEL)

            while (cursor.moveToNext()) {
                val id = cursor.getString(idIdx).orEmpty()
                val name = cursor.getString(nameIdx).orEmpty().trim()
                val phone = cursor.getString(numberIdx).orEmpty().trim()
                if (name.isBlank() || phone.isBlank()) continue

                val typeInt = if (typeIdx >= 0) cursor.getInt(typeIdx) else ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE
                val customLabel = if (labelIdx >= 0) cursor.getString(labelIdx) else null
                val phoneLabel = ContactsContract.CommonDataKinds.Phone.getTypeLabel(
                    context.resources,
                    typeInt,
                    customLabel
                ).toString().ifBlank { "Phone" }

                val dedupeKey = "${name.lowercase()}_${phone.filter { it.isDigit() }}"
                if (seenKeys.add(dedupeKey)) {
                    contacts.add(
                        DeviceContact(
                            id = id,
                            displayName = name,
                            phoneNumber = phone,
                            initials = buildInitials(name),
                            phoneLabel = phoneLabel
                        )
                    )
                }
            }
        }
        contacts
    }

    fun filterContacts(contacts: List<DeviceContact>, query: String): List<DeviceContact> {
        val clean = query.trim()
        if (clean.isBlank()) return contacts
        val lower = clean.lowercase()
        val queryDigits = normalizeDigits(clean)
        return contacts.filter { contact ->
            contact.displayName.lowercase().contains(lower) ||
                contact.phoneNumber.lowercase().contains(lower) ||
                (queryDigits.length >= 3 && normalizeDigits(contact.phoneNumber).contains(queryDigits))
        }
    }

    /**
     * Strictly enforces contact disambiguation:
     * Never returns ExactSingleMatch if multiple contacts match or only a partial match exists
     * when other candidates could collide.
     */
    fun resolveContactQuery(
        query: String,
        deviceContacts: List<DeviceContact>,
        recentContacts: List<RecentContact>
    ): ContactResolutionResult {
        val cleanQuery = query.trim()
        if (cleanQuery.isBlank()) {
            return ContactResolutionResult.NotFound("")
        }

        val combinedPool = buildList {
            addAll(deviceContacts)
            recentContacts.forEach { recent ->
                val exists = any {
                    it.displayName.equals(recent.displayName, ignoreCase = true) &&
                        normalizeDigits(it.phoneNumber) == normalizeDigits(recent.phoneNumber)
                }
                if (!exists) {
                    add(
                        DeviceContact(
                            id = recent.id,
                            displayName = recent.displayName,
                            phoneNumber = recent.phoneNumber,
                            initials = recent.initials.ifBlank { buildInitials(recent.displayName) },
                            phoneLabel = "Recent"
                        )
                    )
                }
            }
        }

        val lowerQuery = cleanQuery.lowercase()
        val exactMatches = combinedPool.filter {
            it.displayName.lowercase() == lowerQuery
        }
        if (exactMatches.size == 1) {
            return ContactResolutionResult.ExactSingleMatch(exactMatches.first())
        }
        if (exactMatches.size > 1) {
            return ContactResolutionResult.AmbiguousMatches(cleanQuery, exactMatches)
        }

        val partialMatches = filterContacts(combinedPool, cleanQuery)

        return when {
            partialMatches.isEmpty() -> ContactResolutionResult.NotFound(cleanQuery)
            partialMatches.size == 1 -> {
                // Single partial match still deserves explicit confirmation unless exact full name
                ContactResolutionResult.AmbiguousMatches(cleanQuery, partialMatches)
            }
            else -> ContactResolutionResult.AmbiguousMatches(cleanQuery, partialMatches)
        }
    }

    private fun normalizeDigits(phone: String): String = phone.filter { it.isDigit() }

    private fun buildInitials(name: String): String =
        name.split(" ")
            .filter { it.isNotBlank() }
            .take(2)
            .joinToString("") { it.first().uppercase() }
            .ifBlank { "?" }
}
