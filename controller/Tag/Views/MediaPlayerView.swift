import SwiftUI
import AVKit

struct MediaPlayerView: View {
    let item: MediaItem
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            Group {
                switch item.kind {
                case .photo:
                    if let data = try? Data(contentsOf: item.url),
                       let img = UIImage(data: data) {
                        Image(uiImage: img).resizable().aspectRatio(contentMode: .fit)
                    } else {
                        Text("Can't read image").foregroundColor(.secondary)
                    }
                case .audio:
                    AudioPlayerView(url: item.url)
                case .video:
                    VideoPlayer(player: AVPlayer(url: item.url))
                }
            }
            .navigationTitle(item.kind.label)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarLeading) {
                    ShareLink(item: item.url)
                }
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Done") { dismiss() }
                }
            }
        }
    }
}

private struct AudioPlayerView: View {
    let url: URL
    @State private var player: AVAudioPlayer?
    @State private var playing = false
    @State private var progress: Double = 0
    @State private var timer: Timer?

    var body: some View {
        VStack(spacing: 24) {
            Image(systemName: "waveform.circle.fill")
                .font(.system(size: 120))
                .foregroundColor(.orange)
            if let p = player {
                Slider(value: $progress, in: 0...max(p.duration, 0.01)) { editing in
                    if !editing { p.currentTime = progress }
                }
                HStack {
                    Text(fmt(progress)).monospacedDigit()
                    Spacer()
                    Text(fmt(p.duration)).monospacedDigit()
                }.font(.caption).foregroundColor(.secondary)
            }
            Button {
                toggle()
            } label: {
                Image(systemName: playing ? "pause.circle.fill" : "play.circle.fill")
                    .font(.system(size: 72))
            }
        }
        .padding()
        .onAppear(perform: load)
        .onDisappear { player?.stop(); timer?.invalidate() }
    }

    private func load() {
        do {
            try AVAudioSession.sharedInstance().setCategory(.playback)
            try AVAudioSession.sharedInstance().setActive(true)
            player = try AVAudioPlayer(contentsOf: url)
            player?.prepareToPlay()
            toggle()  // auto-play on open
        } catch {
            // leave player nil; UI shows no slider
        }
    }

    private func toggle() {
        guard let p = player else { return }
        if p.isPlaying {
            p.pause(); playing = false; timer?.invalidate()
        } else {
            p.play(); playing = true
            timer = Timer.scheduledTimer(withTimeInterval: 0.2, repeats: true) { _ in
                progress = p.currentTime
                if !p.isPlaying { playing = false; timer?.invalidate() }
            }
        }
    }

    private func fmt(_ s: TimeInterval) -> String {
        let m = Int(s) / 60, r = Int(s) % 60
        return String(format: "%d:%02d", m, r)
    }
}
