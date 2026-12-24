# 条码扫描器

一个轻量的安卓条码扫描 App：打开即扫，识别结果保存在列表里，支持一维码与二维码双模式、多条码选择、扫码提示音，附带相册识码、手电筒、批量复制与导出。

[English README](README_en.md)

## 功能

- **实时相机扫描**：启动即开相机，对准条码自动识别，识别成功有「滴」提示音
- **一维码 / 二维码双模式**：扫描框形状随模式切换
  - 一维码模式：横向长条扫描框，适合商品条形码
  - 二维码模式：方形扫描框，适合 QR 码
- **多条码选择**：画面里出现多个条码时，弹窗列出所有识别结果，点选你要的那一个
- **结果文本框**：每识别一个自动追加一行，自动滚动到底部；关闭 App 不丢，重开还在
- **复制全部 / 清空**：一键复制所有结果，清空重扫
- **保存到手机**：导出为 txt 文件，保存到「下载/BarcodeScanner」目录
- **相册识码**：从相册选一张条码照片直接识别（同样支持多码选择）
- **手电筒**：暗光环境下一键补光

## 截图

![主界面](https://github.com/Jupiter1028/barcode-scanner/raw/main/screenshots/app-v1.0.12.jpg)

## 下载安装

1. 从 [Releases 页面](https://github.com/Jupiter1028/barcode-scanner/releases/latest) 下载 `app-debug.apk`（云端构建产物，始终是最新版）
2. 传到手机（微信文件传输助手 / QQ / 数据线均可），点击安装
3. 若系统提示「禁止安装」：进入 设置 → 允许安装未知来源应用 → 允许
4. 打开 App，允许相机权限即可使用

> 也可从 [`apk` 分支](https://github.com/Jupiter1028/barcode-scanner/blob/apk/build/app-debug.apk)直接下载同一份 APK。

> 本 APK 为 debug 签名版，未做代码混淆，体积较大但功能完整；国内主流手机均可直接安装。

## 从源码构建

### 方式一：云端构建（推荐）

代码推送到 `main` 分支后会自动触发 GitHub Actions 构建，构建产物会：

- 上传为构建 Artifact（ Actions 页面可下载）
- 提交到 `apk` 分支的 `build/app-debug.apk`，可直接下载

### 方式二：本地构建

需要 JDK 17 与 Android SDK（platform 34、build-tools 34）：

```bash
./gradlew assembleDebug
# 产物：app/build/outputs/apk/debug/app-debug.apk
```

## 项目结构

```
barcode-scanner/
├── app/
│   ├── build.gradle.kts          # 应用模块构建与依赖
│   └── src/main/
│       ├── AndroidManifest.xml   # 权限与 Activity 声明
│       ├── java/com/jupiter/barcodescanner/
│       │   └── MainActivity.kt   # 全部界面与扫描逻辑
│       └── res/
│           ├── drawable/         # 扫描框、手电筒、相册图标
│           ├── layout/          # 主界面布局
│           └── values/          # 应用名称与主题
├── build.gradle.kts             # 根项目插件版本
├── settings.gradle.kts
└── .github/workflows/build-apk.yml  # GitHub Actions 云端构建
```

## 技术栈

| 组件 | 说明 |
| --- | --- |
| 语言 | Kotlin，JVM 17 |
| 相机 | Jetpack CameraX（Preview + ImageAnalysis） |
| 识别引擎 | Google ML Kit Barcode Scanning（内置模型，离线可用） |
| UI | ConstraintLayout + Material Components |

## 权限说明

| 权限 | 用途 |
| --- | --- |
| `CAMERA` | 实时相机扫描，仅在扫码时使用 |

不收集、不上传任何数据；识别完全在本地完成，结果仅保存在你自己的手机里。

## 常见问题

- **安装时提示「应用有风险」**：本 APK 未上架商店，debug 签名属于正常现象，按系统提示继续安装即可。
- **听不到提示音**：确认手机媒体音量未静音；提示音走系统提示音通道。
- **扫码框形状**：点右上角「一维码 / 二维码」按钮切换模式，扫描框会随之变成横向长条或方形。
- **多个条码总弹选择框**：这是预期行为，方便从一堆条码里挑出你要的那一个；点选后即记入文本框。

## 许可证

MIT License，欢迎自取与改造。
