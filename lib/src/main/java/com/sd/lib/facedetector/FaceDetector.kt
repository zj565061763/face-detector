package com.sd.lib.facedetector

import android.content.Context
import android.graphics.Bitmap
import android.graphics.RectF
import com.sd.lib.facedetector.litert.LiteRtFaceDetector

/**
 * 检测图像中的人脸。
 *
 * [init] 和 [detect] 都是阻塞操作，应当在工作线程中调用。检测前必须先调用 [init]；
 * 初始化失败时，[init] 会直接抛出底层异常，调用方可以明确处理或重试。
 * 同一实例支持从多个线程安全调用；[init]、[detect] 和 [close] 会按顺序执行。
 * [close] 会等待正在执行的初始化或检测完成后再释放资源。
 * 实现类必须返回原始输入图像未旋转坐标系中的人脸框。
 */
interface FaceDetector {
  /**
   * 初始化检测器所需的模型和运行时。
   *
   * 重复调用会复用已经创建的运行时。初始化失败后仍可再次调用；检测器关闭后不可调用。
   */
  fun init(context: Context)

  /**
   * 返回在 [image] 中检测到的人脸。候选数量超过最大返回数量时，先按置信度从高到低选择；
   * 入选结果再按 [FaceDetection.faceBox] 面积从大到小排列，面积相同时按置信度从高到低排列。
   *
   * 返回的人脸框会被裁剪到 `0..image.width` 和 `0..image.height` 范围内。
   */
  fun detect(image: Bitmap): List<FaceDetection>

  /**
   * 检测需要顺时针旋转 [rotationDegrees] 后才能正立显示的 [image]。
   *
   * [rotationDegrees] 必须为 0、90、180 或 270。返回的人脸框始终属于未旋转的原始 [image] 坐标系，
   * 因此可以直接交给使用原始相机帧坐标的预览变换。结果使用相同的先按置信度选择、再按人脸框面积排列的规则。
   */
  fun detect(image: Bitmap, rotationDegrees: Int): List<FaceDetection>

  /**
   * 检测需要顺时针旋转 [rotationDegrees] 后才能正立显示的 NV21 图像数据。
   *
   * [width] 和 [height] 是未旋转原始图像的尺寸，必须为正偶数；[nv21] 必须使用紧密排列的 Y 平面和 VU 平面，
   * 长度至少为 `width * height * 3 / 2`。额外的尾部字节会被忽略。
   * [rotationDegrees] 必须为 0、90、180 或 270。返回的人脸框始终属于未旋转的原始图像坐标系，
   * 结果使用相同的先按置信度选择、再按人脸框面积排列的规则。
   */
  fun detect(
    nv21: ByteArray,
    width: Int,
    height: Int,
    rotationDegrees: Int,
  ): List<FaceDetection>

  /** 关闭检测器并释放持有的资源。重复调用不会产生额外效果。 */
  fun close()

  companion object {
    /**
     * 创建默认的 LiteRT 本地实现，检测过程不会访问网络。
     *
     * [minConfidence] 必须位于 `[0, 1]`，[maxFaces] 必须大于 0。
     * [maxFaces] 是按置信度从高到低选择候选结果时的最大保留数量。
     */
    @JvmStatic
    @JvmOverloads
    fun create(
      minConfidence: Float = 0.5f,
      maxFaces: Int = 1,
    ): FaceDetector = LiteRtFaceDetector(
      minConfidence = minConfidence,
      maxFaces = maxFaces,
    )
  }
}

/**
 * 检测到的人脸及模型对该结果的置信度。
 *
 * [faceBox] 使用原始输入图像的像素坐标，并已裁剪到图像范围内；
 * `right` 和 `bottom` 遵循 [RectF] 的边界约定。[faceBox] 属于当前结果，修改它不会影响检测器内部状态。
 */
data class FaceDetection(
  val faceBox: RectF,
  val confidence: Float,
)
