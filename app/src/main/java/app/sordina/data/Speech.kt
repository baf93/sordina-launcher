package app.sordina.data

import android.content.Context
import android.os.Build
import android.speech.SpeechRecognizer
import java.util.Collections
import java.util.WeakHashMap

/**
 * Quale riconoscitore della voce usare. Prima quello sul telefono (offline, privato); ma su alcuni telefoni il
 * servizio di sistema che lo fa (Android System Intelligence) a volte non si lascia collegare, per esempio dopo un
 * suo aggiornamento: allora si passa al riconoscitore predefinito (di solito Servizi vocali Google), chiedendogli
 * comunque di restare offline. Il passaggio vale finché l'app resta aperta.
 */
object Speech {
    @Volatile private var onDeviceBroken = false
    private val onDevice: MutableSet<SpeechRecognizer> = Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))

    /** Un riconoscitore pronto, o null se sul telefono non ce n'è nessuno. */
    fun create(context: Context): SpeechRecognizer? {
        if (Build.VERSION.SDK_INT >= 31 && !onDeviceBroken && SpeechRecognizer.isOnDeviceRecognitionAvailable(context))
            return SpeechRecognizer.createOnDeviceSpeechRecognizer(context).also { onDevice += it }
        if (SpeechRecognizer.isRecognitionAvailable(context)) return SpeechRecognizer.createSpeechRecognizer(context)
        return null
    }

    /**
     * Il riconoscitore sul telefono ha dato un errore che non dipende da quello che hai detto (non si collega, è
     * occupato, si è staccato): da qui in poi si usa l'altro. true se conviene riprovare subito con quello.
     */
    fun fallBack(context: Context, r: SpeechRecognizer, error: Int): Boolean {
        if (r !in onDevice) return false
        val yours = error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT ||
            error == SpeechRecognizer.ERROR_CLIENT || error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ||
            error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED || error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE
        if (yours || !SpeechRecognizer.isRecognitionAvailable(context)) return false
        android.util.Log.w("Sordina", "Riconoscitore sul telefono non disponibile (errore $error): passo a quello predefinito")
        onDeviceBroken = true
        onDevice -= r
        return true
    }
}
