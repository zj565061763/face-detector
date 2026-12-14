package com.sd.lib.facedetector.litert

import com.google.common.truth.Truth.assertThat
import com.sd.lib.facedetector.ImageRotation
import com.sd.lib.facedetector.NormalizedDetection
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4

@RunWith(JUnit4::class)
class FaceDetectionSelectionTest {
  @Test
  fun select_picksTopConfidenceUpToMaxFacesThenSortsByAreaDescending() {
    val candidates = sequenceOf(
      NormalizedDetection(left = 0.4f, top = 0.4f, right = 0.5f, bottom = 0.5f, confidence = 0.95f),
      NormalizedDetection(left = 0.2f, top = 0.2f, right = 0.5f, bottom = 0.5f, confidence = 0.85f),
      NormalizedDetection(left = 0.0f, top = 0.0f, right = 0.9f, bottom = 0.9f, confidence = 0.75f),
    )
    val rotation = ImageRotation(128, 128, 0)
    val transform = LetterboxTransform.create(128, 128)

    val single = selectRawDetections(candidates, transform, rotation, maxFaces = 1)
    assertThat(single.map { it.confidence }).containsExactly(0.95f)

    val topTwo = selectRawDetections(candidates, transform, rotation, maxFaces = 2)
    assertThat(topTwo.map { it.confidence }).containsExactly(0.85f, 0.95f).inOrder()
  }

  @Test
  fun select_skipsInvalidMappedBoxBeforeCountingTowardsMaxFaces() {
    val candidates = sequenceOf(
      NormalizedDetection(left = -0.5f, top = 0.1f, right = 0.0f, bottom = 0.5f, confidence = 0.99f),
      NormalizedDetection(left = 0.2f, top = 0.2f, right = 0.6f, bottom = 0.6f, confidence = 0.80f),
    )
    val rotation = ImageRotation(128, 128, 0)
    val transform = LetterboxTransform.create(128, 128)

    val result = selectRawDetections(candidates, transform, rotation, maxFaces = 1)

    assertThat(result).hasSize(1)
    assertThat(result.first().confidence).isEqualTo(0.80f)
  }

  @Test
  fun select_breaksEqualAreaTiesByConfidenceDescending() {
    val candidates = sequenceOf(
      NormalizedDetection(left = 0.1f, top = 0.1f, right = 0.3f, bottom = 0.3f, confidence = 0.90f),
      NormalizedDetection(left = 0.5f, top = 0.5f, right = 0.7f, bottom = 0.7f, confidence = 0.80f),
    )
    val rotation = ImageRotation(128, 128, 0)
    val transform = LetterboxTransform.create(128, 128)

    val result = selectRawDetections(candidates, transform, rotation, maxFaces = 2)

    assertThat(result.map { it.confidence }).containsExactly(0.90f, 0.80f).inOrder()
  }
}
