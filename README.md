# Reco

A personal Android app that **saves incoming messages from your chat notifications** — WhatsApp, SMS (Samsung / Google Messages), Telegram, Instagram, Signal and any other messaging app — so you keep the ones a sender later deletes.

It does this entirely within what Android allows an ordinary app to do — it does **not** root your phone, read WhatsApp's private database, or decrypt WhatsApp backups. Everything it saves stays on your phone; nothing is uploaded anywhere.

---

## What it saves

| Source | What it captures |
| --- | --- |
| **Notifications** | Every incoming message from any chat app, the moment it arrives. Switch apps on or off in **More → Apps to save**. WhatsApp re-posts a chat's notification with the full list of unread messages each time, so **every message in a bundle is saved**, not just the latest. |
| **Deletions** | When a sender deletes a message, WhatsApp replaces the text in the notification but keeps the timestamp. Reco matches it to the copy it already saved, marks it **Deleted by sender**, and can alert you. |
| **Text messages (SMS)** | Every SMS on the phone, read straight from the inbox — including **OTP codes**, which Android 15+ hides from notification readers. The first run imports your whole inbox; new texts are saved the moment they arrive, even if the messaging app later auto-deletes them. The newest code shows at the top of Chats with a Copy button. |
| **Chats on screen** | With **Read open chats** on (Accessibility), Reco reads the chat open on screen in WhatsApp, Telegram, Instagram, Messenger, Signal and Messages — so messages you read inside the app (no notification), your replies, and older messages you scroll up to are saved. If an app's chats don't appear, use **Record app layouts** and **Share recorded layouts** in More so the reader can be tuned to that app. |
| **Edits** | When a WhatsApp sender edits a message, Reco shows the new text and keeps the original. |
| **Media** | Copies of received photos, videos and voice notes from WhatsApp's shared media folder, so a photo deleted "for everyone" stays on your phone. Reco also flags media whose original later disappears. |
| **Chat export import** | You can bring in messages you already read inside WhatsApp (which never create a notification) by importing WhatsApp's own **Export chat** `.txt` file. See below. |

## Honest limits

- It only captures messages that arrive **after** it is installed and running.
- A message arriving while you have that chat open on screen makes **no notification**, so live capture misses it — import the chat export to fill those in.
- It **cannot** recover messages from before it was installed, or messages **you** delete yourself.
- "Deleted by sender" detection currently works for WhatsApp, which replaces the message in its notification. Other apps' messages are saved, but their deletions are not flagged.
- SMS needs **Read text messages** in More. Because Reco is installed from an APK, Android may block it at first: open App info → ⋮ → **Allow restricted settings**, then turn it on again.
- Picture/group texts (MMS) and RCS chats are not in the SMS inbox; Reco saves those from notifications.
- Keep `targetSdk` at 35 or 36: apps targeting Android 17 (API 37) get OTP texts only after a 3-hour delay.
- Other apps keep their message history private, so Reco can only save what reaches a notification or appears on screen. To save an old chat, open it and scroll up through it once.
- It is not affiliated with WhatsApp, Meta or any other app maker.

---

## First-time setup (on the phone)

Open Reco → **More**, and turn on:

1. **Read text messages** — saves every SMS, including OTP codes. (**Contact names** is optional.)
1. **Notification access** — saves WhatsApp and other chat apps.
2. **Show alerts** (Android 13+) — so Reco can notify you when a saved message is deleted.
3. **All files access** — so Reco can keep copies of WhatsApp media.
4. **Run in background** — so Android does not pause Reco and miss messages.

Then leave Reco installed. New messages appear under **Chats**; deletions appear under **Deleted**.

### Importing a chat you already have
In WhatsApp: open a chat → **⋮ → More → Export chat → Without media**. Save or share the `.txt`, then in Reco go to **More → Pick exported chat (.txt)**. Reco merges it into the timeline and skips anything it already has.

---

## Building the APK

### Option A — GitHub Actions (no Android Studio needed)
1. Push this project to a GitHub repo.
2. Open the **Actions** tab → run **Build Reco APK** (or just push to `main`).
3. When it finishes, download the **Reco-release** artifact. Inside is `app-release.apk`.
4. Copy it to your phone and install it (allow "install from unknown sources" when prompted).

The release APK is signed with the standard Android debug key so it installs without any extra signing setup — fine for a personal app, but you would generate a real signing key before any Play Store upload.

### Option B — Android Studio
Open the project, let Gradle sync, then **Build → Build APK(s)**, or run:
```
./gradlew assembleDebug
```
The APK lands in `app/build/outputs/apk/`.

---

## Project layout

```
app/src/main/java/com/haloapps/reco/
├── capture/
│   ├── WhatsAppNotificationListener.kt   reads chat notifications from every messaging app
│   ├── ChatExportImporter.kt             parses WhatsApp "Export chat" .txt files
│   ├── MediaWatcher.kt                   copies WhatsApp media, flags deletions
│   └── Alerts.kt                         "message deleted" notifications
├── data/
│   ├── Entities.kt  RecoDao.kt  RecoDatabase.kt   Room storage
│   └── MessageStore.kt                   one timeline, de-duplicated, deletion flagging
├── ui/                                   Jetpack Compose screens (Chats / Deleted / Media / More)
└── util/                                 text + permission helpers
```

## Tech
Kotlin · Jetpack Compose (Material 3) · Room · Coil · min SDK 26 · target SDK 35
