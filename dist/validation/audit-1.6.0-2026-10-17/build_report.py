"""Build the review artifact with verified source line links, without changing app code."""
import json
from pathlib import Path

dest=Path(__file__).resolve().parent
root=dest.parents[2]
base='app/src/main/java/cn/yanxu/study/'
items=[]
def add(id,priority,title,detail,fix,probe,refs):
    evidence=[]
    for file,needle in refs:
        file=base+file
        lines=(root/file).read_text(encoding='utf-8').splitlines()
        line=next(i for i,s in enumerate(lines,1) if needle in s)
        evidence.append({'file':file,'line':line})
    items.append(dict(id=id,priority=priority,title=title,detail=detail,fix=fix,probe=probe,
                      confidence='Android逻辑探针复现' if probe else '源码确认；未新增端到端界面实测',evidence=evidence))

add('N01','P1','明明完成了已确认任务，隔几天再打开仍会被嘲讽“欠任务”。',
    '先生成7天预览，把首日已确认任务全部做完，再隔8天结算。实际仍把10月10日未确认的计网预览算成欠账。legacyDay取的是“仍未完成任务”的最早日期，已完成的确认日被排除，兜底逻辑错误落在下一天预览上。上轮F07只测了首日也没完成的分支，未覆盖这一分支。',
    '旧数据兜底只在真正没有确认日元数据的历史数据上使用；已有确认体系时，未激活预览不得进入欠账。','A01',
    [('data/TaskRollover.kt','val legacyDay='),('data/TaskRollover.kt','confirmed==null')])
add('N02','P1','给已延期的原任务补传附件，会把它重新激活，和续学任务形成两份待办。',
    '先延期，再在“查看上次学习记录”里补传代码。原任务从“已延期”变成“已提交证据”，明天的续学仍保留。原任务又能提交、又会被日结扫描，可能重复完成或重复欠账；照片也走同一状态更新分支。附件本身保存成功，问题是它改坏了任务状态。',
    '补传证据保留结束/延期状态；原任务与续学任务使用明确、不可被附件改写的生命周期。','A02',
    [('data/Repository.kt','if(task.status !in listOf'),('ui/TaskScreen.kt','查看上次学习记录')])
add('N03','P2','7分钟积压拆分以后，账上变成10分钟，任务越拆越多。',
    '当天25分钟额度已有20分钟任务，续排7分钟旧任务。实际分配5分钟，剩余又被向上取成5分钟，合计10分钟。并非显示四舍五入：PendingWork真的多记了3分钟，后续会继续排。',
    '剩余量必须守恒；不足5分钟允许并入后续块或保留精确余量，不能扩大原工作量。','A03',
    [('data/TaskRollover.kt','if(remaining-minutes in 1..4)'),('data/TaskRollover.kt','work.copy(remainingMinutes=')])
add('N04','P2','通知第一次没发成功，当天即使后来开启权限，有新欠账也不再尝试发送。',
    '第一次回调返回false；同日新增另一项过期任务，再以可发送的回调结算。回调累计只调用1次，回执仍为false。prior.notified=false被当成已经有结论，直接跳过发送。该探针验证的是通知调用策略，没有模拟系统通知权限弹窗。',
    '区分发送成功、设置关闭和暂时失败；在权限/设置变化或新增欠账时允许受控重试，并对成功通知去重。','A04',
    [('data/TaskRollover.kt','val posted=prior?.notified')])
add('N05','P2','先只通知、再开启自动顺延，同一项欠账会通知两次。',
    '对同一项昨日任务，先reschedule=false，再reschedule=true，两次发送回调都被调用。两种模式分别使用task-notice与task-rollover回执，彼此不去重。用户只是切换处理方式，却会再次挨同一轮催促。',
    '通知去重与是否自动顺延分开记录，以欠账批次/任务身份判断是否已通知。','A05',
    [('data/TaskRollover.kt','val receipt=if(reschedule)')])
add('N06','P1','书签能保存，但完成后下一次仍从第1题开始，推进还得用户手工算。',
    '高数25分钟任务指令为“从第1题开始做3道”；提交完成后completedUnits=1，下一步27分钟任务仍是“从第1题开始做3道”。complete只加小步计数，不更新nextExercise；只有用户主动展开书签、输入下一题才会推进。这是上轮F18的剩余问题：可以手填书签，仍没把“完成这块”与“下块做哪几题”接起来。不能凭计划题量直接推断实际做了几题，但也不应悄悄沿用旧题号。',
    '完成时用轻量确认记录实际做到的题号/页码，并立即用于后续安排；未确认进度时明确提示，不再默认重复第1题。','A06',
    [('data/Repository.kt','progress.copy(completedUnits='),('engine/StudyMaterials.kt','practice=practice.replace')])
