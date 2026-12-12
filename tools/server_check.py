"""Verify that the production jar loads on a dedicated server without client classes."""
import hashlib, json, os, shutil, subprocess, time, zipfile
from build import ROOT, VERSION, DEV, classpath, args_file
from client_check import runtime_args

runtime = ROOT/('build/server-runtime-'+str(time.time_ns())); runtime.mkdir()
(ROOT/'output/server-validation.json').unlink(missing_ok=True)
mods = runtime/'mods'; mods.mkdir()
jar = ROOT/f'build/libs/traveler-atlas-neoforge-1.21.1-{VERSION}.jar'; shutil.copy2(jar, mods/jar.name)
cp = classpath()+[DEV.with_name('neoforge-21.1.228-client-extra-aka-minecraft-resources.jar')]
classes = runtime/'classes'; classes.mkdir()
args_file(runtime/'compile.args', ['--release', '21', '-encoding', 'UTF-8', '-proc:none', '-classpath', os.pathsep.join(map(str, cp+[jar])), '-d', classes]+list((ROOT/'src/serverTest/java').rglob('*.java')))
subprocess.run(['javac', '@'+str(runtime/'compile.args')], check=True)
with zipfile.ZipFile(mods/'atlas-server-check.jar', 'w', zipfile.ZIP_DEFLATED) as z:
    z.writestr('META-INF/neoforge.mods.toml', 'modLoader="javafml"\nloaderVersion="[4,)"\nlicense="All Rights Reserved"\n[[mods]]\nmodId="atlas_server_check"\nversion="1"\ndisplayName="Atlas server check"\n')
    for f in classes.rglob('*.class'): z.write(f, f.relative_to(classes).as_posix())
(runtime/'server.properties').write_text('server-ip=127.0.0.1\nserver-port=0\nonline-mode=false\nview-distance=2\nsimulation-distance=2\nlevel-type=minecraft:flat\n', encoding='utf-8')
(runtime/'eula.txt').write_text('eula=true\n', encoding='utf-8')
args_file(runtime/'launch.args', runtime_args(cp, runtime, 'forgeserveruserdev')+['--gameDir', '.', '--nogui'], 'mbcs')
with (runtime/'console.log').open('w', encoding='utf-8') as log:
    result = subprocess.run(['java', '@'+str(runtime/'launch.args')], cwd=runtime, stdout=log, stderr=subprocess.STDOUT, timeout=180, creationflags=subprocess.CREATE_NO_WINDOW)
if result.returncode:
    print((runtime/'console.log').read_text(encoding='utf-8', errors='replace')[-14000:]); raise SystemExit('Dedicated server failed')
report = json.loads((ROOT/'output/server-validation.json').read_text())
report['sha256'] = hashlib.sha256((mods/jar.name).read_bytes()).hexdigest()
(ROOT/'output/server-validation.json').write_text(json.dumps(report, indent=2), encoding='utf-8')
print(json.dumps(report))
