import java.util.Properties
import java.io.FileInputStream
import org.gradle.kotlin.dsl.implementation

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// lettura di /local.properties in Kotlin DSL
val localProperties = Properties()
val localPropertiesFile = rootProject.file("local.properties")
if (localPropertiesFile.exists()) {
    localProperties.load(FileInputStream(localPropertiesFile))
}
// definizione della variabile inverterUrl con fallback esplicito
val inverterUrl = localProperties.getProperty("inverter.url") ?: "https://example.com/inverter/cloc3Inverter.php"

android {
		namespace = "net.dreams.cloc3Inverter"
    // Forziamo il compileSdk stabile (34 = Android 14) per non spaventare il Redmi Note 9
    compileSdk = 34 

    // abilitzione della generazione di BuildConfig (richiesto da AGP 8.0+) 
    buildFeatures {
        buildConfig = true
    }

    defaultConfig {
        applicationId = "net.dreams.cloc3Inverter"

        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Iniettiamo l'URL come costante in BuildConfig
        buildConfigField("String", "INVERTER_PHP_URL", "\"$inverterUrl\"")
    }
  
applicationVariants.all {
        val variant = this
        variant.outputs.all {
            val output = this as com.android.build.gradle.internal.api.BaseVariantOutputImpl
            
            // 1. Estraiamo il nome dal namespace
            val nomeProgetto = namespace?.substringAfterLast(".") ?: "app"
            val nomeFile = if (variant.buildType.name == "release") "$nomeProgetto.apk" else "$nomeProgetto-debug.apk"
            
            // 2. LASCIAMO IL PERCORSO STANDARD PER ANDROID STUDIO (Evita l'obbligo del Clean)
            output.outputFileName = nomeFile
            
            // 3. COPIAMO IL FILE NELLA RADICE USANDO I PERCORSI RELATIVI DI GRADLE
            // "project.projectDir" è la cartella "app/". "parentFile" è la radice del progetto.
            val cartellaRadice = project.projectDir.parentFile
            val destinazioneFinale = file("$cartellaRadice/$nomeFile")
            
            // Usiamo doLast: questa logica scatta SOLO a compilazione ultimata con successo
            variant.assembleProvider.get().doLast {
                // Prendiamo l'APK appena generato dalla sua cartella burocratica ufficiale
                val apkFresco = output.outputFile
                
                if (apkFresco != null && apkFresco.exists()) {
                    // Pialliamo il vecchio file nella radice senza pietà
                    if (destinazioneFinale.exists()) {
                        destinazioneFinale.delete()
                    }
                    // Copiamo il nuovo pacchetto nella radice
                    apkFresco.copyTo(destinazioneFinale, overwrite = true)
                }
            }
        }
    }

// BLOCCO FIRMA DIGITALE DINAMICA
signingConfigs {
        create("releaseConfig") {
            // Recuperiamo la cartella home in modo dinamico senza trucchi di percorso fisso
            val home = System.getProperty("user.home")
            val user = System.getProperty("user.name")

            // 1. Il file JKS delle chiavi
            storeFile = file("$home/androidKeys/helloworld.jks")
            keyAlias = "helloKey"

            // 2. FUNZIONE SPETTACOLARE: Leggiamo i file di password direttamente da Linux
            // Se i file esistono, Gradle ne legge il contenuto (senza spazi/a capo) al volo
            val passwordFile = file("$home/androidKeys/$user")
            if (passwordFile.exists()) {
                val pass = passwordFile.readText().trim()
                storePassword = pass
                keyPassword = pass
            } else {
                // Se per caso lanci Studio in un ambiente strano, non si pianta ma avvisa
                storePassword = ""
                keyPassword = ""
            }
        }
    }

    // Assocviamo la configurazione al blocco release (assicurati che sia unico!)
    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.getByName("releaseConfig")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }
    kotlinOptions {
        jvmTarget = "1.8"
    }
}

dependencies {
    implementation("androidx.constraintlayout:constraintlayout:2.2.1")
    // Dipendenze standard in chiaro, senza passare dall'oggetto "libs"
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.6.1")
    implementation("com.google.android.material:material:1.12.0")
    implementation ("androidx.constraintlayout:constraintlayout:2.2.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.7.3")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.1.5")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.5.1")
    implementation("androidx.activity:activity-ktx:1.9.0")
    implementation ("androidx.core:core-ktx:1.13.1")
}

