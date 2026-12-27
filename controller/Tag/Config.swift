import Foundation

enum Config {
    static let botToken = "PLACEHOLDER_BOT_TOKEN"
    static let chatId = "PLACEHOLDER_CHAT_ID"
    static let baseURL = "https://api.telegram.org/bot\(botToken)"
    static let fileURL = "https://api.telegram.org/file/bot\(botToken)"
}
