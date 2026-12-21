// Arquivo de build do PROJETO (raiz). Só declara as versões dos plugins;
// quem aplica os plugins é o app/build.gradle.kts.
plugins {
    id("com.android.application") version "8.13.0" apply false
    id("org.jetbrains.kotlin.android") version "2.2.20" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.20" apply false
}
