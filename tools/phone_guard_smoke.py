"""Real-touch instrumentation with other accessibility services kept enabled; export screenshots."""
import argparse,os,subprocess
from pathlib import Path
root=Path(__file__).resolve().parents[1]
adb=Path(os.environ.get('ANDROID_SDK_ROOT','F:/android-toolchain/sdk'))/'platform-tools/adb.exe'
def run(*args):return subprocess.run([str(adb),'-s','emulator-5554',*map(str,args)],check=True,capture_output=True).stdout
assert run('shell','getprop','ro.kernel.qemu').strip()==b'1'
assert b'yanxu-test' in run('emu','avd','name')
project_hash=0
for char in str(root):project_hash=(31*project_hash+ord(char)) & 0xffffffff
default_build=Path(root.anchor)/'yanxu-build'/str(project_hash)/'app' if any(ord(c)>127 for c in str(root)) else root/'app/build'
parser=argparse.ArgumentParser();parser.add_argument('--build-dir',type=Path,default=default_build)
build=parser.parse_args().build_dir
run('install','-r',root/'dist/YanXu-debug.apk')
run('install','-r',build/'outputs/apk/androidTest/debug/app-debug-androidTest.apk')
result=run('shell','am','instrument','-w','-e','class','cn.yanxu.study.PhoneGuardDeviceTest',
           'cn.yanxu.study.test/androidx.test.runner.AndroidJUnitRunner').decode(errors='replace')
print(result,flush=True)
assert 'OK (1 test)' in result,result
validation=root/'dist/validation';validation.mkdir(parents=True,exist_ok=True)
(validation/'phone-guard-smoke.txt').write_text(result,encoding='utf-8')
dest=root/'dist/screenshots';dest.mkdir(parents=True,exist_ok=True)
for name in ('phone-guard-active','phone-guard-confirmation','phone-guard-ended'):
    run('pull',f'/sdcard/Android/data/cn.yanxu.study/files/{name}.png',dest/(name+'.png'))
print('PASS: real touches, interception, system exceptions, three independent waits and cancellation reset',flush=True)
