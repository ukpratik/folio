// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.ukpratik.folio.core.domain

import com.google.common.truth.Truth.assertThat
import io.github.ukpratik.folio.core.domain.engine.ImportSource
import io.github.ukpratik.folio.core.domain.error.FolioError
import io.github.ukpratik.folio.core.domain.error.Outcome
import io.github.ukpratik.folio.core.domain.usecase.AddPages
import io.github.ukpratik.folio.core.domain.usecase.AddPagesResult
import io.github.ukpratik.folio.core.domain.usecase.CreateDocument
import io.github.ukpratik.folio.core.domain.usecase.StartDocumentFromImages
import io.github.ukpratik.folio.core.model.Limits
import io.github.ukpratik.folio.core.model.PageStatus
import io.github.ukpratik.folio.core.testing.FakeClock
import io.github.ukpratik.folio.core.testing.FakeDocumentRepository
import io.github.ukpratik.folio.core.testing.FakeImportEngine
import io.github.ukpratik.folio.core.testing.FakePageRepository
import io.github.ukpratik.folio.core.testing.FakePreferencesRepository
import kotlinx.coroutines.test.runTest
import io.github.ukpratik.folio.core.model.Adjustments
import io.github.ukpratik.folio.core.model.Enhancement
import io.github.ukpratik.folio.core.model.EnhancementMode
import io.github.ukpratik.folio.core.model.UserPreferences
import org.junit.Test

class AddPagesTest {
    private val clock = FakeClock()
    private val pages = FakePageRepository(clock)
    private val documents = FakeDocumentRepository(clock)
    private val engine = FakeImportEngine()
    private val addPages = AddPages(pages, documents, engine, clock, FakePreferencesRepository())
    private fun sources(n: Int) = (1..n).map { ImportSource("content://img/$it") }

    @Test fun appendsPagesInOrderAndEnqueuesImports() = runTest {
        val doc = documents.create("d")
        addPages(doc.id, sources(2))
        val result = addPages(doc.id, sources(3))

        assertThat(result).isEqualTo(Outcome.Success(AddPagesResult(added = 3, skippedOverLimit = 0)))
        assertThat(pages.current.map { it.order }).containsExactly(0, 1, 2, 3, 4).inOrder()
        assertThat(pages.current.map { it.status }.toSet()).containsExactly(PageStatus.IMPORTING)
        assertThat(engine.enqueued.map { it.pageId }).containsExactlyElementsIn(pages.current.map { it.id }).inOrder()
        assertThat(engine.enqueued.last().source.uri).isEqualTo("content://img/3")
    }

    @Test fun capsAtMaxPagesAndReportsSkipped() = runTest {
        val doc = documents.create("d")
        val result = addPages(doc.id, sources(Limits.MAX_PAGES + 5))
        assertThat(result).isEqualTo(Outcome.Success(AddPagesResult(added = Limits.MAX_PAGES, skippedOverLimit = 5)))
        assertThat(addPages(doc.id, sources(1))).isEqualTo(Outcome.Failure(FolioError.TooManyPages))
    }

    @Test fun startFromImagesCreatesDraftNamedByTimestamp() = runTest {
        val start = StartDocumentFromImages(CreateDocument(documents, FakePreferencesRepository(), clock), addPages)
        val outcome = start(sources(2))
        assertThat(outcome).isInstanceOf(Outcome.Success::class.java)
        assertThat(documents.all.single().title).startsWith("Folio_")
        assertThat(start(emptyList())).isNull()
    }

    private val look = Enhancement(EnhancementMode.BW, Adjustments(brightness = 0.25f, contrast = -0.1f))

    @Test fun newPagesStartWithTheDefaultLookWhenRememberIsOff() = runTest {
        val prefs = FakePreferencesRepository(UserPreferences(rememberLastEnhancement = false, lastEnhancement = look))
        val doc = documents.create("d")
        AddPages(pages, documents, engine, clock, prefs)(doc.id, sources(2))
        assertThat(pages.current.map { it.enhancement }.toSet()).containsExactly(Enhancement(EnhancementMode.AUTO, Adjustments()))
    }

    @Test fun newPagesStartWithTheLastLookWhenRememberIsOn() = runTest {
        val prefs = FakePreferencesRepository(UserPreferences(rememberLastEnhancement = true, lastEnhancement = look))
        val doc = documents.create("d")
        AddPages(pages, documents, engine, clock, prefs)(doc.id, sources(2))
        assertThat(pages.current.map { it.enhancement }.toSet()).containsExactly(look)
    }

    @Test fun rememberOnWithNothingSavedYetUsesTheDefaultLook() = runTest {
        val prefs = FakePreferencesRepository(UserPreferences(rememberLastEnhancement = true, lastEnhancement = null))
        val doc = documents.create("d")
        AddPages(pages, documents, engine, clock, prefs)(doc.id, sources(1))
        assertThat(pages.current.single().mode).isEqualTo(EnhancementMode.AUTO)
    }
}
