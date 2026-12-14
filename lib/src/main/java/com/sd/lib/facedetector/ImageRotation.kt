package com.sd.lib.facedetector

import android.graphics.Matrix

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

  fun mapUprightToRaw(
    left: Float,
    top: Float,
    right: Float,
    bottom: Float,
    confidence: Float,
  ): RawDetection? {
    // 排除溢出产生的无穷大坐标，避免被 coerceIn 裁剪成全图框
    if (!left.isFinite() || !top.isFinite() || !right.isFinite() || !bottom.isFinite()) return null

    val rawLeft: Float
    val rawTop: Float
    val rawRight: Float
    val rawBottom: Float
    when (degrees) {
      0 -> {
        rawLeft = left
        rawTop = top
        rawRight = right
        rawBottom = bottom
      }
      90 -> {
        rawLeft = top
        rawTop = rawHeight - right
        rawRight = bottom
        rawBottom = rawHeight - left
      }
      180 -> {
        rawLeft = rawWidth - right
        rawTop = rawHeight - bottom
        rawRight = rawWidth - left
        rawBottom = rawHeight - top
      }
      270 -> {
        rawLeft = rawWidth - bottom
        rawTop = left
        rawRight = rawWidth - top
        rawBottom = right
      }
      else -> error("Rotation degrees were validated by the constructor")
    }

    val clampedLeft = rawLeft.coerceIn(0.0f, rawWidth.toFloat())
    val clampedTop = rawTop.coerceIn(0.0f, rawHeight.toFloat())
    val clampedRight = rawRight.coerceIn(0.0f, rawWidth.toFloat())
    val clampedBottom = rawBottom.coerceIn(0.0f, rawHeight.toFloat())
    if (clampedRight <= clampedLeft || clampedBottom <= clampedTop) return null

    return RawDetection(
      left = clampedLeft,
      top = clampedTop,
      right = clampedRight,
      bottom = clampedBottom,
      confidence = confidence,
    )
  }

  init {
    require(rawWidth > 0 && rawHeight > 0) { "Input image width and height must be greater than 0" }
    require(degrees == 0 || degrees == 90 || degrees == 180 || degrees == 270) {
      "rotationDegrees must be 0, 90, 180, or 270; received $degrees"
    }
  }
}

internal data class RawDetection(
  val left: Float,
  val top: Float,
  val right: Float,
  val bottom: Float,
  val confidence: Float,
)
