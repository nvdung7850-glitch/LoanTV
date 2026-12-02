package com.example.sheetplayer

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.ui.PlayerView
import java.net.HttpURLConnection
import java.net.URL

@androidx.annotation.OptIn(UnstableApi::class)
class PlayerActivity : AppCompatActivity() {

    private var player: ExoPlayer? = null
    private val handler = Handler(Looper.getMainLooper())
    private var retries = 0
    private val maxRetries = 10

    private val ua = "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 " +
        "(KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) // không cho TV tắt màn hình khi xem
        val view = PlayerView(this)
        setContentView(view)
        title = intent.getStringExtra("title")

        val url = intent.getStringExtra("url") ?: return
        Thread {
            val mime = sniff(url)
            runOnUiThread { if (!isFinishing) start(view, url, mime) }
        }.start()
    }

    /** Đoán định dạng theo đuôi; đuôi lạ thì đọc vài KB đầu của link. */
    private fun sniff(url: String): String? {
        val path = url.lowercase().substringBefore("?")
        when {
            path.endsWith(".m3u8") -> return MimeTypes.APPLICATION_M3U8
            path.endsWith(".mpd") -> return MimeTypes.APPLICATION_MPD
            path.endsWith(".mp4") || path.endsWith(".flv") ||
                path.endsWith(".mp3") || path.endsWith(".ts") -> return null
        }
        return try {
            val c = URL(url).openConnection() as HttpURLConnection
            c.setRequestProperty("User-Agent", ua)
            c.setRequestProperty("Range", "bytes=0-2047")
            c.connectTimeout = 10000
            c.readTimeout = 10000
            val type = (c.contentType ?: "").lowercase()
            val head = c.inputStream.use { s ->
                val b = ByteArray(2048)
                val n = s.read(b)
                if (n > 0) String(b, 0, n, Charsets.ISO_8859_1) else ""
            }
            when {
                head.trimStart().startsWith("#EXTM3U") || type.contains("mpegurl") ->
                    MimeTypes.APPLICATION_M3U8
                head.contains("<MPD") || type.contains("dash+xml") -> MimeTypes.APPLICATION_MPD
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun start(view: PlayerView, url: String, mime: String?) {
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(ua)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15000)
            .setReadTimeoutMs(20000)

        val p = ExoPlayer.Builder(this)
            .setMediaSourceFactory(
                DefaultMediaSourceFactory(http)
                    .setLoadErrorHandlingPolicy(DefaultLoadErrorHandlingPolicy(10))
            )
            .build()
        view.player = p

        val item = MediaItem.Builder().setUri(url).apply {
            if (mime != null) setMimeType(mime)
        }.build()
        p.setMediaItem(item)

        p.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_READY) retries = 0
            }

            override fun onPlayerError(error: PlaybackException) {
                if (retries < maxRetries) {
                    retries++
                    Toast.makeText(
                        this@PlayerActivity,
                        "Mất kết nối, đang thử lại ($retries/$maxRetries)…",
                        Toast.LENGTH_SHORT
                    ).show()
                    val pos = p.currentPosition
                    val live = p.isCurrentMediaItemLive
                    val wait = minOf(1000L * retries, 6000L) // 1s, 2s, 3s... tối đa 6s
                    handler.postDelayed({
                        if (isFinishing) return@postDelayed
                        // Nạp lại nguồn từ đầu: tải lại danh sách phát (playlist) mới nhất
                        // rồi tua về đúng chỗ đang xem
                        if (live) p.setMediaItem(item) else p.setMediaItem(item, pos)
                        p.prepare()
                        p.playWhenReady = true
                    }, wait)
                } else {
                    Toast.makeText(
                        this@PlayerActivity,
                        "Không phát được: ${error.errorCodeName}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        })
        p.prepare()
        p.playWhenReady = true
        player = p
    }

    override fun onStop() { super.onStop(); player?.pause() }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacksAndMessages(null)
        player?.release()
        player = null
    }
}
