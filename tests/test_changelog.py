# SPDX-License-Identifier: GPL-3.0-only
import json
from pathlib import Path
import sys
import tempfile
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from package import package, version_notes


class ChangelogTest(unittest.TestCase):
    def test_only_matching_section(self):
        text = '## [1.0.10]\nnewer\n ## [1.0.1] - 2026-12-30\r\n\r\n### 修复\r\n- 本地歌词\r\n\r\n## [1.0.0]\nolder'
        self.assertEqual(version_notes(text, '1.0.1'), '### 修复\n- 本地歌词\n'.encode())

    def test_missing_mismatched_or_empty(self):
        for text in ('', '## [1.0.10]\nno', '## [1x0x1]\nno', '## [1.0.1]\n  \n## [1.0.0]\nold'):
            with self.subTest(text=text), self.assertRaisesRegex(ValueError, 'CHANGELOG.md'):
                version_notes(text, '1.0.1')

    def test_supported_headings(self):
        for label in ('1.0.1', 'v1.0.1', '[1.0.1]', '[v1.0.1]'):
            self.assertEqual(version_notes(f'## {label}\nentry', '1.0.1'), b'entry\n')

    def test_missing_file_stops_before_output(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            (root / 'slxp-plugin-manifest.json').write_text(json.dumps({'version': '1.0.1'}))
            with self.assertRaisesRegex(FileNotFoundError, 'CHANGELOG.md'):
                package(root, root / 'classes.dex', root / 'out')
            self.assertFalse((root / 'out').exists())
