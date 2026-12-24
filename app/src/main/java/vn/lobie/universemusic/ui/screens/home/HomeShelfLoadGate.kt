package vn.lobie.universemusic.ui.screens.home

/**
 * Only the newest home-shelf load may publish or cache results.
 * A pull-to-refresh during the first load supersedes it; without
 * this check the stale load could overwrite fresher shelves and
 * refill the cache the refresh had just cleared.
 */
class HomeShelfLoadGate {
    @Volatile
    private var generation = 0

    @Synchronized
    fun begin(): Int = ++generation

    fun isCurrent(candidate: Int): Boolean = candidate == generation
}
