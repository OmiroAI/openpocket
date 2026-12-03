package ai.omiro.openpocket.core;

/** Providers receive mono, 16 kHz PCM in bounded, ordered chunks. */
public interface Transcriber extends AutoCloseable {
    String transcribe(float[] samples, int length) throws Exception;
    default void close() {}
}
