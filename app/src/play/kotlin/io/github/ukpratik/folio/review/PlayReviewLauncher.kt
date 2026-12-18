// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.ukpratik.folio.review

import android.app.Activity
import android.content.Context
import com.google.android.play.core.ktx.launchReview
import com.google.android.play.core.ktx.requestReview
import com.google.android.play.core.review.ReviewManagerFactory
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException
import timber.log.Timber

/**
 * Play's in-app review (over IPC with the Play Store app; Folio has no internet). Play never says whether the
 * user rated or whether a sheet was even shown, and applies its own per-account quota.
 */
@Singleton
internal class PlayReviewLauncher @Inject constructor(@ApplicationContext context: Context) : ReviewLauncher {
    private val manager = ReviewManagerFactory.create(context)

    override suspend fun launch(activity: Activity) {
        try {
            val info = manager.requestReview()
            manager.launchReview(activity, info)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Not installed from Play, Play Store missing or out of date: nothing to show. Logged in debug builds only.
            Timber.d(e, "In-app review unavailable")
        }
    }
}

@Module
@InstallIn(SingletonComponent::class)
internal abstract class ReviewModule {
    @Binds abstract fun launcher(impl: PlayReviewLauncher): ReviewLauncher
}
