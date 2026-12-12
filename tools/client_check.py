"""Verify the real mod in an isolated hidden Minecraft client and fresh world."""
from pathlib import Path
import hashlib, json, os, shutil, struct, subprocess, sys, time, zipfile, zlib
from build import ROOT, VERSION, DEV, classpath, compat_classpath, args_file

def runtime_args(cp, runtime, target):
    modules = [p for p in cp if any(s in p.as_posix() for s in ['/bootstraplauncher/', '/securejarhandler/', '/org/ow2/asm/', '/JarJarFileSystems/'])]
    legacy = os.pathsep.join(str(p) for p in cp if p not in modules)
    return ['-Xmx3G', '-DlegacyClassPath='+legacy, '-DignoreList=neoforge-21.1.228.jar,client-extra',
        '-DlibraryDirectory='+str(ROOT.parents[2]/'libraries'), '-p', os.pathsep.join(map(str, modules)), '--add-modules', 'ALL-MODULE-PATH',
        '--add-opens', 'java.base/java.util.jar=cpw.mods.securejarhandler', '--add-opens', 'java.base/java.lang.invoke=cpw.mods.securejarhandler',
        '--add-exports', 'java.base/sun.security.util=cpw.mods.securejarhandler', '-cp', legacy, 'cpw.mods.bootstraplauncher.BootstrapLauncher',
        '--launchTarget', target, '--fml.neoForgeVersion', '21.1.228', '--fml.fmlVersion', '4.0.44', '--fml.mcVersion', '1.21.1', '--fml.neoFormVersion', '20240808.144430']

