"""Writing and reading OGG Vorbis through ffmpeg (on the PATH), 44.1 kHz."""
import subprocess
import wave
import io as _io
from pathlib import Path

import numpy as np

from .core import SR


def _wav_bytes(x):
    pcm = (np.clip(x, -1, 1) * 32767.0).round().astype('<i2')
    buf = _io.BytesIO()
    with wave.open(buf, 'wb') as w:
        w.setnchannels(1 if x.ndim == 1 else 2)
        w.setsampwidth(2)
        w.setframerate(SR)
        w.writeframes((pcm if x.ndim == 1 else pcm.T).tobytes())
    return buf.getvalue()


def write_ogg(path, x, quality=4.0):
    """x is (n,) mono or (2, n) stereo, float -1..1. quality is libvorbis -q:a (about 4 = 128 kbps stereo)."""
    Path(path).parent.mkdir(parents=True, exist_ok=True)
    cmd = ["ffmpeg", "-y", "-loglevel", "error", "-f", "wav", "-i", "-", "-c:a", "libvorbis", "-q:a", str(quality), "-ar", str(SR),
           "-ac", "1" if x.ndim == 1 else "2", str(path)]
    r = subprocess.run(cmd, input=_wav_bytes(x), capture_output=True)
    if r.returncode:
        raise RuntimeError(r.stderr.decode(errors="replace"))
    return Path(path).stat().st_size


def read_audio(path):
    """Decode any audio file ffmpeg knows to float, (n,) or (2, n)."""
    probe = subprocess.run(["ffprobe", "-v", "error", "-select_streams", "a:0", "-show_entries", "stream=channels", "-of", "csv=p=0",
                            str(path)], capture_output=True)
    ch = int(probe.stdout.decode().strip() or 1)
    r = subprocess.run(["ffmpeg", "-loglevel", "error", "-i", str(path), "-f", "f32le", "-ac", str(ch), "-ar", str(SR), "-"],
                       capture_output=True)
    if r.returncode:
        raise RuntimeError(r.stderr.decode(errors="replace"))
    a = np.frombuffer(r.stdout, dtype='<f4').astype(np.float64)
    return a if ch == 1 else a.reshape(-1, ch).T
