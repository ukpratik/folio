// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.ukpratik.folio.core.model

/**
 * What Folio remembers about asking for a Play rating (Play build only). Kept on the device in its own small
 * preferences file and never sent anywhere. Play's in-app review API never says whether the user rated, so
 * this only records whether and when Folio asked.
 */
data class ReviewPromptState(
    /** The milestone: at least one export finished that met its size target or had none (a missed target doesn't count). */
    val firstSuccessDone: Boolean = false,
    /** Local calendar day (epoch day) of the last ask, or null if never asked. */
    val lastReviewAskEpochDay: Long? = null,
    /** Asks so far on this install. */
    val reviewAskCount: Int = 0,
    /** The user tapped Settings → "Rate Folio" themselves: never ask again. */
    val rateTappedManually: Boolean = false,
)
