"""Build a test-only APK against the frozen 1.7.17 release; never build App changes."""
from pathlib import Path
import hashlib,json,shutil,zipfile,subprocess

ROOT=Path(__file__).resolve().parents[2]
E=ROOT/'_review/acceptance-1.7.17-2026-10-19'
H=Path('F:/yanxu-acceptance-1717-20261019')
SHA='b64c458011ed08c1af486e4500ecce03f463453403e263f97c2d3a383cd4aa56'

def main():
    assert not H.exists(), 'Refusing to overwrite an existing harness'
    apk=ROOT/'dist/YanXu.apk'
    assert hashlib.sha256(apk.read_bytes()).hexdigest()==SHA
    E.mkdir(parents=True,exist_ok=True);H.mkdir()
    shutil.copy2(apk,E/'tested-release.apk')
    for name in ['settings.gradle.kts','build.gradle.kts','gradle.properties','gradlew.bat','local.properties']:
        shutil.copy2(ROOT/name,H/name)
    shutil.copytree(ROOT/'gradle',H/'gradle')
    (H/'app/src/main').mkdir(parents=True)
    (H/'app/src/main/AndroidManifest.xml').write_text('<manifest xmlns:android="http://schemas.android.com/apk/res/android"><application /></manifest>',encoding='utf-8')
    gradle=(ROOT/'app/build.gradle.kts').read_text(encoding='utf-8').replace('    alias(libs.plugins.ksp)\n','')
    gradle='\n'.join(line for line in gradle.splitlines() if not line.startswith('ksp {') and 'ksp(libs.room.compiler)' not in line)
    (H/'app/build.gradle.kts').write_text(gradle+'\ndependencies { androidTestCompileOnly(files("frozen-target-api.jar")) }\n',encoding='utf-8')
    compiled=Path('F:/yanxu-build/743691007/app/tmp/kotlin-classes/release')
    assert (compiled/'cn/yanxu/study/data/PersonalRecordsKt.class').is_file()
    with zipfile.ZipFile(H/'app/frozen-target-api.jar','w',zipfile.ZIP_DEFLATED) as z:
        for p in compiled.rglob('*'):
            if p.is_file():z.write(p,p.relative_to(compiled).as_posix())
    tests=H/'app/src/androidTest/java/cn/yanxu/study';tests.mkdir(parents=True)
    for p in Path(__file__).parent.glob('*.kt'):shutil.copy2(p,tests/p.name)
    # Preserve earlier regression probes independently of App sources.
    for name in ['Acceptance1716RepositoryTest.kt']:
        source=(ROOT/'tools/audit_1716'/name).read_text(encoding='utf-8')
        source=source.split(' @Test fun sameDayThreeCompletionsUndoChain')[0]+'\n}\n'
        (tests/name).write_text(source,encoding='utf-8')
    (E/'baseline.json').write_text(json.dumps({'releaseSha256':SHA,'releaseSourceCommit':'2f342ec94f981f3f08df841313a8a6097a01745b','auditStartCommit':subprocess.check_output(['git','rev-parse','HEAD'],cwd=ROOT,text=True).strip(),'harness':str(H),'target':'1.7.17/code26','serial':'emulator-5560','avd':'yanxu-independent1716'},indent=2),encoding='utf-8')
    print('PREPARED',H)

if __name__=='__main__':main()
