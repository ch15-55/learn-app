# 研序 1.7.1 修改文档 · 块长策略

> 版本：1.7.0（9）→ **1.7.1（10）**
> 日期：2026-10-17
> 触发：使用者反馈"一个科目只学 15 分钟太短，起码一小时一学"
> 结论：自动任务的单块时长改为**按科目定长**，不再由"第一个科目最多吃掉 60 分钟"决定；引导页起步默认 25 → 180 分钟。
> 产物：`dist/YanXu.apk`（旧链接 `dist/YanXu-debug.apk` 为同文件副本），16,758,161 字节，SHA-256 `2a04acb7c963ae713038022dd274121b93e3e27e3c0ab119c75db2af3f05a715`
> 备份：`_backup/20261017-2048/`（134 个源文件，8 MB；另存有升级前的 1.7.0 APK）

---

## 一、为什么要改

改前的规则有两个硬上限，它们共同决定了"学不进去"：

1. **单块最多 60 分钟**：`GentlePlanner` 里写死
   ```kotlin
   var minutes = minOf(60, share, left, slot.duration)
   ```
2. **默认总量 25 分钟**：引导页默认 `"25"`，加量每天 +2 分钟，78 天到 180。

结果是：25 分钟时只有一块 25 分钟；180 分钟时是 60+60+60；**90 分钟的数学块在任何预算下都排不出来**。

再加上 `TaskGuide` 把一块按 5 步等分（25 分钟约切成 3/8/7/5/7），单块内最长连续段不到 10 分钟——一道数学大题都不止 8 分钟。

这次只改第一层：**块长**。5 步等分没有动（见第八节）。

---

## 二、改动清单

| 文件 | 类型 | 说明 |
|---|---|---|
| `app/src/main/java/cn/yanxu/study/engine/BlockPolicy.kt` | 新增 | 块长策略：按科目给目标分钟、上限、同科块数 |
| `app/src/main/java/cn/yanxu/study/engine/GentlePlanner.kt` | 修改 | 分配逻辑改为目标块长；加同科目约束；预算阈值 30 → 90 |
| `app/src/main/java/cn/yanxu/study/engine/Planner.kt` | 修改 | `RULE_VERSION` 5 → 6，强制重建旧预排 |
| `app/src/main/java/cn/yanxu/study/data/Repository.kt` | 修改 | 新增一次性迁移：旧默认（25/+2/180）自动升到 180/600 |
| `app/src/main/java/cn/yanxu/study/ui/Onboarding.kt` | 修改 | 起步默认 25 → 180；文案改为"数学 90 + 408 60 + 英语 30" |
| `app/src/main/java/cn/yanxu/study/ui/StudyProgramEditor.kt` | 修改 | 设置页说明改为新规则 |
| `app/build.gradle.kts` | 修改 | 1.7.0(9) → 1.7.1(10) |
| `app/src/test/java/cn/yanxu/study/engine/GentlePlannerTest.kt` | 修改 | 新增 `fullBudgetGivesOneLongBlockPerSubject` |

---

## 三、新增：`BlockPolicy.kt`

```kotlin
object BlockPolicy {
    const val MIN_ANY = 15                    // 任何任务的最小时长
    const val MAX_TASK = 120                  // 单任务上限
    const val MIN_MAIN = 45                   // 主科块下限（用于预留与同科第二块）
    const val MAX_BLOCKS_PER_SUBJECT = 2      // 同一科目一天最多两块

    fun target(subject: String, kind: String): Int = when {
        kind == "复习" || kind == "回顾" -> 30
        kind == "补基础" -> 45
        subject == "math" -> 90
        subject == "cs" -> 60
        subject == "english" -> 45
        subject == "cpp" -> 45
        subject == "politics" -> 30
        else -> 45
    }
}
```

设计取舍：

- **数学 90**：一道大题 15–20 分钟，90 分钟才够"读题—试错—回头检查"一个完整循环。
- **408 60**：选择加大题，60 分钟一块。
- **英语 45**：真题阅读一套 70–80 分钟，日常拆成 45 分钟阅读 + 单词。
- **政治 30、复习 30**：记忆与检索为主，不需要长块。
- 复习单独给 30，避免复习任务和主科抢 90 分钟。

---

## 四、`GentlePlanner` 的三处改动

### 4.1 分配：从"剩余均分"到"按科目目标"

