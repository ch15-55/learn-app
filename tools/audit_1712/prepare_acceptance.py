"""Prepare independent tests for the delivered 1.7.12 APK without changing app sources."""
from pathlib import Path
import hashlib
import json
import shutil
import subprocess
import zipfile

ROOT = Path(__file__).resolve().parents[2]
E = ROOT / '_review/acceptance-1.7.12-2026-10-19'
H = Path('F:/yanxu-acceptance-1712-20261019')
SHA = '4199b8bf035e1fb2960bd46f7417e112148a7b9bb45e727e034c9d55827043f9'

def replace(source, old, new):
    assert old in source, old[:100]
    return source.replace(old, new)

def main():
    assert not H.exists(), 'Refusing to overwrite another harness'
    E.mkdir(parents=True, exist_ok=True)
    H.mkdir()
    apk = ROOT / 'dist/YanXu.apk'
    assert hashlib.sha256(apk.read_bytes()).hexdigest() == SHA
    shutil.copy2(apk, E / 'tested-release.apk')
    for name in ['settings.gradle.kts', 'build.gradle.kts', 'gradle.properties', 'gradlew.bat', 'local.properties']:
        shutil.copy2(ROOT / name, H / name)
    shutil.copytree(ROOT / 'gradle', H / 'gradle')
    (H / 'app/src/main').mkdir(parents=True)
    (H / 'app/src/main/AndroidManifest.xml').write_text('<manifest xmlns:android="http://schemas.android.com/apk/res/android"><application /></manifest>', encoding='utf-8')
    gradle = (ROOT / 'app/build.gradle.kts').read_text(encoding='utf-8').replace('    alias(libs.plugins.ksp)\n', '')
    gradle = '\n'.join(line for line in gradle.splitlines() if not line.startswith('ksp {') and 'ksp(libs.room.compiler)' not in line)
    (H / 'app/build.gradle.kts').write_text(gradle + '\ndependencies { androidTestCompileOnly(files("frozen-target-api.jar")) }\n', encoding='utf-8')
    classes = Path('F:/yanxu-build/743691007/app/tmp/kotlin-classes/release')
    assert (classes / 'cn/yanxu/study/engine/HorizonQuizCatalog.class').exists()
    with zipfile.ZipFile(H / 'app/frozen-target-api.jar', 'w', zipfile.ZIP_DEFLATED) as archive:
        for file in classes.rglob('*'):
            if file.is_file():
                archive.write(file, file.relative_to(classes).as_posix())
    tests = H / 'app/src/androidTest/java/cn/yanxu/study'
    tests.mkdir(parents=True)
    changes = []
    names = ['Feasibility179Test', 'Acceptance179RepositoryTest', 'Remediation179UiTest', 'Deep1710RepositoryTest', 'Deep1710UiTest']
    for name in names:
        source = subprocess.check_output(['git', '-C', str(ROOT), 'show', '596ddd7:tools/audit_1710/' + name + '.kt']).decode('utf-8')
        if name == 'Feasibility179Test':
            source = replace(source, 'assertEquals(0,available);Unit', 'assertTrue("正式接入后应有真实卷",available>0);val alien=LearningTask("unmatched1711","cs-118",day.toString(),"无卷对照",30,"自定义",customSource="单元：not-authored");r.dao.putTasks(listOf(alien));r.bindScheduledQuizzes(listOf(alien));assertTrue(r.questions(r.snapshot(),alien).isEmpty());Unit')
            changes.append('Coverage: require real bound papers, plus a truly unmatched negative control; do not retain the old global zero assertion.')
        elif name == 'Remediation179UiTest':
            source = replace(source, 'val questions=(0..4).map{i->QuizQuestion("deep-first-$i","计网首测题干$i",listOf("正确","错误一","错误二","错误三"),listOf(0),"解析")}', 'val questions=(0..4).map{i->QuizQuestion("deep-first-$i","计网首测题干$i",listOf("正确","错误一","错误二","错误三"),listOf(0),"解析",coversCurrent=true)};r.bindTaskQuiz(id,questions,objective="首测统计合法夹具")')
            changes.append('Retake statistics: bind a legal paper before submitting; preserve the first-test counting expectation.')
        elif name == 'Deep1710RepositoryTest':
            source = replace(source, 'copy(locator="已切换到另一份实际材料")', 'copy(locator="已切换到另一份实际材料",sectionIndex=1,locatorSection=1)')
            source = replace(source, 'assertEquals("没有定制卷时不应伪造通用五题",0,available)', 'assertTrue("正式接入后应有真实卷",available>0)')
            changes.append('Staleness: change the actual section rather than only a bookmark page; coverage becomes positive after real integration.')
        elif name == 'Deep1710UiTest':
            source = replace(source, 'rule.onNodeWithText("做5道题").assertIsNotEnabled()', 'rule.onNodeWithText("做5道题").assertDoesNotExist();rule.onNodeWithText("小测还在准备",substring=true).assertExists()')
            source = replace(source, 'rule.onNodeWithText("继续查看").assertIsDisplayed()', 'rule.onNodeWithText("暂停计时").assertIsDisplayed();rule.onNodeWithText("暂停计时").performClick();rule.waitUntil(10000){StudyTimerService.task.value==null}')
            changes.append('UI: no-paper CTA may be absent with preparation status; the active-timer primary action is now Pause and must actually pause.')
        (tests / (name + '.kt')).write_text(source, encoding='utf-8')
    for file in (ROOT / 'tools/audit_1711').glob('Acceptance1711*.kt'):
        shutil.copy2(file, tests / file.name)
    for file in Path(__file__).parent.glob('Acceptance1712*.kt'):
        shutil.copy2(file, tests / file.name)
    hashes = {}
    for file in (ROOT / 'app/src/main').rglob('*'):
        if file.is_file() and file.suffix in {'.kt', '.json', '.xml'}:
            rel = file.relative_to(ROOT)
            out = E / 'frozen-source' / rel
            out.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy2(file, out)
            hashes[rel.as_posix()] = hashlib.sha256(file.read_bytes()).hexdigest()
    (E / 'baseline.json').write_text(json.dumps({'version': '1.7.12', 'code': 21, 'sha256': SHA, 'sourceHashes': hashes, 'testBaseCommit': '596ddd7', 'fixtureChanges': changes}, ensure_ascii=False, indent=2), encoding='utf-8')
    print('PREPARED', H, SHA)

if __name__ == '__main__':
    main()
