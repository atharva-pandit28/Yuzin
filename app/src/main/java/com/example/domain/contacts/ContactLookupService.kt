package com.example.domain.contacts

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import android.telephony.PhoneNumberUtils
import androidx.core.content.ContextCompat
import com.example.data.model.ScheduledReminder

data class ContactPhoneOption(
    val phoneNumber: String,
    val normalizedNumber: String,
    val label: String
)

data class ContactCandidate(
    val contactId: Long,
    val lookupKey: String,
    val lookupUri: String,
    val displayName: String,
    val phoneNumbers: List<ContactPhoneOption>
)

sealed interface ContactMatchResult {
    data class PermissionRequired(val queryName: String) : ContactMatchResult
    data class SingleMatch(
        val candidate: ContactCandidate,
        val phoneOption: ContactPhoneOption
    ) : ContactMatchResult
    data class MultiplePhoneNumbers(val candidate: ContactCandidate) : ContactMatchResult
    data class MultipleContacts(
        val queryName: String,
        val candidates: List<ContactCandidate>
    ) : ContactMatchResult
    data class NoMatch(val queryName: String) : ContactMatchResult
}

sealed interface ContactVerificationResult {
    data class Verified(
        val displayName: String,
        val phoneNumber: String,
        val lookupUri: String?
    ) : ContactVerificationResult
    data object PermissionRevoked : ContactVerificationResult
    data class ContactMissingOrChanged(val reason: String) : ContactVerificationResult
}

/**
 * Abstraction over Android's local ContactsProvider so unit/Robolectric tests
 * can inject deterministic fake contact datasets or exercise the real ContentResolver.
 */
interface ContactSource {
    fun hasPermission(context: Context): Boolean
    fun queryAllContactsWithPhones(context: Context): List<ContactCandidate>
    fun findContactByLookupUriOrId(
        context: Context,
        lookupUri: String,
        fallbackDisplayName: String?
    ): ContactCandidate?
}

object AndroidContactSource : ContactSource {

