# 日常修复7289dcc独立源码复核

日期：2026-10-22。审查对象固定为7289dccfcb4be5bed99049d9acd0340ca8d559a4，不使用共享目录中后来变化的源码推断该提交行为。它的修复没有进入当前正式2.0.19包，不能借旧包验证新提交。

本次针对8个源码文件定向检查：StudyViewModel、StudyTimerService、MeScreen、TaskScreen、Components、BackupManager、Repository、LiveSchedule。只读Git对象、差异与交接，没有改产品/原测试/版本/dist，没有构建或执行新设备用例。下面是静态控制流发现及待复现条件，不冒充模拟器已复现。

## 方向成立的部分

- D01将完成写入与全程重排分离，成功后先结束完成对话框；actResult回调移到操作锁之外，避免回调再申请锁时自等。
- D02先校验新任务再写计时偏好，避免无效任务直接覆盖旧会话身份；日类型豁免有JVM例外用例。
- D03预览ZIP不再排在重排的actions锁后，确认恢复仍走串行执行入口。

这些都只是实现方向和源码事实。12例窄范围JVM、34例门禁自测不等同三条真实UI链路通过，新release验证仍需中心集成。

## R1｜P1：恢复中的暂存仍可能被取消/另一次预览删除

源码链：

- MeScreen.kt:270，Confirm的dismiss直接调用discardRestorePreview，不检查restoreRunning。
- Components.kt:173，取消按钮和系统dismiss均使用该回调，确认开始恢复后仍可触发。
- StudyViewModel.kt:177，discardRestorePreview立即清空状态并异步discard当前stage。
- BackupManager.restore依赖preview.staging复制真实附件；discard会递归删该目录。
- StudyViewModel.kt:160，previewBackup每次独立launch，无请求代次/唯一Job。两次点击可并发解压，后完成者无条件取代当前preview并discard前一个；并发预览也可能删掉已进入恢复的stage。

可见结果可能是恢复中误删输入导致失败、较早选择覆盖较晚选择、取消后迟到结果重新弹框。仅从源码不能声称已丢用户数据；恢复层有回滚，不能把它忽略。

最小建议：预览与恢复使用有身份的状态机。预览请求代次保证最新选择生效，过期结果仅清理自身stage；确认时原子领取选定preview为restoring状态，取消/替换不再删除被领取的stage。若不支持中途安全取消，恢复时取消和系统返回给出明确状态并阻止破坏性discard。restoreRunning应跨重建保存于ViewModel，不能仅依靠页面remember。

必测：大包A先选、小包B后选且A迟到；A恢复中点击取消/系统返回；A恢复中另一预览完成；恢复中旋转/重建后再点确认。断言最新选择身份、恰好一次恢复、stage不被提前删、取消后不复活、失败回滚及重新选择可用。

## R2｜P1：无效的新计时请求仍停止旧会话的服务

源码链：StudyTimerService.kt:37先ticker.cancelAndJoin并flush，再校验requested。校验失败的catch在:55只对requested==null清偏好，但:56无条件stopSelf；onDestroy会scope.cancel。

因此“旧prefs没有被清掉”不足以证明旧计时继续：旧ticker已经取消，服务被停，而task/seconds可能仍显示原会话。StudyViewModel.startTimer遇到timerTask==task.id会直接return，回到同一任务也可能不重启服务。

触发条件：A正在计时，用户打开缓存里尚可用、但服务校验时已完成/删除/延期的B；也可以在独占模拟器发送无效任务ID来确定性复现。原先也有失败清会话问题，本次是在复核“保留旧会话”的修复是否完整，不将它计为新引入故障。

最小建议：校验B失败时保留/恢复A的ticker与前台服务，给出切换失败反馈；真正无旧会话或旧任务已结束才停止服务。会话ID、已计时片段、通知、UI和实际持久化须一致。

必测：A运行→B无效请求→A继续至少两个持久化周期，任务ID/会话ID不变、秒数增长、落盘不重复；然后正常暂停和重进。只断言prefs.task仍为A不能通过。

## R3｜P2：异步重排的“失败处理再失败”没有外层保护

StudyViewModel.kt:139仅runCatching包住repo.plan。plan失败后:147的repo.putRecord(schedule-retry)、成功后的repo.snapshot及widget刷新都不在该异常边界内。viewModelScope.launch中看不到捕获这些异常的外层处理。

数据库暂时不可写等条件下，原重排失败后写重试标记也可能再次抛出，变成未处理协程异常。是否在当前设备表现为崩溃须运行时验证；不能把这种路径写成已可靠“只记schedule-retry”。

最小建议：异步重排整体使用统一非取消异常处理，保留CancellationException语义；标记写入失败也应best-effort并给出完成已保存、排程待恢复的真实提示，不能回滚完成或引发未处理异常。状态刷新和小组件失败分别处理，不假称完成没保存。

必测：完成提交成功后，注入plan失败；再让重试标记写入失败。断言完成/成绩/书签仍在、无未处理异常、对话框已结束且能继续操作。清除故障后重试仍幂等。

## 给中心的集成要求

不要因这份复核重新全库检查。将R1/R2/R3交回日常修复唯一负责人，在其分支上补最小改动和反例；本线不碰其源码。拿到可冻结候选后再跑D01/D02/D03原设备入口与上述边界。当前结论仍是“代码修复已提交，设备验收未完成”，不是“全部日常问题已修好”。

本报告不新增功能，不占用2.0.20/code63，不要求仅为文档升版。正式发行由中心按VERSIONING.md、GIT_WORKFLOW.md和AGENT_EXECUTION.md统一冻结输入、检查、分批备份、推送核SHA；不复制项目/另建worktree，不夹带其他线的源码/题稿或未提交状态。
