# -*- coding: utf-8 -*-
"""检查已确认的题目缺陷是否已在正式资产 app/src/main/assets/task_quizzes.json 中生效。

背景：知识点稿（drafts/quiz-rework/*.json）的题目会被生成器写进正式资产，
所以这些源稿里的答案键错误、错因走不通、difficulty=1 等缺陷
**此刻就在用户手上生效**。本工具把「阶段一/阶段二已查实的缺陷」与正式资产逐条对账，
输出「哪些是活缺陷、哪些不在资产里」。

只读工具：不写任何文件，不改任何资产。

用法：
    python tools/check_live_asset_defects.py            # 打印对账结果
    python tools/check_live_asset_defects.py --json     # 机器可读
退出码：
    0 = 对账完成（活缺陷清单已打印）
    1 = 资产结构异常
"""
import json
import io
import os
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ASSET = os.path.join(ROOT, 'app', 'src', 'main', 'assets', 'task_quizzes.json')

# (节点, 题号后缀, 缺陷一句话, 证据来源)
KNOWN = [
    ('cs-128', 'a3', '答案键指错：answers=[1] 应为 [0]，与本稿解析【正确】段矛盾', 'phase1-read-14'),
    ('cs-128', 'a1', '错因与数值对不上：8 ms 的真实路径是「带宽当 1 Mb/s」', 'phase1-read-14'),
    ('cs-128', 'c3', '错因与数值对不上：「12 个 RTT」无自然可达路径', 'phase1-read-14'),
    ('cs-119', 'q1', '答案集存疑：与同节点知识点稿对同一命题判定冲突', 'phase1-read-14'),
    ('cs-119', 'q2', '与同节点 a3 参数完全重复、答案相同', 'phase1-read-05'),
    ('cs-094', 'q1', '接入阻塞：difficulty=1，check_quiz_rework 直接 FAIL', 'phase1-read-05'),
    ('math-051', 'a3', '答案键指错：answers=[3] 指向错误选项', 'phase1-read-01'),
    ('math-016', 'c3', '答案键指错：answers=[1] 应为 [2]（MVT 上界 2 可取到）；**源稿已由中心修正，待 H-0 重建后资产才同步**', 'phase1-read-16'),
    ('math-014', 'q3', '背公式即可作答，难度低于中等', 'phase1-read-14'),
    ('math-039', 'a3', '解析错因陈述与数值不符', 'phase1-read-14'),
    ('math-039', 'c2', '解析错因陈述与数值不符', 'phase1-read-14'),
    ('math-039', 'c3', '解析错因陈述与数值不符', 'phase1-read-14'),
    ('math-064', 'q1', '答案由措辞直接暴露，难度低于中等', 'phase1-read-14'),
    ('math-060', 'c2', '题面条件不足（缺 0<p<1）', 'phase1-read-01'),
    ('math-052', 'q1', '存在第二个必然正确项，解析用反例否定无效', 'phase1-read-01'),
    ('math-030', 'q1', '接入阻塞：difficulty=1', 'phase1-read-05'),
    ('math-030', 'q2', '接入阻塞：difficulty=1', 'phase1-read-05'),
    ('cs-090', 'a1', '三个错因都算不出 14/16/17', 'phase1-read-01'),
    ('cs-116', 'a2', '512 MB 的错误路径实际只能推出 32 MB', 'phase1-read-01'),
    ('cs-103', 'c2', '干扰项错因与数值对不上', 'phase1-read-14'),
    ('cs-113', 'q3', '第三个错项路径未点明，manifest 自检说明有误', 'phase1-read-14'),
    ('cpp-076', 'q1', 'difficulty=1，check_quiz_rework FAIL', 'phase1-read-14'),
    ('cpp-076', 'q2', 'difficulty=1，check_quiz_rework FAIL', 'phase1-read-14'),
    ('cpp-076', 'a1', '解析称「i 最大为 2」，实测 i 可达 3', 'phase1-read-14'),
    ('cpp-076', 'q3', '题面未标注 C++ 标准，标准上浮答案集会翻转', 'phase1-read-14'),
    ('math-053', 'a2', '长度泄答 2.00（正确项恰最长）', 'phase2-rewrite-03'),
]


def main():
    if not os.path.exists(ASSET):
        print('找不到正式资产：%s' % ASSET)
        return 1
    with io.open(ASSET, encoding='utf-8') as f:
        d = json.load(f)
    nodes = d.get('nodes') or {}

    live, absent = [], []
    for node, suf, desc, src in KNOWN:
        n = nodes.get(node)
        if n is None:
            absent.append((node, suf, desc, src, '节点不在资产中'))
            continue
        if isinstance(n, list):
            qs = n
        elif isinstance(n, dict):
            qs = n.get('questions') or []
        else:
            absent.append((node, suf, desc, src, '资产节点结构异常'))
            continue
        hit = None
        for q in qs:
            qid = str(q.get('id', ''))
            if qid == '%s-%s' % (node, suf) or qid.endswith('-' + suf):
                hit = q
                break
        if hit is None:
            absent.append((node, suf, desc, src, '题号不在资产中'))
            continue
        live.append({
            'nodeId': node,
            'questionId': hit.get('id'),
            'difficulty': hit.get('difficulty'),
            'answers': hit.get('answers'),
            'defect': desc,
            'source': src,
        })

    if '--json' in sys.argv:
        print(json.dumps({
            'asset': os.path.relpath(ASSET, ROOT).replace('\\', '/'),
            'assetNodes': len(nodes),
            'liveCount': len(live),
            'live': live,
            'notInAsset': [{'nodeId': a, 'suffix': b, 'defect': c, 'source': e, 'why': f}
                           for a, b, c, e, f in absent],
        }, ensure_ascii=False, indent=2))
        return 0

    print('正式资产：%s（节点 %d 个）' % (os.path.relpath(ASSET, ROOT).replace('\\', '/'), len(nodes)))
    print()
    print('=== 已在正式资产中生效的缺陷：%d 项 ===' % len(live))
    for r in live:
        print('  %-11s %-15s difficulty=%-4s %s  [%s]'
              % (r['nodeId'], r['questionId'], r['difficulty'], r['defect'], r['source']))
    print()
    print('=== 资产中未找到对应题：%d 项 ===' % len(absent))
    for a, b, c, e, f in absent:
        print('  %-11s -%-4s %s（%s）' % (a, b, c, f))
    print()
    print('说明：知识点稿 defects 会随 H-0 重建一并修好；'
          '任务卷（drafts/task-quizzes/）的问题不在本资产里，另查 horizon_task_quizzes.json。')
    return 0


if __name__ == '__main__':
    sys.exit(main())
