package com.sd.lib.facedetector

import android.graphics.Matrix
import android.graphics.RectF

/** 原始图像坐标与顺时针旋转后正立坐标的转换 */
internal class ImageRotation(
  private val rawWidth: Int,
  private val rawHeight: Int,
  val degrees: Int,
) {
  val uprightWidth: Int = if (degrees == 90 || degrees == 270) rawHeight else rawWidth
  val uprightHeight: Int = if (degrees == 90 || degrees == 270) rawWidth else rawHeight

  fun rawToUprightMatrix(
    scale: Float = 1.0f,
    offsetX: Float = 0.0f,
    offsetY: Float = 0.0f,
  ): Matrix {
    val width = rawWidth.toFloat()
    val height = rawHeight.toFloat()
    val values = when (degrees) {
      0 -> floatArrayOf(scale, 0.0f, offsetX, 0.0f, scale, offsetY, 0.0f, 0.0f, 1.0f)
      90 -> floatArrayOf(
        0.0f, -scale, offsetX + height * scale,
        scale, 0.0f, offsetY,
        0.0f, 0.0f, 1.0f,
      )
      180 -> floatArrayOf(
        -scale, 0.0f, offsetX + width * scale,
        0.0f, -scale, offsetY + height * scale,
        0.0f, 0.0f, 1.0f,
      )
      270 -> floatArrayOf(
        0.0f, scale, offsetX,
        -scale, 0.0f, offsetY + width * scale,
        0.0f, 0.0f, 1.0f,
      )
      else -> error("Rotation degrees were validated by the constructor")
    }
    return Matrix().apply { setValues(values) }
  }

  fun mapUprightDetectionToRaw(detection: FaceDetection): FaceDetection? {
    val upright = detection.faceBox
    // 排除溢出产生的无穷大坐标，避免被 coerceIn 裁剪成全图框
    if (!hasFiniteFaceBoxBounds(upright.left, upright.top, upright.right, upright.bottom)) return null

    val raw = when (degrees) {
      0 -> RectF(upright)
      90 -> RectF(
        upright.top,
        rawHeight - upright.right,
        upright.bottom,
        rawHeight - upright.left,
      )
      180 -> RectF(
        rawWidth - upright.right,
        rawHeight - upright.bottom,
        rawWidth - upright.left,
        rawHeight - upright.top,
      )
      270 -> RectF(
        rawWidth - upright.bottom,
        upright.left,
        rawWidth - upright.top,
        upright.right,
      )
      else -> error("Rotation degrees were validated by the constructor")
    }
    raw.left = raw.left.coerceIn(0.0f, rawWidth.toFloat())
    raw.top = raw.top.coerceIn(0.0f, rawHeight.toFloat())
    raw.right = raw.right.coerceIn(0.0f, rawWidth.toFloat())
    raw.bottom = raw.bottom.coerceIn(0.0f, rawHeight.toFloat())

    return if (raw.width() > 0.0f && raw.height() > 0.0f) {
      detection.copy(faceBox = raw)
    } else {
      null
    }
  }

  init {
    require(rawWidth > 0 && rawHeight > 0) { "Input image width and height must be greater than 0" }
    require(degrees == 0 || degrees == 90 || degrees == 180 || degrees == 270) {
      "rotationDegrees must be 0, 90, 180, or 270; received $degrees"
    }
  }
}

internal fun hasFiniteFaceBoxBounds(
  left: Float,
  top: Float,
  right: Float,
  bottom: Float,
): Boolean {
  return left.isFinite() && top.isFinite() && right.isFinite() && bottom.isFinite()
}
