import AVFoundation

@main
enum DecoderTest {
    static func main() throws {
        // Test with the MP3 included in the pinned whisper.cpp archive, never user audio.
        let url = URL(fileURLWithPath: CommandLine.arguments[1])
        let sample = try AudioReader.validate(url)
        precondition(sample == kAudioFormatMPEGLayer3)
        var counts = [Int32]()
        let text = try AudioReader(url).sections(capacity: 16000) { _, frames in
            counts.append(frames)
            return String(counts.count)
        }
        precondition(counts.count > 5 && counts.allSatisfy { $0 > 0 })
        precondition(text == (1...counts.count).map { String($0) }.joined(separator: "\n\n"))
        var total = 0
        _ = try AudioReader(url).sections() { _, frames in
            total += Int(frames)
            return "speech"
        }
        precondition(total == Int(counts.reduce(0, +)))
        do {
            _ = try AudioReader(url).sections() { _, _ in "" }
            fatalError("An empty transcript should require attention")
        } catch is Problem {}
        print("AudioToolbox MP3 checks passed")
    }
}