def main():
    icons_only = '--icons-only' in sys.argv
    quests_only = '--quests-only' in sys.argv
    cache_only = '--cache-only' in sys.argv
    arrivals_only = '--arrivals-only' in sys.argv
    runtime = ROOT/('build/arrival-runtime' if arrivals_only else 'build/cache-runtime' if cache_only else 'build/quest-runtime' if quests_only else 'build/icon-runtime' if icons_only else 'build/client-runtime')
    if runtime.exists(): runtime.rename(runtime.with_name('client-runtime.previous-'+str(time.time_ns())))
    runtime.mkdir(); (ROOT/'output').mkdir(exist_ok=True)
    report_path = ROOT/('output/arrival-client-validation.json' if arrivals_only else 'output/cache-validation.json' if cache_only else 'output/quest-client-validation.json' if quests_only else 'output/client-validation.json')
    report_path.unlink(missing_ok=True)
    world = runtime/'saves/AtlasTest'; world.mkdir(parents=True)
    jar = ROOT/f'build/libs/traveler-atlas-neoforge-1.21.1-{VERSION}.jar'
    mods = runtime/'mods'; mods.mkdir(); shutil.copy2(jar, mods/jar.name)
    for dependency in (ROOT.parent/'mods').glob('*.jar'):
        if any(name in dependency.name for name in ['xaeroworldmap-', 'xaerominimap-', 'eternalstarlight-', 'rpg-worldgen-', 'waystones-neoforge-', 'balm-neoforge-', 'ModernUI-']):
            shutil.copy2(dependency, mods/dependency.name)
    cp = classpath()+[DEV.with_name('neoforge-21.1.228-client-extra-aka-minecraft-resources.jar')]
    classes = ROOT/'build/client-classes'; classes.mkdir(exist_ok=True)
    rpg = next(mods.glob('rpg-worldgen-*.jar'))
    args_file(runtime/'compile.args', ['--release', '21', '-encoding', 'UTF-8', '-proc:none', '-classpath', os.pathsep.join(map(str, cp+[jar,rpg]+compat_classpath())), '-d', classes, ROOT/'tools/PrepareWorld.java']+list((ROOT/'src/clientTest/java').rglob('*.java')))
    subprocess.run(['javac', '@'+str(runtime/'compile.args')], check=True)
    subprocess.run(['java', '-cp', os.pathsep.join(map(str, [classes]+cp)), 'PrepareWorld',
        str(ROOT.parent/'emberforge_mod/build/runtime/world/level.dat'), str(world/'level.dat')], check=True)
    with zipfile.ZipFile(mods/'atlas-client-check.jar', 'w', zipfile.ZIP_DEFLATED) as z:
        z.writestr('META-INF/neoforge.mods.toml', 'modLoader="javafml"\nloaderVersion="[4,)"\nlicense="All Rights Reserved"\n[[mods]]\nmodId="atlas_client_check"\nversion="1"\ndisplayName="Atlas verification"\n')
        for f in (classes/'com/tamikip/atlasverify').rglob('*.class'): z.write(f, f.relative_to(classes).as_posix())
        resources = ROOT/'src/clientTest/resources'
        for f in resources.rglob('*'):
            if f.is_file(): z.write(f, f.relative_to(resources).as_posix())
        with zipfile.ZipFile(rpg) as dependency:
            preset = json.loads(dependency.read('data/rpgworld/worldgen/world_preset/realms.json'))
            z.writestr('data/atlas_client_check/dimension/realms.json', json.dumps(preset['dimensions']['minecraft:overworld']))
    probe = runtime/'resourcepacks/atlas-color-probe'; probe.mkdir(parents=True)
    (probe/'pack.mcmeta').write_text(json.dumps({'pack': {'pack_format':34, 'description':'Atlas recoloring verification'}}))
    texture = probe/'assets/minecraft/textures/block/warped_wart_block.png'; texture.parent.mkdir(parents=True)
    def png_chunk(tag, data):
        return struct.pack('>I',len(data))+tag+data+struct.pack('>I',zlib.crc32(tag+data))
    texture.write_bytes(b'\x89PNG\r\n\x1a\n'+png_chunk(b'IHDR',struct.pack('>2I5B',16,16,8,6,0,0,0))
        +png_chunk(b'IDAT',zlib.compress((b'\0'+bytes([238,68,170,255])*16)*16))+png_chunk(b'IEND',b''))
    args = runtime_args(cp, runtime, 'forgeclientuserdev')+['--gameDir', '.', '--assetsDir', ROOT.parents[2]/'assets', '--assetIndex', '17',
        '--username', 'AtlasPreview', '--uuid', '00000000000000000000000000000001', '--accessToken', '0', '--version', '1.21.1', '--userType', 'legacy',
        '--width', '1600', '--height', '1000', '--quickPlaySingleplayer', 'AtlasTest']
    if icons_only: args.insert(0, '-Datlas.verify.icons=true')
    if quests_only: args.insert(0, '-Datlas.verify.quests=true')
    if cache_only: args.insert(0, '-Datlas.verify.cache=true')
    if arrivals_only: args.insert(0, '-Datlas.verify.arrivals=true')
    args_file(runtime/'launch.args', args, 'mbcs')
    (runtime/'options.txt').write_text('version:3955\nlang:zh_cn\nguiScale:2\nrenderDistance:8\nsimulationDistance:5\nmaxFps:60\ngamma:0.8\npauseOnLostFocus:false\nonboardAccessibility:false\ntutorialStep:none\n', encoding='utf-8')
    with (runtime/'console.log').open('w', encoding='utf-8') as log:
        result = subprocess.run(['java', '@'+str(runtime/'launch.args')], cwd=runtime, stdout=log, stderr=subprocess.STDOUT, timeout=540, creationflags=subprocess.CREATE_NO_WINDOW)
    if result.returncode:
        print((runtime/'console.log').read_text(encoding='utf-8', errors='replace')[-18000:]); raise SystemExit('Native client failed')
    report = json.loads(report_path.read_text())
    report['sha256'] = hashlib.sha256((mods/jar.name).read_bytes()).hexdigest()
    report_path.write_text(json.dumps(report, indent=2), encoding='utf-8')
    if quests_only or arrivals_only: (ROOT/'output/client-validation.json').write_text(json.dumps(report, indent=2), encoding='utf-8')
    print(json.dumps(report))

if __name__ == '__main__': main()
