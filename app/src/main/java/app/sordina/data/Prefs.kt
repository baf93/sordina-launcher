package app.sordina.data

import app.sordina.Edition

import app.sordina.R
import app.sordina.tr

import android.content.Context
import android.content.SharedPreferences
import app.sordina.ui.theme.ThemeFamily
import app.sordina.ui.theme.ThemeMode
import org.json.JSONObject

/** Come arriva una notifica: SEMPRE (un'app che entra), SUBITO (passa), RIEPILOGO (aspetta in sordina). Nomi interni, mai mostrati. */
enum class Level { SEMPRE, SUBITO, RIEPILOGO }

/**
 * Una routine di Home Assistant (scena o script) abilitata in Sordina: [auth] con l'impronta;
 * [alarm] un allarme salvato da disattivare prima (allora l'impronta c'è sempre: apre il codice).
 * [phrases]: le tue frasi per lanciarla oltre al nome ("sto entrando").
 */
/**
 * Una routine di Home Assistant in Sordina. [on]: si lancia (spenta tiene le scelte). [alarm]: un allarme salvato,
 * da disattivare prima ([arm] false) o da inserire dopo ([arm] true). Con un allarme l'impronta c'è sempre.
 */
data class SavedRoutine(val name: String, val auth: Boolean, val alarm: String? = null, val phrases: List<String> = emptyList(), val arm: Boolean = false, val on: Boolean = true,
    /** Anche fra i riquadri di Casa sullo schermo dell'auto */
    val car: Boolean = false)

/**
 * Un allarme di Home Assistant salvato per l'impronta: [enc] è il codice cifrato, vuoto se l'allarme non lo chiede.
 * [arm]: si può anche inserire da Sordina (spento all'inizio); [mode] la modalità predefinita (away, home, night…);
 * [codeArm]: l'allarme vuole il codice anche per inserire (allora serve l'impronta, se no si inserisce subito).
 */
data class SavedAlarm(val name: String, val enc: String, val arm: Boolean = false, val mode: String? = null, val codeArm: Boolean = true,
    /** Anche fra i riquadri di Casa sullo schermo dell'auto: lo stato, e un tocco inserisce o disinserisce */
    val car: Boolean = false)

/** Quanto mostrare sulla schermata di blocco. */
enum class LockPrivacy(private val labelRes: Int, private val exampleRes: Int) {
    NUMBERS(R.string.lock_numbers, R.string.lock_numbers_ex),
    NAMES(R.string.lock_names, R.string.lock_names_ex),
    MESSAGES(R.string.lock_messages, R.string.lock_messages_ex),
    ;
    val label: String get() = tr(labelRes)
    val example: String get() = tr(exampleRes)
}

/** Impostazioni locali. Niente cloud, niente account. */
class Prefs(context: Context) {
    private val sp: SharedPreferences = context.getSharedPreferences("sordina", Context.MODE_PRIVATE)

    private fun str(k: String, d: String) = sp.getString(k, d) ?: d
    private fun put(block: SharedPreferences.Editor.() -> Unit) = sp.edit().apply(block).apply()

    init { migrateNotif() }

    /**
     * Le regole delle notifiche diventano "tutto aspetta, tranne": le app entrano o no (niente più "aspetta" esplicito),
     * i tipi e le chat si possono solo spegnere dentro un'app, le persone entrano ovunque o da un'app sola.
     * Gira una volta (e dopo un'importazione, che può portare regole vecchie).
     */
    fun migrateNotif(force: Boolean = false) {
        if (!force && sp.getInt("notifModel", 0) >= 2) return
        appLevels = appLevels.filterValues { it != Level.RIEPILOGO }.mapValues { Level.SEMPRE }
        channelRules = channelRules.filterValues { it == Level.RIEPILOGO }
        val old = personRules
        // Le regole vecchie solo col nome valevano su tutte le app: chi passava entra ovunque, chi aspettava aspetta già
        val everywhere = old.filter { '|' !in it.key && it.value != Level.RIEPILOGO }.keys
        if (everywhere.isNotEmpty()) importantNames = importantNames + everywhere
        personRules = old.filterKeys { '|' in it }.mapValues { if (it.value == Level.RIEPILOGO) Level.RIEPILOGO else Level.SUBITO }
        put { putInt("notifModel", 2) }
    }

    var onboarded: Boolean
        get() = sp.getBoolean("onboarded", false)
        set(v) = put { putBoolean("onboarded", v) }

    /** Il passo del primo avvio a cui si era arrivati: quando Sordina diventa la Home Android la riavvia, e si riprende da lì. */
    var onboardStep: Int
        get() = sp.getInt("onboardStep", 0)
        set(v) = put { putInt("onboardStep", v) }

