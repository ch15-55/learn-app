#!/bin/bash
# 本轮（并行 C 线）独立验证离线 PDF 阅读纯逻辑。
# 排程线正在改 engine 半成品（pinAvoidCourses 等），导致 app 的整个 unitTest 源集
# 暂时编译不过；本脚本只编译本线的纯逻辑文件与本线单测，不涉及他人文件。
set -e
cd /f/学习app
M2="C:/Users/33719/.gradle/caches/modules-2/files-2.1"
JAVA="C:/Program Files/Eclipse Adoptium/jdk-17.0.20.101-hotspot/bin/java"
KC="$M2/org.jetbrains.kotlin/kotlin-compiler-embeddable/2.1.21/70a69b95905e33806fbee6c6c9c48e2b2b2b4da4/kotlin-compiler-embeddable-2.1.21.jar"
STD="$M2/org.jetbrains.kotlin/kotlin-stdlib/2.1.21/97a0975aa19d925e109537af60eb46902920015c/kotlin-stdlib-2.1.21.jar"
SR="$M2/org.jetbrains.kotlin/kotlin-script-runtime/2.1.21/e274d560d10526099330411c45961f04d85e77b9/kotlin-script-runtime-2.1.21.jar"
DE="$M2/org.jetbrains.kotlin/kotlin-daemon-embeddable/2.1.21/2376f98b59395adad949ca19811283fafb1b2e31/kotlin-daemon-embeddable-2.1.21.jar"
CO="$M2/org.jetbrains.kotlinx/kotlinx-coroutines-core-jvm/1.8.0/ac1dc37a30a93150b704022f8d895ee1bd3a36b3/kotlinx-coroutines-core-jvm-1.8.0.jar"
AN="$M2/org.jetbrains/annotations/23.0.0/8cc20c07506ec18e0834947b84a864bfc094484e/annotations-23.0.0.jar"
TR="$M2/org.jetbrains.intellij.deps/trove4j/1.0.20200330/3afb14d5f9ceb459d724e907a21145e8ff394f02/trove4j-1.0.20200330.jar"
JU="$M2/junit/junit/4.13.2/8ac9e16d933b6fb43bc7f576336b8f4d7eb5ba12/junit-4.13.2.jar"
HC="$M2/org.hamcrest/hamcrest-core/1.3/42a25dc3219429f0e5d060061f71acb49bf010a0/hamcrest-core-1.3.jar"
OUT=".parpdf-tmp/out"
rm -rf "$OUT"
mkdir -p "$OUT"
"$JAVA" -cp "$KC;$STD;$SR;$DE;$CO;$AN;$TR" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler \
  -nowarn -no-stdlib -jvm-target 17 \
  -classpath "$STD;$JU;$HC" -d "$OUT" \
  app/src/main/java/cn/yanxu/study/ui/PdfReadingLogic.kt \
  app/src/test/java/cn/yanxu/study/ui/PdfReadingLogicTest.kt
# Git Bash 会把分号转换；用 MSYS_NO_PATHCONV 禁用并转成 Windows 路径
export MSYS_NO_PATHCONV=1
WIN_OUT=$(cygpath -w "$OUT")
WIN_STD=$(cygpath -w "$STD")
WIN_JU=$(cygpath -w "$JU")
WIN_HC=$(cygpath -w "$HC")
"$JAVA" -cp "$WIN_OUT;$WIN_STD;$WIN_JU;$WIN_HC" org.junit.runner.JUnitCore cn.yanxu.study.ui.PdfReadingLogicTest
