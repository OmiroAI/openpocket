# How to host transcription locally on your computer

Your computer can transcribe recordings while your phone handles capture and playback. Open Pocket sends audio chunks and any spelling hints to your computer over HTTPS, then saves the returned transcript in your phone’s library. This is useful if you want to use your computer’s CPU or keep speech processing on hardware you control. Your computer must be awake and reachable during transcription. Summary and agent settings are separate.

For an ASUS Ascent GX10, follow the [GB10 GPU setup for Whisper](host-whisper-gx10.md).

This walkthrough uses whisper.cpp on macOS or Linux and Tailscale for a private connection from Android. You’ll need Git, CMake, a C++ compiler, curl, and internet access for the initial downloads. A GPU is optional. On macOS, install the Xcode Command Line Tools and CMake. On Ubuntu, the corresponding packages are `git cmake build-essential curl`.

## 1. Start Whisper on your computer

Open a terminal and run these commands. The download is the multilingual Base model. Keep this terminal open while using Open Pocket. [whisper.cpp server documentation](https://github.com/ggml-org/whisper.cpp/tree/v1.9.6/examples/server)

```sh
git clone --depth 1 --branch v1.9.6 https://github.com/ggml-org/whisper.cpp.git
cd whisper.cpp
cmake -S . -B build -DCMAKE_BUILD_TYPE=Release
cmake --build build --config Release --target whisper-server --parallel
sh models/download-ggml-model.sh base
./build/bin/whisper-server -m models/ggml-base.bin -l auto \
  --host 127.0.0.1 --port 8178 --inference-path /v1/audio/transcriptions
```

In a second terminal, change into the same `whisper.cpp` directory. Try the bundled speech sample before connecting your phone.

```sh
curl --fail --show-error http://127.0.0.1:8178/v1/audio/transcriptions \
  -F 'file=@samples/jfk.wav;type=audio/wav' \
  -F 'model=base' -F 'response_format=json'
```

Look for a JSON response with a `text` field containing words from the speech. The server loads the model selected with `-m` when it starts.

## 2. Give your phone a private HTTPS address

Install Tailscale on the computer and phone, sign in to the same private network, and turn on the Android VPN connection. The example server has no API key, so use a personal network or restrict access to trusted devices with your network’s access rules. [Install Tailscale](https://tailscale.com/download) · [Tailscale Serve](https://tailscale.com/docs/reference/tailscale-cli/serve)

In the second terminal, check `tailscale serve status` and choose an unused HTTPS port. This example uses 8443.

```sh
tailscale serve --https=8443 http://127.0.0.1:8178
```

Follow the HTTPS enablement prompt if one appears. Leave Serve running. On the phone, open the exact HTTPS address it prints, including the port. Seeing the Whisper server page confirms the phone can reach your computer. Append `/v1/audio/transcriptions` to that address for the app.

## 3. Connect Open Pocket and record a test

1. During setup, tap **Use a Whisper API**. If you already use the app, open **Settings → Transcription → Add provider → Whisper API**.
2. Set **Provider name** to **My computer** and **Transcription endpoint** to the full HTTPS address from step 2, including `/v1/audio/transcriptions`.
3. Set **API model** to `base`. Leave **API key (optional)** blank for this private setup. Select **Use by default for new recordings** if shown, then tap **Save**.
4. Under **Record → This phone**, record a distinctive sentence and save it. Open the new recording in **Library** and check the transcript against what you said.

If the sample works on the computer but the page won’t open on the phone, check that both devices are connected to Tailscale and that both terminal processes are running. If the page opens but transcription fails, check the endpoint path and port in Settings. After restoring connectivity, open the failed recording and retry. New default providers apply to new recordings, so make a fresh test recording after changing providers.

To stop hosting, press **Ctrl+C** in the Serve and Whisper terminals. You can reuse the downloaded model next time by running just the server and Serve commands.
