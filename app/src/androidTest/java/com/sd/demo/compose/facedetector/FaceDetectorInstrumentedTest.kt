package com.sd.demo.compose.facedetector

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.sd.lib.facedetector.FaceDetector
import com.sd.lib.facedetector.FaceDetectorOptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** LiteRT 人脸检测器的设备端集成测试。 */
@RunWith(AndroidJUnit4::class)
class FaceDetectorInstrumentedTest {
  @Test
  fun detect_knownPortraitReturnsExpectedFaceBox() {
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    val context = instrumentation.targetContext
    val encodedImage = instrumentation.context.assets
      .open("mediapipe_portrait_256.jpg.b64")
      .bufferedReader()
      .use { it.readText() }
    val imageBytes = Base64.decode(encodedImage, Base64.DEFAULT)
    val bitmap = requireNotNull(BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size)) {
      "无法解码人脸检测测试图片"
    }

    assertEquals(205, bitmap.width)
    assertEquals(256, bitmap.height)

    try {
      FaceDetector.create(context, FaceDetectorOptions(numThreads = 1)).use { detector ->
        val result = detector.detect(bitmap)

        assertFalse("已知人脸图片应至少检测到一张人脸", result.isEmpty())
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
  fun detect_blankImageReturnsNoFaces() {
    val context = InstrumentationRegistry.getInstrumentation().targetContext
    val bitmap = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)

    try {
      FaceDetector.create(context, FaceDetectorOptions(numThreads = 1)).use { detector ->
        assertTrue("纯黑图片不应检测到人脸", detector.detect(bitmap).isEmpty())
      }
    } finally {
      bitmap.recycle()
    }
  }

  private companion object {
    const val BOX_TOLERANCE = 15.0f
  }
}
