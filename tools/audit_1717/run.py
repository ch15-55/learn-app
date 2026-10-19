"""Collect target-APK results on our isolated synthetic-data AVD only."""
from pathlib import Path
import hashlib,json,os,shutil,subprocess,sys
from prepare import ROOT,E,H,SHA
ADB='F:/android-toolchain/sdk/platform-tools/adb.exe'
SERIAL=os.environ.get('YANXU_AUDIT_SERIAL','emulator-5562')
# 5560 was reused by another process mid-audit. Do not mutate it again.
OWN_AVDS={'emulator-5562':'yanxu-independent1717-delivery'}
assert SERIAL in OWN_AVDS,'Only explicitly owned isolated AVDs are allowed'

def adb(*args):
    p=subprocess.run([ADB,'-s',SERIAL,*map(str,args)],capture_output=True,timeout=600)
    out=(p.stdout+p.stderr).decode('utf-8',errors='replace')
    if p.returncode:raise RuntimeError(out)
    return out

def main():
    assert OWN_AVDS[SERIAL] in adb('emu','avd','name')
    assert hashlib.sha256((E/'tested-release.apk').read_bytes()).hexdigest()==SHA
    test=H/'app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk'
    print(adb('install','-r',E/'tested-release.apk'),flush=True)
    print(adb('install','-r',test),flush=True)
    for name in sys.argv[1:] or ['Acceptance1717ContractTest','Acceptance1717UiTest','Acceptance1716RepositoryTest']:
        log=adb('shell','am','instrument','-w','-e','class','cn.yanxu.study.'+name,'cn.yanxu.study.test/androidx.test.runner.AndroidJUnitRunner')
        (E/('device-'+name.replace('#','-')+'.txt')).write_text(log,encoding='utf-8')
        print(name,log[-16000:],flush=True)
    collected=H/'collected';collected.mkdir(exist_ok=True)
    print(adb('pull','/sdcard/Android/data/cn.yanxu.study/files',collected),flush=True)
    target=E/'device-files';target.mkdir(exist_ok=True)
    for p in collected.rglob('*'):
        if p.is_file() and p.name.startswith(('accept1717-','accept1716-')):shutil.copy2(p,target/p.name)
    installed=next(s.removeprefix('package:').strip() for s in adb('shell','pm','path','cn.yanxu.study').splitlines() if s.strip().endswith('base.apk'))
    adb('pull',installed,E/'installed-base.apk')
    actual=hashlib.sha256((E/'installed-base.apk').read_bytes()).hexdigest();assert actual==SHA
    (E/'installed-verification.json').write_text(json.dumps({'releaseSha256':actual,'matchesFrozenRelease':True,'testApkSha256':hashlib.sha256(test.read_bytes()).hexdigest(),'serial':SERIAL,'avd':OWN_AVDS[SERIAL]},indent=2),encoding='utf-8')
    print('INSTALLED HASH VERIFIED',actual,flush=True)

if __name__=='__main__':main()
