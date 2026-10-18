"""Run upgrade and regression against the actual signed personal release on yanxu-test."""
import argparse,os,subprocess
from pathlib import Path
root=Path(__file__).resolve().parents[1]
dest=root/'dist/validation/1.7.0';dest.mkdir(parents=True,exist_ok=True)
adb='F:/android-toolchain/sdk/platform-tools/adb.exe'
build=Path('F:/yanxu-build/743691007/app')
parser=argparse.ArgumentParser();parser.add_argument('--class-name');parser.add_argument('--skip-upgrade',action='store_true');args=parser.parse_args()
def run(*parts):
    return subprocess.run([adb,'-s','emulator-5554',*map(str,parts)],capture_output=True,check=True).stdout
assert run('shell','getprop','ro.kernel.qemu').strip()==b'1'
assert b'yanxu-test' in run('emu','avd','name')
env=os.environ.copy();env['JAVA_HOME']='C:/Program Files/Eclipse Adoptium/jdk-17.0.20.101-hotspot'
r=subprocess.run([str(root/'gradlew.bat'),':app:assembleDebugAndroidTest','--console=plain'],cwd=root,env=env,capture_output=True)
(dest/'test-build.txt').write_bytes(r.stdout+r.stderr);assert r.returncode==0,'See test-build.txt'
test=build/'outputs/apk/androidTest/debug/app-debug-androidTest.apk'
release=build/'outputs/apk/release/app-release.apk'
def instrument(name,filename,extra=()):
    result=run('shell','am','instrument','-w','-e','class',name,*extra,'cn.yanxu.study.test/androidx.test.runner.AndroidJUnitRunner').decode(errors='replace')
    (dest/filename).write_text(result,encoding='utf-8')
    print(filename+': '+result[-200:],flush=True)
    assert 'OK (' in result and 'FAILURES' not in result and 'INSTRUMENTATION_FAILED' not in result,'See '+filename
run('shell','am','force-stop','cn.yanxu.study')
if not args.skip_upgrade:
    run('install','-r','-d',root/'dist/validation/baseline-1.6.0.apk')
    run('install','-r',test)
    instrument('cn.yanxu.study.Upgrade170DeviceTest#seed160','upgrade-seed.txt',('-e','upgrade170','seed'))
run('install','-r',release);run('install','-r',test)
if not args.skip_upgrade:
    instrument('cn.yanxu.study.Upgrade170DeviceTest#verify170','upgrade-verify.txt',('-e','upgrade170','verify'))
classes=args.class_name or ','.join('cn.yanxu.study.'+name for name in ['RepositoryIntegrationTest','RemediationDeviceTest','SecondRemediationDeviceTest','NavigationTest','PhoneGuardDeviceTest','ScheduleDeviceTest','StudentVoiceDeviceTest','StudyFlowDeviceTest','TaskQuizDeviceTest'])
instrument(classes,'device-tests-'+args.class_name.split('.')[-1]+'.txt' if args.class_name else 'device-tests.txt')
