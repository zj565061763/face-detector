package com.sd.demo.compose.facedetector

import android.content.Context
import android.content.ContextWrapper
import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import android.util.Base64
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.sd.lib.facedetector.FaceDetection
import com.sd.lib.facedetector.FaceDetector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class FaceDetectorInstrumentedTest {
  @Test
  fun init_createsRuntimeAndRepeatedInitReusesIt() {
    val context = InstrumentationRegistry.getInstrumentation().targetContext
    val detector = FaceDetector.create()
    val runtimeField = detector.javaClass.getDeclaredField("_runtime").apply { isAccessible = true }

    try {
      assertNull("create() 不应初始化 LiteRT", runtimeField.get(detector))
      detector.init(context)
      val firstRuntime = runtimeField.get(detector)
      assertNotNull("init() 应初始化 LiteRT", firstRuntime)

      detector.init(context)
      assertSame("重复 init() 应复用 LiteRT", firstRuntime, runtimeField.get(detector))
    } finally {
      detector.release()
    }
  }

  @Test
  fun init_usesProvidedContextWhenApplicationContextIsNull() {
    val baseContext = InstrumentationRegistry.getInstrumentation().targetContext
    val context = object : ContextWrapper(baseContext) {
      override fun getApplicationContext(): Context? {
        return null
      }
    }

    withFaceDetector { detector ->
      detector.init(context)
    }
  }

  @Test
  fun init_afterFailureCanRetryAndSucceed() {
    val context = InstrumentationRegistry.getInstrumentation().targetContext
    val failingContext = object : ContextWrapper(context) {
      override fun getAssets(): AssetManager {
        throw IllegalStateException("Simulated asset load failure")
      }
    }
    val bitmap = loadPortrait()

    try {
      withFaceDetector { detector ->
        val error = runCatching { detector.init(failingContext) }.exceptionOrNull()
        assertTrue(error is IllegalStateException)

        detector.init(context)
        assertFalse(detector.detect(bitmap, rotationDegrees = 0).isEmpty())
      }
    } finally {
      bitmap.recycle()
    }
  }

  @Test
  fun release_beforeInit_doesNotInitializeRuntime() {
    val detector = FaceDetector.create()
    val runtimeField = detector.javaClass.getDeclaredField("_runtime").apply { isAccessible = true }

    detector.release()

    assertNull(runtimeField.get(detector))
  }

  @Test
  fun detect_beforeInitThrows() {
    val bitmap = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)
    val detector = FaceDetector.create()

    try {
      val bitmapError = runCatching { detector.detect(bitmap, rotationDegrees = 0) }.exceptionOrNull()
      val nv21Error = runCatching {
        detector.detect(ByteArray(6), width = 2, height = 2, rotationDegrees = 0)
      }.exceptionOrNull()

      assertTrue(bitmapError is IllegalStateException)
      assertTrue(nv21Error is IllegalStateException)
    } finally {
      detector.release()
      bitmap.recycle()
    }
  }

  @Test
  fun detect_recycledBitmapThrows() {
    val context = InstrumentationRegistry.getInstrumentation().targetContext
    val bitmap = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888).apply { recycle() }

    withFaceDetector { detector ->
      detector.init(context)
      val error = runCatching { detector.detect(bitmap, rotationDegrees = 0) }.exceptionOrNull()
      assertTrue(error is IllegalArgumentException)
    }
  }

  @Test
  fun release_rejectsInitAndDetectCalls() {
    val context = InstrumentationRegistry.getInstrumentation().targetContext
    val bitmap = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)
    val detector = FaceDetector.create()

    try {
      detector.init(context)
      detector.release()

      assertReleased(runCatching { detector.init(context) }.exceptionOrNull())
      assertReleased(runCatching { detector.detect(bitmap, rotationDegrees = 0) }.exceptionOrNull())
      assertReleased(
        runCatching {
          detector.detect(ByteArray(6), width = 2, height = 2, rotationDegrees = 0)
        }.exceptionOrNull(),
      )
    } finally {
      detector.release()
      bitmap.recycle()
    }
  }

  @Test
  fun detect_knownPortraitReturnsExpectedRect() {
    val context = InstrumentationRegistry.getInstrumentation().targetContext
    val bitmap = loadPortrait()

    assertEquals(205, bitmap.width)
    assertEquals(256, bitmap.height)

    try {
      withFaceDetector(FaceDetector.create(minConfidence = 0.5f, maxFaces = 5)) { detector ->
        detector.init(context)
        val result = detector.detect(bitmap, rotationDegrees = 0)

        assertFalse("已知人脸图片应至少检测到一张人脸", result.isEmpty())
        assertSortedByFaceBoxArea(result)
        val box = result.first().faceBox
        assertEquals(70.75f, box.left, BOX_TOLERANCE)
        assertEquals(28.75f, box.top, BOX_TOLERANCE)
        assertEquals(129.25f, box.right, BOX_TOLERANCE)
        assertEquals(87.25f, box.bottom, BOX_TOLERANCE)
        assertTrue(result.first().confidence >= 0.5f)
      }
    } finally {
      bitmap.recycle()
    }
  }

  @Test
  fun detect_nv21PortraitMatchesBitmapDetection() {
    val context = InstrumentationRegistry.getInstrumentation().targetContext
    val bitmap = loadEvenPortrait()
    val nv21 = bitmap.toNv21()

    try {
      withFaceDetector(FaceDetector.create(minConfidence = 0.5f, maxFaces = 5)) { detector ->
        detector.init(context)
        val expected = detector.detect(bitmap, rotationDegrees = 0)
        val actual = detector.detect(nv21, bitmap.width, bitmap.height, rotationDegrees = 0)

        assertFalse("NV21 人脸图片应至少检测到一张人脸", actual.isEmpty())
        assertSortedByFaceBoxArea(actual)
        assertFaceDetectionEquals(expected.first(), actual.first(), NV21_BOX_TOLERANCE, NV21_CONFIDENCE_TOLERANCE)
      }
    } finally {
      bitmap.recycle()
    }
  }

  @Test
  @SdkSuppress(minSdkVersion = Build.VERSION_CODES.O)
  fun detect_hardwareBitmapReturnsExpectedRect() {
    val context = InstrumentationRegistry.getInstrumentation().targetContext
    val imageBytes = loadPortraitBytes()
    val options = BitmapFactory.Options().apply {
      inPreferredConfig = Bitmap.Config.HARDWARE
    }
    val bitmap = requireNotNull(BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size, options)) {
      "Failed to decode hardware Bitmap face detection test image"
    }

    assertEquals(Bitmap.Config.HARDWARE, bitmap.config)
    try {
      withFaceDetector { detector ->
        detector.init(context)
        val result = detector.detect(bitmap, rotationDegrees = 0)

        assertFalse("硬件 Bitmap 中应检测到人脸", result.isEmpty())
        val box = result.first().faceBox
        assertEquals(70.75f, box.left, BOX_TOLERANCE)
        assertEquals(28.75f, box.top, BOX_TOLERANCE)
        assertEquals(129.25f, box.right, BOX_TOLERANCE)
        assertEquals(87.25f, box.bottom, BOX_TOLERANCE)
      }
    } finally {
      bitmap.recycle()
    }
  }

  @Test
  fun detect_resultsAreSortedByFaceBoxArea() {
    val context = InstrumentationRegistry.getInstrumentation().targetContext
    val bitmap = loadPortrait()

    try {
      val topFive = withFaceDetector(FaceDetector.create(minConfidence = 0.0f, maxFaces = 5)) { detector ->
        detector.init(context)
        detector.detect(bitmap, rotationDegrees = 0)
      }
      val single = withFaceDetector(FaceDetector.create(minConfidence = 0.0f, maxFaces = 1)) { detector ->
        detector.init(context)
        detector.detect(bitmap, rotationDegrees = 0)
      }

      assertTrue("排序测试需要至少两个人脸候选框", topFive.size >= 2)
      assertSortedByFaceBoxArea(topFive)
      assertEquals(1, single.size)
      assertEquals(topFive.maxOf { it.confidence }, single.first().confidence, CONFIDENCE_TOLERANCE)
    } finally {
      bitmap.recycle()
    }
  }

  @Test
  fun detect_concurrentCallsCompleteWithConsistentResults() {
    val context = InstrumentationRegistry.getInstrumentation().targetContext
    val bitmap = loadPortrait()
    val executor = Executors.newFixedThreadPool(CONCURRENT_DETECT_CALLS)

    try {
      withFaceDetector { detector ->
        detector.init(context)
        val expected = detector.detect(bitmap, rotationDegrees = 0)
        val ready = CountDownLatch(CONCURRENT_DETECT_CALLS)
        val start = CountDownLatch(1)
        val futures = List(CONCURRENT_DETECT_CALLS) {
          executor.submit<List<FaceDetection>> {
            ready.countDown()
            check(start.await(CONCURRENT_TEST_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
              "Timed out waiting to start concurrent face detection"
            }
            detector.detect(bitmap, rotationDegrees = 0)
          }
        }

        assertTrue(
          "所有并发检测任务都应在超时前就绪",
          ready.await(CONCURRENT_TEST_TIMEOUT_SECONDS, TimeUnit.SECONDS),
        )
        start.countDown()
        futures.forEach { future ->
          val actual = future.get(CONCURRENT_TEST_TIMEOUT_SECONDS, TimeUnit.SECONDS)
          assertEquals(expected.size, actual.size)
          expected.zip(actual).forEach { (expectedDetection, actualDetection) ->
            assertFaceDetectionEquals(
              expectedDetection,
              actualDetection,
              CONCURRENT_RESULT_TOLERANCE,
              CONCURRENT_RESULT_TOLERANCE,
            )
          }
        }
      }
    } finally {
      executor.shutdownNow()
      bitmap.recycle()
    }
  }

  @Test
  fun detect_rotatedCameraFramesReturnsBoxesInRawCoordinates() {
    val context = InstrumentationRegistry.getInstrumentation().targetContext
    val uprightBitmap = loadPortrait()

    try {
      withFaceDetector { detector ->
        detector.init(context)
        val uprightDetection = detector.detect(uprightBitmap, rotationDegrees = 0).first()
        listOf(90, 180, 270).forEach { rotationDegrees ->
          val rawFrame = uprightBitmap.createRawFrame(rotationDegrees)
          try {
            val actual = detector.detect(rawFrame.bitmap, rotationDegrees).first()
            val expected = RectF(
              uprightDetection.faceBox.left,
              uprightDetection.faceBox.top,
              uprightDetection.faceBox.right,
              uprightDetection.faceBox.bottom,
            ).also(rawFrame.uprightToRaw::mapRect)

            assertEquals(expected.left, actual.faceBox.left, ROTATION_BOX_TOLERANCE)
            assertEquals(expected.top, actual.faceBox.top, ROTATION_BOX_TOLERANCE)
            assertEquals(expected.right, actual.faceBox.right, ROTATION_BOX_TOLERANCE)
            assertEquals(expected.bottom, actual.faceBox.bottom, ROTATION_BOX_TOLERANCE)
            assertEquals(uprightDetection.confidence, actual.confidence, CONFIDENCE_TOLERANCE)
          } finally {
            rawFrame.bitmap.recycle()
          }
        }
      }
    } finally {
      uprightBitmap.recycle()
    }
  }

  @Test
  fun detect_rotatedNv21FramesReturnsBoxesInRawCoordinates() {
    val context = InstrumentationRegistry.getInstrumentation().targetContext
    val uprightBitmap = loadEvenPortrait()

    try {
      withFaceDetector { detector ->
        detector.init(context)
        val uprightDetection = detector.detect(
          uprightBitmap.toNv21(),
          uprightBitmap.width,
          uprightBitmap.height,
          rotationDegrees = 0,
        ).first()
        listOf(90, 180, 270).forEach { rotationDegrees ->
          val rawFrame = uprightBitmap.createRawFrame(rotationDegrees)
          try {
            val actual = detector.detect(
              rawFrame.bitmap.toNv21(),
              rawFrame.bitmap.width,
              rawFrame.bitmap.height,
              rotationDegrees,
            ).first()
            val expected = RectF(uprightDetection.faceBox).also(rawFrame.uprightToRaw::mapRect)

            assertFaceDetectionEquals(
              expected,
              uprightDetection.confidence,
              actual,
              NV21_ROTATION_BOX_TOLERANCE,
              NV21_CONFIDENCE_TOLERANCE,
            )
          } finally {
            rawFrame.bitmap.recycle()
          }
        }
      }
    } finally {
      uprightBitmap.recycle()
    }
  }

  @Test
  fun detect_blankImageReturnsNoFaces() {
    val context = InstrumentationRegistry.getInstrumentation().targetContext
    val bitmap = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)

    try {
      withFaceDetector { detector ->
        detector.init(context)
        assertTrue("纯黑图片不应检测到人脸", detector.detect(bitmap, rotationDegrees = 0).isEmpty())
      }
    } finally {
      bitmap.recycle()
    }
  }

  @Test
  fun detect_rejectsNonRightAngleRotation() {
    val context = InstrumentationRegistry.getInstrumentation().targetContext
    val bitmap = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)

    try {
      withFaceDetector { detector ->
        detector.init(context)
        val error = runCatching { detector.detect(bitmap, 45) }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
      }
    } finally {
      bitmap.recycle()
    }
  }

  private fun loadPortrait(): Bitmap {
    val imageBytes = loadPortraitBytes()
    return requireNotNull(BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size)) {
      "Failed to decode face detection test image"
    }
  }

  private inline fun <T> withFaceDetector(
    detector: FaceDetector = FaceDetector.create(),
    block: (FaceDetector) -> T,
  ): T {
    return try {
      block(detector)
    } finally {
      detector.release()
    }
  }

  private fun loadEvenPortrait(): Bitmap {
    val source = loadPortrait()
    val width = (source.width + 1) and -2
    val height = (source.height + 1) and -2
    val result = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    try {
      val canvas = Canvas(result)
      canvas.drawColor(android.graphics.Color.BLACK)
      canvas.drawBitmap(source, 0.0f, 0.0f, null)
    } finally {
      source.recycle()
    }
    return result
  }

  private fun Bitmap.toNv21(): ByteArray {
    require(width % 2 == 0 && height % 2 == 0) { "NV21 test image width and height must be even" }
    val pixels = IntArray(width * height)
    getPixels(pixels, 0, width, 0, 0, width, height)
    val nv21 = ByteArray(width * height * 3 / 2)
    pixels.forEachIndexed { index, color ->
      val red = (color shr 16) and 0xff
      val green = (color shr 8) and 0xff
      val blue = color and 0xff
      nv21[index] = (((66 * red + 129 * green + 25 * blue + 128) shr 8) + 16)
        .coerceIn(0, 255)
        .toByte()
    }

    var uvIndex = width * height
    for (y in 0 until height step 2) {
      for (x in 0 until width step 2) {
        var red = 0
        var green = 0
        var blue = 0
        for (offsetY in 0..1) {
          for (offsetX in 0..1) {
            val color = pixels[(y + offsetY) * width + x + offsetX]
            red += (color shr 16) and 0xff
            green += (color shr 8) and 0xff
            blue += color and 0xff
          }
        }
        red /= 4
        green /= 4
        blue /= 4
        val u = (((-38 * red - 74 * green + 112 * blue + 128) shr 8) + 128).coerceIn(0, 255)
        val v = (((112 * red - 94 * green - 18 * blue + 128) shr 8) + 128).coerceIn(0, 255)
        nv21[uvIndex++] = v.toByte()
        nv21[uvIndex++] = u.toByte()
      }
    }
    return nv21
  }

  private fun loadPortraitBytes(): ByteArray {
    val encodedImage = InstrumentationRegistry.getInstrumentation().context.assets
      .open("mediapipe_portrait_256.jpg.b64")
      .bufferedReader()
      .use { it.readText() }
    return Base64.decode(encodedImage, Base64.DEFAULT)
  }

  private fun assertSortedByFaceBoxArea(detections: List<FaceDetection>) {
    detections.zipWithNext().forEach { (first, second) ->
      val firstArea = first.faceBox.width() * first.faceBox.height()
      val secondArea = second.faceBox.width() * second.faceBox.height()
      assertTrue(
        "检测结果应按人脸框面积从大到小排列",
        firstArea >= secondArea,
      )
      if (firstArea == secondArea) {
        assertTrue("面积相同时应按置信度从高到低排列", first.confidence >= second.confidence)
      }
    }
  }

  private fun assertReleased(error: Throwable?) {
    assertTrue(error is IllegalStateException)
    assertEquals("FaceDetector is released", error?.message)
  }

  private fun assertFaceDetectionEquals(
    expected: FaceDetection,
    actual: FaceDetection,
    boxTolerance: Float,
    confidenceTolerance: Float,
  ) {
    assertFaceDetectionEquals(expected.faceBox, expected.confidence, actual, boxTolerance, confidenceTolerance)
  }

  private fun assertFaceDetectionEquals(
    expectedBox: RectF,
    expectedConfidence: Float,
    actual: FaceDetection,
    boxTolerance: Float,
    confidenceTolerance: Float,
  ) {
    assertEquals(expectedBox.left, actual.faceBox.left, boxTolerance)
    assertEquals(expectedBox.top, actual.faceBox.top, boxTolerance)
    assertEquals(expectedBox.right, actual.faceBox.right, boxTolerance)
    assertEquals(expectedBox.bottom, actual.faceBox.bottom, boxTolerance)
    assertEquals(expectedConfidence, actual.confidence, confidenceTolerance)
  }

  /** 将正立图片逆向旋转为待顺时针旋转 [rotationDegrees] 的模拟相机原始帧 */
  private fun Bitmap.createRawFrame(rotationDegrees: Int): RawFrame {
    val rawWidth = if (rotationDegrees == 90 || rotationDegrees == 270) height else width
    val rawHeight = if (rotationDegrees == 90 || rotationDegrees == 270) width else height
    val rawToUpright = rawToUprightMatrix(rotationDegrees, rawWidth.toFloat(), rawHeight.toFloat())
    val uprightToRaw = Matrix()
    check(rawToUpright.invert(uprightToRaw)) { "Test rotation matrix is not invertible" }
    val rawBitmap = Bitmap.createBitmap(rawWidth, rawHeight, Bitmap.Config.ARGB_8888)
    Canvas(rawBitmap).drawBitmap(this, uprightToRaw, Paint(Paint.FILTER_BITMAP_FLAG))
    return RawFrame(rawBitmap, uprightToRaw)
  }

  private fun rawToUprightMatrix(rotationDegrees: Int, width: Float, height: Float): Matrix {
    val values = when (rotationDegrees) {
      0 -> floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f)
      90 -> floatArrayOf(0f, -1f, height, 1f, 0f, 0f, 0f, 0f, 1f)
      180 -> floatArrayOf(-1f, 0f, width, 0f, -1f, height, 0f, 0f, 1f)
      270 -> floatArrayOf(0f, 1f, 0f, -1f, 0f, width, 0f, 0f, 1f)
      else -> error("Unsupported test rotation: $rotationDegrees")
    }
    return Matrix().apply { setValues(values) }
  }

  private data class RawFrame(
    val bitmap: Bitmap,
    val uprightToRaw: Matrix,
  )

  private companion object {
    const val BOX_TOLERANCE = 15.0f
    const val ROTATION_BOX_TOLERANCE = 1.0f
    const val CONFIDENCE_TOLERANCE = 0.001f
    const val NV21_BOX_TOLERANCE = 4.0f
    const val NV21_ROTATION_BOX_TOLERANCE = 2.0f
    const val NV21_CONFIDENCE_TOLERANCE = 0.05f
    const val CONCURRENT_DETECT_CALLS = 4
    const val CONCURRENT_TEST_TIMEOUT_SECONDS = 30L
    const val CONCURRENT_RESULT_TOLERANCE = 0.0001f
  }
}