    // Aspetto
    /** Sfondo di Casa: 0 tinta del tema, 1 sfondo del telefono, 2 foto scelta, 3 astratto, 4 tinta scelta ([solidColor]) */
    var wallpaperMode: Int
        get() = sp.getInt("wallpaperMode", 0)
        set(v) = put { putInt("wallpaperMode", v) }
    /** Il colore della tinta unita scelta (wallpaperMode 4) */
    var solidColor: Int
        get() = sp.getInt("solidColor", 0xFF2F3A45.toInt())
        set(v) = put { putInt("solidColor", v) }
    /** Nel tema scuro, fondo nero vero: sugli schermi OLED i pixel neri sono spenti. Acceso di base: è l'aria di Sordina */
    var trueBlack: Boolean
        get() = sp.getBoolean("trueBlack", true)
        set(v) = put { putBoolean("trueBlack", v) }
    /** Quale degli sfondi astratti di Sordina (wallpaperMode 3) */
    var wallpaperPreset: Int
        get() = sp.getInt("wallpaperPreset", 0)
        set(v) = put { putInt("wallpaperPreset", v) }
    /** Animazioni morbide (spente: tutto scatta subito) */
    var animations: Boolean
        get() = sp.getBoolean("animations", true)
        set(v) = put { putBoolean("animations", v) }
    /** Vibrazioni leggere al tocco */
    var haptics: Boolean
        get() = sp.getBoolean("haptics", true)
        set(v) = put { putBoolean("haptics", v) }
    /** Icone accanto ai nomi delle app (spente di serie: le icone invitano ad aprire) */
    var appIcons: Boolean
        get() = sp.getBoolean("appIcons", true)
        set(v) = put { putBoolean("appIcons", v) }
    /** Schede e barra semitrasparenti sopra lo sfondo */
    var glass: Boolean
        get() = sp.getBoolean("glass", false)
        set(v) = put { putBoolean("glass", v) }
    /** Colore di rilievo: 0 predefinito, 1 dallo sfondo, altrimenti il colore */
    var accent: Int
        get() = sp.getInt("accent", 0)
        set(v) = put { putInt("accent", v) }
    var family: ThemeFamily
        get() = runCatching { ThemeFamily.valueOf(str("family", "CARTA")) }.getOrDefault(ThemeFamily.CARTA)
        set(v) = put { putString("family", v.name) }

    var mode: ThemeMode
        get() = runCatching { ThemeMode.valueOf(str("mode", "AUTO")) }.getOrDefault(ThemeMode.AUTO)
        set(v) = put { putString("mode", v.name) }

    /** Ricerca: i risultati partono dalla barra (il principale subito sopra) invece che dall'alto */
    var resultsBottom: Boolean
        get() = sp.getBoolean("resultsBottom", false)
        set(v) = put { putBoolean("resultsBottom", v) }

    var keyboardOnOpen: Boolean
        get() = sp.getBoolean("keyboardOnOpen", true)
        set(v) = put { putBoolean("keyboardOnOpen", v) }

    // Proposte
    /** Proposte fisse (al massimo due), in ordine. Chiave = AppEntry.key */
    var pinned: List<String>
        get() = str("pinned", "").split('|').filter { it.isNotBlank() }
        set(v) = put { putString("pinned", v.take(MAX_PINNED).joinToString("|")) }

    var hidden: Set<String>
        get() = sp.getStringSet("hidden", emptySet())!!.toSet()
        set(v) = put { putStringSet("hidden", v) }

    var excluded: Set<String>
        get() = sp.getStringSet("excluded", emptySet())!!.toSet()
        set(v) = put { putStringSet("excluded", v) }

    // Notifiche
    /** Livello scelto dall'utente per app (pacchetto → livello). */
    var appLevels: Map<String, Level>
        get() = str("appLevels", "").split('|').mapNotNull {
            val p = it.split('=')
            if (p.size == 2) runCatching { p[0] to Level.valueOf(p[1]) }.getOrNull() else null
        }.toMap()
        set(v) = put { putString("appLevels", v.entries.joinToString("|") { "${it.key}=${it.value.name}" }) }

    fun setAppLevel(pkg: String, level: Level?) {
        appLevels = if (level == null) appLevels - pkg else appLevels + (pkg to level)
    }

    /** Le app che entrano (sezione App di Notifiche): tutto il resto aspetta in Sordina. */
    var inApps: Set<String>
        get() = appLevels.filterValues { it != Level.RIEPILOGO }.keys
        set(v) { appLevels = v.associateWith { Level.SEMPRE } }

    /** I tipi di notifica spenti dentro un'app: "pacchetto|canale". */
    var offTypes: Set<String>
        get() = channelRules.filterValues { it == Level.RIEPILOGO }.keys
        set(v) { channelRules = v.associateWith { Level.RIEPILOGO } }

    /** Le chat spente dentro un'app: "pacchetto|persona o gruppo". */
    var offChats: Set<String>
        get() = personRules.filter { '|' in it.key && it.value == Level.RIEPILOGO }.keys
        set(v) { personRules = personRules.filterValues { it != Level.RIEPILOGO } + v.associateWith { Level.RIEPILOGO } }

    /** Le persone che entrano solo da un'app: "pacchetto|persona". */
    var peopleIn: Set<String>
        get() = personRules.filter { '|' in it.key && it.value != Level.RIEPILOGO }.keys
        set(v) { personRules = personRules.filterValues { it == Level.RIEPILOGO } + v.associateWith { Level.SUBITO } }

    /** Importanti: le chiamate perse entrano. */
    var missedPass: Boolean
        get() = sp.getBoolean("missedPass", true)
        set(v) = put { putBoolean("missedPass", v) }

    /** Importanti: promemoria e impegni del calendario entrano. */
    var remindPass: Boolean
        get() = sp.getBoolean("remindPass", true)
        set(v) = put { putBoolean("remindPass", v) }

    /** "Lascia passare": contatto o app (chiave del gruppo, es. "p:anna" o "a:com.app") → fino a quando (millisecondi) */
    var passUntil: Map<String, Long>
        get() = str("passUntil", "").split('|').mapNotNull {
            val i = it.lastIndexOf('=')
            if (i > 0) it.substring(i + 1).toLongOrNull()?.let { t -> it.substring(0, i) to t } else null
        }.toMap()
        set(v) = put { putString("passUntil", v.filterValues { it > System.currentTimeMillis() }.entries.joinToString("|") { "${it.key}=${it.value}" }) }

