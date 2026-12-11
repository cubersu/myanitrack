package com.myanitrack.feature.browse

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.myanitrack.core.domain.repository.DiscoverRepository
import com.myanitrack.core.domain.repository.UserPreferencesRepository
import com.myanitrack.core.model.DiscoverQuery
import com.myanitrack.core.model.MediaNode
import com.myanitrack.core.model.MediaType
import com.myanitrack.feature.browse.navigation.CatalogKind
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/** Katalog siralamasi. Degerler Jikan `order_by` / `sort` parametreleridir. */
enum class CatalogSort(val orderBy: String, val sort: String) {
    POPULAR("members", "desc"),
    TOP_RATED("score", "desc"),
    NEWEST("start_date", "desc"),
}

data class CatalogUiState(
    val mediaType: MediaType,
    val kind: CatalogKind,
    val id: Int,
    val name: String,
    val sort: CatalogSort = CatalogSort.POPULAR,
)

/**
 * Bir tur ya da studyonun yapimlari, secilen siraya gore sayfali.
 *
 * Argumanlar [SavedStateHandle]-dan dogrudan okunuyor (bkz. `DetailsArgs`):
 * `toRoute()` `android.os.Bundle` kullaniyor ve JVM birim testlerinde calismiyor.
 */
@HiltViewModel
class CatalogViewModel @Inject constructor(
    private val discoverRepository: DiscoverRepository,
    preferencesRepository: UserPreferencesRepository,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val state = MutableStateFlow(
        CatalogUiState(
            mediaType = savedStateHandle.get<String>(KEY_MEDIA_TYPE)
                ?.let { name -> MediaType.entries.firstOrNull { it.name == name } }
                ?: MediaType.ANIME,
            kind = savedStateHandle.get<String>(KEY_KIND)
                ?.let { name -> CatalogKind.entries.firstOrNull { it.name == name } }
                ?: CatalogKind.GENRE,
            id = savedStateHandle.get<Int>(KEY_ID) ?: 0,
            name = savedStateHandle.get<String>(KEY_NAME).orEmpty(),
        ),
    )
    val uiState: StateFlow<CatalogUiState> = state.asStateFlow()

    /**
     * NSFW tercihi sorguya dahil edilmeden ilk istek gonderilmiyor: aksi halde
     * once varsayilanla, tercih okununca bir daha - iki Jikan istegi giderdi.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val results: Flow<PagingData<MediaNode>> =
        combine(
            state.map { it.sort }.distinctUntilChanged(),
            preferencesRepository.preferences.map { !it.hideNsfw }.distinctUntilChanged(),
        ) { sort, includeNsfw -> buildQuery(state.value, sort, includeNsfw) }
            .distinctUntilChanged()
            .flatMapLatest { query -> discoverRepository.searchPager(query) }
            .cachedIn(viewModelScope)

    fun selectSort(sort: CatalogSort) {
        state.update { it.copy(sort = sort) }
    }

    private companion object {
        const val KEY_MEDIA_TYPE = "mediaTypeName"
        const val KEY_KIND = "kindName"
        const val KEY_ID = "id"
        const val KEY_NAME = "name"
    }
}

/**
 * Katalog sorgusu. Gecersiz kimlik (0) bos sorgu uretir; depo bos sorguya
 * istek gondermeden bos liste doner.
 *
 * Studyo filtresi Jikan'da yalnizca anime aramasinda var; manga icin istenirse
 * filtre dusurulup tum manga listelenmesin diye bos sorgu donuyor.
 */
internal fun buildQuery(state: CatalogUiState, sort: CatalogSort, includeNsfw: Boolean): DiscoverQuery {
    val validId = state.id.takeIf { it > 0 }
    val isStudio = state.kind == CatalogKind.STUDIO
    return DiscoverQuery(
        mediaType = state.mediaType,
        genreId = validId.takeIf { !isStudio },
        producerId = validId.takeIf { isStudio && state.mediaType.isAnime },
        orderBy = sort.orderBy,
        sort = sort.sort,
        includeNsfw = includeNsfw,
    )
}
