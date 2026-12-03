package ai.omiro.openpocket;

import android.content.Context;
import java.io.IOException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

final class WhisperModels {
    static final class Variant {
        final String id, label, sha256;
        final URL url;
        final long bytes;

        Variant(JSONObject entry, URL base) throws JSONException, IOException {
            id = entry.getString("id");
            label = entry.getString("label");
            sha256 = entry.getString("sha256");
            bytes = entry.getLong("bytes");
            url = new URL(base, "ggml-" + id + ".bin");
        }

        @Override public String toString() {
            return label + " · " + Math.round(bytes / 1048576.0) + " MiB";
        }
    }

    final List<Variant> variants;
    final String runtime;
    private final String defaultId;

    private WhisperModels(JSONObject catalog) throws JSONException, IOException {
        URL base = new URL(catalog.getString("baseUrl"));
        runtime = catalog.getString("runtime");
        defaultId = catalog.getString("default");
        JSONArray entries = catalog.getJSONArray("variants");
        List<Variant> items = new ArrayList<>();
        for (int i = 0; i < entries.length(); i++) {
            items.add(new Variant(entries.getJSONObject(i), base));
        }
        variants = List.copyOf(items);
        require(defaultId);
    }

    static WhisperModels load(Context context) throws IOException, JSONException {
        try (var input = context.getAssets().open("whisper.json")) {
            return new WhisperModels(new JSONObject(new String(input.readAllBytes(), StandardCharsets.UTF_8)));
        }
    }

    Variant require(String id) throws IOException {
        for (Variant item : variants) if (item.id.equals(id)) return item;
        throw new IOException("Unsupported Whisper model");
    }

    int selection(String savedId) {
        int fallback = 0;
        for (int i = 0; i < variants.size(); i++) {
            String id = variants.get(i).id;
            if (id.equals(savedId)) return i;
            if (id.equals(defaultId)) fallback = i;
        }
        return fallback;
    }
}
