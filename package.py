import hashlib, json, pathlib, sys, zipfile
from pathlib import Path
base=Path(__file__).resolve().parent
manifest=(base/'slxp-plugin-manifest.json').read_bytes()
m=json.loads(manifest)
files={'manifest.json':manifest,'classes.dex':Path(sys.argv[1]).read_bytes()}
for icon_name in ('icon.webp','icon.png'):
    icon=base/icon_name
    if icon.is_file():
        data=icon.read_bytes()
        assert 0 < len(data) <= 256*1024 and data.startswith(b'\x89PNG\r\n\x1a\n' if icon_name.endswith('.png') else b'RIFF')
        files[icon_name]=data
        break
assert files['classes.dex'].startswith(b'dex\n')
for cl in m['entries'].values(): assert ('L'+cl.replace('.','/')+';').encode() in files['classes.dex']
sha=lambda b:hashlib.sha256(b).hexdigest()
files['META-INF/SHA256SUMS']=''.join(f'{sha(data)}  {path}\n' for path,data in files.items()).encode()
out=Path(sys.argv[2]);out.mkdir(parents=True,exist_ok=True)
archive=out/(m['id']+'-v'+m['version']+'.slxp')
with zipfile.ZipFile(archive,'w') as z:
    for path,data in files.items():z.writestr(zipfile.ZipInfo(path),data,compress_type=zipfile.ZIP_DEFLATED)
print(sha(archive.read_bytes()),archive)
