[![Maven Central](https://img.shields.io/maven-central/v/io.github.zj565061763.android/face)](https://central.sonatype.com/search?q=g:io.github.zj565061763.android+face)

# Gradle

```kotlin
implementation("io.github.zj565061763.android:face:$version")
```

# 使用方式

默认检测器使用 LiteRT，完全在设备本地运行。`faceBox` 使用相对于原始输入位图的像素坐标。

```kotlin
val detector = FaceDetector.create(context)

// detect() 是阻塞操作，请在工作线程中调用。
val faces = detector.detect(bitmap)
faces.forEach { face ->
  val box = face.faceBox
  // box.left, box.top, box.right, box.bottom
}

detector.close()
```

内置的 BlazeFace 模型适合检测近距离（约两米以内）且在画面中较为明显的人脸。
