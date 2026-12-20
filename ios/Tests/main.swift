import Foundation

func check(_ condition: @autoclosure () throws -> Bool, line: Int = #line) rethrows {
    if try !condition() { fatalError("Failed at \(line)") }
}
func rejected(_ body: () throws -> Void) {
    do { try body(); fatalError("Unexpected success") } catch {}
}

var list = Inventory()
try check(!list.directory("MCU&DIRS&2025-12"))
rejected { _ = try list.directory("MCU&DIRS_SUM&2") }
try check(list.directory("MCU&DIRS_SUM&001"))
let month = "2025-12"
for _ in 0..<2 { _ = try list.entry("MCU&F&2025-12-01&20251201000102&5", in: month) }
_ = try list.entry("MCU&F&2025-12-01&PH000000000000&0", in: month)
rejected { _ = try list.entry("MCU&LIST&1", in: month) }
try check(list.entry("MCU&LIST&2", in: month))
check(list.items.count == 1)
check(list.items.values.first?.date == ISO8601DateFormatter().date(from: "2025-12-01T00:01:02Z"))
rejected { _ = try list.entry("MCU&F&2025-11&20251101000102&5", in: month) }
rejected { _ = try list.directory("MCU&DIRS&../../") }
rejected { _ = try Transfer("MCU&U&120&1") }
rejected { _ = try Transfer("MCU&U&100000001&0") }
var transfer = try Transfer("MCU&U&4099&0")
let packet = Data(repeating: 7, count: 256)
for _ in 0..<16 { try transfer.append(packet) }
rejected { _ = try transfer.finish() }
try transfer.append(packet)
try transfer.append(Data([1, 2, 3]))
try check(transfer.finish() == Data(repeating: 7, count: 4096) + Data([1, 2, 3]))
var wrong = try Transfer("MCU&U&256")
try wrong.append(packet)
try wrong.append(packet)
rejected { _ = try wrong.finish() }
let text = String(repeating: "Long text 🌍 日本語 ", count: 900)
check(text.summaryInputs.joined() == text)
check(text.summaryInputs.allSatisfy { $0.utf8.count <= 4000 })
let note = Recording(id: UUID(), date: Date(), source: nil, transcript: text, wantsSummary: true)
let restored = try JSONDecoder().decode(Recording.self, from: JSONEncoder().encode(note))
check(restored.pending && restored.wantsSummary && restored.transcript == text)
print("Inventory, transfer, long input and queue checks passed")
