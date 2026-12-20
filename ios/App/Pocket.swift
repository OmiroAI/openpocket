import Foundation
#if !MOCK_HARDWARE
import CoreBluetooth
import Security
import Combine

private enum Binding {
    static func key(for id: UUID) throws -> String {
        var query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: "ai.omiro.openpocket.binding",
            kSecAttrAccount as String: id.uuidString,
            kSecReturnData as String: true
        ]
        var result: CFTypeRef?
        let status = SecItemCopyMatching(query as CFDictionary, &result)
        if status == errSecSuccess, let data = result as? Data, let key = String(data: data, encoding: .utf8),
           key.matches("[a-f0-9]{16}") { return key }
        let error = Problem("Can’t access the pairing key. Unlock your phone and retry.")
        guard status == errSecItemNotFound else { throw error }
        var random = SystemRandomNumberGenerator()
        let key = String(format: "%016llx", random.next() as UInt64)
        query.removeValue(forKey: kSecReturnData as String)
        query[kSecValueData as String] = Data(key.utf8)
        query[kSecAttrAccessible as String] = kSecAttrAccessibleWhenUnlockedThisDeviceOnly
        guard SecItemAdd(query as CFDictionary, nil) == errSecSuccess else { throw error }
        return key
    }
}

#endif

// CoreBluetooth callbacks and UI commands share the main queue. Only one request is outstanding.
final class Pocket: NSObject, ObservableObject, CBCentralManagerDelegate, CBPeripheralDelegate {
    private enum Phase {
        case idle, scanning, connecting, subscribing, key, clock, status, folders, listing(String)
        case selecting(PocketItem), opening(PocketItem), receiving(PocketItem), ready
    }
    static let service = CBUUID(string: "001120a0-2233-4455-6677-889912345678")
    static let control = CBUUID(string: "001120a3-2233-4455-6677-889912345678")
    static let audio = CBUUID(string: "001120a1-2233-4455-6677-889912345678")
    @Published private(set) var status = "Turn on Pocket and keep it nearby."
    @Published private(set) var devices: [CBPeripheral] = []
    @Published private(set) var items: [PocketItem] = []
    @Published private(set) var progress: Double?
    @Published private(set) var active = false
    var save: ((Data, PocketItem, UUID) throws -> Void)?
    private var central: CBCentralManager?
    private var device: CBPeripheral?
    private var channel: CBCharacteristic?
    private var phase = Phase.idle
    private var timer: Timer?
    private var inventory = Inventory()
    private var pending = [String]()
    private var transfer: Transfer?
    private var selection = Inventory()

    func scan() {
        stop()
        active = true
        phase = .scanning
        status = "Looking for Pocket…"
        if let central { centralManagerDidUpdateState(central) }
        else { central = CBCentralManager(delegate: self, queue: nil) }
    }

    func stop(_ reason: String = "Disconnected") {
        timer?.invalidate()
        phase = .idle
        active = false
        central?.stopScan()
        if let device {
            device.delegate = nil
            central?.cancelPeripheralConnection(device)
        }
        device = nil
        channel = nil
        transfer = nil
        progress = nil
        devices = []
        items = []
        status = reason
    }

    private func deadline(_ seconds: TimeInterval = 20) {
        timer?.invalidate()
        timer = Timer.scheduledTimer(withTimeInterval: seconds, repeats: false) { [weak self] _ in
            self?.timeout()
        }
    }

    func timeout() {
        if case .receiving(let item) = self.phase, let transfer = self.transfer,
           transfer.received >= transfer.expected {
            do {
                guard let save = self.save, let device = self.device else { throw Problem("Disconnected") }
                try save(transfer.finish(), item, device.identifier)
                self.stop("Imported. Open Library to transcribe.")
            } catch { self.stop(error.localizedDescription) }
        } else { self.stop("Pocket didn’t respond. Move closer and try again.") }
    }

    func centralManagerDidUpdateState(_ central: CBCentralManager) {
        if central.state == .unknown || central.state == .resetting { return }
        guard central.state == .poweredOn else { stop("Enable Bluetooth and allow access in Settings."); return }
        guard case .scanning = phase else { return }
        // Some recorders advertise their name without the full service UUID.
        // Always discover the expected service and both characteristics before enrollment.
        central.scanForPeripherals(withServices: nil)
        deadline(45)
    }

    func centralManager(_ central: CBCentralManager, didDiscover peripheral: CBPeripheral,
                        advertisementData: [String: Any], rssi RSSI: NSNumber) {
        guard case .scanning = phase, !devices.contains(peripheral) else { return }
        let services = advertisementData[CBAdvertisementDataServiceUUIDsKey] as? [CBUUID] ?? []
        let name = (advertisementData[CBAdvertisementDataLocalNameKey] as? String) ?? peripheral.name ?? ""
        guard services.contains(Self.service) || name.hasPrefix("PKT") ||
              name.localizedCaseInsensitiveContains("Pocket") else { return }
        devices.append(peripheral)
    }

    func connect(_ peripheral: CBPeripheral) {
        guard case .scanning = phase else { return }
        central?.stopScan()
        phase = .connecting
        device = peripheral
        devices = []
        status = "Pairing…"
        peripheral.delegate = self
        central?.connect(peripheral)
        deadline()
    }

