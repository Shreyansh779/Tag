import SwiftUI
import MapKit

struct MainView: View {
    @StateObject private var service = TagService()
    @StateObject private var store = MediaStore.shared
    @State private var region = MKCoordinateRegion(
        center: CLLocationCoordinate2D(latitude: 20.59, longitude: 78.96),
        span: MKCoordinateSpan(latitudeDelta: 5, longitudeDelta: 5)
    )
    @State private var showCamera = "r"
    @State private var showLibrary = false

    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                Map(coordinateRegion: $region, annotationItems: annotations) { item in
                    MapAnnotation(coordinate: item.coord) {
                        VStack(spacing: 2) {
                            Image(systemName: "car.fill")
                                .font(.title2)
                                .foregroundColor(.red)
                                .shadow(radius: 2)
                            if !service.batteryText.isEmpty {
                                Text("🔋\(service.batteryText)")
                                    .font(.caption2)
                                    .padding(2)
                                    .background(.ultraThinMaterial, in: Capsule())
                            }
                        }
                    }
                }

                if service.isLoading || !service.statusText.isEmpty || !service.errorText.isEmpty {
                    HStack(spacing: 8) {
                        if service.isLoading { ProgressView().controlSize(.small) }
                        Text(service.errorText.isEmpty ? service.statusText : service.errorText)
                            .font(.footnote)
                            .foregroundColor(service.errorText.isEmpty ? .secondary : .red)
                        Spacer()
                    }
                    .padding(.horizontal).padding(.vertical, 8)
                    .background(.regularMaterial)
                }

                HStack(spacing: 0) {
                    ActionBtn(icon: "location.fill", label: "Locate", color: .blue) {
                        service.requestLocation()
                    }
                    ActionBtn(icon: "camera.fill", label: "Photo", color: .green) {
                        service.requestPhoto(showCamera)
                    }
                    .contextMenu {
                        Button("Rear camera") { showCamera = "r"; service.requestPhoto("r") }
                        Button("Front camera") { showCamera = "f"; service.requestPhoto("f") }
                    }
                    ActionBtn(icon: "mic.fill", label: "Audio", color: .orange) {
                        service.requestAudio()
                    }
                    ActionBtn(icon: "video.fill", label: "Video", color: .purple) {
                        service.requestVideo()
                    }
                    ActionBtn(icon: "bell.fill", label: "Ring", color: .red) {
                        service.requestRing()
                    }
                }
                .padding(.vertical, 8)
                .background(.regularMaterial)
            }
            .navigationTitle("Tag")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarLeading) {
                    Button { showLibrary = true } label: {
                        Image(systemName: "photo.stack")
                    }
                }
                ToolbarItem(placement: .topBarTrailing) {
                    Button { service.requestStatus() } label: {
                        Image(systemName: "info.circle")
                    }
                }
            }
            .onChange(of: service.carLocation?.latitude) { _ in
                if let loc = service.carLocation {
                    withAnimation {
                        region = MKCoordinateRegion(
                            center: loc,
                            span: MKCoordinateSpan(latitudeDelta: 0.005, longitudeDelta: 0.005))
                    }
                }
            }
            .sheet(item: $service.lastMedia) { MediaPlayerView(item: $0) }
            .sheet(isPresented: $showLibrary) { LibraryView(store: store) }
        }
    }

    var annotations: [CarPin] {
        guard let loc = service.carLocation else { return [] }
        return [CarPin(coord: loc)]
    }
}

struct CarPin: Identifiable {
    let id = UUID()
    let coord: CLLocationCoordinate2D
}

struct ActionBtn: View {
    let icon: String
    let label: String
    let color: Color
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            VStack(spacing: 4) {
                Image(systemName: icon).font(.title3)
                Text(label).font(.caption2)
            }
            .foregroundColor(color)
            .frame(maxWidth: .infinity)
        }
    }
}
