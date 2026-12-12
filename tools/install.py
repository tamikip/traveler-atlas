"""Install the tested artifact without changing a running game or its saves."""
from pathlib import Path
import hashlib, json, shutil, time, zipfile
from build import ROOT, VERSION

jar = ROOT/f'build/libs/traveler-atlas-neoforge-1.21.1-{VERSION}.jar'
for check in ['client-validation.json', 'server-validation.json']:
    result = json.loads((ROOT/'output'/check).read_text())
    if result.get('status') != 'passed' or result.get('sha256') != hashlib.sha256(jar.read_bytes()).hexdigest():
        raise SystemExit('Current artifact has not passed validation: '+check)
with zipfile.ZipFile(jar) as archive:
    names = archive.namelist()
    if any('Verification' in name or name.endswith('Test.class') for name in names):
        raise SystemExit('Test classes must not ship')
    for lang in ['zh_cn','en_us']:
        json.loads(archive.read(f'assets/traveler_atlas/lang/{lang}.json'))
mods = ROOT.parent/'mods'
backup = ROOT.parent/'mod_backups'/('traveler-atlas-'+time.strftime('%Y%m%d-%H%M%S'))
for previous in mods.glob('traveler-atlas-neoforge-*.jar'):
    backup.mkdir(parents=True, exist_ok=True)
    previous.rename(backup/previous.name)
target = mods/jar.name
shutil.copy2(jar, target)
digest = lambda p: hashlib.sha256(p.read_bytes()).hexdigest()
if digest(jar) != digest(target): raise SystemExit('Installed jar checksum mismatch')
report = {'version':VERSION, 'installed':str(target), 'sha256':digest(target), 'restart_required':True,
          'client':json.loads((ROOT/'output/client-validation.json').read_text()),
          'server':json.loads((ROOT/'output/server-validation.json').read_text())}
(ROOT/'output/install-report.json').write_text(json.dumps(report, indent=2, ensure_ascii=False), encoding='utf-8')
print(json.dumps(report, ensure_ascii=True))
