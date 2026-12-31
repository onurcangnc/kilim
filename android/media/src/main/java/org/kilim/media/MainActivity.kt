package org.kilim.media

import android.app.Activity
import android.content.Intent
import android.graphics.SurfaceTexture
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Surface
import android.view.TextureView
import android.widget.LinearLayout
import dev.iyi.android.kilim.KilimHost
import dev.iyi.android.kilim.KilimNative
import dev.iyi.android.kilim.KilimView

class MainActivity : Activity(), KilimHost, TextureView.SurfaceTextureListener {
    private lateinit var view: KilimView
    private lateinit var video: TextureView
    private val handler = Handler(Looper.getMainLooper())
    private var player: MediaPlayer? = null
    private var surface: Surface? = null
    private var ready = false
    private var volume = .75f
    private var status = "Choose an audio or video file"

    private val update = object : Runnable {
        override fun run() {
            showState()
            if (ready && player?.isPlaying == true) handler.postDelayed(this, 2000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        view = KilimView(this)
        KilimNative.host = this
        video = TextureView(this).apply { surfaceTextureListener = this@MainActivity }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xff171a20.toInt())
            addView(video, LinearLayout.LayoutParams(-1, 0, 2f))
            addView(view, LinearLayout.LayoutParams(-1, 0, 3f))
        }
        setContentView(root)
    }

    // The host callback is made while İyi is on the stack: run platform work afterwards.
    override fun command(bytes: ByteArray) {
        val command = bytes.toString(Charsets.UTF_8)
        view.post {
            when {
                command == "open" -> chooseFile()
                command == "toggle" -> toggle()
                command.startsWith("seek|") -> seek(command.substringAfter('|').toIntOrNull())
                command.startsWith("volume|") -> changeVolume(command.substringAfter('|').toIntOrNull())
            }
        }
    }

    override fun ask(bytes: ByteArray): ByteArray = ByteArray(0)

    private fun chooseFile() {
        val picker = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("audio/*", "video/*"))
        }
        startActivityForResult(picker, 1)
    }

    @Deprecated("The platform document picker returns through this callback")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 1 && resultCode == RESULT_OK) data?.data?.let(::load)
    }

    private fun load(uri: Uri) {
        player?.release()
        player = null
        ready = false
        status = "Loading…"
        showState()
        val next = MediaPlayer()
        player = next
        try {
            next.setAudioAttributes(AudioAttributes.Builder().setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build())
            next.setDataSource(this, uri)
            next.setSurface(surface)
            next.setVolume(volume, volume)
            next.setOnPreparedListener {
                if (player !== it) return@setOnPreparedListener
                ready = true
                status = "Ready"
                showState()
            }
            next.setOnCompletionListener { status = "Finished"; showState() }
            next.setOnErrorListener { _, _, _ -> ready = false; status = "Could not play this file"; showState(); true }
            next.prepareAsync()
        } catch (_: Exception) {
            next.release()
            player = null
            status = "Could not open this file"
            showState()
        }
    }

    private fun toggle() {
        val p = player ?: return
        if (!ready) return
        if (p.isPlaying) { p.pause(); status = "Paused" } else { p.start(); status = "Playing" }
        handler.removeCallbacks(update)
        if (p.isPlaying) handler.postDelayed(update, 2000)
        showState()
    }

    private fun seek(value: Int?) {
        val p = player ?: return
        if (!ready || value == null) return
        p.seekTo((p.duration.toLong() * value.coerceIn(0, 1000) / 1000).toInt())
        showState()
    }

    private fun changeVolume(value: Int?) {
        if (value == null) return
        volume = value.coerceIn(0, 100) / 100f
        player?.setVolume(volume, volume)
    }

    // "state|<text>|<position 0..1000>|<1: playing>": the interface moves its meter only while something plays.
    private fun showState() {
        val p = player
        val playing = ready && p?.isPlaying == true
        val progress = if (ready && p != null && p.duration > 0) {
            (p.currentPosition.toLong() * 1000 / p.duration).coerceIn(0, 1000).toInt()
        } else 0
        view.postMessage("state|$status|$progress|${if (playing) 1 else 0}".toByteArray(Charsets.UTF_8))
    }

    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
        surface = Surface(texture)
        player?.setSurface(surface)
    }
    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) = Unit
    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit
    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
        player?.setSurface(null)
        surface?.release()
        surface = null
        return true
    }

    override fun onDestroy() {
        handler.removeCallbacks(update)
        player?.release()
        player = null
        surface?.release()
        surface = null
        if (KilimNative.host === this) KilimNative.host = null
        super.onDestroy()
    }
}