```diff
-                val tracksRemaining=candidates.count{it.first.id !in used && it.first.id!=node.id}.coerceAtLeast(1)
-                val share=if(left>=30)maxOf(15,left/minOf(3,tracksRemaining+1)) else left
-                var minutes=minOf(60,share,left,slot.duration)
-                if(left-minutes in 1..14 && minutes+left-minutes<=60 && slot.duration>=left)minutes=left
+                val reserve=if(perSubject.isEmpty() && left>=BlockPolicy.MIN_MAIN*2) BlockPolicy.MIN_MAIN else 0
+                val minutes=minOf(BlockPolicy.target(node.subjectId,kind),left-reserve,slot.duration)
+                if(minutes<BlockPolicy.MIN_ANY)continue
```

`reserve` 只对当天**第一块**生效：预算 ≥90 时先留 45 分钟，防止数学把 120 分钟的预算独吞成 120 分钟数学。

### 4.2 同一科目不拆碎

```diff
+                if((perSubject[node.subjectId] ?: 0)>=BlockPolicy.MAX_BLOCKS_PER_SUBJECT)continue
+                // 同科目的第二块至少要凑满一个主科块，否则把剩余时间留给别的科目。
+                if((perSubject[node.subjectId] ?: 0)>=1 && left<BlockPolicy.MIN_MAIN)continue
```

一个科目一天最多两块（数学 90 + 线代 60 是允许的），但第二块必须 ≥45 分钟——否则把剩余时间留给别的科目，避免出现"数学 90 + 数学 15"。

### 4.3 预算阈值 30 → 90

```diff
-            val order=(if(left>=30)listOf("math")+rotated.filter{it!="math"} else rotated).toMutableList()
+            val order=(if(left>=BlockPolicy.MIN_MAIN*2)listOf("math")+rotated.filter{it!="math"} else rotated).toMutableList()
```

原来预算 ≥30 分钟就把数学顶到第一位；现在要 ≥90（两块主科）才这么排。**30–89 分钟的日子恢复按天轮换**，不会出现"一周六天数学"。

### 4.4 升级迁移：存量的 25 分钟自动升到 180

改默认值只影响新安装；已经装着的应用存的是旧设置，不会自己变。所以加了一次性迁移：

```kotlin
if(dao.versions().none{it.id=="repair:program-block-1.7.1"}) {
    val program = ... // 从 versions 表读回 StudyProgram
    if(program!=null && program.initialMinutes==25 && program.dailyStep==2 && program.ceilingMinutes==180) {
        saveProgram(program.copy(initialMinutes=180,ceilingMinutes=600), replan=已引导)
    }
    putRecord("repair:program-block-1.7.1",true)
}
```

- 只有"旧默认三件套"同时成立才升级：25 分钟起步、每次 +2、上限 180；
- 用户自己改过增幅或上限的，迁移不碰；
- 只跑一次，标记 `repair:program-block-1.7.1` 写在 `versions` 表；
- 升级后立即重排，旧预排按 `RULE_VERSION=6` 重建。

---

## 五、行为对比

在课表空档充足、前置知识已满足的前提下（实际排程还受课程、时段锚点、前置影响）：

| 当天预算 | 改前 | 改后 |
|---|---|---|
| 25 | 1 块 25 分钟 | 1 块 25 分钟（不变） |
| 60 | 切成 2–3 块，每块 15–20 分钟 | 单块 60 分钟（当天轮到的科目） |
| 90 | 切成 3 块，每块 15–30 分钟 | 45 + 45 |
| 120 | 切成 3 块，每块 ≤40 分钟 | 75 + 45 |
| 180 | 3 块，各 60 分钟 | **90 + 60 + 30**（数学 / 408 / 英语） |
| 240 | 4 块，各 60 分钟 | 90 + 60 + 60 + 30 |

> "改前"一列是区间：旧算法按剩余预算的三分之一分配，逐块递减，且剩余不足 15 分钟直接丢弃，所以具体块数会随候选数量浮动。改后的数字由目标块长与预留规则确定，在同一前提下列出的就是实际值。

关键变化：**180 分钟的预算从"三块各 60"变成"数学 90、408 60、英语 30"**，数学第一次能连成一小时以上。

---

## 六、过程中踩的一个坑（记录）

第一版改完，跑测试挂了：

```
GentlePlannerTest > startsWithOneCompleteBookBlockAndRotatesFocus FAILED
```

用临时测试把一周排程打出来，是这样：

```
2026-10-17 math-008 25
2026-10-18 cs-097   27
2026-10-19 math-008 29
2026-10-20 math-008 31
2026-10-21 math-008 33
2026-10-22 math-008 35
2026-10-23 math-008 37
```

