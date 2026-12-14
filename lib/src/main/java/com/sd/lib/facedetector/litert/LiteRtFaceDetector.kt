package com.sd.lib.facedetector.litert

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import com.sd.lib.facedetector.BLAZE_FACE_INPUT_SIZE
import com.sd.lib.facedetector.BlazeFacePostProcessor
import com.sd.lib.facedetector.FaceDetection
import com.sd.lib.facedetector.FaceDetector
import com.sd.lib.facedetector.ImageRotation
import com.sd.lib.facedetector.NormalizedDetection
import com.sd.lib.facedetector.RawDetection
import kotlin.math.min

private const val INPUT_SIZE = BLAZE_FACE_INPUT_SIZE
private const val SUPPRESSION_THRESHOLD = 0.3f
private val RAW_DETECTION_AREA_COMPARATOR = compareByDescending<RawDetection> { detection ->
  (detection.right - detection.left) * (detection.bottom - detection.top)
}.thenByDescending(RawDetection::confidence)

internal class LiteRtFaceDetector(
  private val minConfidence: Float,
  private val maxFaces: Int,
) : FaceDetector {
  private val _inputPixels = IntArray(INPUT_SIZE * INPUT_SIZE)
  private var _bitmapBuffer: BitmapInputBuffer? = null

  private var _runtime: LiteRtRuntime? = null
  private var _released = false

  override fun init(context: Context) {
    synchronized(this) {
      check(!_released) { "FaceDetector is released" }
      if (_runtime == null) {
        _runtime = LiteRtRuntime.create(context)
      }
    }
  }

  override fun detect(image: Bitmap, rotationDegrees: Int): List<FaceDetection> {
    synchronized(this) {
      check(!_released) { "FaceDetector is released" }
      val runtime = checkNotNull(_runtime) { "FaceDetector is not initialized; call init(context) first" }
      require(!image.isRecycled) { "Input Bitmap must not be recycled" }

      val rotation = ImageRotation(image.width, image.height, rotationDegrees)
      val transform = writeInput(image, rotation)
      return runDetection(runtime, rotation, transform)
    }
  }

  override fun detect(
    nv21: ByteArray,
    width: Int,
    height: Int,
    rotationDegrees: Int,
  ): List<FaceDetection> {
    synchronized(this) {
      check(!_released) { "FaceDetector is released" }
      val runtime = checkNotNull(_runtime) { "FaceDetector is not initialized; call init(context) first" }

      val rotation = ImageRotation(width, height, rotationDegrees)
      val transform = writeNv21Input(nv21, width, height, rotation, _inputPixels)
      return runDetection(runtime, rotation, transform)
    }
  }

  override fun release() {
    synchronized(this) {
      if (_released) return
      _released = true
      val runtime = _runtime
      val bitmapBuffer = _bitmapBuffer
      _runtime = null
      _bitmapBuffer = null
      try {
        runtime?.close()
      } finally {
        bitmapBuffer?.release()
      }
    }
  }

  private fun runDetection(
    runtime: LiteRtRuntime,
    rotation: ImageRotation,
    transform: LetterboxTransform,
  ): List<FaceDetection> {
    val output = runtime.run(_inputPixels)
    val candidates = BlazeFacePostProcessor.process(
      rawBoxes = output.rawBoxes,
      rawScores = output.rawScores,
      minConfidence = minConfidence,
      suppressionThreshold = SUPPRESSION_THRESHOLD,
      // 排除黑边区域内的候选框，避免在 NMS 中抑制跨边界的有效框
      candidateFilter = transform::overlapsContent,
    )
    return selectRawDetections(
      candidates = candidates,
      transform = transform,
      rotation = rotation,
      maxFaces = maxFaces,
    ).map { detection ->
      FaceDetection(
        faceBox = RectF(detection.left, detection.top, detection.right, detection.bottom),
        confidence = detection.confidence,
      )
    }
  }

  private fun writeInput(
    image: Bitmap,
    rotation: ImageRotation,
  ): LetterboxTransform {
    val softwareImage = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && image.config == Bitmap.Config.HARDWARE) {
      requireNotNull(image.copy(Bitmap.Config.ARGB_8888, false)) { "Failed to copy hardware Bitmap for face detection" }
    } else {
      image
    }

    try {
      val buffer = _bitmapBuffer ?: BitmapInputBuffer().also { _bitmapBuffer = it }
      val transform = LetterboxTransform.create(rotation.uprightWidth, rotation.uprightHeight)

      buffer.bitmap.eraseColor(Color.BLACK)
      buffer.canvas.drawBitmap(
        softwareImage,
        rotation.rawToUprightMatrix(transform.scale, transform.paddingX, transform.paddingY),
        buffer.paint,
      )
      buffer.bitmap.getPixels(_inputPixels, 0, INPUT_SIZE, 0, 0, INPUT_SIZE, INPUT_SIZE)
      return transform
    } finally {
      if (softwareImage !== image) softwareImage.recycle()
    }
  }

  init {
    require(minConfidence in 0.0f..1.0f) { "minConfidence must be in [0, 1]; received $minConfidence" }
    require(maxFaces > 0) { "maxFaces must be greater than 0; received $maxFaces" }
  }
}

