# 2.0.27 入口导航候选交付

本轮完成原生Material3入口导航迁移，候选2.0.27 / versionCode 70；正式2.0.26与dist发行清单保持原样，UI分支未合main、未发布。

## 包与源码

- 分支：task/ui-entry-navigation-20261025，仓库https://github.com/ch15-55/learn-app.git。
- 主APK来源：521e9a3516e28f941f3b93d7d180fd60c142f923，APK内Git元数据相同；之后只改截图测试和交接文档。
- 本地包：`build/ui-entry-navigation-20261025/app/outputs/apk/release/app-release.apk`，20,759,890字节。
- SHA-256：`00069dc946466f8c59edf96705572130bfbd1fb99f54509339eb59b2f0767dcd`。
- 产品输入220/220与来源提交一致，差异0；release指纹`78c74a535da7a46423869500007212cb54f83e3e08a6687c8b38a26311c2ca31`。
- 最终截图测试来源99d7a4c692d586d19a5714725127a9da234b5113，device输入109文件；unit输入102文件保持不变。测试包单独重建，主APK未重打。
- 原正式26 SHA-256仍为`8a3340d58d8c95d5132f2ec80519f2eed02cd7d71d2e3545734057532306f90a`。

## 迁移与覆盖

[逐项清单](entry-inventory.md)与[页面对照](page-migration.md)记录原入口及新位置。原静态入口66/66，新增AI数据菜单1/1，共67/67实际进入、返回。任务分区3/3、长表单8/8、内部页面19/19另计；不把目录数量当成全部业务状态的覆盖率。

今日保留焦点任务、少量进度和学习清单；计划保留近14天任务；复盘、我的、工具改分组入口；长表单、笔记、附件、书签和错题详情进入独立页。底栏只在今日、计划、复盘、我的四个根页显示。原高数图、C++追踪、计组计网工具保留，补齐提示词漏列的功能。

返回保留搜索、筛选、菜单滚动和草稿；选择器用SavedStateHandle回传，迟到保存按页面身份关闭。AI通用备份进入同时含导出/恢复的菜单；提醒保留日结。任务、小测、计时、小组件、原保存校验和备份调用契约保留；没有改DAO、schema、学习JSON、题卷身份、判分和复习间隔。

## 实跑结果

下列数据均对应上述同一主APK，原始证据在`build/ui-entry-navigation-20261025/`；没有继承旧包通过。设备为本线独占API33模拟器5590/5592。

| 检查 | 已读/期望与结果 | 原始依据 |
|---|---|---|
| JVM debug | 100/100 XML，754/754用例，失败0、错误0、跳过0 | app/test-results/testDebugUnitTest/ |
| lint debug | 1/1 XML，错误0、警告35、提示2；与原基线相同 | app/reports/lint-results-debug.xml |
| 设备导航与业务 | 10/10，无失败 | final-navigation.log |
| 正式26→候选27升级读回 | 1/1，无失败 | final-upgrade.log、final-upgrade-logcat.log |
| 自然进程死亡恢复 | 4/4，missing0，无活动instrumentation | process-death-verified.json、process-natural-before/restored.xml |
| 候选截图设备用例 | 2/2，无失败；与导航/升级合计13/13个选定用例 | final-screenshots-presented.log |

设备导航含原完成学习/书签/复习安排断言，六种AI真实结果按钮点击和返回同会话/草稿，旋转、菜单滚动、系统返回、搜索和真实Room阻塞下迟到保存。AI使用本地工具结果夹具，未调用模型。

升级case=ui27-final-front-c：protectedTasks5/5、attempts4/4、sessions1/1、versions77/77、files2/2，故意缺成绩反例1/1被拒；图片实际解码、PDF实际读取。覆盖安装后首次启动，再强停启动验证；未卸载或在升级段清库。正式26种子测试另计，不充当候选用例。

自然进程验收先在独立App中读回已保存笔记，回HOME并核对包PID后kill：12938→13193，页面、草稿恢复且APK同SHA。系统activity完整dump有效，无活动instrumentation。此前在instrumentation内kill触发系统强停清栈，作为失败测试协议保留，没有算通过。

## 截图

原始PNG：改前`screenshots-before-stable/`72/72，改后`screenshots-after-stable/`90/90，均在本批build目录；独立解码162/162，遗漏0，同名配对72/72尺寸一致。改前来源正式26（before-visible-r2-final），改后来源上述候选（after-presented-final）。改前采集用例final-before-visible-r2.log 1/1另计，不计入候选13项。

今日、计划、复盘、我的、工具、设置、错题列表/详情7/7类页面，空/有记录×浅/深色×正常/1.6倍字号竖屏8种，加有记录浅/深色大字号横屏2种，共70图；浅/深色实际键盘2图，共72。候选另含任务、笔记、照片、书签四类布局16图和笔记键盘2图，共90。

人工看完改前10/10、改后14/14组联系表，分别位于`qa-before-final/`、`qa-sheets/`；另查看设置、错题空态和进程恢复原尺寸图。大字号横屏任务名和主按钮同时可见；长表单改为整页，键盘上方保留操作区，详情不再叠压父页。

两份合成档案输入哈希2/2固定，未用私人数据；设备时钟持续运行，自动排程的派生任务/时段会刷新，不以图片像素差异证明业务数据不变或性能提升。静态截图前后均关闭系统动画，采集后恢复原三项设置及font_scale=1.0。旧版横屏错题按钮因嵌套滚动不易点到，基线通过原按钮真实无障碍OnClick打开详情；只用于对照，不宣称旧版触控通过或本轮TalkBack已测。

保留截图误截父页、旧帧、旧嵌套滚动超时及HWUI崩溃反例。最终采集同时等待页面内容和实际Surface绘制，不把早期只有JUnit通过的错误画面计入本节。

## 复算与工具边界

JDK17，offline、max-workers=2、kotlin.incremental=false、yanxuTestBuildType=release；buildRoot和project-cache均在本批build内。

```powershell
python tools/release_input_hash.py --verify-commit 521e9a3516e28f941f3b93d7d180fd60c142f923
python build/ui-entry-navigation-20261025/verify_ui_delivery.py
python tools/check_repository_hygiene.py
python tools/git_backup_check.py
```

复算器读取原始JUnit XML、lint XML、instrumentation输出、图片实际解码/尺寸/文件集合、夹具哈希、自然进程报告及APK哈希，不以本文件作为通过依据。复算工具自测正例3/3、故意反例3/3；联系表工具图像及空集合检查正反各1/1；自然进程PID、边界与dump工具正例3/3、反例4/4。分批迁移工具正反锚点测试及失败日志留build。未抑制lint或放松业务断言。

## 未验及交付状态

真机、Android16、TalkBack实际朗读、真实DeepSeek、原生相机/系统SAF完整交互、所有长表单业务组合及七天连续使用未验；不从模拟器外推。旧版原生HWUI AnimationContext SIGSEGV及所有中间采集失败保留日志，不宣称根治旧偶发问题。

此为已测试候选包及源码交付，非正式发布。其他线原有未跟踪文档/图片保持原状；APK、数据库、夹具、原始截图和构建产物未上传Git。最终备份提交以任务分支远端SHA核对回执为准，区别于APK来源521e9a3。
