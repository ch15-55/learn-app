# -*- coding: utf-8 -*-
"""把 baseline-and-acceptance.md 的 V-1~V-13 验收项跑成一张表。

只读：不改任何源稿、资产或台账。
用法：python tools/run_acceptance.py [--full]
  --full  连 Gradle 夹具（V-4）一起跑，约需 1~3 分钟；默认跳过 V-4。
"""
import json
import io
import os
import re
import subprocess
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
sys.stdout.reconfigure(encoding="utf-8")

PY = sys.executable


def run(args, timeout=600):
    try:
        r = subprocess.run(args, cwd=ROOT, capture_output=True, text=True,
                           encoding='utf-8', errors='replace', timeout=timeout)
        return r.returncode, (r.stdout or '') + (r.stderr or '')
    except Exception as e:
        return -1, '执行失败: %s' % e


def tool(name):
    return run([PY, os.path.join('tools', name)])


def parse_int(text, pattern, default=None):
    m = re.search(pattern, text)
    if not m:
        return default
    try:
        return int(m.group(1))
    except Exception:
        return default


def parse_total(text, pattern, default=None):
    """Parse a number from the 合计 line only.

    The per-group lines repeat the same labels with different numbers, so a
    plain re.search would pick up the first group instead of the total.
    """
    for line in text.splitlines():
        if line.startswith('合计'):
            m = re.search(pattern, line)
            if m:
                try:
                    return int(m.group(1))
                except Exception:
                    return default
    return default


def ledger_status(phase):
    """解析 medium_plus_ledger_status.py 的表格输出，返回 (完成组数, 已审源稿, 已审题数, 总组数)。"""
    rc, out = run([PY, os.path.join('tools', 'medium_plus_ledger_status.py'), phase])
    done = 0
    total = 0
    src = 0
    q = 0
    for line in out.splitlines():
        m = re.match(r'\s*(phase[12]-[a-z]+-\d+)\s+(\d+)\s+(\d+)\s+(\d+)\s+(\d+)\s+(\S+)', line)
        if not m:
            continue
        total += 1
        src += int(m.group(3))
        q += int(m.group(5))
        if m.group(6).strip() == '完成':
            done += 1
    return done, total, src, q, out


