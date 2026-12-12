package ai.omiro.openpocket;

import android.content.Context;
import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;
import androidx.core.content.FileProvider;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

final class RecordingShare {
    static Intent audio(Context app, Recording r) throws IOException {
        File file = new File(r.localPath);
        File root = new File(app.getFilesDir(), "recordings");
        if (!root.getCanonicalFile().equals(file.getCanonicalFile().getParentFile()) || !file.isFile())
            throw new IOException("Audio unavailable");
        boolean phone = r.device.equals("phone");
        return attachment(app, file, title(r) + (phone ? ".m4a" : ".mp3"), phone ? "audio/mp4" : "audio/mpeg");
    }

    static Intent transcript(Context app, Recording r, String text) throws IOException {
        // Leave room in the Binder transaction for the chooser and destination app.
        if (text.length() <= 32000)
            return new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text);
        File directory = new File(app.getCacheDir(), "shared-transcripts");
        Files.createDirectories(directory.toPath());
        File[] old = directory.listFiles();
        if (old != null) for (File f : old)
            if (f.lastModified() < System.currentTimeMillis() - 86400000L) f.delete();
        File file = File.createTempFile("transcript-", ".txt", directory);
        Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8));
        return attachment(app, file, title(r) + ".txt", "text/plain");
    }

    static Intent transcriptFile(Context app, Recording r, String text, String description, String summary) throws IOException {
        String name = r.title.isBlank() ? (r.device.equals("phone") ? "Phone recording" : "Pocket recording") : r.title;
        java.util.Date date = new java.util.Date(r.createdAt);
        String displayDate = java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(date)
            + ", " + android.text.format.DateFormat.getTimeFormat(app).format(date);
        String fileDate = new java.text.SimpleDateFormat("yyyy-MM-dd_HHmmss", java.util.Locale.US).format(date);
        File directory = new File(app.getCacheDir(), "shared-transcripts");
        Files.createDirectories(directory.toPath());
        File[] old = directory.listFiles();
        if (old != null) for (File f : old)
            if (f.lastModified() < System.currentTimeMillis() - 86400000L) f.delete();
        File file = File.createTempFile("transcript-", ".txt", directory);
        String content = TranscriptFile.content(name, displayDate, description, summary, text);
        Files.write(file.toPath(), content.getBytes(StandardCharsets.UTF_8));
        return attachment(app, file, TranscriptFile.filename(name, fileDate), "text/plain");
    }

    private static String title(Recording r) {
        String name = r.title.isBlank() ? "Recording" : r.title;
        return name.substring(0, Math.min(name.length(), 100)).replaceAll("[^\\p{L}\\p{N} ._-]", "_");
    }

    private static Intent attachment(Context app, File file, String name, String type) {
        Uri uri = FileProvider.getUriForFile(app, app.getPackageName() + ".share", file, name);
        Intent intent = new Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        intent.setClipData(ClipData.newRawUri(name, uri));
        return intent;
    }
}