    /** Categoria scelta da te per un contatto o un'app (chiave del gruppo → nome della categoria) */
    var categoryOverrides: Map<String, String>
        get() = str("categoryOverrides", "").split('|').mapNotNull {
            val i = it.lastIndexOf('=')
            if (i > 0) it.substring(0, i) to it.substring(i + 1) else null
        }.toMap()
        set(v) = put { putString("categoryOverrides", v.entries.joinToString("|") { "${it.key}=${it.value}" }) }

    /** Nomi delle persone importanti (normalizzati), per riconoscere i loro messaggi. */
    var importantNames: Set<String>
        get() = sp.getStringSet("importantNames", emptySet())!!.toSet()
        set(v) = put { putStringSet("importantNames", v) }

    /**
     * Le persone importanti che passano anche quando scrivono in un gruppo, non solo nella chat a due.
     * La prima volta: tutte quelle che c'erano già (prima passavano anche nei gruppi); le nuove, solo in chat.
     */
    var importantInGroups: Set<String>
        get() {
            if (!sp.contains("importantInGroups")) { val v = importantNames; put { putStringSet("importantInGroups", v) }; return v }
            return sp.getStringSet("importantInGroups", emptySet())!!.toSet()
        }
        set(v) = put { putStringSet("importantInGroups", v) }


    /** Sordina gestisce Non disturbare (scelta esplicita al primo avvio). */
    var silenceManaged: Boolean
        get() = sp.getBoolean("silenceManaged", false)
        set(v) = put { putBoolean("silenceManaged", v) }

    var savedInterruptionFilter: Int
        get() = sp.getInt("savedFilter", 1)
        set(v) = put { putInt("savedFilter", v) }

    var lockRecap: Boolean
        get() = sp.getBoolean("lockRecap", true)
        set(v) = put { putBoolean("lockRecap", v) }

    var lockPrivacy: LockPrivacy
        get() = runCatching { LockPrivacy.valueOf(str("lockPrivacy", "NAMES")) }.getOrDefault(LockPrivacy.NAMES)
        set(v) = put { putString("lockPrivacy", v.name) }

    // Momenti
    /** Casa cambia aspetto: in auto, la sera, di notte (quando Android è in una modalità). Ognuna si spegne da sola. */
    var homeCar: Boolean
        get() = sp.getBoolean("homeCar", true)
        set(v) = put { putBoolean("homeCar", v) }
    var homeEvening: Boolean
        get() = sp.getBoolean("homeEvening", true)
        set(v) = put { putBoolean("homeEvening", v) }
    /** Sera e Notte cominciano all'ora scelta (minuti dalla mezzanotte); finiscono alle 6 */
    var eveningFrom: Int
        get() = sp.getInt("eveningFrom", 20 * 60)
        set(v) = put { putInt("eveningFrom", v) }
    var nightFrom: Int
        get() = sp.getInt("nightFrom", 23 * 60)
        set(v) = put { putInt("nightFrom", v) }
    /** La prima sveglia di stamattina vista di notte (millis) e il giorno in cui la Notte è già finita (epoch day) */
    var nightAlarm: Long
        get() = sp.getLong("nightAlarm", 0L)
        set(v) = put { putLong("nightAlarm", v) }
    var nightDone: Long
        get() = sp.getLong("nightDone", -1L)
        set(v) = put { putLong("nightDone", v) }
    var homeNight: Boolean
        get() = sp.getBoolean("homeNight", true)
        set(v) = put { putBoolean("homeNight", v) }
    /** In auto: le app dei due pulsanti grandi (pacchetto); null = la prima che c'è */
    /** Cosa mostra la Home: meteo, impegni, schede intelligenti. Tutto acceso di serie. */
    var homeWeather: Boolean
        get() = sp.getBoolean("homeWeather", true)
        set(v) = put { putBoolean("homeWeather", v) }
    var homeAgenda: Boolean
        get() = sp.getBoolean("homeAgenda", true)
        set(v) = put { putBoolean("homeAgenda", v) }
    var homeCards: Boolean
        get() = sp.getBoolean("homeCards", true)
        set(v) = put { putBoolean("homeCards", v) }

    /** In auto: fino a tre app scelte da te (pacchetti), in fila sulla Home. null = mai scelte: Sordina propone navigazione, musica e casa. */
    var carApps: List<String>?
        get() = sp.getString("carApps", null)?.split('|')?.filter { it.isNotBlank() }
        set(v) = put { if (v == null) remove("carApps") else putString("carApps", v.take(3).joinToString("|")) }

    var carNavApp: String?
        get() = sp.getString("carNavApp", null)
        set(v) = put { putString("carNavApp", v) }
    var carMusicApp: String?
        get() = sp.getString("carMusicApp", null)
        set(v) = put { putString("carMusicApp", v) }
    /** In auto: persone da non mostrare (nomi normalizzati), tolte con una pressione lunga */
    /** In auto: le quattro persone scelte da te (id della rubrica), in ordine; null = quelle che chiami di più */
    var carPeople: List<Long>?
        // Vuota (non null): le hai tolte tutte, in auto non c'è nessuno
        get() = sp.getString("carPeople", null)?.split('|')?.mapNotNull { it.toLongOrNull() }
        set(v) = put { if (v == null) remove("carPeople") else putString("carPeople", v.take(4).joinToString("|")) }

