// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.ukpratik.folio.feature.settings

import com.google.common.truth.Truth.assertThat
import io.github.ukpratik.folio.core.model.AppInfo
import io.github.ukpratik.folio.core.model.PageSize
import io.github.ukpratik.folio.core.model.QualityPreset
import io.github.ukpratik.folio.core.domain.review.ReviewPromptPolicy
import io.github.ukpratik.folio.core.domain.review.ReviewPrompts
import io.github.ukpratik.folio.core.testing.FakeClock
import io.github.ukpratik.folio.core.testing.FakePreferencesRepository
import io.github.ukpratik.folio.core.testing.FakeReviewPromptRepository
import java.time.ZoneOffset
import io.github.ukpratik.folio.core.testing.MainDispatcherRule
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import io.github.ukpratik.folio.core.model.Adjustments
import io.github.ukpratik.folio.core.model.Enhancement
import io.github.ukpratik.folio.core.model.EnhancementMode
import org.junit.Test

class SettingsViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    private val preferences = FakePreferencesRepository()
    private val info = AppInfo("1.0.0", "market://details?id=x", "", 0)
    private val reviewState = FakeReviewPromptRepository()
    private val vm by lazy { SettingsViewModel(preferences, ReviewPrompts(reviewState, ReviewPromptPolicy(FakeClock(), ZoneOffset.UTC)), info) }

    @Test fun tappingRateFolioStopsRatingPrompts() = runTest {
        vm.onIntent(SettingsIntent.RateTapped)
        assertThat(reviewState.state.value.rateTappedManually).isTrue()
    }

    @Test fun choicesAreSavedAsDefaults() = runTest {
        vm.onIntent(SettingsIntent.SetPageSize(PageSize.LEGAL))
        vm.onIntent(SettingsIntent.SetQuality(QualityPreset.SMALL))
        val state = vm.state.first { it.loaded && it.quality == QualityPreset.SMALL }
        assertThat(state.pageSize).isEqualTo(PageSize.LEGAL)
        assertThat(preferences.preferences.value.defaultPageSize).isEqualTo(PageSize.LEGAL)
        assertThat(preferences.preferences.value.defaultQuality).isEqualTo(QualityPreset.SMALL)
    }

    @Test fun showsTheVersion() = runTest {
        assertThat(vm.state.first { it.loaded }.appInfo.versionName).isEqualTo("1.0.0")
    }

    @Test fun rememberLastEnhancementIsOffByDefaultAndTurningItOffForgetsTheLook() = runTest {
        assertThat(vm.state.first { it.loaded }.rememberLastEnhancement).isFalse()

        vm.onIntent(SettingsIntent.SetRememberLastEnhancement(true))
        assertThat(vm.state.first { it.rememberLastEnhancement }.rememberLastEnhancement).isTrue()
        preferences.update { it.copy(lastEnhancement = Enhancement(EnhancementMode.BW, Adjustments())) }

        vm.onIntent(SettingsIntent.SetRememberLastEnhancement(false))
        vm.state.first { it.loaded && !it.rememberLastEnhancement }
        assertThat(preferences.preferences.value.rememberLastEnhancement).isFalse()
        assertThat(preferences.preferences.value.lastEnhancement).isNull()
    }
}
