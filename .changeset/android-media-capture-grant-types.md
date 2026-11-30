---
"@phantom/react-native-webview": patch
---

Support every `mediaCapturePermissionGrantType` value on Android, as iOS
already does. `grant` skips the in-app dialog when the app already holds the
Android permission. `grantIfSameHostElsePrompt` and `grantIfSameHostElseDeny`
compare the request origin host with the current page host. `prompt` keeps the
existing dialog, and `deny` keeps its current behavior. Resources that are not
camera or microphone keep their existing handling for every value.
