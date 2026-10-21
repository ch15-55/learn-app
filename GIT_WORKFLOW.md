# Git 备份与交付流程

## 仓库和备份范围

- GitHub：**https://github.com/ch15-55/learn-app**
- Git 远端：`https://github.com/ch15-55/learn-app.git`
- 当前主分支：`main`
- 当前本机项目：`F:\学习app`；克隆到其他电脑后，以该电脑的克隆目录为准。

本次首次建立 Git 仓库，备份当前源码、Gradle 配置与 wrapper、测试代码、内置资源、任务题稿三件套、出题脚本、需求、提示词、整改记录和测评报告。

**Git 提交是文件快照，不代表所有代码已经测试通过。** `dist/manifest.json` 只描述对应的安装包，不能用它证明同一提交内后续源码或题稿已完成验证。工作快照使用 `backup:`，实际修复、文档和题稿分别使用清楚的提交说明。

## 不进入代码仓库的内容

`.gitignore` 排除：

- `.gradle/`、`.kotlin/`、构建目录、缓存、`local.properties`；
- `.workbuddy/`、`.workbuddy-ai/` 等本机助手状态；
- 私钥、签名 keystore、令牌与真实环境变量文件；
- APK、本地手机数据库、`dist` 中的数据备份 ZIP；
- `学习资料/` 原始资料目录、`_backup/`、`_review/` 原始审计产物及题稿重复备份目录。

正式题稿、`drafts/_authoring-briefs*`、作者规则和必要脚本纳入版本管理。App 运行必需且当前已内置在 `app/src/main/assets/` 的资源也纳入，避免克隆后缺少源文件。

原始审计目录包含安装包、截图、设备导出和较大重复快照，保留本地。可共享的精简验收摘要放在 `requirements/evidence/`。报告中的旧绝对路径表示原始证据的本机位置，不能理解为这些文件均已上传。

**Git 不能替代 App 内的学习进度 ZIP 备份。** 手机上的笔记、照片、计时和作答需要通过 App 导出到设备外；签名文件也要单独安全保存，不能上传仓库。当前源码备份不包含 APK 安装文件。

## 修改前：先确认、再 checkpoint

在项目根目录执行：

```powershell
git status --short
git branch --show-current
git remote -v
git log -3 --oneline
```

确认当前目录正确，`origin` 指向上面的仓库。已经有用户、Grok 或其他进程的修改时，先检查差异和归属，不重置、不清理、不用旧副本覆盖。

需要备份现有相关工作时：

```powershell
git diff --stat
git add -- <本次明确要备份的文件或目录>
git diff --cached --stat
python tools/git_backup_check.py
git commit -m "backup: checkpoint before next change"
git push origin <当前分支>
```

尖括号内容须替换为真实路径/分支，不原样执行。这里的 checkpoint 是备份已有工作，不是声称其功能完成。不要盲目把别人的暂存内容一起提交；其他进程正在操作 Git 时等待其完成，不删除锁文件。

## 修改后：检查、提交、推送、核对

1. 按任务修改必要文件；每完成一批可恢复的工作就提交。题稿应包含对应的 `questions.json`、`manifest.json`、`review.md`。
2. 运行针对该修改的必要检查。文档改动不需要无意义地构建 App；功能修复应做相应测试，发行包要单独核对版本、证书和哈希。
3. 检查工作区与暂存差异，确认没有密钥、私人数据、未完成 JSON、误带构建产物及无关修改。

```powershell
git diff --check
git add -- <本轮文件>
python tools/git_backup_check.py
git diff --cached --check
git diff --cached --stat
git commit -m "fix: describe the actual behavior change"
git push origin <当前分支>
git rev-parse HEAD
git ls-remote origin refs/heads/<当前分支>
git status --short
```

本地 `HEAD` 必须与远端该分支 SHA 一致，才能报告“已备份到 GitHub”。最后检查仍未提交的变化，区分遗漏与其他进程在快照后继续生成的文件。不要把成功推送某个提交说成未来新增文件也已备份。

