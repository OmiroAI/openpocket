import AVFoundation

enum AudioReader {
    static func open(_ url: URL) throws -> AVAudioFile {
        let file = try AVAudioFile(forReading: url)
        guard file.processingFormat.channelCount == 1, file.processingFormat.sampleRate == 16000 else {
            throw Problem("This recording needs mono audio at 16 kHz.")
        }
        return file
    }

    // Compressed file length is an estimate. Drive iteration from the decoder, including short reads.
    static func sections(_ file: AVAudioFile, capacity: AVAudioFrameCount = 16000 * 120,
                         process: (UnsafePointer<Float>, Int32) throws -> String) throws -> String {
        guard let buffer = AVAudioPCMBuffer(pcmFormat: file.processingFormat, frameCapacity: capacity) else {
            throw Problem("Insufficient memory for audio.")
        }
        var parts = [String]()
        while true {
            try Task.checkCancellation()
            buffer.frameLength = 0
            try file.read(into: buffer, frameCount: capacity)
            if buffer.frameLength == 0 { break }
            guard let samples = buffer.floatChannelData?[0] else { throw Problem("Unsupported audio encoding.") }
            let part = try process(samples, Int32(buffer.frameLength))
                .trimmingCharacters(in: .whitespacesAndNewlines)
            if !part.isEmpty { parts.append(part) }
        }
        guard !parts.isEmpty else { throw Problem("Whisper didn’t detect speech.") }
        return parts.joined(separator: "\n\n")
    }

    static func validate(_ url: URL) throws -> AVAudioFile {
        let file = try open(url)
        guard let buffer = AVAudioPCMBuffer(pcmFormat: file.processingFormat, frameCapacity: 1024) else {
            throw Problem("Insufficient memory for audio.")
        }
        try file.read(into: buffer)
        guard buffer.frameLength > 0 else { throw Problem("This recording has no playable audio.") }
        return file
    }
}
