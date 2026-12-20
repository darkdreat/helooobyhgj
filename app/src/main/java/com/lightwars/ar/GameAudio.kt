package com.lightwars.ar

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool

/**
 * Short game-only sound effects. These sounds are played only from
 * the virtual game controls; they do not control or interact with a device.
 */
class GameAudio(context: Context) {
    private val soundPool: SoundPool
    private val reloadId: Int
    private val shotId: Int

    init {
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        soundPool = SoundPool.Builder()
            .setMaxStreams(3)
            .setAudioAttributes(attributes)
            .build()

        reloadId = loadAsset(context, "sfx/reload_click.mp3")
        shotId = loadAsset(context, "sfx/virtual_shot.mp3")
    }

    private fun loadAsset(context: Context, name: String): Int {
        return context.assets.openFd(name).use { descriptor ->
            soundPool.load(descriptor, 1)
        }
    }

    private val preferences = context.getSharedPreferences("lightwars_settings", Context.MODE_PRIVATE)

    private fun effectGain(base: Float): Float {
        val master = preferences.getFloat("master_volume", 0.8f).coerceIn(0f, 1f)
        val effects = preferences.getFloat("effects_volume", 0.85f).coerceIn(0f, 1f)
        return (base * master * effects).coerceIn(0f, 1f)
    }

    fun playReload() {
        val gain = effectGain(0.85f)
        soundPool.play(reloadId, gain, gain, 1, 0, 1f)
    }

    fun playVirtualShot() {
        val gain = effectGain(0.78f)
        soundPool.play(shotId, gain, gain, 2, 0, 1f)
    }

    fun release() {
        soundPool.release()
    }
}
