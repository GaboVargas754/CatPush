package com.catpush.game.sound

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.util.Collections
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

enum class EnemySoundType {
    Mouse,
    Fly,
}

class SoundManager(context: Context) : Closeable {
    private val soundPool = SoundPool.Builder()
        .setMaxStreams(4)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build(),
        )
        .build()

    private val readySoundIds = Collections.synchronizedSet(mutableSetOf<Int>())
    private val squashSoundIds: Map<EnemySoundType, Int>
    private val aliveSoundIds: Map<EnemySoundType, Int>
    private var aliveStreamId = 0

    init {
        soundPool.setOnLoadCompleteListener { _, sampleId, status ->
            if (status == 0) readySoundIds += sampleId
        }

        val soundsDir = File(context.cacheDir, "generated-sounds").apply { mkdirs() }
        squashSoundIds = mapOf(
            EnemySoundType.Mouse to loadGeneratedSound(
                file = File(soundsDir, "mouse-squash.wav"),
                bytes = { generateSquashWav(durationMillis = 130, baseFrequency = 180.0, noiseAmount = 0.48) },
            ),
            EnemySoundType.Fly to loadGeneratedSound(
                file = File(soundsDir, "fly-squash.wav"),
                bytes = { generateSquashWav(durationMillis = 90, baseFrequency = 620.0, noiseAmount = 0.35) },
            ),
        )
        aliveSoundIds = mapOf(
            EnemySoundType.Mouse to loadGeneratedSound(
                file = File(soundsDir, "mouse-alive-v2.wav"),
                bytes = ::generateMouseAliveWav,
            ),
            EnemySoundType.Fly to loadGeneratedSound(
                file = File(soundsDir, "fly-alive-v2.wav"),
                bytes = ::generateFlyAliveWav,
            ),
        )
    }

    fun playSquash(type: EnemySoundType, enabled: Boolean) {
        if (!enabled) return
        val soundId = squashSoundIds[type] ?: return
        if (soundId in readySoundIds) {
            soundPool.play(soundId, 1f, 1f, 1, 0, 1f)
        }
    }

    fun startAliveSound(type: EnemySoundType, enabled: Boolean) {
        stopAliveSound()
        if (!enabled) return

        val soundId = aliveSoundIds[type] ?: return
        if (soundId in readySoundIds) {
            val volume = if (type == EnemySoundType.Fly) 0.48f else 0.62f
            aliveStreamId = soundPool.play(soundId, volume, volume, 0, -1, 1f)
        }
    }

    fun stopAliveSound() {
        if (aliveStreamId != 0) {
            soundPool.stop(aliveStreamId)
            aliveStreamId = 0
        }
    }

    override fun close() {
        stopAliveSound()
        soundPool.release()
    }

    private fun loadGeneratedSound(
        file: File,
        bytes: () -> ByteArray,
    ): Int {
        if (!file.exists()) {
            file.writeBytes(bytes())
        }
        return soundPool.load(file.absolutePath, 1)
    }

    private fun generateSquashWav(
        durationMillis: Int,
        baseFrequency: Double,
        noiseAmount: Double,
    ): ByteArray {
        val sampleRate = 22_050
        val sampleCount = sampleRate * durationMillis / 1_000
        val pcm = ByteArrayOutputStream(sampleCount * 2)
        val random = Random(baseFrequency.toInt() + durationMillis)

        repeat(sampleCount) { index ->
            val progress = index.toDouble() / sampleCount.toDouble()
            val envelope = (1.0 - progress) * (1.0 - progress)
            val tone = sin(2.0 * PI * baseFrequency * index / sampleRate)
            val noise = random.nextDouble(-1.0, 1.0)
            val sample = ((tone * 0.55 + noise * noiseAmount) * envelope)
                .coerceIn(-1.0, 1.0)
            val value = (sample * Short.MAX_VALUE).toInt().toShort()
            pcm.write(value.toInt() and 0xFF)
            pcm.write((value.toInt() shr 8) and 0xFF)
        }

        val pcmBytes = pcm.toByteArray()
        return wavHeader(sampleRate, pcmBytes.size) + pcmBytes
    }

    private fun generateFlyAliveWav(): ByteArray {
        val sampleRate = 22_050
        val durationMillis = 2_000
        val sampleCount = sampleRate * durationMillis / 1_000
        val pcm = ByteArrayOutputStream(sampleCount * 2)
        val random = Random(2_026)
        var bodyPhase = 0.0
        var wingPhase = 0.0
        var shimmerPhase = 0.0
        var softNoise = 0.0
        var drift = 0.0

        repeat(sampleCount) { index ->
            val time = index.toDouble() / sampleRate.toDouble()
            val loopFade = loopFade(time, durationMillis / 1_000.0, fadeSeconds = 0.08)
            val envelope = maxOf(
                smoothPulse(time, start = 0.06, duration = 0.52),
                smoothPulse(time, start = 0.72, duration = 0.44),
                smoothPulse(time, start = 1.28, duration = 0.58),
            )
            val flutter = 0.62 + sin(2.0 * PI * 7.2 * time) * 0.12 + sin(2.0 * PI * 13.7 * time) * 0.08
            val amplitude = loopFade * (0.26 + envelope * 0.74) * flutter.coerceIn(0.35, 0.92)

            drift = drift * 0.998 + random.nextDouble(-0.018, 0.018)
            softNoise = softNoise * 0.96 + random.nextDouble(-1.0, 1.0) * 0.04
            val bodyFrequency = 185.0 + sin(2.0 * PI * 1.15 * time) * 18.0 + drift * 110.0
            val wingFrequency = bodyFrequency * 4.8 + sin(2.0 * PI * 3.4 * time) * 42.0
            val shimmerFrequency = bodyFrequency * 8.9 + sin(2.0 * PI * 5.7 * time) * 95.0

            bodyPhase += 2.0 * PI * bodyFrequency / sampleRate
            wingPhase += 2.0 * PI * wingFrequency / sampleRate
            shimmerPhase += 2.0 * PI * shimmerFrequency / sampleRate

            val sample = (
                sin(bodyPhase) * 0.26 +
                    sin(wingPhase) * 0.34 +
                    sin(shimmerPhase) * 0.1 +
                    softNoise * 0.3
                ) * amplitude * 0.58
            pcm.writeSample(sample.coerceIn(-1.0, 1.0))
        }

        val pcmBytes = pcm.toByteArray()
        return wavHeader(sampleRate, pcmBytes.size) + pcmBytes
    }

    private fun generateMouseAliveWav(): ByteArray {
        val sampleRate = 22_050
        val durationMillis = 2_000
        val sampleCount = sampleRate * durationMillis / 1_000
        val pcm = ByteArrayOutputStream(sampleCount * 2)
        val random = Random(1_903)
        var breathNoise = 0.0

        repeat(sampleCount) { index ->
            val time = index.toDouble() / sampleRate.toDouble()
            val loopFade = loopFade(time, durationMillis / 1_000.0, fadeSeconds = 0.05)
            breathNoise = breathNoise * 0.94 + random.nextDouble(-1.0, 1.0) * 0.06

            val envelope = maxOf(
                chirpShape(time, start = 0.13, duration = 0.28),
                chirpShape(time, start = 0.83, duration = 0.24),
                chirpShape(time, start = 1.42, duration = 0.31),
            )
            val sample = (
                naturalChirp(time, start = 0.13, duration = 0.28, lowFrequency = 900.0, highFrequency = 1_430.0, phaseOffset = 0.2) +
                    naturalChirp(time, start = 0.83, duration = 0.24, lowFrequency = 1_020.0, highFrequency = 1_610.0, phaseOffset = 1.1) +
                    naturalChirp(time, start = 1.42, duration = 0.31, lowFrequency = 820.0, highFrequency = 1_360.0, phaseOffset = 2.2) +
                    breathNoise * envelope * 0.12
                ) * loopFade
            pcm.writeSample(sample.coerceIn(-1.0, 1.0))
        }

        val pcmBytes = pcm.toByteArray()
        return wavHeader(sampleRate, pcmBytes.size) + pcmBytes
    }

    private fun smoothPulse(time: Double, start: Double, duration: Double): Double {
        if (time < start || time > start + duration) return 0.0
        val progress = (time - start) / duration
        return sin(PI * progress).coerceAtLeast(0.0)
    }

    private fun loopFade(time: Double, duration: Double, fadeSeconds: Double): Double =
        minOf(1.0, time / fadeSeconds, (duration - time) / fadeSeconds).coerceIn(0.0, 1.0)

    private fun chirpShape(time: Double, start: Double, duration: Double): Double {
        if (time < start || time > start + duration) return 0.0
        val progress = (time - start) / duration
        val attack = (progress / 0.18).coerceIn(0.0, 1.0)
        val release = ((1.0 - progress) / 0.82).coerceIn(0.0, 1.0)
        return sin(PI * progress).coerceAtLeast(0.0) * attack * release
    }

    private fun naturalChirp(
        time: Double,
        start: Double,
        duration: Double,
        lowFrequency: Double,
        highFrequency: Double,
        phaseOffset: Double,
    ): Double {
        if (time < start || time > start + duration) return 0.0
        val localTime = time - start
        val progress = localTime / duration
        val envelope = chirpShape(time, start, duration)
        val easedProgress = 1.0 - (1.0 - progress) * (1.0 - progress)
        val vibrato = sin(2.0 * PI * (22.0 + progress * 9.0) * localTime + phaseOffset) * 42.0
        val frequency = lowFrequency + (highFrequency - lowFrequency) * easedProgress + vibrato
        val tone = sin(2.0 * PI * frequency * localTime + phaseOffset)
        val nasal = sin(2.0 * PI * frequency * 2.24 * localTime + phaseOffset * 0.7) * 0.2
        val throat = sin(2.0 * PI * frequency * 0.52 * localTime + phaseOffset * 1.4) * 0.12
        return (tone * 0.62 + nasal + throat) * envelope * 0.72
    }

    private fun wavHeader(sampleRate: Int, dataSize: Int): ByteArray {
        val output = ByteArrayOutputStream(44)
        output.writeAscii("RIFF")
        output.writeIntLe(36 + dataSize)
        output.writeAscii("WAVE")
        output.writeAscii("fmt ")
        output.writeIntLe(16)
        output.writeShortLe(1)
        output.writeShortLe(1)
        output.writeIntLe(sampleRate)
        output.writeIntLe(sampleRate * 2)
        output.writeShortLe(2)
        output.writeShortLe(16)
        output.writeAscii("data")
        output.writeIntLe(dataSize)
        return output.toByteArray()
    }

    private fun ByteArrayOutputStream.writeAscii(value: String) {
        write(value.toByteArray(Charsets.US_ASCII))
    }

    private fun ByteArrayOutputStream.writeIntLe(value: Int) {
        write(value and 0xFF)
        write((value shr 8) and 0xFF)
        write((value shr 16) and 0xFF)
        write((value shr 24) and 0xFF)
    }

    private fun ByteArrayOutputStream.writeShortLe(value: Int) {
        write(value and 0xFF)
        write((value shr 8) and 0xFF)
    }

    private fun ByteArrayOutputStream.writeSample(sample: Double) {
        val value = (sample * Short.MAX_VALUE).toInt().toShort()
        write(value.toInt() and 0xFF)
        write((value.toInt() shr 8) and 0xFF)
    }
}
