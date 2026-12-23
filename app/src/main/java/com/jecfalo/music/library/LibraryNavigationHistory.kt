package com.jecfalo.music.library

data class ScrollPosition(
    val index: Int = 0,
    val offset: Int = 0
)

class LibraryNavigationHistory(
    initialFilter: LibraryFilter = LibraryFilter.AllSongs
) {
    var currentFilter: LibraryFilter = initialFilter
        private set

    private val backStack = ArrayDeque<LibraryFilter>()
    private val scrollPositions = mutableMapOf<String, ScrollPosition>()

    fun selectRoot(filter: LibraryFilter): LibraryFilter {
        backStack.clear()
        val detailKeys = scrollPositions.keys.filter { it.startsWith("detail:") }
        detailKeys.forEach { scrollPositions.remove(it) }
        currentFilter = filter
        return currentFilter
    }

    fun push(filter: LibraryFilter): LibraryFilter {
        if (filter == currentFilter) return currentFilter
        if (backStack.size >= MAX_STACK_DEPTH) {
            backStack.removeFirst()
        }
        backStack.addLast(currentFilter)
        currentFilter = filter
        return currentFilter
    }

    fun pop(): LibraryFilter? {
        val popped = currentFilter
        val target = when {
            backStack.isNotEmpty() -> backStack.removeLast()
            !isRootFilter(popped) -> naturalRootFor(popped)
            else -> return null
        }

        currentFilter = target
        val stillActive = popped == currentFilter || backStack.contains(popped)
        if (!stillActive && !isRootFilter(popped)) {
            scrollPositions.remove(scrollKeyFor(popped))
            if (popped is LibraryFilter.ByArtist) {
                scrollPositions.remove(artistAlbumsRowScrollKey(popped.artistName))
            }
        }
        return currentFilter
    }

    fun canNavigateBack(): Boolean {
        return backStack.isNotEmpty() || !isRootFilter(currentFilter)
    }

    fun getScrollPosition(key: String): ScrollPosition {
        return scrollPositions[key] ?: ScrollPosition()
    }

    fun saveScrollPosition(key: String, index: Int, offset: Int) {
        val allowed = key.startsWith("root:") || isKeyInActiveNavigation(key)
        if (!allowed) return
        scrollPositions[key] = ScrollPosition(
            index = index.coerceAtLeast(0),
            offset = offset.coerceAtLeast(0)
        )
    }

    private fun isKeyInActiveNavigation(key: String): Boolean {
        if (matchesFilterKey(currentFilter, key)) return true
        return backStack.any { matchesFilterKey(it, key) }
    }

    private fun matchesFilterKey(filter: LibraryFilter, key: String): Boolean {
        if (scrollKeyFor(filter) == key) return true
        if (filter is LibraryFilter.ByArtist && artistAlbumsRowScrollKey(filter.artistName) == key) {
            return true
        }
        return false
    }

    private fun naturalRootFor(filter: LibraryFilter): LibraryFilter {
        return when (filter) {
            is LibraryFilter.ByAlbum -> LibraryFilter.Albums
            is LibraryFilter.ByArtist -> LibraryFilter.Artists
            is LibraryFilter.SongsList,
            is LibraryFilter.TopSongs,
            is LibraryFilter.RecentlyPlayedAll,
            is LibraryFilter.RecentlyAdded -> LibraryFilter.AllSongs
            else -> filter
        }
    }

    companion object {
        private const val MAX_STACK_DEPTH = 20
        const val HOME_SEARCH_SCROLL_KEY = "root:home_search"

        fun scrollKeyFor(filter: LibraryFilter): String = when (filter) {
            is LibraryFilter.AllSongs -> "root:home"
            is LibraryFilter.Albums -> "root:albums"
            is LibraryFilter.Artists -> "root:artists"
            is LibraryFilter.Favorites -> "root:favorites"
            is LibraryFilter.ByAlbum -> "detail:album:${filter.albumName}"
            is LibraryFilter.ByArtist -> "detail:artist:${ArtistParser.canonicalArtistKey(filter.artistName)}"
            is LibraryFilter.SongsList -> "detail:songs_list"
            is LibraryFilter.TopSongs -> "detail:top_songs"
            is LibraryFilter.RecentlyPlayedAll -> "detail:recently_played_all"
            is LibraryFilter.RecentlyAdded -> "detail:recently_added"
        }

        fun artistAlbumsRowScrollKey(artistName: String): String =
            "detail:artist_albums_row:${ArtistParser.canonicalArtistKey(artistName)}"

        fun isRootFilter(filter: LibraryFilter): Boolean = when (filter) {
            is LibraryFilter.AllSongs,
            is LibraryFilter.Albums,
            is LibraryFilter.Artists,
            is LibraryFilter.Favorites -> true
            else -> false
        }
    }
}
