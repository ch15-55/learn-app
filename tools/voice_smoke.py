"""Run voice/rollover regressions on the dedicated test emulator and retain UI evidence."""
import os, subprocess
from pathlib import Path

root=Path(__file__).resolve().parents[1]
adb=Path(os.environ.get('ANDROID_SDK_ROOT','F:/android-toolchain/sdk'))/'platform-tools/adb.exe'
def run(*args):
    return subprocess.run([str(adb),'-s','emulator-5554',*map(str,args)],check=True,capture_output=True).stdout
assert run('shell','getprop','ro.kernel.qemu').strip()==b'1'
assert b'yanxu-test' in run('emu','avd','name')
project_hash=0
for char in str(root):project_hash=(31*project_hash+ord(char)) & 0xffffffff
build=Path(root.anchor)/'yanxu-build'/str(project_hash)/'app'
run('install','-r',root/'dist/YanXu-debug.apk')
run('install','-r',build/'outputs/apk/androidTest/debug/app-debug-androidTest.apk')
run('shell','pm','grant','cn.yanxu.study','android.permission.POST_NOTIFICATIONS')
classes=','.join('cn.yanxu.study.'+name for name in ('RepositoryIntegrationTest','NavigationTest','TaskQuizDeviceTest','StudentVoiceDeviceTest'))
result=run('shell','am','instrument','-w','-e','class',classes,'cn.yanxu.study.test/androidx.test.runner.AndroidJUnitRunner').decode(errors='replace')
dest=root/'dist/validation/1.5.0';dest.mkdir(parents=True,exist_ok=True)
(dest/'voice-smoke.txt').write_text(result,encoding='utf-8')
print(result,flush=True)
assert 'OK (' in result and 'FAILURES!!!' not in result,result
for name in ('encouragement','roast','notification'):
    run('pull',f'/sdcard/Android/data/cn.yanxu.study/files/voice-{name}.png',root/f'dist/screenshots/voice-{name}.png')
print('PASS: 200 unique persistent lines, tap to change, real notification, rollover and retained learning records',flush=True)
