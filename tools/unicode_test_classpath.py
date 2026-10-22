# -*- coding: utf-8 -*-
"""把测试类路径收成一个 ASCII 清单 JAR。

Gradle 8.11 的 worker 会把 -cp 写进 @argfile。Windows 启动器按系统 ANSI 代码页读这个文件，
中文路径会坏掉。清单里只放百分号编码的 file URI，启动器就能顺着清单找到真正的类。

自测：正例从含“学习”的目录加载类；反例指向不存在的目录，必须是 ClassNotFound。
"""
from __future__ import annotations

import shutil
import subprocess
import sys
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
FOLD = 70


def file_uri(path: Path, directory: bool) -> str:
    uri = path.resolve().as_uri()
    if directory and not uri.endswith("/"):
        uri += "/"
    if any(ord(ch) > 127 for ch in uri):
        raise SystemExit("uri is not ASCII: " + uri)
    return uri


def manifest_bytes(entries: list[tuple[Path, bool]]) -> bytes:
    logical = "Class-Path: " + " ".join(file_uri(path, directory) for path, directory in entries)
    if any(ord(ch) > 127 for ch in logical):
        raise SystemExit("manifest is not ASCII")
    folded = "\r\n ".join(logical[i:i + FOLD] for i in range(0, len(logical), FOLD))
    return ("Manifest-Version: 1.0\r\n" + folded + "\r\n\r\n").encode("ascii")


def write_jar(dest: Path, entries: list[tuple[Path, bool]]) -> int:
    dest.parent.mkdir(parents=True, exist_ok=True)
    body = manifest_bytes(entries)
    with zipfile.ZipFile(dest, "w") as jar:
        jar.writestr("META-INF/MANIFEST.MF", body)
    return len(entries)


def java_bin() -> Path:
    home = Path(r"C:\Program Files\Eclipse Adoptium\jdk-17.0.20.101-hotspot")
    if (home / "bin" / "javac.exe").is_file():
        return home / "bin"
    found = shutil.which("javac")
    if not found:
        raise SystemExit("javac not found")
    return Path(found).resolve().parent


def selftest() -> int:
    base = ROOT / "build" / "unicode-classpath-selftest"
    classes = base / "classes-学习"
    missing = base / "missing-does-not-exist"
    if classes.exists():
        shutil.rmtree(classes)
    if missing.exists():
        shutil.rmtree(missing)
    classes.mkdir(parents=True)
    source = base / "UnicodeClasspathProbe.java"
    source.write_text(
        "public class UnicodeClasspathProbe {\n"
        "  public static void main(String[] args) { System.out.println(\"PROBE_OK\"); }\n"
        "}\n",
        encoding="utf-8",
    )
    javac = java_bin() / "javac.exe"
    java = java_bin() / "java.exe"
    compiled = subprocess.run(
        [str(javac), "-encoding", "UTF-8", "-d", str(classes), str(source)],
        capture_output=True, text=True, encoding="utf-8", errors="replace",
    )
    if compiled.returncode != 0:
        sys.stderr.write(compiled.stdout + compiled.stderr)
        return 1
    positive_jar = base / "positive.jar"
    negative_jar = base / "negative.jar"
    positive_entries = write_jar(positive_jar, [(classes, True)])
    negative_entries = write_jar(negative_jar, [(missing, True)])
    manifest = zipfile.ZipFile(positive_jar).read("META-INF/MANIFEST.MF")
    ascii_ok = all(b < 128 for b in manifest) and b"%E5%AD%A6" in manifest
    positive = subprocess.run(
        [str(java), "-cp", str(positive_jar), "UnicodeClasspathProbe"],
        capture_output=True, text=True, encoding="utf-8", errors="replace",
    )
    negative = subprocess.run(
        [str(java), "-cp", str(negative_jar), "UnicodeClasspathProbe"],
        capture_output=True, text=True, encoding="utf-8", errors="replace",
    )
    positive_ok = positive.returncode == 0 and "PROBE_OK" in positive.stdout
    negative_ok = negative.returncode != 0 and "ClassNotFoundException" in (negative.stderr + negative.stdout)
    print(
        "selftest positive=%d negative=%d manifest_entries=%d manifest_ascii=%d expected=2"
        % (int(positive_ok), int(negative_ok), positive_entries + negative_entries, int(ascii_ok))
    )
    if not (positive_ok and negative_ok and ascii_ok and positive_entries == 1 and negative_entries == 1):
        sys.stderr.write(positive.stdout + positive.stderr + negative.stdout + negative.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(selftest())
