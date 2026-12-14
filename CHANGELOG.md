# Changelog

## 2.0.0

### ⚠️ Breaking Changes

- **`FaceDetector.close()` 重命名为 `FaceDetector.release()`**：调用方请改用 `detector.release()`，自定义实现和测试替身需改为实现 `release()` 并重新编译。

### ✨ Improvements

- **支持通过 JitPack 引入**：使用 `com.github.zj565061763:face-detector` 坐标，版本号填写 Git 标签。

### 🐛 Bug Fixes

- **修复 `kotlin_module` 文件名冲突**：此前 AAR 中的 `META-INF/lib_release.kotlin_module` 可能与其他库重名，现改为 `META-INF/com.sd.lib.facedetector_release.kotlin_module`。
- **修复 Maven POM 的源码检出地址**：使 Maven SCM 工具可通过 HTTPS 从 GitHub 检出源码。

### Migration

```kotlin
// 1.1.0
detector.close()

// 2.0.0
detector.release()
```
