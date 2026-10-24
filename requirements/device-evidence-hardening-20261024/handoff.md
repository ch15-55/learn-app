# 设备证据补强交接（2026-10-24）

## 实际修复

旧check_output只校验末尾OK、汇总数量和少数失败关键词。修改前实测：仅OK、失败状态码-2后接OK、缺少runner终止码这3种假证据均被放行。

现要求逐例class/test身份、numtests、唯一开始→结束配对、完成条数、实际失败/跳过数、请求的套件/方法和runner终止码互相一致。缺记录、重复记录、错套件、隐藏失败、跳过和截断均拒绝；读/期望/遗漏按实际逐例记录计算。CLI在接触设备前校验全部套件和SHA，避免第二个参数有误却已执行第一组清库用例。

超时原始stdout按字节保留在suite-NN.txt；即使其已打印OK，超时行也标accepted=false。finally继续落settings.json和progress.json，记录已读/期望/遗漏；progress明确仅为进度，未完成运行不会写出成功summary。未改变设备归属及配置恢复规则。

回放还抓到Windows原始文件里的CRCRLF换行：read_text会隐藏该差异，直接解码原始字节曾导致逐例身份字段读不到。已统一CRLF/CR/CRCRLF并加专用正例；超时字节证据本身保持原样，不改写成CRLF。这是工具修复，不把原始失败记录改成通过。

## 本轮验证

- `python tools/test_device_compatibility.py`：32/32，遗漏0，失败/错误0。包含原有17例及新增15例；正常CLI完整执行、超时半截/超时前已OK、错身份、缺开始、重复用例、隐藏失败、参数预检、Windows换行等正反样本。模拟CLI仅使用FakeDevice，未连接设备。夹具只建在build内，清理前验证路径在仓库build中。
- 逐字节核原SHA后回放旧原始日志16/16，遗漏0；逐例终态41/41，历史失败3，旧采信矩阵34/34，分类变化0。另用独立正则数原始状态码，与逐例解析计数一致。逐份结果见replay.json，原始文件仍在其log字段指向的build路径。
- 原始证据只读，未覆盖上轮日志/截图；本轮**没有新增设备实跑**，32项工具自测和离线回放不冒充Android设备验收。
- 自测原始输出在build/device-evidence-hardening-20261024/selftest-final.txt。首次超时保字节负例暴露Windows自动换行，修复后通过；后续原字节回放暴露CRCRLF解析差异，修复后再回放通过，未绕过失败。

## 交付与边界

沿用task/device-compatibility-20261023；只改两个自有工具和本批目录。原有相关工具与已推5005f0c一致，无新相关改动需修改前checkpoint。共享分支保持task/foundation-quiz-first10，其他线2.0.24用例/资产/发行文件不代提，不切分支，不复制项目，不派Agent。

备份：本批按GIT_WORKFLOW.md以build内独立索引提交，提交前核自有差异、卫生和暂存字节；分支末次SHA以git rev-parse task/device-compatibility-20261023及git ls-remote origin refs/heads/task/device-compatibility-20261023逐字核对。最终回执提供实际SHA。

已测试交付仅上述工具和旧证据离线回放；App/JVM/设备套件未重跑（本轮无App修改），未构建或发布APK，不修改版本号。真机、完整TalkBack、真实七天学习及上轮名称补丁的产品包验收仍不能据此视为完成。下一步在本批工具上采集新包时继续用明确归属的专用模拟器，先核包身份；其他线发行不继承本轮回放为新包证据。
