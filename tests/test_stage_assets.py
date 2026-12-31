import json
import sys
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import stage_assets as s

class StagingTests(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.root = Path(self.temp.name)
        self.patch = patch.object(s, 'ROOT', self.root)
        self.patch.start()
        (self.root / 'example').mkdir()
        (self.root / 'assets/ui').mkdir(parents=True)
        for name in ('cassette', 'eagle', 'skate', 'microphone', 'headphones-blocked', 'big-bolt',
                     'headphones-wired', 'headphones-wired-small', 'private'):
            (self.root / 'assets/ui' / (name + '.png')).write_bytes(b'image')
        (self.root / 'AndroidManifest.xml').write_text('__OWNER__')
        (self.root / 'firmware').mkdir()
        (self.root / 'firmware/AndroidManifest.xml').write_text('firmware __OWNER__')
        self.catalog('C\tid\tHello\tui/eagle.png\tstory\t-\nT\tid\tt\tTitle\tAudiobooks/Test/1.mp3\t-\n')
        self.resize = patch.object(s, 'resize', side_effect=lambda src, dst, *a, **kw: dst.write_bytes(src.read_bytes()))
        self.resize.start()

    def tearDown(self):
        self.resize.stop(); self.patch.stop(); self.temp.cleanup()

    def catalog(self, data):
        (self.root / 'example/catalog.tsv').write_text(data)

    def test_name_override_and_reset(self):
        path = self.root / 'local/profile.json'
        path.parent.mkdir()
        for fields, expected in [({}, 'Mixtape'), ({'name': 'WWWWWWWWWWWWWWWW'}, 'WWWWWWWWWWWWWWWW'),
                                 ({'name': ''}, 'Mixtape'), ({'name': '  '}, 'Mixtape')]:
            path.write_text(json.dumps(fields))
            self.assertEqual(s.profile(), (expected, True))
        path.unlink()
        self.assertEqual(s.profile(), ('Mixtape', True))
        for invalid in [None, False, 'A B', 'W' * 17]:
            path.write_text(json.dumps({'name': invalid}))
            with self.assertRaises(ValueError): s.profile()

    def test_stage_and_firmware(self):
        (self.root / 'local').mkdir()
        (self.root / 'local/profile.json').write_text(json.dumps({'name': 'Alex', 'album_details': False}))
        (self.root / 'local/private.txt').write_text('secret')
        dest = self.root / 'out'; dest.mkdir()
        s.stage(dest, firmware=True)
        self.assertEqual((dest / 'AndroidManifest.xml').read_text(), 'firmware Alex')
        self.assertIn('ALBUM_DETAILS = false', (dest / 'generated/app/mixtape/y1/Profile.java').read_text())
        for name in ('headphones-wired.png', 'headphones-wired-small.png'):
            self.assertEqual((dest / 'assets/ui' / name).read_bytes(), b'image')
        self.assertFalse((dest / 'assets/ui/private.png').exists())
        self.assertFalse((dest / 'assets/private.txt').exists())
        self.assertIn('Title\tAudiobooks/Test/1.mp3\t\n', (dest / 'assets/catalog.tsv').read_text())

    def test_invalid_catalog(self):
        for data in (
            'T\tx\tt\tTitle\tMusic/a.mp3\t-\n',
            'C\tx\ta\tui/eagle.png\tstory\t-\nC\tx\tb\tui/eagle.png\tstory\t-\n',
            'C\tx\ta\tui/eagle.png\tunknown\t-\n',
            'C\tx\ta\tui/eagle.png\tstory\t-\nT\tx\tt\ta\tOther/x.mp3\t-\n',
            'C\tx\ta\tui/eagle.png\tstory\t-\nT\tx\tt\ta\tMusic/x.wav\t-\n',
            'C\tx\ta\tui/../x.png\tstory\t-\n',
            'C\tx\ta\tui/private.png\tstory\t-\n',
            'C\tbad id\ta\tui/eagle.png\tstory\t-\n',
            'C\tx\ta\tui/eagle.png\tstory\t-\nT\tx\tbad id\ta\tMusic/x.mp3\t-\n',
            'C\tx\ta\tui/eagle.png\tstory\t-\nT\tx\tt\ta\tMusic/x.mp3\t-\nT\tx\tt\tb\tMusic/y.mp3\t-\n',
        ):
            with self.subTest(data=data):
                self.catalog(data)
                with self.assertRaises(ValueError): s.catalog()

    def test_track_ids_name_one_file_across_collections(self):
        album = ('C\ta\tAlbum\tui/eagle.png\talbum\t-\n'
                 'T\ta\tsky\tSky\tMusic/Sky.mp3\t-\n'
                 'C\tb\tCompilation\tui/skate.png\talbum\t-\n')
        self.catalog(album + 'T\tb\tsky\tSky\tMusic/Sky.mp3\t-\n')
        self.assertEqual(s.catalog()[-1][4], 'Music/Sky.mp3')
        self.catalog(album + 'T\tb\tsky\tRain\tMusic/Rain.mp3\t-\n')
        with self.assertRaisesRegex(ValueError, 'row 4'):
            s.catalog()

    def test_explicit_mix_accepts_its_own_track_id(self):
        for path in ('Music/Sky.mp3', 'Music/SKY.mp3'):
            with self.subTest(path=path):
                self.catalog('C\ta\tAlbum\tui/eagle.png\talbum\t-\n'
                             'T\ta\tsky\tSky\tMusic/Sky.mp3\t-\n'
                             'C\tb\tFavorites\tui/skate.png\tmix\t-\n'
                             f'T\tb\tother\tSky\t{path}\t-\n')
                self.assertEqual(s.catalog()[-1][2:5], ['other', 'Sky', path])

    def test_blank_cassette_default(self):
        (self.root / 'assets/ui/cassette.png').write_bytes(b'blank tape')
        dest = self.root / 'out'
        s.stage(dest)
        self.assertEqual((dest / 'assets/ui/startup.png').read_bytes(), b'blank tape')
        self.assertIn('CASSETTE = true', (dest / 'generated/app/mixtape/y1/Profile.java').read_text())
        self.assertEqual((dest / 'res/drawable-nodpi/startup.png').read_bytes(), b'blank tape')
        self.assertEqual((dest / 'assets/ui/eagle.png').read_bytes(), b'image')

    def test_startup_override(self):
        (self.root / 'local').mkdir()
        (self.root / 'local/startup.png').write_bytes(b'custom')
        dest = self.root / 'out'; dest.mkdir()
        s.stage(dest)
        self.assertEqual((dest / 'assets/ui/eagle.png').read_bytes(), b'image')
        self.assertEqual((dest / 'assets/ui/startup.png').read_bytes(), b'custom')
        self.assertIn('CASSETTE = false', (dest / 'generated/app/mixtape/y1/Profile.java').read_text())
        self.assertEqual((dest / 'res/drawable-nodpi/startup.png').read_bytes(), b'custom')

    def test_missing_cover(self):
        self.catalog('C\tx\ta\tcovers/missing.jpg\tstory\t-\n')
        dest = self.root / 'out'; dest.mkdir()
        with self.assertRaises(ValueError): s.stage(dest)

    def test_invalid_profile(self):
        (self.root / 'local').mkdir()
        (self.root / 'local/profile.json').write_text('{"name":"bad name"}')
        with self.assertRaises(ValueError): s.profile()

    def test_nested_title(self):
        self.assertEqual(s.clean_title('A (one （two） three) B'), 'A B')
        self.assertEqual(s.clean_title('A (unfinished'), 'A')

if __name__ == '__main__': unittest.main()
