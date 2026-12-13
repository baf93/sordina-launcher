package app.sordina.service

import android.content.ComponentName
import android.content.Context
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper

/**
 * Le app che sanno andare in finestrella (YouTube, Netflix, i browser…) scavalcavano il freno: il freno saliva
 * sopra l'app, lei si rimpiccioliva e il video continuava sopra a tutto, Casa compresa.
 * Android non lascia chiudere la finestrella di un'altra app, ma il video sì: si mette in pausa,
 * e se lo fai ripartire dalla finestrella torna in pausa, finché non apri l'app passando dal freno.
 *
 * Passa dalle sessioni multimediali (serve l'accesso alle notifiche, che Sordina ha già). Dura al massimo [HOLD]:
 * dopo, una finestrella dimenticata non si tiene d'occhio per sempre.
 */
object PipGuard {
    private const val HOLD = 30 * 60_000L
    private val main = Handler(Looper.getMainLooper())

    private class Held(val controller: MediaController, val callback: MediaController.Callback, val until: Long)
    private val held = HashMap<String, Held>()

    /** [pkg] non deve far vedere niente: pausa adesso, e di nuovo se riparte. */
    fun hold(context: Context, pkg: String) = main.post { runCatching { holdNow(context.applicationContext, pkg) } }

    /** Sei passato dal freno per [pkg]: il suo video è di nuovo tuo. */
    fun release(pkg: String) = main.post { held.remove(pkg)?.let { runCatching { it.controller.unregisterCallback(it.callback) } } }

    private fun holdNow(context: Context, pkg: String) {
        val msm = context.getSystemService(MediaSessionManager::class.java) ?: return
        // Senza l'accesso alle notifiche le sessioni non si vedono: non si può fare niente
        val controllers = runCatching { msm.getActiveSessions(ComponentName(context, SordinaListener::class.java)) }.getOrNull() ?: return
        val c = controllers.firstOrNull { it.packageName == pkg } ?: return
        pause(c)
        held[pkg]?.let { old -> if (old.controller.sessionToken == c.sessionToken) { held[pkg] = Held(c, old.callback, System.currentTimeMillis() + HOLD); return }; runCatching { old.controller.unregisterCallback(old.callback) } }
        val cb = object : MediaController.Callback() {
            override fun onPlaybackStateChanged(state: PlaybackState?) {
                val h = held[pkg] ?: return
                if (System.currentTimeMillis() > h.until) { release(pkg); return }
                if (state?.state == PlaybackState.STATE_PLAYING) pause(c)
            }
            override fun onSessionDestroyed() { release(pkg) }
        }
        runCatching { c.registerCallback(cb, main) }
        held[pkg] = Held(c, cb, System.currentTimeMillis() + HOLD)
    }

    private fun pause(c: MediaController) {
        if (c.playbackState?.state != PlaybackState.STATE_PLAYING) return
        runCatching { c.transportControls.pause() }
    }
}
