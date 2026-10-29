package net.dreams.cloc3Inverter

import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import kotlin.math.exp
import kotlin.math.pow

/**
 * Converte una stringa timestamp in formato "yyyy-MM-dd HH:mm:ss" dal fuso orario UTC
 * a quello locale impostato sul dispositivo dell'utente.
 */
fun convertiUtcInOraLocale(timestampUtc: String): String {
    return try {
        // Formato di partenza in UTC
        val formatoIngresso = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }

        val dataOggetto = formatoIngresso.parse(timestampUtc)

        // Formato di uscita nel fuso locale del telefono
        val formatoUscita = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).apply {
            timeZone = TimeZone.getDefault()
        }

        if (dataOggetto != null) formatoUscita.format(dataOggetto) else timestampUtc
    } catch (e: Exception) {
        e.printStackTrace()
        timestampUtc // Paracadute in caso di errore
    }
}

/**
 * Prende un timestamp locale (es. formato "yyyy-MM-dd HH:mm:ss") riferito al fuso
 * del dispositivo e lo converte nella stringa temporale equivalente in UTC.
 */
fun convertiOraLocaleInUtc(timestampLocale: String): String {
    return try {
        // Il parser legge la stringa interpretandola secondo il fuso orario del telefono
        val formatoLocale = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).apply {
            timeZone = TimeZone.getDefault()
        }
        val dataOggetto = formatoLocale.parse(timestampLocale)

        // Il formattatore scrive la data nel fuso orario UTC richiesto dal server
        val formatoUtc = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }

        if (dataOggetto != null) formatoUtc.format(dataOggetto) else timestampLocale
    } catch (e: Exception) {
        e.printStackTrace()
        timestampLocale // Paracadute
    }
}

/**
 * InverterUtils
 * * Calcola l'angolo di sweep (0-270 gradi) per la corona dell'inverter
 * basandosi su un modello a soglie non lineare.
 */

object InverterUtils : CalcolatoreAngoli {
    override val maxWatts = 8280f
    override val maxAngle = 270f
}
interface CalcolatoreAngoli {
    val maxWatts: Float
    val maxAngle: Float
    /**
    * Calcola l'angolo di sweep con offset iniziale di 30° basato sul modello Solar.
    * Utilizza l'algoritmo esponenziale puro, leggero e ottimizzato.
    **/
    fun calcolaAngoloArco(watt: Float): Float {
        val w = watt.coerceIn(0f, 8000f)

        // Se l'impianto è spento (0W), l'arco si attesta sul primo marcatore geometrico (30°)
        if (w <= 0f) return 30f

        // Formula pulita con offset: lo zero parte da 30°, i restanti 240° scalano in esponenziale
        val esponente = -0.00013353f * w
        val sweepAngle = 30f + 360f * (1f - exp(esponente))

        return sweepAngle.coerceIn(30f, 270f)
    }
}
/**
 * Verifica se una stringa è una data valida nel formato specificato
 * e restituisce un oggetto Date se valida, null altrimenti.
 */
fun validaEConvertiData(dataStringa: String?): java.util.Date? {
    if (dataStringa.isNullOrBlank()) return null

    // Specifica il formato esatto che ricevi dal tuo JSON
    val format = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.getDefault())
    format.timeZone = TimeZone.getTimeZone("UTC")

    return try {
        format.isLenient = false // Importante: impedisce date "creative" (es. 32 gennaio)
        format.parse(dataStringa)
    } catch (e: Exception) {
        // Se arriviamo qui, la stringa non è nel formato atteso
        null
    }
}
data class DataFormattata(val ora: String, val data: String)

fun formattaTimestamp(dataStringa: String?): DataFormattata {
    val dataValida = validaEConvertiData(dataStringa)

    return if (dataValida != null) {
        val sdfTime = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
        val sdfDate = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
        sdfTime.timeZone = TimeZone.getDefault()
        sdfDate.timeZone = TimeZone.getDefault()

        DataFormattata(sdfTime.format(dataValida), sdfDate.format(dataValida))
    } else {
        DataFormattata("--:--:--", "Data non valida")
    }
}
