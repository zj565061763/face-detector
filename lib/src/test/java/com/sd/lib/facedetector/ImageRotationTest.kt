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
  fun mapUprightDetectionToRaw_mapsAllRightAngleRotations() {
    val expectedBoxes = mapOf(
      0 to FaceBox(20.0f, 30.0f, 80.0f, 90.0f),
      90 to FaceBox(30.0f, 120.0f, 90.0f, 180.0f),
      180 to FaceBox(320.0f, 110.0f, 380.0f, 170.0f),
      270 to FaceBox(310.0f, 20.0f, 370.0f, 80.0f),
    )

    expectedBoxes.forEach { (degrees, expected) ->
      val rotation = ImageRotation(RAW_WIDTH, RAW_HEIGHT, degrees)
      val actual = rotation.mapUprightDetectionToRaw(
        FaceDetection(FaceBox(20.0f, 30.0f, 80.0f, 90.0f), 0.9f),
      )

      assertThat(actual?.faceBox).isEqualTo(expected)
      assertThat(actual?.confidence).isEqualTo(0.9f)
    }
  }

  @Test
  fun mapUprightDetectionToRaw_clipsToRawBitmap() {
    val detection = ImageRotation(RAW_WIDTH, RAW_HEIGHT, 90).mapUprightDetectionToRaw(
      FaceDetection(FaceBox(-10.0f, -20.0f, 250.0f, 500.0f), 0.8f),
    )

    assertThat(detection?.faceBox).isEqualTo(FaceBox(0.0f, 0.0f, 400.0f, 200.0f))
  }

  @Test
  fun constructor_rejectsNonRightAngleRotation() {
    val error = runCatching { ImageRotation(RAW_WIDTH, RAW_HEIGHT, 45) }.exceptionOrNull()

    assertThat(error).isInstanceOf(IllegalArgumentException::class.java)
  }

  private fun assertDimensions(degrees: Int, expectedWidth: Int, expectedHeight: Int) {
    val rotation = ImageRotation(RAW_WIDTH, RAW_HEIGHT, degrees)
    assertThat(rotation.uprightWidth).isEqualTo(expectedWidth)
    assertThat(rotation.uprightHeight).isEqualTo(expectedHeight)
  }

  private companion object {
    const val RAW_WIDTH = 400
    const val RAW_HEIGHT = 200
  }
}
