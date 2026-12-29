import Foundation
import CoreLocation
import SwiftUI

@MainActor
class TagService: ObservableObject {
    @Published var carLocation: CLLocationCoordinate2D?
    @Published var lastMedia: MediaItem?
    @Published var isLoading = false
    @Published var statusText = ""
    @Published var errorText = ""
    @Published var batteryText = ""

    private let store = MediaStore.shared

    func requestLocation() { sendCommand("loc", timeoutSec: 20) }
    func requestPhoto(_ cam: String = "r") { sendCommand("pic|\(cam)", timeoutSec: 30) }
    func requestAudio(_ secs: Int = 10) { sendCommand("aud|\(secs)", timeoutSec: secs + 20) }
    func requestVideo(_ secs: Int = 10) { sendCommand("vid|\(secs)", timeoutSec: secs + 25) }
    func requestRing() { sendCommand("ring", timeoutSec: 15) }
    func requestStatus() { sendCommand("sts", timeoutSec: 15) }

    private func sendCommand(_ cmd: String, timeoutSec: Int) {
        guard !isLoading else { return }
        isLoading = true
        errorText = ""
        statusText = "Sending..."

        let ts = Int(Date().timeIntervalSince1970 * 1000)
        let full = "\(cmd)|\(ts)"

        Task {
            defer { isLoading = false }
            do {
                try await apiPost("setMyShortDescription", body: ["short_description": full])
                statusText = "Waiting for tracker..."

                let iterations = max(1, timeoutSec / 2)
                for _ in 0..<iterations {
                    try await Task.sleep(for: .seconds(2))
                    let desc = try await getDesc()
                    if !desc.isEmpty, desc.contains("|") {
                        let parts = desc.components(separatedBy: "|")
                        if let respTs = Int(parts.last ?? ""), respTs == ts {
                            await processResponse(parts)
                            return
                        }
                    }
                }
                errorText = "Timeout — tracker may be offline"
            } catch {
                errorText = error.localizedDescription
            }
        }
    }

    private func processResponse(_ parts: [String]) async {
        let type = parts[0]
        switch type {
        case "LOC":
            // LOC | lat | lon | bat | [off | fixAgeMs]   (last two only when location is off on phone)
            guard parts.count >= 3,
                  let lat = Double(parts[1]),
                  let lon = Double(parts[2]) else {
                errorText = "Bad location data"; return
            }
            carLocation = CLLocationCoordinate2D(latitude: lat, longitude: lon)
            if parts.count >= 4 { batteryText = "\(parts[3])%" }
            if parts.count >= 6, parts[4] == "off", let fixMs = Double(parts[5]) {
                let ageMin = Int((Date().timeIntervalSince1970 - fixMs / 1000) / 60)
                errorText = "Location is OFF on phone — last known fix \(ageMin) min ago"
            } else {
                statusText = "Location updated"
            }

        case "PIC", "AUD", "VID":
            // Format: TYPE | fileId | messageId | ts   (or TYPE | fileId | ts on old tracker)
            guard parts.count >= 3 else { return }
            let kind: MediaKind = type == "PIC" ? .photo : (type == "AUD" ? .audio : .video)
            let fileId = parts[1]
            let msgId: Int? = parts.count >= 4 ? Int(parts[2]) : nil
            statusText = "Downloading \(kind.label.lowercased())..."
            if let data = await downloadFile(fileId) {
                if let item = store.save(data: data, kind: kind) {
                    lastMedia = item
                    statusText = "\(kind.label) saved"
                }
                if let m = msgId { Task.detached { await Self.deleteBotMessage(m) } }
            }

        case "RING":
            statusText = "Phone is ringing"

        case "STS":
            statusText = parts.dropFirst().dropLast().joined(separator: " • ")

        case "ERR":
            errorText = parts.count >= 2 ? parts[1] : "Unknown error"

        default:
            errorText = "Unknown: \(type)"
        }
    }

    // MARK: - Telegram API helpers

    private func downloadFile(_ fileId: String) async -> Data? {
        do {
            let info = try await apiGet("getFile?file_id=\(fileId)")
            guard let result = info["result"] as? [String: Any],
                  let path = result["file_path"] as? String,
                  let url = URL(string: "\(Config.fileURL)/\(path)") else { return nil }
            let (data, _) = try await URLSession.shared.data(from: url)
            return data
        } catch {
            errorText = "Download failed"
            return nil
        }
    }

    static func deleteBotMessage(_ messageId: Int) async {
        var req = URLRequest(url: URL(string: "\(Config.baseURL)/deleteMessage")!)
        req.httpMethod = "POST"
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.httpBody = try? JSONSerialization.data(withJSONObject: [
            "chat_id": Config.chatId,
            "message_id": messageId,
        ])
        _ = try? await URLSession.shared.data(for: req)
    }

    private func getDesc() async throws -> String {
        let r = try await apiGet("getMyDescription")
        return (r["result"] as? [String: Any])?["description"] as? String ?? ""
    }

    private func apiGet(_ method: String) async throws -> [String: Any] {
        let url = URL(string: "\(Config.baseURL)/\(method)")!
        let (data, _) = try await URLSession.shared.data(from: url)
        return (try JSONSerialization.jsonObject(with: data) as? [String: Any]) ?? [:]
    }

    private func apiPost(_ method: String, body: [String: Any]) async throws {
        var req = URLRequest(url: URL(string: "\(Config.baseURL)/\(method)")!)
        req.httpMethod = "POST"
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.httpBody = try JSONSerialization.data(withJSONObject: body)
        let (_, resp) = try await URLSession.shared.data(for: req)
        if let http = resp as? HTTPURLResponse, !(200..<300).contains(http.statusCode) {
            throw NSError(domain: "Telegram", code: http.statusCode,
                          userInfo: [NSLocalizedDescriptionKey: "HTTP \(http.statusCode) on \(method)"])
        }
    }
}
