import json
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch
import voice


class VoiceTest(unittest.TestCase):
    def test_invalid_generation_and_cache(self):
        with tempfile.TemporaryDirectory() as tmp, patch('voice.shutil.which', return_value='/tool'):
            root = Path(tmp)
            calls = []
            size = [226]
            def run(args, **kwargs):
                calls.append((args, kwargs))
                if args[0] == 'ffmpeg':
                    Path(args[-1]).write_bytes(b'x' * size[0])
                if args[0] == 'ffprobe':
                    return type('Result', (), {'stdout': json.dumps({'format': {'duration': '1'}, 'streams': [{'codec_type': 'audio'}]})})()
            with patch('voice.subprocess.run', side_effect=run):
                with self.assertRaises(ValueError):
                    voice.render('-title', root / 'out.mp3', root / 'cache')
                self.assertFalse((root / 'out.mp3').exists())
                self.assertEqual(calls[0][0][-2:], ['-f', '-'])
                self.assertEqual(calls[0][1]['input'], '-title')
                size[0] = 1024
                voice.render('-title', root / 'out.mp3', root / 'cache')
                count = len(calls)
                voice.render('-title', root / 'out2.mp3', root / 'cache')
                self.assertEqual(len(calls), count)
                cached = next((root / 'cache').glob('*.mp3'))
                cached.write_bytes(b'x' * 226)
                voice.render('-title', root / 'out3.mp3', root / 'cache')
                self.assertGreater(len(calls), count)
                self.assertEqual((root / 'out3.mp3').stat().st_size, 1024)

    def test_probe_rejects_invalid_audio(self):
        with tempfile.TemporaryDirectory() as tmp, patch('voice.shutil.which', return_value='/tool'):
            root = Path(tmp)
            def run(args, **kwargs):
                if args[0] == 'ffmpeg': Path(args[-1]).write_bytes(b'x' * 1024)
                if args[0] == 'ffprobe': return type('Result', (), {'stdout': '{}'})()
            with patch('voice.subprocess.run', side_effect=run):
                with self.assertRaises(ValueError): voice.render('hello', root / 'out', root / 'cache')
                self.assertFalse((root / 'out').exists())


if __name__ == '__main__': unittest.main()
