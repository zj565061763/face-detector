package com.sd.lib.facedetector.litert

import com.google.common.truth.Truth.assertThat
import com.sd.lib.facedetector.FaceDetector
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4

@RunWith(JUnit4::class)
class LiteRtFaceDetectorParametersTest {
  @Test
  fun create_acceptsConfidenceBoundariesAndPositiveMaxFaces() {
    FaceDetector.create(minConfidence = 0.0f, maxFaces = 1).release()
    FaceDetector.create(minConfidence = 1.0f, maxFaces = 5).release()
  }

  @Test
  fun create_rejectsConfidenceOutsideRange() {
    listOf(-0.1f, 1.1f, Float.NaN).forEach { minConfidence ->
      val error = runCatching {
        FaceDetector.create(minConfidence = minConfidence, maxFaces = 1)
      }.exceptionOrNull()

      assertThat(error).isInstanceOf(IllegalArgumentException::class.java)
    }
  }

  @Test
  fun create_rejectsNonPositiveMaxFaces() {
    listOf(0, -1).forEach { maxFaces ->
      val error = runCatching {
        FaceDetector.create(minConfidence = 0.5f, maxFaces = maxFaces)
      }.exceptionOrNull()

      assertThat(error).isInstanceOf(IllegalArgumentException::class.java)
    }
  }
}
