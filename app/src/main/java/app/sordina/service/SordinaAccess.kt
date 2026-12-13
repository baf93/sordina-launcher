package app.sordina.service

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.os.Build
import android.view.accessibility.AccessibilityEvent
import app.sordina.SordinaApp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * L'accessibilità di Sordina: facoltativa, serve a due cose sole.
 * - Freno istantaneo: Android avvisa nell'istante in cui un'app frenata va davanti (dalle recenti, da un link…),
 *   e i controlli a ritmo fisso del freno non servono più.
 * - Doppio tocco in Casa per spegnere lo schermo (come fa la Home del telefono), senza "amministratore del
 *   dispositivo", che dopo ogni spegnimento chiederebbe il PIN al posto dell'impronta.
 *
 * - Scrivere una frase in un'app che non la accetta da fuori (Assist di Home Assistant): per pochi secondi, solo in
 *   quell'app, cerca la casella, ci scrive e invia.
 *
 * Batteria: ascolta solo il cambio di finestra delle app frenate (le altre app non lo svegliano proprio), e guarda il
 * contenuto di una finestra solo durante una [fill], che dura al massimo qualche secondo. Senza app frenate non riceve niente.
 */
class SordinaAccess : AccessibilityService() {
    /** Gli orologi da ascoltare: quelli noti più quello che usa questo telefono (Xiaomi, OnePlus, Motorola…) */
    private val clocks by lazy {
        app.sordina.data.CardDetector.CLOCK_PKGS + listOfNotNull(runCatching {
            packageManager.resolveActivity(android.content.Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS), 0)?.activityInfo?.packageName
        }.getOrNull())
    }
    /** Le app ascoltate adesso: si chiede ad Android di cambiarle solo se cambiano davvero */
    private var watching: Set<String>? = null
    private var watchingTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED

    override fun onServiceConnected() {
        instance = this
        _on.value = true
        watch()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        gone()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        gone()
        super.onDestroy()
    }

    private fun gone() {
        if (instance === this) instance = null
        _on.value = false
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {
        val pkg = e?.packageName?.toString() ?: return
        when (e.eventType) {
            // La conferma dell'Orologio (un messaggio breve, non una notifica): l'ora della sveglia appena impostata
            AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED -> if (pkg in clocks && e.parcelableData !is android.app.Notification) {
                val text = e.text.joinToString(" ")
                if ((applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0) android.util.Log.d("SordinaAlarm", "toast: $text")
                app.sordina.data.AlarmToast.parse(text, System.currentTimeMillis())?.let { at ->
                    SordinaApp.of(this).prefs.addAlarm(at, confirm = true)
                }
            }
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                if (pkg == pending?.pkg) { tryFill(); return }
                runCatching { foreground(pkg) }
                // Un browser davanti: da qui si guarda che sito mostra; un'altra app: i browser tornano muti
                val browser = pkg.takeIf { WebBrake.isBrowser(it) && it in watching.orEmpty() }
                if (browser != front) { front = browser; watch() }
                if (browser != null) soon(0)
            }
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> if (pkg == front) soon(WebBrake.EVERY)
        }
    }

    private val brakes = android.os.Handler(android.os.Looper.getMainLooper())

    /**
     * Un'app frenata ha cambiato finestra: il freno sale solo se è davvero lei davanti.
     * Le app mandano questo avviso anche mentre se ne vanno (tornando a Casa) o quando si rimpiccioliscono
     * in finestrella: lì il freno saliva sopra Casa senza motivo, e la finestrella continuava il video.
     * Se non si capisce chi c'è davanti (le finestre non sono ancora pronte) si riguarda un attimo dopo, poi si frena.
     */
    private fun foreground(pkg: String, attempt: Int = 0) {
        val state = runCatching { windowState(pkg) }.getOrNull()
        val last = attempt >= RECHECK.size
        when {
            state == null || state.front == pkg -> BrakeGuard.onForeground(this, pkg)
            state.pip -> BrakeGuard.onPip(this, pkg)
            // Le finestre di Android arrivano un attimo dopo l'avviso: si riguarda prima di decidere
            !last -> brakes.postDelayed({ runCatching { foreground(pkg, attempt + 1) } }, RECHECK[attempt])
            state.front == null -> BrakeGuard.onForeground(this, pkg)
            // Davanti c'è un'altra app (o Casa): l'avviso era di un'app che se ne andava
        }
    }

    /** [front]: l'app della finestra attiva (null: non si sa). [pip]: [pkg] è in finestrella. */
    private class Windows(val front: String?, val pip: Boolean)

    private fun windowState(pkg: String): Windows? {
        val list = windows ?: return null
        if (list.isEmpty()) return null
        val apps = list.filter { it.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION }
        val pip = Build.VERSION.SDK_INT >= 33 && apps.any { it.isInPictureInPictureMode && it.root?.packageName?.toString() == pkg }
        val active = apps.firstOrNull { (it.isActive || it.isFocused) && !(Build.VERSION.SDK_INT >= 33 && it.isInPictureInPictureMode) }
        return Windows(active?.root?.packageName?.toString(), pip)
    }

    /** Le app frenate in finestrella adesso (tornando a Casa): si fermano. */
    private fun pipNow(braked: Set<String>) {
        if (Build.VERSION.SDK_INT < 33) return
        val list = windows ?: return
        list.filter { it.isInPictureInPictureMode }.mapNotNull { it.root?.packageName?.toString() }
            .filter { it in braked }.forEach { BrakeGuard.onPip(this, it) }
    }

    /** Il browser davanti adesso, se ce n'è uno da guardare */
    private var front: String? = null
    private var checking = false
    private val web = android.os.Handler(android.os.Looper.getMainLooper())

    /** Si guarda l'indirizzo fra [ms]: al massimo uno sguardo alla volta, così una pagina che si muove non costa niente */
    private fun soon(ms: Long) {
        if (checking) return
        checking = true
        web.postDelayed({ checking = false; runCatching { checkWeb() } }, ms)
    }

    private fun checkWeb() {
        val b = front ?: return
        val root = rootInActiveWindow ?: return
        if (root.packageName?.toString() != b) return
        val url = WebBrake.url(b, root) ?: return
        val prefs = SordinaApp.of(this).prefs
        val app = WebBrake.appFor(url, prefs.braked) ?: return
        BrakeGuard.onWeb(this, app, b)
    }

    override fun onInterrupt() {}

    /** Ascolta solo le app frenate (o nessuna: solo Sordina stessa, che non manda mai niente di utile qui). */
    private fun watch() {
        val prefs = SordinaApp.of(this).prefs
        val on = prefs.brakeGuard && prefs.instantBrake && prefs.braked.isNotEmpty()
        // Sordina sempre: così si sa quando un browser non è più davanti
        val want = (if (on) prefs.braked + WebBrake.browsers(prefs.braked) + packageName else setOf(packageName))
            .let { w -> pending?.let { w + it.pkg } ?: w }
            // E l'Orologio: solo la sua conferma "Sveglia impostata tra…" (succede quando imposti una sveglia, cioè quasi mai)
            .plus(clocks)
        if (front != null && front !in want) front = null
        // Il contenuto delle pagine arriva solo mentre un browser è davanti, e a mazzetti
        val types = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED or (if (front != null) AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED else 0)
        val timeout = if (front != null) 300L else 0L
        if (want == watching && types == watchingTypes) return
        val info = serviceInfo ?: return
        info.eventTypes = types
        info.notificationTimeout = timeout
        // Un elenco vuoto vorrebbe dire "tutte le app": non succede mai, al minimo c'è Sordina
        info.packageNames = want.toTypedArray()
        runCatching { serviceInfo = info }.onSuccess { watching = want; watchingTypes = types }
    }

    /** Una frase da scrivere (e inviare) nella casella di [pkg], entro [until]. */
    private class Fill(val pkg: String, val text: String, val send: Boolean, val until: Long) {
        /** Quando è comparsa la casella (0: non ancora): si aspetta che la tastiera dell'app finisca di partire */
        var seenAt = 0L
        /** Quante volte si è scritto: si controlla che il testo sia rimasto quello giusto prima di inviare */
        var writes = 0
    }
    private val main = android.os.Handler(android.os.Looper.getMainLooper())

    /** Cerca la casella nella finestra di davanti: se c'è, scrive e invia; se no riprova fra poco, fino alla scadenza. */
    private fun tryFill() {
        val f = pending ?: return
        if (android.os.SystemClock.uptimeMillis() > f.until) { done(); return }
        // La finestra dell'app (anche se Android considera ancora attiva quella di Sordina): la prima con una casella
        val roots = runCatching { windows.mapNotNull { it.root } }.getOrDefault(emptyList()) + listOfNotNull(runCatching { rootInActiveWindow }.getOrNull())
        val box = roots.filter { it.packageName?.toString() == f.pkg }.firstNotNullOfOrNull { editable(it) }
        val now = android.os.SystemClock.uptimeMillis()
        main.removeCallbacksAndMessages(null)
        if (box == null) { main.postDelayed({ tryFill() }, 200); return }
        // Appena comparsa: la tastiera dell'app sta ancora partendo e si mangerebbe le prime lettere. Un attimo.
        if (f.seenAt == 0L) { f.seenAt = now; main.postDelayed({ tryFill() }, 450); return }
        // Già scritto: se il testo è rimasto quello giusto si invia, se no si riscrive (al massimo tre volte)
        if (f.writes > 0 && box.text?.toString() == f.text) {
            // Si invia solo se la casella è una sola: con più caselle (un modulo, una ricerca e una chat)
            // non si sa quale sia quella giusta, e la frase resta scritta per te
            val many = roots.filter { it.packageName?.toString() == f.pkg }.sumOf { editables(it) } > 1
            if (f.send && !many && Build.VERSION.SDK_INT >= 30) {
                box.performAction(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
                // La casella perde il fuoco: ridata la tastiera, non torna su da sola sopra la risposta
                box.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLEAR_FOCUS)
            }
            done(); return
        }
        if (f.writes >= 3) { done(); return }
        val args = android.os.Bundle().apply { putCharSequence(android.view.accessibility.AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, f.text) }
        if (box.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_SET_TEXT, args)) f.writes++
        main.postDelayed({ tryFill() }, 250)
    }

    /** Per le frasi da inviare la tastiera non serve: resta nascosta da quando si apre l'app finché non è inviata. */
    private val keys = android.os.Handler(android.os.Looper.getMainLooper())
    private fun keyboard(show: Boolean) {
        keys.removeCallbacksAndMessages(null)
        val kb = softKeyboardController
        if (!show) runCatching { kb.showMode = SHOW_MODE_HIDDEN }
        // Ridata un attimo dopo l'invio: si vede la risposta, e alla prossima casella toccata torna
        else keys.postDelayed({ runCatching { kb.showMode = SHOW_MODE_AUTO } }, 700)
    }

    private fun done() {
        pending = null
        keyboard(show = true)
        main.removeCallbacksAndMessages(null)
        watch()
    }

    private fun editables(n: android.view.accessibility.AccessibilityNodeInfo, depth: Int = 0): Int {
        if (depth > 40) return 0
        var k = if (n.isEditable && n.isVisibleToUser) 1 else 0
        for (i in 0 until n.childCount) n.getChild(i)?.let { k += editables(it, depth + 1) }
        return k
    }

    private fun editable(n: android.view.accessibility.AccessibilityNodeInfo): android.view.accessibility.AccessibilityNodeInfo? {
        if (n.isEditable && n.isVisibleToUser) return n
        for (i in 0 until n.childCount) n.getChild(i)?.let { c -> editable(c)?.let { return it } }
        return null
    }

    companion object {
        @Volatile private var instance: SordinaAccess? = null
        @Volatile private var pending: Fill? = null

        /**
         * Scrive [text] nella prima casella di [pkg] appena si apre; con [send] la invia anche (mai per i messaggi alle persone). Va chiamata subito prima di aprire l'app.
         * false se l'accessibilità non è accesa (allora resta l'incolla a mano).
         */
        fun fill(pkg: String, text: String, send: Boolean): Boolean {
            val s = instance ?: return false
            pending = Fill(pkg, text, send, android.os.SystemClock.uptimeMillis() + 5000)
            if (send) s.keyboard(show = false)
            s.main.post { runCatching { s.watch(); s.tryFill() } }
            return true
        }
        private val _on = MutableStateFlow(false)
        /** L'accessibilità di Sordina è accesa e collegata */
        val on: StateFlow<Boolean> = _on

        fun active(): Boolean = instance != null

        /** Accesa nelle impostazioni di Android (anche se il servizio non si è ancora collegato). */
        fun isEnabled(context: Context): Boolean {
            if (instance != null) return true
            val flat = android.provider.Settings.Secure.getString(context.contentResolver, android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
            return flat.split(':').any { android.content.ComponentName.unflattenFromString(it)?.packageName == context.packageName }
        }

        /** Accesa nelle impostazioni ma scollegata (Android non l'ha riavviata dopo aver chiuso Sordina): la si risveglia. */
        fun revive(context: Context, waited: Boolean = false) {
            if (instance == null && isEnabled(context)) Revive.kick(context, SordinaAccess::class.java, waited)
        }

        /** Le app frenate (o l'opzione) sono cambiate: si aggiorna cosa ascoltare. */
        /** Fra un controllo e l'altro delle finestre, quando non è chiaro chi c'è davanti */
        private val RECHECK = longArrayOf(200, 400)

        fun refresh() { instance?.let { s -> runCatching { s.watch() } } }

        /** Tornando a Casa: un'app frenata rimasta in finestrella? Si guarda subito e dopo l'animazione del ritorno. */
        fun checkPip(braked: Set<String>) {
            val s = instance ?: return
            s.brakes.postDelayed({ runCatching { s.pipNow(braked) } }, 300)
            s.brakes.postDelayed({ runCatching { s.pipNow(braked) } }, 1200)
        }

        /** Spegne lo schermo come il tasto laterale. false se l'accessibilità non c'è. */
        fun lock(): Boolean {
            val s = instance ?: return false
            if (Build.VERSION.SDK_INT < 28) return false
            return s.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
        }

        /** Chi ha chiesto di accenderla: prima di mandare nelle impostazioni si spiega e si chiede il consenso (AccessConsent). */
        val asking = MutableStateFlow(false)

        /** Accenderla: prima l'informativa nell'app, poi, se l'utente accetta, le impostazioni di Android. */
        fun openSettings(@Suppress("UNUSED_PARAMETER") context: Context) { asking.value = true }

        /** Le impostazioni di Android dove si accende: solo dopo il consenso. */
        fun openSystemSettings(context: Context) {
            runCatching {
                context.startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }
}