    override fun hasPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
    }

    override fun queryAllContactsWithPhones(context: Context): List<ContactCandidate> {
        if (!hasPermission(context)) return emptyList()
        return try {
            val resolver = context.contentResolver
            val projection = arrayOf(
                ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                ContactsContract.CommonDataKinds.Phone.LOOKUP_KEY,
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY,
                ContactsContract.CommonDataKinds.Phone.NUMBER,
                ContactsContract.CommonDataKinds.Phone.TYPE,
                ContactsContract.CommonDataKinds.Phone.LABEL
            )
            val byContactKey = linkedMapOf<String, MutableContactBuilder>()
            val cursor = resolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                null,
                null,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY} ASC"
            )
            cursor?.use { c ->
                val idIdx = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
                val keyIdx = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.LOOKUP_KEY)
                val nameIdx = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY)
                    .takeIf { it >= 0 }
                    ?: c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numIdx = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                val typeIdx = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.TYPE)
                val labelIdx = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.LABEL)

                var fallbackRow = 0
                while (c.moveToNext()) {
                    val contactId = if (idIdx >= 0) c.getLong(idIdx) else -1L
                    val lookupKey = if (keyIdx >= 0) c.getString(keyIdx).orEmpty() else ""
                    val displayName = if (nameIdx >= 0) c.getString(nameIdx)?.trim().orEmpty() else ""
                    val rawNumber = if (numIdx >= 0) c.getString(numIdx)?.trim().orEmpty() else ""
                    if (displayName.isBlank() || rawNumber.isBlank()) {
                        fallbackRow++
                        continue
                    }

                    val phoneType = if (typeIdx >= 0) c.getInt(typeIdx) else ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE
                    val customLabel = if (labelIdx >= 0) c.getString(labelIdx) else null
                    val label = ContactsContract.CommonDataKinds.Phone.getTypeLabel(
                        context.resources,
                        phoneType,
                        customLabel
                    ).toString().ifBlank { "Phone" }

                    val normalized = ContactLookupService.normalizePhone(rawNumber)
                    val groupKey = when {
                        contactId > 0L -> "id:$contactId"
                        lookupKey.isNotBlank() -> "key:$lookupKey"
                        else -> "row:${displayName}_${fallbackRow++}"
                    }
                    val builder = byContactKey.getOrPut(groupKey) {
                        val uri = ContactsContract.Contacts.getLookupUri(contactId, lookupKey)?.toString()
                            ?: "content://com.android.contacts/contacts/lookup/${Uri.encode(lookupKey.ifBlank { displayName })}/$contactId"
                        MutableContactBuilder(
                            contactId = contactId,
                            lookupKey = lookupKey,
                            lookupUri = uri,
                            displayName = displayName
                        )
                    }
                    if (builder.phones.none { it.normalizedNumber == normalized }) {
                        builder.phones.add(
                            ContactPhoneOption(
                                phoneNumber = rawNumber,
                                normalizedNumber = normalized,
                                label = label
                            )
                        )
                    }
                }
            }
            byContactKey.values
                .filter { it.phones.isNotEmpty() }
                .map {
                    ContactCandidate(
                        contactId = it.contactId,
                        lookupKey = it.lookupKey,
                        lookupUri = it.lookupUri,
                        displayName = it.displayName,
                        phoneNumbers = it.phones.toList()
                    )
                }
        } catch (_: SecurityException) {
            emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    override fun findContactByLookupUriOrId(
        context: Context,
        lookupUri: String,
        fallbackDisplayName: String?
    ): ContactCandidate? {
        if (!hasPermission(context)) return null
        val all = queryAllContactsWithPhones(context)
        if (all.isEmpty()) return null

        // 1. Direct lookupUri or lookupKey match
        all.find { it.lookupUri == lookupUri }?.let { return it }

        val parsedId = try {
            Uri.parse(lookupUri).lastPathSegment?.toLongOrNull()
        } catch (_: Exception) {
            null
        }
        if (parsedId != null && parsedId > 0L) {
            all.find { it.contactId == parsedId }?.let { return it }
        }

        // 2. Fallback display name match when lookupKey refreshed locally
        if (!fallbackDisplayName.isNullOrBlank()) {
            all.find { it.displayName.equals(fallbackDisplayName.trim(), ignoreCase = true) }?.let { return it }
        }
        return null
    }

    private class MutableContactBuilder(
        val contactId: Long,
        val lookupKey: String,
        val lookupUri: String,
        val displayName: String,
        val phones: MutableList<ContactPhoneOption> = mutableListOf()
    )
}

object ContactLookupService {

    @Volatile
    internal var contactSource: ContactSource = AndroidContactSource

    internal fun resetContactSourceForTest() {
        contactSource = AndroidContactSource
    }

    fun hasContactsPermission(context: Context): Boolean =
        contactSource.hasPermission(context)

    fun normalizePhone(raw: String): String {
        val sysNormalized = PhoneNumberUtils.normalizeNumber(raw)
        if (!sysNormalized.isNullOrBlank()) return sysNormalized
        return raw.filter { it.isDigit() || it == '+' }
    }

    fun isValidManualPhoneNumber(raw: String): Boolean {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return false
        val allowedChars = trimmed.all { it.isDigit() || it in setOf('+', '-', ' ', '(', ')', '*', '#') }
        val digitCount = trimmed.count { it.isDigit() }
        return allowedChars && digitCount in 6..16
    }

