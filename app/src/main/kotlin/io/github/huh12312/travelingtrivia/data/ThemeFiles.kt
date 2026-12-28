package io.github.huh12312.travelingtrivia.data

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import io.github.huh12312.travelingtrivia.core.pack.PackValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Themes in files the player picks with Android's own file screen. The app has no other access to files. */
object ThemeFiles {
    /** The file's name, for want of one in the text, and what is in it. */
    suspend fun read(resolver: ContentResolver, uri: Uri): Pair<String, FoundTheme> = withContext(Dispatchers.IO) {
        // Whatever app the file belongs to answers here, and may fail in ways of its own.
        val name = runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
        }.getOrNull().orEmpty()
        val found = runCatching {
            checkNotNull(resolver.openInputStream(uri)).use { it.readUpTo(PackValidator.MAX_PACK_BYTES) }
        }.fold(
            onSuccess = { if (it == null) FoundTheme.Nothing(ImportProblem.TOO_LARGE) else ThemeText.read(it) },
            onFailure = { FoundTheme.Nothing(ImportProblem.UNREADABLE) },
        )
        name to found
    }

    /** False if it could not be written. */
    suspend fun write(resolver: ContentResolver, uri: Uri, text: String): Boolean = withContext(Dispatchers.IO) {
        // "wt" makes a longer file that is written over end where the text does.
        runCatching { checkNotNull(resolver.openOutputStream(uri, "wt")).use { it.write(text.toByteArray()) } }.isSuccess
    }
}
