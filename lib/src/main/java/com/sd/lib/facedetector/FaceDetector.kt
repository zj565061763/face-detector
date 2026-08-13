package com.sd.lib.facedetector

import android.content.Context
import android.graphics.Bitmap
import java.io.Closeable

/**
 * 检测位图中的人脸。
 *
 * [detect] 是阻塞操作。处理大图或摄像头帧时，应当在工作线程中调用。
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
    /** 创建默认的 LiteRT 本地实现，检测过程不会访问网络。 */
    @JvmStatic
    @JvmOverloads
    fun create(
      context: Context,
      options: FaceDetectorOptions = FaceDetectorOptions(),
    ): FaceDetector = LiteRtFaceDetector(context, options)
  }
}

/** 检测到的人脸及模型对该结果的置信度。 */
data class FaceDetection(
  val faceBox: FaceBox,
  val confidence: Float,
)

/**
 * 相对于原始输入位图的轴对齐人脸框，单位为像素。
 *
 * 遵循 Android 矩形约定，[right] 和 [bottom] 表示不包含的右边界和下边界。
 */
data class FaceBox(
  val left: Float,
  val top: Float,
  val right: Float,
  val bottom: Float,
) {
  val width: Float
    get() = right - left

  val height: Float
    get() = bottom - top
}

/** 默认 LiteRT 人脸检测器的配置项。 */
data class FaceDetectorOptions @JvmOverloads constructor(
  val minConfidence: Float = 0.5f,
  val suppressionThreshold: Float = 0.3f,
  val maxFaces: Int = 1,
) {
  init {
    require(minConfidence in 0.0f..1.0f) {
      "minConfidence 必须位于 [0, 1]，当前值为 $minConfidence"
    }
    require(suppressionThreshold in 0.0f..1.0f) {
      "suppressionThreshold 必须位于 [0, 1]，当前值为 $suppressionThreshold"
    }
    require(maxFaces > 0) { "maxFaces 必须大于 0，当前值为 $maxFaces" }
  }
}
