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
    val error = runCatching { ImageRotation(_RAW_WIDTH, _RAW_HEIGHT, 45) }.exceptionOrNull()

    assertThat(error).isInstanceOf(IllegalArgumentException::class.java)
  }

  private fun assertDimensions(degrees: Int, expectedWidth: Int, expectedHeight: Int) {
    val rotation = ImageRotation(_RAW_WIDTH, _RAW_HEIGHT, degrees)
    assertThat(rotation.uprightWidth).isEqualTo(expectedWidth)
    assertThat(rotation.uprightHeight).isEqualTo(expectedHeight)
  }

  private companion object {
    const val _RAW_WIDTH = 400
    const val _RAW_HEIGHT = 200
  }
}
