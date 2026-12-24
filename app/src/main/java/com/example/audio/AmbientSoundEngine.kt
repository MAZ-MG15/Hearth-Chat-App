package com.example.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

enum class AmbientScene(
    val id: String,
    val label: String,
    val subtitle: String,
    val rainLevel: Float,
    val hearthLevel: Float,
    val forestLevel: Float,
    val droneLevel: Float
) {
    RAIN(
        id = "rain",
        label = "Soft Rain",
        subtitle = "Warm raindrops on twilight glass",
        rainLevel = 0.72f,
        hearthLevel = 0.14f,
        forestLevel = 0.18f,
        droneLevel = 0.15f
    ),
    HEARTH(
        id = "hearth",
        label = "Warm Hearth",
        subtitle = "Cozy embers & gentle crackling oak",
        rainLevel = 0.18f,
        hearthLevel = 0.75f,
        forestLevel = 0.08f,
        droneLevel = 0.24f
    ),
    FOREST(
        id = "forest",
        label = "Misty Pines",
        subtitle = "Slow breeze through evergreen canopy",
        rainLevel = 0.12f,
        hearthLevel = 0.05f,
        forestLevel = 0.78f,
        droneLevel = 0.22f
    ),
    DRONE(
        id = "drone",
        label = "Calm Hum",
        subtitle = "Soothing low harmonic sanctuary tone",
        rainLevel = 0.15f,
        hearthLevel = 0.10f,
        forestLevel = 0.10f,
        droneLevel = 0.65f
    );

    companion object {
        fun fromId(raw: String?): AmbientScene =
            entries.firstOrNull { it.id == raw } ?: RAIN
    }
}

data class AmbientMixState(
    val playing: Boolean = false,
    val activeScene: AmbientScene = AmbientScene.RAIN,
    val rainVolume: Float = 0.72f,
    val hearthVolume: Float = 0.14f,
    val forestVolume: Float = 0.18f,
    val droneVolume: Float = 0.15f,
    val masterVolume: Float = 0.75f,
    val sleepTimerMinutes: Int? = null,
    val remainingSeconds: Int = 0
)

/**
 * Zero-permission procedural ambient soundscape synthesizer using AudioTrack.
 * Blends 4 comforting organic textures concurrently: Rain, Hearth Fire, Pine Breeze, and Warm Drone.
 */
class AmbientSoundEngine {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var synthJob: Job? = null
    private var timerJob: Job? = null

    private val _state = MutableStateFlow(AmbientMixState())
    val state: StateFlow<AmbientMixState> = _state.asStateFlow()

    fun togglePlay() {
        val next = !_state.value.playing
        _state.update { it.copy(playing = next) }
        if (next) startSynth() else stopSynth()
    }

    fun applyScene(scene: AmbientScene, autoPlay: Boolean = true) {
        _state.update {
            it.copy(
                activeScene = scene,
                rainVolume = scene.rainLevel,
                hearthVolume = scene.hearthLevel,
                forestVolume = scene.forestLevel,
                droneVolume = scene.droneLevel,
                playing = if (autoPlay) true else it.playing
            )
        }
        if (autoPlay && synthJob?.isActive != true) {
            startSynth()
        }
    }

    fun updateLayer(rain: Float? = null, hearth: Float? = null, forest: Float? = null, drone: Float? = null, master: Float? = null) {
        _state.update {
            it.copy(
                rainVolume = (rain ?: it.rainVolume).coerceIn(0f, 1f),
                hearthVolume = (hearth ?: it.hearthVolume).coerceIn(0f, 1f),
                forestVolume = (forest ?: it.forestVolume).coerceIn(0f, 1f),
                droneVolume = (drone ?: it.droneVolume).coerceIn(0f, 1f),
                masterVolume = (master ?: it.masterVolume).coerceIn(0f, 1f)
            )
        }
    }

    fun setSleepTimer(minutes: Int?) {
        timerJob?.cancel()
        if (minutes == null) {
            _state.update { it.copy(sleepTimerMinutes = null, remainingSeconds = 0) }
            return
        }
        _state.update { it.copy(sleepTimerMinutes = minutes, remainingSeconds = minutes * 60) }
        timerJob = scope.launch {
            while (isActive && _state.value.remainingSeconds > 0) {
                delay(1000L)
                _state.update { curr ->
                    val nextSec = (curr.remainingSeconds - 1).coerceAtLeast(0)
                    curr.copy(remainingSeconds = nextSec)
                }
            }
            if (_state.value.remainingSeconds == 0 && _state.value.sleepTimerMinutes != null) {
                _state.update { it.copy(playing = false, sleepTimerMinutes = null, remainingSeconds = 0) }
                stopSynth()
            }
        }
    }

