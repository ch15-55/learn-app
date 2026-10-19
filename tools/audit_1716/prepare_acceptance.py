"""Freeze the delivered 1.7.16 release and build a separate test-only project."""
from pathlib import Path
import hashlib
import json
import shutil
import subprocess
import zipfile

ROOT=Path(__file__).resolve().parents[2]
E=ROOT/'_review/acceptance-1.7.16-2026-10-19'
H=Path('F:/yanxu-acceptance-1716-20261019')
SHA='f68c1e5e6024175b09d8bda10c71fce6048449e3cc7292f4fd17202617346eb6'
CLASSES=['AppReliability1714DeviceTest','AppReliability1715DeviceTest','Horizon178DeviceTest',
         'Acceptance1716RepositoryTest','Acceptance1716UiTest']

def main():
    assert not H.exists(),'Refusing to overwrite an existing harness'
    E.mkdir(parents=True,exist_ok=True);H.mkdir()
    apk=ROOT/'dist/YanXu.apk'
    assert hashlib.sha256(apk.read_bytes()).hexdigest()==SHA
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
    assert (compiled/'cn/yanxu/study/data/Repository.class').is_file()
    with zipfile.ZipFile(H/'app/frozen-target-api.jar','w',zipfile.ZIP_DEFLATED) as z:
        for p in compiled.rglob('*'):
            if p.is_file():z.write(p,p.relative_to(compiled).as_posix())
    tests=H/'app/src/androidTest/java/cn/yanxu/study';tests.mkdir(parents=True)
    for name in CLASSES:
        own=Path(__file__).parent/(name+'.kt')
        source=own if own.exists() else ROOT/'app/src/androidTest/java/cn/yanxu/study'/(name+'.kt')
        shutil.copy2(source,tests/source.name)
    hashes={}
    for p in (ROOT/'app/src/main').rglob('*'):
        if p.is_file() and p.suffix in {'.kt','.json','.xml'}:
            rel=p.relative_to(ROOT);target=E/'frozen-source'/rel;target.parent.mkdir(parents=True,exist_ok=True)
            shutil.copy2(p,target);hashes[rel.as_posix()]=hashlib.sha256(p.read_bytes()).hexdigest()
    (E/'baseline.json').write_text(json.dumps({'version':'1.7.16','code':25,'sha256':SHA,'sourceCommit':subprocess.check_output(['git','rev-parse','HEAD'],cwd=ROOT,text=True).strip(),'sourceHashes':hashes},ensure_ascii=False,indent=2),encoding='utf-8')
    print('PREPARED',H,SHA)

if __name__=='__main__':main()
