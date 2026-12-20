import Foundation

@main
struct Flows {
    @MainActor static func main() async throws {
        let root = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer { try? FileManager.default.removeItem(at: root) }
        let library = Library(root: root)
        await library.start()
        precondition(library.capture != nil)
        library.pauseOrResume()
        precondition(library.paused)
        library.pauseOrResume()
        library.finish()
        precondition(library.notes.count == 1 && library.notes[0].pending)
        let phone = library.notes[0]
        library.play(phone)
        precondition(library.playing == phone.id)
        await library.start()
        library.finish(discard: true)
        precondition(library.notes.count == 1 && library.playing == nil)

        // Open the same on-disk Library with a new instance, as after an in-place install.
        let restored = Library(root: root)
        precondition(restored.notes.first?.id == phone.id)
        await restored.install(.whisper)
        try await waitForQueue(restored)
        precondition(restored.notes[0].transcript == "fixture")
        await restored.install(.gemma)
        restored.retry(phone.id)
        try await waitForQueue(restored)
        precondition(restored.errors[phone.id] != nil && restored.notes[0].transcript == "fixture")

        let pocket = Pocket()
        pocket.save = restored.receive
        let manager = CBCentralManager(delegate: pocket, queue: nil)
        let device = CBPeripheral()
        let service = CBService()
        let control = CBCharacteristic(Pocket.control, service)
        let audio = CBCharacteristic(Pocket.audio, service)
        service.characteristics = [control, audio]
        device.services = [service]
        func notify(_ value: String, _ channel: CBCharacteristic = control) {
            channel.value = Data(value.utf8)
            pocket.peripheral(device, didUpdateValueFor: channel, error: nil)
        }
        func connect() {
            pocket.scan()
            pocket.centralManagerDidUpdateState(manager)
            pocket.centralManager(manager, didDiscover: device, advertisementData: [:], rssi: -50)
            precondition(pocket.devices.count == 1)
            pocket.connect(device)
            pocket.centralManager(manager, didConnect: device)
            pocket.peripheral(device, didDiscoverServices: nil)
            pocket.peripheral(device, didDiscoverCharacteristicsFor: service, error: nil)
            pocket.peripheral(device, didUpdateNotificationStateFor: audio, error: nil)
            precondition(device.sent.last == "APP&SK&test-only")
        }
        connect()
        notify("MCU&SK&ERR")
        precondition(!pocket.active && pocket.items.isEmpty)
        for interrupt in [true, false] {
            connect()
            notify("MCU&SK&OK")
            precondition(device.sent.last?.hasPrefix("APP&T&") == true)
            notify("MCU&T&OK")
            notify("MCU&STE&0")
            notify("MCU&DIRS&2025-01")
            notify("MCU&DIRS_SUM&1")
            let entry = "MCU&F&2025-01-02&20250102030405&1"
            notify(entry)
            notify("MCU&LIST&1")
            precondition(pocket.items.count == 1)
            pocket.download(pocket.items[0])
            notify(entry)
            notify("MCU&LIST&1")
            precondition(device.sent.last == "APP&U&2025-01-02&20250102030405&0")
            notify("MCU&U&6&0")
            notify("abc", audio)
            if interrupt {
                pocket.centralManager(manager, didDisconnectPeripheral: device, error: nil)
                precondition(!pocket.active && restored.notes.count == 1)
            } else {
                notify("def", audio)
                pocket.timeout()
            }
        }
        try await waitForQueue(restored)
        precondition(restored.notes.count == 2)
        let imported = restored.notes[1]
        precondition(imported.transcript == "abcdef")
        restored.retry(imported.id)
        try await waitForQueue(restored)
        let updated = Library(root: root)
        precondition(updated.notes[1].summary == "Summary of abcdef")
        precondition(updated.notes[0].transcript == "fixture")
        precondition(!device.sent.contains { $0.hasPrefix("APP&D&") })
        print("Mock capture, persistence, pairing, transfer interruption, retry and inference checks passed")
    }

    @MainActor static func waitForQueue(_ library: Library) async throws {
        for _ in 0..<200 {
            if library.current == nil { return }
            try await Task.sleep(nanoseconds: 10_000_000)
        }
        fatalError("Queue stalled")
    }
}
