package com.sd.lib.facedetector

import android.content.Context
import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.min

private const val MODEL_ASSET_PATH = "com/sd/lib/facedetector/face_detection_short_range.tflite"
private const val INPUT_SIZE = 128
private const val RGB_CHANNELS = 3
private const val NUM_BOXES = 896
private const val NUM_COORDS = 16
private const val FLOAT_BYTES = 4

/**
 * 默认的 [FaceDetector] 实现。
 *
 * 使用 LiteRT 运行内置的短距离 BlazeFace 模型，整个检测过程不会访问网络。
 */
class LiteRtFaceDetector @JvmOverloads constructor(
  context: Context,
  private val detectorOptions: FaceDetectorOptions = FaceDetectorOptions(),
) : FaceDetector {
  private val inputBitmap: Bitmap
  private val inputCanvas: Canvas
  private val inputPaint: Paint
  private val inputPixels: IntArray
  private val runtime: LiteRtRuntime

  init {
    val bitmap = Bitmap.createBitmap(INPUT_SIZE, INPUT_SIZE, Bitmap.Config.ARGB_8888)
    try {
      inputBitmap = bitmap
      inputCanvas = Canvas(bitmap)
      inputPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
      inputPixels = IntArray(INPUT_SIZE * INPUT_SIZE)
      runtime = createRuntime(context.applicationContext.assets)
    } catch (throwable: Throwable) {
      // 构造失败时调用方拿不到实例，因此必须在这里释放已经创建的 Bitmap。
      bitmap.recycle()
      throw throwable
    }
  }

  @Volatile
  private var closed = false

  /**
   * 同步执行人脸检测。
   *
   * 支持从多个线程安全调用。由于一个 LiteRT 解释器同一时间只能执行一次推理，
   * 多个调用会按顺序执行。
   */
  override fun detect(image: Bitmap): List<FaceDetection> = synchronized(this) {
    check(!closed) { "FaceDetector 已关闭" }
    require(!image.isRecycled) { "输入图片不能是已回收的 Bitmap" }
    require(image.width > 0 && image.height > 0) { "输入图片的宽高必须大于 0" }

    val transform = writeInput(image)
    runtime.boxesBuffer.rewind()
    runtime.scoresBuffer.rewind()
    runtime.interpreter.runForMultipleInputsOutputs(
      arrayOf(runtime.inputBuffer),
      runtime.outputBuffers,
    )

    runtime.boxesBuffer.rewind()
    runtime.boxesBuffer.asFloatBuffer().get(runtime.rawBoxes)
    runtime.scoresBuffer.rewind()
    runtime.scoresBuffer.asFloatBuffer().get(runtime.rawScores)

    BlazeFacePostProcessor.process(
      rawBoxes = runtime.rawBoxes,
      rawScores = runtime.rawScores,
      minConfidence = detectorOptions.minConfidence,
      suppressionThreshold = detectorOptions.suppressionThreshold,
      maxFaces = detectorOptions.maxFaces,
    ).mapNotNull { detection -> detection.toFaceDetection(transform, image.width, image.height) }
  }

  override fun close() = synchronized(this) {
    if (!closed) {
      closed = true
      runtime.interpreter.close()
      inputBitmap.recycle()
    }
  }

  private fun writeInput(image: Bitmap): LetterboxTransform {
    val softwareImage = if (
      Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && image.config == Bitmap.Config.HARDWARE
    ) {
      requireNotNull(image.copy(Bitmap.Config.ARGB_8888, false)) {
        "无法复制硬件 Bitmap 以执行人脸检测"
      }
    } else {
      image
    }

    try {
      val scale = min(INPUT_SIZE.toFloat() / image.width, INPUT_SIZE.toFloat() / image.height)
      val scaledWidth = image.width * scale
      val scaledHeight = image.height * scale
      val paddingX = (INPUT_SIZE - scaledWidth) / 2.0f
      val paddingY = (INPUT_SIZE - scaledHeight) / 2.0f

      inputBitmap.eraseColor(Color.BLACK)
      inputCanvas.drawBitmap(
        softwareImage,
        null,
        RectF(paddingX, paddingY, paddingX + scaledWidth, paddingY + scaledHeight),
        inputPaint,
      )
      inputBitmap.getPixels(inputPixels, 0, INPUT_SIZE, 0, 0, INPUT_SIZE, INPUT_SIZE)

      runtime.inputBuffer.rewind()
      for (pixel in inputPixels) {
        runtime.inputBuffer.putFloat(((pixel shr 16) and 0xff) / 127.5f - 1.0f)
        runtime.inputBuffer.putFloat(((pixel shr 8) and 0xff) / 127.5f - 1.0f)
        runtime.inputBuffer.putFloat((pixel and 0xff) / 127.5f - 1.0f)
      }
      runtime.inputBuffer.rewind()
      return LetterboxTransform(scale, paddingX, paddingY)
    } finally {
      if (softwareImage !== image) softwareImage.recycle()
    }
  }

  private fun NormalizedDetection.toFaceDetection(
    transform: LetterboxTransform,
    imageWidth: Int,
    imageHeight: Int,
  ): FaceDetection? {
    val left = (this.left * INPUT_SIZE - transform.paddingX) / transform.scale
    val top = (this.top * INPUT_SIZE - transform.paddingY) / transform.scale
    val right = (this.right * INPUT_SIZE - transform.paddingX) / transform.scale
    val bottom = (this.bottom * INPUT_SIZE - transform.paddingY) / transform.scale
    val box = FaceBox(
      left = left.coerceIn(0.0f, imageWidth.toFloat()),
      top = top.coerceIn(0.0f, imageHeight.toFloat()),
      right = right.coerceIn(0.0f, imageWidth.toFloat()),
      bottom = bottom.coerceIn(0.0f, imageHeight.toFloat()),
    )
    return if (box.width > 0.0f && box.height > 0.0f) {
      FaceDetection(box, confidence)
    } else {
      null
    }
  }

  private fun createRuntime(assets: AssetManager): LiteRtRuntime {
    val interpreterOptions = Interpreter.Options().apply {
      setNumThreads(detectorOptions.numThreads)
      setUseXNNPACK(true)
    }
    val interpreter = Interpreter(loadModel(assets), interpreterOptions)
    try {
      validateInput(interpreter)
      val boxesOutputIndex = findOutput(interpreter, intArrayOf(1, NUM_BOXES, NUM_COORDS))
      val scoresOutputIndex = findOutput(interpreter, intArrayOf(1, NUM_BOXES, 1))
      val inputBuffer = directBuffer(INPUT_SIZE * INPUT_SIZE * RGB_CHANNELS * FLOAT_BYTES)
      val boxesBuffer = directBuffer(NUM_BOXES * NUM_COORDS * FLOAT_BYTES)
      val scoresBuffer = directBuffer(NUM_BOXES * FLOAT_BYTES)
      return LiteRtRuntime(
        interpreter = interpreter,
        inputBuffer = inputBuffer,
        boxesBuffer = boxesBuffer,
        scoresBuffer = scoresBuffer,
        outputBuffers = hashMapOf(
          boxesOutputIndex to boxesBuffer,
          scoresOutputIndex to scoresBuffer,
        ),
        rawBoxes = FloatArray(NUM_BOXES * NUM_COORDS),
        rawScores = FloatArray(NUM_BOXES),
      )
    } catch (throwable: Throwable) {
      interpreter.close()
      throw throwable
    }
  }

  private fun validateInput(interpreter: Interpreter) {
    val input = interpreter.getInputTensor(0)
    check(input.dataType() == DataType.FLOAT32) {
      "不支持的 BlazeFace 输入类型：${input.dataType()}"
    }
    check(input.shape().contentEquals(intArrayOf(1, INPUT_SIZE, INPUT_SIZE, RGB_CHANNELS))) {
      "不支持的 BlazeFace 输入形状：${input.shape().contentToString()}"
    }
  }

  private fun findOutput(interpreter: Interpreter, expectedShape: IntArray): Int {
    for (index in 0 until interpreter.outputTensorCount) {
      val tensor = interpreter.getOutputTensor(index)
      if (tensor.dataType() == DataType.FLOAT32 && tensor.shape().contentEquals(expectedShape)) {
        return index
      }
    }
    error("内置 BlazeFace 模型缺少输出张量：${expectedShape.contentToString()}")
  }

  private fun loadModel(assets: AssetManager): ByteBuffer {
    val bytes = assets.open(MODEL_ASSET_PATH, AssetManager.ACCESS_BUFFER).use { it.readBytes() }
    return directBuffer(bytes.size).apply {
      put(bytes)
      rewind()
    }
  }

  private fun directBuffer(size: Int): ByteBuffer =
    ByteBuffer.allocateDirect(size).order(ByteOrder.nativeOrder())

  private data class LetterboxTransform(
    val scale: Float,
    val paddingX: Float,
    val paddingY: Float,
  )

  private data class LiteRtRuntime(
    val interpreter: Interpreter,
    val inputBuffer: ByteBuffer,
    val boxesBuffer: ByteBuffer,
    val scoresBuffer: ByteBuffer,
    val outputBuffers: Map<Int, Any>,
    val rawBoxes: FloatArray,
    val rawScores: FloatArray,
  )

}
