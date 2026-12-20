import AVFoundation
import CryptoKit
import Foundation

enum Model: String, CaseIterable {
    case whisper = "Whisper Base Q5"
    case gemma = "Gemma 3 1B IT"

    var bytes: Int {
        self == .whisper ? 59707625 : 806058240
    }
    var digest: String {
        self == .whisper
        ? "422f1ae452ade6f30a004d7e5c6a43195e4433bc370bf23fac9cc591f01a8898"
        : "8ccc5cd1f1b3602548715ae25a66ed73fd5dc68a210412eea643eb20eb75a135"
    }
    var remote: URL {
        let base = "https://huggingface.co/"
        let path = self == .whisper
        ? "ggerganov/whisper.cpp/resolve/5359861c739e955e79d9a303bcbc70fb988958b1/ggml-base-q5_1.bin"
        : "ggml-org/gemma-3-1b-it-GGUF/resolve/f9c28bcd85737ffc5aef028638d3341d49869c27/gemma-3-1b-it-Q4_K_M.gguf"
        return URL(string: base + path)!
    }
    var local: URL { URL.applicationSupportDirectory.appendingPathComponent(digest) }
    var installed: Bool { (try? local.resourceValues(forKeys: [.fileSizeKey]).fileSize) == bytes }

    func install() async throws {
        let (file, response) = try await URLSession.shared.download(from: remote)
        defer { try? FileManager.default.removeItem(at: file) }
        guard (response as? HTTPURLResponse)?.statusCode == 200,
              try file.resourceValues(forKeys: [.fileSizeKey]).fileSize == bytes else {
            throw Problem("Download incomplete. Check your connection and available space.")
        }
        let handle = try FileHandle(forReadingFrom: file)
        defer { try? handle.close() }
        var hash = SHA256()
        while let block = try handle.read(upToCount: 1048576) { hash.update(data: block) }
        guard hash.finalize().map({ String(format: "%02x", $0) }).joined() == digest else {
            throw Problem("File verification failed. Download the model again.")
        }
        if FileManager.default.fileExists(atPath: local.path) {
            _ = try FileManager.default.replaceItemAt(local, withItemAt: file)
        } else {
            try FileManager.default.moveItem(at: file, to: local)
        }
    }
}

enum Inference {
    static func transcribe(_ url: URL, gpu: Bool) throws -> String {
        let file = try AudioReader.open(url)
        guard let ctx = op_speech_open(Model.whisper.local.path, gpu ? 1 : 0) else {
            throw Problem("Couldn’t open Whisper. Try CPU mode.")
        }
        defer { op_speech_close(ctx) }
        return try AudioReader.sections(file) { samples, frames in
            guard let result = op_transcribe(ctx, samples, frames) else {
                throw Problem("Couldn’t transcribe this section. Retry in CPU mode.")
            }
            defer { free(result) }
            return String(cString: result)
        }
    }

    static func summarize(_ text: String, gpu: Bool) throws -> String {
        guard let ctx = op_summary_open(Model.gemma.local.path, gpu ? 1 : 0) else {
            throw Problem("Couldn’t open Gemma. Try CPU mode.")
        }
        defer { op_summary_close(ctx) }
        return try text.summaryInputs.map { section -> String in
            try Task.checkCancellation()
            guard let result = op_summarize(ctx, section) else {
                throw Problem("Gemma couldn’t process a section. Retry in CPU mode.")
            }
            defer { free(result) }
            let value = String(cString: result).trimmingCharacters(in: .whitespacesAndNewlines)
            guard !value.isEmpty else { throw Problem("Gemma returned an empty summary.") }
            return value
        }.joined(separator: "\n\n")
    }
}
