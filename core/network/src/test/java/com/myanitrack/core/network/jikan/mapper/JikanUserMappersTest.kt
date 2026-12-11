package com.myanitrack.core.network.jikan.mapper

import com.myanitrack.core.model.MediaType
import com.myanitrack.core.network.jikan.dto.JikanFavoriteEntryDto
import com.myanitrack.core.network.jikan.dto.JikanFavoritePersonDto
import com.myanitrack.core.network.jikan.dto.JikanImageDto
import com.myanitrack.core.network.jikan.dto.JikanImageSetDto
import com.myanitrack.core.network.jikan.dto.JikanResponse
import com.myanitrack.core.network.jikan.dto.JikanUserFavoritesDto
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

class JikanUserMappersTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    @DisplayName("Jikan favoriler yaniti ayrisir ve dogru turlerle eslenir")
    fun `parses favorites response`() {
        // Jikan /users/{username}/favorites ornek yaniti (kisaltilmis).
        val body = """
            {"data":{
              "anime":[{"mal_id":5114,"url":"https://myanimelist.net/anime/5114",
                "images":{"jpg":{"image_url":"a.jpg","large_image_url":"a-l.jpg"}},
                "title":"Fullmetal Alchemist: Brotherhood","type":"TV","start_year":2009}],
              "manga":[{"mal_id":2,"title":"Berserk","type":"Manga","start_year":1989,
                "images":{"webp":{"image_url":"b.webp"}}}],
              "characters":[{"mal_id":11,"name":"Elric, Edward","url":"x",
                "images":{"jpg":{"image_url":"c.jpg"}}}],
              "people":[{"mal_id":118,"name":"Arakawa, Hiromu","images":{"jpg":{"image_url":"p.jpg"}}}]
            }}
        """.trimIndent()

        val favorites = json.decodeFromString<JikanResponse<JikanUserFavoritesDto>>(body).data!!.toDomain()

        val anime = favorites.anime.single()
        assertEquals(5114, anime.malId)
        assertEquals(MediaType.ANIME, anime.mediaType)
        assertEquals("a-l.jpg", anime.imageUrl)
        assertEquals("TV", anime.subType)
        assertEquals(2009, anime.startYear)

        val manga = favorites.manga.single()
        assertEquals(MediaType.MANGA, manga.mediaType)
        assertEquals("b.webp", manga.imageUrl)

        assertEquals("Elric, Edward", favorites.characters.single().name)
        assertEquals("c.jpg", favorites.characters.single().imageUrl)
        assertEquals(118, favorites.people.single().malId)
    }

    @Test
    @DisplayName("Kimligi ya da adi olmayan bozuk favoriler atlanir")
    fun `skips malformed favorites`() {
        val favorites = JikanUserFavoritesDto(
            anime = listOf(
                JikanFavoriteEntryDto(malId = 0, title = "No id"),
                JikanFavoriteEntryDto(malId = 1, title = " "),
                JikanFavoriteEntryDto(malId = 2, title = "Ok", startYear = 0, type = ""),
            ),
            characters = listOf(
                JikanFavoritePersonDto(malId = 0, name = "No id"),
                JikanFavoritePersonDto(
                    malId = 3,
                    name = "Ok",
                    images = JikanImageSetDto(jpg = JikanImageDto(imageUrl = "c.jpg")),
                ),
            ),
        ).toDomain()

        val anime = favorites.anime.single()
        assertEquals(2, anime.malId)
        assertNull(anime.startYear, "0 yili bilinmiyor demek")
        assertNull(anime.subType)
        assertEquals(3, favorites.characters.single().malId)
        assertTrue(favorites.manga.isEmpty())
    }

    @Test
    @DisplayName("Hic favorisi olmayan kullanici bos sonuc dondurur")
    fun `empty favorites`() {
        val favorites = json.decodeFromString<JikanResponse<JikanUserFavoritesDto>>(
            """{"data":{"anime":[],"manga":[],"characters":[],"people":[]}}""",
        ).data!!.toDomain()
        assertTrue(favorites.isEmpty)
    }
}
