package ai.omiro.openpocket.core;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Format the model's compact transcript only when the entire response is recognized. */
public final class MossTranscript {
    private static final Pattern TURN = Pattern.compile(
        "\\[([0-9]+(?:\\.[0-9]+)?)\\]\\[(S[0-9]+)\\](.*?)\\[([0-9]+(?:\\.[0-9]+)?)\\]", Pattern.DOTALL);

    public static String format(String text, int chunk) {
        return format(text,chunk,30);
    }
    public static String format(String text, int chunk, int chunkSeconds) {
        Matcher matcher = TURN.matcher(text);
        StringBuilder turns = new StringBuilder();
        int end = 0;
        while (matcher.find()) {
            if (!text.substring(end, matcher.start()).isBlank() || matcher.group(3).isBlank()) return text;
            if (turns.length() > 0) turns.append('\n');
            turns.append('[').append(matcher.group(1)).append('–').append(matcher.group(4))
                .append("] ").append(matcher.group(2)).append(": ").append(matcher.group(3).trim());
            end = matcher.end();
        }
        if (turns.length() == 0 || !text.substring(end).isBlank()) return text;
        long seconds = (long) chunk * chunkSeconds;
        return "\n\nChunk " + (chunk + 1) + " (starts at " + (seconds / 60) + ":" +
            String.format(java.util.Locale.ROOT, "%02d", seconds % 60) +
            "; speaker labels and times are local to this chunk)\n" + turns;
    }
    private MossTranscript() {}
}
