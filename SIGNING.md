# Signing

## Which repository is canonical

This project lived at `github.com/superz1402/momo-subtitle` until 11 Dec 2026, when GitHub suspended the superz1402 account and every repository on it started returning 404. This repository is now canonical: it carries the full history and every tag, and it is where the signed APKs are published. Any link that still points at the superz1402 URL is dead.

Release APKs are signed with a key that is not in this repository.

| | |
| --- | --- |
| Alias | `momosubtitle` |
| Certificate DN | CN=Momo Subtitle, O=Ansari Bilal, L=Ahmedabad, ST=Gujarat, C=IN |
| Certificate SHA-256 | `846d786378361030fd85d935dfd1682fb7536c49e7dfa0b561e1a75f48d8b45e` |
| Where the key lives | A private Google Drive folder owned by the project owner, copied into this repository's Actions secrets as `MOMOSUB_KEYSTORE_B64`, `MOMOSUB_STORE_PASSWORD`, `MOMOSUB_KEY_ALIAS`, `MOMOSUB_KEY_PASSWORD` |

## Which key signed which build

| Build | Tag | Workflow run | Certificate SHA-256 |
| --- | --- | --- | --- |
| 0.2.1 (versionCode 4) | `v0.2.1` | 48763059120 (build, sign, emulator), 48764334798 (publish) | `846d786378361030fd85d935dfd1682fb7536c49e7dfa0b561e1a75f48d8b45e` |

Every build before that, up to and including `v0.2.0`, was signed with an earlier key whose keystore and password were committed to this public repository. That key is public and must be treated as compromised. Its APK assets have been removed from the releases. The old key is still in this repository's git history, so it cannot be un-published.

Also worth knowing: until this change, the release job built and uploaded a debug APK, so the `0.2.0` assets on the releases page were debug builds. The pipeline now builds `assembleRelease` and publishes that.

## Verify a download

```sh
apksigner verify --print-certs momo-subtitle-0.2.1-release.apk
```

The SHA-256 digest must match the fingerprint above. An APK signed with any other key is not ours.

## Installing over an older build

The signing key changed, so an APK signed with the new key will not install over an older build. Uninstall the old app first; its data goes with it unless it was exported.
