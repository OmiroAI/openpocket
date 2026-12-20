import Foundation
#if !MOCK_HARDWARE
import AVFoundation
import Combine
#endif

@MainActor
final class Library: NSObject, ObservableObject, AVAudioRecorderDelegate, AVAudioPlayerDelegate {
    @Published var notes = [Recording]()
    @Published var problem: String?
    @Published var capture: Date?
    @Published var current: UUID?
    @Published var downloading: Model?
    @Published var models = Set(Model.allCases.filter { $0.installed })
    @Published var errors = [UUID: String]()
    @Published var starting = false
    @Published var playing: UUID?
    @Published var paused = false
    @Published var foreground = true
    var player: AVAudioPlayer?
    private var recorder: AVAudioRecorder?
    private var task: Task<String, Error>?
    private let root: URL
    private var index: URL { root.appendingPathComponent("recordings.json") }
    private let files = FileManager.default
    private var writable = false

    init(root: URL = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]) {
        self.root = root
        super.init()
        do {
            var folder = root
            try files.createDirectory(at: folder, withIntermediateDirectories: true)
            var values = URLResourceValues()
            values.isExcludedFromBackup = true
            try folder.setResourceValues(values)
            if files.fileExists(atPath: index.path) {
                notes = try JSONDecoder().decode([Recording].self, from: Data(contentsOf: index))
            }
            // A crash may leave a finalized audio file before the index is updated.
            for url in try files.contentsOfDirectory(at: folder, includingPropertiesForKeys: [.creationDateKey])
                where ["caf", "mp3"].contains(url.pathExtension) {
                guard let id = UUID(uuidString: url.deletingPathExtension().lastPathComponent),
                      !notes.contains(where: { $0.id == id }),
                      (try? AudioReader.validate(url)) != nil else { continue }
                let date = try url.resourceValues(forKeys: [.creationDateKey]).creationDate ?? Date()
                notes.append(Recording(id: id, date: date, source: url.pathExtension == "mp3" ? "Recovered" : nil))
            }
            writable = true
            try persist()
        } catch { problem = "Couldn’t open Library. Unlock your phone and check free storage before reopening." }
    }

    private func persist() throws {
        guard writable else { throw Problem("Reopen the app to unlock Library.") }
        notes.sort { $0.date > $1.date }
        try JSONEncoder().encode(notes).write(to: index, options: [.atomic, .completeFileProtectionUnlessOpen])
    }

    func file(_ note: Recording) -> URL { root.appendingPathComponent(note.filename) }

    func install(_ model: Model) async {
        guard downloading == nil else { return }
        downloading = model
        defer { downloading = nil }
        do {
            try await model.install()
            models.insert(model)
            schedule()
        } catch { problem = error.localizedDescription }
    }

    func play(_ note: Recording) {
        player?.stop()
        if playing == note.id { playing = nil; return }
        do {
            try AVAudioSession.sharedInstance().setCategory(.playback)
            player = try AVAudioPlayer(contentsOf: file(note))
            player?.delegate = self
            guard player?.play() == true else { throw Problem("Playback failed.") }
            playing = note.id
        } catch { playing = nil; problem = error.localizedDescription }
    }

    nonisolated func audioPlayerDidFinishPlaying(_ player: AVAudioPlayer, successfully flag: Bool) {
        Task { @MainActor in
            if self.player === player { self.playing = nil }
        }
    }

    func start() async {
        guard writable else { problem = "Reopen the app to unlock Library."; return }
        guard !starting, recorder == nil else { return }
        starting = true
        defer { starting = false }
        player?.stop()
        playing = nil
        let session = AVAudioSession.sharedInstance()
        let allowed = await AVAudioApplication.requestRecordPermission()
        guard allowed else { problem = "Allow microphone access in Settings to record."; return }
        do {
            try session.setCategory(.record)
            try session.setActive(true)
            let note = Recording(id: UUID(), date: Date(), source: nil)
            let audio = try AVAudioRecorder(url: file(note), settings: [
                AVFormatIDKey: kAudioFormatLinearPCM, AVSampleRateKey: 16000,
                AVNumberOfChannelsKey: 1, AVLinearPCMBitDepthKey: 16
            ])
            audio.delegate = self
            audio.isMeteringEnabled = true
            guard audio.record() else { throw Problem("Couldn’t start the microphone.") }
            recorder = audio
            capture = note.date
            paused = false
        } catch {
            try? session.setActive(false)
            problem = error.localizedDescription
        }
    }

    func pauseOrResume() {
        guard let recorder else { return }
        if recorder.isRecording { recorder.pause() }
        else if !recorder.record() { problem = "Couldn’t resume. Save this recording and start another." }
        paused = !recorder.isRecording
    }

    func meter() -> (TimeInterval, Float) {
        recorder?.updateMeters()
        return (recorder?.currentTime ?? 0, recorder?.averagePower(forChannel: 0) ?? -80)
    }

    func finish(discard: Bool = false) {
        guard let recorder, let date = capture else { return }
        recorder.delegate = nil
        recorder.stop()
        self.recorder = nil
        capture = nil
        defer { schedule() }
        try? AVAudioSession.sharedInstance().setActive(false)
        do {
            if discard { try files.removeItem(at: recorder.url); return }
            guard let id = UUID(uuidString: recorder.url.deletingPathExtension().lastPathComponent) else { return }
            _ = try AudioReader.validate(recorder.url)
            try add(Recording(id: id, date: date, source: nil))
        } catch { problem = error.localizedDescription }
    }

    nonisolated func audioRecorderDidFinishRecording(_ recorder: AVAudioRecorder, successfully flag: Bool) {
        Task { @MainActor in
            if self.recorder === recorder {
                self.finish()
                if !flag { self.problem = "Recording interrupted. Check the saved audio." }
            }
        }
    }

    func receive(_ audio: Data, _ item: PocketItem, _ device: UUID) throws {
        let source = device.uuidString + "/" + item.id
        guard !notes.contains(where: { $0.source == source }) else { throw Problem("Already in Library.") }
        let note = Recording(id: UUID(), date: item.date, source: source)
        let url = file(note)
        try audio.write(to: url, options: [.atomic, .completeFileProtectionUnlessOpen])
        do {
            let decoded = try AudioReader.validate(url)
            guard decoded == kAudioFormatMPEGLayer3 else {
                throw Problem("Unexpected Pocket audio format.")
            }
        } catch { try? files.removeItem(at: url); throw error }
        try add(note)
    }

    private func add(_ note: Recording) throws {
        var entry = note
        entry.wantsSummary = UserDefaults.standard.bool(forKey: "summaries")
        notes.append(entry)
        try persist()
        schedule()
    }

    func retry(_ id: UUID) {
        guard let i = notes.firstIndex(where: { $0.id == id }) else { return }
        errors[id] = nil
        notes[i].pending = true
        if notes[i].transcript != nil { notes[i].wantsSummary = true }
        do { try persist(); schedule() } catch { problem = error.localizedDescription }
    }

    func suspend() {
        foreground = false
        task?.cancel()
        op_speech_cancel(1)
        op_summary_cancel(1)
    }

    func schedule() {
        guard writable, foreground, current == nil, capture == nil,
              let note = notes.last(where: { note in
                  note.pending && errors[note.id] == nil &&
                  models.contains(note.transcript == nil ? .whisper : .gemma)
              }) else { return }
        let gpu = !UserDefaults.standard.bool(forKey: "cpu")
        let url = file(note)
        current = note.id
        op_speech_cancel(0)
        op_summary_cancel(0)
        let work = Task.detached(priority: .utility) {
            if let text = note.transcript { return try Inference.summarize(text, gpu: gpu) }
            return try Inference.transcribe(url, gpu: gpu)
        }
        task = work
        Task {
            defer { current = nil; task = nil; schedule() }
            do {
                let result = try await work.value
                guard let i = notes.firstIndex(where: { $0.id == note.id }) else { return }
                if note.transcript == nil {
                    notes[i].transcript = result
                    notes[i].pending = note.wantsSummary
                } else {
                    notes[i].summary = result
                    notes[i].pending = false
                }
                try persist()
            } catch is CancellationError {
                // The persisted request resumes on foreground entry.
            } catch {
                if !work.isCancelled { errors[note.id] = error.localizedDescription }
            }
        }
    }
}