    func centralManager(_ central: CBCentralManager, didConnect peripheral: CBPeripheral) {
        if device === peripheral { peripheral.discoverServices([Self.service]) }
    }

    func centralManager(_ central: CBCentralManager, didFailToConnect peripheral: CBPeripheral, error: Error?) {
        if device === peripheral { stop("Connection failed. Move closer and retry.") }
    }

    func centralManager(_ central: CBCentralManager, didDisconnectPeripheral peripheral: CBPeripheral, error: Error?) {
        if device === peripheral { stop("Pocket disconnected. Reconnect to retry.") }
    }

    func peripheral(_ peripheral: CBPeripheral, didDiscoverServices error: Error?) {
        guard peripheral === device else { return }
        guard let service = peripheral.services?.first(where: { $0.uuid == Self.service }) else {
            stop("Pocket service unavailable."); return
        }
        peripheral.discoverCharacteristics([Self.control, Self.audio], for: service)
    }

    func peripheral(_ peripheral: CBPeripheral, didDiscoverCharacteristicsFor service: CBService, error: Error?) {
        guard peripheral === device else { return }
        guard let channels = service.characteristics,
              let control = channels.first(where: { $0.uuid == Self.control }),
              let audio = channels.first(where: { $0.uuid == Self.audio }) else {
            stop("Pocket audio unavailable."); return
        }
        channel = control
        phase = .subscribing
        peripheral.setNotifyValue(true, for: control)
        peripheral.setNotifyValue(true, for: audio)
    }

    func peripheral(_ peripheral: CBPeripheral, didUpdateNotificationStateFor characteristic: CBCharacteristic,
                    error: Error?) {
        guard peripheral === device, case .subscribing = phase else { return }
        guard error == nil else { stop("Couldn’t receive Pocket updates."); return }
        guard characteristic.service?.characteristics?.allSatisfy({ $0.isNotifying }) == true else { return }
        do { send("SK&" + (try Binding.key(for: peripheral.identifier)), .key) }
        catch { stop(error.localizedDescription) }
    }

    private func send(_ command: String, _ next: Phase) {
        let data = Data(("APP&" + command).utf8)
        guard let device, let channel, device.canSendWriteWithoutResponse,
              data.count <= device.maximumWriteValueLength(for: .withoutResponse) else {
            stop("Bluetooth is busy. Reconnect and retry."); return
        }
        phase = next
        device.writeValue(data, for: channel, type: .withoutResponse)
        deadline()
    }

    private func nextFolder() {
        if let folder = pending.popLast() { send("LIST&" + folder, .listing(folder)); return }
        timer?.invalidate()
        phase = .ready
        items = inventory.items.values.sorted { $0.date > $1.date }
        status = items.isEmpty ? "No Pocket recordings found." : "Choose a recording to import."
    }

    func download(_ item: PocketItem) {
        guard case .ready = phase else { return }
        selection = Inventory()
        status = "Preparing transfer…"
        items = []
        send("LIST&" + item.folder, .selecting(item))
    }

    func peripheral(_ peripheral: CBPeripheral, didUpdateValueFor characteristic: CBCharacteristic, error: Error?) {
        guard peripheral === device else { return }
        guard let data = characteristic.value, error == nil else { stop("Transfer interrupted."); return }
        do {
            if characteristic.uuid == Self.audio {
                guard case .receiving = phase else { throw Problem("Unexpected audio. Retry when Pocket is idle.") }
                try transfer?.append(data)
                if let t = transfer {
                    let fraction = min(1, Double(t.received) / Double(t.expected))
                    if fraction - (progress ?? 0) >= 0.01 || fraction == 1 { progress = fraction }
                    deadline(fraction == 1 ? 1 : 15)
                }
            } else if let line = String(data: data, encoding: .utf8) {
                try handle(line.trimmingCharacters(in: .whitespacesAndNewlines.union(.controlCharacters)))
            }
        } catch { stop(error.localizedDescription) }
    }

    private func handle(_ line: String) throws {
        switch phase {
        case .key where line.hasPrefix("MCU&SK"):
            guard line == "MCU&SK&OK" else { stop("Pairing rejected. Check whether Pocket is already paired."); return }
            send("T&" + String(Int(Date().timeIntervalSince1970)), .clock)
        case .clock where line == "MCU&T&OK":
            send("STE", .status)
        case .status where line.hasPrefix("MCU&STE&"):
            guard line == "MCU&STE&0" else { stop("Pocket is busy. Retry when recording ends."); return }
            status = "Reading recordings…"
            inventory = Inventory()
            send("LIST_DIRS", .folders)
        case .folders:
            if try inventory.directory(line) { pending = inventory.folders; nextFolder() }
        case .listing(let folder):
            if try inventory.entry(line, in: folder) { nextFolder() }
        case .selecting(let item):
            if try selection.entry(line, in: item.folder) {
                guard selection.items[item.id] != nil else {
                    stop("That recording is no longer listed. Reconnect to refresh."); return
                }
                send("U&" + item.folder + "&" + item.id + "&0", .opening(item))
            }
        case .opening(let item) where line.hasPrefix("MCU&U&"):
            transfer = try Transfer(line)
            phase = .receiving(item)
            progress = 0
            status = "Importing over Bluetooth…"
        default: break
        }
    }
}
