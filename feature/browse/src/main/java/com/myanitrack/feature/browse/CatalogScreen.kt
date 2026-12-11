package com.myanitrack.feature.browse

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.collectAsLazyPagingItems
import com.myanitrack.core.model.MediaType
import com.myanitrack.feature.browse.navigation.CatalogKind

/**
 * Tur ya da studyo katalogu: ust cubukta ad ve tur, altinda siralama secenekleri
 * ve Kesfet ekraniyla ayni sayfali izgara.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CatalogRoute(
    onBack: () -> Unit,
    onOpenMedia: (MediaType, Int) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CatalogViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val results = viewModel.results.collectAsLazyPagingItems()

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = uiState.name,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = catalogSubtitle(uiState.kind, uiState.mediaType),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = stringResource(R.string.catalog_back),
                        )
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(CatalogSort.entries, key = { it.name }) { sort ->
                    FilterChip(
                        selected = sort == uiState.sort,
                        onClick = { viewModel.selectSort(sort) },
                        label = { Text(sortLabel(sort)) },
                    )
                }
            }
            MediaGrid(items = results, onOpenMedia = onOpenMedia)
        }
    }
}

@Composable
private fun catalogSubtitle(kind: CatalogKind, mediaType: MediaType): String {
    val kindLabel = stringResource(
        when (kind) {
            CatalogKind.GENRE -> R.string.catalog_kind_genre
            CatalogKind.STUDIO -> R.string.catalog_kind_studio
        },
    )
    val typeLabel = stringResource(
        if (mediaType.isAnime) {
            com.myanitrack.core.ui.R.string.media_type_anime
        } else {
            com.myanitrack.core.ui.R.string.media_type_manga
        },
    )
    return "$kindLabel · $typeLabel"
}

@Composable
private fun sortLabel(sort: CatalogSort): String = stringResource(
    when (sort) {
        CatalogSort.POPULAR -> R.string.catalog_sort_popular
        CatalogSort.TOP_RATED -> R.string.catalog_sort_top_rated
        CatalogSort.NEWEST -> R.string.catalog_sort_newest
    },
)
