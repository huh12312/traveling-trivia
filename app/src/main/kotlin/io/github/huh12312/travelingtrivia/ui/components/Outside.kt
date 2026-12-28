package io.github.huh12312.travelingtrivia.ui.components

import android.content.Context
import android.content.Intent
import android.widget.Toast
import io.github.huh12312.travelingtrivia.R

/** Opens a page, a share sheet or anything else that belongs to another app, and says so if there is none for it. */
fun openOutside(context: Context, intent: Intent) {
    runCatching { context.startActivity(intent) }
        .onFailure { Toast.makeText(context, R.string.flagged_no_app, Toast.LENGTH_LONG).show() }
}
