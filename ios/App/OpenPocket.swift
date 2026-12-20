import SwiftUI
import CoreBluetooth
import AVFoundation

@main
struct OpenPocket: App {
    @StateObject private var library = Library()
    @StateObject private var pocket = Pocket()
    @Environment(\.scenePhase) private var phase

    var body: some Scene {
        WindowGroup {
            TabView {
                RecordView().tabItem { Label("Record", systemImage: "mic") }
                NavigationStack {
                    List { Recordings() }.navigationTitle("Library")
                }.tabItem { Label("Library", systemImage: "books.vertical") }
                SettingsView().tabItem { Label("Settings", systemImage: "gearshape") }
            }
            .tint(.purple)
            .environmentObject(library)
            .environmentObject(pocket)
            .onAppear {
                pocket.save = library.receive
                library.schedule()
            }
            .onChange(of: phase) { _, next in
                if next == .background {
                    library.suspend()
                    if pocket.active { pocket.stop("Import paused. Reconnect to retry.") }
                } else if next == .active {
                    library.foreground = true
                    library.schedule()
                }
            }
            .onReceive(NotificationCenter.default.publisher(for: AVAudioSession.interruptionNotification)) { event in
                if event.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt == AVAudioSession.InterruptionType.began.rawValue {
                    library.finish()
                }
            }
            .alert("Open Pocket", isPresented: Binding(get: { library.problem != nil },
                                                      set: { if !$0 { library.problem = nil } })) {
                Button("OK") { library.problem = nil }
            } message: { Text(library.problem ?? "") }
        }
    }
}

struct RecordView: View {
    @EnvironmentObject var library: Library
    @EnvironmentObject var pocket: Pocket
    @State private var discard = false

    var body: some View {
        NavigationStack {
            List {
                Section("This iPhone") {
                    if library.capture != nil {
                        VStack(spacing: 20) {
                            Meter()
                            HStack(spacing: 24) {
                                Button("Discard", role: .destructive) { discard = true }
                                Button(library.paused ? "Resume" : "Pause") { library.pauseOrResume() }
                                Button("Save") { library.finish() }.buttonStyle(.borderedProminent)
                            }.buttonStyle(.bordered)
                        }.frame(maxWidth: .infinity).padding(.vertical)
                        .confirmationDialog("Discard this recording?", isPresented: $discard) {
                            Button("Discard", role: .destructive) { library.finish(discard: true) }
                        }
                    } else {
                        Button { Task { await library.start() } } label: {
                            Label("Start recording", systemImage: "record.circle").font(.headline)
                                .frame(maxWidth: .infinity).padding(.vertical, 8)
                        }.buttonStyle(.borderedProminent).disabled(library.starting)
                    }
                }
                Section("Pocket") {
                    Text(pocket.status).foregroundStyle(.secondary)
                    if let value = pocket.progress { ProgressView(value: value) }
                    ForEach(pocket.devices, id: \.identifier) { device in
                        Button("Pair with " + (device.name ?? "Pocket")) { pocket.connect(device) }
                    }
                    ForEach(pocket.items) { item in
                        Button { pocket.download(item) } label: {
                            HStack {
                                Text(item.date.formatted(date: .abbreviated, time: .shortened))
                                Spacer()
                                Text(Duration.seconds(item.seconds).formatted(.time(pattern: .minuteSecond)))
                                Image(systemName: "arrow.down.circle")
                            }
                        }
                    }
                    if pocket.active { Button("Disconnect") { pocket.stop() } }
                    else { Button("Find Pocket") { pocket.scan() } }
                }
                if !library.models.contains(.whisper) { Section { ModelRow(model: .whisper) } }
                Section("Recent") { Recordings(limit: 3) }
            }.navigationTitle("Record")
        }
    }
}

struct Meter: View {
    @EnvironmentObject var library: Library
    @State private var samples = Array(repeating: CGFloat(2), count: 36)
    @State private var time: TimeInterval = 0
    var body: some View {
        VStack {
            Text(Duration.seconds(time).formatted(.time(pattern: .minuteSecond)))
                .font(.largeTitle.monospacedDigit())
            HStack(spacing: 3) {
                ForEach(samples.indices, id: \.self) { index in
                    Capsule().fill(.purple).frame(height: samples[index])
                }
            }.frame(height: 54)
        }
        .onReceive(Timer.publish(every: 0.1, on: .main, in: .common).autoconnect()) { _ in
            guard !library.paused else { return }
            let (seconds, power) = library.meter()
            time = seconds
            samples.removeFirst()
            samples.append(max(2, min(54, CGFloat(power + 54))))
        }
    }
}

