package app.sordina

/**
 * Quale Sordina è: quella completa o la Lite. La Lite è la stessa app senza la pagina Sordina (notifiche in attesa),
 * il freno, le imprese e il silenzio a tempo; ogni permesso è facoltativo e accende solo le sue funzioni.
 */
object Edition {
    val LITE: Boolean = BuildConfig.LITE
}
