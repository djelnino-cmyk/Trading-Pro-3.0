# Build Trading Pro 3.0 v0.15
This folder contains a manual offline build script for the Android SDK platform API 35 and Build Tools 35.0.0. The GitHub Actions workflow produces an **unsigned aligned APK** and the SDK signer JAR. Keep API keys, Android signing material, and passwords out of any repository. Only the unsigned APK is built in CI; the previous pilot key is required locally for an update preserving the user's simulation data.

Use Android SDK platform API 35 and Linux build-tools 35.0.0 from Google. Extract to `$ANDROID_HOME/platforms/android-35` and `$ANDROID_HOME/build-tools/35.0.0`, preserving executable permissions. Run `bash tooling/build-apk.sh`. With a local private keystore, set `APK_KEYSTORE` and `APK_KEYSTORE_PASS_FILE` only in the local environment, not in command history or the repo. Sign and verify against the earlier installed APK. Do not install an unsigned artifact or remove the older app.

CI compiles the unsigned APK using the Android SDK. The signed artifact must be verified locally. Successful compilation is not proof of device compatibility. The live spot pilot still requires API/Android integration tests with no real funds before activation.
