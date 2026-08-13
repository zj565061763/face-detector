package com.sd.lib.facedetector.litert

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4

@RunWith(JUnit4::class)
class LiteRtFaceDetectorParametersTest {
  @Test
  fun validate_acceptsConfidenceBoundariesAndPositiveMaxFaces() {
    validateLiteRtFaceDetectorParameters(minConfidence = 0.0f, maxFaces = 1)
    validateLiteRtFaceDetectorParameters(minConfidence = 1.0f, maxFaces = 5)
  }

  @Test
  fun validate_rejectsConfidenceOutsideRange() {
    listOf(-0.1f, 1.1f, Float.NaN).forEach { minConfidence ->
      val error = runCatching {
        validateLiteRtFaceDetectorParameters(minConfidence = minConfidence, maxFaces = 1)
      }.exceptionOrNull()

      assertThat(error).isInstanceOf(IllegalArgumentException::class.java)
    }
  }

  @Test
  fun validate_rejectsNonPositiveMaxFaces() {
    listOf(0, -1).forEach { maxFaces ->
      val error = runCatching {
        validateLiteRtFaceDetectorParameters(minConfidence = 0.5f, maxFaces = maxFaces)
      }.exceptionOrNull()

      assertThat(error).isInstanceOf(IllegalArgumentException::class.java)
    }
  }
}
