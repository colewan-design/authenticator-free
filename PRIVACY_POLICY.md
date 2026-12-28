# Privacy Policy

_Last updated: 23 December 2026_

Authenticator is an offline two-factor authentication app. This policy describes what the app
does with information on your device.

## Summary

- No account, sign-up or login.
- No servers. The app does not request internet access, so it cannot send data anywhere.
- No advertising, analytics, crash reporting or tracking.
- Everything stays on your device unless you export a backup file yourself.

## Information stored on your device

| Data | Where | Protection |
|---|---|---|
| Secret keys of your accounts | App-private database | AES-256-GCM, key protected by the Android Keystore |
| Saved logins, credit cards, notes and identities (everything you type into them) | App-private database | AES-256-GCM, key protected by the Android Keystore |
| Account labels (issuer, account name), item names, colour, icon, category, order, HOTP counter | App-private database | Android app sandbox and device encryption |
| Deleted accounts and items ("Recently Deleted") | App-private database, removed after 30 days | Same encryption as above |
| Settings (theme, lock timeout, sort order, …) | App-private preferences | Android app sandbox |
| One-time codes | Not stored | Generated on demand in memory |

The app's data is excluded from Android cloud backup and device-to-device transfer.

## Permissions

| Permission | Why |
|---|---|
| Camera | Only while the QR scanner is open, to read setup QR codes. Frames are analysed in memory by an on-device model bundled with the app. They are never saved or uploaded. |
| Biometric / fingerprint | To let Android verify your identity for the optional app lock. The app never receives your biometric data. |

The app does not request storage, location, contacts, phone, microphone or network permissions.

## Files and images

- **QR import from an image:** the image you pick in Android's photo picker is read once in
  memory to find a QR code. It is not copied or kept.
- **Backups:** when you export, you choose where Android saves the encrypted file. With
  "Sync & Backup" turned on, the app keeps one encrypted backup file updated in the folder you
  picked. If that folder belongs to a cloud service (for example Google Drive), that service's
  own app uploads it under its own privacy policy. When you restore, you choose the file to
  read. The app only accesses the files and folder you select.
- **CSV export:** only when you explicitly request it, the app writes your saved logins to a
  plain-text CSV file at the location you choose.

## Clipboard

When you copy a code, it is marked as sensitive (Android 13+ hides its preview) and cleared
after 30 seconds if it is still on the clipboard.

## Third-party components

The app includes open-source and Google libraries (AndroidX, Jetpack Compose, Room, Hilt,
CameraX, ZXing, and the bundled ML Kit barcode-scanning model). ML Kit contains a
usage-logging component from Google. Because the app has no internet permission, it cannot
transmit anything. Service logos (Simple Icons, CC0) and the Poppins font are bundled, so no
images or fonts are ever downloaded.

## Children

The app collects no personal information from anyone, including children.

## Your control

- Delete individual accounts in the app.
- Erase all data with **Settings → Reset application data**, or by uninstalling the app.
- Exported backup files are yours to keep or delete.

## Changes

If this policy changes, the updated version will be included in the app and in this file.

## Contact

Questions about this policy can be sent to support@omaykan.com. This policy is also published at
https://authenticator.salidumay.com/privacy.html.
