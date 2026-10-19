"""Run against the frozen release on the audit emulator, never a physical device."""
from pathlib import Path
import hashlib
import json
import shutil
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[2]
EVIDENCE = ROOT / '_review/deep-audit-1.7.10-2026-10-19'
HARNESS = Path('F:/yanxu-audit-1710-20261019')
ADB = 'F:/android-toolchain/sdk/platform-tools/adb.exe'
SHA = '5d96f2ee54166f33109af2c713ff608a19767039a19d2ccad649c3582c43c8da'

def adb(*args):
    result = subprocess.run([ADB, '-s', 'emulator-5556', *map(str, args)], capture_output=True, timeout=1200)
    output = (result.stdout + result.stderr).decode('utf-8', errors='replace')
    if result.returncode:
        raise RuntimeError(output)
    return output

def main():
    assert 'yanxu-audit172' in adb('emu', 'avd', 'name')
    assert hashlib.sha256((EVIDENCE / 'tested-release.apk').read_bytes()).hexdigest() == SHA
    test = HARNESS / 'app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk'
    print(adb('install', '-r', EVIDENCE / 'tested-release.apk'), flush=True)
    print(adb('install', '-r', test), flush=True)
    for name in sys.argv[1:] or ['Feasibility179Test', 'Acceptance179RepositoryTest', 'Deep1710RepositoryTest', 'Deep1710UiTest', 'Remediation179UiTest']:
        output = adb('shell', 'am', 'instrument', '-w', '-e', 'class', 'cn.yanxu.study.' + name, 'cn.yanxu.study.test/androidx.test.runner.AndroidJUnitRunner')
        (EVIDENCE / ('device-' + name.replace('#', '-') + '.txt')).write_text(output, encoding='utf-8')
        print(name, output[-14000:], flush=True)
    target = HARNESS / 'collected'
    target.mkdir(exist_ok=True)
    adb('pull', '/sdcard/Android/data/cn.yanxu.study/files', target)
    dest = EVIDENCE / 'device-files'
    dest.mkdir(exist_ok=True)
    for file in target.rglob('*'):
        if file.is_file() and file.name.startswith(('deep1710-', 'feasible179-', 'rem179-')):
            shutil.copy2(file, dest / file.name)
    source = EVIDENCE / 'harness-source'
    source.mkdir(exist_ok=True)
    for file in (HARNESS / 'app/src/androidTest/java/cn/yanxu/study').glob('*.kt'):
        shutil.copy2(file, source / file.name)
    shutil.copy2(test, EVIDENCE / 'executed-tests.apk')
    installed = next(line.removeprefix('package:').strip() for line in adb('shell', 'pm', 'path', 'cn.yanxu.study').splitlines() if line.strip().endswith('base.apk'))
    local = HARNESS / 'installed-base.apk'
    adb('pull', installed, local)
    actual = hashlib.sha256(local.read_bytes()).hexdigest()
    assert actual == SHA
    (EVIDENCE / 'installed-apk-verification.json').write_text(json.dumps({'sha256': actual, 'matchesFrozenRelease': True}, indent=2), encoding='utf-8')
    print('COLLECTED; installed APK SHA matches delivered release', flush=True)

if __name__ == '__main__':
    main()
