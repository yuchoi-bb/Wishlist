package com.wishlist.app.share

import android.content.ActivityNotFoundException
import android.content.Intent
import android.provider.ContactsContract
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext

/**
 * Picks one email address out of the phone's address book.
 *
 * Arc is shared inside a family or a group, and the person a 할 일 goes to is already in the
 * contacts — so the address is chosen rather than typed, where typing it is the step most likely
 * to go wrong (a 할 일 shared to a mistyped address reaches nobody and says nothing).
 *
 * No READ_CONTACTS permission, deliberately. ACTION_PICK hands back a uri for the one row the
 * user chose and grants read on it for the length of the call, so Arc never gets to see the
 * address book — only the one line that was pointed at.
 *
 * Returns a function to call when the button is pressed; [onPicked] runs with the address.
 */
@Composable
fun rememberContactEmailPicker(onPicked: (String) -> Unit): () -> Unit {
    val context = LocalContext.current
    // Kept current so a launcher remembered across recompositions still calls today's callback.
    val deliver by rememberUpdatedState(onPicked)

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val row = result.data?.data ?: return@rememberLauncherForActivityResult
        val address = runCatching {
            context.contentResolver.query(
                row,
                arrayOf(ContactsContract.CommonDataKinds.Email.ADDRESS),
                null,
                null,
                null,
            )?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
        }.getOrNull()

        if (address.isNullOrBlank()) {
            Toast.makeText(context, "선택한 연락처에 이메일이 없습니다.", Toast.LENGTH_SHORT).show()
        } else {
            deliver(address.trim())
        }
    }

    return remember(launcher) {
        {
            // The email rows rather than contacts, so a person with two addresses is asked which,
            // and a person with none is not offered at all.
            val intent = Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Email.CONTENT_URI)
            try {
                launcher.launch(intent)
            } catch (_: ActivityNotFoundException) {
                Toast.makeText(context, "주소록 앱을 찾을 수 없습니다.", Toast.LENGTH_SHORT).show()
            }
        }
    }
}
