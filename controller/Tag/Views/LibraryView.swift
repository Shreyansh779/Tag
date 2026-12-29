import SwiftUI

struct LibraryView: View {
    @ObservedObject var store: MediaStore
    @Environment(\.dismiss) private var dismiss
    @State private var playing: MediaItem?

    var body: some View {
        NavigationStack {
            Group {
                if store.items.isEmpty {
                    VStack(spacing: 12) {
                        Image(systemName: "photo.on.rectangle")
                            .font(.system(size: 48))
                            .foregroundColor(.secondary)
                        Text("No media yet").font(.headline)
                        Text("Captures from the tracker appear here.")
                            .font(.footnote).foregroundColor(.secondary)
                    }
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                } else {
                    List {
                        ForEach(store.grouped(), id: \.date) { group in
                            Section(dayLabel(group.date)) {
                                ForEach(group.items) { item in
                                    Button { playing = item } label: { row(item) }
                                        .buttonStyle(.plain)
                                }
                                .onDelete { idx in
                                    for i in idx { store.delete(group.items[i]) }
                                }
                            }
                        }
                    }
                }
            }
            .navigationTitle("Library")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) { Button("Done") { dismiss() } }
            }
            .sheet(item: $playing) { MediaPlayerView(item: $0) }
            .onAppear { store.reload() }
        }
    }

    private func row(_ item: MediaItem) -> some View {
        HStack(spacing: 12) {
            Image(systemName: icon(item.kind))
                .font(.title2).frame(width: 36)
                .foregroundColor(color(item.kind))
            VStack(alignment: .leading, spacing: 2) {
                Text(item.kind.label).font(.body)
                Text(item.date, format: .dateTime.hour().minute())
                    .font(.caption).foregroundColor(.secondary)
            }
            Spacer()
            Text(ByteCountFormatter.string(
                fromByteCount: (try? FileManager.default.attributesOfItem(atPath: item.url.path)[.size] as? Int64) ?? 0,
                countStyle: .file))
                .font(.caption).foregroundColor(.secondary).monospacedDigit()
        }
        .contentShape(Rectangle())
    }

    private func icon(_ k: MediaKind) -> String {
        switch k { case .photo: "photo"; case .audio: "waveform"; case .video: "video" }
    }
    private func color(_ k: MediaKind) -> Color {
        switch k { case .photo: .green; case .audio: .orange; case .video: .purple }
    }
    private func dayLabel(_ d: Date) -> String {
        let cal = Calendar.current
        if cal.isDateInToday(d) { return "Today" }
        if cal.isDateInYesterday(d) { return "Yesterday" }
        return d.formatted(.dateTime.weekday(.wide).day().month(.wide).year())
    }
}
