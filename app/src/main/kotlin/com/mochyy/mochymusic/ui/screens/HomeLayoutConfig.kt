// HomeLayoutConfig.kt

package com.mochyy.mochymusic.ui.screens

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.mochyy.mochymusic.R

/** One customizable category/section slot on the Home screen. */
enum class HomeCategorySlot(
    val key: String,
    @param:StringRes val titleRes: Int,
    @param:DrawableRes val iconRes: Int,
) {
    EditorialProjects("editorial_projects", R.string.editorial_projects_section, R.drawable.explore_outlined),
    RecentlyPlayed("recently_played", R.string.recently_played, R.drawable.history),
    Pinned("pinned", R.string.library_pinned, R.drawable.ic_push_pin),
    MostPlayed("most_played", R.string.home_most_played, R.drawable.star),
    Recommendations("recommendations", R.string.home_section_recommendations, R.drawable.sparks),
    FromTheCommunity("from_the_community", R.string.from_the_community, R.drawable.explore_outlined),
    History("history", R.string.home_history, R.drawable.music_history),
    LiveShows("live_shows", R.string.live_shows, R.drawable.slow_motion_video),
    ArtistList("artist_list", R.string.artist_list, R.drawable.artist),
    AccountPlaylists("account_playlists", R.string.home_your_playlists, R.drawable.queue_music),
    DontForgetTheseSongs("dont_forget_these_songs", R.string.dont_forget_these_songs, R.drawable.favorite),
    MusicVideos("music_videos", R.string.music_videos_for_you, R.drawable.slow_motion_video),
    AllTimeHits("all_time_hits", R.string.all_time_hits, R.drawable.ic_np_star_filled),
    DiscoverFeed("feed", R.string.home_section_discover_feed, R.drawable.discover_tune),
    NewReleases("new_releases", R.string.latest_releases, R.drawable.album),
    ;

    companion object {
        val defaults: List<HomeCategorySlot> = entries.toList()
        private val byKey: Map<String, HomeCategorySlot> = entries.associateBy { it.key }

        fun fromKey(key: String): HomeCategorySlot? = byKey[key.trim()]

        /** Parses a saved comma-separated order, appending any newer slots not yet listed. */
        fun parseOrder(raw: String): List<HomeCategorySlot> {
            if (raw.isBlank()) return defaults
            val picked = raw.split(',').mapNotNull(::fromKey).distinct()
            val missing = defaults.filter { it !in picked }
            return picked + missing
        }

        /** Parses a saved comma-separated set of hidden slot keys. */
        fun parseHidden(raw: String): Set<HomeCategorySlot> {
            if (raw.isBlank()) return emptySet()
            return raw.split(',').mapNotNull(::fromKey).toSet()
        }

        fun encode(slots: Collection<HomeCategorySlot>): String =
            slots.joinToString(",") { it.key }
    }
}

/** Maps a rendered [HomeSection] back to its customizable [HomeCategorySlot]. */
fun HomeSection.toSlot(): HomeCategorySlot = when (this) {
    HomeSection.RecentlyPlayed -> HomeCategorySlot.RecentlyPlayed
    HomeSection.Pinned -> HomeCategorySlot.Pinned
    HomeSection.MostPlayed -> HomeCategorySlot.MostPlayed
    HomeSection.FromTheCommunity -> HomeCategorySlot.FromTheCommunity
    HomeSection.History -> HomeCategorySlot.History
    HomeSection.LiveShows -> HomeCategorySlot.LiveShows
    HomeSection.ArtistList -> HomeCategorySlot.ArtistList
    HomeSection.AccountPlaylists -> HomeCategorySlot.AccountPlaylists
    HomeSection.DontForgetTheseSongs -> HomeCategorySlot.DontForgetTheseSongs
    HomeSection.MusicVideos -> HomeCategorySlot.MusicVideos
    HomeSection.AllTimeHits -> HomeCategorySlot.AllTimeHits
    HomeSection.EditorialProjects -> HomeCategorySlot.EditorialProjects
    is HomeSection.Category -> HomeCategorySlot.Recommendations
    HomeSection.NewReleases -> HomeCategorySlot.NewReleases
    is HomeSection.HomePageSection -> HomeCategorySlot.DiscoverFeed
}

/**
 * Applies the user's saved Home category order and hidden set to the default interleaved section list.
 * When no custom order is saved, preserves Home's default interleaved layout while still omitting hidden slots.
 */
fun applyHomeLayout(
    defaultSections: List<HomeSection>,
    orderRaw: String,
    hiddenRaw: String,
): List<HomeSection> {
    val hidden = HomeCategorySlot.parseHidden(hiddenRaw)
    if (orderRaw.isBlank()) {
        return if (hidden.isEmpty()) defaultSections else defaultSections.filter { it.toSlot() !in hidden }
    }
    val grouped = defaultSections.groupBy { it.toSlot() }
    val order = HomeCategorySlot.parseOrder(orderRaw)
    return buildList {
        for (slot in order) {
            if (slot in hidden) continue
            grouped[slot]?.let(::addAll)
        }
    }
}
