"""Freeze the delivered APK and build an external test-only harness, without changing app sources."""
from pathlib import Path
import hashlib
import json
import shutil
import zipfile

ROOT = Path(__file__).resolve().parents[2]
EVIDENCE = ROOT / '_review/deep-audit-1.7.10-2026-10-19'
HARNESS = Path('F:/yanxu-audit-1710-20261019')
EXPECTED = '5d96f2ee54166f33109af2c713ff608a19767039a19d2ccad649c3582c43c8da'

def prepare():
    EVIDENCE.mkdir(parents=True, exist_ok=True)
    assert not HARNESS.exists(), 'Use a fresh harness; do not overwrite another run'
    HARNESS.mkdir()
    apk = ROOT / 'dist/YanXu.apk'
    assert hashlib.sha256(apk.read_bytes()).hexdigest() == EXPECTED
    shutil.copy2(apk, EVIDENCE / 'tested-release.apk')
    for name in ['settings.gradle.kts', 'build.gradle.kts', 'gradle.properties', 'gradlew.bat', 'local.properties']:
        shutil.copy2(ROOT / name, HARNESS / name)
    shutil.copytree(ROOT / 'gradle', HARNESS / 'gradle')
    (HARNESS / 'app/src/main').mkdir(parents=True)
    (HARNESS / 'app/src/main/AndroidManifest.xml').write_text('<manifest xmlns:android="http://schemas.android.com/apk/res/android"><application /></manifest>', encoding='utf-8')
    gradle = (ROOT / 'app/build.gradle.kts').read_text(encoding='utf-8').replace('    alias(libs.plugins.ksp)\n', '')
    gradle = '\n'.join(line for line in gradle.splitlines() if not line.startswith('ksp {') and 'ksp(libs.room.compiler)' not in line)
    (HARNESS / 'app/build.gradle.kts').write_text(gradle + '\ndependencies { androidTestCompileOnly(files("frozen-target-api.jar")) }\n', encoding='utf-8')
    classes = Path('F:/yanxu-build/743691007/app/tmp/kotlin-classes/release')
    assert (classes / 'cn/yanxu/study/data/Repository.class').exists()
    with zipfile.ZipFile(HARNESS / 'app/frozen-target-api.jar', 'w', zipfile.ZIP_DEFLATED) as archive:
        for file in classes.rglob('*'):
            if file.is_file():
                archive.write(file, file.relative_to(classes).as_posix())
    tests = HARNESS / 'app/src/androidTest/java/cn/yanxu/study'
    tests.mkdir(parents=True)
    for file in Path(__file__).parent.glob('*.kt'):
        shutil.copy2(file, tests / file.name)
    hashes = {}
    for file in (ROOT / 'app/src/main').rglob('*'):
        if file.is_file() and file.suffix in {'.kt', '.xml', '.json'}:
            relative = file.relative_to(ROOT)
            dest = EVIDENCE / 'frozen-source' / relative
            dest.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy2(file, dest)
            hashes[relative.as_posix()] = hashlib.sha256(file.read_bytes()).hexdigest()
    (EVIDENCE / 'baseline.json').write_text(json.dumps({'version': '1.7.10', 'code': 19, 'sha256': EXPECTED, 'sourceHashes': hashes}, ensure_ascii=False, indent=2), encoding='utf-8')
    print('PREPARED', HARNESS, EXPECTED)

if __name__ == '__main__':
    prepare()
