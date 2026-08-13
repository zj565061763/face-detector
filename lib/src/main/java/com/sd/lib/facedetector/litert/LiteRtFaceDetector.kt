package com.sd.lib.facedetector.litert

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import com.sd.lib.facedetector.BlazeFacePostProcessor
import com.sd.lib.facedetector.FaceDetection
import com.sd.lib.facedetector.FaceDetector
import com.sd.lib.facedetector.ImageRotation
import com.sd.lib.facedetector.NormalizedDetection
import kotlin.math.min

private const val INPUT_SIZE = LiteRtRuntime.INPUT_SIZE
private const val SUPPRESSION_THRESHOLD = 0.3f
private val FACE_BOX_AREA_COMPARATOR = compareByDescending<FaceDetection> { detection ->
  detection.faceBox.width() * detection.faceBox.height()
}.thenByDescending(FaceDetection::confidence)

/**
 * 默认的 [FaceDetector] 实现。
 *
 * 使用 LiteRT 运行内置的短距离 BlazeFace 模型，整个检测过程不会访问网络。
 */
internal class LiteRtFaceDetector(
  private val minConfidence: Float,
  private val maxFaces: Int,
) : FaceDetector {
  init {
    validateLiteRtFaceDetectorParameters(minConfidence, maxFaces)
  }

  private val inputBitmap = Bitmap.createBitmap(INPUT_SIZE, INPUT_SIZE, Bitmap.Config.ARGB_8888)
  private val inputCanvas = Canvas(inputBitmap)
  private val inputPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
  private val inputPixels = IntArray(INPUT_SIZE * INPUT_SIZE)
  private var runtime: LiteRtRuntime? = null

  @Volatile
  private var closed = false

  override fun init(context: Context) = synchronized(this) {
    check(!closed) { "FaceDetector 已关闭" }
    if (runtime == null) {
      runtime = LiteRtRuntime.create(context.applicationContext.assets)
    }
  }

  /**
   * 同步执行人脸检测。
   *
   * 支持从多个线程安全调用。由于一个 LiteRT 解释器同一时间只能执行一次推理，
   * 多个调用会按顺序执行。
   */
  override fun detect(image: Bitmap): List<FaceDetection> = detect(image, rotationDegrees = 0)

  override fun detect(image: Bitmap, rotationDegrees: Int): List<FaceDetection> = synchronized(this) {
    check(!closed) { "FaceDetector 已关闭" }
    val runtime = checkNotNull(runtime) { "FaceDetector 尚未初始化，请先调用 init(context)" }
    require(!image.isRecycled) { "输入图片不能是已回收的 Bitmap" }

    val rotation = ImageRotation(image.width, image.height, rotationDegrees)
    val transform = writeInput(image, rotation)
    val output = runtime.run(inputPixels)

    BlazeFacePostProcessor.process(
      rawBoxes = output.rawBoxes,
      rawScores = output.rawScores,
      minConfidence = minConfidence,
      suppressionThreshold = SUPPRESSION_THRESHOLD,
      maxFaces = maxFaces,
    ).mapNotNull { detection -> detection.toFaceDetection(transform, rotation) }
      .sortedWith(FACE_BOX_AREA_COMPARATOR)
  }

  override fun close() = synchronized(this) {
    if (!closed) {
      closed = true
      val runtimeToClose = runtime
      runtime = null
      try {
        runtimeToClose?.close()
      } finally {
        inputBitmap.recycle()
      }
    }
  }

  private fun writeInput(
    image: Bitmap,
    rotation: ImageRotation,
  ): LetterboxTransform {
    val softwareImage = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && image.config == Bitmap.Config.HARDWARE) {
      requireNotNull(image.copy(Bitmap.Config.ARGB_8888, false)) { "无法复制硬件 Bitmap 以执行人脸检测" }
    } else {
      image
    }

    try {
      val scale = min(INPUT_SIZE.toFloat() / rotation.uprightWidth, INPUT_SIZE.toFloat() / rotation.uprightHeight)
      val scaledWidth = rotation.uprightWidth * scale
      val scaledHeight = rotation.uprightHeight * scale
      val paddingX = (INPUT_SIZE - scaledWidth) / 2.0f
      val paddingY = (INPUT_SIZE - scaledHeight) / 2.0f

      inputBitmap.eraseColor(Color.BLACK)
      inputCanvas.drawBitmap(
        softwareImage,
        rotation.rawToUprightMatrix(scale, paddingX, paddingY),
        inputPaint,
      )
      inputBitmap.getPixels(inputPixels, 0, INPUT_SIZE, 0, 0, INPUT_SIZE, INPUT_SIZE)
      return LetterboxTransform(scale, paddingX, paddingY)
    } finally {
      if (softwareImage !== image) softwareImage.recycle()
    }
  }

  private fun NormalizedDetection.toFaceDetection(
    transform: LetterboxTransform,
    rotation: ImageRotation,
  ): FaceDetection? {
    val left = (this.left * INPUT_SIZE - transform.paddingX) / transform.scale
    val top = (this.top * INPUT_SIZE - transform.paddingY) / transform.scale
    val right = (this.right * INPUT_SIZE - transform.paddingX) / transform.scale
    val bottom = (this.bottom * INPUT_SIZE - transform.paddingY) / transform.scale
    return rotation.mapUprightDetectionToRaw(
      FaceDetection(
        faceBox = RectF(left, top, right, bottom),
        confidence = confidence,
      ),
    )
  }

  private data class LetterboxTransform(
    val scale: Float,
    val paddingX: Float,
    val paddingY: Float,
  )
}

internal fun validateLiteRtFaceDetectorParameters(
  minConfidence: Float,
  maxFaces: Int,
) {
  require(minConfidence in 0.0f..1.0f) {
    "minConfidence 必须位于 [0, 1]，当前值为 $minConfidence"
  }
  require(maxFaces > 0) { "maxFaces 必须大于 0，当前值为 $maxFaces" }
}
