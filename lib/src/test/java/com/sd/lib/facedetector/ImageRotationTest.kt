package com.sd.lib.facedetector

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4

private const val MODEL_INPUT_SIZE = 128.0f
private const val RAW_WIDTH = 400
private const val RAW_HEIGHT = 200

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
  fun mapUprightToRaw_mapsAllRightAnglesIntoRawCoordinates() {
    assertThat(mapBox(degrees = 0, left = 10f, top = 20f, right = 110f, bottom = 70f))
      .isEqualTo(RawDetection(left = 10f, top = 20f, right = 110f, bottom = 70f, confidence = 0.9f))

    assertThat(mapBox(degrees = 90, left = 10f, top = 20f, right = 110f, bottom = 70f))
      .isEqualTo(RawDetection(left = 20f, top = 90f, right = 70f, bottom = 190f, confidence = 0.9f))

    assertThat(mapBox(degrees = 180, left = 10f, top = 20f, right = 110f, bottom = 70f))
      .isEqualTo(RawDetection(left = 290f, top = 130f, right = 390f, bottom = 180f, confidence = 0.9f))

    assertThat(mapBox(degrees = 270, left = 10f, top = 20f, right = 110f, bottom = 70f))
      .isEqualTo(RawDetection(left = 330f, top = 10f, right = 380f, bottom = 110f, confidence = 0.9f))
  }

  @Test
  fun mapUprightToRaw_clampsPartiallyOutOfBoundsBoxAndDropsEmptyBox() {
    assertThat(mapBox(degrees = 0, left = -20f, top = -10f, right = 450f, bottom = 60f))
      .isEqualTo(RawDetection(left = 0f, top = 0f, right = 400f, bottom = 60f, confidence = 0.9f))

    assertThat(mapBox(degrees = 0, left = -50f, top = -40f, right = -10f, bottom = -5f)).isNull()
    assertThat(mapBox(degrees = 0, left = 410f, top = 10f, right = 450f, bottom = 50f)).isNull()
    assertThat(mapBox(degrees = 0, left = 50f, top = 10f, right = 50f, bottom = 60f)).isNull()
  }

  @Test
  fun mapUprightToRaw_rejectsReverseLetterboxOverflow() {
    val normalizedHalfSize = (Float.MAX_VALUE / MODEL_INPUT_SIZE) / 2.0f
    val scale = MODEL_INPUT_SIZE / 1280.0f
    val mappedStart = (-normalizedHalfSize * MODEL_INPUT_SIZE) / scale
    val mappedEnd = (normalizedHalfSize * MODEL_INPUT_SIZE) / scale

    assertThat(mappedStart).isEqualTo(Float.NEGATIVE_INFINITY)
    assertThat(mappedEnd).isEqualTo(Float.POSITIVE_INFINITY)
    assertThat(
      ImageRotation(1280, 720, 0).mapUprightToRaw(
        left = mappedStart,
        top = mappedStart,
        right = mappedEnd,
        bottom = mappedEnd,
        confidence = 0.9f,
      ),
    ).isNull()
  }
}

private fun assertDimensions(degrees: Int, expectedWidth: Int, expectedHeight: Int) {
  val rotation = ImageRotation(RAW_WIDTH, RAW_HEIGHT, degrees)
  assertThat(rotation.uprightWidth).isEqualTo(expectedWidth)
  assertThat(rotation.uprightHeight).isEqualTo(expectedHeight)
}

private fun mapBox(
  degrees: Int,
  left: Float,
  top: Float,
  right: Float,
  bottom: Float,
): RawDetection? {
  return ImageRotation(RAW_WIDTH, RAW_HEIGHT, degrees).mapUprightToRaw(
    left = left,
    top = top,
    right = right,
    bottom = bottom,
    confidence = 0.9f,
  )
}
