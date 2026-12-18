// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.ukpratik.folio.core.domain

import com.google.common.truth.Truth.assertThat
import io.github.ukpratik.folio.core.domain.review.ReviewPromptPolicy
import io.github.ukpratik.folio.core.domain.review.ReviewPrompts
import io.github.ukpratik.folio.core.model.ReviewPromptState
import io.github.ukpratik.folio.core.testing.FakeClock
import io.github.ukpratik.folio.core.testing.FakeReviewPromptRepository
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.test.runTest
import org.junit.Test

class ReviewPromptPolicyTest {
    private val zone: ZoneId = ZoneOffset.ofHoursMinutes(5, 30)
    private val clock = FakeClock(now = millisAt(2026, 12, 18, 10, 0))
    private val policy = ReviewPromptPolicy(clock, zone)
    private val ready = ReviewPromptState(firstSuccessDone = true)

    private fun millisAt(y: Int, mo: Int, d: Int, h: Int, mi: Int) = LocalDateTime.of(y, mo, d, h, mi).atZone(zone).toInstant().toEpochMilli()

    // Milestone

    @Test fun neverBeforeTheFirstSuccessfulExport() {
        assertThat(policy.shouldAsk(ReviewPromptState(), askedThisSession = false)).isFalse()
    }

    @Test fun asksOnceTheMilestoneIsReached() {
        assertThat(policy.shouldAsk(ready, askedThisSession = false)).isTrue()
    }

    // Once per session

    @Test fun atMostOncePerSession() {
        assertThat(policy.shouldAsk(ready, askedThisSession = true)).isFalse()
    }

    // Once per calendar day

    @Test fun notAgainTheSameDayEvenJustBeforeMidnight() {
        val askedToday = policy.recordAsk(ready)
        clock.now = millisAt(2026, 12, 18, 23, 59)
        assertThat(policy.shouldAsk(askedToday, askedThisSession = false)).isFalse()
    }

    @Test fun againOnTheNextCalendarDayEvenIfLessThan24HoursLater() {
        clock.now = millisAt(2026, 12, 18, 23, 30)
        val asked = policy.recordAsk(ready)
        clock.now = millisAt(2026, 12, 19, 0, 10)
        assertThat(policy.shouldAsk(asked, askedThisSession = false)).isTrue()
    }

    @Test fun usesTheLocalCalendarDay() {
        // 20:00 UTC on the 18th is already the 19th in India.
        val utcPolicy = ReviewPromptPolicy(clock, ZoneOffset.UTC)
        clock.now = LocalDateTime.of(2026, 12, 18, 20, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
        assertThat(policy.today()).isEqualTo(utcPolicy.today() + 1)
    }

    @Test fun aClockSetBackwardsDoesNotReopenAnEarlierDay() {
        val asked = policy.recordAsk(ready)
        clock.now = millisAt(2026, 12, 10, 10, 0)
        assertThat(policy.shouldAsk(asked, askedThisSession = false)).isFalse()
    }

    @Test fun recordingAnAskStoresTodayAndCounts() {
        val asked = policy.recordAsk(ready.copy(reviewAskCount = 2))
        assertThat(asked.lastReviewAskEpochDay).isEqualTo(policy.today())
        assertThat(asked.reviewAskCount).isEqualTo(3)
    }

    // Cap

    @Test fun stopsAfterFiveAsks() {
        val longAgo = policy.today() - 30
        assertThat(policy.shouldAsk(ready.copy(reviewAskCount = 4, lastReviewAskEpochDay = longAgo), false)).isTrue()
        assertThat(policy.shouldAsk(ready.copy(reviewAskCount = 5, lastReviewAskEpochDay = longAgo), false)).isFalse()
        assertThat(ReviewPromptPolicy.MAX_ASKS).isEqualTo(5)
    }

    // Manual tap

    @Test fun neverAfterTheUserTappedRateFolio() {
        assertThat(policy.shouldAsk(ready.copy(rateTappedManually = true), askedThisSession = false)).isFalse()
    }
}

class ReviewPromptsTest {
    private val zone: ZoneId = ZoneOffset.UTC
    private val day = 24 * 60 * 60 * 1000L
    private val clock = FakeClock(now = 20_000 * day + 1_000)
    private val repo = FakeReviewPromptRepository()
    private fun prompts() = ReviewPrompts(repo, ReviewPromptPolicy(clock, zone))

    @Test fun firstExportMarksTheMilestoneAndAsks() = runTest {
        assertThat(prompts().onExportSucceeded(targetMetOrNoTarget = true)).isTrue()
        assertThat(repo.state.value).isEqualTo(
            ReviewPromptState(firstSuccessDone = true, lastReviewAskEpochDay = 20_000, reviewAskCount = 1),
        )
    }

    @Test fun aMissedSizeTargetNeitherAsksNorMarksTheMilestone() = runTest {
        // "Couldn't get under…" isn't a success for the rating prompt (MIN-5 of the 1.0.5 QA run).
        assertThat(prompts().onExportSucceeded(targetMetOrNoTarget = false)).isFalse()
        assertThat(repo.state.value).isEqualTo(ReviewPromptState())
        assertThat(repo.updates).isEqualTo(0)
        // A later export that meets its target (or has none) asks as before.
        assertThat(prompts().onExportSucceeded(targetMetOrNoTarget = true)).isTrue()
    }

    @Test fun onlyOncePerSessionEvenOnALaterDay() = runTest {
        val session = prompts()
        assertThat(session.onExportSucceeded(targetMetOrNoTarget = true)).isTrue()
        clock.now += day
        assertThat(session.onExportSucceeded(targetMetOrNoTarget = true)).isFalse()
        assertThat(repo.state.value.reviewAskCount).isEqualTo(1)
    }

    @Test fun aNewSessionTheSameDayDoesNotAsk() = runTest {
        assertThat(prompts().onExportSucceeded(targetMetOrNoTarget = true)).isTrue()
        assertThat(prompts().onExportSucceeded(targetMetOrNoTarget = true)).isFalse()
    }

    @Test fun aNewSessionTheNextDayAsksUntilTheCap() = runTest {
        repeat(ReviewPromptPolicy.MAX_ASKS) {
            assertThat(prompts().onExportSucceeded(targetMetOrNoTarget = true)).isTrue()
            clock.now += day
        }
        assertThat(prompts().onExportSucceeded(targetMetOrNoTarget = true)).isFalse()
        assertThat(repo.state.value.reviewAskCount).isEqualTo(5)
    }

    @Test fun aBuildWithoutReviewPromptsNeverAsksOrWritesTheNote() = runTest {
        // F-Droid: no rating sheet and, as the privacy policy says, no local note of asks either.
        val fdroid = ReviewPrompts(repo, ReviewPromptPolicy(clock, zone), enabled = false)
        assertThat(fdroid.onExportSucceeded(targetMetOrNoTarget = true)).isFalse()
        fdroid.onRateTappedManually()
        assertThat(repo.state.value).isEqualTo(ReviewPromptState())
        assertThat(repo.updates).isEqualTo(0)
    }

    @Test fun manualRateTapStopsAllAsks() = runTest {
        prompts().onRateTappedManually()
        assertThat(prompts().onExportSucceeded(targetMetOrNoTarget = true)).isFalse()
        assertThat(repo.state.value.firstSuccessDone).isTrue()
        assertThat(repo.state.value.reviewAskCount).isEqualTo(0)
    }
}
