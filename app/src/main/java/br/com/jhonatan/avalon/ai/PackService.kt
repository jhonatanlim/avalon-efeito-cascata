package br.com.jhonatan.avalon.ai

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import br.com.jhonatan.avalon.data.VoiceSettings

/**
 * Mantém o download das falas vivo com a tela apagada ou com o app em segundo plano (serviço em primeiro plano, com
 * uma notificação que mostra o progresso e tem o botão PARAR). Quando o download acaba, o serviço se encerra.
 */
class PackService : Service() {

    private var lastNotifyAt = 0L
    private var lastKey = ""

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Download das falas da IA", NotificationManager.IMPORTANCE_LOW)
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // tem que entrar em primeiro plano logo; se o aparelho não deixar, o download segue mesmo assim enquanto o app estiver vivo
        try {
            val n = build("Preparando as falas da IA…", "", 0, 0)
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            } else {
                startForeground(NOTIF_ID, n)
            }
        } catch (e: Exception) {
            // sem notificação fixa
        }
        if (intent?.action == ACTION_STOP) {
            PackDownloader.cancel(true)
            stopSelf()
            return START_NOT_STICKY
        }
        val goal = intent?.getIntExtra(EXTRA_GOAL, 2) ?: 2
        PackDownloader.start(this, goal, onChange = { refresh() }, onEnd = { finishUp() })
        if (!PackDownloader.running) stopSelf()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        // se o sistema derrubar o serviço, o download para; a meta fica guardada e ele volta na próxima abertura do app
        if (PackDownloader.running) PackDownloader.cancel(false)
        super.onDestroy()
    }

    private fun refresh() {
        val st = PackDownloader.state
        val key = "${st.phase}/${st.ready}/${st.total}"
        val now = SystemClock.elapsedRealtime()
        // a contagem regressiva muda a cada segundo: só atualiza a notificação quando algo muda, ou a cada 5 s
        if (key == lastKey && now - lastNotifyAt < 5_000L) return
        lastKey = key
        lastNotifyAt = now
        val remaining = (st.total - st.ready).coerceAtLeast(0)
        val interval = VoiceSettings(this).intervalMs
        val title = "${st.ready} de ${st.total} falas prontas"
        val text = PackText.phase(st) + " · faltam " + PackText.eta(remaining, interval)
        try {
            getSystemService(NotificationManager::class.java).notify(NOTIF_ID, build(title, text, st.ready, st.total))
        } catch (e: Exception) {
            // notificação é só informativa
        }
    }

    private fun finishUp() {
        try {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } catch (e: Exception) {
            // já saiu
        }
        if (!PackDownloader.userStopped && PackDownloader.lastMessage.isNotBlank()) {
            try {
                val n = Notification.Builder(this, CHANNEL)
                    .setSmallIcon(android.R.drawable.stat_sys_download_done)
                    .setContentTitle("IA de bordo")
                    .setContentText(PackDownloader.lastMessage)
                    .setStyle(Notification.BigTextStyle().bigText(PackDownloader.lastMessage))
                    .setContentIntent(openApp())
                    .setAutoCancel(true)
                    .build()
                getSystemService(NotificationManager::class.java).notify(DONE_ID, n)
            } catch (e: Exception) {
                // sem permissão de notificação: tudo bem
            }
        }
        stopSelf()
    }

    private fun openApp(): PendingIntent? {
        val launch = packageManager.getLaunchIntentForPackage(packageName) ?: return null
        return PendingIntent.getActivity(this, 0, launch, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun build(title: String, text: String, ready: Int, total: Int): Notification {
        val stop = PendingIntent.getService(
            this, 1, Intent(this, PackService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val b = Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel), "PARAR", stop
                ).build()
            )
        openApp()?.let { b.setContentIntent(it) }
        if (total > 0) b.setProgress(total, ready.coerceIn(0, total), false) else b.setProgress(0, 0, true)
        return b.build()
    }

    companion object {
        const val EXTRA_GOAL = "goal"
        const val ACTION_STOP = "br.com.jhonatan.avalon.PACK_STOP"
        private const val CHANNEL = "avalon_falas"
        private const val NOTIF_ID = 4711
        private const val DONE_ID = 4712
    }
}

/** Liga e desliga o download das falas (pelo serviço em primeiro plano; se o aparelho recusar, direto no app). */
object PackControl {
    fun start(ctx: Context, goal: Int) {
        val app = ctx.applicationContext
        try {
            app.startForegroundService(Intent(app, PackService::class.java).putExtra(PackService.EXTRA_GOAL, goal))
        } catch (e: Exception) {
            PackDownloader.start(app, goal)
        }
    }

    fun stop(ctx: Context) {
        if (PackDownloader.running) PackDownloader.cancel(true) else VoiceSettings(ctx.applicationContext).packGoal = 0
    }
}
