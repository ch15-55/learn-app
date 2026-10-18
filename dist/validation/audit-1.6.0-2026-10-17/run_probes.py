"""Audit-only: temporary instrumentation source; never overwrite release APK."""
import hashlib, json, os, shutil, subprocess
from pathlib import Path

dest=Path(__file__).resolve().parent
root=dest.parents[2]
adb=Path('F:/android-toolchain/sdk/platform-tools/adb.exe')
apk=root/'dist/YanXu-debug.apk'
before=hashlib.sha256(apk.read_bytes()).hexdigest()
def run(*args):
    return subprocess.run([str(adb),'-s','emulator-5554',*map(str,args)],check=True,capture_output=True).stdout
assert run('shell','getprop','ro.kernel.qemu').strip()==b'1'
assert b'yanxu-test' in run('emu','avd','name')
temporary=root/'app/src/androidTest/java/cn/yanxu/study/SecondAuditProbeTest.kt'
assert not temporary.exists()
shutil.copyfile(dest/temporary.name,temporary)
env=os.environ.copy();env['JAVA_HOME']='C:/Program Files/Eclipse Adoptium/jdk-17.0.20.101-hotspot'
try:
    result=subprocess.run([str(root/'gradlew.bat'),':app:assembleDebugAndroidTest','--console=plain'],cwd=root,env=env,capture_output=True)
    (dest/'build.txt').write_bytes(result.stdout+result.stderr)
    assert result.returncode==0,'See build.txt'
    run('install','-r',apk)
    run('install','-r','F:/yanxu-build/743691007/app/outputs/apk/androidTest/debug/app-debug-androidTest.apk')
    run('shell','rm','-f','/sdcard/Android/data/cn.yanxu.study/files/second-audit.ndjson')
    result=run('shell','am','instrument','-w','-e','class','cn.yanxu.study.SecondAuditProbeTest','cn.yanxu.study.test/androidx.test.runner.AndroidJUnitRunner').decode(errors='replace')
    (dest/'instrumentation.txt').write_text(result,encoding='utf-8')
    run('pull','/sdcard/Android/data/cn.yanxu.study/files/second-audit.ndjson',dest/'observations.ndjson')
    rows=[json.loads(line) for line in (dest/'observations.ndjson').read_text(encoding='utf-8').splitlines()]
    (dest/'observations.json').write_text(json.dumps(rows,ensure_ascii=False,indent=2),encoding='utf-8')
    print(result)
    assert 'OK (12 tests)' in result,'Some hypotheses not reproduced; see instrumentation.txt'
finally:
    temporary.unlink()
    after=hashlib.sha256(apk.read_bytes()).hexdigest()
    (dest/'apk-integrity.json').write_text(json.dumps({'before':before,'after':after,'unchanged':before==after},indent=2))
    assert before==after
