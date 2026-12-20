package com.lightwars.ar

import android.content.Context
import android.graphics.PixelFormat
import android.view.Choreographer
import android.view.SurfaceView
import com.google.android.filament.View as FilamentView
import com.google.android.filament.android.UiHelper
import com.google.android.filament.utils.ModelViewer
import com.google.android.filament.utils.Utils
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Transparent Filament SurfaceView rendering the bundled GLB above the live CameraX preview. */
class FilamentGunView(context: Context) : SurfaceView(context), Choreographer.FrameCallback {
    companion object {
        // Native Filament kütüphanelerini yükler. Bu çağrı olmadan ModelViewer oluşturulurken uygulama çöker.
        init { Utils.init() }
    }

    private val viewer: ModelViewer
    private var alive = true
    private var animationIndex = 5 // Idle is the final animation in the supplied GLB.
    private var animationStart = 0L

    init {
        setZOrderOnTop(true)
        holder.setFormat(PixelFormat.TRANSLUCENT)
        val uiHelper = UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK).apply { isOpaque = false }
        viewer = ModelViewer(this, uiHelper = uiHelper)
        viewer.view.blendMode = FilamentView.BlendMode.TRANSLUCENT
        viewer.scene.skybox = null
        viewer.renderer.clearOptions = viewer.renderer.clearOptions.apply { clear = true }

        val bytes = context.assets.open("models/glock17.glb").use { it.readBytes() }
        // Filament doğrudan (direct) ve native sıralı buffer ister; ByteBuffer.wrap() bazı cihazlarda hata verir.
        val buffer = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder()).apply {
            put(bytes)
            rewind()
        }
        viewer.loadModelGlb(buffer)
        viewer.transformToUnitCube()
        placeInLowerRight()
        Choreographer.getInstance().postFrameCallback(this)
    }

    /** Silahı ekran merkezinden (nişangâh/iskelet) uzaklaştırıp sağ alta kaydırır. Cihazda ince ayar gerekebilir. */
    private fun placeInLowerRight() {
        val asset = viewer.asset ?: return
        val tm = viewer.engine.transformManager
        val instance = tm.getInstance(asset.root)
        val m = FloatArray(16)
        tm.getTransform(instance, m)
        m[12] += 0.40f // x: sağa
        m[13] -= 0.30f // y: aşağı
        tm.setTransform(instance, m)
    }

    fun play(name: String) {
        animationIndex = when (name) {
            "Reload" -> 0
            "Fire" -> 1
            "ReloadEmpty" -> 2
            "Holster" -> 3
            "Draw" -> 4
            else -> 5 // Idle
        }
        animationStart = 0L
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!alive) return
        Choreographer.getInstance().postFrameCallback(this)
        if (animationStart == 0L) animationStart = frameTimeNanos
        viewer.animator?.let { animator ->
            if (animationIndex in 0 until animator.animationCount) {
                val elapsed = (frameTimeNanos - animationStart) / 1_000_000_000f
                animator.applyAnimation(animationIndex, elapsed)
            }
            animator.updateBoneMatrices()
        }
        viewer.render(frameTimeNanos)
    }

    /** ModelViewer kaynaklarını view pencereden ayrılınca kendisi temizler; burada yalnızca kareleri durdururuz. */
    fun release() {
        alive = false
        Choreographer.getInstance().removeFrameCallback(this)
    }

    override fun onDetachedFromWindow() {
        release()
        super.onDetachedFromWindow()
    }
}
