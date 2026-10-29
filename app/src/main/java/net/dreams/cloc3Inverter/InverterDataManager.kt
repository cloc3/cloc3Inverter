package net.dreams.cloc3Inverter

import android.os.Handler
import android.os.Looper
import android.widget.TextView
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class InverterDataManager(
    private val activity: MainActivity,
    private val graphicsEngine: InverterGraphicsEngine,
    private val txtDebug: TextView
) {
    private val mioHandler = Handler(Looper.getMainLooper())

    var stringaDataSelezionata = ""
    var stringaOraSelezionata = ""

    // --- VECCHIE VARIABILI DA CONSERVARE ---
    private val LIMITE_BUCO_DATI = 20000L
    private val RITARDO_ACCELERATO = 2000L
    private val RITARDO_FLUSSI = 8000L
    private val RITARDO_STORAGE = 50000L

    // Variabile di stato globale per l'istanza del DataManager
    private var statoAttuale = StatoFlusso.LIVE

    // I telecomandi per uccidere le routine in modo chirurgico
    private var jobFlussi: kotlinx.coroutines.Job? = null
    private var jobStorage: kotlinx.coroutines.Job? = null

    // Le liste e gli indici attuali rimangono temporaneamente qui
    private var listaFlussiStorici: org.json.JSONArray? = null
    private var listaStorageStorici: org.json.JSONArray? = null
    private var indiceFlussiStorico = 0
    private var indiceStorageStorico = 0
    var ultimoRecordFlussi: org.json.JSONObject? = null
    var ultimoRecordStorage: org.json.JSONObject? = null
    var modalitaStoricoInCorso = false
    // Istantanee temporali correnti dei due motori (in millisecondi)
    private var tsCorrenteFlussi = 0L
    private var tsCorrenteStorage = 0L

    // Soglia massima di tolleranza (es. 2 minuti) per considerare i dati "coerenti"
    private val TOLLERANZA_DISALLINEAMENTO = 120000L

    // Il "telecomando" per uccidere o verificare i cicli attivi in modo chirurgico
    private var jobMotoreFlussi: Job? = null
    private var jobMotoreStorage: Job? = null

    // Un unico Scope legato al ciclo di vita dell'applicazione/Activity
    private final val motoreScope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    /**
     * Richiesta di rete unica e centralizzata che restituisce un JSONArray.
     * Sfrutta le Coroutine per non bloccare l'interfaccia grafica.
     */
    private suspend fun prelevaDatiDalServer(
        tabella: String,
        timestamp: String? = null
    ): org.json.JSONArray {
        // Spostiamo l'esecuzione sul thread di rete (IO)
        return withContext(Dispatchers.IO) {
            try {
                // Sfrutta la tua eseguiRichiestaPost esistente
                val rispostaGrezza = if (tabella == "flussi") {
                    eseguiRichiestaPost("flussi", dataInviata = timestamp, unitaDiMisura = "dW")
                } else {
                    eseguiRichiestaPost("storage", dataInviata = timestamp)
                }

                if (rispostaGrezza.isBlank()) return@withContext org.json.JSONArray()

                // Restituisce il JSON compilato (arriva già ordinato ASC dal tuo PHP)
                org.json.JSONArray(rispostaGrezza)
            } catch (e: Exception) {
                e.printStackTrace()
                org.json.JSONArray() // In caso di errore restituisce un array vuoto
            }
        }
    }

    // -----------------------------------------------------------------
    // I possibili stati del nostro unico motore di flusso
    // -----------------------------------------------------------------

    // --- NUOVO MOTORE UNIFICATO: STATI E TELECOMANDI CHIRURGICI ---
    enum class StatoFlusso {
        LIVE,
        STORICO_RIPRODUZIONE,
        STORICO_PAUSA
    }

    // ------------------------------------------------------------------
    // SPEGNE CHIRURGICAMENTE I PROCESSI IN BACKGROUND
    // ------------------------------------------------------------------
    fun arrestaMotoriChirurgicamente(
        inclusoFlussi: Boolean = true,
        inclusoStorage: Boolean = true
    ) {
        if (inclusoFlussi && jobFlussi?.isActive == true) {
            jobFlussi?.cancel()
            jobFlussi = null
        }
        if (inclusoStorage && jobStorage?.isActive == true) {
            jobStorage?.cancel()
            jobStorage = null
        }
    }

    // ------------------------------------------------------------------
    // METODO GENERICO PER EFFETTUARE LA RICHIESTA POST
    // ------------------------------------------------------------------

    private fun eseguiRichiestaPost(
        tabella: String,
        dataInviata: String? = null,
        unitaDiMisura: String? = null
    ): String {
        val url = URL(BuildConfig.INVERTER_PHP_URL)
        val conn = url.openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.doOutput = true
        conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")

        val sb = StringBuilder()
        sb.append("tabella=").append(tabella) // Inviamo puro

        if (!unitaDiMisura.isNullOrBlank()) {
            sb.append("&unitaDiMisura=").append(unitaDiMisura)
        }

        if (!dataInviata.isNullOrBlank()) {
            // Sostituiamo solo lo spazio con %20 o "+" ma lasciamo intatti trattini e due punti!
            val dataFormattataTerminal = dataInviata.trim().replace(" ", "%20")
            sb.append("&data_inviata=").append(dataFormattataTerminal)
        }

        val body = sb.toString()

        // Log di controllo nel Logcat per essere sicuri di cosa stiamo per sparare sul server
        android.util.Log.d("INVERTER_POST", "Body inviato da Android: $body")

        conn.outputStream.use { os ->
            os.write(body.toByteArray(Charsets.UTF_8))
            os.flush()
        }

        return conn.inputStream.bufferedReader().use { it.readText() }
    }

    /**
     * Scarica un blocco di dati storici dal server a partire da un timestamp,
     * aggiorna le cache e riavvia i motori in modalità STORICO.
     */
    private fun caricaBloccoDatiServer(timestampPartenza: String) {
        // 1. Spegniamo chirurgicamente i vecchi motori per evitare conflitti di sovrapposizione
        arrestaMotoriChirurgicamente()

        // 2. Cambiamo lo stato globale su STORICO_RIPRODUZIONE
        statoAttuale = StatoFlusso.STORICO_RIPRODUZIONE

        // 3. Lanciamo il caricamento in background
        motoreScope.launch {
            try {
                withContext(Dispatchers.Main) {
                    txtDebug.text = "Connessione al server in corso..."
                }

                // Chiamata asincrona al server usando il canale unico (passando il timestamp)
                val arrayFlussiGrezzo = prelevaDatiDalServer("flussi", timestampPartenza)
                val arrayStorageGrezzo = prelevaDatiDalServer("storage", timestampPartenza)

                // --- AGGIUNGI QUESTI DUE LOG DI CONTROLLO QUI ---
                android.util.Log.d("InverterDebug", "Risposta Flussi dal Server: $arrayFlussiGrezzo")
                android.util.Log.d("InverterDebug", "Lunghezza Flussi: ${arrayFlussiGrezzo.length()}")
                // ------------------------------------------------

                // Se il server non ha più record successivi (siamo arrivati al presente)
                if (arrayFlussiGrezzo.length() <= 1) {
                    withContext(Dispatchers.Main) {
                        txtDebug.text = "Storico completato. Passaggio a Live automatico."
                        activity.ripristinaBottoniTesto()
                        avviaInLive() // Ripristina il comportamento in tempo reale
                    }
                    return@launch
                }

                // Salviamo i dati direttamente (il PHP li manda già ordinati ASC dal passato al futuro)
                listaFlussiStorici = arrayFlussiGrezzo
                listaStorageStorici = arrayStorageGrezzo

                // Azzeriamo gli indici per la nuova cache
                indiceFlussiStorico = 0
                indiceStorageStorico = 0

                // 4. Riavviamo i Direttori d'Orchestra (ora leggeranno lo stato STORICO_RIPRODUZIONE)
                avviaMotoreFlussi()
                avviaMotoreStorage()

            } catch (e: Exception) {
                e.printStackTrace()
                withContext(Dispatchers.Main) {
                    txtDebug.text = "Errore caricamento storico. Ritorno in Live."
                    avviaInLive()
                }
            }
        }
    }

    private fun avviaMotoreFlussi() {
        if (jobFlussi?.isActive == true) jobFlussi?.cancel()

        // 1. IL CORPO ASINCRONO (Il guscio esterno)
        jobFlussi = motoreScope.launch {

            // 2. IL CICLO INFINITO
            while (isActive) {
                try {

                    // 3. IL SELETTORE DI STATO
                    when (statoAttuale) {

                        // --- STRADA 1: LIVE ---
                        StatoFlusso.LIVE -> {
                            val arrayLive = prelevaDatiDalServer("flussi")
                            if (arrayLive.length() > 0) {
                                // Salviamo il dato nella variabile globale
                                ultimoRecordFlussi = arrayLive.getJSONObject(0)
                                android.util.Log.d("Inverter", "Dato Live ricevuto e salvato.")

                                // Salva il timestamp corrente del flussi
                                tsCorrenteFlussi = validaEConvertiData(ultimoRecordFlussi?.optString("ts_server"))?.time ?: 0L
                                // Verifica coerenza prima di inviare alla grafica
                                if (validaCoerenzaTemporale(tsCorrenteFlussi, tsCorrenteStorage)) {
                                    // Salto rapido sulla grafica e CHIUSURA IMMEDIATA
                                    withContext<Unit>(Dispatchers.Main) {
                                        ultimoRecordFlussi?.let { record ->
                                            graphicsEngine.aggiornaCerchiettiFlussi(record, modalitaStoricoInCorso)
                                        }
                                    } // <-- Qui il Context grafico DEVE chiudersi!
                                }
                            }

                            // Il delay va fuori dalla grafica, nel flusso normale
                            delay(RITARDO_FLUSSI)
                        } // <-- Qui si chiude DEFINITIVAMENTE lo stato LIVE

                        // --- STRADA 2: STORICO IN RIPRODUZIONE ---
                        StatoFlusso.STORICO_RIPRODUZIONE -> {
                            val lista = listaFlussiStorici

                            if (lista == null || indiceFlussiStorico >= lista.length()) {
                                withContext<Unit>(Dispatchers.Main) {
                                    txtDebug.text = "Fine blocco flussi. Richiesta dati successivi..."
                                }

                                val ultimoTimestamp = if (lista != null && lista.length() > 0) {
                                    lista.getJSONObject(lista.length() - 1).optString("ts_server")
                                } else {
                                    ""
                                }

                                caricaBloccoDatiServer(ultimoTimestamp)
                                // Interrompiamo questo ciclo per aspettare i nuovi dati
                                return@launch
                            }

                            // Prendiamo il record corrente e salviamolo nella variabile globale
                            ultimoRecordFlussi = lista.getJSONObject(indiceFlussiStorico)

                            // Calcolo dei ritardi tra i record...
                            var ritardoCalcolato = RITARDO_FLUSSI
                            if (indiceFlussiStorico < lista.length() - 1) {
                                val recordSuccessivo = lista.getJSONObject(indiceFlussiStorico + 1)
                                val tsCorrente = validaEConvertiData(ultimoRecordFlussi?.optString("ts_server"))?.time ?: 0L
                                val tsSuccessivo = validaEConvertiData(recordSuccessivo.optString("ts_server"))?.time ?: 0L

                                ritardoCalcolato = tsSuccessivo - tsCorrente
                                if (ritardoCalcolato <= 0) ritardoCalcolato = 4000L
                                if (ritardoCalcolato > LIMITE_BUCO_DATI) ritardoCalcolato = RITARDO_ACCELERATO
                            }

                            // Mandiamo il dato dello storico alla grafica
                            withContext<Unit>(Dispatchers.Main) {
                                ultimoRecordFlussi?.let { record ->
                                    graphicsEngine.aggiornaCerchiettiFlussi(record, modalitaStoricoInCorso)
                                }
                            }

                            indiceFlussiStorico++
                            delay(ritardoCalcolato)
                        } // <-- Qui si chiude lo stato STORICO_RIPRODUZIONE

                        // --- STRADA 3: STORICO IN PAUSA ---
                        StatoFlusso.STORICO_PAUSA -> {
                            delay(1000)
                        } // <-- Qui si chiude lo stato STORICO_PAUSA

                    } // <-- Fine del Costrutto "when"

                } catch (e: Exception) {
                    e.printStackTrace()
                    delay(4000)
                }
            } // <-- Fine del "while"

        } // <-- Fine del "launch"
    }

    private fun avviaMotoreStorage() {
        if (jobStorage?.isActive == true) jobStorage?.cancel()

        jobStorage = motoreScope.launch {
            while (isActive) {
                try {
                    when (statoAttuale) {
                        StatoFlusso.LIVE -> {
                            val arrayStorage = prelevaDatiDalServer("storage")
                            if (arrayStorage.length() > 0) {
                                // Salviamo il record nella variabile globale dello storage
                                ultimoRecordStorage = arrayStorage.getJSONObject(0)

                                // Salva il timestamp corrente dello storage
                                tsCorrenteStorage = validaEConvertiData(ultimoRecordStorage?.optString("ts_server"))?.time ?: 0L
                                // Verifica coerenza prima di inviare alla grafica
                                if (validaCoerenzaTemporale(tsCorrenteFlussi, tsCorrenteStorage)) {
                                    withContext<Unit>(Dispatchers.Main) {
                                        ultimoRecordStorage?.let { record ->
                                            graphicsEngine.aggiornaCerchioBatteria(record)
                                        }
                                    }
                                }
                            }
                            delay(RITARDO_STORAGE)
                        }

                        StatoFlusso.STORICO_RIPRODUZIONE -> {
                            val lista = listaStorageStorici

                            // Se lo storage ha esaurito i record, forza il caricamento continuo
                            if (lista == null || indiceStorageStorico >= lista.length()) {
                                withContext<Unit>(Dispatchers.Main) {
                                    txtDebug.text = "Fine blocco storage. Richiesta dati successivi..."
                                }
                                val ultimoTimestamp = if (lista != null && lista.length() > 0) {
                                    lista.getJSONObject(lista.length() - 1).optString("ts_server")
                                } else {
                                    "$stringaDataSelezionata $stringaOraSelezionata".trim()
                                }
                                caricaBloccoDatiServer(ultimoTimestamp)
                                return@launch
                            }

                            // Riproduzione record batteria - salviamo nella variabile globale
                            ultimoRecordStorage = lista.getJSONObject(indiceStorageStorico)

                            withContext<Unit>(Dispatchers.Main) {
                                ultimoRecordStorage?.let { record ->
                                    graphicsEngine.aggiornaCerchioBatteria(record)
                                }
                            }

                            // Calcolo ritardo specifico per lo storage
                            var ritardoCalcolato = RITARDO_STORAGE

                            if (indiceStorageStorico < lista.length() - 1) {
                                val recordSuccessivo = lista.getJSONObject(indiceStorageStorico + 1)
                                val tsCorrente = validaEConvertiData(ultimoRecordStorage?.optString("ts_server"))?.time ?: 0L
                                val tsSuccessivo = validaEConvertiData(recordSuccessivo.optString("ts_server"))?.time ?: 0L

                                ritardoCalcolato = tsSuccessivo - tsCorrente
                                if (ritardoCalcolato <= 0) ritardoCalcolato = 4000L
                                if (ritardoCalcolato > LIMITE_BUCO_DATI) ritardoCalcolato = RITARDO_ACCELERATO
                            }

                            indiceStorageStorico++
                            delay(ritardoCalcolato)
                        }

                        StatoFlusso.STORICO_PAUSA -> {
                            delay(1000)
                        }
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                    delay(4000)
                }
            }
        }
    }

    fun verificaEInviaStoricoPilota() {
        if (stringaDataSelezionata.isNotBlank() && stringaOraSelezionata.isNotBlank()) {

            val timestampLocaleCompleto = "$stringaDataSelezionata $stringaOraSelezionata"

            // CONTROLLO DI SICUREZZA: LA DATA SELEZIONATA È NEL FUTURO?
            try {
                val sdfCalcolo = java.text.SimpleDateFormat(
                    "yyyy-MM-dd HH:mm:ss",
                    java.util.Locale.getDefault()
                )
                val dataSceltaOggetto = sdfCalcolo.parse(timestampLocaleCompleto)
                if (dataSceltaOggetto != null && dataSceltaOggetto.after(java.util.Date())) {
                    txtDebug.post { txtDebug.text = "Data nel futuro! Ritorno in Live." }
                    activity.ripristinaBottoniTesto()
                    avviaInLive()
                    return
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }

            // Impostiamo il flag dello storico attivo
            modalitaStoricoInCorso = true

            // Spegniamo all'istante i motori attivi in background per fare tabula rasa
            arrestaMotoriChirurgicamente()

            // Prepariamo la grafica per lo storico
            activity.runOnUiThread {
                val txtModoAnimazione = activity.findViewById<TextView>(R.id.modoDiAnimazione)
                txtModoAnimazione.text = "-- Storico --"
                txtModoAnimazione.setTextColor(ContextCompat.getColor(activity, R.color.inverter_stato_storico))
            }

            // Lanciamo il caricamento continuo passando il timestamp iniziale scelto dai bottoni
            val timestampIniziale = timestampLocaleCompleto.trim()
            val timestampInizialeUTC = convertiOraLocaleInUtc(timestampIniziale)
            caricaBloccoDatiServer(timestampInizialeUTC)
        }
    }

    fun avviaInLive() {
        // 1. Spegniamo chirurgicamente qualsiasi processo storico o precedente in background
        arrestaMotoriChirurgicamente()

        // 2. Impostiamo la bussola globale su LIVE
        statoAttuale = StatoFlusso.LIVE
        modalitaStoricoInCorso = false

        // 3. Aggiorniamo l'etichetta grafica
        activity.runOnUiThread {
            val txtModoAnimazione = activity.findViewById<TextView>(R.id.modoDiAnimazione)
            txtModoAnimazione.text = "--- Live ---"
            txtModoAnimazione.setTextColor(ContextCompat.getColor(activity, R.color.inverter_stato_live))
        }

        // 4. Inneschiamo i motori (capiranno da soli di dover andare in Live grazie a statoAttuale)
        avviaMotoreFlussi()
        avviaMotoreStorage()
    }

    /**
     * Converte le stringhe timestamp del server (yyyy-MM-dd HH:mm:ss)
     * in oggetti Date utilizzabili per calcolare i millisecondi di delay.
     */
    private fun validaEConvertiData(stringaData: String?): java.util.Date? {
        if (stringaData.isNullOrBlank()) return null
        return try {
            val formato = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.getDefault())
            formato.parse(stringaData.trim())
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Controlla se i due motori sono sufficientemente allineati nel tempo.
     * Se uno dei due è troppo avanti o indietro rispetto all'altro, la grafica viene congelata
     * temporaneamente per quel canale finché l'altro motore non lo raggiunge.
     */
    private fun validaCoerenzaTemporale(tsFlussi: Long, tsStorage: Long): Boolean {
        // Se siamo in Live, non applichiamo nessun blocco storico
        if (statoAttuale == StatoFlusso.LIVE) return true

        // Se uno dei due motori non è ancora partito o non ha registrato dati, aspettiamo
        if (tsFlussi == 0L || tsStorage == 0L) return false

        // Calcoliamo lo scarto assoluto tra i due orari
        val scarto = Math.abs(tsFlussi - tsStorage)

        // Se lo scarto rientra nella tolleranza, diamo il via libera grafico
        return scarto <= TOLLERANZA_DISALLINEAMENTO
    }
}
