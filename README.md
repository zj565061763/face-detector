[![Maven Central](https://img.shields.io/maven-central/v/io.github.zj565061763.android/face-detector)](https://central.sonatype.com/search?q=g:io.github.zj565061763.android+face-detector)

# Gradle

```kotlin
implementation("io.github.zj565061763.android:face-detector:$version")
```

# 使用方式

默认检测器使用 LiteRT，完全在设备本地运行。`faceBox` 使用相对于原始输入位图的像素坐标。

```kotlin
val detector = FaceDetector.create()

// init() 会加载模型并创建 LiteRT，是阻塞操作。初始化异常会从这里直接抛出。
try {
  detector.init(context)
} catch (error: Exception) {
  detector.close()
  throw error // 或在这里处理初始化失败并结束当前流程
}

// detect() 也是阻塞操作，请在工作线程中调用。
val faces = detector.detect(bitmap)
faces.forEach { face ->
  val box = face.faceBox
  // box.left, box.top, box.right, box.bottom
}

detector.close()
```

可在创建时调整最低置信度和最大返回数量：

```kotlin
val detector = FaceDetector.create(
  minConfidence = 0.5f,
  maxFaces = 5,
)
detector.init(context)
```

CameraX 的分析帧像素通常尚未按显示方向旋转。可以直接传入
`ImageProxy.imageInfo.rotationDegrees`；检测器会在模型预处理时应用旋转，但返回框仍属于
原始 Bitmap 坐标系，便于继续映射到预览：

```kotlin
val faces = detector.detect(bitmap, imageProxy.imageInfo.rotationDegrees)
```

内置的 BlazeFace 模型适合检测近距离（约两米以内）且在画面中较为明显的人脸。
