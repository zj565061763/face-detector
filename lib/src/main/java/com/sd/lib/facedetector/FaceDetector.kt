package com.sd.lib.facedetector

import android.content.Context
import android.graphics.Bitmap
import android.graphics.RectF
import com.sd.lib.facedetector.litert.LiteRtFaceDetector

/**
 * [init] 和 [detect] 为阻塞调用，应在工作线程执行，检测前必须先调用 [init]。
 * 同一实例支持多线程调用，[init]、[detect] 和 [release] 内部串行执行。
 */
interface FaceDetector {
  /** 初始化检测器；重复调用直接复用，失败后可重试，[release] 后不可调用 */
  fun init(context: Context)

  /**
   * 检测 [image] 中的人脸，结果位于未旋转的原始图像坐标系并按人脸框面积降序排列
   *
   * @param rotationDegrees [image] 顺时针旋转至正立所需的角度，仅支持 0、90、180、270
   */
  fun detect(image: Bitmap, rotationDegrees: Int): List<FaceDetection>

  /**
   * 检测 NV21 图像中的人脸，结果位于未旋转的原始图像坐标系并按人脸框面积降序排列
   *
   * @param nv21 紧密排列的 Y 与 VU 平面数据，长度至少为 `width * height * 3 / 2`
   * @param width 未旋转原始图像的宽度，必须为正偶数
   * @param height 未旋转原始图像的高度，必须为正偶数
   * @param rotationDegrees 图像顺时针旋转至正立所需的角度，仅支持 0、90、180、270
   */
  fun detect(
    nv21: ByteArray,
    width: Int,
    height: Int,
    rotationDegrees: Int,
  ): List<FaceDetection>

  /** 释放资源，重复调用无额外效果 */
  fun release()

  companion object {
    /**
     * 创建本地人脸检测器
     *
     * @param minConfidence 最低置信度，取值范围 `[0, 1]`
     * @param maxFaces 按置信度从高到低最多保留的人脸数，必须大于 0
     */
    @JvmStatic
    @JvmOverloads
    fun create(
      minConfidence: Float = 0.7f,
      maxFaces: Int = 1,
    ): FaceDetector {
      return LiteRtFaceDetector(
        minConfidence = minConfidence,
        maxFaces = maxFaces,
      )
    }
  }
}

/** 人脸检测结果，[faceBox] 为未旋转原始图像的像素坐标且已裁剪到图像范围内 */
data class FaceDetection(
  val faceBox: RectF,
  val confidence: Float,
)
