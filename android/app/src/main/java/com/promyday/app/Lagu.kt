package com.promyday.app

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.Handler
import android.os.Looper

/* The album's song while the phone's screen is shared with a TV. MediaPlayer may hand an MP3 straight to the phone's sound chip, and that sound never
   reaches the shared screen; here the app decodes the song itself and plays plain sound with audio focus, the way video apps do. */
class Lagu(private val c: Context, private val path: String, private val note: (String) -> Unit, private val bad: () -> Unit) {
    @Volatile private var over = false
    @Volatile private var on = true
    private val am = c.getSystemService(AudioManager::class.java)
    private val how = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build()
    private val main = Handler(Looper.getMainLooper())
    private val ask = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(how).setOnAudioFocusChangeListener({ f ->
        if (f == AudioManager.AUDIOFOCUS_LOSS || f == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) on = false else if (f == AudioManager.AUDIOFOCUS_GAIN) on = true }, main).build()

    fun start() { am.requestAudioFocus(ask); Thread({ run() }, "lagu").start() }
    fun play(p: Boolean) { if (p && !on) am.requestAudioFocus(ask); on = p }
    fun stop() { over = true; am.abandonAudioFocusRequest(ask) }

    private fun track(rate: Int, ch: Int): AudioTrack {
        val mask = if (ch == 1) AudioFormat.CHANNEL_OUT_MONO else AudioFormat.CHANNEL_OUT_STEREO
        val min = AudioTrack.getMinBufferSize(rate, mask, AudioFormat.ENCODING_PCM_16BIT).coerceAtLeast(4096)
        return AudioTrack.Builder().setAudioAttributes(how).setTransferMode(AudioTrack.MODE_STREAM).setBufferSizeInBytes(maxOf(min * 2, rate * ch / 2))
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(rate).setChannelMask(mask).build()).build().apply {
                am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull { it.type == AudioDeviceInfo.TYPE_REMOTE_SUBMIX }?.let { setPreferredDevice(it) }
                addOnRoutingChangedListener({ r -> note("lagu keluar ${r.routedDevice?.type} ${r.routedDevice?.productName}") }, main) } }

    private fun run() { var ex: MediaExtractor? = null; var co: MediaCodec? = null; var tr: AudioTrack? = null; var made = false
        try {
            val e = MediaExtractor().also { ex = it }; e.setDataSource(path)
            val n = (0 until e.trackCount).first { e.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/") }; e.selectTrack(n); val f = e.getTrackFormat(n)
            val d = MediaCodec.createDecoderByType(f.getString(MediaFormat.KEY_MIME)!!).also { co = it }; d.configure(f, null, null, 0); d.start()
            val i = MediaCodec.BufferInfo(); var fed = false; var got = 0L
            while (!over) {
                if (!on) { if (tr?.playState == AudioTrack.PLAYSTATE_PLAYING) tr?.pause(); Thread.sleep(80); continue }
                if (tr != null && tr?.playState != AudioTrack.PLAYSTATE_PLAYING) tr?.play()
                if (!fed) { val k = d.dequeueInputBuffer(5_000); if (k >= 0) { val z = e.readSampleData(d.getInputBuffer(k)!!, 0)
                    if (z < 0) { d.queueInputBuffer(k, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); fed = true } else { d.queueInputBuffer(k, 0, z, e.sampleTime, 0); e.advance() } } }
                val o = d.dequeueOutputBuffer(i, 10_000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { val q = d.outputFormat; val ch = q.getInteger(MediaFormat.KEY_CHANNEL_COUNT); check(ch in 1..2) { "saluran $ch" }
                    if (q.containsKey(MediaFormat.KEY_PCM_ENCODING)) check(q.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_16BIT) { "pcm" }
                    tr?.release(); tr = track(q.getInteger(MediaFormat.KEY_SAMPLE_RATE), ch).also { it.play() }; if (!made) { made = true; note("lagu main") } }
                if (o >= 0) { val b = d.getOutputBuffer(o); val t = tr
                    if (b != null && t != null && i.size > 0) { b.position(i.offset); b.limit(i.offset + i.size); got += i.size
                        while (b.hasRemaining() && !over) { if (!on) { if (t.playState == AudioTrack.PLAYSTATE_PLAYING) t.pause(); Thread.sleep(80); continue }
                            if (t.playState != AudioTrack.PLAYSTATE_PLAYING) t.play()
                            val w = t.write(b, b.remaining(), AudioTrack.WRITE_BLOCKING); check(w >= 0) { "tulis $w" } } }
                    d.releaseOutputBuffer(o, false)
                    if (i.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) { check(got > 0) { "kosong" }; got = 0; e.seekTo(0, MediaExtractor.SEEK_TO_CLOSEST_SYNC); d.flush(); fed = false } } }
        } catch (x: Exception) { note("lagu silap ${x.javaClass.simpleName} ${x.message?.take(40)}"); if (!over) { over = true; main.post(bad) } }
        finally { try { tr?.release() } catch (x: Exception) {}; try { co?.release() } catch (x: Exception) {}; try { ex?.release() } catch (x: Exception) {}; am.abandonAudioFocusRequest(ask) } }
}
