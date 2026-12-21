import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Assinatura do APK release: crie o arquivo keystore.properties na raiz do
// projeto (modelo em keystore.properties.example). Sem ele, o release sai
// assinado com a chave de debug — instala no celular do mesmo jeito.
val keystorePropsFile = rootProject.file("keystore.properties")
val keystoreProps = Properties().apply {
    if (keystorePropsFile.exists()) keystorePropsFile.inputStream().use { load(it) }
}

// Número da compilação. O GitHub Actions passa -PbuildNumber=<nº da execução>, o mesmo número
// da tag "build-N" da Release. O botão de atualização do jogo compara esse número com o da
// Release mais recente. Compilando no Android Studio (sem o parâmetro) fica 1.
val buildNumber = (project.findProperty("buildNumber") as String?)?.toIntOrNull() ?: 1

android {
    namespace = "br.com.jhonatan.avalon"
    compileSdk = 36

    defaultConfig {
        applicationId = "br.com.jhonatan.avalon"
        minSdk = 26
        targetSdk = 36
        versionCode = buildNumber
        versionName = "1.0.$buildNumber"
    }

    signingConfigs {
        // Chave FIXA de assinatura (app/avalon-debug.keystore). Sem ela, cada compilação na nuvem
        // sairia com uma chave aleatória e o Android recusaria instalar uma versão por cima da outra.
        // É uma chave de uso pessoal (jogo instalado fora da Play Store).
        getByName("debug") {
            storeFile = file("avalon-debug.keystore")
            storePassword = "avalon-cascata"
            keyAlias = "avalon"
            keyPassword = "avalon-cascata"
        }
        if (keystorePropsFile.exists()) {
            create("release") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = if (keystorePropsFile.exists()) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    // O lint do release pode barrar a geração do APK por um aviso que não afeta o jogo.
    // Aqui ele não bloqueia o build (o relatório continua sendo gerado quando você roda ./gradlew lint).
    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.06.01")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.1")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
}
