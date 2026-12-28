<div align="center">

<img src="docs/logo.svg" alt="Vistaar logo" width="120" height="120">

# Vistaar

**Jio TV and free live channels on your TV, built for the remote.**

[![Version](https://img.shields.io/badge/version-0.5.2-5aa9ff?style=flat-square)](CHANGELOG.md)
[![License: MIT](https://img.shields.io/badge/license-MIT-blue?style=flat-square)](LICENSE)
[![Android TV](https://img.shields.io/badge/Android%20TV-6.0%2B-3ddc84?style=flat-square&logo=android&logoColor=white)](#android-tv--google-tv)
[![Android phone](https://img.shields.io/badge/Android%20phone-8.0%2B-3ddc84?style=flat-square&logo=android&logoColor=white)](#android-phone)
[![LG webOS](https://img.shields.io/badge/LG%20webOS-5%2B%20beta-a50034?style=flat-square)](#lg-webos-beta)
[![Samsung Tizen](https://img.shields.io/badge/Samsung%20Tizen-5.5%2B%20experimental-1428a0?style=flat-square&logo=samsung&logoColor=white)](#samsung-tizen-experimental)

[Download](#download) · [Install](#install) · [Features](#features) · [Changelog](CHANGELOG.md)

</div>

Vistaar is an **unofficial, independent client**. You can use the free channels without signing in, or sign in with your **own** Jio number to see the channels your plan includes. It is not affiliated with, endorsed by or supported by Jio.

## Download

| TV / Phone | Download (v0.5.2) |
|---|---|
| **Android TV / Google TV** | **[Vistaar-0.5.2-debug.apk](https://github.com/fortysev-en/vistaar/raw/v0.5.2/releases/Vistaar-0.5.2-debug.apk)** |
| **Android phone** | **[Vistaar-phone-0.5.2-debug.apk](https://github.com/fortysev-en/vistaar/releases/download/v0.5.2/Vistaar-phone-0.5.2-debug.apk)** |
| **LG webOS** (Windows installer) | **[Vistaar-webOS-Installer-0.5.2.zip](https://github.com/fortysev-en/vistaar/raw/v0.5.2/releases/Vistaar-webOS-Installer-0.5.2.zip)** |
| **LG webOS** (app only) | [Vistaar-webOS-0.5.2.ipk](https://github.com/fortysev-en/vistaar/raw/v0.5.2/releases/Vistaar-webOS-0.5.2.ipk) |
| **Samsung Tizen** | **[Vistaar-Tizen-0.5.2-unsigned.wgt](https://github.com/fortysev-en/vistaar/raw/v0.5.2/releases/Vistaar-Tizen-0.5.2-unsigned.wgt)** |

The app itself checks for newer releases from Settings, About now (no need to re-download from here each time).

<details>
<summary>SHA-256 checksums</summary>

| File | SHA-256 |
|---|---|
| `Vistaar-0.5.2-debug.apk` | `1A0F74329420F5E416F267BC64D551C83FFC8A337AE0CAB4963CCDA6C4A03996` |
| `Vistaar-phone-0.5.2-debug.apk` | `F79E119AB6C473D015BD595BC250DAEF21906E6D35F172A601192C355283ADCA` |
| `Vistaar-webOS-Installer-0.5.2.zip` | `AB25DD984C4C342F5A7FFF193E63CD98C9C14DDB417A8012E87E04EBA5CA920D` |
| `Vistaar-webOS-0.5.2.ipk` | `81AF1662D84925075A2E4A81309986C466A608EB981C5CB6C77A24F269770F26` |
| `Vistaar-Tizen-0.5.2-unsigned.wgt` | `EC1733755A1ADE91833260ED7A07A0225E399C88478D3B0E012AA639DE48D53D` |

</details>

## Install

### Android TV / Google TV

1. Download the **APK** and copy it to the TV (USB drive, or an app such as *Downloader*).
2. Open it and choose **Install**. Allow *install unknown apps* if asked.
3. Open **Vistaar** from the app list.

From a computer: turn on network debugging on the TV, then run `adb connect <TV-IP>:5555` and `adb install -r Vistaar-0.5.2-debug.apk`. Installing over an older version keeps your sign-in and favourites. The APK is signed with the Android debug key and is not a Play Store build.

### Android phone

1. Download the **phone APK** on your phone and open it. Allow *install unknown apps* if asked.
2. Open **Vistaar** from the app list.

Same account, favourites and Jio plan as the TV app, in a phone-first layout (bottom tabs for Home, Live TV, Jio TV, Guide and Favourites) instead of the TV's remote-driven one. Check for updates from **Settings, Check for updates** -- the phone app is released separately from the TV app, so the two can be on different versions.

### LG webOS (beta)

For 2020 TVs and newer.

1. On the TV, install **Developer Mode** from the LG Content Store and sign in with a free LG developer account. Turn **Dev Mode Status** and **Key Server** ON, and note the TV's **IP address** and **passphrase**.
2. On a Windows computer on the same network, download the **installer zip** and unzip it.
3. Run **`Install Vistaar.bat`**, enter the IP address and passphrase, and wait for "Done!".

Developer Mode needs an **Extend** every few weeks (`Extend Developer Mode.bat` does it). Some DRM-protected Jio channels don't play on webOS yet. Troubleshooting and Mac/Linux steps: **[docs/webos-install.md](docs/webos-install.md)**.

### Samsung Tizen (experimental)

For 2020 TVs and newer. You only need an **Android phone**, no computer.

1. On the TV, open **Apps**, type **12345** on the remote, turn **Developer mode** ON and enter your **phone's IP address**. Then switch the TV fully off and on (hold the power button for 2 seconds).
2. On the phone, on the same Wi-Fi, install **[Apps2Samsung](https://github.com/Apps2Samsung/Apps2Samsung)**.
3. Download the **`.wgt`** file to the phone.
4. In Apps2Samsung, connect to the TV (its IP address is under Settings, General, Network, Network Status), choose the `.wgt` and install it.
5. Open **Vistaar** from the TV's app list. Keep Developer mode on, or the app is removed.

Apps2Samsung is a separate project, not made or checked by Vistaar. Jio's encrypted channels are untested on Tizen. More detail: **[docs/tizen-install.md](docs/tizen-install.md)**.

**Channels stuck on "Loading"?** This has turned out to be the TV's Wi-Fi/ISP DNS on some networks (confirmed with Airtel, on both Tizen and webOS), not the app: on the TV, go to **Settings → General → Network → [your Wi-Fi] → IP Settings** and set the DNS manually to **8.8.8.8** / **8.8.4.4** (Google) or **1.1.1.1** (Cloudflare) instead of leaving it on your router's default.

## Features

- **Free TV** from the community [iptv-org](https://github.com/iptv-org/iptv) playlist, with no sign-in. You can switch to another country or your own M3U link.
- **Jio TV** with your own account: only the channels your plan includes, browsed by genre or language.
- **Home made for you**: recently watched, favourites, then rows for the categories you pick.
- **Programme guide** as a time grid, for Jio channels, with catch-up: open a past programme and watch it from the start.
- **Favourites** as large logo cards that you can reorder and rename, plus **Search** and an **HD** tab.
- **Favourites on the TV home screen** (Android TV only, Settings, Library): a row on the TV's own home screen that opens each channel directly. Google TV doesn't show app rows.
- **Your layout**: hold OK to rearrange the top tabs and categories, and choose the tab the app opens on (Settings, Startup).
- **Player** with a guide overlay, quality, audio track and aspect controls.
- **Phone remote** (Android TV only): use your phone as the remote and keyboard on the same Wi-Fi.
- **Android phone app**: the same features in a touch-first, bottom-tab layout instead of the TV's remote-driven one.

## Screenshots

| Home | Jio TV |
|---|---|
| ![Home](docs/screenshots/home.png) | ![Jio TV](docs/screenshots/live-tv.png) |

| Free TV | Guide |
|---|---|
| ![Free TV](docs/screenshots/free-tv.png) | ![Guide](docs/screenshots/guide.png) |

## Remote

| Button | What it does |
|---|---|
| **OK** | Open or play. In the player, show the controls. |
| **Hold OK** | On a channel: add or remove a favourite. In Favourites: move, rename or remove the card. On a top tab or category: move it, then press OK to drop it. |
| **Up / Down** in the player | Show the guide; press again to change channel. |
| **CH + / -** | Change channel straight away. |
| **Back** | Go back. On Home it asks before exiting. |

## Good to know

- Free channels come and go. Some are offline, region-locked or have no audio.
- Which Jio channels you see depends on your plan.
- Vistaar is not on any TV app store.

## Build from source

**Android TV and phone** (JDK 17 and Android SDK 34; set `sdk.dir` in `local.properties`): one module builds both -- `SplashActivity` opens the TV or phone UI depending on the device.

```bash
./gradlew assembleDebug        # Windows: gradlew.bat assembleDebug
```

**LG webOS** and **Samsung Tizen** (Node.js; both use the web app in `web/`):

```bash
cd web && npm install
cd ../webos && npm install && npm run package
cd ../tizen && npm run package
```

The Android app is in `app/`, the shared web app in `web/`, the platform packaging in `webos/` and `tizen/`, and the Windows installer builder in `installer/`.

## Legal

- Use Vistaar only with a Jio account you are entitled to use.
- It does **not** bypass payment, plan checks or DRM. Channels outside your plan stay hidden.
- Free channels come from the third-party iptv-org project and belong to their broadcasters. Vistaar does not host or control them.
- Jio, JioTV, channel names, logos and programme titles belong to their owners.
- Provided as is, with no warranty.

## License

The source code is under the [MIT License](LICENSE). The licence does not cover Jio, channel names, logos or streams, nor the [fortyseven](https://fortyseven.dev) studio mark.

Third-party components keep their own licences: AndroidX Media3, OkHttp and AndroidX (Apache-2.0), hls.js (Apache-2.0), and the iptv-org playlists (Unlicense).
