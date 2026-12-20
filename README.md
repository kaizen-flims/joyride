# <img src="docs/icon.svg" width="40" height="40" align="absmiddle" alt=""> Joyride

An experimental port of OpenAI's Skydive to Android. **[Install Here](https://github.com/fundotinc/joyride/releases/latest)**

Joyride requires access to OpenAI’s Skydive, which is currently available to **ChatGPT Pro** users in supported regions outside the EU, Switzerland and the UK. See the [OpenAI announcement](https://openai.com/index/meet-skydive/) for full eligibility criteria.

You’ll also need an ARM64 phone running **Android 13 or later**.

[![Discord](https://img.shields.io/discord/1544483755685585028?label=Discord&logo=discord&logoColor=white&color=5865F2)](https://discord.gg/qYBbGmwBhr)

https://github.com/user-attachments/assets/b813320c-8d24-4f45-96f4-c1636f3f0c61

[Install the latest APK](https://github.com/fundotinc/joyride/releases/latest)

## How to use

1. Unpack the Joyride package.
2. Sign in with ChatGPT.
3. Tap **Enable app access**, then turn on [**Joyride Controls**](docs/controls.jpg) in Android’s Accessibility settings.
4. Tap **Start**.

On Samsung Galaxy, go to **Accessibility → Installed apps → Joyride Controls** and turn on the top switch.

### Spoken replies

The first time you reach Home, choose a reply voice or tap **Skip for now**. Reopen **••• → Reply voice** before starting a session to change it. ChatGPT handles the task. The optional speech feature reads Joy’s banner replies aloud using an AI-generated voice.

- **OpenAI** — Enter your own OpenAI API key, choose a voice and tap **Enable**. **Preview voice** sends a sample. Each preview and spoken reply uses separately billed API credits. A ChatGPT subscription does not include these requests by default.
- **Offline** — Tap **Choose an offline voice**, then tap an installed Android voice to preview it. Choose **OK** to save or select **Off** for silent replies. Saving an offline choice removes the OpenAI key.

The OpenAI option sends the current banner text, which may contain private information, with fixed narration instructions to OpenAI’s audio model. It sends no screen frames, microphone data, chat history or controls through the speech request. Audio plays only if its returned transcript matches the banner after whitespace normalization. If speech fails, the banner remains available. Use headphones to keep playback out of the microphone.

Joyride encrypts the personal key using Android Keystore. Leave the key blank to keep a saved key, enter a replacement to change it, or choose **Remove key**. Signing out or switching accounts also clears the saved key. Removing it from Joyride does not revoke it at OpenAI.

### Shortcuts

To launch from Quick Settings, open the **•••** menu, choose **Add to Quick Settings**, and confirm. Tap the Joyride tile to start a session. When it shows **Active**, tap it again to stop sharing.

To add a home screen widget, open the **•••** menu and choose [**Add Widget to Home**](docs/widget.png). Tap Joy in the widget to start a session. The widget stays empty until the session ends and Joy returns.

During a session, Joyride shares your screen and microphone audio with OpenAI. Return to Joyride and tap **Stop** to end sharing. Sessions end automatically after 10 minutes.

## Develop

Use JDK 21, Android SDK 37, Build Tools 37.0.0 or 36.0.0, and Node 24+. Set `JAVA_HOME` and `ANDROID_HOME`.

For a debug build, run `./gradlew assembleDebug` and install `app/build/outputs/apk/debug/app-debug.apk`.
Look for **Joyride Dev** and **Joyride Controls (Dev)** when testing alongside the release app.

```sh
./gradlew testDebugUnitTest lintRelease
node --test tests/*.test.mjs
./gradlew connectedDebugAndroidTest  # Set ANDROID_SERIAL first
```

The [device benchmark](docs/benchmark.md) runs locally without a ChatGPT account.

## Release

Bump `versionCode` and `versionName` in `app/build.gradle.kts`. Point `SKYDROID_KEY_DIR` (default `~/.local/share/skydroid`) at the original `release.p12` (alias `skydroid`) and its one-line `password` file.

Run `./scripts/release.sh` to test, sign, and verify. Attach `joyride.apk` and `joyride.apk.sha256` from `app/build/outputs/apk/release/` to a private GitHub Release.

---

[MIT License](LICENSE). Made by [fun.inc](https://fun.inc/). Not affiliated with OpenAI.
