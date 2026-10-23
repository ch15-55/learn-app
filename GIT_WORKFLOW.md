# Git备份与交付

仓库 `https://github.com/ch15-55/learn-app.git`，远端origin，主分支main；本机 `F:\学习app`。版本仅查 `VERSIONING.md`，执行查 `AGENT_EXECUTION.md`，不在本页复制当前版本。

## 修改前

```powershell
git status --short
git branch --show-current
git remote -v
git log -3 --oneline
git diff --cached --name-only
```

核对目录、分支、远端、差异和归属。相关已有工作先审差异再checkpoint，提交说明用 `backup:`并标注未交付。没有相关改动不制造空提交。暂存中有他人内容先隔离归属，不盲目一起提交；不reset/clean/删锁，不用旧副本覆盖。

## 每批完成

```powershell
git diff --check
git add -- <本批明确路径>
git diff --cached --check
git diff --cached --name-only
python tools/check_repository_hygiene.py
python tools/git_backup_check.py
git commit -m "<类型:实际改动与验证边界>"
git push origin <任务分支>
git rev-parse HEAD
git ls-remote origin refs/heads/<任务分支>
git status --short
```

占位符替换后执行。按实际修改做必要窄检，文档不构建App。备份工具检查暂存的实际字节、JSON、禁止路径、大文件与常见凭据，不保证发现全部敏感信息，也不代替学科与产品验收。

HEAD与远端分支SHA一致才算GitHub备份完成。交付写分支、SHA、推送结果与实际检查，未提交/后来新增内容另列。Git快照不等于已测试交付，更不等于已发布。

## 失败与恢复

- 远端前进时保留本地提交，fetch后审差异并保留双方工作解决冲突；不在未备份工作上盲目pull/rebase，不强推。
- 分支保护要求PR则推允许的任务分支并交付PR，不绕过保护。仅中心合并线推main。
- 网络/认证失败保留本地提交，明确“尚未推送”及原因；令牌不写remote、文档或输出。
- 恢复历史优先恢复分支或revert，不清学习数据。新机器可clone指定远端；本机不得为工作另建副本/worktree。

## 上传范围与用户数据

遵守 `.gitignore`：源码、配置、题稿、审核脚本、需求/提示词和精简公开证据进入Git；密钥、签名、助手状态、环境配置、缓存、构建产物、APK、手机数据库/ZIP、原始学习资料不上传。原始证据与临时产物留仓库build目录。外部签名安全独立保存，Git不替代手机学习进度ZIP备份。

## 后续提示词

必须写出仓库地址、核对分支/远端/已有修改、修改前checkpoint、分批提交、必要检查与git_backup_check、推送核SHA、失败保留提交如实报告、不强推/覆盖他人、遵守.gitignore与保护私人数据，并引用本文件。版本与执行条款分别引用 `VERSIONING.md`、`AGENT_EXECUTION.md`且按其提示词节列明；保留 `AGENTS.md`禁止副本要求。
