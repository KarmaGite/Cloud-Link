# Cloud Link

![Cloud Link app icon](app/src/main/res/mipmap-xxxhdpi/ic_launcher.png)

Have you ever had the problem of not telling your users to use only the OneDrive and Outlook apps? And now you’re faced with the problem of having to migrate the data manually when they get a new device, or of the data being lost if the device breaks or the user loses their Device.

Meet Cloud Link, an MDM controllable Android app for backing up photos to Microsoft OneDrive and local phone contacts to Microsoft Outlook.

## Current package

- App name: `Cloud Link`
- Android package ID: `cloud.securelink.backup`
- Current release: `1.32`
- Package version code: `34`
- Distribution: signed APK or Android App Bundle for Managed Google Play

## Features

- Microsoft Entra sign-in
- Photo backup to OneDrive
- Contact backup to Outlook
- Manual **Sync now** action outside the scheduled interval
- Optional Photo backup and Contact backup switches
- Automatic Android system theme support
- Android Enterprise/MDM managed configuration
- Tenant-ID and client-ID validation
- MDM user override option
- Visible photo and contact progress
- Multi-Language Support


The app has no separate Contacts or Photos screen. It starts with Entra sign-in and then shows only the Backup screen.

## Entra registration

The registration script uses the Azure CLI. Supply the target Entra tenant ID to create a new app registration:

```powershell
.\scripts\register-entra-app.ps1 -TenantId "<tenant-guid>"
```

To update an existing registration instead, also supply `-ClientId "<application-id>"`.
Configure the resulting tenant and client IDs through Android managed configuration. The Android app itself does not require the Azure CLI.

Default Android redirect configuration:

```text
Package ID: cloud.securelink.backup
Release signature SHA-1: 08:B1:E4:5A:69:1D:41:B9:14:B3:CE:AC:48:3E:93:E9:5C:0D:7E:BE
Redirect: msauth://cloud.securelink.backup/CLHkWmkdQbkUs86sSD6T6VwNfr4%3D
```

Graph delegated scopes used by the app:

- `Files.ReadWrite`
- `Contacts.ReadWrite`
- `offline_access`
- `openid`
- `profile`

Tenant-wide admin consent should be granted.

## MDM configuration

The following Android managed configuration keys are supported:

| Key | Type | Default | Purpose |
|---|---|---|---|
| `tenant_id` | string | empty | Entra tenant ID |
| `client_id` | string | empty | App-registration client ID |
| `sync_interval_minutes` | integer | `15` | Minimum 15-minute worker interval |
| `auto_upload_contacts` | boolean | `false` | Enable automatic contact backup |
| `auto_upload_photos` | boolean | `false` | Enable automatic photo backup |
| `folder_uris` | string | empty | Optional Android content URIs, one per line |
| `allow_user_override` | boolean | `false` | Allow users to change the photo and contact backup switches |

When `allow_user_override=false`, MDM backup switches are enforced and the app switches are disabled.
When `allow_user_override=true`, users can change them in the app.


Tenant ID and client ID are not hard-coded. Without both values:

- Sign-in is disabled
- Sync now is disabled
- Both backup switches are disabled
- The app shows a MDM configuration warning

`photoBackup`, `photo_backup`, `autoUploadPhotos`, `contactBackup`, `contact_backup`, and `autoUploadContacts` are accepted as compatibility aliases for existing MDM profiles.

## Photo backup

When Photo backup is enabled:

1. The app reads the device media library.
2. Previously uploaded photos are checked in OneDrive again.
3. Missing photos are uploaded to OneDrive, including photos deleted from the backup.
4. Periodic execution occurs at the configured interval.
5. A manual **Sync now** also starts the photo worker outside the interval.

The photo worker requires Android photo/media permission.

## Contact backup

When Contact backup is enabled:

1. The app reads the local Android contacts.
2. Existing contacts are compared with Outlook contacts.
3. Missing contacts are created in the signed-in mailbox.
4. The worker runs periodically at the configured interval.
5. A manual **Sync now** starts contact synchronization outside the interval.

The contact worker requires Android read/write contact permissions and Microsoft Graph `Contacts.ReadWrite` consent.

## First launch

1. The app starts in the Entra sign-in state.
2. Tenant ID and client ID must already be configured by MDM.
3. The user signs in to Entra ID.
4. Android asks for Contacts, Photos and Notifications permissions.
5. The app opens the Backup screen.

## Build

Requirements:

- Android Studio
- Android SDK 35
- JDK 17
- Release keystore

Build signed release artifacts:

```powershell
.\gradlew.bat assembleRelease bundleRelease

```
