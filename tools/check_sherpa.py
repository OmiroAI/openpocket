"""Check the arm64 Android package for offline Sherpa and known TTS markers."""
import argparse
from zipfile import ZipFile

ABI = "lib/arm64-v8a/"
JNI = ABI + "libsherpa-onnx-jni.so"


def check(apk):
    with ZipFile(apk) as archive:
        for entry in archive.infolist():
            if "espeak" in entry.filename.lower():
                raise SystemExit(f"Unexpected eSpeak file: {entry.filename}")
            if entry.filename.endswith(".so"):
                data = archive.read(entry)
                for marker in (b"espeak_", b"espeak-ng", b"_OfflineTts_", b"piper_phonemize"):
                    if marker in data:
                        raise SystemExit(f"Unexpected {marker.decode()} in {entry.filename}")

        for name in (JNI, ABI + "libonnxruntime.so"):
            if name not in archive.namelist() or not archive.read(name).startswith(b"\x7fELF"):
                raise SystemExit(f"Missing or invalid library: {name}")
        jni = archive.read(JNI)
        for marker in (b"_OfflineRecognizer_newFromFile", b"_OfflineRecognizer_decode",
                       b"_OfflineStream_acceptWaveform", b"OfflineSenseVoiceModelConfig"):
            if marker not in jni:
                raise SystemExit(f"Missing {marker.decode()} in {JNI}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk")
    check(parser.parse_args().apk)
    print("Found offline SenseVoice and ONNX Runtime. No known TTS markers found.")
