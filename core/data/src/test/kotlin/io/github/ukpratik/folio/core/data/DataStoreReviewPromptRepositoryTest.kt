// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.ukpratik.folio.core.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.google.common.truth.Truth.assertThat
import io.github.ukpratik.folio.core.data.prefs.DataStoreReviewPromptRepository
import io.github.ukpratik.folio.core.data.prefs.REVIEW_PREFS_NAME
import io.github.ukpratik.folio.core.domain.review.ReviewPromptPolicy
import io.github.ukpratik.folio.core.domain.review.ReviewPrompts
import io.github.ukpratik.folio.core.model.ReviewPromptState
import io.github.ukpratik.folio.core.testing.FakeClock
import java.io.File
import java.time.ZoneOffset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The review bookkeeping round-trips through a real preferences DataStore file of its own. */
class DataStoreReviewPromptRepositoryTest {
    @get:Rule val folder = TemporaryFolder()

    private fun file() = File(folder.root, "datastore/$REVIEW_PREFS_NAME.preferences_pb")

    private fun CoroutineScope.repo() = DataStoreReviewPromptRepository(
        PreferenceDataStoreFactory.create(scope = this) { file() },
    )

    @Test fun startsEmpty() = runTest {
        assertThat(backgroundScope.repo().state.first()).isEqualTo(ReviewPromptState())
    }

    @Test fun savesEveryField() = runTest {
        val repo = backgroundScope.repo()
        val saved = ReviewPromptState(firstSuccessDone = true, lastReviewAskEpochDay = 20_500, reviewAskCount = 3, rateTappedManually = true)
        repo.update { saved }
        assertThat(repo.state.first()).isEqualTo(saved)
        assertThat(file().exists()).isTrue()
        assertThat(file().name).isEqualTo("folio_review.preferences_pb")
    }

    @Test fun clearingTheDayRemovesIt() = runTest {
        val repo = backgroundScope.repo()
        repo.update { it.copy(lastReviewAskEpochDay = 5) }
        repo.update { it.copy(lastReviewAskEpochDay = null) }
        assertThat(repo.state.first().lastReviewAskEpochDay).isNull()
    }

    @Test fun aBuildWithoutReviewPromptsNeverCreatesTheFile() = runTest {
        val prompts = ReviewPrompts(backgroundScope.repo(), ReviewPromptPolicy(FakeClock(), ZoneOffset.UTC), enabled = false)
        assertThat(prompts.onExportSucceeded(targetMetOrNoTarget = true)).isFalse()
        prompts.onRateTappedManually()
        assertThat(file().exists()).isFalse()
    }

    @Test fun useCaseWritesThroughToTheFile() = runTest {
        val clock = FakeClock(now = 20_000L * 24 * 60 * 60 * 1000)
        val repo = backgroundScope.repo()
        val prompts = ReviewPrompts(repo, ReviewPromptPolicy(clock, ZoneOffset.UTC))
        assertThat(prompts.onExportSucceeded(targetMetOrNoTarget = true)).isTrue()
        prompts.onRateTappedManually()
        assertThat(repo.state.first()).isEqualTo(
            ReviewPromptState(firstSuccessDone = true, lastReviewAskEpochDay = 20_000, reviewAskCount = 1, rateTappedManually = true),
        )
    }
}
