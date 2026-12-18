// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.ukpratik.folio.review

import android.app.Activity

/**
 * Shows the store's own in-app rating sheet. When to call it is decided by
 * [io.github.ukpratik.folio.core.domain.review.ReviewPrompts]; implementations never gate, steer or reword it.
 */
interface ReviewLauncher {
    /** Best effort: failures are ignored, and the store may decide to show nothing. */
    suspend fun launch(activity: Activity)
}
