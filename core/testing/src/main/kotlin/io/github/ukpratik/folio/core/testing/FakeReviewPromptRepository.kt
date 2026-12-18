// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.ukpratik.folio.core.testing

import io.github.ukpratik.folio.core.domain.review.ReviewPromptRepository
import io.github.ukpratik.folio.core.model.ReviewPromptState
import kotlinx.coroutines.flow.MutableStateFlow

class FakeReviewPromptRepository(initial: ReviewPromptState = ReviewPromptState()) : ReviewPromptRepository {
    override val state = MutableStateFlow(initial)

    override suspend fun update(transform: (ReviewPromptState) -> ReviewPromptState) {
        state.value = transform(state.value)
    }
}
