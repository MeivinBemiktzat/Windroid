# Alpha signing key

`windroid-alpha.jks` (alias `windroid`, password `windroid-alpha`) is a **public** key used only for
alpha builds, so that consecutive alpha APKs can be installed as updates. Because it is public, it
proves nothing about who built an APK. Download Windroid only from this repository's Releases page.

For stable releases, add these repository secrets: `WINDROID_KEYSTORE_B64` (base64 of a private keystore),
`WINDROID_KEYSTORE_PASSWORD`, `WINDROID_KEY_ALIAS`, `WINDROID_KEY_PASSWORD`. The CI workflow then
uses them automatically. (Users will need to reinstall once when the key changes.)
