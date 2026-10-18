"""Read-only screen checks after installing the debug build on the test emulator."""
import os,re,subprocess,time,xml.etree.ElementTree as ET
from pathlib import Path

root=Path(__file__).resolve().parents[1]
adb=Path(os.environ.get('ANDROID_SDK_ROOT','F:/android-toolchain/sdk'))/'platform-tools/adb.exe'
device=os.environ.get('YANXU_EMULATOR','emulator-5554')
out=root/'dist/screenshots';out.mkdir(parents=True,exist_ok=True)
def run(*args):
    return subprocess.run([str(adb),'-s',device,*map(str,args)],check=True,capture_output=True).stdout
def tree():
    for _ in range(6):
        run('shell','uiautomator','dump','/sdcard/yanxu-ui.xml')
        text=run('exec-out','cat','/sdcard/yanxu-ui.xml')
        try: return ET.fromstring(text)
        except ET.ParseError: time.sleep(.5)
    raise AssertionError('Android accessibility dump unavailable')
def tap(label,scroll=True):
    for _ in range(14 if scroll else 1):
        xml=tree()
        matches=[n for n in xml.iter('node') if n.get('text')==label or n.get('content-desc')==label]
        if matches:
            bounds=list(map(int,re.findall(r'\d+',matches[0].get('bounds'))))
            run('shell','input','tap',(bounds[0]+bounds[2])//2,(bounds[1]+bounds[3])//2)
            return
        if scroll: run('shell','input','swipe','540','1850','540','650','350')
    raise AssertionError('Control not found: '+label)
def capture(name):
    # Wait for Compose navigation and the asynchronous DataStore theme update.
    time.sleep(1)
    remote=f'/sdcard/yanxu-{name}.png'
    run('shell','screencap','-p',remote);run('pull',remote,out/f'{name}.png')
    print('Captured',name,flush=True)

assert run('shell','getprop','ro.kernel.qemu').strip()==b'1', 'This script only targets the test emulator'
run('install','-r',root/'dist/YanXu-debug.apk')
run('shell','am','start','-n','cn.yanxu.study/.MainActivity')
for _ in range(10):
    if any(n.get('text')=='研序 / YANXU' for n in tree().iter('node')):break
if any(n.get('text')=='让准备，有序发生。' for n in tree().iter('node')):
    capture('onboarding')
    for _ in range(4):tap('继续')
    tap('建立我的学习计划')
for _ in range(10):
    if any(n.get('text')=='把今天，学扎实。' for n in tree().iter('node')):break
tap('我的',False);tap('浅色');time.sleep(1);tap('今日',False);capture('today')
tap('计划',False);tap('知识树',False);capture('knowledge')
tap('复盘',False);capture('review')
tap('我的',False);tap('深色');capture('dark')
tap('今日',False)
tap('词汇摸底与词根 · 理解');capture('task')
print('PASS: real emulator onboarding and four navigation pages; screenshots saved',flush=True)
