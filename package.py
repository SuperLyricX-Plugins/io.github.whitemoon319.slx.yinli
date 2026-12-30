# SPDX-License-Identifier: GPL-3.0-only
"""Local equivalent of the template's packageSlxp task."""
import hashlib
import json
from pathlib import Path
import re
import sys
import zipfile


def version_notes(markdown, version):
    # Keep the heading forms and section boundary in sync with extractVersionChangelog.
    heading = re.compile(r'##\s+(?:\[v?|v)?' + re.escape(version) + r'(?:\])?(?:\s+.*|\s*[-–—].*)?', re.I)
    lines = markdown.splitlines()
    for index, line in enumerate(lines):
        if not heading.fullmatch(line.strip()):
            continue
        section = []
        for item in lines[index + 1:]:
            if re.match(r'^##\s+', item.lstrip()):
                break
            section.append(item)
        notes = '\n'.join(section).strip()
        if notes:
            return (notes + '\n').encode('utf-8')
        break
    raise ValueError(f'CHANGELOG.md 缺少非空的 ## [{version}] 章节')


def sha(data):
    return hashlib.sha256(data).hexdigest()


def package(base, dex, out):
    manifest = (base / 'slxp-plugin-manifest.json').read_bytes()
    meta = json.loads(manifest)
    version = meta['version'].strip()
    notes = version_notes((base / 'CHANGELOG.md').read_text(encoding='utf-8'), version)
    files = {'manifest.json': manifest, 'changelog.md': notes, 'classes.dex': dex.read_bytes()}
    for name in ('icon.webp', 'icon.png'):
        icon = base / name
        if icon.is_file():
            data = icon.read_bytes()
            assert 0 < len(data) <= 256 * 1024 and data.startswith(b'\x89PNG\r\n\x1a\n' if name.endswith('.png') else b'RIFF')
            files[name] = data
            break
    assert files['classes.dex'].startswith(b'dex\n')
    for entry in meta['entries'].values():
        assert ('L' + entry.replace('.', '/') + ';').encode() in files['classes.dex']
    files['META-INF/SHA256SUMS'] = ''.join(f'{sha(data)}  {name}\n' for name, data in files.items()).encode()
    out.mkdir(parents=True, exist_ok=True)
    archive = out / f"{meta['id']}-v{version}.slxp"
    with zipfile.ZipFile(archive, 'w') as z:
        for name, data in files.items():
            z.writestr(zipfile.ZipInfo(name), data, compress_type=zipfile.ZIP_DEFLATED)
    digest = sha(archive.read_bytes())
    (out / (archive.name + '.sha256')).write_bytes(f'{digest}  {archive.name}\n'.encode())
    (out / 'release-notes.md').write_bytes(notes)
    print(digest, archive)


if __name__ == '__main__':
    package(Path(__file__).resolve().parent, Path(sys.argv[1]), Path(sys.argv[2]))
