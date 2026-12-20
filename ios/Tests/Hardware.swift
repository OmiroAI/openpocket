// Test-only stand-ins at the iOS framework boundary. No network, radio, microphone or model downloads.
import Foundation

protocol ObservableObject {}
@propertyWrapper struct Published<Value> { var wrappedValue: Value }
protocol AVAudioRecorderDelegate {}
protocol AVAudioPlayerDelegate {}
let AVFormatIDKey = "format", AVSampleRateKey = "rate", AVNumberOfChannelsKey = "channels"
let AVLinearPCMBitDepthKey = "bits", kAudioFormatLinearPCM = 1, kAudioFormatMPEGLayer3 = 2

struct AVAudioSession {
    enum Category { case playback, record }
    static func sharedInstance() -> Self { Self() }
    func setCategory(_ category: Category) throws {}
    func setActive(_ active: Bool) throws {}
}
enum AVAudioApplication {
    static func requestRecordPermission() async -> Bool { true }
}
final class AVAudioPlayer {
    var delegate: AVAudioPlayerDelegate?
    init(contentsOf: URL) throws { _ = try Data(contentsOf: contentsOf) }
    func play() -> Bool { true }
    func stop() {}
}
final class AVAudioRecorder {
    let url: URL
    var delegate: AVAudioRecorderDelegate?
    var isMeteringEnabled = false, isRecording = false
    let currentTime = 3.0
    init(url: URL, settings: [String: Any]) throws {
        self.url = url
        precondition(settings[AVSampleRateKey] as? Int == 16000)
        try Data("fixture".utf8).write(to: url)
    }
    func record() -> Bool { isRecording = true; return true }
    func pause() { isRecording = false }
    func stop() { isRecording = false }
    func updateMeters() {}
    func averagePower(forChannel: Int) -> Float { -12 }
}

enum Model: CaseIterable {
    case whisper, gemma
    var installed: Bool { false }
    func install() async throws {}
}
enum Inference {
    static func transcribe(_ url: URL, gpu: Bool) throws -> String {
        try String(contentsOf: url, encoding: .utf8)
    }
    static func summarize(_ text: String, gpu: Bool) throws -> String {
        if text == "fixture" { throw Problem("Simulated summary error") }
        return "Summary of " + text
    }
}
enum AudioReader {
    static func validate(_ url: URL) throws -> Int {
        guard try !Data(contentsOf: url).isEmpty else { throw Problem("No audio") }
        return kAudioFormatMPEGLayer3
    }
}
func op_speech_cancel(_ value: Int) {}
func op_summary_cancel(_ value: Int) {}

enum Binding {
    static func key(for id: UUID) throws -> String { "test-only" }
}
struct CBUUID: Equatable {
    let string: String
}
let CBAdvertisementDataServiceUUIDsKey = "service", CBAdvertisementDataLocalNameKey = "name"
protocol CBCentralManagerDelegate {}
protocol CBPeripheralDelegate {}
final class CBCentralManager {
    enum State { case poweredOn, resetting, unknown }
    let state: State = .poweredOn
    init(delegate: CBCentralManagerDelegate, queue: DispatchQueue?) {}
    func stopScan() {}
    func scanForPeripherals(withServices: [CBUUID]?) {}
    func connect(_ device: CBPeripheral) {}
    func cancelPeripheralConnection(_ device: CBPeripheral) {}
}
final class CBService {
    let uuid = Pocket.service
    var characteristics: [CBCharacteristic]?
}
final class CBCharacteristic {
    let uuid: CBUUID
    weak var service: CBService?
    var isNotifying = false
    var value: Data?
    init(_ uuid: CBUUID, _ service: CBService) { self.uuid = uuid; self.service = service }
}
final class CBPeripheral: NSObject {
    enum Mode { case withoutResponse }
    let identifier = UUID()
    let name: String? = "PKT"
    var delegate: CBPeripheralDelegate?
    var services: [CBService]?
    var sent = [String]()
    var canSendWriteWithoutResponse = true
    func discoverServices(_ ids: [CBUUID]) {}
    func discoverCharacteristics(_ ids: [CBUUID], for service: CBService) {}
    func setNotifyValue(_ enabled: Bool, for channel: CBCharacteristic) { channel.isNotifying = enabled }
    func maximumWriteValueLength(for mode: Mode) -> Int { 244 }
    func writeValue(_ data: Data, for channel: CBCharacteristic, type: Mode) {
        sent.append(String(decoding: data, as: UTF8.self))
    }
}
