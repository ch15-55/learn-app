# 2.0.19发行证据独立复算

日期：2026-10-22。状态：检查器已测试交付，App未修改、未升版、未重建。未启动模拟器，未执行新的设备用例，未调用模型或读取凭据。

## 实际完成

新增tools/review_release_evidence_20261022.py和16个正反例自测。工具只读取用户指定的发行包、清单、归档XML和设备日志；不调用现有发行门禁、不修改dist、不触碰排程/题目/PDF/日常修复线。原始JSON仅输出到仓库内build/。

已覆盖：真实APK哈希/大小、上一版本自指、逐testcase重算单测、XML声明数造假/误差、设备日志完整性与失败、同一输出重复计数、release/装机哈希绑定、越界证据路径、签名true/false、题库变更来源冲突、额外失败日志分账。工具返回0仅表示这些证据一致性检查没有error，不表示App全部功能通过。

## 本轮结果

| 输入 | 应读 | 实读/结果 |
|---|---:|---|
| 当前APK | 1 | 1；2.0.19/code62，19,132,699字节；SHA-256 ab14147ab5cc17fedadc6380d9700b3dcee83d89c139d2d2322d2b4342e7f0b7，与清单相同 |
| 归档单测XML | 88类 | 88；逐testcase复算653例、失败0、错误0、跳过0，与清单相同 |
| 设备JSON及关联原始输出 | 9批 | 9；15次用例执行，归档输出全为通过；声明的release/装机摘要与当前包相同 |
| 补充设备日志 | 指定目录11份 | 11；2份包含失败；不并入15次正式精选执行的分母 |
| 工具自测 | 16例 | 16通过、0失败 |

设备批次的装机身份来自归档证据，本轮没有重新连设备读取base.apk。9批/15次执行不是9个唯一测试类，也不自动表示15个去重方法；工具明确使用执行次数，不夸大覆盖。

## 发现及交接

### E01：发行清单题库变更标志冲突（确定）

- dist/manifest.json顶层questionAssetsChanged=false。
- 同文件provenance.questionAssetsChanged=true；dist/validation/2.0.19/provenance.json也为true，列出3道答案键更新。
- 应由现有发行门禁负责人修复写死false的生成逻辑，按实际纳入资产差异赋值，并增加“资产确实改过”的反例；再修正对应清单说明。不能把provenance改成false来消除报警，也不需要仅为元数据纠正重建或升版。
- 检查器在现有数据上返回1，错误码QUESTION_ASSET_PROVENANCE_CONFLICT，是准确拦截到矛盾，不是工具崩溃。

### E02：精选全绿不能覆盖额外失败（待定性）

device-book-entry.txt为2例/2失败；device-repaired-flows.txt为9例/6失败。其中纸书两例重复出现，不能相加成8个问题。后者另外包含NavigationTest收工、RestoreFailureUiDeviceTest恢复入口和两例旧大字号夹具失败。

这些补充日志缺少可在本轮单独验证的装机哈希绑定，故只作为待核对历史记录，不直接判当前App6项产品缺陷。大字号已有后续同包通过，优先收口剩余3条用户链路：

| 链路 | 原始失败精确位置 | 下一步最小验证 |
|---|---|---|
| 纸书 | BookEntryDeviceTest.openBookEntry等待study-timer中task=book-entry超时，尚未走到小节完成断言 | 检查真实打开的任务及唯一计时绑定，再走按钮并校验游标；不能据此先改推进算法 |
| 收工 | NavigationTest等待“学习已记录”60秒超时；语义树保留完成对话框 | 记录实际保存回调/异常/数据库结果，分别验证成功与失败重试，不仅加等待 |
| 恢复 | 点指定安全副本后未出现确认框，最近失败和语义树已有留档 | 核对副本身份、有效preview和计时拒绝，再走真实入口；不能用仓库restore通过顶替按钮链路 |

### E03：构建输入不是仅一个commit（范围提醒）

归档source-inputs.json记录dirtyProductCount=36。该信息本来已如实留档，不另算新产品缺陷；只是提醒sourceCommit标签不能单独证明构建逐字节可重现。中心应保留构建时确切输入或在冻结提交后重建候选，不能把现在的脏目录状态倒推成当时包内容。

工具首次实跑还暴露自身把signing字段误读为signature的适配错误；已修正字段并重跑16例自测和完整复算。该误报已撤销，不计产品问题。当前归档v1=false/v2=true/v3=true与清单一致。

## 复现

```powershell
python -W error::ResourceWarning -m unittest discover -s tools -p test_review_release_evidence_20261022.py -v
python tools/review_release_evidence_20261022.py --supplemental requirements/fix-closure-20261022/validation --output build/comprehensive-20261022/release-evidence-review.json
```

本次第二条预期exit1：1个error、2个warning。预期覆盖88/88 XML、9/9设备证据、15/15次执行、11份补充日志。后续元数据修复或换包后，以实际新输出为准，不能硬断言仍须报错。

仅本线新增检查器/自测/报告/归属与交接进入task/comprehensive-review-20261022；不提交其他人的源码、资产、版本、发行清单或暂存内容。最终提交与远端SHA通过Git核验，不冒充已合main或已发版。
