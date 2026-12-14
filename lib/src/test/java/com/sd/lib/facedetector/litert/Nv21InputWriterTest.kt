package com.sd.lib.facedetector.litert

import com.google.common.truth.Truth.assertThat
import com.sd.lib.facedetector.BLAZE_FACE_INPUT_SIZE
import com.sd.lib.facedetector.ImageRotation
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4

private const val MODEL_PIXEL_COUNT = BLAZE_FACE_INPUT_SIZE * BLAZE_FACE_INPUT_SIZE

@RunWith(JUnit4::class)
class Nv21InputWriterTest {
  @Test
  fun validate_acceptsMinimumSizeAndTrailingBytes() {
    validateNv21Input(ByteArray(12), width = 4, height = 2)
    validateNv21Input(ByteArray(13), width = 4, height = 2)
  }

  @Test
  fun validate_rejectsInvalidDimensionsAndShortData() {
    listOf(
      Triple(ByteArray(0), 0, 2),
      Triple(ByteArray(0), 2, 0),
      Triple(ByteArray(18), 3, 4),
      Triple(ByteArray(18), 4, 3),
      Triple(ByteArray(11), 4, 2),
      Triple(ByteArray(0), Int.MAX_VALUE - 1, Int.MAX_VALUE - 1),
    ).forEach { (nv21, width, height) ->
      val error = runCatching { validateNv21Input(nv21, width, height) }.exceptionOrNull()

      assertThat(error).isInstanceOf(IllegalArgumentException::class.java)
    }
  }

  @Test
  fun write_convertsLimitedRangeLumaToRgb() {
    val nv21 = byteArrayOf(
      16, 82,
      145.toByte(), 235.toByte(),
      128.toByte(), 128.toByte(),
    )
    val output = IntArray(MODEL_PIXEL_COUNT)

    writeNv21Input(nv21, 2, 2, ImageRotation(2, 2, 0), output)

    assertGray(output.pixelAt(15, 15), 0)
    assertGray(output.pixelAt(112, 15), 77)
    assertGray(output.pixelAt(15, 112), 150)
    assertGray(output.pixelAt(112, 112), 255)
  }

  @Test
  fun write_convertsChromaWithNv21VuPlaneOrder() {
    val nv21 = byteArrayOf(
      128.toByte(), 128.toByte(),
      128.toByte(), 128.toByte(),
      200.toByte(), 80,
    )
    val output = IntArray(MODEL_PIXEL_COUNT)

    writeNv21Input(nv21, 2, 2, ImageRotation(2, 2, 0), output)

    assertRgb(output.pixelAt(64, 64), expectedRed = 245, expectedGreen = 91, expectedBlue = 34)
  }

  @Test
  fun write_rotatesClockwiseAndKeepsLetterboxBlack() {
    val nv21 = byteArrayOf(
      16, 32,
      48, 64,
      80, 96,
      112, 128.toByte(),
      128.toByte(), 128.toByte(),
      128.toByte(), 128.toByte(),
    )
    val output = IntArray(MODEL_PIXEL_COUNT)

    writeNv21Input(nv21, 2, 4, ImageRotation(2, 4, 90), output)
    assertGray(output.pixelAt(15, 47), 112)
    assertGray(output.pixelAt(112, 47), 0)
    assertGray(output.pixelAt(64, 0), 0)

    writeNv21Input(nv21, 2, 4, ImageRotation(2, 4, 180), output)
    assertGray(output.pixelAt(47, 15), 130)
    assertGray(output.pixelAt(80, 112), 0)
    assertGray(output.pixelAt(0, 64), 0)

    writeNv21Input(nv21, 2, 4, ImageRotation(2, 4, 270), output)
    assertGray(output.pixelAt(15, 47), 19)
    assertGray(output.pixelAt(112, 80), 112)
    assertGray(output.pixelAt(64, 0), 0)
  }
}

private fun assertGray(color: Int, expected: Int) {
  assertRgb(color, expected, expected, expected)
}

private fun assertRgb(
  color: Int,
  expectedRed: Int,
  expectedGreen: Int,
  expectedBlue: Int,
) {
  assertThat((color shr 16) and 0xff).isWithin(1).of(expectedRed)
  assertThat((color shr 8) and 0xff).isWithin(1).of(expectedGreen)
  assertThat(color and 0xff).isWithin(1).of(expectedBlue)
}

private fun IntArray.pixelAt(x: Int, y: Int): Int {
  return this[y * BLAZE_FACE_INPUT_SIZE + x]
}
