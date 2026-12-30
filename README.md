# Boox Sticky Notes (Android / Kotlin)

A lightweight, high-contrast Android application designed specifically for **BOOX e-ink tablets** to capture handwritten customer tasks and export them with a single tap.

## V1 Highlights

- **E-Ink First UI**: Pure `#FFFFFF` / `#000000` monochrome contrast, crisp 2dp borders, disabled activity/list animations, zero ripple ghosting.
- **Sticky Note Grid (`HomeActivity`)**: View saved sticky notes with handwritten thumbnails, extracted `Customer` / `Task` summaries, and delivery status badges (`DRAFT`, `QUEUED`, `SENT`, `FAILED`), plus a prominent **+ NEW STICKY NOTE** button.
- **Structured Handwriting Canvas (`StructuredInkCanvasView`)**:
  - Dynamically rendered from `NoteTemplate` (`Customer`, `Task`, `Details / Notes`).
  - Unbuffered motion dispatch + historical stylus point sampling (240Hz+ Wacom EMR pens).
  - Automatic stylus eraser tail/button support, manual stroke eraser, Undo, Clear, and Stylus-Only palm rejection toggle.
  - Reflection-based BOOX Onyx Pen SDK bridge (`BooxReflectionPenBridge`) with an automatic zero-dependency low-latency Android Canvas fallback (`StandardCanvasPenBridge`).
- **One-Click "Done" Workflow (`NoteProcessingPipeline`)**:
  1. Saves raw vector strokes locally.
  2. Renders the complete structured note canvas to a crisp `1440 × 1920` PNG (`NoteImageRenderer`).
  3. Runs **free, 100% on-device OCR** on each field via **Google ML Kit Digital Ink Recognition** (`MlKitDigitalInkOcrEngine`).
  4. Queues immediate SMTP email delivery via WorkManager (`NoteExportWorker` + `EmailExporter`) with labeled OCR text in the body and the original handwritten PNG attached—automatically retrying once Wi-Fi connects if captured offline.

## Why Google ML Kit Digital Ink Recognition?

Because the canvas records raw stylus vector strokes `(x, y, timestamp)` per field, **Google ML Kit Digital Ink Recognition** is significantly cleaner and more accurate than bitmap OCR engines (such as ML Kit Text Recognition or Tesseract):

- **100% free & on-device**: No API keys, no cloud billing, and no handwritten data leaves your tablet until exported.
- **Works offline**: Download the ~20 MB language pack once in **Settings → Download OCR Model** while on Wi-Fi, then capture notes completely offline.
- **Higher accuracy on handwriting**: Uses stroke order, direction, timing, and each field's `WritingArea` dimensions to disambiguate cursive/messy letters.
- **Swappable**: Implemented behind `NoteOcrEngine` so bitmap OCR or a cloud vision engine could be plugged in later if needed.

## Future-Proofing Architecture (V1 Interfaces Only)

- **Export Providers (`export/NoteExporter.kt`)**:
  - `EmailExporter` implements `NoteExporter` for V1.
  - Adding Notion API export later only requires creating `NotionExporter : NoteExporter` and registering it in `ExporterRegistry`.
- **Template Schema (`model/NoteTemplate.kt`)**:
  - `NoteTemplate` defines an ordered list of `NoteField(id, label, weight, hint, multiline, showRuledLines)`.
  - Canvas layout, PNG rendering, per-field OCR, and email formatting all iterate dynamically over `template.fields`, so adding future templates (e.g., a single-box "Thoughts" note) requires zero refactoring.

## Setup & Build Instructions

1. **Open in Android Studio** (Android Studio 2026.2+ with JDK 17+ and Android SDK 37 installed).
   - Open the `boox-sticky-notes` folder directly. Android Studio will sync Gradle 9.6 and AGP 9.5 automatically.
2. **Install on your BOOX Tablet**:
   - Enable USB Debugging on your BOOX device (Settings → System Settings → Developer Options) or build a debug APK (`Build → Build Bundle(s) / APK(s) → Build APK(s)`) and sideload `app-debug.apk`.
3. **Configure Email & OCR in Settings**:
   - Tap **SETTINGS** on the home screen.
   - Enter your **Recipient Email**, **SMTP Host**, **Port**, **Username**, and **App Password**:
     - *Gmail*: `smtp.gmail.com`, Port `587` (`STARTTLS`), using a [Google App Password](https://myaccount.google.com/apppasswords) (requires 2-Step Verification).
     - *Microsoft 365 / Outlook*: `smtp.office365.com`, Port `587` (`STARTTLS`).
     - *Fastmail*: `smtp.fastmail.com`, Port `465` (`SSL/TLS`), using an app-specific password.
   - Tap **SEND TEST EMAIL** to verify SMTP credentials.
   - Tap **DOWNLOAD OCR MODEL** while on Wi-Fi to cache the `en-US` on-device handwriting model.
4. **(Optional) Enable Native Onyx BOOX Hardware EPD Mode**:
   - Uncomment the Onyx Maven repository in `settings.gradle.kts` and the `onyxsdk-pen` / `onyxsdk-device` dependencies in `app/build.gradle.kts`.
   - `EInkPenBridgeFactory` detects the SDK automatically at runtime via `BooxReflectionPenBridge`.
