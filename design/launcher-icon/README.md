# 研序启动图标

深松绿背景、暖白展开书页、金色向上折页。移除旧图标的小字形，使用可随分辨率缩放的原生 Android 矢量；图形不包含外框，裁切交给系统桌面。

## 资产与接入

- `concept.png`：内置 imagegen 生成的透明背景概念稿，原始文件未做栅格编辑。
- `yanxu-icon.svg` / `yanxu-icon.png`：按实际 Android 前景路径导出的圆角展示图；PNG 为 512 × 512。
- `preview.png`：圆角、圆形、主题单色、64/48/32px 预览。展示图的背景色用于说明主题图标，实际主题色由系统决定。
- `render_preview.py`：从实际 Android 前景 XML 读取路径与渐变，使用本机 Edge 无头渲染展示图；仅使用 Python 标准库。
- `app/src/main/res/drawable/ic_launcher_{background,foreground,monochrome}.xml`：背景、前景和主题单色层。
- `app/src/main/res/mipmap-anydpi-v26/` 与 `mipmap-anydpi-v33/`：普通及圆形自适应图标；API 33 增加 monochrome。
- `app/src/main/res/drawable/ic_yanxu.xml`：通知栏使用的透明底单色书页，与桌面图标共用图形。
- `app/src/main/AndroidManifest.xml`：启动图标和 roundIcon 引用新 mipmap 资源。

前景采用 108 × 108 坐标，图案位于中心安全区域；尺寸、分层和主题图标依据 [Android 自适应图标文档](https://developer.android.com/develop/ui/compose/system/icon_design_adaptive)。

## 本轮验证

- aapt2 35.0.0 编译全部资源，并使用 Android 36 android.jar 链接通过。独立链接时仅在本地临时 manifest 补上 Gradle 通常提供的 package；未修改源码的包名配置。
- 读取编译后的 manifest 与 API 33 图标 XML，确认 icon、roundIcon、foreground、background、monochrome 均指向有效资源。
- 检查圆形、圆角、主题单色和 64/48/32px 展示图；图形无裁切，书页保持可辨认。
- 本轮仅交付图标源码与设计资产，未更新版本号、未覆盖其他开发进程的 dist 安装包，也未声称完成手机安装验证。重新构建安装包后才会更新手机桌面图标。

## 生成记录

使用内置 `image_gen.imagegen`，`transparent_background=true`，未引用其他图片。以下为生成概念稿的完整提示词；实际 Android 成品按上面的矢量文件为准。

```text
Use case: logo-brand. Asset type: production Android adaptive launcher icon FOREGROUND layer for the Chinese study app 研序 (YanXu), a calm, refined personal university study planner. Generate a single finished original logo mark, not a presentation, not multiple concepts. Genuine transparent background, square 1024x1024 canvas. In the center, a beautifully proportioned warm ivory open book: two generous sculpted geometric page shapes form a subtle ascending Y / valley silhouette. A single small elegant warm muted-gold bookmark or rising page-fold above the inner right page suggests progress, not a star or sparkle. Sophisticated contemporary editorial identity, minimal, confident, warm, softly rounded corners, precise optical balance. Flat vector-like filled silhouettes with very restrained soft depth where the two pages meet; no outlines, no thin details. Use ivory #FFF7E6 and warm gold #DDB773 only, designed to sit over a deep pine green #173F38 background supplied separately by Android; do NOT generate the green backdrop. The full visible symbol including the small gold accent must fit in the central 56 percent width and 54 percent height of the canvas, with ample genuinely transparent padding on all sides, suitable for the Android adaptive-icon safe zone. Readable instantly at 48 pixels. No Chinese characters, no Latin text, no lettering, no border, no rounded-square tile, no enclosing circle, no mockup, no phone, no watermark, no chrome, no photorealistic objects. One coherent iconic book-and-ascent mark only.
```

该段为设计生成记录，不是后续开发任务提示词。后续开发须继续遵守仓库根目录 `GIT_WORKFLOW.md`，保护并备份其他开发者改动。
