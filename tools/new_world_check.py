"""Verify the new-world menu, fresh world startup, and quest reload in an isolated client."""
import hashlib, json, os, shutil, subprocess, time, zipfile
from build import ROOT, VERSION, DEV, classpath, args_file
from client_check import runtime_args

runtime = ROOT / ('build/new-world-runtime-' + str(time.time_ns()))
runtime.mkdir()
mods = runtime / 'mods'
mods.mkdir()
jar = ROOT / f'build/libs/traveler-atlas-neoforge-1.21.1-{VERSION}.jar'
shutil.copy2(jar, mods / jar.name)
for dependency in (ROOT.parent / 'mods').glob('*.jar'):
    if any(name in dependency.name for name in ['rpg-worldgen-', 'waystones-neoforge-', 'balm-neoforge-', 'ModernUI-']):
        shutil.copy2(dependency, mods / dependency.name)
cp = classpath() + [DEV.with_name('neoforge-21.1.228-client-extra-aka-minecraft-resources.jar')]
classes = runtime / 'classes'
classes.mkdir()
source = ROOT / 'src/newWorldTest/java/com/tamikip/atlasverify/NewWorldVerification.java'
args_file(runtime / 'compile.args', ['--release', '21', '-encoding', 'UTF-8', '-proc:none', '-classpath',
    os.pathsep.join(map(str, cp + [jar])), '-d', classes, source])
subprocess.run(['javac', '@' + str(runtime / 'compile.args')], check=True)
with zipfile.ZipFile(mods / 'atlas-new-world-check.jar', 'w', zipfile.ZIP_DEFLATED) as archive:
    archive.writestr('META-INF/neoforge.mods.toml',
        'modLoader="javafml"\nloaderVersion="[4,)"\nlicense="All Rights Reserved"\n[[mods]]\nmodId="atlas_new_world_check"\nversion="1"\ndisplayName="Atlas new world regression"\n')
    for file in classes.rglob('*.class'):
        archive.write(file, file.relative_to(classes).as_posix())
args = runtime_args(cp, runtime, 'forgeclientuserdev') + ['--gameDir', '.', '--assetsDir', ROOT.parents[2] / 'assets',
    '--assetIndex', '17', '--username', 'AtlasRegression', '--uuid', '00000000000000000000000000000001',
    '--accessToken', '0', '--version', '1.21.1', '--userType', 'legacy', '--width', '960', '--height', '600']
args_file(runtime / 'launch.args', args, 'mbcs')
(runtime / 'options.txt').write_text('version:3955\nlang:zh_cn\nguiScale:2\nrenderDistance:4\nsimulationDistance:4\nmaxFps:60\npauseOnLostFocus:false\nonboardAccessibility:false\ntutorialStep:none\n')
report_path = ROOT / 'output/new-world-validation.json'
report_path.unlink(missing_ok=True)
with (runtime / 'console.log').open('w', encoding='utf-8') as log:
    result = subprocess.run(['java', '@' + str(runtime / 'launch.args')], cwd=runtime,
        stdout=log, stderr=subprocess.STDOUT, timeout=240, creationflags=subprocess.CREATE_NO_WINDOW)
if result.returncode or not report_path.is_file():
    print((runtime / 'console.log').read_text(encoding='utf-8', errors='replace')[-14000:])
    raise SystemExit('New-world client verification failed')
report = json.loads(report_path.read_text())
report['sha256'] = hashlib.sha256(jar.read_bytes()).hexdigest()
report_path.write_text(json.dumps(report, indent=2), encoding='utf-8')
(ROOT / 'output/client-validation.json').write_text(json.dumps(report, indent=2), encoding='utf-8')
print(json.dumps(report))
