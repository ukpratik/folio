// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.ukpratik.folio.core.domain.review

import io.github.ukpratik.folio.core.model.AppInfo
import io.github.ukpratik.folio.core.model.ReviewPromptState
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Local-only store for [ReviewPromptState]. */
interface ReviewPromptRepository {
    val state: Flow<ReviewPromptState>
    suspend fun update(transform: (ReviewPromptState) -> ReviewPromptState)
}

/**
 * Decides, after a successful export, whether to ask for a Play rating now ([ReviewPromptPolicy]), and records
 * the ask. One instance per process, so "this session" means this app process.
 *
 * [enabled] is false in the F-Droid build: it never asks and never writes the review note (privacy policy §5).
 */
@Singleton
class ReviewPrompts(
    private val repository: ReviewPromptRepository,
    private val policy: ReviewPromptPolicy,
    private val enabled: Boolean = true,
) {
    @Inject constructor(repository: ReviewPromptRepository, policy: ReviewPromptPolicy, appInfo: AppInfo) :
        this(repository, policy, appInfo.supportsReviewPrompts)

    private val mutex = Mutex()
    private var askedThisSession = false

    /**
     * An export finished. [targetMetOrNoTarget] is false when it missed its size target ("Couldn't get under…"):
     * that isn't a success here, so it neither marks the milestone nor asks. True: show the review flow now; the ask
     * is already recorded.
     */
    suspend fun onExportSucceeded(targetMetOrNoTarget: Boolean): Boolean = mutex.withLock {
        if (!enabled || !targetMetOrNoTarget) return false
        repository.update { it.copy(firstSuccessDone = true) }
        if (!policy.shouldAsk(repository.state.first(), askedThisSession)) return false
        repository.update(policy::recordAsk)
        askedThisSession = true
        true
    }

    /** Settings → "Rate Folio": the user went to the store themselves, so Folio never asks again. */
    suspend fun onRateTappedManually() {
        if (enabled) repository.update { it.copy(rateTappedManually = true) }
    }
}