add('N07','P1','到期复习可以占满当天额度，却因前置不达标而无法学习提交。',
    'cs-126到期、cs-125未达标时，排出25分钟cs-126复习，占满起步额度；提交返回“请先完成前置知识”。新学候选检查前置，due复习候选没有检查。这也可能出现在原先掌握的前置后来退回薄弱状态之后。探针直接构造到期记录，验证排程与提交的规则矛盾。',
    '复习同样校验可执行性；需要回补前置时把额度给前置巩固，保留并解释后续复习队列。','A07',
    [('engine/GentlePlanner.kt','val candidates=due'),('data/Repository.kt','require(Planner.prerequisitesMet')])
add('N08','P2','阅读已经换到新文章，词汇任务仍可能考旧文章的词。',
    '词汇节点曾保存“第1篇第1段”，随后阅读把公共英语书签推进到“第2篇第3段”；读取词汇进度仍返回旧位置。只要节点自己的locator非空，公共书签永远不起作用，词汇/原句也一起停在旧记录。对于要求词汇跟随阅读的使用方式，这会把两条任务线割开。',
    '明确共用文章游标和各自学习记录的关系，保存时间/文章身份；阅读推进后允许词汇自然跟随，避免旧节点记录永久遮盖公共游标。','A08',
    [('data/TaskPolicy.kt','own.locator.isNotBlank()'),('ui/BookProgressPanel.kt','putRecord("book-cursor:english"')])
add('N09','P2','续学只续了任务名，已做步骤和答到一半的小测接不上。',
    '原任务前4步已勾选，且有第1题答题草稿；延期后，子任务steps=0、无答题草稿，时长仍完整25分钟。旧记录未删除，可以点回父任务查看，但在当前续学里不能直接接着答。未用计时器时，即使实际做了大部分内容，剩余时间也按全量估计。',
    '保存可继续的步骤、材料位置与未完成测验；历史留原处，续学明确引用剩余部分，支持确认实际剩余量。','A09',
    [('data/TaskRollover.kt','val spent='),('data/TaskRollover.kt','val task=parent.copy')])
add('N10','P3','未来页面上的“延期至明天”，会把下周任务提前到明天。',
    '10月24日任务可点击“延期至明天”，实际生成10月18日续学。按钮确实写的是明天，因此这里主要是动作语义和可用范围问题：在未来日期查看任务时，“延期”操作反而把任务提前6天，还占用明天额度。',
    '未来任务使用“调整日期”，或延期目标不得早于原日期；明确显示变更前后日期。','A10',
    [('data/Repository.kt','enqueueContinuation(current,LocalDate.now().plusDays(1))'),('ui/TaskScreen.kt','Text("延期至明天")')])
add('N11','P2','备份设置校验不校验具体字段类型，错误设置能通过入口校验。',
    'rolloverMinute="oops"、roastNotifications=5均被validatePreferences接受。restorePreferences按JSON值类型写入；用同样的字符串偏好值按整数键读取，实际抛ClassCastException。当前ViewModel恰好按整数/布尔读取这些键，缺少异常恢复。触发需要备份设置被修改、损坏或外部工具写错，正常App自导出的备份未发现此问题。探针没有执行整包恢复，也没有声称已实测恢复后整个App崩溃。',
    '恢复前逐键验证已知字段类型、范围及枚举；不合法时保留原数据并说明具体错误。','A11',
    [('data/PreferenceBackup.kt','settings").entrySet().all'),('data/PreferenceBackup.kt','v.isBoolean->'),('ui/StudyViewModel.kt','val rolloverMinute=')])
add('N12','P2','没排完的35分钟积压藏在数据库里，首页的待安排数量却是0。',
    '60分钟旧任务遇到25分钟额度，实际正确排了25分钟，还存35分钟PendingWork。首页queued却只数“已经存在的续学任务但没时段”的行，结果为0；“暂存待安排”的补充文案不会出现。搜索当前源码，PendingWork读取也没有对应的用户积压清单。用户无法直接核对还欠多少、预计何日消化。',
    '首页展示真实PendingWork剩余量、来源及待安排原因，区分今日已排与尚未分配的积压。','A12',
    [('ui/TodayScreen.kt','val queued='),('ui/TodayScreen.kt','if(queued.isEmpty())'),('data/TaskRollover.kt','work.copy(remainingMinutes=')])
add('N13','P2','自动拆出来的新5分钟续学，仍要求再做5题，节奏承诺没有闭合。',
    'N03已实测能生成5分钟续学。TaskGuide在5分钟任务里给最后5题仅1分钟，还要读材料、做纸题、核对；TaskScreen却将这种任务解释成“旧计划或手动安排”，并允许测验另用时间。上轮F16只解决了正常新任务至少15分钟的分支，自动续学仍会制造同样的超时压力。没有实测学生完成耗时，但时间分配矛盾可直接从源码确认。',
    '续学拆分连同5题测验一起预算，或跨碎片共用一次收尾测验；保证新生成块的步骤和预算真实一致。',None,
    [('data/TaskRollover.kt','while(budget>=5)'),('engine/TaskGuide.kt','val sizes=mutableListOf'),('ui/TaskScreen.kt','五题测验允许另用时间完成')])
