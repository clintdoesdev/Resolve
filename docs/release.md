# Making a release

A tag like `v1.0.0` builds the signed app and puts it on the releases page. This is set up once.

## 1. Make the signing key

Do this on your own computer, never in a chat or a cloud session. `keytool` comes with the JDK.

```sh
keytool -genkeypair -v -keystore resolve.jks -alias resolve -keyalg RSA -keysize 4096 -validity 10000
```

Keep `resolve.jks` and its password in two safe places. **Without them nobody can ever update the app that people installed from GitHub.**

## 2. Give it to GitHub

In the repo: Settings → Secrets and variables → Actions → New repository secret. Four of them:

| Name | Value |
| --- | --- |
| `RELEASE_KEYSTORE_BASE64` | What `base64 -w0 resolve.jks` prints (`base64 -i resolve.jks` on a Mac) |
| `RELEASE_KEYSTORE_PASSWORD` | The password of the file |
| `RELEASE_KEY_ALIAS` | `resolve` |
| `RELEASE_KEY_PASSWORD` | The password of the key, which is the same one unless you chose another |

## 3. Release

1. Raise `versionCode` by one and set `versionName` in `app/build.gradle.kts`.
2. Run the preview on a real phone for a few days, with one **Test a whole night** in between.
3. Push a tag:

```sh
git tag v1.0.0
git push origin v1.0.0
```

The run called **Release** makes `resolve-1.0.0.apk` for the releases page and `resolve-1.0.0.aab` for Google Play.

## Before the first one

- **The package name can never change.** It is `com.novapixelstudios.resolve`, set as `applicationId` in `app/build.gradle.kts`. After the first release a new name is a new app.
- **Register it with Google.** Android's [developer verification](https://developer.android.com/developer-verification) goes global in 2027 and covers apps from outside Google Play too. Register the package name with the signing key in the Play Console, or in the Android Developer Console if you never use Play.

## Google Play

Two permissions need a form in the Play Console, under App content. Google [reviews both](https://support.google.com/googleplay/android-developer/answer/13161072).

| Permission | Why RESOLVE has it |
| --- | --- |
| `USE_EXACT_ALARM` | It is an alarm app: calls and alarms have to ring on the minute the user chose. |
| `USE_FULL_SCREEN_INTENT` | The full alarm has to show over the lock screen. |

If Google refuses the first one, change `alarm/src/main/AndroidManifest.xml` to ask for `SCHEDULE_EXACT_ALARM` without `maxSdkVersion`. The alarm check already sends people to the right settings page for it.

The alarm sound runs in a foreground service of the type `systemExempted`. Android allows that for apps with an exact alarm permission that keep an alarm going. The form asks for a short video of it.

These rules change often. Read them again before each release.
