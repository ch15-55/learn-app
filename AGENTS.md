# 研序协作入口

@C:\Users\33719\.codex\RTK.md

## 开工最小阅读

本文件是入口；首次接手读 `AGENT_EXECUTION.md`、`GIT_WORKFLOW.md` 和 `VERSIONING.md` 的当前状态与常驻规则。会话内已经读过且文件未变时不重复读；历史详情只在升级、回归或追溯时读取。权威分工：版本看VERSIONING、备份看GIT_WORKFLOW、执行看AGENT_EXECUTION。用户最新要求优先。

## 当前项目与范围

- 仓库：`https://github.com/ch15-55/learn-app.git`，远端origin，主分支main。本机目录 `F:\学习app`，其他机器用用户指定实际目录。
- 当前正式版本只以 [VERSIONING.md](VERSIONING.md) 为准；本文件不复制易过期版本号。
- 用户任务决定修改范围；只测评、写提示词或文档时不改App。一轮目标2027-03-31。
- 排不下的内容仅内部保留，不在当前计划、提醒、欠账或缺口列表展示，不误记完成。
- 每任务一份5题定制小测，实际考查当前知识，可融合真实已学且相关旧知识，不筹备多套。

## 禁止创建本地项目副本

- 直接在当前项目目录读写、测试、构建，不使用E盘旧副本覆盖。不得复制项目或文件到其他本地目录，不另建clone、镜像、临时工作副本或Git worktree再回写。
- 构建使用仓库正常build目录；路径、权限、中文兼容问题不构成复制或外迁buildRoot的理由。
- 备份使用Git而非复制文件夹。只有用户明确要求才建额外副本；不擅自删除已有副本或其他进程文件。

## 必须执行

1. 先核对目录、分支、origin、status、暂存区和最新提交；确认已有改动归属后checkpoint。按 `GIT_WORKFLOW.md` 分批提交，任务结束推送并核SHA，已授权范围不反复询问备份。
2. 每条线使用 `task/<slug>`；开工登记 `requirements/<批次>/ownership.md`。不覆盖、清理或顺手提交他人改动，不强推、不删别人锁。共享检出不得在其他线作业时切分支；不得为隔离创建副本。
3. 按 `AGENT_EXECUTION.md` 执行停止、工具自测、证据覆盖、临时产物和交接纪律。临时文件只放 `build/<批次>/`。
4. 提交前运行适当窄检、`python tools/check_repository_hygiene.py` 和 `python tools/git_backup_check.py`；不上传密钥、助手状态、私人学习数据和构建产物。
5. 汇报区分备份快照、已测试交付、已发布。任何“全部通过”附已读/期望数，未实跑不得冒充验证。

## 后续开发提示词

必须包含仓库地址、核对分支/远端/已有修改、修改前checkpoint、分批提交、推送核SHA、失败如实说明、遵守.gitignore与保护他人改动，并引用 `GIT_WORKFLOW.md`。同时保留本文件禁止副本要求、`VERSIONING.md`常驻版本规则和 `AGENT_EXECUTION.md`末节的执行条款；不能缩成“记得备份”。
