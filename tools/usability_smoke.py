"""Exercise the learning loop through actual emulator touches, with fresh test data."""
import os,re,subprocess,time,xml.etree.ElementTree as ET
from pathlib import Path

root=Path(__file__).resolve().parents[1]
adb=Path(os.environ.get('ANDROID_SDK_ROOT','F:/android-toolchain/sdk'))/'platform-tools/adb.exe'
def run(*args):return subprocess.run([str(adb),'-s','emulator-5554',*map(str,args)],check=True,capture_output=True).stdout
assert run('shell','getprop','ro.kernel.qemu').strip()==b'1'
def tree():
    for _ in range(5):
        run('shell','rm','-f','/sdcard/yanxu-usability.xml')
        run('shell','uiautomator','dump','/sdcard/yanxu-usability.xml')
        try:return ET.fromstring(run('exec-out','cat','/sdcard/yanxu-usability.xml'))
        except ET.ParseError:time.sleep(.5)
    raise AssertionError('UI dump unavailable')
def click_node(n):
    x1,y1,x2,y2=map(int,re.findall(r'\d+',n.get('bounds')))
    run('shell','input','tap',(x1+x2)//2,(y1+y2)//2)
def tap(text,scroll=True):
    for _ in range(16 if scroll else 1):
        matches=[n for n in tree().iter('node') if n.get('text')==text or n.get('content-desc')==text]
        if matches:click_node(matches[0]);time.sleep(.6);print('Tapped',text,flush=True);return
        if scroll:run('shell','input','swipe','540','1700','540','650','250')
    raise AssertionError('Control not found: '+text)
def capture(name):
    out=root/'dist/screenshots';out.mkdir(parents=True,exist_ok=True)
    run('shell','screencap','-p','/sdcard/yanxu-usability.png');run('pull','/sdcard/yanxu-usability.png',out/(name+'.png'))
def fill_node(n,text):
    click_node(n);time.sleep(.6)
    run('shell','input','keycombination','113','29');time.sleep(.2);run('shell','input','text',text)
def find_field(nodes,label_text):
    label=next((n for n in nodes if n.get('text')==label_text),None)
    if label is None:return None
    label_bottom=int(re.findall(r'\d+',label.get('bounds'))[3])
    return next((n for n in nodes if n.get('class')=='android.widget.EditText' and
        (any(c.get('text')==label_text for c in n.iter('node')) or
         int(re.findall(r'\d+',n.get('bounds'))[1])<=label_bottom<=int(re.findall(r'\d+',n.get('bounds'))[3]))),None)

run('install','-r',root/'dist/YanXu-debug.apk')
run('shell','pm','clear','cn.yanxu.study')
run('shell','am','start','-W','-n','cn.yanxu.study/.MainActivity');time.sleep(1)
today=run('shell','date','+%Y-%m-%d').decode().strip()
nodes=list(tree().iter('node'))
label=next(n for n in nodes if n.get('text')=='开始学习日期 YYYY-MM-DD')
lx1,ly1,lx2,ly2=map(int,re.findall(r'\d+',label.get('bounds')))
fields=[n for n in nodes if n.get('class')=='android.widget.EditText' and any(c.get('text')=='开始学习日期 YYYY-MM-DD' for c in n.iter('node'))]
if not fields:
    fields=[n for n in nodes if n.get('class')=='android.widget.EditText' and int(re.findall(r'\d+',n.get('bounds'))[1])<=ly2<=int(re.findall(r'\d+',n.get('bounds'))[3])]
fill_node(fields[0],today)
run('shell','input','keyevent','4')
assert any(n.get('class')=='android.widget.EditText' and n.get('text')==today for n in tree().iter('node')),'Start date input was not accepted'
for _ in range(4):tap('继续')
tap('建立我的学习计划');time.sleep(1)
task_title=None
for _ in range(12):
    task_title=next((n.get('text') for n in tree().iter('node') if n.get('text','').endswith((' · 理解',' · 补基础'))),None)
    if task_title:break
    run('shell','input','swipe','540','1700','540','650','250')
assert task_title,'No available foundation task today'
tap(task_title);time.sleep(1)
capture('usability-task')
tap('开始专注',False);time.sleep(2)
texts=[n.get('text') for n in tree().iter('node')]
capture('usability-timer')
assert '暂停专注' in texts, 'Timer did not start: '+str(texts)
tap('暂停专注',False)
tap('填写学习结果',False)
tap('全部独立完成')
waiver=None
for _ in range(8):
    waiver=find_field(list(tree().iter('node')),'没有照片的原因（允许文字或纸质记录）')
    if waiver is not None:break
    run('shell','input','swipe','540','1700','540','650','250')
assert waiver is not None,'No-photo reason field not found'
fill_node(waiver,'Paper_practice_checked')
run('shell','input','keyevent','4')
tap('提交本次学习');time.sleep(1)
capture('usability-submitted')
texts=[n.get('text','') for n in tree().iter('node')]
assert any('下次复习' in text for text in texts),str(texts)
print('PASS: physical emulator taps completed timer, self-assessment, evidence waiver and submission',flush=True)
