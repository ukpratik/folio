// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.ukpratik.folio.core.domain.review

import io.github.ukpratik.folio.core.domain.time.Clock
import io.github.ukpratik.folio.core.model.ReviewPromptState
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject

/**
 * When to show Play's in-app review prompt. Pure rules, no I/O:
 * - only after the milestone (the first successful export),
 * - at most once per app session and once per local calendar day,
 * - at most [MAX_ASKS] times per install,
 * - never again once the user has tapped "Rate Folio" in Settings.
 *
 * Play adds its own per-account quota on top and shows nothing to people who already rated, so an "ask" here
 * only means Folio requested the flow, not that a dialog appeared.
 */
class ReviewPromptPolicy(private val clock: Clock, private val zone: ZoneId?) {
    @Inject constructor(clock: Clock) : this(clock, null)

    /** Today's local calendar day as an epoch day. */
    fun today(): Long = Instant.ofEpochMilli(clock.nowMillis()).atZone(zone ?: ZoneId.systemDefault()).toLocalDate().toEpochDay()

    fun shouldAsk(state: ReviewPromptState, askedThisSession: Boolean): Boolean {
        if (!state.firstSuccessDone || state.rateTappedManually || askedThisSession) return false
        if (state.reviewAskCount >= MAX_ASKS) return false
        // A clock set backwards (or a time-zone change) never makes an earlier day "new" again.
        val last = state.lastReviewAskEpochDay ?: return true
        return today() > last
    }

    /** The state after asking now. */
    fun recordAsk(state: ReviewPromptState): ReviewPromptState =
        state.copy(lastReviewAskEpochDay = today(), reviewAskCount = state.reviewAskCount + 1)

    companion object {
        const val MAX_ASKS = 5
    }
}