add('N14','P2','英语阅读题已经对应原文词汇，但仍没有检测阅读细节、推断和作者态度。',
    'english-136叫“阅读细节与推断”、english-137叫“作者态度与篇章逻辑”；题目生成却和词汇节点共用同一分支：3题词义/原句填空，2题词义配对。摘录再合适的原文，也不会生成细节证据、推断或态度选择题。题目与材料有关，但没有覆盖所标注的阅读技能；对应上轮F24仍未完整落实的部分。',
    '阅读节点配置与当前文章相连的阅读技能检测；需要文章题目时支持录入/引用黄皮书实际题目，说明题源与验证方式。',None,
    [('data/TaskQuizzes.kt','val base=if(node.subjectId=="english")'),('data/TaskQuizzes.kt','pairs.shuffled(random).take(5)')])
add('N15','P2','C++进入函数、指针和递归以后，所谓最小示例仍是同一段vector求和。',
    'CppExamples只为67–70写了专用示例，71–80全部走同一else。函数与参数、指针与地址、内存管理、递归等任务都展示vector求和，没有对应概念的最小演示，随后要求初学者自行按目标改写。起步4节修好了，后续教学内容仍断档。',
    '为每个后续节点准备只涉及该知识点的可运行示例、明确改写目标及一组边界测试。',None,
    [('engine/CppExamples.kt','else->'),('engine/StudyMaterials.kt','CppExamples.forNode')])
assert len(items)==15
observed=json.loads((dest/'observations.json').read_text(encoding='utf-8'))
assert {x['id'] for x in observed}=={x['probe'] for x in items if x['probe']}
assert json.loads((dest/'apk-integrity.json').read_text())['unchanged']
(dest/'findings.json').write_text(json.dumps(items,ensure_ascii=False,indent=2),encoding='utf-8')
out=['# 研序1.6.0 · 第二轮严格审查 · 2026-10-17','',
     '**确认15项：4项P1、10项P2、1项P3。另有1项尚待实际重启验证的风险。**','',
     '最先处理：N01误催欠账、N02附件激活旧任务、N07不可提交的复习、N06纸书题号重复。它们直接影响“今天到底该做什么”和记录是否可信。','',
     '本轮针对已发布1.6.0排查，保留生产源码和dist APK原样。12个Android逻辑探针在专用yanxu-test模拟器通过，表示成功观察到问题，**不是产品质量通过**；其余3项为源码确认，没有新增端到端UI实测。全部探针使用内存数据库，未触碰用户真实手机数据。通知探针观察回调次数，没有实际等待隔夜或系统推送。','',
     '探针、观测JSON、编译/运行日志及APK校验保存在[本轮证据目录](F:/学习app/dist/validation/audit-1.6.0-2026-10-17)。临时测试源已从正常androidTest目录移除，避免把错误行为的断言混入回归。旧修复表的implemented记录不覆盖本轮新增边界，本报告独立记录残余问题。','']
for x in items:
    out += [f"## {x['id']} · {x['priority']} · {x['title']}",'',x['detail'],'',
            '**建议：**'+x['fix'],'',f"**证据等级：**{x['confidence']}"+(f"；探针{x['probe']}。" if x['probe'] else '。')]
    links=[f"[{Path(e['file']).name}:{e['line']}](F:/学习app/{e['file']}:{e['line']})" for e in x['evidence']]
    out += ['**位置：**'+'；'.join(links)+'。','']
out += ['## R01 · 尚未实际重启复现：学习计时缺少跨启动身份','',
        'StudyTimerService仅保存wall和elapsedRealtime，没有保存系统boot标识。恢复时只看旧anchor是否大于当前uptime；重启后晚一点打开、当前uptime已超过旧anchor时，代码会把不同启动周期的单调时钟相减。可能产生错误学习时长。此轮未做真实设备重启/强停恢复测试，故不计入15项已确认缺陷。建议参考现有FocusPolicy的boot标识方案，并用真实重启验证。','',
        '**位置：**[StudyTimerService.kt:41](F:/学习app/app/src/main/java/cn/yanxu/study/ui/StudyTimerService.kt:41)、[StudyTimerService.kt:58](F:/学习app/app/src/main/java/cn/yanxu/study/ui/StudyTimerService.kt:58)。','',
        '## 验证记录','',
        '- 运行：`python dist/validation/audit-1.6.0-2026-10-17/run_probes.py`，最终`OK (12 tests)`。',
        '- 结果：[observations.json](F:/学习app/dist/validation/audit-1.6.0-2026-10-17/observations.json)、[instrumentation.txt](F:/学习app/dist/validation/audit-1.6.0-2026-10-17/instrumentation.txt)。',
        '- 发布APK SHA256前后均为`b660b19c1f30eec2c3db0660fd9c11550b991e50abc1d5ac7d7e147313b3990e`。',
        '- 未运行整套回归；本轮未修改生产代码，仅新增审查证据。未验证OPPO真机、Android16及实际隔夜/重启场景。','']
(root/'requirements/student-usability-audit-1.6.0.md').write_text('\n'.join(out),encoding='utf-8')
print('15 findings; 12 reproduced, 3 source-confirmed; 1 reboot risk; APK unchanged')
