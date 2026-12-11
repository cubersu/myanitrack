package com.myanitrack.feature.browse.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.myanitrack.core.model.MediaType
import com.myanitrack.feature.browse.CatalogRoute
import kotlinx.serialization.Serializable

/** Katalog neye gore suzuluyor. */
enum class CatalogKind {
    /** Tur, tema ya da demografi - Jikan hepsini `genres` parametresiyle kabul ediyor. */
    GENRE,

    /** Animasyon studyosu (Jikan `producers`). Yalnizca anime icin anlamli. */
    STUDIO,
}

/**
 * Bir tur ya da studyonun yapimlari.
 *
 * Detay sayfasindaki tur/studyo etiketlerinden acilir. Rota :feature:browse
 * icinde tanimli; :feature:details bunu bilmiyor, yalnizca lambda cagiriyor -
 * feature modulleri birbirine bagimli olmuyor.
 */
@Serializable
data class CatalogDestination(
    val mediaTypeName: String,
    val kindName: String,
    val id: Int,
    val name: String,
)

fun NavController.navigateToGenreCatalog(mediaType: MediaType, genreId: Int, name: String) {
    navigate(CatalogDestination(mediaType.name, CatalogKind.GENRE.name, genreId, name))
}

fun NavController.navigateToStudioCatalog(studioId: Int, name: String) {
    navigate(CatalogDestination(MediaType.ANIME.name, CatalogKind.STUDIO.name, studioId, name))
}

fun NavGraphBuilder.catalogScreen(
    onBack: () -> Unit,
    onOpenMedia: (MediaType, Int) -> Unit,
) {
    composable<CatalogDestination> {
        CatalogRoute(onBack = onBack, onOpenMedia = onOpenMedia)
    }
}
