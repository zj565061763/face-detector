package com.sd.lib.facedetector.litert

import com.google.common.truth.Truth.assertThat
import com.sd.lib.facedetector.NormalizedDetection
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4

@RunWith(JUnit4::class)
class LetterboxTransformTest {
  @Test
  fun overlapsContent_landscapeUsesVerticalContentBounds() {
    val transform = LetterboxTransform.create(uprightWidth = 256, uprightHeight = 128)

    assertThat(transform.overlapsContent(detection(top = 0.0f, bottom = 0.25f))).isFalse()
    assertThat(transform.overlapsContent(detection(top = 0.2f, bottom = 0.3f))).isTrue()
    assertThat(transform.overlapsContent(detection(top = 0.75f, bottom = 1.0f))).isFalse()
    assertThat(transform.overlapsContent(detection(top = 0.7f, bottom = 0.8f))).isTrue()
  }

  @Test
  fun overlapsContent_portraitUsesHorizontalContentBounds() {
    val transform = LetterboxTransform.create(uprightWidth = 128, uprightHeight = 256)

    assertThat(transform.overlapsContent(detection(left = 0.0f, right = 0.25f))).isFalse()
    assertThat(transform.overlapsContent(detection(left = 0.2f, right = 0.3f))).isTrue()
    assertThat(transform.overlapsContent(detection(left = 0.75f, right = 1.0f))).isFalse()
    assertThat(transform.overlapsContent(detection(left = 0.7f, right = 0.8f))).isTrue()
  }

  private fun detection(
    left: Float = 0.4f,
    top: Float = 0.4f,
    right: Float = 0.6f,
    bottom: Float = 0.6f,
  ): NormalizedDetection = NormalizedDetection(
    left = left,
    top = top,
    right = right,
    bottom = bottom,
    confidence = 1.0f,
  )
}