def main():
    full = '--full' in sys.argv
    rows = []

    # V-1 知识点稿结构与难度
    rc, out = tool('check_quiz_rework.py')
    ok = parse_int(out, r'通过\s*(\d+)')
    total = parse_int(out, r'节点\s*(\d+)')
    bad = parse_int(out, r'问题\s*(\d+)')
    rows.append(('V-1', '知识点稿结构与难度', 'tools/check_quiz_rework.py',
                 '150 节点全通过；中等7/较难3；简单题 0',
                 '通过 %s / %s，问题 %s 条' % (ok, total, bad), 'PASS' if ok == 150 else 'FAIL'))

    # V-2 任务卷内容审计
    rc, out = tool('audit_h6_quizzes.py')
    n = parse_int(out, r'发现\s*(\d+)\s*处问题')
    rows.append(('V-2', '任务卷内容审计（长度泄答/重复/结构）', 'tools/audit_h6_quizzes.py',
                 '长度泄答 0；跨任务题干重复 0；结构问题 0',
                 '发现 %s 处问题' % n, 'PASS' if n == 0 else 'FAIL'))

    # V-3 题库抽题不变量
    rc, out = tool('audit_quiz_bank.py')
    m = re.search(r'has-easy[:：]\s*(\d+)', out)
    easy = int(m.group(1)) if m else None
    rows.append(('V-3', '题库抽题不变量', 'tools/audit_quiz_bank.py',
                 '无 has-easy 违规；每卷 5 个不同题号、3 单选 + 2 多选',
                 'has-easy 违规 %s 次' % easy, 'PASS' if easy == 0 else 'FAIL'))

    # V-4 Kotlin 夹具
    if full:
        env = dict(os.environ)
        env['JAVA_HOME'] = r'C:\Program Files\Eclipse Adoptium\jdk-17.0.20.101-hotspot'
        rc, out = run([r'.\gradlew', ':app:testDebugUnitTest',
                       '--tests', 'cn.yanxu.study.engine.QuizBankMediumPlusTest',
                       '--tests', 'cn.yanxu.study.engine.AppliedQuizMediumPlusTest',
                       '--offline', '--console=plain'], timeout=1800)
        rows.append(('V-4', '取题器定向夹具', 'gradlew :app:testDebugUnitTest',
                     '两个夹具全部通过',
                     'BUILD SUCCESSFUL' if 'BUILD SUCCESSFUL' in out else '未通过',
                     'PASS' if 'BUILD SUCCESSFUL' in out else 'FAIL'))
    else:
        rows.append(('V-4', '取题器定向夹具', 'gradlew :app:testDebugUnitTest',
                     '两个夹具全部通过', '（加 --full 才跑）', 'SKIP'))

    # V-5 / V-6 台账覆盖
    for code, phase, total_groups, total_units, total_q in (
            ('V-5', 'phase1', 25, 555, 3525),
            ('V-6', 'phase2', 50, 555, 3525)):
        done, total, src, q, _out = ledger_status(phase)
        rows.append((code, '%s 台账覆盖' % ('阶段一' if phase == 'phase1' else '阶段二'),
                     'tools/medium_plus_ledger_status.py %s' % phase,
                     '%d 组全完成，源稿 %d/%d，题目 %d/%d' % (total_groups, total_units, total_units, total_q, total_q),
                     '完成 %s/%s 组，源稿 %s，题目 %s' % (done, total, src, q),
                     'PASS' if (done == total_groups and src == total_units and q == total_q) else 'FAIL'))

    # V-7 改后状态分布
    rc, out = tool('medium_plus_report.py')
    rc2, out2 = run([PY, os.path.join('tools', 'medium_plus_report.py'), 'phase2'])
    rw = parse_int(out2, r'待重写\s*(\d+)')
    scope = parse_int(out2, r'范围待核实\s*(\d+)')
    block = parse_int(out2, r'接入阻塞\s*(\d+)')
    rows.append(('V-7', '改后状态分布', 'tools/medium_plus_report.py phase2',
                 '待重写 + 范围待核实 + 接入阻塞 = 0',
                 '待重写 %s / 范围待核实 %s / 接入阻塞 %s' % (rw, scope, block),
                 'PASS' if (rw == 0 and scope == 0 and block == 0) else 'FAIL'))

    # V-8 任务卷 difficulty=1 归零（与 V-13 同源，这里用 h6 闸门）
    rc, out = tool('check_h6_difficulty_floor.py')
    viol = parse_int(out, r'共\s*(\d+)\s*处违规') or parse_int(out, r'violations=(\d+)')
    rows.append(('V-8', '任务卷 difficulty 归零', 'tools/check_h6_difficulty_floor.py',
                 '任务卷 difficulty=1 归零', 'violations=%s' % viol,
                 'PASS' if viol == 0 else 'FAIL'))

    # V-9 阶段一逐组质量
    bad_groups = []
    missing_groups = []
    for n in range(1, 26):
        g = 'phase1-read-%02d' % n
        if not os.path.exists(os.path.join('requirements', 'medium-plus-2026-10-21',
                                           'ledger', '%s.json' % g)):
            missing_groups.append(g)
            continue
        rc, out = run([PY, os.path.join('tools', 'check_phase1_ledger.py'), g])
        if rc != 0:
            bad_groups.append(g)
    v9_detail = []
    if bad_groups:
        v9_detail.append('未过：%s' % ', '.join(bad_groups))
    if missing_groups:
        v9_detail.append('未开始：%d 组' % len(missing_groups))
    rows.append(('V-9', '阶段一台账逐组质量', 'tools/check_phase1_ledger.py phase1-read-NN',
                 '已落盘组全部 exit 0',
                 '；'.join(v9_detail) if v9_detail else '无',
                 'PASS' if not bad_groups and not missing_groups else 'FAIL'))

    # V-10 / 阶段二逐组质量
    bad2 = []
    missing2 = []
    for n in range(1, 51):
        g = 'phase2-rewrite-%02d' % n
        if not os.path.exists(os.path.join('requirements', 'medium-plus-2026-10-21',
                                           'ledger', '%s.json' % g)):
            missing2.append(g)
            continue
        rc, out = run([PY, os.path.join('tools', 'check_phase2_ledger.py'), g])
        if rc != 0:
            bad2.append(g)
    v10_detail = []
    if bad2:
        v10_detail.append('未过：%s' % ', '.join(bad2))
    if missing2:
        v10_detail.append('未开始：%d 组' % len(missing2))
    rows.append(('V-10', '阶段二台账逐组质量', 'tools/check_phase2_ledger.py phase2-rewrite-NN',
                 '已落盘组全部 exit 0',
                 '；'.join(v10_detail) if v10_detail else '无',
                 'PASS' if not bad2 and not missing2 else 'FAIL'))

    # V-11 / V-12 打包资产与源稿一致
    rc, out = tool('diff_generated_assets.py')
    changed = re.findall(r'changed=(\d+)', out)
    only = re.findall(r'only-in-regenerated=(\d+)', out)
    rows.append(('V-11', '打包资产与源稿一致', 'tools/diff_generated_assets.py',
                 'task/horizon 两项 changed=0',
                 'changed=%s' % (', '.join(changed) if changed else '?'),
                 'PASS' if changed and all(c == '0' for c in changed) else 'FAIL'))
    rows.append(('V-12', '打包缺口（380 卷 / 1,900 题）', 'tools/diff_generated_assets.py',
                 'only-in-regenerated=0；资产 380 卷 / 1,900 题',
                 'only-in-regenerated=%s' % (', '.join(only) if only else '?'),
                 'PASS' if only and all(o == '0' for o in only) else 'FAIL'))

    # V-13 任务卷难度下限（同 V-8，另列以便逐条对账）
    rc, out = tool('check_h6_difficulty_floor.py')
    viol = parse_int(out, r'共\s*(\d+)\s*处违规') or parse_int(out, r'violations=(\d+)')
    rows.append(('V-13', '任务卷难度下限（manifest 侧读难度）', 'tools/check_h6_difficulty_floor.py',
                 'difficulty=1 归零；无非法取值；元数据无漂移', 'violations=%s' % viol,
                 'PASS' if viol == 0 else 'FAIL'))

    # V-14（本轮新增）阶段一台账真值数与源稿交叉核对
    rc, out = run([PY, os.path.join('tools', 'check_phase1_option_truth.py'), '--all'])
    contra = parse_total(out, r'台账自相矛盾\s*(\d+)\s*处')
    findings = parse_total(out, r'已说明的答案键分歧\s*(\d+)\s*处')
    rows.append(('V-14', '阶段一台账真值数交叉核对', 'tools/check_phase1_option_truth.py --all',
                 '台账自称一致却数不上 = 0 处',
                 '台账自相矛盾 %s 处（已说明的答案键分歧 %s 处，为刻意审稿发现）'
                 % (contra if contra is not None else '?',
                    findings if findings is not None else '?'),
                 'PASS' if rc == 0 else 'FAIL'))

    print('=' * 100)
    print('V-1 ~ V-14 验收汇总（%s）' % time_now())
    print('=' * 100)
    print('%-5s %-34s %-9s %s' % ('编号', '验收项', '结果', '实测'))
    print('-' * 100)
    npass = nfail = nskip = 0
    for code, name, cmd, expect, actual, verdict in rows:
        print('%-5s %-34s %-9s %s' % (code, name, verdict, actual))
        if verdict == 'PASS':
            npass += 1
        elif verdict == 'FAIL':
            nfail += 1
        else:
            nskip += 1
    print('-' * 100)
    print('PASS %d / FAIL %d / SKIP %d' % (npass, nfail, nskip))
    print()
    print('说明：本表只反映**当前工作区实测**，未通过项不代表验收完成。')
    return 0 if nfail == 0 else 1


def time_now():
    import datetime
    return datetime.datetime.now().strftime('%Y-%m-%d %H:%M:%S')


if __name__ == '__main__':
    sys.exit(main())
