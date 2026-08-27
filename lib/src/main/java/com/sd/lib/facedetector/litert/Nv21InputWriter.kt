package com.sd.lib.facedetector.litert

import com.sd.lib.facedetector.BLAZE_FACE_INPUT_SIZE
import com.sd.lib.facedetector.ImageRotation

/** 将紧密排列的 NV21 图像直接转换为模型需要的 RGB 输入像素。 */
internal fun writeNv21Input(
  nv21: ByteArray,
  rawWidth: Int,
  rawHeight: Int,
  rotation: ImageRotation,
  outputPixels: IntArray,
): LetterboxTransform {
  validateNv21Input(nv21, rawWidth, rawHeight)
  require(outputPixels.size == BLAZE_FACE_INPUT_SIZE * BLAZE_FACE_INPUT_SIZE) {
    "Expected ${BLAZE_FACE_INPUT_SIZE * BLAZE_FACE_INPUT_SIZE} output pixels, but received ${outputPixels.size}"
  }

  val transform = LetterboxTransform.create(rotation.uprightWidth, rotation.uprightHeight)
  outputPixels.fill(BLACK_RGB)
  val contentRight = transform.paddingX + rotation.uprightWidth * transform.scale
  val contentBottom = transform.paddingY + rotation.uprightHeight * transform.scale

  for (outputY in 0 until BLAZE_FACE_INPUT_SIZE) {
    val outputCenterY = outputY + 0.5f
    if (outputCenterY < transform.paddingY || outputCenterY >= contentBottom) continue
    val uprightY = ((outputCenterY - transform.paddingY) / transform.scale - 0.5f)
      .coerceIn(0.0f, rotation.uprightHeight - 1.0f)

    for (outputX in 0 until BLAZE_FACE_INPUT_SIZE) {
      val outputCenterX = outputX + 0.5f
      if (outputCenterX < transform.paddingX || outputCenterX >= contentRight) continue
      val uprightX = ((outputCenterX - transform.paddingX) / transform.scale - 0.5f)
        .coerceIn(0.0f, rotation.uprightWidth - 1.0f)
      val rawX: Float
      val rawY: Float
      when (rotation.degrees) {
        0 -> {
          rawX = uprightX
          rawY = uprightY
        }
        90 -> {
          rawX = uprightY
          rawY = rawHeight - 1.0f - uprightX
        }
        180 -> {
          rawX = rawWidth - 1.0f - uprightX
          rawY = rawHeight - 1.0f - uprightY
        }
        270 -> {
          rawX = rawWidth - 1.0f - uprightY
          rawY = uprightX
        }
        else -> error("Rotation degrees were validated by ImageRotation")
      }
      outputPixels[outputY * BLAZE_FACE_INPUT_SIZE + outputX] =
        sampleBilinear(nv21, rawWidth, rawHeight, rawX, rawY)
    }
  }
  return transform
}

private fun sampleBilinear(
  nv21: ByteArray,
  width: Int,
  height: Int,
  x: Float,
  y: Float,
): Int {
  val clampedX = x.coerceIn(0.0f, width - 1.0f)
  val clampedY = y.coerceIn(0.0f, height - 1.0f)
  val left = clampedX.toInt()
  val top = clampedY.toInt()
  val right = (left + 1).coerceAtMost(width - 1)
  val bottom = (top + 1).coerceAtMost(height - 1)
  val horizontalWeight = clampedX - left
  val verticalWeight = clampedY - top
  val topLeft = colorAt(nv21, width, height, left, top)
  val topRight = colorAt(nv21, width, height, right, top)
  val bottomLeft = colorAt(nv21, width, height, left, bottom)
  val bottomRight = colorAt(nv21, width, height, right, bottom)
  val red = interpolateChannel(topLeft, topRight, bottomLeft, bottomRight, 16, horizontalWeight, verticalWeight)
  val green = interpolateChannel(topLeft, topRight, bottomLeft, bottomRight, 8, horizontalWeight, verticalWeight)
  val blue = interpolateChannel(topLeft, topRight, bottomLeft, bottomRight, 0, horizontalWeight, verticalWeight)
  return BLACK_RGB or (red shl 16) or (green shl 8) or blue
}

private fun colorAt(nv21: ByteArray, width: Int, height: Int, x: Int, y: Int): Int {
  val yValue = nv21[y * width + x].toInt() and 0xff
  val uvIndex = width * height + (y shr 1) * width + (x and -2)
  val v = (nv21[uvIndex].toInt() and 0xff) - 128
  val u = (nv21[uvIndex + 1].toInt() and 0xff) - 128
  val luminance = (yValue - 16).coerceAtLeast(0)
  val red = ((298 * luminance + 409 * v + 128) shr 8).coerceIn(0, 255)
  val green = ((298 * luminance - 100 * u - 208 * v + 128) shr 8).coerceIn(0, 255)
  val blue = ((298 * luminance + 516 * u + 128) shr 8).coerceIn(0, 255)
  return BLACK_RGB or (red shl 16) or (green shl 8) or blue
}

private fun interpolateChannel(
  topLeft: Int,
  topRight: Int,
  bottomLeft: Int,
  bottomRight: Int,
  shift: Int,
  horizontalWeight: Float,
  verticalWeight: Float,
): Int {
  val topLeftValue = (topLeft shr shift) and 0xff
  val topRightValue = (topRight shr shift) and 0xff
  val bottomLeftValue = (bottomLeft shr shift) and 0xff
  val bottomRightValue = (bottomRight shr shift) and 0xff
  val topValue = topLeftValue + (topRightValue - topLeftValue) * horizontalWeight
  val bottomValue = bottomLeftValue + (bottomRightValue - bottomLeftValue) * horizontalWeight
  return (topValue + (bottomValue - topValue) * verticalWeight + 0.5f).toInt().coerceIn(0, 255)
}

internal fun validateNv21Input(nv21: ByteArray, width: Int, height: Int) {
  require(width > 0 && height > 0) { "NV21 image width and height must be greater than 0" }
  require(width % 2 == 0 && height % 2 == 0) { "NV21 image width and height must be even; received ${width}x$height" }
  val pixelCount = width.toLong() * height
  val minimumSize = pixelCount + pixelCount / 2
  require(minimumSize <= Int.MAX_VALUE && nv21.size.toLong() >= minimumSize) {
    "NV21 data is too short: ${width}x$height requires at least $minimumSize bytes, but received ${nv21.size} bytes"
  }
}

private const val BLACK_RGB = -0x1000000
