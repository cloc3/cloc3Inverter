package net.dreams.cloc3Inverter

import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import android.graphics.Color
import android.view.View
import android.widget.Button
import android.widget.ImageButton
import android.widget.TextView
import androidx.activity.SystemBarStyle
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import java.text.SimpleDateFormat
import java.util.Locale
import android.content.Context
import android.content.res.Configuration
import android.view.ContextThemeWrapper

class MainActivity : AppCompatActivity() {

    private lateinit var bottoneOra: Button
    private lateinit var bottoneData: Button
    private lateinit var graphicsEngine: InverterGraphicsEngine
    private lateinit var dataManager: InverterDataManager

    // 1. Inserisci qui il metodo per bloccare lo zoom di sistema
    override fun attachBaseContext(newBase: Context) {
        val configuration = Configuration(newBase.resources.configuration)
        configuration.fontScale = 1.0f // Forza la scala dei font standard
        val context = newBase.createConfigurationContext(configuration)
        super.attachBaseContext(context)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        )
        WindowCompat.setDecorFitsSystemWindows(window, false)

        val mainLayout = findViewById<View>(R.id.main_layout)
        ViewCompat.setOnApplyWindowInsetsListener(mainLayout) { v, insets ->
            v.setPadding(0, 0, 0, 0)
            insets
        }

        val txtDebug = findViewById<TextView>(R.id.debug_sistema)
        val txtModoAnimazione = findViewById<TextView>(R.id.modoDiAnimazione)
        val btnEsci = findViewById<ImageButton>(R.id.btn_esci)
        bottoneOra = findViewById(R.id.btn_ora)
        bottoneData = findViewById(R.id.btn_data)

        val vistaPrincipale = findViewById<android.view.View>(android.R.id.content)

        // Ad ogni rotazione, rinascono agganciandosi alle nuove viste
        graphicsEngine = InverterGraphicsEngine(this, vistaPrincipale, txtDebug)
        dataManager = InverterDataManager(this, graphicsEngine, txtDebug)

        // Ripristino dello stato post-rotazione nativa
        if (savedInstanceState != null) {
            val oraSalvata = savedInstanceState.getString("SALVED_ORA", "")
            val dataSalvata = savedInstanceState.getString("SALVED_DATA", "")

            dataManager.stringaOraSelezionata = oraSalvata
            dataManager.stringaDataSelezionata = dataSalvata

            if (oraSalvata.isNotBlank() || dataSalvata.isNotBlank()) {
                txtModoAnimazione.text = "--- Storico ---"
                if (oraSalvata.isNotBlank()) bottoneOra.text = "Ora: ${oraSalvata.take(5)}"
                if (dataSalvata.isNotBlank()) bottoneData.text = "Data: $dataSalvata"

                dataManager.verificaEInviaStoricoPilota()
            } else {
                txtModoAnimazione.text = "--- Live ---"
                dataManager.avviaInLive()
            }
        } else {
            txtModoAnimazione.text = "--- Live ---"
            dataManager.avviaInLive()
        }

        btnEsci.setOnClickListener {
            finish()
        }

        bottoneOra.setOnClickListener {
            // Passiamo l'ora memorizzata nel dataManager come preselezione di partenza
            mostraOrologioNativo(this, dataManager.stringaOraSelezionata) { oraPost, oraVisualizzazione ->
                val oraPulita = if (oraPost.trim().length == 5) "${oraPost.trim()}:00" else oraPost.trim()
                dataManager.stringaOraSelezionata = oraPulita
                bottoneOra.text = oraVisualizzazione

                if (dataManager.stringaDataSelezionata.isBlank()) {
                    val oggiServer = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(java.util.Calendar.getInstance().time)
                    val oggiVisualizzazione = "Data: " + SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(java.util.Calendar.getInstance().time)
                    dataManager.stringaDataSelezionata = oggiServer
                    bottoneData.text = oggiVisualizzazione
                }
                dataManager.verificaEInviaStoricoPilota()
            }
        }

        bottoneData.setOnClickListener {
            // Passiamo la data memorizzata nel dataManager come preselezione di partenza
            mostraCalendarioNativo(this, dataManager.stringaDataSelezionata) { dataPost, dataVisualizzazione ->
                dataManager.stringaDataSelezionata = dataPost.trim()
                bottoneData.text = dataVisualizzazione

                if (dataManager.stringaOraSelezionata.isBlank()) {
                    dataManager.stringaOraSelezionata = "00:00:00"
                    bottoneOra.text = "Ora: 00:00"
                }
                dataManager.verificaEInviaStoricoPilota()
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (::dataManager.isInitialized) {
            outState.putString("SALVED_ORA", dataManager.stringaOraSelezionata)
            outState.putString("SALVED_DATA", dataManager.stringaDataSelezionata)
        }
    }

    fun ripristinaBottoniTesto() {
        runOnUiThread {
            bottoneData.text = "Scegli Data"
            bottoneOra.text = "Scegli Ora"
            val txtModoAnimazione = findViewById<TextView>(R.id.modoDiAnimazione)
            txtModoAnimazione.text = "-- Live --"
            txtModoAnimazione.setTextColor(Color.parseColor("#757575"))
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::graphicsEngine.isInitialized) graphicsEngine.fermaAnimazioni()
        if (::dataManager.isInitialized) dataManager.arrestaMotoriChirurgicamente()
    }
}
