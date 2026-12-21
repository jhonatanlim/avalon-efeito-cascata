package br.com.jhonatan.avalon.update

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONObject

/** Erro com mensagem já pronta para mostrar ao jogador. */
class UpdateException(message: String) : Exception(message)

/**
 * Atualização do jogo pelas Releases do GitHub.
 *
 * O GitHub Actions publica cada compilação como uma Release com a tag "build-N" e o arquivo .apk.
 * O número N é o mesmo versionCode do app instalado (ver app/build.gradle.kts), então "N maior que
 * o instalado" = existe versão nova. Tudo aqui é bloqueante: chame fora da thread principal.
 *
 * A consulta ao GitHub não exige login, mas só funciona se o repositório for PÚBLICO.
 */
class Updater(private val app: Application) {

    class Release(val build: Int, val url: String, val size: Long)

    /** Número da compilação instalada (versionCode). */
    fun installedBuild(): Int = try {
        val info = app.packageManager.getPackageInfo(app.packageName, 0)
        if (Build.VERSION.SDK_INT >= 28) info.longVersionCode.toInt()
        else @Suppress("DEPRECATION") info.versionCode
    } catch (e: Exception) {
        0
    }

    /** Nome da versão instalada, ex.: "1.0.5". */
    fun installedVersionName(): String = try {
        app.packageManager.getPackageInfo(app.packageName, 0).versionName ?: ""
    } catch (e: Exception) {
        ""
    }

    private fun open(address: String): HttpURLConnection {
        val conn = URL(address).openConnection() as HttpURLConnection
        conn.connectTimeout = 10_000
        conn.readTimeout = 20_000
        conn.instanceFollowRedirects = true
        conn.setRequestProperty("User-Agent", "AvalonEfeitoCascata")
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        return conn
    }

    /** Consulta a Release mais recente. */
    fun fetchLatest(): Release {
        val conn = open(LATEST_URL)
        try {
            val code = conn.responseCode
            if (code == 404) {
                throw UpdateException(
                    "Nenhuma versão publicada foi encontrada. " +
                        "O repositório do jogo precisa ser público para o celular poder consultar."
                )
            }
            if (code == 403 || code == 429) {
                throw UpdateException("O GitHub limitou as consultas. Tente de novo em alguns minutos.")
            }
            if (code !in 200..299) throw UpdateException("O GitHub respondeu com erro ($code).")

            val text = conn.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(text)
            val tag = json.optString("tag_name")
            val build = Regex("(\\d+)\\s*$").find(tag)?.groupValues?.get(1)?.toIntOrNull()
                ?: throw UpdateException("A versão publicada tem um nome que não entendi ($tag).")

            val assets = json.optJSONArray("assets")
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.getJSONObject(i)
                    val name = asset.optString("name")
                    val url = asset.optString("browser_download_url")
                    if (name.endsWith(".apk", ignoreCase = true) && url.startsWith(DOWNLOAD_PREFIX)) {
                        return Release(build, url, asset.optLong("size", 0L))
                    }
                }
            }
            throw UpdateException("A versão $build não tem um arquivo .apk para baixar.")
        } finally {
            conn.disconnect()
        }
    }

    /** Baixa o APK para a pasta de cache do app. [onProgress] recebe 0..100 (ou -1 se desconhecido). */
    fun download(release: Release, onProgress: (Int) -> Unit): File {
        // Só aceita baixar do repositório do jogo no GitHub (https).
        if (!release.url.startsWith(DOWNLOAD_PREFIX)) throw UpdateException("Endereço de download não confiável.")

        val dir = File(app.cacheDir, "update")
        dir.mkdirs()
        dir.listFiles()?.forEach { it.delete() }
        val part = File(dir, "avalon-update.part")
        val apk = File(dir, "avalon-update.apk")

        val conn = open(release.url)
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw UpdateException("Não consegui baixar o arquivo (erro $code).")
            val total = if (conn.contentLengthLong > 0) conn.contentLengthLong else release.size
            onProgress(if (total > 0) 0 else -1)
            conn.inputStream.use { input ->
                part.outputStream().use { output ->
                    val buffer = ByteArray(32 * 1024)
                    var done = 0L
                    var lastPercent = -2
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        output.write(buffer, 0, n)
                        done += n
                        if (total > 0) {
                            val percent = (done * 100 / total).toInt().coerceIn(0, 100)
                            if (percent != lastPercent) {
                                lastPercent = percent
                                onProgress(percent)
                            }
                        }
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
        if (part.length() < MIN_APK_BYTES) {
            part.delete()
            throw UpdateException("O arquivo baixado veio incompleto. Tente de novo.")
        }
        if (!part.renameTo(apk)) throw UpdateException("Não consegui salvar o arquivo baixado.")
        return apk
    }

    /** O Android só deixa um app instalar outros se o jogador permitir (Android 8+). */
    fun canInstall(): Boolean = app.packageManager.canRequestPackageInstalls()

    /** Tela do Android onde o jogador permite que o Avalon instale apps. */
    fun permissionIntent(): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${app.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** Abre o instalador do Android com o APK baixado. */
    fun installIntent(apk: File): Intent {
        val uri = FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", apk)
        return Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    companion object {
        const val OWNER = "jhonatanlim"
        const val REPO = "avalon-efeito-cascata"
        private const val LATEST_URL = "https://api.github.com/repos/$OWNER/$REPO/releases/latest"
        private const val DOWNLOAD_PREFIX = "https://github.com/$OWNER/$REPO/releases/download/"
        private const val MIN_APK_BYTES = 200_000L
    }
}