    var carHidden: Set<String>
        get() = sp.getStringSet("carHidden", emptySet())!!.toSet()
        set(v) = put { putStringSet("carHidden", v) }

    /** Sullo schermo dell'auto: l'ordine delle schede (tutte, anche quelle spente). Sempre le tre, senza doppioni */
    var carTabs: List<String>
        get() = sp.getString("carTabs", null)?.split('|')?.filter { it in CAR_TABS }?.distinct()
            ?.let { it + CAR_TABS.filter { t -> t !in it } } ?: CAR_TABS
        set(v) = put { putString("carTabs", v.filter { it in CAR_TABS }.distinct().joinToString("|")) }
    /** Le schede spente sullo schermo dell'auto. Una resta sempre accesa: se le spegni tutte, torna Casa */
    var carTabsOff: Set<String>
        get() = sp.getStringSet("carTabsOff", emptySet())!!.filter { it in CAR_TABS }.toSet().let { if (it.size >= CAR_TABS.size) it - CAR_TAB_HOME else it }
        set(v) = put { putStringSet("carTabsOff", v) }
    /** Sullo schermo dell'auto: la scheda Parla */
    var carVoice: Boolean
        get() = sp.getBoolean("carVoice", true)
        set(v) = put { putBoolean("carVoice", v) }
    /** Le parole di casa imparate dalle frasi mandate ad Assist (nomi di dispositivi e stanze), normalizzate */
    var homeWords: Set<String>
        get() = sp.getStringSet("homeWords", emptySet())!!.toSet()
        set(v) = put { putStringSet("homeWords", v) }

    /** Sordina a tempo: fino a quando (millisecondi), 0 = spenta */
    /** L'ultima sveglia che hai impostato nell'Orologio (letta dalla sua conferma "Sveglia impostata tra…"), 0 = nessuna; e quando l'hai impostata */
    var alarmHint: Long
        get() = sp.getLong("alarmHint", 0L)
        set(v) = put { putLong("alarmHint", v) }
    var alarmHintAt: Long
        get() = sp.getLong("alarmHintAt", 0L)
        set(v) = put { putLong("alarmHintAt", v) }
    /**
     * Le sveglie che conosci per certo (impostate da Sordina, o confermate dall'Orologio), in millisecondi.
     * Servono perché Android ne dice una sola, e l'Orologio Samsung la occupa coi suoi promemoria.
     */
    var alarmHints: List<Long>
        get() = sp.getString("alarmHints", "")!!.split(',').mapNotNull { it.toLongOrNull() }
        set(v) = put { putString("alarmHints", v.distinct().sorted().takeLast(12).joinToString(",")) }

    /**
     * Una sveglia nuova si aggiunge a quelle note. Impostata nell'Orologio ([confirm]): tornando in Casa la sordina
     * conferma l'ora; impostata da Sordina no, l'ha già detto lei.
     */
    fun addAlarm(at: Long, confirm: Boolean, now: Long = System.currentTimeMillis()) {
        if (confirm) { alarmHint = at; alarmHintAt = now }
        alarmHints = alarmHints.filter { it > now } + at
    }
    var quietUntil: Long
        get() = sp.getLong("quietUntil", 0L)
        set(v) = put { putLong("quietUntil", v) }
    /** Non disturbare l'ha acceso Sordina (e quindi lo spegne lei, alla fine) */
    /** In auto: Non disturbare con Android Auto (acceso e spento da Sordina) */
    var carQuiet: Boolean
        // Nella Lite Sordina non tocca Non disturbare, nemmeno in auto
        get() = !Edition.LITE && sp.getBoolean("carQuiet", true)
        set(v) = put { putBoolean("carQuiet", v) }
    /** Il silenzio acceso da Sordina è quello dell'auto */
    var quietCar: Boolean
        get() = sp.getBoolean("quietCar", false)
        set(v) = put { putBoolean("quietCar", v) }
    /** L'hai spento tu durante questo viaggio: non si riaccende fino al prossimo */
    var carDeclined: Boolean
        get() = sp.getBoolean("carDeclined", false)
        set(v) = put { putBoolean("carDeclined", v) }
    var quietOwned: Boolean
        get() = sp.getBoolean("quietOwned", false)
        set(v) = put { putBoolean("quietOwned", v) }

    // Urgenze
    /** Un messaggio urgente o insistente passa anche se non è di una persona importante. */
    /** Chi ti risponde passa: dopo che scrivi, rispondi o chiami qualcuno (anche in un gruppo), i suoi messaggi passano per un po'. */
    var talkPass: Boolean
        get() = sp.getBoolean("talkPass", true)
        set(v) = put { putBoolean("talkPass", v) }

    var urgentEnabled: Boolean
        get() = sp.getBoolean("urgentEnabled", true)
        set(v) = put { putBoolean("urgentEnabled", v) }
    /** Parole che rendono urgente un messaggio, separate da virgole (vuoto = quelle di serie) */
    var urgentWords: String
        get() = str("urgentWords", "")
        set(v) = put { putString("urgentWords", v.trim()) }

    /** Regole per tipo di notifica (canale): "pacchetto|canale" → livello. Vincono su tutto il resto. */
    var channelRules: Map<String, Level>
        get() = levelMap("channelRules")
        set(v) = putLevelMap("channelRules", v)
    /** Regole per persona o gruppo (nome normalizzato) → livello. "In sordina" vince anche sulle persone importanti. */
    var personRules: Map<String, Level>
        get() = levelMap("personRules").ifEmpty {
            // Prima c'era solo "sempre al riepilogo" per i gruppi
            sp.getStringSet("holdAlways", emptySet())!!.associate { it.removePrefix("p:") to Level.RIEPILOGO }
        }
        set(v) = put { putString("personRules", JSONObject(v.mapValues { it.value.name }).toString()); remove("holdAlways") }

