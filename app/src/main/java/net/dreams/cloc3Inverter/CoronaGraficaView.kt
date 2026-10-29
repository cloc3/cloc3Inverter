package net.dreams.cloc3Inverter

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import net.dreams.cloc3Inverter.InverterUtils.calcolaAngoloArco

class CoronaGraficaView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var percentuale: Int = 0
    private val rettangoloDisegno = RectF()
    private var offsetAnimazione = 0f
    var velocitaFlusso: Float = 0f
    private var raggioMassimoFlusso = 0f
    private var dimensionePallinaAttuale = 0f
    // 4 palline distribuite uniformemente lungo il raggio
    private val listaRaggiAnimazione = floatArrayOf(0f, 0.25f, 0.50f, 0.75f)

    // 1. Variabile d'istanza pulita (Senza il set custom che mandava in tilt l'IDE)
    var isBatteria: Boolean = false

    // 2. SPOSTATE DENTRO LA CLASSE: Ogni cerchietto ha la SUA lista privata di punti!
    private val puntiScalaFissi = mutableListOf<PuntoScala>()

    private val paintTessere = Paint().apply {
        color = Color.parseColor("#99FFFFFF") // Bianco al 60% opacità
        style = Paint.Style.FILL
        isAntiAlias = true
    }

    // Pennello sfondo (grigio trasparente comune)
    private val pennelloSfondo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#22FFFFFF")
        style = Paint.Style.STROKE
        strokeWidth = 20f
        strokeCap = Paint.Cap.ROUND
    }

    // Pennello per la carica reale (dinamico)
    private val pennelloDinamico = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#4CAF50") // Colore di default (Verde)
        style = Paint.Style.STROKE
        strokeWidth = 20f
        strokeCap = Paint.Cap.ROUND
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val margine = pennelloDinamico.strokeWidth / 2f
        rettangoloDisegno.set(margine, margine, w.toFloat() - margine, h.toFloat() - margine)

        puntiScalaFissi.clear()

        val centroX = rettangoloDisegno.centerX()
        val centroY = rettangoloDisegno.centerY()
        val raggioCoronaPrincipale = rettangoloDisegno.width() / 2f
        val raggioTessere = raggioCoronaPrincipale - 20f

        if (isBatteria) {
            // --- SCALA LINEARE PER BATTERIA (10 step da 10%) ---
            for (i in 0..10) {
                val pctFissa = i * 10

                // Logica lineare standard sui 3/4 di cerchio (270 gradi totali)
                val percentualeFiltrata = (pctFissa * 75) / 100
                val sweepAngleLineare = (percentualeFiltrata / 100f) * 360f

                val angoloGradiTotale = -90f + sweepAngleLineare
                val angoloRadianti = Math.toRadians(angoloGradiTotale.toDouble())

                val x = centroX + (raggioTessere * Math.cos(angoloRadianti)).toFloat()
                val y = centroY + (raggioTessere * Math.sin(angoloRadianti)).toFloat()
                puntiScalaFissi.add(PuntoScala(x, y))
            }
        } else {
            // --- SCALA ESPONENZIALE PER INVERTER (0..8000W) ---
            val stepPotenza = 1000
            val potenzaMassima = 8000

            for (potenza in 0..potenzaMassima step stepPotenza) {
                val sweepAngleEsponenziale = calcolaAngoloArco(potenza.toFloat())
                val angoloGradiTotale = -90f + sweepAngleEsponenziale
                val angoloRadianti = Math.toRadians(angoloGradiTotale.toDouble())

                val x = centroX + (raggioTessere * Math.cos(angoloRadianti)).toFloat()
                val y = centroY + (raggioTessere * Math.sin(angoloRadianti)).toFloat()
                puntiScalaFissi.add(PuntoScala(x, y))
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val startAngleMezzanotte = -90f
        val startAngleNoveSera = 180f

        val percentualeFiltrata = (percentuale * 75) / 100
        val sweepAngleDinamico = (percentualeFiltrata / 100f) * 360f

        // 1. Disegno sfondo comune
        canvas.drawArc(rettangoloDisegno, startAngleMezzanotte, 270f, false, pennelloSfondo)

        // 2. Disegno i punti della scala (pescati dalla lista locale di questa specifica istanza)
        for (punto in puntiScalaFissi) {
            canvas.drawCircle(punto.x, punto.y, 8f, paintTessere)
        }

        // 3. Disegno arco dinamico
        if (sweepAngleDinamico > 0) {
            canvas.drawArc(rettangoloDisegno, startAngleMezzanotte, sweepAngleDinamico, false, pennelloDinamico)
        }

        // 4. Spicchio rigido di chiusura
        val vecchioColoreSfondo = pennelloSfondo.color
        pennelloSfondo.color = Color.WHITE
        canvas.drawArc(rettangoloDisegno, startAngleNoveSera, 4f, false, pennelloSfondo)
        pennelloSfondo.color = vecchioColoreSfondo

        // 4. freccette dinamiche
        if (sweepAngleDinamico > 0 && velocitaFlusso != 0f) {
            // Incrementiamo l'offset in base alla velocità impostata
            offsetAnimazione += velocitaFlusso
            if (offsetAnimazione > sweepAngleDinamico) offsetAnimazione = 0f
            if (offsetAnimazione < 0f) offsetAnimazione = sweepAngleDinamico

            // Calcoliamo la posizione della pallina lungo l'arco dinamico
            val angoloPuntoGradi = startAngleMezzanotte + offsetAnimazione
            val angoloPuntoRadianti = Math.toRadians(angoloPuntoGradi.toDouble())

            val centroX = rettangoloDisegno.centerX()
            val centroY = rettangoloDisegno.centerY()
            val raggioMezzeria = rettangoloDisegno.width() / 2f // Esattamente SOPRA la linea colorata

            val pallinaX = centroX + (raggioMezzeria * Math.cos(angoloPuntoRadianti)).toFloat()
            val pallinaY = centroY + (raggioMezzeria * Math.sin(angoloPuntoRadianti)).toFloat()

            // Disegniamo una pallina bianca brillante (effetto gemma di luce)
            val paintPallinaFlusso = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                style = Paint.Style.FILL
                setShadowLayer(10f, 0f, 0f, Color.WHITE) // Effetto bagliore (neon)
            }
            canvas.drawCircle(pallinaX, pallinaY, (pennelloDinamico.strokeWidth / 2f) + 2f, paintPallinaFlusso)

            // Forziamo il refresh continuo a 60 FPS solo se il flusso è attivo
            postInvalidateOnAnimation()
        }
    }
    fun aggiornaStato(nuovaPercentuale: Int, coloreRisolto: Int? = null, spessoreSpina: Float? = null, velocita: Float = 0f) {
        this.percentuale = nuovaPercentuale.coerceIn(0, 100)
        this.velocitaFlusso = velocita // L'unica riga nuova!

        coloreRisolto?.let {
            pennelloDinamico.color = it
        }

        spessoreSpina?.let {
            pennelloDinamico.strokeWidth = it
            pennelloSfondo.strokeWidth = it
        }

        postInvalidate()
    }
    fun determinaRaggioPallina(flussoAttuale: Float, flussoMassimoGlobale: Float): Float {
        val absFlusso = Math.abs(flussoAttuale)
        val absMax = Math.abs(flussoMassimoGlobale)

        if (absFlusso <= 10f) return 0f // Nulla al di sotto dei 10W

        return if (absMax <= 100f) {
            // --- CASO SOTTO I 100W ---
            if (absFlusso == absMax) {
                12f // Dimensione Media (es. raggio 12) per il canale più intenso
            } else {
                when {
                    absFlusso > 70f -> 12f // Media
                    absFlusso > 10f -> 6f  // Minima (es. raggio 6)
                    else -> 0f
                }
            }
        } else {
            // --- CASO SOPRA I 100W ---
            val percentualeSulMassimo = (absFlusso / absMax) * 100f
            when {
                percentualeSulMassimo > 70f -> 18f // Massima (es. raggio 18)
                percentualeSulMassimo > 30f -> 12f // Media
                else -> 6f                         // Piccola
            }
        }
    }
}

// Unica classe di supporto esterna ammessa
data class PuntoScala(val x: Float, val y: Float)
