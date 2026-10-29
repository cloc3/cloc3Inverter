package net.dreams.cloc3Inverter

import android.widget.TextView
import androidx.core.content.ContextCompat
import org.json.JSONObject

class InverterGraphicsEngine(
    private val activity: MainActivity,
    private val rootLayout: android.view.View, // Passiamo il layout radice anonimo comune
    private val txtDebug: TextView
)
{
    // Le 4 corone geometriche universali (fatte a mano sul Canvas, zero drawable XML!)
    private lateinit var coronaBatteria: CoronaGraficaView
    private lateinit var coronaFotovoltaico: CoronaGraficaView
    private lateinit var coronaRete: CoronaGraficaView
    private lateinit var coronaConsumi: CoronaGraficaView

    // L'hub centrale trasparente per la gestione dei flussi cinematici radiali
    private lateinit var hubFlussiCentrali: HubFlussiRadialiView

    // I testi sopra le corone
    private lateinit var txtPercentualeBatteria: TextView
    private lateinit var txtWattFotovoltaico: TextView
    private lateinit var txtWattRete: TextView
    private lateinit var txtWattConsumi: TextView
    private lateinit var txtOraRiprodotta: TextView
    private lateinit var txtDataRiprodotta: TextView

    init {
        try {
            // 1. Tasselliamo i riferimenti testuali presenti nel layout XML con controllo preventivo
            txtPercentualeBatteria = rootLayout.findViewById(R.id.txt_soc_centrale) ?: throw NullPointerException("Manca txt_soc_centrale nel layout corrente")
            txtWattFotovoltaico = rootLayout.findViewById(R.id.txt_watt_pv) ?: throw NullPointerException("Manca txt_watt_pv nel layout corrente")
            txtWattRete = rootLayout.findViewById(R.id.txt_watt_grid) ?: throw NullPointerException("Manca txt_watt_grid nel layout corrente")
            txtWattConsumi = rootLayout.findViewById(R.id.txt_watt_load) ?: throw NullPointerException("Manca txt_watt_load nel layout corrente")
            txtOraRiprodotta = rootLayout.findViewById(R.id.txt_ora_riprodotta) ?: throw NullPointerException("Manca txt_ora_riprodotta nel layout corrente")
            txtDataRiprodotta = rootLayout.findViewById(R.id.txt_data_riprodotta) ?: throw NullPointerException("Manca txt_data_riprodotta nel layout corrente")

            // 2. Tasselliamo le quattro viste custom geometriche dal layout
            coronaBatteria = rootLayout.findViewById(R.id.corona_batteria_custom) ?: throw NullPointerException("Manca corona_batteria_custom nel layout corrente")
            coronaFotovoltaico = rootLayout.findViewById(R.id.corona_pv_custom) ?: throw NullPointerException("Manca corona_pv_custom nel layout corrente")
            coronaRete = rootLayout.findViewById(R.id.corona_grid_custom) ?: throw NullPointerException("Manca corona_grid_custom nel layout corrente")
            coronaConsumi = rootLayout.findViewById(R.id.corona_load_custom) ?: throw NullPointerException("Manca corona_load_custom nel layout corrente")

            // 3. Tasselliamo l'hub dei flussi radiali
            hubFlussiCentrali = rootLayout.findViewById(R.id.hubFlussiCentrali) ?: throw NullPointerException("Manca hubFlussiCentrali nel layout corrente")

            // ==========================================
            // CONFIGURAZIONE DELLE MODALITÀ DELLE SCALE
            // ==========================================
            coronaBatteria.isBatteria = true
            coronaFotovoltaico.isBatteria = false
            coronaRete.isBatteria = false
            coronaConsumi.isBatteria = false

            hubFlussiCentrali.diagonalidiFlusso(
                coronaConsumi,
                coronaRete
                //txtDebug
            )

        } catch (e: Exception) {
            e.printStackTrace()
            // Scriviamo l'errore direttamente sulla textview di debug passata per intercettarlo subito a schermo
            txtDebug.text = "CRASH INIT GRAFICA: ${e.message}"
        }
    }

    // -------------------------------------------------------------
    // CANALE 2: STORAGE / BATTERIA (Ogni 50 secondi)
    // Aggiorna unicamente il testo e l'arco del SOC lento
    // -------------------------------------------------------------
    fun aggiornaCerchioBatteria(recordStorage: JSONObject) {
        try {
            val soc = recordStorage.optInt("StateOfCharge_Relative", 0)
            txtPercentualeBatteria.text = "$soc%"

            // Peschiamo i colori semantici della batteria dal coloriGraphicsEngine.xml
            val coloreBatteriaOk = ContextCompat.getColor(activity, R.color.inverter_carica_batteria) // Verde
            val coloreBatteriaScarica = ContextCompat.getColor(activity, R.color.inverter_allerta_prelievo) // Rosso

            // Scegliamo il colore in base alla carica
            val coloreScelto = if (soc < 20) coloreBatteriaScarica else coloreBatteriaOk

            // Spessore 24f per farla più cicciotta dei flussi
            coronaBatteria.aggiornaStato(soc, coloreScelto, 24f)

        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    // -------------------------------------------------------------
    // CANALE 1: I FLUSSI ENERGETICI (Ogni 8 secondi sincroni)
    // -------------------------------------------------------------
    fun aggiornaCerchiettiFlussi(recordFlussi: JSONObject, modalitaStorico: Boolean) {
        try {
            val dataStringa = recordFlussi.optString("ts_server", "")
            val tsLocale = convertiUtcInOraLocale(recordFlussi.optString("ts_inverter", ""))
            aggiornaData(tsLocale)

            // Estrarre i parametri di efficienza energetica dal server
						val autonomia = if (recordFlussi.isNull("rel_Autonomy")) 100 else recordFlussi.optInt("rel_Autonomy", 100)
						val autoconsumo = if (recordFlussi.isNull("rel_SelfConsumption")) 100 else recordFlussi.optInt("rel_SelfConsumption", 100)

            // --- VERSIONE NERD SELETTIVA AGGIORNATA E CORRETTA ---
            val recordNerdSelettivo = JSONObject()
            recordNerdSelettivo.put("ts_inverter", recordFlussi.optString("ts_inverter", "??"))
            recordNerdSelettivo.put("P_PV", recordFlussi.optInt("P_PV", 0))
            recordNerdSelettivo.put("PAC", recordFlussi.optInt("PAC", 0))
            recordNerdSelettivo.put("P_Grid", recordFlussi.optInt("P_Grid", 0))
            recordNerdSelettivo.put("P_Akku", recordFlussi.optInt("P_Akku", 0))
            recordNerdSelettivo.put("P_Load", recordFlussi.optInt("P_Load", 0))
            recordNerdSelettivo.put("Autonomy", "$autonomia%")
            recordNerdSelettivo.put("SelfCons", if (recordFlussi.isNull("rel_SelfConsumption")) "N/A" else "$autoconsumo%")

            txtDebug.text = recordNerdSelettivo.toString(4)

            // Valori convertiti in float
            val wattPV = recordFlussi.optInt("P_PV", 0).toFloat()
            val wattGrid = recordFlussi.optInt("P_Grid", 0).toFloat()
            val wattAkku = recordFlussi.optInt("P_Akku", 0).toFloat()

            // RIPRISTINO FORMULA UTENTE: Consumo totale comprensivo dell'autoconsumo inverter.
            val consumiTotali = wattPV + wattAkku + wattGrid

            // Recupero dei colori base dall'XML
            val coloreSolare = ContextCompat.getColor(activity, R.color.inverter_produzione_solare)
            val coloreVirtuoso = ContextCompat.getColor(activity, R.color.inverter_consumo_virtuoso) // Verde
            val coloreAllerta = ContextCompat.getColor(activity, R.color.inverter_allerta_prelievo)     // Rosso
            val coloreAllertaSolare = ContextCompat.getColor(activity, R.color.inverter_allerta_solare)
            val coloreReteImmissione = ContextCompat.getColor(activity, R.color.inverter_rete_immissione)
            val coloreRetePrelievo = ContextCompat.getColor(activity, R.color.inverter_rete_prelievo)
            val coloreCaricaBatteria = ContextCompat.getColor(activity, R.color.inverter_carica_batteria)

            // Aggiornamento immediato delle stringhe di testo sulle corone
            txtWattFotovoltaico.text = "${wattPV.toInt()} W"
            txtWattRete.text = "${wattGrid.toInt()} W"
            txtWattConsumi.text = "${consumiTotali.toInt()} W" // Ora mostrerà un valore coerente (~1108W +/- autoconsumo macchina)

            // Calcolo preliminare delle percentuali (basato sugli angoli dell'inverter)
            val angoloPV = InverterUtils.calcolaAngoloArco(wattPV)
            val percentualePV = (angoloPV / 270f * 100f).toInt().coerceIn(0, 100)

            val wattGridAssoluto = Math.abs(wattGrid)
            val angoloGrid = InverterUtils.calcolaAngoloArco(wattGridAssoluto)
            val percentualeGrid = (angoloGrid / 270f * 100f).toInt().coerceIn(0, 100)

            val angoloLoad = InverterUtils.calcolaAngoloArco(consumiTotali)
            val percentualeLoad = (angoloLoad / 270f * 100f).toInt().coerceIn(0, 100)

            // Risoluzione dei colori dinamici
            val coloreFvDinamico = miscelaColori(coloreAllertaSolare, coloreSolare, autoconsumo / 100f)
            val coloreReteScelto = if (wattGrid < 0f) coloreReteImmissione else coloreRetePrelievo
            val coloreConsumiDinamico = miscelaColori(coloreAllerta, coloreVirtuoso, autonomia / 100f)

            // =====================================================================
            // APPLICAZIONE STATO ALLE VISTE CORONA
            // =====================================================================
            val velocitaPV = if (wattPV > 50f) (wattPV / 1000f).coerceIn(0.4f, 6f) else 0f
            coronaFotovoltaico.aggiornaStato(percentualePV, coloreFvDinamico, 14f, velocitaPV)

            val velocitaGridBase = (wattGridAssoluto / 1000f).coerceIn(0.4f, 6f)
            val velocitaGrid = if (wattGridAssoluto > 30f) {
                if (wattGrid < 0f) -velocitaGridBase else velocitaGridBase
            } else 0f
            coronaRete.aggiornaStato(percentualeGrid, coloreReteScelto, 14f, velocitaGrid)

            val velocitaLoad = if (consumiTotali > 50f) (consumiTotali / 1000f).coerceIn(0.4f, 6f) else 0f
            coronaConsumi.aggiornaStato(percentualeLoad, coloreConsumiDinamico, 14f, velocitaLoad)

            // =====================================================================
            // 4. AGGIORNAMENTO INDIPENDENTE DEI FLUSSI RADIALI (HUB)
            // =====================================================================
            // Il flusso massimo globale deve basarsi sui valori fisici assoluti puri indipendenti
            val flussoMassimoGlobale = maxOf(Math.abs(wattPV), Math.abs(consumiTotali), Math.abs(wattGrid), Math.abs(wattAkku))
            val velocitaCostante = 0.005f

            // A. Canale SOLARE
            val dimSole = coronaFotovoltaico.determinaRaggioPallina(Math.abs(wattPV), flussoMassimoGlobale)
            val velSole = if (wattPV > 10f) -velocitaCostante else 0f
            hubFlussiCentrali.aggiornaFlusso("SOLARE", velSole, if (velSole != 0f) dimSole else 0f, coloreFvDinamico)

            // B. Canale CASA - Esce Verde
            val dimCasa = coronaConsumi.determinaRaggioPallina(Math.abs(consumiTotali), flussoMassimoGlobale)
            val velCasa = if (consumiTotali > 10f) velocitaCostante else 0f
            hubFlussiCentrali.aggiornaFlusso("CASA", velCasa, if (velCasa != 0f) dimCasa else 0f, coloreConsumiDinamico)

            // C. Canale RETE - COMPLETAMENTE INDIPENDENTE
            val dimRete = coronaRete.determinaRaggioPallina(Math.abs(wattGrid), flussoMassimoGlobale)
            val velRete = when {
                wattGrid < -10f -> velocitaCostante  // Immissione: esce dal centro e va all'antenna
                wattGrid > 10f  -> -velocitaCostante // Prelievo: entra dall'antenna e va al centro
                else -> 0f
            }
            hubFlussiCentrali.aggiornaFlusso("RETE", velRete, if (velRete != 0f) dimRete else 0f, coloreReteScelto)

            // D. Canale BATTERIA - Entra Azzurra
            val dimBatteria = coronaBatteria.determinaRaggioPallina(Math.abs(wattAkku), flussoMassimoGlobale)
            val velBatteria = when {
                wattAkku > 10f  -> -velocitaCostante // Scarica
                wattAkku < -10f -> velocitaCostante  // Carica
                else -> 0f
            }
            val coloreBatteriaIstantaneo = if (wattAkku > 10f) coloreReteImmissione else coloreCaricaBatteria
            hubFlussiCentrali.aggiornaFlusso("BATTERIA", velBatteria, if (velBatteria != 0f) dimBatteria else 0f, coloreBatteriaIstantaneo)

        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    /**
     * Funzione di utilità per sfumare linearmente tra due colori ARGB in base a un fattore (0.0..1.0).
     */
    private fun miscelaColori(coloreIninizio: Int, coloreFine: Int, fattore: Float): Int {
        val f = fattore.coerceIn(0f, 1f)
        val a = (android.graphics.Color.alpha(coloreIninizio) * (1 - f) + android.graphics.Color.alpha(coloreFine) * f).toInt()
        val r = (android.graphics.Color.red(coloreIninizio) * (1 - f) + android.graphics.Color.red(coloreFine) * f).toInt()
        val g = (android.graphics.Color.green(coloreIninizio) * (1 - f) + android.graphics.Color.green(coloreFine) * f).toInt()
        val b = (android.graphics.Color.blue(coloreIninizio) * (1 - f) + android.graphics.Color.blue(coloreFine) * f).toInt()
        return android.graphics.Color.argb(a, r, g, b)
    }

    fun aggiornaData(dataStringa: String?) {
        if (dataStringa.isNullOrBlank()) {
            txtDataRiprodotta.text = "VUOTA"
            return
        }

        try {
            val parti = dataStringa.trim().split(" ")
            if (parti.size >= 2) {
                val dataGrezza = parti[0] // yyyy-MM-dd
                val splitData = dataGrezza.split("-")

                if (splitData.size == 3) {
                    txtDataRiprodotta.text = "${splitData[2]}/${splitData[1]}/${splitData[0]}"
                } else {
                    txtDataRiprodotta.text = dataGrezza
                }

                txtOraRiprodotta.text = parti[1] // HH:mm:ss
            } else {
                txtOraRiprodotta.text = dataStringa
                txtDataRiprodotta.text = "Formato Errato"
            }
        } catch (e: Exception) {
            txtOraRiprodotta.text = dataStringa
            txtDataRiprodotta.text = "Errore"
        }
    }

    fun riagganciaLayout(nuovoRootLayout: android.view.View) {
        try {
            // 1. Ri-tasselliamo i riferimenti testuali dal nuovo layout
            txtPercentualeBatteria = nuovoRootLayout.findViewById(R.id.txt_soc_centrale)
            txtWattFotovoltaico = nuovoRootLayout.findViewById(R.id.txt_watt_pv)
            txtWattRete = nuovoRootLayout.findViewById(R.id.txt_watt_grid)
            txtWattConsumi = nuovoRootLayout.findViewById(R.id.txt_watt_load)
            txtOraRiprodotta = nuovoRootLayout.findViewById(R.id.txt_ora_riprodotta)
            txtDataRiprodotta = nuovoRootLayout.findViewById(R.id.txt_data_riprodotta)

            // 2. Ri-tasselliamo le quattro viste custom geometriche
            coronaBatteria = nuovoRootLayout.findViewById(R.id.corona_batteria_custom)
            coronaFotovoltaico = nuovoRootLayout.findViewById(R.id.corona_pv_custom)
            coronaRete = nuovoRootLayout.findViewById(R.id.corona_grid_custom)
            coronaConsumi = nuovoRootLayout.findViewById(R.id.corona_load_custom)

            // 3. Ri-tasselliamo l'hub dei flussi radiali
            hubFlussiCentrali = nuovoRootLayout.findViewById(R.id.hubFlussiCentrali)

            // Rieffettuiamo la configurazione iniziale sulle nuove istanze
            coronaBatteria.isBatteria = true
            coronaFotovoltaico.isBatteria = false
            coronaRete.isBatteria = false
            coronaConsumi.isBatteria = false

            hubFlussiCentrali.diagonalidiFlusso(
                coronaConsumi,
                coronaRete
                //txtDebug
            )
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun fermaAnimazioni() {
        // Dedicato a futuri arresti dei thread di animazione o cancellazione degli animator grafici.
    }
}
