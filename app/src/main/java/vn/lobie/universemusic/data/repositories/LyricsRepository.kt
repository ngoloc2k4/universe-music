package vn.lobie.universemusic.data.repositories

import vn.lobie.universemusic.models.Song
import vn.lobie.universemusic.models.lyrics.Lyrics
import vn.lobie.universemusic.models.lyrics.LyricsProvider
import vn.lobie.universemusic.models.lyrics.LyricsQuery
import vn.lobie.universemusic.models.lyrics.providers.BetterLyricsProvider
import vn.lobie.universemusic.models.lyrics.providers.LrcLibProvider
import vn.lobie.universemusic.models.lyrics.providers.GeniusProvider
import vn.lobie.universemusic.models.lyrics.providers.LyricsOvhProvider
import vn.lobie.universemusic.models.lyrics.providers.YoutubeCaptionsProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Multi-source free lyrics: LRCLIB and BetterLyrics (synced) plus
 * lyrics.ovh (plain) run in parallel. The first synced result to
 * arrive is shown at once instead of waiting for every source; plain
 * results are only used once no synced source can still answer, in
 * provider order. One provider failing or hanging never blocks the
 * others beyond the shared deadline.
 */
class LyricsRepository(
    private val providers: List<LyricsProvider>? = null
) {
    private fun activeProviders(): List<LyricsProvider> {
        providers?.let { return it }
        val prefs = vn.lobie.universemusic.core.SourcePrefs
        val byKey = mapOf(
            "lrclib" to (prefs.lyricsLrclib to { LrcLibProvider() }),
            "better" to (prefs.lyricsBetterLyrics to { BetterLyricsProvider() }),
            "captions" to (prefs.lyricsYoutubeCaptions to { YoutubeCaptionsProvider() }),
            "ovh" to (prefs.lyricsOvh to { LyricsOvhProvider() }),
            "genius" to (prefs.lyricsGenius to { GeniusProvider() }),
        )
        val order = vn.lobie.universemusic.core.SourceOrderLogic
            .completeOrder(prefs.sourceOrder, byKey.keys.toList())
        return order.mapNotNull { key ->
            byKey[key]?.takeIf { it.first }?.second?.invoke()
        }
    }

    suspend fun getLyrics(song: Song): Lyrics? =
        raceLyricsProviders(
            activeProviders(),
            LyricsQuery.fromSong(song),
            PROVIDER_TIMEOUT_MS,
        )

    companion object {
        private const val PROVIDER_TIMEOUT_MS = 8_000L
    }
}

/**
 * Runs [providers] in parallel and returns as soon as one delivers
 * synced lyrics. Plain lyrics wait for the remaining providers (or
 * the [timeoutMs] deadline, counted from the parallel start) in case
 * a synced result is still on its way, then the earliest provider in
 * list order wins.
 *
 * Providers do blocking HTTP, which coroutine cancellation cannot
 * interrupt, so they run in a detached scope: once the answer is
 * decided the caller returns immediately and any provider still
 * blocked in a request finishes in the background with its result
 * discarded, instead of holding the lyrics screen hostage.
 */
internal suspend fun raceLyricsProviders(
    providers: List<LyricsProvider>,
    query: LyricsQuery,
    timeoutMs: Long,
): Lyrics? {
    if (providers.isEmpty()) return null
    val results = Channel<Pair<Int, Lyrics?>>(Channel.UNLIMITED)
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val jobs = providers.mapIndexed { index, provider ->
        scope.launch {
            val result = try {
                provider.getLyrics(query)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            results.trySend(index to result)
        }
    }
    val plainByProvider = arrayOfNulls<Lyrics>(providers.size)
    var synced: Lyrics? = null
    try {
        withTimeoutOrNull(timeoutMs) {
            var remaining = providers.size
            while (remaining > 0 && synced == null) {
                val (index, result) = results.receive()
                remaining--
                when {
                    result == null -> Unit
                    result.hasSynced -> synced = result
                    else -> plainByProvider[index] = result
                }
            }
        }
    } finally {
        jobs.forEach { it.cancel() }
    }
    return synced ?: plainByProvider.firstOrNull { it != null }
}
