package io.github.seijikohara.femto.ui.camp

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.annotation.StringRes
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.camp.CAMP_MAP_DAILY
import io.github.seijikohara.femto.data.camp.CampMaps
import io.github.seijikohara.femto.data.camp.CampPreferences
import io.github.seijikohara.femto.data.camp.SharedLinkOutcome
import io.github.seijikohara.femto.data.camp.addShared
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

private const val TAG = "AddCampLinkActivity"

// The write outlives the activity, which must finish before onResume.
private val addScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

/**
 * "Add to Camp" in another app's share sheet. It shows no window (`Theme.NoDisplay`) and leaves the other app in
 * front, so several lists can be shared one after another; a toast says what became of the link.
 */
class AddCampLinkActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // A restored instance already added its link.
        if (savedInstanceState == null && intent.action == Intent.ACTION_SEND) addShared()
        finish()
    }

    private fun addShared() {
        val app = applicationContext
        // Another app's extras may fail to unparcel, which must not crash the home screen's process.
        val (text, subject) =
            runCatching { intent.textExtra(Intent.EXTRA_TEXT) to intent.textExtra(Intent.EXTRA_SUBJECT) }
                .getOrDefault("" to "")
        addScope.launch {
            runCatching { CampPreferences(app).addShared(text, subject) }
                .onSuccess { outcome ->
                    if (outcome == SharedLinkOutcome.ADDED) CampMaps.shared.get(app).refresh(CAMP_MAP_DAILY)
                    app.toast(outcome.message)
                }.onFailure { Log.w(TAG, "link not added: ${it.javaClass.simpleName}") }
        }
    }
}

private fun Intent.textExtra(key: String): String = getCharSequenceExtra(key)?.toString().orEmpty()

private fun Context.toast(
    @StringRes message: Int,
) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()

@get:StringRes
private val SharedLinkOutcome.message: Int
    get() =
        when (this) {
            SharedLinkOutcome.ADDED -> R.string.camp_shared_added
            SharedLinkOutcome.ALREADY_THERE -> R.string.camp_shared_already
            SharedLinkOutcome.NO_LINK -> R.string.camp_shared_no_link
            SharedLinkOutcome.FULL -> R.string.camp_shared_full
        }
