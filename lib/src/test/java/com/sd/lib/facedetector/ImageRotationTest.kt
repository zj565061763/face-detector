package com.sd.lib.facedetector

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4

@RunWith(JUnit4::class)
class ImageRotationTest {
  @Test
  fun dimensions_swapOnlyForQuarterTurns() {
    assertDimensions(0, 400, 200)
    assertDimensions(90, 200, 400)
    assertDimensions(180, 400, 200)
    assertDimensions(270, 200, 400)
  }

  @Test
  fun constructor_rejectsNonRightAngleRotation() {
    val error = runCatching { ImageRotation(RAW_WIDTH, RAW_HEIGHT, 45) }.exceptionOrNull()

    assertThat(error).isInstanceOf(IllegalArgumentException::class.java)
  }

  @Test
  fun finiteBoundsCheck_rejectsReverseLetterboxOverflow() {
    val normalizedHalfSize = (Float.MAX_VALUE / MODEL_INPUT_SIZE) / 2.0f
    val scale = MODEL_INPUT_SIZE / 1280.0f
    val mappedStart = (-normalizedHalfSize * MODEL_INPUT_SIZE) / scale
    val mappedEnd = (normalizedHalfSize * MODEL_INPUT_SIZE) / scale

    assertThat(mappedStart).isEqualTo(Float.NEGATIVE_INFINITY)
    assertThat(mappedEnd).isEqualTo(Float.POSITIVE_INFINITY)
    assertThat(hasFiniteFaceBoxBounds(mappedStart, mappedStart, mappedEnd, mappedEnd)).isFalse()
  }

  private fun assertDimensions(degrees: Int, expectedWidth: Int, expectedHeight: Int) {
    val rotation = ImageRotation(RAW_WIDTH, RAW_HEIGHT, degrees)
    assertThat(rotation.uprightWidth).isEqualTo(expectedWidth)
    assertThat(rotation.uprightHeight).isEqualTo(expectedHeight)
  }

  private companion object {
    const val MODEL_INPUT_SIZE = 128.0f
    const val RAW_WIDTH = 400
    const val RAW_HEIGHT = 200
  }
}