    /** Il budget giornaliero di ogni app frenata, in minuti (vedi [Habits.budget]) */
    var budgets: Map<String, Int>
        get() = runCatching { JSONObject(str("budgets", "{}")).let { o -> o.keys().asSequence().associateWith { o.getInt(it) } } }.getOrDefault(emptyMap())
        set(v) = put { putString("budgets", JSONObject(v).toString()) }

    /** I budget in arrivo: app → "minuti@giorno da cui valgono" (un aumento vale da domani, una proposta da lunedì) */
    var budgetsNext: Map<String, String>
        get() = runCatching { JSONObject(str("budgetsNext", "{}")).let { o -> o.keys().asSequence().associateWith { o.getString(it) } } }.getOrDefault(emptyMap())
        set(v) = put { putString("budgetsNext", JSONObject(v).toString()) }

    /** Il nome da mostrare per una regola (tipo di notifica o persona), per l'elenco in Impostazioni */
    /** Gli allarmi di Home Assistant da disattivare con l'impronta: entità → nome e codice cifrato ([app.sordina.service.AlarmCode]). Mai nel backup */
    var haAlarms: Map<String, SavedAlarm>
        get() = runCatching {
            JSONObject(str("haAlarms", "{}")).let { o -> o.keys().asSequence().associateWith { k -> o.getJSONObject(k).let { SavedAlarm(it.optString("n"), it.optString("c"), it.optBoolean("arm"), it.optString("m").ifBlank { null }, it.optBoolean("ca", true), it.optBoolean("car")) } } }
        }.getOrDefault(emptyMap())
        set(v) = put { putString("haAlarms", JSONObject().apply { v.forEach { (k, a) -> put(k, JSONObject().put("n", a.name).put("c", a.enc).put("arm", a.arm).put("m", a.mode ?: "").put("ca", a.codeArm).put("car", a.car)) } }.toString()) }

    /** Le routine di Home Assistant abilitate: entità → nome, impronta, allarme da disattivare. Solo su questo telefono */
    var haRoutines: Map<String, SavedRoutine>
        get() = runCatching {
            JSONObject(str("haRoutines", "{}")).let { o -> o.keys().asSequence().associateWith { k ->
                o.getJSONObject(k).let { j ->
                    val f = j.optJSONArray("f")
                    SavedRoutine(j.optString("n"), j.optBoolean("a", true), j.optString("al").ifBlank { null },
                        if (f == null) emptyList() else (0 until f.length()).map { f.getString(it) }, j.optBoolean("ar"), j.optBoolean("on", true), j.optBoolean("c"))
                }
            } }
        }.getOrDefault(emptyMap())
        set(v) = put { putString("haRoutines", JSONObject().apply { v.forEach { (k, r) -> put(k, JSONObject().put("n", r.name).put("a", r.auth).put("al", r.alarm ?: "").put("f", org.json.JSONArray(r.phrases)).put("ar", r.arm).put("on", r.on).put("c", r.car)) } }.toString()) }

    /** Gli stati di casa da vedere in auto, nella scheda Casa: entità → nome, nell'ordine in cui li hai scelti. Solo su questo telefono */
    var haCarStates: Map<String, String>
        get() = runCatching { JSONObject(str("haCarStates", "{}")).let { o -> o.keys().asSequence().associateWith { o.getString(it) } } }.getOrDefault(emptyMap())
        set(v) = put { putString("haCarStates", JSONObject().apply { v.forEach { (k, n) -> put(k, n) } }.toString()) }

    /** I nomi dei riquadri di Casa in auto scelti da te ("Casa" al posto di "Naboo stato casa"): entità → nome */
    var carNames: Map<String, String>
        get() = runCatching { JSONObject(str("carNames", "{}")).let { o -> o.keys().asSequence().associateWith { o.getString(it) } } }.getOrDefault(emptyMap())
        set(v) = put { putString("carNames", JSONObject().apply { v.filterValues { it.isNotBlank() }.forEach { (k, n) -> put(k, n.trim()) } }.toString()) }

    /** L'ordine dei riquadri di Casa in auto (allarmi, routine e stati insieme): le entità, nell'ordine scelto da te */
    var carTileOrder: List<String>
        get() = str("carTileOrder", "").split('\n').filter { it.isNotBlank() }
        set(v) = put { putString("carTileOrder", v.joinToString("\n")) }

    /** I nomi delle entità di casa che aprono o disarmano (serrature, allarmi, garage, cancelli): vedi [HomeRisk]. Solo su questo telefono */
    var haGuarded: Set<String>
        get() = sp.getStringSet("haGuarded", emptySet())!!.toSet()
        set(v) = put { putStringSet("haGuarded", v) }
    var haGuardedAt: Long
        get() = sp.getLong("haGuardedAt", 0L)
        set(v) = put { putLong("haGuardedAt", v) }

    /** Le app per cui non indovino codici e avvisi di pagamento: le loro notifiche seguono le regole come le altre */
    var noGuess: Set<String>
        get() = sp.getStringSet("noGuess", emptySet())!!.toSet()
        set(v) = put { putStringSet("noGuess", v) }
    /**
     * Le app che ho fatto passare almeno una volta come codice o pagamento, col loro nome (per l'elenco in Codici e
     * sicurezza: anche le app senza icona, che da Android 11 il launcher non vede). Le più recenti in fondo. Solo su questo telefono
     */
    var securityApps: Map<String, String>
        get() = runCatching { JSONObject(str("securityApps", "{}")).let { o -> o.keys().asSequence().associateWith { o.getString(it) } } }.getOrDefault(emptyMap())
        set(v) = put { putString("securityApps", JSONObject(v).toString()) }