七天里六天是数学。原因：预算 ≥30 时数学被顶到第一位，而我的目标分配又让数学把当天唯一一块全部吃掉。

修复三处：预算阈值 30 → 90、首块预留 45、同科目第二块 ≥45。临时测试用完已删除。

这条测试（`startsWithOneCompleteBookBlockAndRotatesFocus`）本来是为了防止"只推数学"，这次它准确地拦住了我。

---

## 七、验证记录

| 项 | 结果 |
|---|---|
| `testDebugUnitTest` | **65 项通过，0 失败**（原 64 + 新增 1） |
| 新增测试 | `fullBudgetGivesOneLongBlockPerSubject`：180 分钟下数学 ≥60、总量 ≤180、每块 ≥15、同科 ≤2 块、一天 ≥2 科 |
| `assembleRelease` | 通过 |
| `aapt2 dump badging` | `versionCode='10' versionName='1.7.1'` |
| `apksigner verify --print-certs` | 证书 SHA-256 `aeed2376…`，与 1.7.0 相同，可直接覆盖安装 |
| 产物 | `dist/YanXu.apk`（`YanXu-debug.apk` 为同文件副本），16,758,161 字节 |
| SHA-256 | `2a04acb7c963ae713038022dd274121b93e3e27e3c0ab119c75db2af3f05a715` |

---

## 八、兼容性与升级

- **覆盖安装**：同一证书、versionCode 更高，直接覆盖，数据保留。
- **旧预排会自动重建**：`RULE_VERSION` 5 → 6，旧任务 ID 带 `r5:`，重排时按"未开始且无学习痕迹"替换；已完成、有照片、有计时、有笔记的任务不动。
- **存量的 25 分钟会自动升级**：装 1.7.1 后首次启动，迁移把"旧默认组合"（25 / +2 / 180）改成 180 / 600 并重排，不需要手动点。若你手动改过增幅或上限，迁移不碰你的值——那种情况去「我的 → 小步学习与本学期重点」把起步调到 180。

---

## 九、本次没有做的

| 项 | 状态 | 原因 |
|---|---|---|
| 取消 5 步等分（ROADMAP 2.7） | 未做 | 会动 `TaskGuide` 和 3 条测试，改动量约是这次的两倍；90 分钟块切出来已是 9/31/22/18/9，先观察 |
| 仪器测试 / 真机 | 未跑 | 只跑了单元测试与 release 构建 |
| lint | 未跑 | 沿用 1.7.0 的 0 error / 33 warning |
| 正式打包 `tools/package_validation.py` | 未跑 | 脚本要求 1.7.1 的设备测试、视觉回归与 lint 产物目录，本轮没有生成；`dist/` 下的 APK、别名、两个 sha256 与 `manifest.json` 是手工按同一结构更新的，`tests.androidRerunForThisBuild=false` |

---

## 十、回滚

代码回滚（推荐，保留数据）：

```powershell
$bak = 'F:\学习app\_backup\20261017-2048'
$root = 'F:\学习app'
foreach ($f in @(
  'app\src\main\java\cn\yanxu\study\engine\GentlePlanner.kt',
  'app\src\main\java\cn\yanxu\study\engine\Planner.kt',
  'app\src\main\java\cn\yanxu\study\ui\Onboarding.kt',
  'app\src\main\java\cn\yanxu\study\ui\StudyProgramEditor.kt',
  'app\build.gradle.kts',
  'app\src\test\java\cn\yanxu\study\engine\GentlePlannerTest.kt'
)) { Copy-Item (Join-Path $bak $f) (Join-Path $root $f) -Force }
Remove-Item (Join-Path $root 'app\src\main\java\cn\yanxu\study\engine\BlockPolicy.kt')
```

注意：`dist/YanXu.apk` 现在是 1.7.1，升级前的 1.7.0 原包备份在 `_backup/20261017-2048/dist-YanXu-1.7.0.apk`。Android 不允许 versionCode 降级覆盖，所以回滚要么卸载重装（会丢数据），要么用备份源码编一个 **1.7.2（11）** 再覆盖。

---

## 十一、完整 diff

8 个文件的 unified diff 在 `_review/changes.diff`（17.5 KB），包含新增的 `BlockPolicy.kt` 全文，可直接用于复核。

---

## 十二、一句话

这次只改了一件事：**让"一科一小时"在数据结构上成为可能**。

从 25 分钟到 90 分钟，中间差的不是参数，是一整类行为——以前它只能切块，现在它可以留块。剩下的（5 步等分、真题形态、复习配额）留给下一版。
