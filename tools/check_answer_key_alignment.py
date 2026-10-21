# -*- coding: utf-8 -*-
"""检查题目答案键与解析【正确】段是否一致。

背景：`cs-128-a3` 这类缺陷——`answers` 指向的选项与解析【正确】段讲的不是同一项——
会让 App 直接判错。这类缺陷结构检查发现不了（JSON 合法、下标合法、四项齐全），
本工具用「选项文本是否出现在【正确】段」来对账。

只读工具，不改任何文件。
用法：python tools/check_answer_key_alignment.py [--paths A,B] [--warn-only]
"""
import json
import io
import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
sys.stdout.reconfigure(encoding='utf-8')

SEC_CORRECT = '【正确】'
SEC_WRONG = '【错项】'
SEC_POINT = '【考点】'

WS = re.compile(r'\s+')

# 选项文本短于这个长度就不做「原文包含」判定——短选项（如 "3"、"true"）
# 在解析里被顺带提到是常态，包含判定没有意义。
MIN_KEY_LEN = 6


def norm(t):
    """归一化：去空白、去全角括号差异、保留可比字符。"""
    if not isinstance(t, str):
        return ''
    t = WS.sub('', t)
    return t


def split_sections(exp):
    """把解析切成 (正确段, 错项段, 全文)。"""
    if not isinstance(exp, str):
        return '', '', ''
    i = exp.find(SEC_CORRECT)
    if i < 0:
        return '', '', exp
    j = exp.find(SEC_WRONG, i)
    k = exp.find(SEC_POINT, i)
    if j < 0:
        j = k if k > 0 else len(exp)
    if k < 0:
        k = len(exp)
    correct = exp[i + len(SEC_CORRECT):j]
    wrong = exp[j + len(SEC_WRONG):k] if j < len(exp) and SEC_WRONG in exp else ''
    return correct, wrong, exp


def option_key(opt):
    """取选项的可比片段。

    只用**整段归一化后的选项文本**（长度 >= MIN_KEY_LEN），
    不用「最长 token」那种松散片段——那会把「3」「5」这类短数值
    在解析里随便出现一次就判成矛盾，误报率极高（实测 1068 处，实为噪声）。
    """
    o = norm(opt)
    if len(o) < MIN_KEY_LEN:
        return ''
    return o


def check_question(q):
    """返回 (errors, warns)。

    重要定位说明：本工具**不是闸门**，是**复核候选清单**。
    「非答案选项的文本逐字出现在【正确】段」既可能是真矛盾
    （`cs-128-a3`：答案键写 G 的 MAC，【正确】段说源 MAC 是 A 的），
    也可能是正常文风（子串碰撞 `x<2 且 x≠−1` ⊂ `x<2 且 x≠−1 且 x≠1`；
    中间量 `0.16 ms` 是发送时延、选项 `5.16 ms` 才是答案）。
    而真正的矛盾（解析改写而非照抄）又**扫不出来**。
    所以只做候选，逐条要人/Agent 读题判定。
    """
    errors, warns = [], []
    opts = q.get('options') or []
    ans = q.get('answers') or []
    exp = q.get('explanation') or ''
    if not opts or not ans or not isinstance(exp, str) or SEC_CORRECT not in exp:
        return errors, warns
    correct_sec, wrong_sec, full = split_sections(exp)
    c_norm, w_norm = norm(correct_sec), norm(wrong_sec)
    f_norm = norm(full)
    ans = set(ans)

    # 降噪 1：若某错项文本是某个**答案项**文本的子串（或反之），
    # 那是「选项互相包含」的写法，不是解析讲错了，剔除。
    ans_keys = [norm(o) for i, o in enumerate(opts) if i in ans and norm(o)]
    ans_keys.sort(key=len, reverse=True)

    def subsumed(key):
        for ak in ans_keys:
            if key != ak and (key in ak or ak in key):
                return True
        return False

    for i, o in enumerate(opts):
        key = option_key(o)
        if not key:
            continue
        in_correct = key in c_norm
        in_wrong = key in w_norm
        if i in ans:
            if not in_correct and key not in f_norm:
                warns.append('正确项文本未在解析中出现（可能是意译，不必然是缺陷）：%r' % (o,))
        else:
            if in_correct and not subsumed(key):
                errors.append('非答案选项的文本逐字出现在解析【正确】段：%r' % (o,))
            elif not in_wrong and key not in f_norm:
                warns.append('错项文本在解析中完全找不到：%r' % (o,))
    return errors, warns


def iter_questions():
    """遍历两类源稿里的题目。"""
    # 知识点稿：drafts/quiz-rework/**/*.json
    base = os.path.join(ROOT, 'drafts', 'quiz-rework')
    for dirpath, _dirs, files in os.walk(base):
        for fn in sorted(files):
            if not fn.endswith('.json'):
                continue
            p = os.path.join(dirpath, fn)
            rel = os.path.relpath(p, ROOT).replace('\\', '/')
            try:
                d = json.load(io.open(p, encoding='utf-8'))
            except Exception as e:
                yield rel, None, 'JSON 解析失败: %s' % e
                continue
            for q in (d.get('questions') or []):
                yield rel, q, None
    # 任务卷：drafts/task-quizzes/*/questions.json
    base = os.path.join(ROOT, 'drafts', 'task-quizzes')
    for name in sorted(os.listdir(base)):
        p = os.path.join(base, name, 'questions.json')
        if not os.path.exists(p):
            continue
        rel = os.path.relpath(p, ROOT).replace('\\', '/')
        try:
            d = json.load(io.open(p, encoding='utf-8'))
        except Exception as e:
            yield rel, None, 'JSON 解析失败: %s' % e
            continue
        for q in (d.get('questions') or []):
            yield rel, q, None


def main():
    warn_only = '--warn-only' in sys.argv
    limit = None
    for a in sys.argv[1:]:
        if a.startswith('--paths='):
            limit = [x.strip() for x in a.split('=', 1)[1].split(',') if x.strip()]

    n_q = 0
    errs = []
    warns = []
    for rel, q, err in iter_questions():
        if limit and not any(rel.startswith(p) for p in limit):
            continue
        if err:
            errs.append((rel, '-', [err]))
            continue
        if not isinstance(q, dict):
            continue
        n_q += 1
        e, w = check_question(q)
        qid = q.get('id') or '?'
        if e:
            errs.append((rel, qid, e))
        if w:
            warns.append((rel, qid, w))

    print('扫描题目 %d 道' % n_q)
    print()
    print('=== 错误：答案键与解析【正确】段矛盾（%d 处）===' % len(errs))
    for rel, qid, msgs in errs:
        for m in msgs:
            print('  %s :: %s :: %s' % (rel, qid, m))
    print()
    print('=== 提示（%d 处）===' % len(warns))
    for rel, qid, msgs in warns:
        for m in msgs:
            print('  %s :: %s :: %s' % (rel, qid, m))
    print()
    if warn_only:
        return 0
    return 1 if errs else 0


if __name__ == '__main__':
    sys.exit(main())
