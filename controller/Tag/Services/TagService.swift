import Foundation
import CoreLocation
import SwiftUI

@MainActor
class TagService: ObservableObject {
    @Published var carLocation: CLLocationCoordinate2D?
    @Published var lastPhoto: UIImage?
    @Published var lastVideoURL: URL?
    @Published var lastAudioURL: URL?
    @Published var isLoading = false
    @Published var statusText = ""
    @Published var errorText = ""
    @Published var batteryText = ""

    func requestLocation() { sendCommand("loc") }
    func requestPhoto(_ cam: String = "r") { sendCommand("pic|\(cam)") }
    func requestAudio(_ secs: Int = 10) { sendCommand("aud|\(secs)") }
    func requestVideo(_ secs: Int = 10) { sendCommand("vid|\(secs)") }
    func requestRing() { sendCommand("ring") }
    func requestStatus() { sendCommand("sts") }

    private func sendCommand(_ cmd: String) {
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

                // Poll for response matching our timestamp
                for _ in 0..<30 {
                    try await Task.sleep(for: .seconds(3))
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
            guard parts.count >= 3,
                  let lat = Double(parts[1]),
                  let lon = Double(parts[2]) else {
                errorText = "Bad location data"
                return
            }
            carLocation = CLLocationCoordinate2D(latitude: lat, longitude: lon)
            statusText = "Location updated"
            if parts.count >= 4 { batteryText = "\(parts[3])%" }

        case "PIC":
            guard parts.count >= 2 else { return }
            statusText = "Downloading photo..."
            if let data = await downloadFile(parts[1]) {
                lastPhoto = UIImage(data: data)
                statusText = "Photo received"
            }

        case "AUD":
            guard parts.count >= 2 else { return }
            statusText = "Downloading audio..."
            if let data = await downloadFile(parts[1]) {
                let url = FileManager.default.temporaryDirectory
                    .appendingPathComponent("aud_\(Int(Date().timeIntervalSince1970)).ogg")
                try? data.write(to: url)
                lastAudioURL = url
                statusText = "Audio saved"
            }

        case "VID":
            guard parts.count >= 2 else { return }
            statusText = "Downloading video..."
            if let data = await downloadFile(parts[1]) {
                let url = FileManager.default.temporaryDirectory
                    .appendingPathComponent("vid_\(Int(Date().timeIntervalSince1970)).mp4")
                try? data.write(to: url)
                lastVideoURL = url
                statusText = "Video saved"
            }

        case "RING":
            statusText = "Phone is ringing! 🔔"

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
