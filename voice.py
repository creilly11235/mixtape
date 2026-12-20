"""Optional macOS speech generation with a validated local cache."""
import hashlib
import json
import os
import shutil
import subprocess
import tempfile
from pathlib import Path

_SETTINGS = 'say-default-160-ffmpeg-mono-22050-32k-v2'
_MIN_BYTES = 512


def _digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def _atomic_copy(source, destination):
    destination.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.NamedTemporaryFile(dir=destination.parent, delete=False) as output:
        temp = Path(output.name)
        try:
            with source.open('rb') as incoming:
                shutil.copyfileobj(incoming, output)
            output.flush()
            os.fsync(output.fileno())
        except BaseException:
            temp.unlink(missing_ok=True)
            raise
    try:
        os.replace(temp, destination)
    finally:
        temp.unlink(missing_ok=True)


def _valid_cache(audio, marker):
    try:
        return audio.stat().st_size >= _MIN_BYTES and marker.read_text().strip() == _digest(audio)
    except (OSError, ValueError):
        return False


def render(text, destination, cache):
    if not all(shutil.which(tool) for tool in ('say', 'ffmpeg', 'ffprobe')):
        raise RuntimeError('Speech requires macOS say, ffmpeg and ffprobe')
    destination, cache = Path(destination), Path(cache)
    cache.mkdir(parents=True, exist_ok=True)
    key = hashlib.sha256((_SETTINGS + '\0' + text).encode()).hexdigest()
    cached, marker = cache / (key + '.mp3'), cache / (key + '.sha256')
    if not _valid_cache(cached, marker):
        with tempfile.TemporaryDirectory() as temp:
            aiff, mp3 = Path(temp) / 'voice.aiff', Path(temp) / 'voice.mp3'
            subprocess.run(['say', '-r', '160', '-o', str(aiff), '-f', '-'], input=text, text=True, check=True)
            subprocess.run(['ffmpeg', '-v', 'error', '-i', str(aiff), '-ac', '1', '-ar', '22050', '-b:a', '32k', str(mp3)], check=True)
            if not mp3.exists() or mp3.stat().st_size < _MIN_BYTES:
                raise ValueError('Empty or truncated speech output')
            probe = subprocess.run(['ffprobe', '-v', 'error', '-show_entries', 'format=duration:stream=codec_type', '-of', 'json', str(mp3)], check=True, capture_output=True, text=True)
            try:
                info = json.loads(probe.stdout)
                valid = float(info['format']['duration']) > 0 and any(s.get('codec_type') == 'audio' for s in info['streams'])
            except (ValueError, KeyError, TypeError):
                valid = False
            if not valid:
                raise ValueError('Invalid speech audio')
            _atomic_copy(mp3, cached)
            proof = Path(temp) / 'proof'
            proof.write_text(_digest(mp3))
            _atomic_copy(proof, marker)
    _atomic_copy(cached, destination)
