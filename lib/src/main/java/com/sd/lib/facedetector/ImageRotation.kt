package com.sd.lib.facedetector

import android.graphics.Matrix

/** 原始图片坐标与按直角顺时针旋转后的正立坐标之间的变换。 */
internal class ImageRotation(
  private val rawWidth: Int,
  private val rawHeight: Int,
  val degrees: Int,
) {
  init {
    require(rawWidth > 0 && rawHeight > 0) { "输入图片的宽高必须大于 0" }
    require(degrees == 0 || degrees == 90 || degrees == 180 || degrees == 270) {
      "rotationDegrees 必须为 0、90、180 或 270，当前值为 $degrees"
    }
  }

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
      else -> error("已在构造时校验旋转角度")
    }
    return Matrix().apply { setValues(values) }
  }

  fun mapUprightDetectionToRaw(detection: FaceDetection): FaceDetection? {
    val upright = detection.faceBox
    val raw = when (degrees) {
      0 -> upright
      90 -> FaceBox(
        left = upright.top,
        top = rawHeight - upright.right,
        right = upright.bottom,
        bottom = rawHeight - upright.left,
      )
      180 -> FaceBox(
        left = rawWidth - upright.right,
        top = rawHeight - upright.bottom,
        right = rawWidth - upright.left,
        bottom = rawHeight - upright.top,
      )
      270 -> FaceBox(
        left = rawWidth - upright.bottom,
        top = upright.left,
        right = rawWidth - upright.top,
        bottom = upright.right,
      )
      else -> error("已在构造时校验旋转角度")
    }.clippedTo(rawWidth, rawHeight)

    return if (raw.width > 0.0f && raw.height > 0.0f) {
      detection.copy(faceBox = raw)
    } else {
      null
    }
  }
}

private fun FaceBox.clippedTo(width: Int, height: Int): FaceBox = FaceBox(
  left = left.coerceIn(0.0f, width.toFloat()),
  top = top.coerceIn(0.0f, height.toFloat()),
  right = right.coerceIn(0.0f, width.toFloat()),
  bottom = bottom.coerceIn(0.0f, height.toFloat()),
)
