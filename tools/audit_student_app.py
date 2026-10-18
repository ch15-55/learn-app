"""Reproduce observed product defects on yanxu-test; never change production sources or APK."""
import argparse, json, os, shutil, subprocess
from pathlib import Path

root=Path(__file__).resolve().parents[1]
dest=root/'dist/validation/audit-2026-10-17'
parser=argparse.ArgumentParser();parser.add_argument('--additional',action='store_true');parser.add_argument('--case');args=parser.parse_args();additional=args.additional
adb=Path(os.environ.get('ANDROID_SDK_ROOT','F:/android-toolchain/sdk'))/'platform-tools/adb.exe'
def run(*args):
    return subprocess.run([str(adb),'-s','emulator-5554',*map(str,args)],check=True,capture_output=True).stdout
assert run('shell','getprop','ro.kernel.qemu').strip()==b'1'
assert b'yanxu-test' in run('emu','avd','name')
project_hash=0
for c in str(root):project_hash=(31*project_hash+ord(c)) & 0xffffffff
build=Path(root.anchor)/'yanxu-build'/str(project_hash)/'app'
temporary=root/'app/src/androidTest/java/cn/yanxu/study/UsabilityAuditProbeTest.kt'
assert not temporary.exists(),'Refusing to overwrite an existing source file'
shutil.copyfile(dest/temporary.name,temporary)
try:
    result=subprocess.run([str(root/'gradlew.bat'),':app:assembleDebugAndroidTest','--console=plain'],cwd=root,capture_output=True)
    (dest/'build.txt').write_bytes(result.stdout+result.stderr)
    assert result.returncode==0,'Audit test compilation failed; see build.txt'
    run('install','-r',root/'dist/YanXu-debug.apk')
    run('install','-r',build/'outputs/apk/androidTest/debug/app-debug-androidTest.apk')
    name='cn.yanxu.study.UsabilityAuditProbeTest'
    methods=['evenACompletedTaskCanBeDeferredWithoutConfirmationOrUndo','retakingAQuizErasesYesterdaysLowScoreAndChangesGrowthHistory','exportedCollaborationProgressOmitsTheActiveProgram','semesterStartLabelSaysMondayButTuesdayIsAccepted']
    classes=name+'#'+args.case if args.case else ','.join(name+'#'+m for m in methods) if additional else name
    result=run('shell','am','instrument','-w','-e','class',classes,'cn.yanxu.study.test/androidx.test.runner.AndroidJUnitRunner').decode(errors='replace')
    (dest/('instrumentation-'+args.case+'.txt' if args.case else 'instrumentation-additional.txt' if additional else 'instrumentation.txt')).write_text(result,encoding='utf-8')
    observed=dest/('observations-case.json' if args.case else 'observations-additional.json' if additional else 'observations.json')
    run('pull','/sdcard/Android/data/cn.yanxu.study/files/audit-probes.json',observed)
    print(result,flush=True)
    assert ('OK (1 test)' if args.case else 'OK (4 tests)' if additional else 'OK (20 tests)') in result,result
    observations=json.loads(observed.read_text(encoding='utf-8'))
    if additional or args.case:
        prior=json.loads((dest/'observations.json').read_text(encoding='utf-8'))
        combined={v['id']:v for v in prior+observations}
        (dest/'observations.json').write_text(json.dumps(list(combined.values()),ensure_ascii=False,indent=2),encoding='utf-8')
    print(json.dumps(observations,ensure_ascii=False,indent=2),flush=True)
finally:
    temporary.unlink()
