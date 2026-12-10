# Stikaí

Android app that makes WhatsApp stickers, still or animated, with or without sound. Everything is converted on the phone.

Based on [Sticker Studio](https://github.com/kishore280/audiosticker-wa) by kishore280 (MIT, see LICENSE).

## Build

Needs JDK 17, Android SDK 36 and NDK, Go 1.26+, python3.

```
engine/build.sh            # builds app/libs/waengine.aar from source (not committed)
./gradlew testDebugUnitTest assembleDebug
```

Sending stickers with sound uses a linked-device connection (whatsmeow). It is not an official WhatsApp API
and WhatsApp can limit or ban the account. Silent sticker packs use the official API.
