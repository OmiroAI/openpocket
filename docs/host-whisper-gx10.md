# Host Whisper on an ASUS Ascent GX10

For Open Pocket's remote transcription provider on the NVIDIA GB10 GPU, use Whisper Large-v3-Turbo with faster-whisper, CUDA FP16, batch size 8, greedy decoding and voice activity detection. The batch size counts speech windows **within one upload**. Open Pocket sends the recording in chunks; it only needs the server's HTTPS transcription URL and model name.

On one GX10, an hour of synthetic English speech split into twenty three-minute WAV files took **84 seconds** with this configuration and **124 seconds** with a Transformers Large-v3-Turbo worker. Both workers were warm and alternated request order. These are backend times. Phone decoding, upload and accuracy on real conversations need separate measurements. The three-minute files were benchmark inputs.

## Start the server

Use Docker with NVIDIA GPU access on the GX10. The commands below use the ARM64 Spark image for its GB10 build of CTranslate2 4.8.1 and faster-whisper 1.2.1. The small server calls faster-whisper directly and returns the JSON text Open Pocket expects. Run these commands in a new directory. [Spark image build](https://github.com/murtaza-nasir/whisperx-asr-service/blob/v0.5.1/Dockerfile.spark) · [Converted Turbo model](https://huggingface.co/mobiuslabsgmbh/faster-whisper-large-v3-turbo/tree/0a363e9161cbc7ed1431c9597a8ceaf0c4f78fcf)

```sh
mkdir -p model
base=https://huggingface.co/mobiuslabsgmbh/faster-whisper-large-v3-turbo/resolve/0a363e9161cbc7ed1431c9597a8ceaf0c4f78fcf
for file in config.json preprocessor_config.json tokenizer.json vocabulary.json model.bin; do
  curl --fail --location --retry 2 "$base/$file" -o "model/$file" || exit 1
done
```

Save this as `server.py` next to the model directory.

```python
from threading import Lock

from fastapi import FastAPI, File, Form, HTTPException, UploadFile
from faster_whisper import BatchedInferencePipeline, WhisperModel

app = FastAPI()
engine = WhisperModel("/model", device="cuda", compute_type="float16", local_files_only=True)
gpu = Lock()


@app.post("/v1/audio/transcriptions")
def transcribe(file: UploadFile = File(...), model: str = Form("whisper-1"),
               language: str = Form(""), prompt: str = Form("")):
    if model != "whisper-1":
        raise HTTPException(400, "Select whisper-1")
    with gpu:
        pipeline = BatchedInferencePipeline(model=engine)
        segments, _ = pipeline.transcribe(
            file.file, batch_size=8, beam_size=1, best_of=1, temperature=0,
            vad_filter=True, language=language or None, initial_prompt=prompt or None,
        )
        return {"text": " ".join(s.text.strip() for s in segments if s.text.strip())}
```

Start the container. The library path points CTranslate2 at the CUDA 13 libraries bundled in this image. The first startup loads the model into GPU memory.

```sh
image=learnedmachine/whisperx-asr-service@sha256:66d8ad9591354564724f3356c7803dc0f7ee6fd5b06b8f9f9c0ff4ed5609e6a3
docker run --rm --name pocket-whisper --gpus all \
  -p 127.0.0.1:8178:8178 \
  -v "$PWD/model:/model:ro" -v "$PWD/server.py:/srv/server.py:ro" \
  -e LD_LIBRARY_PATH=/usr/local/lib/python3.10/dist-packages/nvidia/cu13/lib:/usr/local/lib/python3.10/dist-packages/nvidia/cudnn/lib:/usr/local/lib/python3.10/dist-packages/torch/lib:/usr/local/lib:/usr/local/nvidia/lib64 \
  --no-healthcheck --entrypoint python3 "$image" \
  -m uvicorn server:app --app-dir /srv --host 0.0.0.0 --port 8178 --no-access-log
```

## Connect Open Pocket

From another terminal, send a short WAV containing a known sentence. Replace `sample.wav` with your file and check the returned text.

```sh
curl --fail http://127.0.0.1:8178/v1/audio/transcriptions \
  -F 'model=whisper-1' -F 'response_format=json' -F 'file=@sample.wav'
```

Follow the [private HTTPS and Android setup](host-transcription.md#2-give-your-phone-a-private-https-address) using `whisper-1` as the API model. This example has no API-key check, so restrict access to trusted devices. If you already use an authenticated OpenAI-compatible gateway, point its Whisper route at the server and keep the gateway URL, model alias and key in Open Pocket.
