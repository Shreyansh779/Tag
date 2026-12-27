import SwiftUI

struct PhotoView: View {
    let image: UIImage?
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            Group {
                if let img = image {
                    Image(uiImage: img)
                        .resizable()
                        .aspectRatio(contentMode: .fit)
                } else {
                    Text("No photo")
                        .foregroundColor(.secondary)
                }
            }
            .navigationTitle("Photo")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Done") { dismiss() }
                }
                if let img = image {
                    ToolbarItem(placement: .topBarLeading) {
                        ShareLink(item: Image(uiImage: img),
                                  preview: SharePreview("Car photo"))
                    }
                }
            }
        }
    }
}