internal data class LetterboxTransform(
  val scale: Float,
  val paddingX: Float,
  val paddingY: Float,
) {
  fun overlapsContent(detection: NormalizedDetection): Boolean {
    val contentLeft = paddingX / INPUT_SIZE
    val contentTop = paddingY / INPUT_SIZE
    val contentRight = 1.0f - contentLeft
    val contentBottom = 1.0f - contentTop
    return detection.right > contentLeft &&
      detection.bottom > contentTop &&
      detection.left < contentRight &&
      detection.top < contentBottom
  }

  companion object {
    fun create(uprightWidth: Int, uprightHeight: Int): LetterboxTransform {
      val scale = min(INPUT_SIZE.toFloat() / uprightWidth, INPUT_SIZE.toFloat() / uprightHeight)
      return LetterboxTransform(
        scale = scale,
        paddingX = (INPUT_SIZE - uprightWidth * scale) / 2.0f,
        paddingY = (INPUT_SIZE - uprightHeight * scale) / 2.0f,
      )
    }
  }
}

private class BitmapInputBuffer {
  val bitmap: Bitmap = Bitmap.createBitmap(INPUT_SIZE, INPUT_SIZE, Bitmap.Config.ARGB_8888)
  val canvas: Canvas = Canvas(bitmap)
  val paint: Paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

  fun release() {
    bitmap.recycle()
  }
}

internal fun selectRawDetections(
  candidates: Sequence<NormalizedDetection>,
  transform: LetterboxTransform,
  rotation: ImageRotation,
  maxFaces: Int,
): List<RawDetection> {
  return candidates
    .mapNotNull { detection -> detection.toRawDetection(transform, rotation) }
    .take(maxFaces)
    .toList()
    .sortedWith(RAW_DETECTION_AREA_COMPARATOR)
}

/** 去除 Letterbox 边距与缩放，映射回未旋转的原始图像坐标 */
private fun NormalizedDetection.toRawDetection(
  transform: LetterboxTransform,
  rotation: ImageRotation,
): RawDetection? {
  val left = (this.left * INPUT_SIZE - transform.paddingX) / transform.scale
  val top = (this.top * INPUT_SIZE - transform.paddingY) / transform.scale
  val right = (this.right * INPUT_SIZE - transform.paddingX) / transform.scale
  val bottom = (this.bottom * INPUT_SIZE - transform.paddingY) / transform.scale
  return rotation.mapUprightToRaw(
    left = left,
    top = top,
    right = right,
    bottom = bottom,
    confidence = confidence,
  )
}
