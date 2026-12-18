// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.ukpratik.folio.core.testing

import io.github.ukpratik.folio.core.domain.review.ReviewPromptRepository
import io.github.ukpratik.folio.core.model.ReviewPromptState
import kotlinx.coroutines.flow.MutableStateFlow

class FakeReviewPromptRepository(initial: ReviewPromptState = ReviewPromptState()) : ReviewPromptRepository {
    override val state = MutableStateFlow(initial)

    /** How many times [update] was called (a write to the real file). */
    var updates = 0
        private set

    override suspend fun update(transform: (ReviewPromptState) -> ReviewPromptState) {
        updates++
        state.value = transform(state.value)
    }
}
