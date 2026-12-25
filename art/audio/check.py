"""Measure sounds and draw spectrograms: python art/audio/check.py file.ogg [...] [--png art-build/audio]"""
import sys
from pathlib import Path
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from audio.lib.check import main
main(sys.argv[1:])
