package com.sd.lib.facedetector

import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

private const val SCORE_CLIPPING_THRESHOLD = 100.0f

internal object BlazeFacePostProcessor {
  private val _anchors: List<Anchor> = generateAnchors()

  /** 解码模型输出并对有效候选框执行加权 NMS，按置信度降序产出归一化检测框 */
  fun process(
    rawBoxes: FloatArray,
    rawScores: FloatArray,
    minConfidence: Float,
    suppressionThreshold: Float,
    candidateFilter: (NormalizedDetection) -> Boolean,
  ): Sequence<NormalizedDetection> {
    require(rawBoxes.size == BLAZE_FACE_NUM_BOXES * BLAZE_FACE_NUM_COORDS) {
      "Expected ${BLAZE_FACE_NUM_BOXES * BLAZE_FACE_NUM_COORDS} face box values, but received ${rawBoxes.size}"
    }
    require(rawScores.size == BLAZE_FACE_NUM_BOXES) {
      "Expected $BLAZE_FACE_NUM_BOXES confidence scores, but received ${rawScores.size}"
    }

    val decoded = ArrayList<NormalizedDetection>()
    for (index in 0 until BLAZE_FACE_NUM_BOXES) {
      val rawScore = rawScores[index]
      if (!rawScore.isFinite()) continue
      val confidence = sigmoid(rawScore)
      if (confidence < minConfidence) continue

      val offset = index * BLAZE_FACE_NUM_COORDS
      val anchor = _anchors[index]
      val centerX = rawBoxes[offset] / BLAZE_FACE_INPUT_SIZE + anchor.centerX
      val centerY = rawBoxes[offset + 1] / BLAZE_FACE_INPUT_SIZE + anchor.centerY
      val width = rawBoxes[offset + 2] / BLAZE_FACE_INPUT_SIZE
      val height = rawBoxes[offset + 3] / BLAZE_FACE_INPUT_SIZE
      if (
        !centerX.isFinite() ||
        !centerY.isFinite() ||
        !width.isFinite() ||
        !height.isFinite() ||
        width <= 0.0f ||
        height <= 0.0f
      ) {
        continue
      }

      val detection = NormalizedDetection(
        left = centerX - width / 2.0f,
        top = centerY - height / 2.0f,
        right = centerX + width / 2.0f,
        bottom = centerY + height / 2.0f,
        confidence = confidence,
      )
      if (candidateFilter(detection)) decoded += detection
    }

    return weightedNonMaxSuppression(
      detections = decoded.sortedByDescending(NormalizedDetection::confidence),
      threshold = suppressionThreshold,
    )
  }

  internal fun anchorCount(): Int {
    return _anchors.size
  }

  internal fun anchorAt(index: Int): Pair<Float, Float> {
    val anchor = _anchors[index]
    return anchor.centerX to anchor.centerY
  }
}

internal data class NormalizedDetection(
  val left: Float,
  val top: Float,
  val right: Float,
  val bottom: Float,
  val confidence: Float,
)

private data class Anchor(
  val centerX: Float,
  val centerY: Float,
)

private fun generateAnchors(): List<Anchor> {
  val result = ArrayList<Anchor>(BLAZE_FACE_NUM_BOXES)
  appendAnchorGrid(result, gridSize = 16, anchorsPerCell = 2)
  appendAnchorGrid(result, gridSize = 8, anchorsPerCell = 6)
  check(result.size == BLAZE_FACE_NUM_BOXES)
  return result
}

private fun appendAnchorGrid(
  destination: MutableList<Anchor>,
  gridSize: Int,
  anchorsPerCell: Int,
) {
  for (y in 0 until gridSize) {
    for (x in 0 until gridSize) {
      val centerX = (x + 0.5f) / gridSize
      val centerY = (y + 0.5f) / gridSize
      repeat(anchorsPerCell) {
        destination += Anchor(centerX, centerY)
      }
    }
  }
}

/** 按置信度加权合并 IoU 超过 [threshold] 的候选框 */
private fun weightedNonMaxSuppression(
  detections: List<NormalizedDetection>,
  threshold: Float,
): Sequence<NormalizedDetection> {
  return sequence {
    var remaining = detections
    while (remaining.isNotEmpty()) {
      val reference = remaining.first()
      val overlapping = ArrayList<NormalizedDetection>()
      val retained = ArrayList<NormalizedDetection>()
      for (candidate in remaining) {
        // 包含参考框自身，使 threshold=1.0 时仅关闭抑制而不丢弃自身
        if (candidate === reference || intersectionOverUnion(reference, candidate) > threshold) {
          overlapping += candidate
        } else {
          retained += candidate
        }
      }

      // 用 Double 累加，避免极小置信度相乘时 Float 下溢
      var totalScore = 0.0
      var left = 0.0
      var top = 0.0
      var right = 0.0
      var bottom = 0.0
      for (candidate in overlapping) {
        val score = candidate.confidence.toDouble()
        totalScore += score
        left += candidate.left * score
        top += candidate.top * score
        right += candidate.right * score
        bottom += candidate.bottom * score
      }
      val result = NormalizedDetection(
        left = (left / totalScore).toFloat(),
        top = (top / totalScore).toFloat(),
        right = (right / totalScore).toFloat(),
        bottom = (bottom / totalScore).toFloat(),
        confidence = reference.confidence,
      )
      remaining = retained
      yield(result)
    }
  }
}

private fun intersectionOverUnion(
  first: NormalizedDetection,
  second: NormalizedDetection,
): Float {
  val intersectionWidth = max(0.0f, min(first.right, second.right) - max(first.left, second.left))
  val intersectionHeight = max(0.0f, min(first.bottom, second.bottom) - max(first.top, second.top))
  val intersection = intersectionWidth * intersectionHeight
  if (intersection <= 0.0f) return 0.0f

  val firstArea = max(0.0f, first.right - first.left) * max(0.0f, first.bottom - first.top)
  val secondArea = max(0.0f, second.right - second.left) * max(0.0f, second.bottom - second.top)
  val union = firstArea + secondArea - intersection
  return if (union > 0.0f) intersection / union else 0.0f
}

private fun sigmoid(value: Float): Float {
  val clipped = value.coerceIn(-SCORE_CLIPPING_THRESHOLD, SCORE_CLIPPING_THRESHOLD)
  return (1.0 / (1.0 + exp(-clipped.toDouble()))).toFloat()
}
