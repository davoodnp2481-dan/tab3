package com.industrial.simulator.cabinet.teacher

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import java.io.File
import java.util.concurrent.Executors

/**
 * The teacher's own Persian neural voice (a Piper/VITS model run offline by sherpa-onnx). It does not use the phone's
 * text-to-speech at all, so it works on phones without a Persian TTS engine.
 *
 * Voice packs: a folder with model.onnx, tokens.txt and espeak-ng-data/. The pack shipped in the APK assets
 * (assets/teacher/voices/<name>) is copied once into the app's private folder; more packs can be placed there too.
 * The model is loaded lazily on the first sentence and freed in [release]. If anything fails, [speak] reports false and
 * TeacherVoice switches to the fallback engine.
 */
class NeuralVoiceSlot(
    private val context: Context,
    private val models: TeacherModelManager,
    private val voiceId: () -> String,
) : VoiceEngine {
    override val id = "neural"
    override val label = "صدای عصبی فارسی (آفلاین)"

    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "teacher-neural-voice").apply { isDaemon = true } }
    @Volatile private var installed = false
    @Volatile private var broken = false
    private val gen = java.util.concurrent.atomic.AtomicInteger()
    @Volatile private var track: AudioTrack? = null
    private var tts: OfflineTts? = null
    private var loadedPack: String? = null

    init { worker.execute { runCatching { installBundledPacks() }; installed = true } }

    private fun pack(): VoicePack? {
        val all = models.voices()
        return all.firstOrNull { it.id == voiceId() } ?: all.firstOrNull()
    }

    override fun isAvailable() = installed && !broken && pack() != null

    private fun installBundledPacks() {
        val am = context.assets
        for (name in am.list("teacher/voices").orEmpty()) {
            val src = "teacher/voices/$name"
            if (am.list(src).isNullOrEmpty()) continue            // a plain file such as the README
            val dst = File(models.voicesDir, name)
            if (File(dst, ".complete").isFile) continue
            if (am.list(src).orEmpty().none { it == "model.onnx" }) continue
            dst.deleteRecursively(); dst.mkdirs()
            copyAssetDir(src, dst)
            File(dst, ".complete").writeText("ok")
        }
    }

    private fun copyAssetDir(src: String, dst: File) {
        val am = context.assets
        val kids = am.list(src).orEmpty()
        if (kids.isEmpty()) {
            am.open(src).use { i -> dst.outputStream().use { o -> i.copyTo(o) } }
        } else {
            dst.mkdirs()
            kids.forEach { copyAssetDir("$src/$it", File(dst, it)) }
        }
    }

    private fun engine(p: VoicePack): OfflineTts {
        tts?.let { if (loadedPack == p.id) return it }
        tts?.release(); tts = null
        val vits = OfflineTtsVitsModelConfig(
            model = File(p.dir, "model.onnx").path,
            tokens = File(p.dir, "tokens.txt").path,
            dataDir = File(p.dir, "espeak-ng-data").path,
        )
        val cfg = OfflineTtsConfig(model = OfflineTtsModelConfig(vits = vits, numThreads = 2, debug = false, provider = "cpu"))
        return OfflineTts(assetManager = null, config = cfg).also { tts = it; loadedPack = p.id }
    }

    override fun speak(text: String, tone: Tone, rate: Float, volume: Float, done: (Boolean) -> Unit) {
        val p = pack()
        if (!isAvailable() || p == null) { done(false); return }
        val my = gen.incrementAndGet()
        val stopped = { gen.get() != my }
        worker.execute {
            var out: AudioTrack? = null
            try {
                val t = engine(p)
                val chunks = SpeechNormalizer.chunks(text)
                if (chunks.isEmpty()) { done(true); return@execute }
                val sr = t.sampleRate()
                val buf = maxOf(AudioTrack.getMinBufferSize(sr, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT), sr * 4 * 4)
                out = AudioTrack.Builder()
                    .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                    .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_FLOAT).setSampleRate(sr).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setBufferSizeInBytes(buf).setTransferMode(AudioTrack.MODE_STREAM).build()
                out.setVolume(volume.coerceIn(0f, 1f))
                track = out
                out.play()
                var frames = 0L
                val question = text.trimEnd().endsWith("؟")
                chunks.forEachIndexed { n, c ->
                    if (stopped()) return@execute
                    val (r, _) = SpeechNormalizer.prosody(tone, rate, n, question && n == chunks.size - 1)
                    val audio = t.generate(text = c.text, sid = 0, speed = r.coerceIn(0.6f, 1.6f))
                    val s = audio.samples
                    if (stopped()) return@execute
                    writeAll(out, s, stopped); frames += s.size
                    if (n < chunks.size - 1) {
                        val gap = FloatArray((sr * c.pauseMs / 1000).toInt())
                        writeAll(out, gap, stopped); frames += gap.size
                    }
                }
                // wait until the tail has really been played
                while (!stopped() && out.playbackHeadPosition < frames) Thread.sleep(25)
                if (!stopped()) done(true)
            } catch (e: Throwable) {
                broken = true
                if (!stopped()) done(false)
            } finally {
                runCatching { out?.stop() }; runCatching { out?.release() }
                if (track === out) track = null
            }
        }
    }

    private fun writeAll(t: AudioTrack, data: FloatArray, stopped: () -> Boolean) {
        var off = 0
        while (off < data.size && !stopped()) {
            val n = t.write(data, off, minOf(data.size - off, 8192), AudioTrack.WRITE_BLOCKING)
            if (n <= 0) break
            off += n
        }
    }

    override fun stop() { gen.incrementAndGet(); runCatching { track?.pause(); track?.flush() } }

    override fun release() {
        gen.incrementAndGet()
        worker.execute { runCatching { tts?.release() }; tts = null }
        worker.shutdown()
    }
}