    /**
     * Searches strictly local Android contacts for [queryName].
     * Never invents contacts or uploads contact lists externally.
     */
    fun searchContactsByName(context: Context, queryName: String): ContactMatchResult {
        val cleanQuery = queryName.trim()
        if (cleanQuery.isBlank()) return ContactMatchResult.NoMatch(cleanQuery)
        if (!contactSource.hasPermission(context)) {
            return ContactMatchResult.PermissionRequired(cleanQuery)
        }

        val allContacts = contactSource.queryAllContactsWithPhones(context)
        if (allContacts.isEmpty()) {
            return ContactMatchResult.NoMatch(cleanQuery)
        }

        val queryLower = cleanQuery.lowercase()
        val queryTokens = queryLower.split(Regex("""\s+""")).filter { it.isNotBlank() }

        val matches = allContacts.filter { candidate ->
            val nameLower = candidate.displayName.lowercase()
            val nameTokens = nameLower.split(Regex("""\s+""")).filter { it.isNotBlank() }
            nameLower == queryLower ||
                nameLower.contains(queryLower) ||
                (queryTokens.isNotEmpty() && queryTokens.all { qt ->
                    nameTokens.any { nt -> nt.startsWith(qt) }
                })
        }

        if (matches.isEmpty()) {
            return ContactMatchResult.NoMatch(cleanQuery)
        }

        if (matches.size == 1) {
            val single = matches.first()
            return if (single.phoneNumbers.size == 1) {
                ContactMatchResult.SingleMatch(single, single.phoneNumbers.first())
            } else {
                ContactMatchResult.MultiplePhoneNumbers(single)
            }
        }

        // Multiple matching contacts (including duplicate display names): always disambiguate
        return ContactMatchResult.MultipleContacts(cleanQuery, matches)
    }

    /**
     * Re-verifies whether the linked contact and phone number on [reminder] are still
     * accessible and valid before offering the Call Now prompt.
     */
    fun verifyContactStillAvailable(
        context: Context,
        reminder: ScheduledReminder
    ): ContactVerificationResult {
        val storedNumber = reminder.contactPhoneNumber?.trim().orEmpty()
        val storedName = reminder.contactDisplayName?.trim().orEmpty()
        val lookupUri = reminder.contactLookupUri?.trim()

        if (storedNumber.isBlank()) {
            return ContactVerificationResult.ContactMissingOrChanged(
                "No phone number is linked to this reminder."
            )
        }

        // Manual phone numbers without a ContactsProvider reference remain directly dialable
        if (lookupUri.isNullOrBlank()) {
            return ContactVerificationResult.Verified(
                displayName = storedName.ifBlank { storedNumber },
                phoneNumber = storedNumber,
                lookupUri = null
            )
        }

        if (!contactSource.hasPermission(context)) {
            return ContactVerificationResult.PermissionRevoked
        }

        val currentContact = contactSource.findContactByLookupUriOrId(
            context = context,
            lookupUri = lookupUri,
            fallbackDisplayName = storedName.ifBlank { null }
        ) ?: return ContactVerificationResult.ContactMissingOrChanged(
            "Contact \"${storedName.ifBlank { "Selected contact" }}\" was deleted or could not be found in your Contacts."
        )

        if (currentContact.phoneNumbers.isEmpty()) {
            return ContactVerificationResult.ContactMissingOrChanged(
                "\"${currentContact.displayName}\" no longer has a saved phone number in Contacts."
            )
        }

        val storedNorm = normalizePhone(storedNumber)
        val matchedOption = currentContact.phoneNumbers.find {
            it.normalizedNumber == storedNorm || it.phoneNumber == storedNumber
        }

        return if (matchedOption != null) {
            ContactVerificationResult.Verified(
                displayName = currentContact.displayName,
                phoneNumber = matchedOption.phoneNumber,
                lookupUri = currentContact.lookupUri
            )
        } else {
            ContactVerificationResult.ContactMissingOrChanged(
                "The saved number ($storedNumber) for \"${currentContact.displayName}\" was changed or removed in Contacts."
            )
        }
    }

    /**
     * Opens the device dialer with [phoneNumber] using ACTION_DIAL so the user can review
     * and confirm before initiating the actual call (no direct CALL_PHONE needed).
     */
    fun openDialer(context: Context, phoneNumber: String): Boolean {
        val clean = phoneNumber.trim()
        if (clean.isBlank()) return false
        val dialable = clean.filter { it.isDigit() || it in setOf('+', '*', '#', ',') }
        if (dialable.isBlank()) return false
        return try {
            val intent = Intent(Intent.ACTION_DIAL).apply {
                data = Uri.fromParts("tel", dialable, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }
}
