// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.ukpratik.folio.feature.export

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import io.github.ukpratik.folio.core.domain.review.ReviewPromptPolicy
import io.github.ukpratik.folio.core.domain.review.ReviewPrompts
import io.github.ukpratik.folio.core.domain.usecase.ExportDocument
import io.github.ukpratik.folio.core.domain.usecase.ExportInBlackAndWhite
import io.github.ukpratik.folio.core.domain.usecase.RenameDocument
import io.github.ukpratik.folio.core.domain.usecase.SaveExport
import io.github.ukpratik.folio.core.model.Adjustments
import io.github.ukpratik.folio.core.model.ByteSize
import io.github.ukpratik.folio.core.model.Enhancement
import io.github.ukpratik.folio.core.model.EnhancementMode
import io.github.ukpratik.folio.core.model.Page
import io.github.ukpratik.folio.core.model.PageId
import io.github.ukpratik.folio.core.model.PageStatus
import io.github.ukpratik.folio.core.model.DocumentId
import io.github.ukpratik.folio.core.model.ExportFormat
import io.github.ukpratik.folio.core.model.ExportResult
import io.github.ukpratik.folio.core.model.ReviewPromptState
import io.github.ukpratik.folio.core.testing.FakeClock
import io.github.ukpratik.folio.core.testing.FakeDocumentFiles
import io.github.ukpratik.folio.core.testing.FakeDocumentRepository
import io.github.ukpratik.folio.core.testing.FakeExportEngine
import io.github.ukpratik.folio.core.testing.FakePageRepository
import io.github.ukpratik.folio.core.testing.FakePreferencesRepository
import io.github.ukpratik.folio.core.testing.FakeReviewPromptRepository
import io.github.ukpratik.folio.core.testing.FakeSaveDestinations
import io.github.ukpratik.folio.core.testing.MainDispatcherRule
import io.github.ukpratik.folio.core.ui.text.UiText
import io.github.ukpratik.folio.feature.export.result.ResultEffect
import io.github.ukpratik.folio.feature.export.result.ResultIntent
import io.github.ukpratik.folio.feature.export.result.ResultState
import io.github.ukpratik.folio.feature.export.result.ResultViewModel
import io.github.ukpratik.folio.feature.export.result.OutputFile
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

class ResultViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    private val documents = FakeDocumentRepository()
    private val pages = FakePageRepository()
    private val files = FakeDocumentFiles()
    private val engine = FakeExportEngine()
    private val destinations = FakeSaveDestinations()
    private val preferences = FakePreferencesRepository()
    private val reviewState = FakeReviewPromptRepository()
    private val reviewPrompts = ReviewPrompts(reviewState, ReviewPromptPolicy(FakeClock(), ZoneOffset.UTC))
    private var id = DocumentId("")
    private lateinit var handle: SavedStateHandle

    private suspend fun vm(
        targetMet: Boolean?,
        offerAlternatives: Boolean = false,
        justExported: Boolean = false,
        target: ByteSize? = ByteSize.kb(100),
    ): ResultViewModel {
        id = documents.create("Marksheet").id
        val pdf = files.outputFile(id, "Marksheet.pdf").apply { parentFile!!.mkdirs(); writeBytes(ByteArray(142_000)) }
        documents.markExported(
            id,
            ExportResult(ExportFormat.PDF, listOf(pdf.path), ByteSize(142_000), 3, target, targetMet, Instant.EPOCH),
        )
        return ResultViewModel(
            SavedStateHandle(mapOf("documentId" to id.value, "offerAlternatives" to offerAlternatives, "justExported" to justExported))
                .also { handle = it },
            documents,
            pages,
            preferences,
            RenameDocument(documents, files),
            SaveExport(documents, destinations, preferences),
            ExportInBlackAndWhite(documents, pages, ExportDocument(documents, engine)),
            reviewPrompts,
            UnconfinedTestDispatcher(),
        )
    }

    private suspend fun ResultViewModel.loaded(): ResultState = state.first { it.loaded }

    @Test fun showsTheExportAndItsFiles() = runTest {
        val state = vm(targetMet = true).loaded()
        assertThat(state.title).isEqualTo("Marksheet")
        assertThat(state.files.single().name).isEqualTo("Marksheet.pdf")
        assertThat(state.files.single().size).isEqualTo(ByteSize(142_000))
        assertThat(state.showAlternatives).isFalse()
    }

    @Test fun missedTargetOffersAlternativesUntilKept() = runTest {
        val vm = vm(targetMet = false, offerAlternatives = true)
        vm.state.test {
            assertThat(awaitLoaded().showAlternatives).isTrue()
            vm.onIntent(ResultIntent.Keep)
            val kept = awaitItem()
            assertThat(kept.showAlternatives).isFalse()
            assertThat(kept.overLimit).isTrue() // the warning badge, never a tick
        }
    }

    @Test fun reopeningFromRecentsShowsTheBadgeNotTheCard() = runTest {
        val state = vm(targetMet = false, offerAlternatives = false).loaded()
        assertThat(state.showAlternatives).isFalse()
        assertThat(state.overLimit).isTrue()
    }

    @Test fun savingShowsSaved() = runTest {
        val vm = vm(targetMet = true)
        vm.loaded()
        vm.effects.test {
            vm.onIntent(ResultIntent.SaveTo("content://doc/1"))
            assertThat(awaitItem()).isEqualTo(ResultEffect.ShowMessage(UiText.Res(R.string.saved)))
        }
        assertThat(destinations.copies).hasSize(1)
    }

    @Test fun lostDestinationAsksForAnotherFolder() = runTest {
        val vm = vm(targetMet = true)
        vm.loaded()
        destinations.unavailable = true
        vm.effects.test {
            vm.onIntent(ResultIntent.SaveTo("content://doc/1"))
            assertThat(awaitItem()).isEqualTo(ResultEffect.ShowMessage(UiText.Res(R.string.save_unavailable)))
        }
    }

    @Test fun tryBlackAndWhiteStartsANewExport() = runTest {
        val vm = vm(targetMet = false, offerAlternatives = true)
        vm.loaded()
        vm.effects.test {
            vm.onIntent(ResultIntent.TryBlackAndWhite)
            assertThat(awaitItem()).isEqualTo(ResultEffect.Reexporting)
        }
        assertThat(engine.started.single().first).isEqualTo(id)
    }

    /** F-Droid review of 1.0.0: once every page is B&W, "Try black & white" can't help, so it isn't offered. */
    @Test fun knowsWhenPagesAreAlreadyAllBlackAndWhite() = runTest {
        val vm = vm(targetMet = false, offerAlternatives = true)
        pages.insertAll((0 until 2).map { Page(PageId("p\$it"), id, it, "s\$it", status = PageStatus.READY) })
        assertThat(vm.state.first { it.loaded }.allBlackAndWhite).isFalse()

        pages.setEnhancements(pages.observePages(id).first().associate { it.id to Enhancement(EnhancementMode.BW, Adjustments()) })
        assertThat(vm.state.first { it.allBlackAndWhite }.allBlackAndWhite).isTrue()
    }

    @Test fun jpgSmallestPossibleIsTheLargestImage() = runTest {
        val state = ResultState(
            loaded = true,
            export = ExportResult(ExportFormat.JPG, listOf("a", "b"), ByteSize(400_000), 2, ByteSize.kb(200), false, Instant.EPOCH),
            files = listOf(OutputFile("a", "a.jpg", ByteSize(190_000)), OutputFile("b", "b.jpg", ByteSize(210_000))),
        )
        assertThat(state.smallestPossible).isEqualTo(ByteSize(210_000))
    }

    /** Exports saved by 1.0.0 have a wrong JPG verdict; the screen judges each image instead. */
    @Test fun jpgVerdictComesFromTheFilesNotTheStoredFlag() {
        val stale = ExportResult(ExportFormat.JPG, listOf("a", "b", "c"), ByteSize(598_000), 3, ByteSize.kb(200), targetMet = false, at = Instant.EPOCH)
        val underEach = listOf(198_193L, 199_399L, 199_993L).mapIndexed { i, b -> OutputFile("\$i", "\$i.jpg", ByteSize(b)) }
        val state = ResultState(loaded = true, export = stale, files = underEach)
        assertThat(state.targetMet).isTrue()
        assertThat(state.overLimit).isFalse()

        val oneOver = state.copy(files = underEach + OutputFile("d", "d.jpg", ByteSize(200_001)))
        assertThat(oneOver.targetMet).isFalse()
        assertThat(oneOver.imagesOverLimit).isEqualTo(1)
    }

    @Test fun renameUpdatesTitleAndFile() = runTest {
        val vm = vm(targetMet = true)
        vm.loaded()
        vm.onIntent(ResultIntent.Rename("Class 12"))
        val state = vm.state.first { it.title == "Class 12" }
        assertThat(state.files.single().name).isEqualTo("Class 12.pdf")
    }

    private suspend fun app.cash.turbine.ReceiveTurbine<ResultState>.awaitLoaded(): ResultState {
        var item = awaitItem()
        while (!item.loaded) item = awaitItem()
        return item
    }

    @Test fun firstFinishedExportAsksForAReview() = runTest {
        val vm = vm(targetMet = true, justExported = true)
        vm.effects.test { assertThat(awaitItem()).isEqualTo(ResultEffect.AskForReview) }
        assertThat(reviewState.state.value.firstSuccessDone).isTrue()
        assertThat(reviewState.state.value.reviewAskCount).isEqualTo(1)
    }

    @Test fun anExportWithoutASizeTargetAsksForAReview() = runTest {
        val vm = vm(targetMet = null, justExported = true, target = null)
        vm.effects.test { assertThat(awaitItem()).isEqualTo(ResultEffect.AskForReview) }
        assertThat(reviewState.state.value.firstSuccessDone).isTrue()
        assertThat(reviewState.state.value.reviewAskCount).isEqualTo(1)
    }

    /** "Couldn't get under…" isn't a success for the rating prompt: no ask and no milestone (1.0.5 QA MIN-5). */
    @Test fun aMissedSizeTargetNeitherAsksNorCountsAsSuccess() = runTest {
        val vm = vm(targetMet = false, offerAlternatives = true, justExported = true)
        assertThat(vm.loaded().overLimit).isTrue()
        vm.effects.test { expectNoEvents() }
        assertThat(reviewState.state.value).isEqualTo(ReviewPromptState())
    }

    @Test fun reopeningAnExportedDocumentFromRecentsNeverAsks() = runTest {
        vm(targetMet = true, justExported = false)
        assertThat(reviewState.state.value).isEqualTo(ReviewPromptState())
    }

    @Test fun doesNotAskWhenThePolicySaysNo() = runTest {
        reviewState.state.value = ReviewPromptState(firstSuccessDone = true, rateTappedManually = true)
        val vm = vm(targetMet = true, justExported = true)
        vm.effects.test { expectNoEvents() }
    }

    @Test fun aRecreatedScreenDoesNotCountTheSameExportAgain() = runTest {
        val first = vm(targetMet = true, justExported = true)
        first.effects.test { awaitItem() }
        // The flag is cleared in the screen's saved state, so a restored screen starts without it.
        assertThat(handle.get<Boolean>("justExported")).isFalse()
        assertThat(reviewState.state.value.reviewAskCount).isEqualTo(1)
    }
}
