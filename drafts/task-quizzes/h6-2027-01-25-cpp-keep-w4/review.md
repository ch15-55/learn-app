# 审核：h6:cpp#keep#2027-W4

- **任务**：cppreference 中文文档及自选 C++ 入门教材 · C++ 基础与独立编程 · 二轮巩固（难度 1，30 分钟，状态：未开始）
- **实际章节**：「编译运行与输入输出」节点已学范围（源文件到可执行程序、编译错误与运行错误、std::cin/std::cout 基本用法）
- **5题总预计用时**：3.5 分钟（0.5 + 0.5 + 0.5 + 1.0 + 1.0），计入任务时间，约占任务时长 12%
- **assessmentId**：assess-h6-2027-01-25-cpp-keep-w4-v1（修订号 2，范围指纹 0a25fd2e52cc）
- **本版修订**：第 2 版，阶段二审改至考研中等及以上。五题全部实质重写，题面形态由原来的五道「定义原句识别」改为机制映射题、报错归因题、可观察证据题、诊断修正题与编译判断多选；q1 由「编译器是」改为四阶段流水线现象映射，q2 由「链接器的主要工作是」改为真实报错归因，q3 由「源文件与可执行文件的内容」改为三现象证据题，q4 由「main 函数」改为三类 main 相关报错的归因与修正，q5 由「最小程序要素清单」改为四段真实代码的编译判断多选（答案由 [1,2,3] 改为 [2,3]）。manifest 逐题 difficulty 五题全部由 1 改为 2（简单题标签已废止），mode 由全卷「概念」改为推断/推断/概念/推断/执行。本卷四类 C++ 结论全部用 g++ 8.1.0（MinGW-w64）实测取证。当日范围不变：customSource 与 scope.fingerprint 未动，题目 id 不变。

| 题号 | 当前核心目标 | 融合旧知识 | 旧知识已学证据 | 解题为何需要当前知识 | 答案及校验 |
|---|---|---|---|---|---|
| q1 | G1 编译器的职责定义（本轮改为四阶段现象映射） | 无 | 无（mastery=0、attempts=0、无已完成任务） | 须把预处理、编译、汇编、链接四段各自能观察到的现象分清，才能认出「编译器当场给出语法诊断」这条属于编译阶段 | 答案 [0]；g++ 实测缺分号报 expected ';' before 'return'；错项分别把现象归给预处理、链接、汇编 |
| q2 | G2 链接器的职责定义（本轮改为报错归因） | 无 | 无 | 须知道符号解析只发生在链接阶段，才能把 undefined reference 与语法错误分到两个阶段 | 答案 [2]；实测 expected ';' before '}' token 与 undefined reference to `helper()' 两条原文并存；错项为「都在编译」「都在运行期」「都在预处理」 |
| q3 | G3 源文件与可执行文件的内容本质（本轮改为三现象证据题） | 无 | 无 | 须用「文本 vs 机器指令」的内容差别解释改名为什么无效，而不是只记结论 | 答案 [1]；实测真 exe 头两字节 4d 5a（MZ）、改名后的假 .exe 前 40 字节仍是 #include 纯文本共 73 字节 |
| q4 | G4 main 的入口地位（本轮改为三类 main 报错的归因与修正） | 无 | 无 | 须把「缺入口」「重复定义入口」判给链接阶段、把「返回类型不符」判给编译阶段，并各自给出改法 | 答案 [3]；实测 undefined reference to `WinMain'、multiple definition of `main' 与 first defined here、`'::main' must return `int' 三条原文 |
| q5 | G1/G3/G4 最小程序的编译要求（本轮改为四段代码编译判断多选） | 无 | 无 | 须逐段判断头文件、分号、main 三件事是否齐备，才能定出真正编译通过的两段 | 答案 [2,3]；实测缺 include 报 'cout' is not a member of 'std'（附 did you forget to '#include <iostream>'?）、缺分号报 expected ';'，另两段退出码 0 且分别输出 3 与 2 |

## 覆盖情况

- G1（能说出编译器的职责定义（把源代码翻译成机器可执行形式））：q1、q5 覆盖。
- G2（能说出链接器的职责定义（组合目标文件与库，生成可执行文件））：q2、q4 覆盖。
- G3（能分辨源文件与可执行文件的内容本质（文本 vs 机器指令））：q3、q5 覆盖。
- G4（能说明 main 函数在程序中的地位（入口，缺它链接不成可执行文件））：q4、q5 覆盖。

