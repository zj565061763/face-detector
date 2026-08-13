package com.sd.lib.facedetector

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4

@RunWith(JUnit4::class)
class FaceDetectorOptionsTest {
  @Test
  fun constructor_acceptsConfidenceBoundariesAndPositiveMaxFaces() {
    assertThat(FaceDetectorOptions(minConfidence = 0.0f, maxFaces = 1).minConfidence)
      .isEqualTo(0.0f)
    assertThat(FaceDetectorOptions(minConfidence = 1.0f, maxFaces = 5).maxFaces)
      .isEqualTo(5)
  }

  @Test
  fun constructor_rejectsConfidenceOutsideRange() {
    listOf(-0.1f, 1.1f, Float.NaN).forEach { minConfidence ->
      val error = runCatching {
        FaceDetectorOptions(minConfidence = minConfidence, maxFaces = 1)
      }.exceptionOrNull()

      assertThat(error).isInstanceOf(IllegalArgumentException::class.java)
    }
  }

  @Test
  fun constructor_rejectsNonPositiveMaxFaces() {
    listOf(0, -1).forEach { maxFaces ->
      val error = runCatching {
        FaceDetectorOptions(minConfidence = 0.5f, maxFaces = maxFaces)
      }.exceptionOrNull()

      assertThat(error).isInstanceOf(IllegalArgumentException::class.java)
    }
  }
}
