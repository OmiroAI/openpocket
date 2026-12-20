import AVFoundation
import AudioToolbox

final class AudioReader {
    private let file: ExtAudioFileRef
    private let format: AVAudioFormat
    let encoding: AudioFormatID

    private static func requireSuccess(_ result: OSStatus) throws {
        guard result == noErr else { throw Problem("Audio decoding failed (\(result)). Check the recording and retry.") }
    }

    init(_ url: URL) throws {
        var handle: ExtAudioFileRef?
        try Self.requireSuccess(ExtAudioFileOpenURL(url as CFURL, &handle))
        guard let handle else { throw Problem("Couldn’t open the recording.") }
        do {
            var source = AudioStreamBasicDescription()
            var size = UInt32(MemoryLayout<AudioStreamBasicDescription>.size)
            try Self.requireSuccess(ExtAudioFileGetProperty(handle, kExtAudioFileProperty_FileDataFormat, &size, &source))
            guard source.mChannelsPerFrame == 1, source.mSampleRate == 16000,
                  let target = AVAudioFormat(standardFormatWithSampleRate: 16000, channels: 1) else {
                throw Problem("This recording needs mono audio at 16 kHz.")
            }
            try Self.requireSuccess(ExtAudioFileSetProperty(handle, kExtAudioFileProperty_ClientDataFormat,
                                                           size, target.streamDescription))
            encoding = source.mFormatID
            format = target
            file = handle
        } catch {
            ExtAudioFileDispose(handle)
            throw error
        }
    }

    deinit { ExtAudioFileDispose(file) }

    private func buffer(_ capacity: UInt32) throws -> AVAudioPCMBuffer {
        guard let buffer = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: capacity) else {
            throw Problem("Insufficient memory for audio.")
        }
        return buffer
    }

    private func read(_ buffer: AVAudioPCMBuffer) throws -> UInt32 {
        var count = buffer.frameCapacity
        buffer.frameLength = count
        try Self.requireSuccess(ExtAudioFileRead(file, &count, buffer.mutableAudioBufferList))
        buffer.frameLength = count
        return count
    }

    // Compressed length is an estimate. Only a successful zero-frame read means EOF.
    func sections(capacity: UInt32 = 16000 * 120,
                  process: (UnsafePointer<Float>, Int32) throws -> String) throws -> String {
        let block = try buffer(capacity)
        var parts = [String]()
        while true {
            try Task.checkCancellation()
            let count = try read(block)
            if count == 0 { break }
            guard let samples = block.floatChannelData?[0] else { throw Problem("Unsupported audio encoding.") }
            let part = try process(samples, Int32(count)).trimmingCharacters(in: .whitespacesAndNewlines)
            if !part.isEmpty { parts.append(part) }
        }
        guard !parts.isEmpty else { throw Problem("Whisper didn’t detect speech.") }
        return parts.joined(separator: "\n\n")
    }

    static func validate(_ url: URL) throws -> AudioFormatID {
        let reader = try AudioReader(url)
        guard try reader.read(reader.buffer(1024)) > 0 else { throw Problem("This recording has no playable audio.") }
        return reader.encoding
    }
}
