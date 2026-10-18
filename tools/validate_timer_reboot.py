"""Explicitly reboot only the dedicated emulator, with instrumentation receipts on each side."""
from pathlib import Path
import subprocess,time,hashlib
root=Path(__file__).resolve().parents[1];dest=root/'dist/validation/1.7.0'
adb='F:/android-toolchain/sdk/platform-tools/adb.exe'
def run(*parts):
    return subprocess.run([adb,'-s','emulator-5554',*parts],capture_output=True,check=True).stdout
assert run('shell','getprop','ro.kernel.qemu').strip()==b'1'
assert b'yanxu-test' in run('emu','avd','name')
def stage(name,phase):
    text=run('shell','am','instrument','-w','-e','class','cn.yanxu.study.RebootTimerDeviceTest#'+name,'-e','rebootTimer',phase,'cn.yanxu.study.test/androidx.test.runner.AndroidJUnitRunner').decode(errors='replace')
    (dest/('reboot-'+phase+'.txt')).write_text(text,encoding='utf-8')
    print(text,flush=True);assert 'OK (1 test)' in text and 'FAILURES' not in text
stage('seedRunningTimer','seed')
print('Rebooting dedicated yanxu-test emulator.',flush=True)
run('reboot');time.sleep(3)
deadline=time.time()+150
while time.time()<deadline:
    p=subprocess.run([adb,'-s','emulator-5554','shell','getprop','sys.boot_completed'],capture_output=True)
    if p.returncode==0 and p.stdout.strip()==b'1':break
    time.sleep(1)
else:raise TimeoutError('Emulator boot did not complete')
run('shell','input','keyevent','82')
stage('verifyAfterRealEmulatorReboot','verify')
installed=run('shell','pm','path','cn.yanxu.study').decode().strip().removeprefix('package:')
copy=dest/'installed-release.apk'
try:
    run('pull',installed,str(copy))
    (dest/'verified-release.sha256').write_text(hashlib.sha256(copy.read_bytes()).hexdigest()+'\n',encoding='ascii')
finally:
    copy.unlink(missing_ok=True)
