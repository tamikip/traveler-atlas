"""Compile and test with the installed NeoForge 1.21.1 development runtime."""
from pathlib import Path
import json, os, subprocess, tempfile, zipfile

ROOT = Path(__file__).resolve().parents[1]
VERSION = '0.9.1'
DEV = Path(os.environ['ATLAS_DEV_JAR']) if os.environ.get('ATLAS_DEV_JAR') else None

def args_file(path, args, encoding='utf-8'):
    path.write_text('\n'.join('"'+str(v).replace('\\', '/')+'"' for v in args), encoding=encoding)

def classpath():
    if DEV is None or not DEV.is_file():
        raise SystemExit('Set ATLAS_DEV_JAR to the NeoForge development jar or use Gradle to build.')
    instance = json.loads((ROOT.parent / (ROOT.parent.name+'.json')).read_text(encoding='utf-8'))
    libraries = ROOT.parents[2] / 'libraries'
    cp = [DEV]
    for lib in instance['libraries']:
        relative = lib.get('downloads', {}).get('artifact', {}).get('path', '')
        if relative and (libraries/relative).is_file() and not relative.startswith('net/neoforged/neoforge/'):
            cp.append(libraries/relative)
    return list(dict.fromkeys(cp))

def main():
    build = ROOT/'build'; build.mkdir(exist_ok=True)
    cp = classpath()+compat_classpath()
    with tempfile.TemporaryDirectory(prefix='classes-', dir=build) as folder:
        sources = sorted((ROOT/'src/main/java').rglob('*.java'))
        tests = sorted((ROOT/'src/test/java').rglob('*.java'))
        args_file(build/'compile.args', ['--release', '21', '-encoding', 'UTF-8', '-proc:none', '-classpath', os.pathsep.join(map(str, cp)), '-d', folder]+sources+tests)
        subprocess.run(['javac', '@'+str(build/'compile.args')], check=True)
        subprocess.run(['java', '-cp', folder, 'com.tamikip.atlas.data.AtlasTest'], check=True)
        subprocess.run(['java', '-cp', folder, 'com.tamikip.atlas.data.RegionOverlayTest'], check=True)
        subprocess.run(['java', '-cp', folder, 'com.tamikip.atlas.data.QuestNoticesTest'], check=True)
        subprocess.run(['java', '-cp', folder, 'com.tamikip.atlas.data.RegionArrivalTest'], check=True)
        subprocess.run(['java', '-cp', folder, 'com.tamikip.atlas.data.NavigationTest'], check=True)
        subprocess.run(['java', '-cp', folder, 'com.tamikip.atlas.data.AncientQuestTest'], check=True)
        subprocess.run(['java', '-cp', os.pathsep.join(map(str, [folder]+cp)), 'com.tamikip.atlas.data.QuestDefinitionTest'], check=True)
        jar = build/f'libs/traveler-atlas-neoforge-1.21.1-{VERSION}.jar'
        jar.parent.mkdir(exist_ok=True)
        with zipfile.ZipFile(jar, 'w', zipfile.ZIP_DEFLATED) as archive:
            for name in ('LICENSE', 'NOTICE'):
                archive.write(ROOT/name, 'META-INF/'+name)
            for root in [Path(folder), ROOT/'src/main/resources']:
                for file in sorted(root.rglob('*')):
                    if file.is_file() and 'Test' not in file.name:
                        archive.write(file, file.relative_to(root).as_posix())
    print(json.dumps({'jar': str(jar), 'bytes': jar.stat().st_size, 'sources': len(sources)}))

def compat_classpath():
    return [p for p in (ROOT.parent/'mods').glob('*.jar') if 'waystones-neoforge-' in p.name or 'balm-neoforge-' in p.name]

if __name__ == '__main__': main()
