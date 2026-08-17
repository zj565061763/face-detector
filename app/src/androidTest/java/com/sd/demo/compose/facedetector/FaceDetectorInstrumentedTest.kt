package com.sd.demo.compose.facedetector

import android.content.Context
import android.content.ContextWrapper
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

/** LiteRT 人脸检测器的设备端集成测试。 */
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
      detector.close()
    }
  }

  @Test
  fun init_usesProvidedContextWhenApplicationContextIsNull() {
    val baseContext = InstrumentationRegistry.getInstrumentation().targetContext
    val context = object : ContextWrapper(baseContext) {
      override fun getApplicationContext(): Context? = null
    }

    FaceDetector.create().use { detector ->
      detector.init(context)
    }
  }

  @Test
  fun close_beforeInit_doesNotInitializeRuntime() {
    val detector = FaceDetector.create()
    val runtimeField = detector.javaClass.getDeclaredField("_runtime").apply { isAccessible = true }

    detector.close()

    assertNull(runtimeField.get(detector))
  }

  @Test
  fun detect_beforeInitThrows() {
    val bitmap = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)
    val detector = FaceDetector.create()

    try {
      val error = runCatching { detector.detect(bitmap) }.exceptionOrNull()
      assertTrue(error is IllegalStateException)
    } finally {
      detector.close()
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
      FaceDetector.create(minConfidence = 0.5f, maxFaces = 5).use { detector ->
        detector.init(context)
        val result = detector.detect(bitmap)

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
  @SdkSuppress(minSdkVersion = Build.VERSION_CODES.O)
  fun detect_hardwareBitmapReturnsExpectedRect() {
    val context = InstrumentationRegistry.getInstrumentation().targetContext
    val imageBytes = loadPortraitBytes()
    val options = BitmapFactory.Options().apply {
      inPreferredConfig = Bitmap.Config.HARDWARE
    }
    val bitmap = requireNotNull(BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size, options)) {
      "无法解码硬件 Bitmap 人脸检测测试图片"
    }

    assertEquals(Bitmap.Config.HARDWARE, bitmap.config)
    try {
      FaceDetector.create().use { detector ->
        detector.init(context)
        val result = detector.detect(bitmap)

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
      FaceDetector.create(minConfidence = 0.0f, maxFaces = 5).use { detector ->
        detector.init(context)
        val result = detector.detect(bitmap)

        assertTrue("排序测试需要至少两个人脸候选框", result.size >= 2)
        assertSortedByFaceBoxArea(result)
      }
    } finally {
      bitmap.recycle()
    }
  }

  @Test
  fun detect_rotatedCameraFramesReturnsBoxesInRawCoordinates() {
    val context = InstrumentationRegistry.getInstrumentation().targetContext
    val uprightBitmap = loadPortrait()

    try {
      FaceDetector.create().use { detector ->
        detector.init(context)
        val uprightDetection = detector.detect(uprightBitmap).first()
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
  fun detect_blankImageReturnsNoFaces() {
    val context = InstrumentationRegistry.getInstrumentation().targetContext
    val bitmap = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)

    try {
      FaceDetector.create().use { detector ->
        detector.init(context)
        assertTrue("纯黑图片不应检测到人脸", detector.detect(bitmap).isEmpty())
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
      FaceDetector.create().use { detector ->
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
      "无法解码人脸检测测试图片"
    }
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

  /** 创建像素尚未旋转、仅通过 rotationDegrees 描述显示方向的相机原始帧。 */
  private fun Bitmap.createRawFrame(rotationDegrees: Int): RawFrame {
    val rawWidth = if (rotationDegrees == 90 || rotationDegrees == 270) height else width
    val rawHeight = if (rotationDegrees == 90 || rotationDegrees == 270) width else height
    val rawToUpright = rawToUprightMatrix(rotationDegrees, rawWidth.toFloat(), rawHeight.toFloat())
    val uprightToRaw = Matrix()
    check(rawToUpright.invert(uprightToRaw)) { "测试旋转矩阵不可逆" }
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
      else -> error("不支持的测试旋转角度：$rotationDegrees")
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
  }
}