    private fun startSynth() {
        synthJob?.cancel()
        synthJob = scope.launch {
            val sampleRate = 22050
            val bufferSamples = 2048
            val minBufBytes = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(bufferSamples * 2)

            val track = runCatching {
                AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(minBufBytes)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
            }.getOrNull() ?: return@launch

            val pcm = ShortArray(bufferSamples)
            val rng = Random(System.currentTimeMillis())

            // Filter states
            var rainLp1 = 0.0
            var rainLp2 = 0.0
            var brown = 0.0
            var windLp = 0.0
            var hearthRumble = 0.0
            var crackleEnv = 0.0
            var phase1 = 0.0
            var phase2 = 0.0
            var phase3 = 0.0
            var lfoPhase = 0.0
            var gainSmooth = 0.0

            try {
                track.play()
                while (isActive && _state.value.playing) {
                    val s = _state.value
                    val fadeScale = if (s.sleepTimerMinutes != null && s.remainingSeconds in 1..20) {
                        s.remainingSeconds / 20.0
                    } else {
                        1.0
                    }
                    val targetMaster = s.masterVolume.toDouble() * fadeScale

                    for (i in pcm.indices) {
                        gainSmooth += (targetMaster - gainSmooth) * 0.0008
                        val white = rng.nextDouble(-1.0, 1.0)

                        // 1. Soft Rain: double low-pass filtered noise with slow density modulation
                        lfoPhase += 2.0 * PI * 0.07 / sampleRate
                        val rainMod = 0.85 + 0.15 * sin(lfoPhase)
                        rainLp1 += 0.16 * (white - rainLp1)
                        rainLp2 += 0.08 * (rainLp1 - rainLp2)
                        val rainSample = rainLp2 * 1.45 * rainMod * s.rainVolume

                        // 2. Hearth Fire: deep brown rumble + delicate warm crackles
                        brown = (brown + 0.02 * white) / 1.02
                        hearthRumble += 0.03 * (brown * 3.8 - hearthRumble)
                        if (rng.nextInt(1200) == 0) {
                            crackleEnv = rng.nextDouble(0.25, 0.85)
                        }
                        crackleEnv *= 0.992
                        val crackle = white * crackleEnv * 0.42
                        val hearthSample = (hearthRumble * 1.2 + crackle) * s.hearthVolume

                        // 3. Misty Pines Breeze: slowly breathing bandpass texture
                        val windSweep = 0.015 + 0.012 * (0.5 + 0.5 * sin(lfoPhase * 0.55))
                        windLp += windSweep * (brown * 4.2 - windLp)
                        val forestSample = windLp * 1.55 * s.forestVolume

                        // 4. Warm Harmonic Drone: comforting 216Hz + 324Hz + faint 108Hz
                        phase1 += 2.0 * PI * 108.0 / sampleRate
                        phase2 += 2.0 * PI * 216.0 / sampleRate
                        phase3 += 2.0 * PI * 324.0 / sampleRate
                        if (phase1 > 2.0 * PI) phase1 -= 2.0 * PI
                        if (phase2 > 2.0 * PI) phase2 -= 2.0 * PI
                        if (phase3 > 2.0 * PI) phase3 -= 2.0 * PI
                        val breath = 0.82 + 0.18 * sin(lfoPhase * 0.8)
                        val droneSample = (sin(phase1) * 0.14 + sin(phase2) * 0.10 + sin(phase3) * 0.05) * breath * s.droneVolume

                        val mixed = (rainSample + hearthSample + forestSample + droneSample) * gainSmooth * 0.55
                        val clamped = mixed.coerceIn(-0.95, 0.95)
                        pcm[i] = (clamped * Short.MAX_VALUE).toInt().toShort()
                    }
                    track.write(pcm, 0, pcm.size)
                }
            } finally {
                runCatching {
                    track.pause()
                    track.flush()
                    track.release()
                }
            }
        }
    }

    private fun stopSynth() {
        synthJob?.cancel()
        synthJob = null
    }

    fun release() {
        timerJob?.cancel()
        stopSynth()
        _state.update { it.copy(playing = false) }
    }
}