    /** Un'app tolta dal telefono: si dimentica anche in Codici e sicurezza */
    fun forgetApp(pkg: String) {
        if (pkg in securityApps) securityApps = securityApps - pkg
        if (pkg in noGuess) noGuess = noGuess - pkg
    }

    /** "pacchetto|nome visto" → persona importante (nome normalizzato): "Elisa" su Telegram è Elisa Rossi */
    var personAliases: Map<String, String>
        get() = runCatching { JSONObject(str("personAliases", "{}")).let { o -> o.keys().asSequence().associateWith { o.getString(it) } } }.getOrDefault(emptyMap())
        set(v) = put { putString("personAliases", JSONObject(v).toString()) }

    /** "pacchetto|nome visto" a cui hai già risposto "No, non è lei": non si chiede più */
    var aliasRefused: Set<String>
        get() = sp.getStringSet("aliasRefused", emptySet())!!.toSet()
        set(v) = put { putStringSet("aliasRefused", v) }

    var ruleNames: Map<String, String>
        get() = runCatching { JSONObject(str("ruleNames", "{}")).let { o -> o.keys().asSequence().associateWith { o.getString(it) } } }.getOrDefault(emptyMap())
        set(v) = put { putString("ruleNames", JSONObject(v).toString()) }

    private fun levelMap(k: String): Map<String, Level> = runCatching {
        val o = JSONObject(str(k, "{}"))
        o.keys().asSequence().mapNotNull { key -> runCatching { key to Level.valueOf(o.getString(key)) }.getOrNull() }.toMap()
    }.getOrDefault(emptyMap())
    private fun putLevelMap(k: String, v: Map<String, Level>) = put { putString(k, JSONObject(v.mapValues { it.value.name }).toString()) }

    /** Già chiesto di togliere Sordina dall'ottimizzazione della batteria */
    var batteryAsked: Boolean
        get() = sp.getBoolean("batteryAsked", false)
        set(v) = put { putBoolean("batteryAsked", v) }

    /** L'ultima volta che Sordina ha dovuto risvegliare i suoi servizi (Android li aveva lasciati scollegati) */
    var revivedAt: Long
        get() = sp.getLong("revivedAt", 0L)
        set(v) = put { putLong("revivedAt", v) }

    /** Quando hai aperto la strada per "App mai in sospensione" di Samsung (0 = mai) */
    var samsungAsked: Long
        get() = sp.getLong("samsungAsked", 0L)
        set(v) = put { putLong("samsungAsked", v) }

    // Attrito
    /** Il freno vale solo in questa fascia (minuti dalla mezzanotte); -1 = sempre */
    var brakeFrom: Int
        get() = sp.getInt("brakeFrom", -1)
        set(v) = put { putInt("brakeFrom", v) }
    var brakeTo: Int
        get() = sp.getInt("brakeTo", -1)
        set(v) = put { putInt("brakeTo", v) }
    /** L'attesa cresce a ogni riapertura nella stessa ora */
    /** Il freno torna anche se l'app frenata si riapre dalle recenti */
    var brakeGuard: Boolean
        get() = sp.getBoolean("brakeGuard", true)
        set(v) = put { putBoolean("brakeGuard", v) }
    /** Freno istantaneo con l'accessibilità: acceso da solo quando l'accessibilità c'è, si può spegnere */
    var instantBrake: Boolean
        get() = sp.getBoolean("instantBrake", true)
        set(v) = put { putBoolean("instantBrake", v) }
    /** Doppio tocco sul fondo di Casa: spegne lo schermo (serve l'accessibilità di Sordina) */
    var doubleTapLock: Boolean
        get() = sp.getBoolean("doubleTapLock", false)
        set(v) = put { putBoolean("doubleTapLock", v) }

    var brakeGrow: Boolean
        get() = sp.getBoolean("brakeGrow", true)
        set(v) = put { putBoolean("brakeGrow", v) }
    /** Le app da frenare sono già state proposte al primo avvio (una volta sola) */
    var brakeSuggested: Boolean
        get() = sp.getBoolean("brakeSuggested", false)
        set(v) = put { putBoolean("brakeSuggested", v) }
    var braked: Set<String>
        get() = if (Edition.LITE) emptySet() else sp.getStringSet("braked", emptySet())!!.toSet()
        set(v) {
            put { putStringSet("braked", v) }
            // Frenata: non è più fra le app che passano (il freno vince comunque, così le liste dicono il vero)
            if (v.any { it in appLevels }) appLevels = appLevels - v
            Tally.onBraked(v.isNotEmpty())
        }
    /** Le notifiche di sistema (auricolari, Bluetooth, Play Services…) passano senza sordina */
    var systemPass: Boolean
        get() = sp.getBoolean("systemPass", true)
        set(v) = put { putBoolean("systemPass", v) }
    /** Come ordinare la pagina Sordina: 0 automatico (per priorità), 1 per arrivo, 2 ordine tuo */
    /** Nella pagina Sordina hai già tenuto premuto una riga: la nota "tieni premuto" non serve più */
    var sordinaHoldLearned: Boolean
        get() = sp.getBoolean("sordinaHoldLearned", false)
        set(v) = put { putBoolean("sordinaHoldLearned", v) }
    var sordinaOrder: Int
        get() = sp.getInt("sordinaOrder", 0)
        set(v) = put { putInt("sordinaOrder", v) }
    /** Le categorie nell'ordine scelto da te (nomi dell'enum Category) */
    var categoryOrder: List<String>
        get() = sp.getString("categoryOrder", "")!!.split(",").filter { it.isNotBlank() }
        set(v) = put { putString("categoryOrder", v.joinToString(",")) }
    var brakeSeconds: Int
        get() = sp.getInt("brakeSeconds", 10)
        set(v) = put { putInt("brakeSeconds", v.coerceIn(3, 60)) }

