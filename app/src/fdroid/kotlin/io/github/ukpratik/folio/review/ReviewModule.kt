// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.ukpratik.folio.review

import android.app.Activity
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** F-Droid build: no in-app rating prompt and no Google code. Settings → "Rate Folio" opens the F-Droid page. */
private object NoReviewLauncher : ReviewLauncher {
    override suspend fun launch(activity: Activity) = Unit
}

@Module
@InstallIn(SingletonComponent::class)
internal object ReviewModule {
    @Provides @Singleton fun launcher(): ReviewLauncher = NoReviewLauncher
}
