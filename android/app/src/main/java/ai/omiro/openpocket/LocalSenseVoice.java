package ai.omiro.openpocket;

import android.content.Context;
import ai.omiro.openpocket.core.Transcriber;
import com.k2fsa.sherpa.onnx.OfflineRecognizer;
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig;
import java.io.File;
import java.net.URL;
import java.util.Arrays;
import java.util.function.IntConsumer;

final class LocalSenseVoice implements Transcriber {
    static final String ID = "sensevoice-small-int8";
    static final String LABEL = "SenseVoice Small · 228 MiB";
    static final String LANGUAGES = "Supports Mandarin, Cantonese, English, Japanese and Korean. Other languages may be transcribed incorrectly.";
    private static final String BASE = "https://huggingface.co/csukuangfj/sherpa-onnx-sense-voice-zh-en-ja-ko-yue-2024-07-17/resolve/2365baeacb507f821a0c8120fcee3d484dba7a07/";
    private static final long MODEL_BYTES = 239233841L;
    private static final long TOKEN_BYTES = 315894L;
    private static final String TOKENS = ID + "-tokens";
    private final OfflineRecognizer recognizer;

    static boolean installed(Context context) {
        return new File(context.getFilesDir(), ID + ".bin").length() == MODEL_BYTES
            && new File(context.getFilesDir(), TOKENS + ".bin").length() == TOKEN_BYTES;
    }

    static void download(Context context, IntConsumer progress) throws Exception {
        ModelFile.verified(context, TOKENS, new URL(BASE + "tokens.txt"), TOKEN_BYTES,
            "f449eb28dc567533d7fa59be34e2abca8784f771850c78a47fb731a31429a1dc", percent -> {});
        ModelFile.verified(context, ID, new URL(BASE + "model.int8.onnx"), MODEL_BYTES,
            "c71f0ce00bec95b07744e116345e33d8cbbe08cef896382cf907bf4b51a2cd51", progress);
    }

    LocalSenseVoice(Context context, IntConsumer progress) throws Exception {
        download(context, progress);
        var config = new OfflineRecognizerConfig();
        var model = config.getModelConfig();
        model.getSenseVoice().setModel(new File(context.getFilesDir(), ID + ".bin").getPath());
        model.setTokens(new File(context.getFilesDir(), TOKENS + ".bin").getPath());
        model.setNumThreads(2);
        recognizer = new OfflineRecognizer(null, config);
    }

    public String transcribe(float[] samples, int length) {
        var stream = recognizer.createStream();
        try {
            stream.acceptWaveform(length == samples.length ? samples : Arrays.copyOf(samples, length), 16000);
            recognizer.decode(stream);
            return recognizer.getResult(stream).getText().trim();
        } finally {
            stream.release();
        }
    }

    public void close() { recognizer.release(); }
}
