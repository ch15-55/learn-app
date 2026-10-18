"""Package a verified personal Release; derive identity from APK, never hardcode a version."""
from pathlib import Path
import argparse,hashlib,json,os,re,shutil,subprocess,xml.etree.ElementTree as ET
from datetime import datetime,timezone,timedelta
root=Path(__file__).resolve().parents[1]
code=0
for c in str(root):code=(31*code+ord(c)) & 0xffffffff
parser=argparse.ArgumentParser()
parser.add_argument('--build-dir',type=Path,default=Path(root.anchor)/'yanxu-build'/str(code)/'app')
args=parser.parse_args();build=args.build_dir
sdk=Path(os.environ.get('ANDROID_SDK_ROOT','F:/android-toolchain/sdk'))/'build-tools/35.0.0'
env=os.environ.copy();env.setdefault('JAVA_HOME','C:/Program Files/Eclipse Adoptium/jdk-17.0.20.101-hotspot')
apk=build/'outputs/apk/release/app-release.apk'
def command(*cmd):
    p=subprocess.run(list(map(str,cmd)),capture_output=True,env=env,check=True)
    return (p.stdout+p.stderr).decode('utf-8',errors='replace')
badging=command(sdk/'aapt.exe','dump','badging',apk)
identity=re.search(r"package: name='cn.yanxu.study' versionCode='(\d+)' versionName='([^']+)'",badging)
assert identity,'APK identity missing'
version_code,version=identity.groups();dest=root/'dist/validation'/version;dest.mkdir(parents=True,exist_ok=True)
assert (dest/'verified-release.sha256').read_text().strip()==hashlib.sha256(apk.read_bytes()).hexdigest(),'The installed and verified release differs from this build'
manifest=command(sdk/'aapt.exe','dump','xmltree',apk,'AndroidManifest.xml')
assert not re.search(r'android:debuggable[^\n]*0xffffffff',manifest),'Debuggable APK refused'
assert '\napplication-debuggable' not in badging,'Debuggable APK refused'
counts={};unit_files=list((build/'test-results/testDebugUnitTest').glob('TEST-*.xml'));assert unit_files
for f in unit_files:
    x=ET.parse(f).getroot();assert int(x.get('failures','0'))==0 and int(x.get('errors','0'))==0,f
    counts['unit']=counts.get('unit',0)+int(x.get('tests','0'))-int(x.get('skipped','0'))
    shutil.copy2(f,dest/f.name)
device=(dest/'device-tests.txt').read_text(encoding='utf-8')
match=re.search(r'OK \((\d+) tests?\)',device)
assert match and 'FAILURES' not in device,'No successful final device run'
counts['android']=int(match[1])
visual=(dest/'device-tests-Visual170DeviceTest.txt').read_text(encoding='utf-8')
assert 'OK (1 test)' in visual and 'FAILURES' not in visual
counts['visual']=1
for filename in ['upgrade-seed.txt','upgrade-verify.txt','reboot-seed.txt','reboot-verify.txt']:
    text=(dest/filename).read_text(encoding='utf-8')
    assert 'OK (1 test)' in text and 'FAILURES' not in text,filename
counts['upgradeStages']=2;counts['rebootStages']=2
lint=(build/'intermediates/lint_intermediate_text_report/debug/lintReportDebug/lint-results-debug.txt').read_text(encoding='utf-8')
summary=re.search(r'(\d+) errors?, (\d+) warnings?',lint);assert summary and int(summary[1])==0
(dest/'lint.txt').write_text(lint,encoding='utf-8')
signature=command(sdk/'apksigner.bat','verify','--verbose','--print-certs',apk)
baseline=command(sdk/'apksigner.bat','verify','--print-certs',root/'dist/validation/baseline-1.6.0.apk')
digest=lambda text:re.search(r'certificate SHA-256 digest: ([0-9a-f]+)',text)[1]
assert digest(signature)==digest(baseline),'Signing identity changed'
alignment=command(sdk/'zipalign.exe','-c','-P','16','-v','4',apk)
(dest/'signature.txt').write_text(signature,encoding='utf-8');(dest/'alignment.txt').write_text(alignment,encoding='utf-8')
(dest/'manifest.txt').write_text(manifest,encoding='utf-8')
for name in ['YanXu.apk','YanXu-debug.apk']:
    target=root/'dist'/name;shutil.copy2(apk,target)
    sha=hashlib.sha256(target.read_bytes()).hexdigest()
    target.with_suffix(target.suffix+'.sha256').write_text(sha+'  '+name+'\n',encoding='ascii')
metadata=dict(name='YanXu',version=version,versionCode=int(version_code),builtAt=datetime.now(timezone(timedelta(hours=8))).isoformat(),apk='YanXu.apk',legacyAlias='YanXu-debug.apk',buildType='release',debuggable=False,bytes=apk.stat().st_size,sha256=sha,minSdk=26,targetSdk=36,tests=counts,lint={'errors':0,'warnings':int(summary[2])},sameCertificateAs160=True,emulator='Android 13 API33 / yanxu-test',offline=True,oppoPhysicalDeviceTested=False,android16RuntimeTested=False)
(root/'dist/manifest.json').write_text(json.dumps(metadata,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
print(json.dumps(metadata,ensure_ascii=False,indent=2))
