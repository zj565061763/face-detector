package com.sd.lib.facedetector

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4
import kotlin.math.ln

/** BlazeFace 后处理逻辑的 JVM 单元测试。 */
@RunWith(JUnit4::class)
class BlazeFacePostProcessorTest {
  @Test
  fun anchors_matchShortRangeModelLayout() {
    assertThat(BlazeFacePostProcessor.anchorCount()).isEqualTo(896)
    assertAnchor(0, 0.03125f, 0.03125f)
    assertAnchor(511, 0.96875f, 0.96875f)
    assertAnchor(512, 0.0625f, 0.0625f)
  }

  @Test
  fun process_decodesAndMergesOverlappingBoxes() {
    val boxes = FloatArray(896 * 16)
    val scores = lowScores()
    setBox(boxes, 0, 0.0f, 0.0f, 64.0f, 64.0f)
    setBox(boxes, 1, 12.8f, 0.0f, 64.0f, 64.0f)
    scores[0] = logit(0.8f)
    scores[1] = logit(0.6f)

    val result = process(boxes, scores, minConfidence = 0.5f, suppressionThreshold = 0.3f)

    assertThat(result).hasSize(1)
    assertThat(result[0].confidence).isWithin(0.00001f).of(0.8f)
    assertThat(result[0].left).isWithin(0.00001f).of(-0.17589286f)
    assertThat(result[0].right).isWithin(0.00001f).of(0.32410714f)
  }

  @Test
  fun process_filtersLowConfidenceAndReturnsResultsByConfidence() {
    val boxes = FloatArray(896 * 16)
    val scores = lowScores()
    setBox(boxes, 0, 0.0f, 0.0f, 16.0f, 16.0f)
    setBox(boxes, 510, 0.0f, 0.0f, 16.0f, 16.0f)
    scores[0] = logit(0.9f)
    scores[510] = logit(0.8f)

    val result = process(boxes, scores, minConfidence = 0.5f, suppressionThreshold = 0.3f)

    assertThat(result).hasSize(2)
    assertThat(result[0].confidence).isGreaterThan(0.89f)
    assertThat(result[1].confidence).isWithin(0.00001f).of(0.8f)
  }

  @Test
  fun process_thresholdOneDisablesSuppression() {
    val boxes = FloatArray(896 * 16)
    val scores = lowScores()
    setBox(boxes, 0, 0.0f, 0.0f, 64.0f, 64.0f)
    setBox(boxes, 1, 12.8f, 0.0f, 64.0f, 64.0f)
    scores[0] = logit(0.8f)
    scores[1] = logit(0.6f)

    val result = process(boxes, scores, minConfidence = 0.5f, suppressionThreshold = 1.0f)

    assertThat(result).hasSize(2)
  }

  @Test
  fun process_ignoresNonFiniteScoresWithoutSuppressingValidBox() {
    val boxes = FloatArray(896 * 16)
    setBox(boxes, 0, 0.0f, 0.0f, 64.0f, 64.0f)
    setBox(boxes, 1, 0.0f, 0.0f, 64.0f, 64.0f)

    listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY).forEach { nonFiniteScore ->
      val scores = lowScores()
      scores[0] = nonFiniteScore
      scores[1] = logit(0.8f)

      val result = process(boxes, scores, minConfidence = 0.5f, suppressionThreshold = 0.3f)

      assertThat(result).hasSize(1)
      assertThat(result[0].confidence).isWithin(0.00001f).of(0.8f)
    }
  }

  @Test
  fun process_ignoresNonFiniteCoordinatesWithoutSuppressingValidBox() {
    val boxes = FloatArray(896 * 16)
    val scores = lowScores()
    setBox(boxes, 0, Float.POSITIVE_INFINITY, 0.0f, 64.0f, 64.0f)
    setBox(boxes, 1, 0.0f, 0.0f, 64.0f, 64.0f)
    scores[0] = logit(0.9f)
    scores[1] = logit(0.8f)

    val result = process(boxes, scores, minConfidence = 0.5f, suppressionThreshold = 0.3f)

    assertThat(result).hasSize(1)
    assertThat(result[0].confidence).isWithin(0.00001f).of(0.8f)
  }

  @Test
  fun process_filtersOutOfBoundsBoxBeforeItSuppressesValidBox() {
    val boxes = FloatArray(896 * 16)
    val scores = lowScores()
    // 0 号框为 [-1.0, -0.1]，完全位于图片左侧；1 号框为 [-0.5, 0.1]，跨越图片边界。
    // 两者 IoU 大于 0.3；如果图片外框参与 NMS，合并后的框仍在图片外，有效框会一并丢失。
    setBox(boxes, 0, -74.4f, 28.0f, 115.2f, 64.0f)
    setBox(boxes, 1, -29.6f, 28.0f, 76.8f, 64.0f)
    scores[0] = logit(0.9f)
    scores[1] = logit(0.8f)

    val result = process(boxes, scores, minConfidence = 0.5f, suppressionThreshold = 0.3f)

    assertThat(result).hasSize(1)
    assertThat(result[0].confidence).isWithin(0.00001f).of(0.8f)
    assertThat(result[0].left).isWithin(0.00001f).of(-0.5f)
    assertThat(result[0].right).isWithin(0.00001f).of(0.1f)
  }

  @Test
  fun process_preservesBoxAtMinimumClippedConfidence() {
    val boxes = FloatArray(896 * 16)
    val scores = FloatArray(896) { Float.NaN }
    setBox(boxes, 0, 0.0f, 0.0f, 2.0f, 2.0f)
    scores[0] = -100.0f

    val result = process(boxes, scores, minConfidence = 0.0f, suppressionThreshold = 0.3f)

    assertThat(result).hasSize(1)
    assertThat(result[0].left).isWithin(0.000001f).of(0.0234375f)
    assertThat(result[0].top).isWithin(0.000001f).of(0.0234375f)
    assertThat(result[0].right).isWithin(0.000001f).of(0.0390625f)
    assertThat(result[0].bottom).isWithin(0.000001f).of(0.0390625f)
  }

  private fun assertAnchor(index: Int, expectedX: Float, expectedY: Float) {
    val anchor = BlazeFacePostProcessor.anchorAt(index)
    assertThat(anchor.first).isWithin(0.000001f).of(expectedX)
    assertThat(anchor.second).isWithin(0.000001f).of(expectedY)
  }

  private fun lowScores(): FloatArray = FloatArray(896) { -100.0f }

  private fun overlapsImage(detection: NormalizedDetection): Boolean =
    detection.right > 0.0f &&
      detection.bottom > 0.0f &&
      detection.left < 1.0f &&
      detection.top < 1.0f

  private fun process(
    boxes: FloatArray,
    scores: FloatArray,
    minConfidence: Float,
    suppressionThreshold: Float,
  ): List<NormalizedDetection> = BlazeFacePostProcessor.process(
    rawBoxes = boxes,
    rawScores = scores,
    minConfidence = minConfidence,
    suppressionThreshold = suppressionThreshold,
    candidateFilter = ::overlapsImage,
  ).toList()

  private fun setBox(
    boxes: FloatArray,
    index: Int,
    centerX: Float,
    centerY: Float,
    width: Float,
    height: Float,
  ) {
    val offset = index * 16
    boxes[offset] = centerX
    boxes[offset + 1] = centerY
    boxes[offset + 2] = width
    boxes[offset + 3] = height
  }

  private fun logit(probability: Float): Float = ln(probability / (1.0f - probability))
}
