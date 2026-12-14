package com.sd.lib.facedetector.litert

import android.content.Context
import android.content.res.AssetManager
import com.sd.lib.facedetector.BLAZE_FACE_INPUT_SIZE
import com.sd.lib.facedetector.BLAZE_FACE_NUM_BOXES
import com.sd.lib.facedetector.BLAZE_FACE_NUM_COORDS
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter
import java.io.Closeable
import java.nio.ByteBuffer
import java.nio.ByteOrder

private const val MODEL_ASSET_PATH = "com/sd/lib/facedetector/face_detection_short_range.tflite"
private const val RGB_CHANNELS = 3
private const val FLOAT_BYTES = 4

internal class LiteRtRuntime private constructor(
  private val interpreter: Interpreter,
  private val inputBuffer: ByteBuffer,
  private val boxesBuffer: ByteBuffer,
  private val scoresBuffer: ByteBuffer,
  private val outputBuffers: Map<Int, Any>,
  private val output: LiteRtOutput,
) : Closeable {

  /** 执行模型推理，返回的 [LiteRtOutput] 会在下次调用时复用 */
  fun run(inputPixels: IntArray): LiteRtOutput {
    require(inputPixels.size == BLAZE_FACE_INPUT_SIZE * BLAZE_FACE_INPUT_SIZE) {
      "Expected ${BLAZE_FACE_INPUT_SIZE * BLAZE_FACE_INPUT_SIZE} input pixels, but received ${inputPixels.size}"
    }

    inputBuffer.rewind()
    for (pixel in inputPixels) {
      inputBuffer.putFloat(((pixel shr 16) and 0xff) / 127.5f - 1.0f)
      inputBuffer.putFloat(((pixel shr 8) and 0xff) / 127.5f - 1.0f)
      inputBuffer.putFloat((pixel and 0xff) / 127.5f - 1.0f)
    }
    inputBuffer.rewind()

    boxesBuffer.rewind()
    scoresBuffer.rewind()
    interpreter.runForMultipleInputsOutputs(arrayOf(inputBuffer), outputBuffers)

    boxesBuffer.rewind()
    boxesBuffer.asFloatBuffer().get(output.rawBoxes)
    scoresBuffer.rewind()
    scoresBuffer.asFloatBuffer().get(output.rawScores)
    return output
  }

  override fun close() {
    interpreter.close()
  }

  companion object {
    fun create(context: Context): LiteRtRuntime {
      val interpreterOptions = Interpreter.Options().apply {
        setNumThreads(1)
        setUseXNNPACK(true)
      }
      val interpreter = Interpreter(loadModel(context.assets), interpreterOptions)
      try {
        validateInput(interpreter)
        val boxesOutputIndex = findOutput(interpreter, intArrayOf(1, BLAZE_FACE_NUM_BOXES, BLAZE_FACE_NUM_COORDS))
        val scoresOutputIndex = findOutput(interpreter, intArrayOf(1, BLAZE_FACE_NUM_BOXES, 1))
        val inputBuffer = directBuffer(BLAZE_FACE_INPUT_SIZE * BLAZE_FACE_INPUT_SIZE * RGB_CHANNELS * FLOAT_BYTES)
        val boxesBuffer = directBuffer(BLAZE_FACE_NUM_BOXES * BLAZE_FACE_NUM_COORDS * FLOAT_BYTES)
        val scoresBuffer = directBuffer(BLAZE_FACE_NUM_BOXES * FLOAT_BYTES)
        return LiteRtRuntime(
          interpreter = interpreter,
          inputBuffer = inputBuffer,
          boxesBuffer = boxesBuffer,
          scoresBuffer = scoresBuffer,
          outputBuffers = hashMapOf(
            boxesOutputIndex to boxesBuffer,
            scoresOutputIndex to scoresBuffer,
          ),
          output = LiteRtOutput(
            rawBoxes = FloatArray(BLAZE_FACE_NUM_BOXES * BLAZE_FACE_NUM_COORDS),
            rawScores = FloatArray(BLAZE_FACE_NUM_BOXES),
          ),
        )
      } catch (throwable: Throwable) {
        interpreter.close()
        throw throwable
      }
    }
  }
}

internal class LiteRtOutput(
  val rawBoxes: FloatArray,
  val rawScores: FloatArray,
)

private fun loadModel(assets: AssetManager): ByteBuffer {
  val bytes = assets.open(MODEL_ASSET_PATH, AssetManager.ACCESS_BUFFER).use { it.readBytes() }
  return directBuffer(bytes.size).apply {
    put(bytes)
    rewind()
  }
}

private fun validateInput(interpreter: Interpreter) {
  val input = interpreter.getInputTensor(0)
  check(input.dataType() == DataType.FLOAT32) {
    "Unsupported BlazeFace input data type: ${input.dataType()}"
  }
  check(input.shape().contentEquals(intArrayOf(1, BLAZE_FACE_INPUT_SIZE, BLAZE_FACE_INPUT_SIZE, RGB_CHANNELS))) {
    "Unsupported BlazeFace input shape: ${input.shape().contentToString()}"
  }
}

private fun findOutput(interpreter: Interpreter, expectedShape: IntArray): Int {
  for (index in 0 until interpreter.outputTensorCount) {
    val tensor = interpreter.getOutputTensor(index)
    if (tensor.dataType() == DataType.FLOAT32 && tensor.shape().contentEquals(expectedShape)) {
      return index
    }
  }
  error("Bundled BlazeFace model is missing output tensor: ${expectedShape.contentToString()}")
}

private fun directBuffer(size: Int): ByteBuffer {
  return ByteBuffer.allocateDirect(size).order(ByteOrder.nativeOrder())
}
