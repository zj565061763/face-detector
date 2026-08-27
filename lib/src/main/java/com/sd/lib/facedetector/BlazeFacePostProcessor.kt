package com.sd.lib.facedetector

import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

/** MediaPipe 短距离 BlazeFace 模型的后处理器。 */
internal object BlazeFacePostProcessor {
  private const val SCORE_CLIPPING_THRESHOLD = 100.0f

  private val _anchors: List<Anchor> = generateAnchors()

  /**
   * 解码模型输出，仅让 [candidateFilter] 接受的候选框参与加权抑制，并按置信度从高到低
   * 惰性产出结果。
   */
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
      // reverse_output_order=true 时，输出顺序为：中心点 X、中心点 Y、宽、高。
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

  internal fun anchorCount(): Int = _anchors.size

  internal fun anchorAt(index: Int): Pair<Float, Float> =
    _anchors[index].let { it.centerX to it.centerY }

  private fun sigmoid(value: Float): Float {
    val clipped = value.coerceIn(-SCORE_CLIPPING_THRESHOLD, SCORE_CLIPPING_THRESHOLD)
    return (1.0 / (1.0 + exp(-clipped.toDouble()))).toFloat()
  }

  /** 实现与 MediaPipe 一致的置信度加权 IoU 抑制。 */
  private fun weightedNonMaxSuppression(
    detections: List<NormalizedDetection>,
    threshold: Float,
  ): Sequence<NormalizedDetection> = sequence {
    var remaining = detections
    while (remaining.isNotEmpty()) {
      val reference = remaining.first()
      val overlapping = ArrayList<NormalizedDetection>()
      val retained = ArrayList<NormalizedDetection>()
      for (candidate in remaining) {
        // 始终处理参考框本身。这样阈值为 1.0 时表示关闭抑制，而不会丢弃检测框。
        if (candidate === reference || intersectionOverUnion(reference, candidate) > threshold) {
          overlapping += candidate
        } else {
          retained += candidate
        }
      }

      // 使用 Double 避免 minConfidence=0 时极小置信度与坐标相乘发生 Float 次正规数下溢。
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
        // 与 MediaPipe 保持一致，合并后保留最高分候选框的置信度。
        confidence = reference.confidence,
      )
      remaining = retained
      // 按置信度从高到低惰性产出，让调用方可以在过滤无效坐标后再限制返回数量。
      yield(result)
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

  /**
   * 短距离模型的每个步长为 8 的网格包含 2 个锚点，
   * 每个步长为 16 的网格包含 6 个锚点；所有锚点的固定宽高均为 1。
   */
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

  private data class Anchor(
    val centerX: Float,
    val centerY: Float,
  )
}

internal data class NormalizedDetection(
  val left: Float,
  val top: Float,
  val right: Float,
  val bottom: Float,
  val confidence: Float,
)
