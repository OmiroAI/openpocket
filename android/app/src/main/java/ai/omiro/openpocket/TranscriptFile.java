package ai.omiro.openpocket;

final class TranscriptFile {
    static String content(String title, String date, String description, String summary, String transcript) {
        StringBuilder result = new StringBuilder("Title: ").append(title)
            .append("\nRecording date: ").append(date).append('\n');
        if (description != null && !description.isBlank()) result.append("\nDescription:\n").append(description).append('\n');
        if (summary != null && !summary.isBlank()) result.append("\nSummary:\n").append(summary).append('\n');
        return result.append("\nTranscript:\n").append(transcript).toString();
    }

    static String filename(String title, String date) {
        String name = title.isBlank() ? "Recording" : title;
        name = name.substring(0, Math.min(name.length(), 100)).replaceAll("[^\\p{L}\\p{N} ._-]", "_");
        return date + " - " + name + ".txt";
    }
}
