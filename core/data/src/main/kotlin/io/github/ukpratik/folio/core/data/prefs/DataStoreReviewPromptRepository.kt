// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.ukpratik.folio.core.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.ukpratik.folio.core.domain.review.ReviewPromptRepository
import io.github.ukpratik.folio.core.model.ReviewPromptState
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Its own file, separate from the user's settings, so it can be handled on its own (e.g. backup rules). */
internal const val REVIEW_PREFS_NAME = "folio_review"

private val Context.reviewDataStore: DataStore<Preferences> by preferencesDataStore(name = REVIEW_PREFS_NAME)

/** Rating-prompt bookkeeping (Play build only). On the device only; nothing is sent anywhere. */
@Singleton
internal class DataStoreReviewPromptRepository(private val store: DataStore<Preferences>) : ReviewPromptRepository {
    @Inject constructor(@ApplicationContext context: Context) : this(context.reviewDataStore)

    override val state: Flow<ReviewPromptState> = store.data.map { it.toModel() }

    override suspend fun update(transform: (ReviewPromptState) -> ReviewPromptState) {
        store.edit { prefs ->
            val next = transform(prefs.toModel())
            prefs[FIRST_SUCCESS] = next.firstSuccessDone
            next.lastReviewAskEpochDay.let { day -> if (day == null) prefs.remove(LAST_ASK_DAY) else prefs[LAST_ASK_DAY] = day }
            prefs[ASK_COUNT] = next.reviewAskCount
            prefs[RATE_TAPPED] = next.rateTappedManually
        }
    }

    private fun Preferences.toModel() = ReviewPromptState(
        firstSuccessDone = this[FIRST_SUCCESS] ?: false,
        lastReviewAskEpochDay = this[LAST_ASK_DAY],
        reviewAskCount = this[ASK_COUNT] ?: 0,
        rateTappedManually = this[RATE_TAPPED] ?: false,
    )

    private companion object {
        val FIRST_SUCCESS = booleanPreferencesKey("firstSuccessDone")
        val LAST_ASK_DAY = longPreferencesKey("lastReviewAskEpochDay")
        val ASK_COUNT = intPreferencesKey("reviewAskCount")
        val RATE_TAPPED = booleanPreferencesKey("rateTappedManually")
    }
}
