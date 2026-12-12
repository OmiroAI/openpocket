package ai.omiro.openpocket;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.res.AssetManager;
import android.widget.ArrayAdapter;
import android.widget.ListView;
import android.widget.Toast;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Read only packaged text. No network, browser or external file permissions. */
final class LicenseDialog {
    record Notice(String title, String asset) {}

    static final List<Notice> NOTICES = List.of(
        new Notice("Software credits", "Attributions.txt"),
        new Notice("Downloaded models and terms", "Models.txt"),
        new Notice("Apache License 2.0 · Android, Muse and others", "PortalMuse-LICENSE.txt"),
        new Notice("Bouncy Castle", "BouncyCastle.txt"),
        new Notice("eSpeak NG · GNU General Public License v3", "GPL-3.0.txt"),
        new Notice("hey-muse", "hey-muse.txt"),
        new Notice("JSON for Modern C++", "jsonhpp.txt"),
        new Notice("llama.cpp", "llama-cpp.txt"),
        new Notice("LLVM and Android NDK notices", "NDK-toolchain.txt"),
        new Notice("ONNX Runtime", "ONNX-Runtime.txt"),
        new Notice("ONNX Runtime third-party notices", "ONNX-ThirdPartyNotices.txt"),
        new Notice("Public Suffix List · Mozilla Public License 2.0", "Public-Suffix-List.txt"),
        new Notice("sherpa-onnx and native dependencies", "sherpa-onnx.txt"),
        new Notice("whisper.cpp", "whisper.cpp.txt")
    );

    static void show(Activity activity) {
        String[] titles = NOTICES.stream().map(Notice::title).toArray(String[]::new);
        new AlertDialog.Builder(activity)
            .setTitle("Open-source licenses")
            .setAdapter(new ArrayAdapter<>(activity, android.R.layout.simple_list_item_1, titles),
                (dialog, index) -> open(activity, NOTICES.get(index)))
            .setNegativeButton("Close", null).show();
    }

    // Keep long upstream notices scrollable without laying out hundreds of pages at once.
    static List<String> read(AssetManager assets, Notice notice) throws IOException {
        List<String> blocks = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                assets.open("licenses/" + notice.asset()), StandardCharsets.UTF_8))) {
            StringBuilder block = new StringBuilder();
            for (String line; (line = reader.readLine()) != null;) {
                block.append(line).append('\n');
                if (block.length() >= 3000 && line.isBlank()) {
                    blocks.add(block.toString());
                    block.setLength(0);
                }
            }
            if (block.length() > 0) blocks.add(block.toString());
        }
        return blocks;
    }

    private static void open(Activity activity, Notice notice) {
        ListView body = new ListView(activity);
        body.setDivider(null);
        int inset = Math.round(12 * activity.getResources().getDisplayMetrics().density);
        body.setPadding(0, inset, 0, inset);
        AlertDialog dialog = new AlertDialog.Builder(activity)
            .setTitle(notice.title()).setView(body)
            .setPositiveButton("Close", null)
            .setNegativeButton("All licenses", (d, w) -> show(activity)).show();
        new Thread(() -> {
            try {
                List<String> blocks = read(activity.getAssets(), notice);
                activity.runOnUiThread(() -> {
                    if (dialog.isShowing()) body.setAdapter(new ArrayAdapter<>(activity,
                        R.layout.license_text, blocks));
                });
            } catch (IOException error) {
                activity.runOnUiThread(() -> {
                    if (!dialog.isShowing()) return;
                    dialog.dismiss();
                    Toast.makeText(activity, "Couldn’t open this license.", Toast.LENGTH_SHORT).show();
                });
            }
        }, "license-reader").start();
    }
}
