package com.lifora.feature.life

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract

/**
 * Picks one phone number from the contacts app. Picking a phone row gives the app a one-time read of that row,
 * so no contacts permission is needed.
 */
internal object CallContacts {
    fun pickIntent() = Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI)

    /** (name, number) of the picked row; blanks when it can't be read. */
    fun read(context: Context, uri: Uri): Pair<String, String> = runCatching {
        context.contentResolver.query(
            uri,
            arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER),
            null, null, null,
        )?.use { c -> if (c.moveToFirst()) (c.getString(0).orEmpty() to c.getString(1).orEmpty()) else null }
    }.getOrNull() ?: ("" to "")
}
