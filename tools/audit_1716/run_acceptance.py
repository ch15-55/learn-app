"""Run only on this audit's newly created emulator; target is the frozen release."""
from pathlib import Path
import hashlib
import json
import shutil
import subprocess
import sys
from prepare_acceptance import ROOT,E,H,SHA,CLASSES

ADB='F:/android-toolchain/sdk/platform-tools/adb.exe'

def adb(*args):
    p=subprocess.run([ADB,'-s','emulator-5560',*map(str,args)],capture_output=True,timeout=600)
    output=(p.stdout+p.stderr).decode('utf-8',errors='replace')
    if p.returncode:raise RuntimeError(output)
    return output

def main():
    assert 'yanxu-independent1716' in adb('emu','avd','name')
    assert hashlib.sha256((E/'tested-release.apk').read_bytes()).hexdigest()==SHA
    test=H/'app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk'
    print(adb('install','-r',E/'tested-release.apk'),flush=True)
    print(adb('install','-r',test),flush=True)
    for name in sys.argv[1:] or CLASSES:
        log=adb('shell','am','instrument','-w','-e','class','cn.yanxu.study.'+name,'cn.yanxu.study.test/androidx.test.runner.AndroidJUnitRunner')
        (E/('device-'+name.replace('#','-')+'.txt')).write_text(log,encoding='utf-8')
        print(name,log[-14000:],flush=True)
    collected=H/'collected';collected.mkdir(exist_ok=True)
    adb('pull','/sdcard/Android/data/cn.yanxu.study/files',collected)
    target=E/'device-files';target.mkdir(exist_ok=True)
    for p in collected.rglob('*'):
        if p.is_file() and p.name.startswith(('accept1716-','ui1716-')):shutil.copy2(p,target/p.name)
    installed=next(s.removeprefix('package:').strip() for s in adb('shell','pm','path','cn.yanxu.study').splitlines() if s.strip().endswith('base.apk'))
    adb('pull',installed,H/'installed-base.apk')
    actual=hashlib.sha256((H/'installed-base.apk').read_bytes()).hexdigest();assert actual==SHA
    (E/'installed-verification.json').write_text(json.dumps({'releaseSha256':actual,'matchesFrozenRelease':True,'testApkSha256':hashlib.sha256(test.read_bytes()).hexdigest()},indent=2),encoding='utf-8')
    shutil.copy2(test,E/'executed-tests.apk')
    source=E/'harness-source';source.mkdir(exist_ok=True)
    for p in (H/'app/src/androidTest/java/cn/yanxu/study').glob('*.kt'):shutil.copy2(p,source/p.name)
    print('COLLECTED; installed release hash verified',flush=True)

if __name__=='__main__':main()
