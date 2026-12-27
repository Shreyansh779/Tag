# Tag

DIY car tracker: leave an old Android phone in your car, control it from your iPhone.

## Architecture

```
iPhone (Controller)  ←→  Telegram Bot API  ←→  Android (Tracker in car)
      ↕                                              ↕
   Nice UI                                     GPS, Camera, Mic
```

**Communication** uses a single Telegram bot's profile fields as a lightweight data channel:
- Commands: `setMyShortDescription` / `getMyShortDescription`
- Responses: `setMyDescription` / `getMyDescription`
- Media: uploaded to Telegram, file_id passed in description

## Features

| Command | What it does |
|---------|-------------|
| **Locate** | GPS coordinates + Google Maps link |
| **Photo** | Rear or front camera snapshot |
| **Audio** | Record N seconds from microphone |
| **Video** | Record N seconds of video |
| **Ring** | Max volume alarm for 30 seconds |
| **Status** | Battery level, uptime |

**Auto behaviors:**
- Sends last known location on shutdown
- Auto-starts on boot
- Hidden launcher icon after activation

## Setup

### 1. Telegram Bot (already done if you have the token)
1. Open Telegram → search `@BotFather` → `/newbot`
2. Copy the bot token
3. Search `@userinfobot` → get your chat ID
4. Update `tracker/.../Config.java` and `controller/.../Config.swift`

### 2. Tracker (Android — burner phone)
1. Install the APK (download from GitHub Actions or build locally)
2. Open "System Service" → grant all permissions
3. Tap "Activate & Hide"
4. Leave phone plugged in in the car

**To reopen the hidden app:** Settings → Apps → System Service → Open

### 3. Controller (iOS — your iPhone)
Download the unsigned IPA from GitHub Actions, then sideload with:
- **AltStore** (free, re-sign every 7 days)
- **Sideloadly** (free, re-sign every 7 days)
- **Apple Developer account** ($99/yr) for permanent signing

## Building Locally

### Android APK
```bash
cd tracker
gradle wrapper --gradle-version 8.7
./gradlew assembleDebug
# APK at app/build/outputs/apk/debug/app-debug.apk
```

### iOS (requires Mac with Xcode)
```bash
cd controller
brew install xcodegen
xcodegen generate
open Tag.xcodeproj
# Build from Xcode
```

## Privacy

- Bot token and chat ID are hardcoded (repo is private)
- All data goes through Telegram's servers (encrypted in transit)
- Telegram stores uploaded media indefinitely
- No third-party analytics or tracking
