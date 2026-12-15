package com.avio.player.data

import android.content.Context
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** One line of the setup progress screen. */
data class PreloadStep(val title: String, val detail: String, val fraction: Float)

/**
 * Loads a playlist into the shared catalogs (and warms a few posters) so Home,
 * Live TV, Filme and Serien can open from memory afterwards. A failed stage
 * is reported and the next stage still runs. The extra programme guide is
 * started in the background so a large XMLTV file cannot block the screen.
 */
object CatalogPreload {
    suspend fun run(context: Context, playlist: PlaylistConfig, onStep: (PreloadStep) -> Unit): List<String> {
        val app = context.applicationContext
        val errors = ArrayList<String>()
        fun step(title: String, detail: String, fraction: Float) = onStep(PreloadStep(title, detail, fraction))

        step("Sender", "Sender werden geladen …", 0.05f)
        val live = Catalogs.live(app, playlist)
        val channels = stage(errors, "Sender") { live.channels(null) } ?: emptyList()
        val groups = stage(errors, "Kategorien") { live.groups() } ?: emptyList()
        step("Sender", if (channels.isEmpty()) "Keine Sender" else "${channels.size} Sender", 0.34f)

        step("Filme", "Filme werden geladen …", 0.4f)
        val movies = Catalogs.vod(app, playlist, VodKind.MOVIES)
        val movieItems = stage(errors, "Filme") { movies.items(null) } ?: emptyList()
        step("Filme", if (movieItems.isEmpty()) "Keine Filme" else "${movieItems.size} Filme", 0.58f)

        step("Serien", "Serien werden geladen …", 0.64f)
        val series = Catalogs.vod(app, playlist, VodKind.SERIES)
        val seriesItems = stage(errors, "Serien") { series.items(null) } ?: emptyList()
        step("Serien", if (seriesItems.isEmpty()) "Keine Serien" else "${seriesItems.size} Serien", 0.82f)

        step("Programmguide", "Programmguide wird im Hintergrund geladen …", 0.88f)
        val names = groups.associate { it.id to it.name }
        if (channels.isNotEmpty()) {
            Catalogs.scope.launch { runCatching { ExtraEpg.ensure(app, channels, names) } }
        }

        step("Startseite", "Startseite wird vorbereitet …", 0.92f)
        val posters = coroutineScope {
            val newestMovies = async { runCatching { movies.newest(20) }.getOrDefault(emptyList()) }
            val newestSeries = async { runCatching { series.newest(20) }.getOrDefault(emptyList()) }
            newestMovies.await().mapNotNull { it.posterUrl } + newestSeries.await().mapNotNull { it.posterUrl }
        }
        val logos = channels.asSequence().mapNotNull { it.logoUrl }.take(16).toList()
        prefetch(app, (posters + logos).distinct().take(36))
        step("Startseite", "Fertig", 1f)
        return errors
    }

    private suspend fun <T> stage(errors: MutableList<String>, name: String, block: suspend () -> T): T? =
        try {
            block()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            errors += "$name: ${error.message ?: "nicht ladbar"}"
            null
        }

    private fun prefetch(context: Context, urls: List<String>) {
        val loader = runCatching { SingletonImageLoader.get(context) }.getOrNull() ?: return
        urls.forEach { url ->
            runCatching { loader.enqueue(ImageRequest.Builder(context).data(url).build()) }
        }
    }
}
