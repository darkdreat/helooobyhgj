package com.lightwars.ar

import android.media.Image
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.pose.PoseDetection
import com.google.mlkit.vision.pose.defaults.PoseDetectorOptions
import com.google.mlkit.vision.pose.Pose
import com.google.mlkit.vision.pose.PoseLandmark
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.hypot

/** On-device pose estimation. Only landmark coordinates are used; camera frames never leave this phone. */
class PoseHitAnalyzer(
    private val onPose: (PoseSnapshot?) -> Unit
) : ImageAnalysis.Analyzer {
    private val busy = AtomicBoolean(false)
    private val detector = PoseDetection.getClient(
        PoseDetectorOptions.Builder()
            .setDetectorMode(PoseDetectorOptions.STREAM_MODE)
            .build()
    )

    @ExperimentalGetImage
    override fun analyze(proxy: ImageProxy) {
        val media: Image? = proxy.image
        if (media == null || !busy.compareAndSet(false, true)) {
            proxy.close()
            return
        }
        val rotation = proxy.imageInfo.rotationDegrees
        // Döndürülmüş (ML Kit'in koordinat verdiği) görüntü boyutları.
        val width = if (rotation % 180 == 0) proxy.width.toFloat() else proxy.height.toFloat()
        val height = if (rotation % 180 == 0) proxy.height.toFloat() else proxy.width.toFloat()
        try {
            val input = InputImage.fromMediaImage(media, rotation)
            detector.process(input)
                .addOnSuccessListener { pose -> onPose(snapshot(pose, width, height)) }
                .addOnFailureListener { onPose(null) }
                .addOnCompleteListener {
                    busy.set(false)
                    proxy.close()
                }
        } catch (e: Exception) {
            busy.set(false)
            proxy.close()
        }
    }

    private fun snapshot(pose: Pose, width: Float, height: Float): PoseSnapshot? {
        val points = pose.allPoseLandmarks
            .filter { it.inFrameLikelihood >= 0.55f }
            .associate { it.landmarkType to Point01(it.position.x / width.coerceAtLeast(1f), it.position.y / height.coerceAtLeast(1f)) }
        if (points.isEmpty()) return null
        return PoseSnapshot(points, width / height.coerceAtLeast(1f))
    }


    fun close() = detector.close()
}

data class Point01(val x: Float, val y: Float)
/** [aspect] = analiz karesinin (döndürülmüş) en/boy oranı; önizleme kırpmasına göre eşlemek için gerekir. */
data class PoseSnapshot(val points: Map<Int, Point01>, val aspect: Float = 1f) {
    /** Tests the fixed center reticle against pose-derived body zones. */
    fun regionAtCenter(): HitRegion? {
        val center = Point01(.5f, .5f)
        fun point(id: Int) = points[id]
        fun insideBox(ids: List<Int>, padX: Float, padY: Float): Boolean {
            val p = ids.mapNotNull(::point)
            if (p.size < 2) return false
            return center.x >= (p.minOf { it.x } - padX) && center.x <= (p.maxOf { it.x } + padX) &&
                center.y >= (p.minOf { it.y } - padY) && center.y <= (p.maxOf { it.y } + padY)
        }
        fun nearSegment(aId: Int, bId: Int, radius: Float): Boolean {
            val a = point(aId) ?: return false
            val b = point(bId) ?: return false
            val dx = b.x - a.x; val dy = b.y - a.y
            val length2 = dx * dx + dy * dy
            val t = if (length2 == 0f) 0f else (((center.x - a.x) * dx + (center.y - a.y) * dy) / length2).coerceIn(0f, 1f)
            val px = a.x + t * dx; val py = a.y + t * dy
            return hypot(center.x - px, center.y - py) <= radius
        }
        if (insideBox(listOf(PoseLandmark.NOSE, PoseLandmark.LEFT_EYE, PoseLandmark.RIGHT_EYE, PoseLandmark.LEFT_EAR, PoseLandmark.RIGHT_EAR), .055f, .065f)) return HitRegion.HEAD
        if (insideBox(listOf(PoseLandmark.LEFT_SHOULDER, PoseLandmark.RIGHT_SHOULDER, PoseLandmark.LEFT_HIP, PoseLandmark.RIGHT_HIP), .06f, .04f)) return HitRegion.TORSO
        if (nearSegment(PoseLandmark.LEFT_SHOULDER, PoseLandmark.LEFT_ELBOW, .045f) ||
            nearSegment(PoseLandmark.LEFT_ELBOW, PoseLandmark.LEFT_WRIST, .045f) ||
            nearSegment(PoseLandmark.RIGHT_SHOULDER, PoseLandmark.RIGHT_ELBOW, .045f) ||
            nearSegment(PoseLandmark.RIGHT_ELBOW, PoseLandmark.RIGHT_WRIST, .045f)) return HitRegion.ARM
        if (nearSegment(PoseLandmark.LEFT_HIP, PoseLandmark.LEFT_KNEE, .05f) ||
            nearSegment(PoseLandmark.LEFT_KNEE, PoseLandmark.LEFT_ANKLE, .05f) ||
            nearSegment(PoseLandmark.RIGHT_HIP, PoseLandmark.RIGHT_KNEE, .05f) ||
            nearSegment(PoseLandmark.RIGHT_KNEE, PoseLandmark.RIGHT_ANKLE, .05f)) return HitRegion.LEG
        return null
    }
}

enum class HitRegion(val damage: Int) { HEAD(40), TORSO(25), ARM(10), LEG(10) }