## 未覆盖内容及理由

- 预处理器各子指令（#define 等）、函数库的组织细节属后续内容；本卷只用 #include 这一条最基础的预处理现象做阶段定位，不展开宏与条件编译。
- 链接器命令行选项（-L、-l、静态库与动态库的区别）不在本节点已学范围内，未出题。
- 追踪、条件、辨析、场景角度由同节点其他稿承担；本轮五题改为机制映射、归因、证据、诊断、编译判断五种形态，与「定义与要素」档位拉开。
- 本轮与同节点其它周更稿的关系：cpp-keep-w3 等稿不在本分片内，无法逐题核对；跨稿重复风险留待中心复核。

## 未学概念检查

五题仅使用：预处理—编译—汇编—链接四段流水线与各段产物、目标文件与符号表、链接期符号解析与去重、main 的入口地位与四要素、#include <iostream>、语句分号、源文件与可执行文件的内容差别、错误信息归属编译期还是链接期——均为本节点已学范围内容；未引入类、模板、指针、命名空间进阶用法、流状态处理等未学概念。q4 提到的链接器报错文案随工具链而异（缺 main 在 MinGW-w64 上显示为 undefined reference to `WinMain'，在 Linux/macOS 上通常显示为 undefined reference to `main'），题面按实测原文书写并注明平台，只作现象描述，不要求记忆平台差异。

## 不必要计算与歧义检查

- 全部为归因与判断题，无数值计算；每个干扰项均给出具体错因。
- q1 四个选项分属预处理、编译、链接、汇编四个不同阶段，同一现象只对应一段，排除靠阶段知识而非荒谬度。
- q2 三个错项分别是「都在编译阶段」「都在运行期」「都在预处理器」的阶段误归，均可由真实经历推出。
- q4 三个错项分别是「全在编译阶段」「全在链接阶段」「只是警告」，其中「只是警告」是与真实经历直接冲突的误解路径。
- q5 四个选项为四段真实代码，两段可编译、两段不可编译，长度接近；解析逐段给出报错原文与所缺的那一样。
- 四选项互异、风格统一；单选 4 题答案位置 0、2、1、3，多选 1 题答案 2 项。

## 融合说明

设备档案 startDate=2026-10-18，mastery、attempts、sessions、错题记录全空，无任何已学证据；本稿为 2027-01-25 的预写稿，前序任务尚未确认完成，不能当作已学。故全稿零融合：五题只围绕本节点「编译运行与输入输出」的二轮巩固范围编写，每题 fusedOldKnowledge 与 oldKnowledgeEvidence 均为空数组，fusionReason 按规范写明。

## 独立复核记录

- 命令：`g++ -std=c++17 -Wall -Wextra <file>.cpp -o <file>.exe`，环境 g++ 8.1.0（MinGW-w64）。
- 退出码与编译器原文输出：o0.cpp 缺 include → `'cout' is not a member of 'std'` 与 note `'std::cout' is defined in header '<iostream>'; did you forget to '#include <iostream>'?`；o1.cpp 缺分号 → `o1.cpp:2:41: error: expected ';' before 'return'`；o2.cpp 完整 → exit=0，运行输出 3；o3.cpp 缺分号 → `o3.cpp:2:41: error: expected ';' before '}' token`；o4.cpp 多一行局部变量 → exit=0，运行输出 2。
- 链接类：undef.cpp（只声明 helper 未定义）→ `undefined reference to 'helper()'` 与 `collect2.exe: error: ld returned 1 exit status`；nomain.cpp（无 main）→ `undefined reference to 'WinMain'` 与 `ld returned 1 exit status`；dup1.cpp+dup2.cpp（两个 main）→ `multiple definition of 'main'` 与 `first defined here`；voidmain.cpp → `'::main' must return 'int'`。
- 二进制对照：ok.exe 前两字节 4d 5a 90 00（MZ 头，56709 字节）；把同样源码改名成的假 .exe 前 40 字节仍是 `#include <iostream>...` 纯文本（73 字节）。
- 长度泄答复核：各题正确项平均长度 ÷ 错项平均长度分别为 1.28、1.48、0.90、1.52、1.29，均未超过 1.6（brief 的 1.9 阈值亦满足）。
- 解析一律按内容引用选项，全卷无「选项 A」「第 2 项」类位置指代；五个题干在 drafts/task-quizzes 全库内无完全相同者。
