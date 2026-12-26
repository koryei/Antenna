package com.koryei.antenna.portal

import kotlinx.serialization.Serializable

/** The three libraries a portal offers. [api] is the `type` query parameter. */
enum class Kind(val api: String) { LIVE("itv"), MOVIE("vod"), SERIES("series") }

data class Category(val id: String, val title: String)

data class Channel(
    val id: String,
    val number: Int,
    val name: String,
    val genreId: String,
    val cmd: String,
    val logo: String = "",
)

data class Programme(val start: Long, val stop: Long, val title: String, val description: String)

/** A movie or a series as it appears in a portal list. */
@Serializable
data class Title(
    val id: String,
    val kind: Kind,
    val name: String,
    val poster: String = "",
    val description: String = "",
    val year: String = "",
    val rating: String = "",
    val genres: String = "",
    val minutes: Int = 0,
    val cmd: String = "",
    /** Episode numbers, on portals that list a show's episodes on the item itself. */
    val episodeNumbers: List<Int> = emptyList(),
)

/** A show, including one a portal lists under movies with its episode numbers on the item. */
val Title.hasEpisodes: Boolean get() = kind == Kind.SERIES || episodeNumbers.isNotEmpty()

data class TitlePage(val items: List<Title>, val page: Int, val total: Int, val pageSize: Int) {
    val hasMore: Boolean get() = items.isNotEmpty() && page * pageSize < total
}

data class Season(val id: String, val name: String, val cmd: String, val episodeNumbers: List<Int>)

data class Episode(
    val id: String,
    val name: String,
    /** What create_link needs. Blank means the portal wants the file list looked up first. */
    val cmd: String,
    /** The `series` parameter of create_link: the episode number, or blank. */
    val series: String,
)

class PortalException(
    val action: String,
    val reason: String,
    cause: Throwable? = null,
    /** Set when the portal answered with a status other than success. */
    val http: Int? = null,
) :
    Exception("$action failed: $reason", cause)

/**
 * The screens tell items apart by ID, and stop the app when two share one. Portals do send repeats,
 * and dividers such as "--- SPORTS ---" with no ID at all, so only the first of each is kept.
 */
inline fun <T> List<T>.distinctById(id: (T) -> String): List<T> {
    val seen = HashSet<String>()
    return filter { item -> id(item).let { it.isNotEmpty() && seen.add(it) } }
}