`git_backup_check.py` 检查的是**已暂存的实际字节**，包括 JSON 完整性、禁止路径、大文件和常见凭据特征，不会打印凭据内容。它是基础检查，不保证发现所有敏感信息，也不代替题目审题或 App 测试。

## 远端变化、冲突与失败

- 开始新工作可先 `git fetch origin`，检查远端变化。不要在有未备份工作时盲目 pull/rebase。
- 推送因远端已前进而被拒绝：先备份本地，fetch 后检查差异，保留双方工作并处理冲突，检查后正常推送。**不要强推。**
- 保护分支要求 PR：在任务分支提交并推送，按要求交付 PR，不绕过保护。若创建 PR，保留其链接。
- 网络或认证失败：本地提交仍应保留，交付明确分支、SHA、失败原因和“尚未推送”。不得把令牌写进 remote URL、文档或命令输出。
- 想恢复历史时，优先创建恢复分支或 `git revert`；不直接覆盖当前工作区，更不能通过删除笔记/历史来解决重排问题。

## 换电脑或重新取得项目

```powershell
git clone https://github.com/ch15-55/learn-app.git
cd learn-app
```

按 README 配置 JDK、Android SDK 和本机 `local.properties`。Git 不会恢复被排除的签名文件、APK、原始学习资料、手机进度和原始设备审计文件；这些按各自的外部备份恢复。

## 以后所有工作提示词必须附带的条款

版本管理另见 [VERSIONING.md](VERSIONING.md)：版本已进入 `2.0.x`，当前为 `2.0.17 / versionCode 60`；普通更新只加第三位，第二位仅由用户明确要求调整。执行纪律另见 [AGENT_EXECUTION.md](AGENT_EXECUTION.md)：一条线一个 `task/<slug>` 分支、开工前写所有权表、工具先自测再用于交付数据、结论必须可外部复算、临时产物只放 `build/`、临时补丁不进主干和发版、跨线交接落 `handoff.md`。每份新增或改写的开发提示词必须同时包含这三份文档的条款，不能根据旧提示词自行增加中位、重置 versionCode 或省掉执行纪律。文档提交不代表安装包已换版。

将下面这段加入新提示词，已有活动提示词末尾也应保留。工作目录不同可以调整，仓库地址不得悄悄改掉。

> **Git 备份与交付：** 本项目仓库是 https://github.com/ch15-55/learn-app 。先阅读 `AGENTS.md`、`GIT_WORKFLOW.md` 和 `AGENT_EXECUTION.md`，核对当前分支、origin、已有改动及暂存区。修改前对相关已有工作做 checkpoint；完成可恢复的一批工作就提交，任务结束前推送对应分支并核对本地/远端 SHA。遵守 `.gitignore`，不上传密钥、手机私人数据、助手状态、缓存和本地安装包，不强推、不覆盖或清理其他人的改动。题稿、需求和测评文档同样需要备份。交付注明分支、提交 SHA、推送结果及实际检查；认证/网络失败须保留本地提交并如实写明尚未推送。Git 快照不等于已验证发行，不得编造测试通过。
>
> **执行纪律：** 一条线一个 `task/<slug>` 分支，子 Agent 不推 `main`，产出由父会话统一提交；开工前写并更新 `requirements/<批次>/ownership.md`，只改自己那几行，别人的改动不 reset、不 clean、不覆盖、不顺手提交。用户喊停时第一个动作是停掉所有在飞的后台 Agent，然后才允许做 checkpoint，中止快照标明未交付。新写或大改的工具先用正例与反例样本自测，输出必须带覆盖计数，工具报错先怀疑工具、不当场绕过。「已通过」必须能被外部脚本复算，自报标签与台账自述不算证据。临时产物只放 `build/`，不进 `drafts/`、`requirements/`；带「临时 / 并行未完成 / 先顶上」字样的代码不进主干和发版。构建输出留在仓库内，不因中文路径外迁 buildRoot。跨线进度与阻塞写进仓库内 `handoff.md`，交接给可复算的数字，不写"基本完成"。