    var mirrorEnabled: Boolean
        get() = sp.getBoolean("mirrorEnabled", true)
        set(v) = put { putBoolean("mirrorEnabled", v) }

    // Calendario
    /**
     * I calendari che si vedono in Casa: "p:<id>" del telefono, "h:<entity_id>" di Home Assistant.
     * Vuoto: non hai ancora scelto, si vedono tutti quelli del telefono (e quello di casa per i nuovi impegni).
     */
    var homeCalendars: Set<String>
        get() = sp.getStringSet("homeCalendars", emptySet())!!.toSet()
        set(v) = put { putStringSet("homeCalendars", v) }
    var calendarId: Long
        get() = sp.getLong("calendarId", -1)
        set(v) = put { putLong("calendarId", v) }

    // Home Assistant
    /** Home Assistant in Sordina: spento, le frasi di casa e i calendari di casa spariscono */
    var haEnabled: Boolean
        get() = sp.getBoolean("haEnabled", true)
        set(v) = put { putBoolean("haEnabled", v) }
    var haUrl: String
        get() = str("haUrl", "")
        set(v) = put { putString("haUrl", v.trim().trimEnd('/')) }
    /** L'indirizzo di Home Assistant in casa (es. http://192.168.1.10:8123): su Wi-Fi si prova prima questo */
    var haLocalUrl: String
        get() = str("haLocalUrl", "")
        set(v) = put { putString("haLocalUrl", v.trim().trimEnd('/')) }
    /** Le persone seguite per nome, con la loro chiave stabile di rubrica (chiave → nome normalizzato) */
    var personLookups: Map<String, String>
        get() = runCatching {
            val o = JSONObject(str("personLookups", "{}"))
            o.keys().asSequence().associateWith { o.getString(it) }
        }.getOrDefault(emptyMap())
        set(v) = put { putString("personLookups", JSONObject(v).toString()) }
    /** I contatti a cui Sordina ha messo la stella (id): solo queste toglie */
    var starredBySordina: Set<String>
        get() = sp.getStringSet("starredBySordina", emptySet())!!.toSet()
        set(v) = put { putStringSet("starredBySordina", v) }
    /** Le reti di casa riconosciute (gateway, rete, dominio): solo su queste il token viaggia in chiaro (http) */
    var haHomeNets: Set<String>
        get() = sp.getStringSet("haHomeNets", emptySet())!!.toSet()
        set(v) = put { putStringSet("haHomeNets", v.toList().takeLast(4).toSet()) }
    var haTokenEnc: String
        get() = str("haToken", "")
        set(v) = put { putString("haToken", v) }
    /** Il calendario di Home Assistant scelto per gli impegni (entity_id e nome); vuoto: quello del telefono */
    var haCalendar: String
        get() = str("haCalendar", "")
        set(v) = put { putString("haCalendar", v) }
    var haCalendarName: String
        get() = str("haCalendarName", "")
        set(v) = put { putString("haCalendarName", v) }
    /** Il calendario di Sordina: gli impegni di Casa si aprono qui */
    var sordinaCalendar: Boolean
        // Acceso da solo quando usi un calendario di Home Assistant (Android non lo vede): finché non lo spegni tu
        get() = sp.getBoolean("sordinaCalendar", haCalendar.isNotBlank())
        set(v) = put { putBoolean("sordinaCalendar", v) }
    /** Promemoria di Sordina per gli impegni, 15 minuti prima: spenti finché non li accendi (spesso li fa già Home Assistant) */
    var calendarReminders: Boolean
        get() = sp.getBoolean("calendarReminders", false)
        set(v) = put { putBoolean("calendarReminders", v) }
    var haStatusEntity: String
        get() = str("haStatusEntity", "")
        set(v) = put { putString("haStatusEntity", v.trim()) }

    /** App di messaggi scelta a mano per una persona (nome normalizzato → pacchetto). */
    var personApp: Map<String, String>
        get() = str("personApp", "").split('|').mapNotNull {
            val p = it.split('='); if (p.size == 2) p[0] to p[1] else null
        }.toMap()
        set(v) = put { putString("personApp", v.entries.joinToString("|") { "${it.key}=${it.value}" }) }

    /** Il motore impara dalle correzioni: frase normalizzata → id della scelta. */
    /** Una correzione vista una volta sola: diventa un alias solo alla seconda uguale (frase → scelta) */
    var aliasPending: Map<String, String>
        get() = runCatching {
            val o = JSONObject(str("aliasPending", "{}"))
            o.keys().asSequence().associateWith { o.getString(it) }
        }.getOrDefault(emptyMap())
        set(v) = put { putString("aliasPending", JSONObject(v.entries.toList().takeLast(100).associate { it.key to it.value }).toString()) }
    var aliases: Map<String, String>
        get() = runCatching {
            val o = JSONObject(str("aliases", "{}"))
            o.keys().asSequence().associateWith { o.getString(it) }
        }.getOrDefault(emptyMap())
        set(v) = put { putString("aliases", JSONObject(v.entries.toList().takeLast(300).associate { it.key to it.value }).toString()) }

