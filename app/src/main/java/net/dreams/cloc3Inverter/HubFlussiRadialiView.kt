package net.dreams.cloc3Inverter

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import android.view.ViewTreeObserver
import android.widget.TextView
import androidx.core.content.ContextCompat

class HubFlussiRadialiView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private class CanaleRadiale(val angoloGradi: Double, context: Context) {
        var velocita: Float = 0f
        var dimensionePallina: Float = 0f
        var colore: Int = ContextCompat.getColor(context, R.color.hub_pallina_fallback)
        val particelle = floatArrayOf(0.0f, 0.25f, 0.50f, 0.75f)
        var raggioMatematico: Float = 0f
    }

    private val canali = mapOf(
        "SOLARE"    to CanaleRadiale(225.0, context),
        "CASA"      to CanaleRadiale(315.0, context),
        "RETE"      to CanaleRadiale(135.0, context),
        "BATTERIA"  to CanaleRadiale(45.0, context)
    )

    // Raggi globali delle corone

    private val PENETRAZIONE_DP = 30f
    private var raggioUnicoFlussi = 0f
    private val MEZZO_ROOT_2 by lazy {
        context.getString(R.string.mezzo_root_2).toFloat()
    }

    private val paintPistaRadiale = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.hub_pista_radiale)
        style = Paint.Style.STROKE
        strokeWidth = 3f
        pathEffect = DashPathEffect(floatArrayOf(6f, 10f), 0f)
    }

    private val paintPallinaRadiale = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        if (width <= 0 || height <= 0) return

        val centroX = width / 2f
        val centroY = height / 2f
        var richiedeAnimazione = false

        for ((nome, canale) in canali) {
            // Se la View è in transizione, i dati sono inconsistenti o il raggio non è ancora stato calcolato, salta
            if (canale.dimensionePallina <= 0f || canale.velocita == 0f || canale.raggioMatematico <= 0f) continue

            richiedeAnimazione = true

            val angoloRadianti = Math.toRadians(canale.angoloGradi)

            // MODIFICATO: Usiamo canale.raggioMatematico al posto del vecchio raggioContratto statico
            val raggioSpecifico = canale.raggioMatematico

            val fineX = (centroX + raggioSpecifico * Math.cos(angoloRadianti)).toFloat()
            val fineY = (centroY + raggioSpecifico * Math.sin(angoloRadianti)).toFloat()

            canvas.drawLine(centroX, centroY, fineX, fineY, paintPistaRadiale)

            paintPallinaRadiale.color = canale.colore
            val dimensioneAlleggerita = canale.dimensionePallina * 0.85f

            for (i in canale.particelle.indices) {
                canale.particelle[i] += canale.velocita

                if (canale.particelle[i] > 1f) {
                    canale.particelle[i] = 0f
                } else if (canale.particelle[i] < 0f) {
                    canale.particelle[i] = 1f
                }

                // MODIFICATO: Anche la distanza della pallina segue il raggio specifico del canale
                val distanzaCorrente = canale.particelle[i] * raggioSpecifico
                val pallinaX = (centroX + distanzaCorrente * Math.cos(angoloRadianti)).toFloat()
                val pallinaY = (centroY + distanzaCorrente * Math.sin(angoloRadianti)).toFloat()

                canvas.drawCircle(pallinaX, pallinaY, dimensioneAlleggerita, paintPallinaRadiale)
            }
        }

        if (richiedeAnimazione) {
            postInvalidateOnAnimation()
        }
    }

    /**
     * Messa in sicurezza del thread per evitare chiamate asincrone distruttive
     * dalle coroutine in background mentre la View viene ricostruita.
     */
    fun aggiornaFlusso(canaleId: String, velocita: Float, dimensionePallina: Float, colore: Int) {
        // Evitiamo crash se la mappa o la stringa passata è inconsistente durante la rotazione
        val chiave = canaleId.uppercase().trim()
        canali[chiave]?.let { canale ->
            canale.velocita = velocita
            canale.dimensionePallina = dimensionePallina
            canale.colore = colore

            // Usiamo il post sicuro per non aggredire il thread grafico principale
            postInvalidate()
        }
    }

    // metodo pubblico per il calcolo della diagonali di flusso
    fun diagonalidiFlusso(
        coronaConsumi: View,
        coronaRete: View
        //txtDebug: TextView
    ) {
        this.viewTreeObserver.addOnGlobalLayoutListener(
            object : ViewTreeObserver.OnGlobalLayoutListener {
                override fun onGlobalLayout() {
                    val raggioCorona = coronaRete.width / 2f
                    if (width > 0 && coronaRete.width > 0) {

                        val dilatazionePixel = PENETRAZIONE_DP * resources.displayMetrics.density

                        // 1. Troviamo i centri delle due corone adiacenti in orizzontale
                        val gridCentroX = coronaRete.top + raggioCorona
                        val battCentroX = coronaConsumi.top + raggioCorona

                        // 2. Il lato del quadrato è la distanza assoluta tra i loro centri
                        val latoQuadrato = Math.abs(battCentroX - gridCentroX)
                        //txtDebug.text = latoQuadrato.toString()

                        // 3. APPLICAZIONE DELLA COSTANTE PRECALCOLATA (Pitagora immediato!)
                        // Distanza centro Hub -> centro Corona = Lato * (sqrt(2) / 2)
                        val distanzaCentri = latoQuadrato * MEZZO_ROOT_2

                        // 4. Sottraiamo il raggio della corona e aggiungiamo la penetrazione
                        raggioUnicoFlussi = distanzaCentri - raggioCorona + dilatazionePixel

                        // Assegniamo lo stesso raggio a tutti i canali
                        canali.values.forEach { canale ->
                            canale.raggioMatematico = raggioUnicoFlussi
                        }

                        invalidate()
                        viewTreeObserver.removeOnGlobalLayoutListener(this)
                    }
                }
            }
        )
    }
}
