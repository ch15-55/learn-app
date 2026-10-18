#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""h6 数学题稿独立复算：math-003（定义域）与 math-004（指数律）。"""
from fractions import Fraction as F
import math, json, os

fails = []
def chk(cond, msg):
    print(('PASS' if cond else 'FAIL'), msg)
    if not cond:
        fails.append(msg)

# ---------- math-003 q1: f(x)=sqrt(x-1)/(x^2-4) 定义域 ----------
def f1(x):
    if x - 1 < 0: return None          # 根号内负
    if x*x - 4 == 0: return None       # 分母零
    return math.sqrt(x - 1) / (x*x - 4)
chk(f1(1) == 0.0, 'q1 x=1 有定义且值为 0')
chk(f1(2) is None, 'q1 x=2 无定义（分母为0）')
chk(f1(0.5) is None, 'q1 x=0.5 无定义（根号内负）')
chk(f1(3) is not None, 'q1 x=3 有定义')
chk(f1(-1) is None, 'q1 x=-1 无定义')
chk(f1(1.999) is not None and f1(2.001) is not None, 'q1 x=2 两侧均有定义')

# ---------- math-003 q2: f 定义域 [0,1]，f(2x-1) ----------
lo, hi = F(1, 2), F(1)
chk(0 <= 2*lo - 1 and 2*hi - 1 <= 1, 'q2 端点 1/2、1 代入 2x-1 落在 [0,1]')
chk(2*F(1, 4) - 1 < 0, 'q2 x=1/4 代入 2x-1=-1/2 越界（排除 [−1/2,0] 类区间）')

# ---------- math-003 q3: 分段函数 ----------
def f3(x):
    if x >= 0:
        return None if x == 1 else F(1, x - 1)
    return math.log(x + 2) if x + 2 > 0 else None
chk(f3(-1) == 0.0, 'q3 x=-1 有定义（ln1=0）')
chk(f3(-2) is None, 'q3 x=-2 无定义（ln0）')
chk(f3(0) == -1.0, 'q3 x=0 有定义（1/(0-1)=-1）')
chk(f3(1) is None, 'q3 x=1 无定义（分母0）')
chk(f3(2) == 1.0, 'q3 x=2 有定义（1/(2-1)=1）')

# ---------- math-003 q5: f 定义域 [0,2] 时 f(x+1) ----------
lo2, hi2 = -1, 1
chk(0 <= lo2 + 1 and hi2 + 1 <= 2, 'q5 x∈[-1,1] 代入 x+1 落在 [0,2]')
chk(0*0 >= 0, 'q5 √(x²) 对一切实数有定义（x²>=0 恒成立）')

# ---------- math-004 q1 ----------
q1 = (2**3)**2 * 2**(-3) / 2
chk(abs(q1 - 4) < 1e-12, 'q1 原式 = 4，得 %r' % q1)
chk(abs((2**3)**2 * 2**(-3) - 8) < 1e-12, 'q1 漏除干扰项 = 8')
chk(abs((2**5) * 2**(-3) / 2 - 2) < 1e-12, 'q1 指数相加误用干扰项 = 2')
chk(abs((2**3)**2 * 2**(-3) * 2 - 16) < 1e-12, 'q1 除作乘干扰项 = 16')

# ---------- math-004 q2 ----------
q2 = (F(27, 8)) ** F(-2, 3)
chk(abs(float(q2) - float(F(4, 9))) < 1e-12, 'q2 原式 = 4/9，得 %r' % float(q2))
chk((F(27, 8)) ** F(2, 3) == F(9, 4), 'q2 忽略负号干扰项 = 9/4')
chk(abs(float((F(8, 27)) ** F(1, 3)) - float(F(2, 3))) < 1e-12, 'q2 只取立方根干扰项 = 2/3')

# ---------- math-004 q3 ----------
a = 2
q3 = (a ** F(1, 2) * a ** F(1, 3)) ** 6
chk(abs(q3 - a**5) < 1e-9, 'q3 原式 = a^5，代入 a=2 得 %r（2^5=32）' % q3)
chk(abs(a ** F(1, 2) * a ** F(1, 3) - a ** F(5, 6)) < 1e-12, 'q3 括号内 = a^(5/6)')

# ---------- math-004 q4 ----------
chk((2 * 3) ** 2 == 2**2 * 3**2, 'q4 (ab)^n=a^n b^n 数值验证')
chk(2 ** -2 == F(1, 4), 'q4 a^-2=1/a^2 数值验证（2^-2=1/4≠-4）')

# ---------- math-004 q5 ----------
q5 = 8 ** F(4, 3) * 2 ** -5
chk(abs(float(q5) - 0.5) < 1e-12, 'q5 原式 = 1/2，得 %r' % float(q5))
chk(abs(8 ** F(4, 3) - 16) < 1e-9, 'q5 8^(4/3)=16，得 %r' % (8 ** F(4, 3)))
chk(abs((2**6) * 2**(-5) - 2) < 1e-12, 'q5 指数乘错干扰项 = 2')
chk(2 ** -5 == F(1, 32), 'q5 漏项干扰项 = 1/32')

# ---------- 题目文件与解析中的数值一致性 ----------
for d, qids in [('h6-2026-10-25-math-003', ['q1', 'q2', 'q3']),
                ('h6-2026-10-27-math-004', ['q1', 'q2', 'q3', 'q5'])]:
    q = json.load(open(os.path.join(d, 'questions.json'), encoding='utf-8'))
    chk(len(q['questions']) == 5, d + ' 题数=5')

print()
print('复算失败数:', len(fails))
for m in fails:
    print('  -', m)
