package com.myanitrack.feature.browse

import androidx.lifecycle.SavedStateHandle
import com.myanitrack.core.domain.repository.DiscoverRepository
import com.myanitrack.core.domain.repository.UserPreferencesRepository
import com.myanitrack.core.model.DiscoverQuery
import com.myanitrack.core.model.MediaType
import com.myanitrack.core.model.UserPreferences
import com.myanitrack.feature.browse.navigation.CatalogKind
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CatalogViewModelTest {

    private val discoverRepository = mockk<DiscoverRepository>()
    private val preferencesRepository = mockk<UserPreferencesRepository>()
    private val queries = mutableListOf<DiscoverQuery>()

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
        every { preferencesRepository.preferences } returns flowOf(UserPreferences(hideNsfw = true))
        every { discoverRepository.searchPager(capture(queries)) } returns emptyFlow()
    }

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    private fun state(kind: CatalogKind, mediaType: MediaType = MediaType.ANIME, id: Int = 7) =
        CatalogUiState(mediaType = mediaType, kind = kind, id = id, name = "X")

    private fun viewModel(kind: CatalogKind, mediaType: MediaType, id: Int, name: String) = CatalogViewModel(
        discoverRepository = discoverRepository,
        preferencesRepository = preferencesRepository,
        savedStateHandle = SavedStateHandle(
            mapOf("mediaTypeName" to mediaType.name, "kindName" to kind.name, "id" to id, "name" to name),
        ),
    )

    @Test
    @DisplayName("Tur katalogu tur filtresiyle ve populerlige gore sorgulanir")
    fun `genre query`() {
        val query = buildQuery(state(CatalogKind.GENRE, MediaType.MANGA), CatalogSort.POPULAR, includeNsfw = false)
        assertEquals(MediaType.MANGA, query.mediaType)
        assertEquals(7, query.genreId)
        assertNull(query.producerId)
        assertEquals("members", query.orderBy)
        assertEquals("desc", query.sort)
    }

    @Test
    @DisplayName("Studyo katalogu studyo filtresiyle sorgulanir")
    fun `studio query`() {
        val query = buildQuery(state(CatalogKind.STUDIO), CatalogSort.TOP_RATED, includeNsfw = true)
        assertEquals(7, query.producerId)
        assertNull(query.genreId)
        assertEquals("score", query.orderBy)
        assertTrue(query.includeNsfw)
    }

    @Test
    @DisplayName("Manga icin studyo filtresi yok: filtre dusup tum manga listelenmez, sorgu bos kalir")
    fun `studio filter is not applied to manga`() {
        val query = buildQuery(state(CatalogKind.STUDIO, MediaType.MANGA), CatalogSort.POPULAR, includeNsfw = false)
        assertTrue(query.isEmpty)
    }

    @Test
    @DisplayName("Gecersiz kimlik bos sorgu uretir")
    fun `invalid id yields empty query`() {
        assertTrue(buildQuery(state(CatalogKind.GENRE, id = 0), CatalogSort.POPULAR, false).isEmpty)
    }

    @Test
    @DisplayName("Rota argumanlari okunur; ilk istek NSFW tercihiyle bir kez gider, siralama degisince yenilenir")
    fun `reads arguments and requeries on sort change`() = runTest {
        val vm = viewModel(CatalogKind.STUDIO, MediaType.ANIME, id = 14, name = "Sunrise")
        assertEquals("Sunrise", vm.uiState.value.name)
        assertEquals(CatalogKind.STUDIO, vm.uiState.value.kind)

        // backgroundScope degil: advanceUntilIdle() yalnizca on plan gorevlerini bekliyor,
        // arka plandaki toplayici hic calismazdi. Sonda elle iptal ediliyor.
        val collector = launch { vm.results.collect {} }
        advanceUntilIdle()
        assertEquals(1, queries.size)
        assertEquals(14, queries.single().producerId)
        // hideNsfw = true -> Jikan'a sfw=true gitmeli.
        assertEquals(false, queries.single().includeNsfw)

        vm.selectSort(CatalogSort.NEWEST)
        advanceUntilIdle()
        assertEquals(2, queries.size)
        assertEquals("start_date", queries.last().orderBy)
        verify(exactly = 2) { discoverRepository.searchPager(any()) }
        collector.cancel()
    }
}
