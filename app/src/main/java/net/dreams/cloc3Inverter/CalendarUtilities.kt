package net.dreams.cloc3Inverter

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import java.util.Calendar

// Passiamo anche l'oraCorrenteStorica (es. "14:30:00")
fun mostraOrologioNativo(
    context: Context,
    oraCorrenteStorica: String, // <--- Nuovo Parametro
    alSuccesso: (oraFormattata: String, stringaVisualizzazione: String) -> Unit
) {
    val calendarioLocale = Calendar.getInstance()

    // Se c'è un'ora storica valida, spacchettiamola per inizializzare il rullo
    if (oraCorrenteStorica.isNotBlank() && oraCorrenteStorica.contains(":")) {
        try {
            val parti = oraCorrenteStorica.split(":")
            if (parti.size >= 2) {
                calendarioLocale.set(Calendar.HOUR_OF_DAY, parti[0].toInt())
                calendarioLocale.set(Calendar.MINUTE, parti[1].toInt())
            }
        } catch (e: Exception) {
            // Paracadute in caso di stringa malformata
        }
    }

    val oraIniziale = calendarioLocale.get(Calendar.HOUR_OF_DAY)
    val minutoIniziale = calendarioLocale.get(Calendar.MINUTE)

    val timePicker = TimePickerDialog(
        context,
        0x0103013f,
        { _, oraScelta, minutoScelto ->
            val oraPost = String.format("%02d:%02d:00", oraScelta, minutoScelto)
            val oraVisualizzazione = String.format("Ora: %02d:%02d", oraScelta, minutoScelto)
            alSuccesso(oraPost, oraVisualizzazione)
        },
        oraIniziale,
        minutoIniziale,
        true
    )
    timePicker.show()
}

// Passiamo anche la dataCorrenteStorica (es. "2026-07-14")
fun mostraCalendarioNativo(
    context: Context,
    dataCorrenteStorica: String, // <--- Nuovo Parametro
    alSuccesso: (dataFormattata: String, stringaVisualizzazione: String) -> Unit
) {
    val calendarioLocale = Calendar.getInstance()

    // Se c'è una data storica valida, spacchettiamola per inizializzare il calendario
    if (dataCorrenteStorica.isNotBlank() && dataCorrenteStorica.contains("-")) {
        try {
            val parti = dataCorrenteStorica.split("-")
            if (parti.size == 3) {
                calendarioLocale.set(Calendar.YEAR, parti[0].toInt())
                calendarioLocale.set(Calendar.MONTH, parti[1].toInt() - 1) // Sottraiamo 1 perché i mesi partono da 0
                calendarioLocale.set(Calendar.DAY_OF_MONTH, parti[2].toInt())
            }
        } catch (e: Exception) {
            // Paracadute in caso di stringa malformata
        }
    }

    val annoIniziale = calendarioLocale.get(Calendar.YEAR)
    val meseIniziale = calendarioLocale.get(Calendar.MONTH)
    val giornoIniziale = calendarioLocale.get(Calendar.DAY_OF_MONTH)

    val datePicker = DatePickerDialog(
        context,
        0x0103013f,
        { _, annoScelto, meseScelto, giornoScelto ->
            val meseReale = meseScelto + 1
            val dataPost = String.format("%04d-%02d-%02d", annoScelto, meseReale, giornoScelto)
            val dataVisualizzazione = String.format("Data: %02d/%02d/%04d", giornoScelto, meseReale, annoScelto)

            alSuccesso(dataPost, dataVisualizzazione)
        },
        annoIniziale,
        meseIniziale,
        giornoIniziale
    )
    datePicker.show()
}