struct Recordings: View {
    @EnvironmentObject var library: Library
    var limit = Int.max

    var body: some View {
        if library.notes.isEmpty {
            Text("Record on this iPhone or import from Pocket. Your recordings will appear here.")
                .foregroundStyle(.secondary)
        }
        ForEach(Array(library.notes.prefix(limit))) { note in
            NavigationLink { Details(id: note.id) } label: {
                VStack(alignment: .leading, spacing: 6) {
                    Text(note.title).font(.headline)
                    HStack {
                        Image(systemName: note.source == nil ? "iphone" : "cassette")
                        Image(systemName: "doc.text").foregroundStyle(note.transcript == nil ? Color.secondary : .purple)
                        if note.summary != nil { Image(systemName: "sparkles").foregroundStyle(.purple) }
                        if library.errors[note.id] != nil {
                            Label("Retry", systemImage: "exclamationmark.triangle").foregroundStyle(.orange)
                        } else if library.current == note.id {
                            ProgressView().controlSize(.small)
                            Text(note.transcript == nil ? "Transcribing" : "Summarizing")
                        } else if note.pending { Text("Waiting") }
                    }.font(.subheadline).foregroundStyle(.secondary)
                }.padding(.vertical, 4)
            }
        }
    }
}

struct Details: View {
    @EnvironmentObject var library: Library
    let id: UUID
    var body: some View {
        List {
            if let note = library.notes.first(where: { $0.id == id }) {
                Section(note.title) {
                    Button(library.playing == id ? "Stop" : "Play") { library.play(note) }
                        .disabled(library.capture != nil)
                    if let error = library.errors[id] {
                        Text(error)
                        Button("Retry") { library.retry(id) }
                    } else if library.current == id {
                        ProgressView(note.transcript == nil ? "Transcribing" : "Summarizing")
                    } else if note.pending {
                        ModelRow(model: note.transcript == nil ? .whisper : .gemma)
                    }
                }
                if let summary = note.summary {
                    Section("Gemma summary") { Text(summary).textSelection(.enabled) }
                }
                if let text = note.transcript {
                    if note.summary == nil && !library.models.contains(.gemma) {
                        Section("Local excerpt") {
                            Text(String(text.prefix(280)) + (text.count > 280 ? "…" : ""))
                        }
                    }
                    Section("Transcript") {
                        ShareLink(item: text) { Label("Share transcript", systemImage: "square.and.arrow.up") }
                        if note.summary == nil && !note.pending {
                            if library.models.contains(.gemma) {
                                Button("Summarize on this iPhone") { library.retry(id) }
                            } else { ModelRow(model: .gemma) }
                        }
                        Text(text).textSelection(.enabled)
                    }
                }
            }
        }.navigationTitle("Recording").navigationBarTitleDisplayMode(.inline)
    }
}

struct ModelRow: View {
    @EnvironmentObject var library: Library
    let model: Model
    var body: some View {
        if library.models.contains(model) {
            Label(model.rawValue + " · Ready offline", systemImage: "checkmark.circle").foregroundStyle(.purple)
        } else if library.downloading == model {
            ProgressView("Downloading " + model.rawValue)
        } else {
            Button("Download " + model.rawValue + " · " + (model == .whisper ? "57 MiB" : "769 MiB")) {
                Task { await library.install(model) }
            }.disabled(library.downloading != nil)
        }
    }
}

struct SettingsView: View {
    @EnvironmentObject var library: Library
    @AppStorage("cpu") private var cpu = false
    @AppStorage("summaries") private var summaries = false
    var body: some View {
        NavigationStack {
            Form {
                Section("Offline transcription") { ModelRow(model: .whisper) }
                Section("Offline summaries") {
                    Link("Gemma terms of use", destination: URL(string: "https://ai.google.dev/gemma/terms")!)
                    ModelRow(model: .gemma)
                    Toggle("Summarize new recordings", isOn: $summaries)
                        .disabled(!library.models.contains(.gemma))
                }
                Section {
                    Toggle("Use CPU only", isOn: $cpu)
                } footer: {
                    Text("By default Open Pocket requests Metal acceleration. Changes apply to the next task. Keep Open Pocket open while processing. Audio stays on this iPhone.")
                }
                Section("Open source") {
                    ForEach(["whisper.cpp", "llama-cpp", "jsonhpp"], id: \.self) { name in
                        if let url = Bundle.main.url(forResource: name, withExtension: "txt") {
                            NavigationLink(name) {
                                ScrollView { Text((try? String(contentsOf: url, encoding: .utf8)) ?? "").padding() }
                            }
                        }
                    }
                }
            }.navigationTitle("Settings")
        }
    }
}
