// PhoneLinkService.kt

package com.mochyy.mochymusic.link.phone

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.mochyy.mochymusic.MainActivity
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.link.isTelevision
import dagger.hilt.android.AndroidEntryPoint
import timber.log.Timber
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

// keeps the phone reachable for its paired devices while mochy is closed, with a quiet notification saying so
@AndroidEntryPoint
class PhoneLinkService : Service() {
    @Inject
    lateinit var host: PhoneLinkHost

    // keeps the ongoing notification saying what's true now: which device is around, and whether a tv streams from here
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main)
    private var watching = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
        host.onBackgroundServiceStopped()
        super.onDestroy()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!host.shouldRunBackgroundService()) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            host.onBackgroundServiceStopped()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ActionStop || !host.shouldRunBackgroundService()) {
            // satisfy Android O+ startForegroundService contract in case of a toggle race, then immediately dismiss and stop
            if (intent != null && intent.action != ActionStop) {
                runCatching {
                    ServiceCompat.startForeground(
                        this,
                        NotificationId,
                        notification(),
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE else 0,
                    )
                }
            }
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        val started = runCatching {
            ServiceCompat.startForeground(
                this,
                NotificationId,
                notification(),
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE else 0,
            )
        }
        if (started.isFailure) {
            Timber.tag("Link").w(started.exceptionOrNull(), "couldn't stay in the background")
            stopSelf()
            return START_NOT_STICKY
        }
        host.refresh()
        watchState()
        // never silently respawn the whole app process and notification after the system kills it for ram
        return START_NOT_STICKY
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun watchState() {
        if (watching) return
        watching = true
        scope.launch {
            // posted again only when its words change so one swiped away on android 14 and up stays away instead of coming back every 30 seconds, and only tick while a device is actually live or streaming so an idle link does zero periodic wakeups
            combine(host.devices, host.live, host.lastStream) { _, live, streams ->
                live.isNotEmpty() || streams.isNotEmpty()
            }.distinctUntilChanged().flatMapLatest { hasActivity ->
                if (hasActivity) ticks() else flowOf(Unit)
            }.map { status() }
                .distinctUntilChanged()
                .collect { NotificationManagerCompat.from(this@PhoneLinkService).runCatching { notify(NotificationId, notification(it)) } }
        }
    }

    // a device that goes quiet drops back to "linked" without anything else changing, so check until it settles
    private fun ticks() = flow {
        emit(Unit)
        while (hasExpiringActivity()) {
            kotlinx.coroutines.delay(30_000)
            emit(Unit)
        }
    }

    private fun hasExpiringActivity(): Boolean {
        val now = System.currentTimeMillis()
        return host.liveDevices(now).isNotEmpty() ||
            host.lastStream.value.values.any { now - it < StreamingForMs }
    }

    // says what's really going on: streaming to a tv, a device around and in step, or only linked and waiting
    private fun status(): Pair<String, String> {
        val now = System.currentTimeMillis()
        val around = host.liveDevices(now)
        val streaming = around.filter { device -> host.lastStream.value[device.id]?.let { now - it < StreamingForMs } == true }
        val names = host.devices.value.joinToString { it.name }
        return when {
            streaming.isNotEmpty() -> getString(R.string.tv_link_status_streaming, streaming.joinToString { it.name }) to getString(R.string.tv_link_status_streaming_detail)
            around.isNotEmpty() -> getString(R.string.tv_link_status_connected, around.joinToString { it.name }) to
                getString(if (around.any { it.kind.isTv }) R.string.tv_link_status_connected_detail else R.string.devices_status_connected_detail)
            else -> getString(R.string.devices_notification_title) to getString(R.string.devices_notification_text, names)
        }
    }

    private fun notification(status: Pair<String, String> = status()): android.app.Notification {
        val manager = NotificationManagerCompat.from(this)
        manager.createNotificationChannel(
            NotificationChannelCompat.Builder(ChannelId, NotificationManagerCompat.IMPORTANCE_MIN)
                .setName(getString(R.string.tv_link_channel))
                .setShowBadge(false)
                .build(),
        )
        val (title, text) = status
        val open = android.app.PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).setAction(ActionOpenTvLink),
            android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, ChannelId)
            .setSmallIcon(R.drawable.mochy_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    companion object {
        private const val ChannelId = "tv_link"
        private const val NotificationId = 4_711
        private const val ActionStop = "com.mochyy.mochymusic.link.STOP"
        const val ActionOpenTvLink = "com.mochyy.mochymusic.action.TV_LINK"

        // a tv that fetched a song from here this recently counts as streaming
        private const val StreamingForMs = 3 * 60_000L

        // android 12+ refuses this from the background, the link then only runs while mochy itself is up
        fun start(context: Context) {
            if (context.isTelevision()) return
            if (!PhoneLinkHost.shouldStartInBackground(context)) return
            runCatching { ContextCompat.startForegroundService(context, Intent(context, PhoneLinkService::class.java)) }
                .onFailure { Timber.tag("Link").i("background link not started: ${it.message}") }
        }

        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context, PhoneLinkService::class.java)) }
        }
    }
}

// a phone that restarts comes back on for its devices without opening mochy first
class PhoneLinkBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        PhoneLinkService.start(context)
    }
}
