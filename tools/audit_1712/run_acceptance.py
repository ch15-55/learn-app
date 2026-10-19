"""Run 1.7.12 release tests on the separately owned verify1711 emulator."""
from pathlib import Path
import hashlib
import json
import shutil
import subprocess
import sys
from prepare_acceptance import ROOT, E, H, SHA

ADB = 'F:/android-toolchain/sdk/platform-tools/adb.exe'

def adb(*args):
    p = subprocess.run([ADB, '-s', 'emulator-5558', *map(str, args)], capture_output=True, timeout=1200)
    output = (p.stdout + p.stderr).decode('utf-8', errors='replace')
    if p.returncode:
        raise RuntimeError(output)
    return output

def main():
    assert 'yanxu-verify1711' in adb('emu', 'avd', 'name')
    assert hashlib.sha256((E / 'tested-release.apk').read_bytes()).hexdigest() == SHA
    test = H / 'app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk'
    print(adb('install', '-r', E / 'tested-release.apk'), flush=True)
    print(adb('install', '-r', test), flush=True)
    classes = sys.argv[1:] or ['Feasibility179Test', 'Acceptance179RepositoryTest', 'Deep1710RepositoryTest', 'Deep1710UiTest', 'Remediation179UiTest', 'Acceptance1711RepositoryTest', 'Acceptance1711UiTest', 'Acceptance1712RepositoryTest', 'Acceptance1712UiTest']
    for name in classes:
        output = adb('shell', 'am', 'instrument', '-w', '-e', 'class', 'cn.yanxu.study.' + name, 'cn.yanxu.study.test/androidx.test.runner.AndroidJUnitRunner')
        (E / ('device-' + name.replace('#', '-') + '.txt')).write_text(output, encoding='utf-8')
        print(name, output[-18000:], flush=True)
    pulled = H / 'collected'
    pulled.mkdir(exist_ok=True)
    adb('pull', '/sdcard/Android/data/cn.yanxu.study/files', pulled)
    target = E / 'device-files'
    target.mkdir(exist_ok=True)
    for file in pulled.rglob('*'):
        if file.is_file() and file.name.startswith(('accept1711-', 'deep1710-', 'feasible179-', 'rem179-', 'accept1712-')):
            shutil.copy2(file, target / file.name)
    source = E / 'harness-source'
    source.mkdir(exist_ok=True)
    for file in (H / 'app/src/androidTest/java/cn/yanxu/study').glob('*.kt'):
        shutil.copy2(file, source / file.name)
    shutil.copy2(test, E / 'executed-tests.apk')
    installed = next(line.removeprefix('package:').strip() for line in adb('shell', 'pm', 'path', 'cn.yanxu.study').splitlines() if line.strip().endswith('base.apk'))
    local = H / 'installed-base.apk'
    adb('pull', installed, local)
    actual = hashlib.sha256(local.read_bytes()).hexdigest()
    assert actual == SHA
    (E / 'installed-verification.json').write_text(json.dumps({'sha256': actual, 'matchesFrozenRelease': True, 'testApkSha256': hashlib.sha256(test.read_bytes()).hexdigest()}, indent=2), encoding='utf-8')
    print('COLLECTED; installed release SHA matches target', flush=True)

if __name__ == '__main__':
    main()
