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

  private val _inputBitmap = Bitmap.createBitmap(INPUT_SIZE, INPUT_SIZE, Bitmap.Config.ARGB_8888)
  private val _inputCanvas = Canvas(_inputBitmap)
  private val _inputPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
  private val _inputPixels = IntArray(INPUT_SIZE * INPUT_SIZE)
  private var _runtime: LiteRtRuntime? = null

  @Volatile
  private var _closed = false

  override fun init(context: Context) = synchronized(this) {
    check(!_closed) { "FaceDetector 已关闭" }
    if (_runtime == null) {
      _runtime = LiteRtRuntime.create(context.applicationContext.assets)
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
    check(!_closed) { "FaceDetector 已关闭" }
    val runtime = checkNotNull(_runtime) { "FaceDetector 尚未初始化，请先调用 init(context)" }
    require(!image.isRecycled) { "输入图片不能是已回收的 Bitmap" }

    val rotation = ImageRotation(image.width, image.height, rotationDegrees)
    val transform = writeInput(image, rotation)
    val output = runtime.run(_inputPixels)

    BlazeFacePostProcessor.process(
      rawBoxes = output.rawBoxes,
      rawScores = output.rawScores,
      minConfidence = minConfidence,
      suppressionThreshold = SUPPRESSION_THRESHOLD,
      // 完全落在 Letterbox 有效图像区域外的框不得参与 NMS，否则可能抑制跨边界的有效框。
      candidateFilter = transform::overlapsContent,
    ).mapNotNull { detection -> detection.toFaceDetection(transform, rotation) }
      // 先过滤映射后无效的框，再从按置信度惰性产出的结果中选取最多 maxFaces 个。
      .take(maxFaces)
      .toList()
      // 入选结果只调整展示顺序。
      .sortedWith(FACE_BOX_AREA_COMPARATOR)
  }

  override fun close() = synchronized(this) {
    if (!_closed) {
      _closed = true
      val runtimeToClose = _runtime
      _runtime = null
      try {
        runtimeToClose?.close()
      } finally {
        _inputBitmap.recycle()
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

      _inputBitmap.eraseColor(Color.BLACK)
      _inputCanvas.drawBitmap(
        softwareImage,
        rotation.rawToUprightMatrix(scale, paddingX, paddingY),
        _inputPaint,
      )
      _inputBitmap.getPixels(_inputPixels, 0, INPUT_SIZE, 0, 0, INPUT_SIZE, INPUT_SIZE)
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
  }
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
