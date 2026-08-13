package com.sd.lib.facedetector;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.List;
import kotlin.Pair;
import org.junit.Test;

/** BlazeFace 后处理逻辑的 JVM 单元测试。 */
public class BlazeFacePostProcessorTest {
  @Test
  public void anchors_matchShortRangeModelLayout() {
    assertEquals(896, BlazeFacePostProcessor.INSTANCE.anchorCount$lib_debug());
    assertAnchor(0, 0.03125f, 0.03125f);
    assertAnchor(511, 0.96875f, 0.96875f);
    assertAnchor(512, 0.0625f, 0.0625f);
  }

  @Test
  public void process_decodesAndMergesOverlappingBoxes() {
    float[] boxes = new float[896 * 16];
    float[] scores = lowScores();
    setBox(boxes, 0, 0.0f, 0.0f, 64.0f, 64.0f);
    setBox(boxes, 1, 12.8f, 0.0f, 64.0f, 64.0f);
    scores[0] = logit(0.8f);
    scores[1] = logit(0.6f);

    List<NormalizedDetection> result = BlazeFacePostProcessor.INSTANCE.process(
        boxes, scores, 0.5f, 0.3f, 10);

    assertEquals(1, result.size());
    assertEquals(0.8f, result.get(0).getConfidence(), 0.00001f);
    assertEquals(-0.17589286f, result.get(0).getLeft(), 0.00001f);
    assertEquals(0.32410714f, result.get(0).getRight(), 0.00001f);
  }

  @Test
  public void process_filtersLowConfidenceAndHonorsMaxFaces() {
    float[] boxes = new float[896 * 16];
    float[] scores = lowScores();
    setBox(boxes, 0, 0.0f, 0.0f, 16.0f, 16.0f);
    setBox(boxes, 510, 0.0f, 0.0f, 16.0f, 16.0f);
    scores[0] = logit(0.9f);
    scores[510] = logit(0.8f);

    List<NormalizedDetection> result = BlazeFacePostProcessor.INSTANCE.process(
        boxes, scores, 0.5f, 0.3f, 1);

    assertEquals(1, result.size());
    assertTrue(result.get(0).getConfidence() > 0.89f);
  }

  @Test
  public void process_thresholdOneDisablesSuppression() {
    float[] boxes = new float[896 * 16];
    float[] scores = lowScores();
    setBox(boxes, 0, 0.0f, 0.0f, 64.0f, 64.0f);
    setBox(boxes, 1, 12.8f, 0.0f, 64.0f, 64.0f);
    scores[0] = logit(0.8f);
    scores[1] = logit(0.6f);

    List<NormalizedDetection> result = BlazeFacePostProcessor.INSTANCE.process(
        boxes, scores, 0.5f, 1.0f, 10);

    assertEquals(2, result.size());
  }

  @Test
  public void process_ignoresNonFiniteScoreWithoutSuppressingValidBox() {
    float[] boxes = new float[896 * 16];
    float[] scores = lowScores();
    setBox(boxes, 0, 0.0f, 0.0f, 64.0f, 64.0f);
    setBox(boxes, 1, 0.0f, 0.0f, 64.0f, 64.0f);
    scores[0] = Float.NaN;
    scores[1] = logit(0.8f);

    List<NormalizedDetection> result = BlazeFacePostProcessor.INSTANCE.process(
        boxes, scores, 0.5f, 0.3f, 10);

    assertEquals(1, result.size());
    assertEquals(0.8f, result.get(0).getConfidence(), 0.00001f);
  }

  @Test
  public void process_ignoresNonFiniteCoordinatesWithoutSuppressingValidBox() {
    float[] boxes = new float[896 * 16];
    float[] scores = lowScores();
    setBox(boxes, 0, Float.POSITIVE_INFINITY, 0.0f, 64.0f, 64.0f);
    setBox(boxes, 1, 0.0f, 0.0f, 64.0f, 64.0f);
    scores[0] = logit(0.9f);
    scores[1] = logit(0.8f);

    List<NormalizedDetection> result = BlazeFacePostProcessor.INSTANCE.process(
        boxes, scores, 0.5f, 0.3f, 10);

    assertEquals(1, result.size());
    assertEquals(0.8f, result.get(0).getConfidence(), 0.00001f);
  }

  private void assertAnchor(int index, float expectedX, float expectedY) {
    Pair<Float, Float> anchor = BlazeFacePostProcessor.INSTANCE.anchorAt$lib_debug(index);
    assertEquals(expectedX, anchor.getFirst(), 0.000001f);
    assertEquals(expectedY, anchor.getSecond(), 0.000001f);
  }

  private float[] lowScores() {
    float[] scores = new float[896];
    java.util.Arrays.fill(scores, -100.0f);
    return scores;
  }

  private void setBox(
      float[] boxes,
      int index,
      float centerX,
      float centerY,
      float width,
      float height) {
    int offset = index * 16;
    boxes[offset] = centerX;
    boxes[offset + 1] = centerY;
    boxes[offset + 2] = width;
    boxes[offset + 3] = height;
  }

  private float logit(float probability) {
    return (float) Math.log(probability / (1.0f - probability));
  }
}
