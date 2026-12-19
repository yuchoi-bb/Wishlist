package com.wishlist.app.tasks

import android.content.Context
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInAccount
import com.google.android.gms.common.api.Scope
import com.google.api.client.googleapis.extensions.android.gms.auth.GoogleAccountCredential
import com.google.api.client.googleapis.extensions.android.gms.auth.UserRecoverableAuthIOException
import com.google.api.client.http.javanet.NetHttpTransport
import com.google.api.client.json.gson.GsonFactory
import com.google.api.services.tasks.Tasks
import com.google.api.services.tasks.TasksScopes
import com.google.api.services.tasks.model.Task
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Puts a 할 일 straight into the signed-in account's own Google Tasks.
 *
 * Different in kind from [com.wishlist.app.share.sendToTaskApp], which opens the share sheet and
 * lets the user pick an app: this writes to Google Tasks itself, in one tap, and needs no app
 * installed. The share sheet stays for every other to-do app.
 *
 * **Only ever this account's own list.** The Tasks API is scoped to whoever signed in; there is no
 * call that writes into another person's tasks, and no scope that would grant one. Handing a 할 일
 * to somebody else is what Arc's own 공유 is for.
 */
class GoogleTasksSender(private val context: Context) {

    private fun account(): GoogleSignInAccount? = GoogleSignIn.getLastSignedInAccount(context)

    /**
     * Whether Google has granted this app the Tasks scope for the signed-in account. False for
     * anyone who signed in before the scope was asked for, until they run the sign-in again.
     */
    fun isAuthorized(): Boolean =
        account()?.let { GoogleSignIn.hasPermissions(it, Scope(TasksScopes.TASKS)) } == true

    /**
     * Creates one task in the account's default list. [dueMillis] is a local start-of-day, as
     * every date in Arc is.
     */
    suspend fun send(title: String, notes: String?, dueMillis: Long?): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val account = account() ?: throw TasksUnavailable("Google 계정으로 로그인되어 있지 않습니다.")
                if (!GoogleSignIn.hasPermissions(account, Scope(TasksScopes.TASKS))) {
                    throw TasksUnavailable(NEEDS_PERMISSION)
                }
                val task = Task().apply {
                    this.title = title.trim()
                    this.notes = notes?.trim()?.takeIf { it.isNotBlank() }
                    dueMillis?.let { this.due = dueDate(it) }
                }
                service(account).tasks().insert(DEFAULT_LIST, task).execute()
                Unit
            }.recoverCatching { failure ->
                // Thrown when Google wants the user to approve the scope — which is a sentence to
                // show them, not a stack trace.
                if (failure is UserRecoverableAuthIOException) throw TasksUnavailable(NEEDS_PERMISSION)
                throw failure
            }
        }

    private fun service(account: GoogleSignInAccount): Tasks {
        val credential = GoogleAccountCredential.usingOAuth2(context, listOf(TasksScopes.TASKS))
            .apply { selectedAccount = account.account }
        return Tasks.Builder(NetHttpTransport(), GsonFactory.getDefaultInstance(), credential)
            .setApplicationName("Arc")
            .build()
    }

    companion object {
        /** The account's default task list, which is the one its apps open on. */
        private const val DEFAULT_LIST = "@default"

        const val NEEDS_PERMISSION =
            "Google Tasks 접근이 허용되지 않았습니다. 설정 화면에서 「Google 접근 허용」을 눌러주세요."
    }
}

/** A refusal worth showing the user as it is, rather than as whatever the API called it. */
class TasksUnavailable(message: String) : Exception(message)

/**
 * The date part of a due date, as Google Tasks stores it.
 *
 * Tasks takes an RFC 3339 timestamp but keeps only the date, read in UTC. Arc's dates are local
 * start-of-day, so formatting the instant in UTC would move 완료예정일 to the day before anywhere
 * east of Greenwich — Seoul included. The local calendar date is taken first and midnight Z is
 * written after it, which lands on the day the user actually picked.
 */
private fun dueDate(localStartOfDayMillis: Long): String =
    SimpleDateFormat("yyyy-MM-dd'T'00:00:00.000'Z'", Locale.US).format(Date(localStartOfDayMillis))
