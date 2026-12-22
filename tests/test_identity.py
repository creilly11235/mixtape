import shutil
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch
import xml.etree.ElementTree as ET
import stage_assets

class IdentityTest(unittest.TestCase):
    def test_generated_identity_for_both_variants(self):
        android = '{http://schemas.android.com/apk/res/android}'
        for firmware in (False, True):
            with self.subTest(firmware=firmware), tempfile.TemporaryDirectory() as tmp:
                fixture = Path(tmp) / 'fixture'
                fixture.mkdir()
                source = stage_assets.ROOT
                shutil.copytree(source / 'example', fixture / 'example')
                shutil.copytree(source / 'assets/ui', fixture / 'assets/ui')
                shutil.copy(source / 'AndroidManifest.xml', fixture)
                (fixture / 'firmware').mkdir()
                shutil.copy(source / 'firmware/AndroidManifest.xml', fixture / 'firmware')
                output = Path(tmp) / 'output'
                output.mkdir()
                with patch.object(stage_assets, 'ROOT', fixture), patch.object(stage_assets, 'resize', side_effect=lambda src, dst, *args, **kwargs: shutil.copyfile(src, dst)):
                    stage_assets.stage(output, firmware=firmware)
                root = ET.parse(output / 'AndroidManifest.xml').getroot()
                self.assertEqual(root.get('package'), 'app.mixtape.y1')
                app = root.find('application')
                self.assertEqual(app.get(android + 'label'), 'Mixtape')
                self.assertEqual(app.find('activity').get(android + 'name'), '.MixtapeActivity')
                meta = app.find('meta-data')
                self.assertEqual(meta.get(android + 'name'), 'app.mixtape.y1.OWNER')
                self.assertEqual(meta.get(android + 'value'), 'Mixtape')
                profile = (output / 'generated/app/mixtape/y1/Profile.java').read_text()
                self.assertIn('package app.mixtape.y1;', profile)
                self.assertIn('NAME = "Mixtape"', profile)
