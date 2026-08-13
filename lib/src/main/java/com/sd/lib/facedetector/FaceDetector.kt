package com.sd.lib.facedetector

import android.content.Context
import android.graphics.Bitmap
import android.graphics.RectF
import java.io.Closeable

/**
 * 检测位图中的人脸。
 *
 * [detect] 是阻塞操作。处理大图或摄像头帧时，应当在工作线程中调用。
 * 第一次调用 [detect] 时还会加载模型并初始化 LiteRT，耗时通常高于后续调用。
 * 实现类必须返回输入位图未旋转坐标系中的人脸框。
 */
interface FaceDetector : Closeable {
  /**
   * 返回在 [image] 中检测到的人脸，结果按置信度从高到低排列。
   *
   * 返回的人脸框会被裁剪到 `0..image.width` 和 `0..image.height` 范围内。
   */
  fun detect(image: Bitmap): List<FaceDetection>

  /**
   * 检测需要顺时针旋转 [rotationDegrees] 后才能正立显示的 [image]。
   *
   * [rotationDegrees] 必须为 0、90、180 或 270。返回的人脸框始终属于未旋转的原始
   * [image] 坐标系，因此可以直接交给使用原始相机帧坐标的预览变换。
   */
  fun detect(image: Bitmap, rotationDegrees: Int): List<FaceDetection>

  companion object {
    /**
     * 创建默认的 LiteRT 本地实现，检测过程不会访问网络。
     *
     * [minConfidence] 必须位于 `[0, 1]`，[maxFaces] 必须大于 0。
     */
    @JvmStatic
    @JvmOverloads
    fun create(
      context: Context,
      minConfidence: Float = 0.5f,
      maxFaces: Int = 1,
    ): FaceDetector = LiteRtFaceDetector(
      context = context,
      detectorOptions = FaceDetectorOptions(
        minConfidence = minConfidence,
        maxFaces = maxFaces,
      ),
    )
  }
}

/**
 * 检测到的人脸及模型对该结果的置信度。
 *
 * [faceBox] 使用原始输入位图的像素坐标，并已裁剪到位图范围内；`right` 和 `bottom`
 * 遵循 [RectF] 的边界约定。[faceBox] 属于当前结果，修改它不会影响检测器内部状态。
 */
data class FaceDetection(
  val faceBox: RectF,
  val confidence: Float,
)

/** 默认 LiteRT 人脸检测器的内部配置。 */
internal data class FaceDetectorOptions(
  val minConfidence: Float,
  val maxFaces: Int,
) {
  init {
    require(minConfidence in 0.0f..1.0f) {
      "minConfidence 必须位于 [0, 1]，当前值为 $minConfidence"
    }
    require(maxFaces > 0) { "maxFaces 必须大于 0，当前值为 $maxFaces" }
  }
}