    /** Soprannomi imparati: parola che scrivi o dici ("mamma") → contatto (nome normalizzato). */
    var nicknames: Map<String, String>
        get() = runCatching {
            val o = JSONObject(str("nicknames", "{}"))
            o.keys().asSequence().associateWith { o.getString(it) }
        }.getOrDefault(emptyMap())
        set(v) = put { putString("nicknames", JSONObject(v.entries.toList().takeLast(100).associate { it.key to it.value }).toString()) }

    /** Quante volte la prima proposta era quella giusta (misura del motore). */
    var intentFirst: Int
        get() = sp.getInt("intentFirst", 0)
        set(v) = put { putInt("intentFirst", v) }
    var intentTotal: Int
        get() = sp.getInt("intentTotal", 0)
        set(v) = put { putInt("intentTotal", v) }

    /** Ora dello specchio serale. */
    var mirrorHour: Int
        get() = sp.getInt("mirrorHour", 21)
        set(v) = put { putInt("mirrorHour", v.coerceIn(17, 23)) }

    /** Esporta tutte le impostazioni (tranne il token di Home Assistant). */
    fun export(): String {
        val o = JSONObject()
        for ((k, v) in sp.all) {
            if (k == "haToken" || k == "haTokenEnc") continue
            when (v) {
                is Set<*> -> o.put(k, org.json.JSONArray(v.toList()))
                else -> o.put(k, v)
            }
        }
        return o.toString(2)
    }

    fun import(json: String) {
        val o = JSONObject(json)
        put {
            for (k in o.keys()) {
                // Mai da un file: il collegamento con casa (indirizzi e reti), e quello che Sordina tiene per sé
                if (k in NOT_IMPORTED) continue
                when (val v = o.get(k)) {
                    is org.json.JSONArray -> putStringSet(k, (0 until v.length()).map { v.getString(it) }.toSet())
                    is Boolean -> putBoolean(k, v)
                    // Le chiavi Long restano Long (scritte come Int, leggerle farebbe chiudere l'app)
                    is Int -> if (k in LONG_KEYS) putLong(k, v.toLong()) else putInt(k, v)
                    is Long -> if (k in LONG_KEYS) putLong(k, v) else putInt(k, v.toInt())
                    else -> putString(k, v.toString())
                }
            }
        }
        // Un file salvato prima di "tutto aspetta, tranne": le sue regole si convertono
        if (o.optInt("notifModel", 0) < 2) migrateNotif(force = true)
    }

    fun clearAll() = sp.edit().clear().apply()

    /**
     * Ascolta le scelte che decidono cosa passa e cosa aspetta: qualunque schermata le cambi, chi ascolta
     * ricontrolla le notifiche. Va tenuto il riferimento (Android lo tiene debole) e tolto con [stopWatching].
     */
    fun watchRules(onChange: () -> Unit): SharedPreferences.OnSharedPreferenceChangeListener =
        SharedPreferences.OnSharedPreferenceChangeListener { _, key -> if (key == null || key in RULE_KEYS) onChange() }
            .also { sp.registerOnSharedPreferenceChangeListener(it) }

    fun stopWatching(l: SharedPreferences.OnSharedPreferenceChangeListener) = sp.unregisterOnSharedPreferenceChangeListener(l)

    companion object {
        /** Le impostazioni salvate come Long */
        val LONG_KEYS = setOf("calendarId", "quietUntil", "nightAlarm", "nightDone", "alarmHint", "alarmHintAt", "revivedAt", "samsungAsked")
        /**
         * Non si importano: il token, gli indirizzi di Home Assistant (con un indirizzo nuovo il tuo token partirebbe
         * verso il server di chi ti ha passato il file), le reti di casa, e i conti che Sordina tiene sui tuoi contatti.
         */
        val NOT_IMPORTED = setOf("haToken", "haTokenEnc", "haUrl", "haLocalUrl", "haHomeNets", "starredBySordina", "personLookups")
        /** Le chiavi delle regole: persone, app, tipi di notifica, app frenate o nascoste, "lascia passare", urgenze */
        val RULE_KEYS = setOf(
            "hidden", "appLevels", "passUntil", "importantNames", "importantInGroups", "talkPass",
            "urgentEnabled", "urgentWords", "channelRules", "personRules", "braked", "systemPass", "missedPass", "remindPass", "noGuess",
        )
        /** Le schede di Sordina sullo schermo dell'auto, nell'ordine di partenza */
        const val CAR_TAB_HOME = "home"
        const val CAR_TAB_SORDINA = "sordina"
        const val CAR_TAB_AGENDA = "agenda"
        /** Nella Lite niente "In sordina": le notifiche non si tengono da parte */
        val CAR_TABS = if (Edition.LITE) listOf(CAR_TAB_HOME, CAR_TAB_AGENDA) else listOf(CAR_TAB_HOME, CAR_TAB_AGENDA, CAR_TAB_SORDINA)
        /** "Lascia passare tutto", in [passUntil]: dall'auto, "fai passare tutti per un'ora" */
        const val PASS_ALL = "*"
        const val MAX_PINNED = 4
        /** Una fissata che non è un'app ("scrivi a Elisa su Telegram"): davanti alla cosa del cervello */
        const val PIN_ACTION = "do:"
    }
}
