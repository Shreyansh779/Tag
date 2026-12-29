import Foundation

enum MediaKind: String, Codable {
    case photo, audio, video
    var ext: String {
        switch self { case .photo: "jpg"; case .audio: "ogg"; case .video: "mp4" }
    }
    var label: String {
        switch self { case .photo: "Photo"; case .audio: "Audio"; case .video: "Video" }
    }
}

struct MediaItem: Identifiable, Hashable {
    let id = UUID()
    let url: URL
    let kind: MediaKind
    let date: Date
}

@MainActor
final class MediaStore: ObservableObject {
    static let shared = MediaStore()
    @Published private(set) var items: [MediaItem] = []
    private let dir: URL

    init() {
        let docs = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0]
        dir = docs.appendingPathComponent("media", isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        reload()
    }

    func reload() {
        let files = (try? FileManager.default.contentsOfDirectory(
            at: dir,
            includingPropertiesForKeys: [.creationDateKey])) ?? []
        items = files.compactMap(item(for:)).sorted { $0.date > $1.date }
    }

    private func item(for url: URL) -> MediaItem? {
        let kind: MediaKind
        switch url.pathExtension.lowercased() {
        case "jpg", "jpeg", "png": kind = .photo
        case "ogg", "mp3", "m4a":  kind = .audio
        case "mp4", "mov":         kind = .video
        default: return nil
        }
        let date = (try? url.resourceValues(forKeys: [.creationDateKey]).creationDate) ?? Date()
        return MediaItem(url: url, kind: kind, date: date)
    }

    private static let nameFmt: DateFormatter = {
        let f = DateFormatter()
        f.dateFormat = "yyyyMMdd-HHmmss"
        return f
    }()

    @discardableResult
    func save(data: Data, kind: MediaKind, date: Date = Date()) -> MediaItem? {
        let name = "\(kind.rawValue)_\(Self.nameFmt.string(from: date)).\(kind.ext)"
        let url = dir.appendingPathComponent(name)
        do {
            try data.write(to: url)
            try FileManager.default.setAttributes([.creationDate: date], ofItemAtPath: url.path)
        } catch { return nil }
        let item = MediaItem(url: url, kind: kind, date: date)
        items.insert(item, at: 0)
        return item
    }

    func delete(_ item: MediaItem) {
        try? FileManager.default.removeItem(at: item.url)
        items.removeAll { $0.id == item.id }
    }

    func grouped() -> [(date: Date, items: [MediaItem])] {
        let cal = Calendar.current
        let groups = Dictionary(grouping: items) { cal.startOfDay(for: $0.date) }
        return groups.map { (date: $0.key, items: $0.value.sorted { $0.date > $1.date }) }
            .sorted { $0.date > $1.date }
    }
}
