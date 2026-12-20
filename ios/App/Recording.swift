import Foundation

struct Problem: LocalizedError {
    let message: String
    init(_ message: String) { self.message = message }
    var errorDescription: String? { message }
}

struct Recording: Identifiable, Codable {
    let id: UUID
    let date: Date
    let source: String?
    var transcript: String?
    var summary: String?
    var wantsSummary = false
    var pending = true
    var title: String { date.formatted(date: .abbreviated, time: .shortened) }
    var filename: String { id.uuidString + (source == nil ? ".caf" : ".mp3") }
}

extension String {
    // Split at character boundaries and keep every section, including the tail.
    var summaryInputs: [String] {
        var result: [String] = []
        var current = ""
        for character in self {
            if current.utf8.count + character.utf8.count > 4000 ||
                (current.utf8.count > 3000 && character.isWhitespace) {
                result.append(current)
                current = ""
            }
            current.append(character)
        }
        if !current.isEmpty { result.append(current) }
        return result
    }

    func matches(_ pattern: String) -> Bool {
        range(of: "^" + pattern + "$", options: .regularExpression) != nil
    }
}

struct PocketItem: Identifiable {
    let folder: String
    let id: String
    let date: Date
    let seconds: Int
}

struct Inventory {
    private(set) var folders: [String] = []
    private(set) var items: [String: PocketItem] = [:]
    private var names: Set<String> = []
    private let incomplete = Problem("Pocket didn’t confirm its full list. Reconnect and try again.")

    mutating func directory(_ line: String) throws -> Bool {
        if line.hasPrefix("MCU&DIRS&") {
            let folder = String(line.dropFirst("MCU&DIRS&".count))
            guard folder.matches("[0-9]{4}-[0-9]{2}(-[0-9]{2})?"), folders.count < 5000 else { throw incomplete }
            if !folders.contains(folder) { folders.append(folder) }
        }
        guard line.hasPrefix("MCU&DIRS_SUM&") else { return false }
        let total = String(line.dropFirst("MCU&DIRS_SUM&".count))
        guard !total.isEmpty, !total.matches("[0-9]+") || Int(total) == folders.count else { throw incomplete }
        return true
    }

    mutating func entry(_ line: String, in requested: String) throws -> Bool {
        if line.hasPrefix("MCU&LIST&") {
            guard Int(line.dropFirst("MCU&LIST&".count)) == names.count else { throw incomplete }
            names.removeAll()
            return true
        }
        guard line.hasPrefix("MCU&F&") else { return false }
        var fields = line.components(separatedBy: "&").dropFirst(2)
        var folder = requested
        if let first = fields.first, first.contains("-") {
            folder = fields.removeFirst()
            guard folder == requested || (requested.count == 7 && folder.matches(requested + "-[0-9]{2}")) else {
                throw incomplete
            }
        }
        guard let name = fields.first, fields.count <= 2, names.count < 50000,
              let seconds = Int(fields.dropFirst().first ?? "0"), seconds >= 0 else { throw incomplete }
        names.insert(name)
        if name.matches("PH[0-9]{12}") { return false }
        guard name.matches("[0-9]{14}") else { throw incomplete }
        let format = DateFormatter()
        format.locale = Locale(identifier: "en_US_POSIX")
        format.timeZone = TimeZone(secondsFromGMT: 0)
        format.dateFormat = "yyyyMMddHHmmss"
        guard let date = format.date(from: name), format.string(from: date) == name else { throw incomplete }
        items[name] = PocketItem(folder: folder, id: name, date: date, seconds: seconds)
        return false
    }
}

// Only remove a repeated packet if the complete wire stream has excess bytes.
struct Transfer {
    let expected: Int
    private var wire = Data()
    private var lengths: [UInt16] = []
    var received: Int { wire.count }

    init(_ reply: String) throws {
        let fields = reply.components(separatedBy: "&")
        guard fields.count == 3 || (fields.count == 4 && fields[3] == "0"),
              fields[0] == "MCU", fields[1] == "U",
              let size = Int(fields[2]), (1...100_000_000).contains(size) else {
            throw Problem("Pocket reported an unsupported file size or offset.")
        }
        expected = size
    }

    mutating func append(_ data: Data) throws {
        guard (1...517).contains(data.count), lengths.count < 6_000_000,
              received + data.count <= expected + expected / 8 + 8192 else {
            throw Problem("Unexpected audio packet. Reconnect and try again.")
        }
        wire.append(data)
        lengths.append(UInt16(data.count))
    }

    func finish() throws -> Data {
        let failure = Problem("Incomplete recording. Reconnect to Pocket and import again.")
        var extra = received - expected
        guard extra >= 0 else { throw failure }
        if extra == 0 { return wire }
        var output = Data(capacity: expected)
        var position = 0
        var previous = 0
        for length in lengths {
            let n = Int(length)
            let packet = wire[position..<(position + n)]
            position += n
            if extra >= n && previous == n && output.count % 4096 == 0 && output.suffix(n) == packet {
                extra -= n
            } else {
                output.append(packet)
                previous = n
            }
        }
        guard extra == 0, output.count == expected else { throw failure }
        return output
    }
}
