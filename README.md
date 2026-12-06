# Galaxy Dev Helper

An Android development helper tested on the Galaxy S26 Ultra. Open it to keep the screen on and discover the phone’s wireless ADB port. **Security and privacy** opens the settings section that contains **Auto Blocker**. **Developer options** opens the section that contains **Wireless debugging**.

The helper sends the port to a Python receiver on the Mac over Tailscale. The receiver checks the phone’s Tailscale IP and a shared token, then saves the latest port and receipt time in `.local/latest-port.json`. Use a report received during the current session, since Wireless debugging can stop or restart after a report.

## Build

Use JDK 17 or newer, Python 3, and Android SDK Platform 37 and Build Tools 37.0.0. Choose an unused receiver port on the Mac, then build with the Mac’s Tailscale IP and that port.

```sh
bash build.sh 'http://<mini-tailscale-ip>:<receiver-port>/adb-port'
```

This creates `build/galaxy-dev-helper.apk`. The APK is for private installation on the target phone. It contains the receiver token. Keep `.local/debug.p12` to sign in-place updates.

## Verify on the Galaxy

1. Start the receiver in this folder, substituting the reserved port and the two Tailscale addresses.

   ```sh
   python3 receiver.py --bind <mini-tailscale-ip> --port <receiver-port> \
     --peer <galaxy-tailscale-ip> --token-file .local/receiver-token \
     --output .local/latest-port.json
   ```

2. Install the APK on the intended Galaxy using its existing trusted connection. Unlock the phone and open **Galaxy Dev Helper**. Confirm the app reports receipt and the Mac file has the same port as the main Wireless debugging settings screen.
3. Turn Wireless debugging off and confirm the old ADB connection stops working. Turn it back on and return to the helper. Wait for a newer Mac receipt and compare the port with Settings again.
4. Connect from the Mac with `adb connect <galaxy-tailscale-ip>:<new-port>`. Run `adb -s <galaxy-tailscale-ip>:<new-port> shell getprop ro.product.model` to verify an authenticated command reached the Galaxy.
5. Stop the receiver with Control-C when you finish. The Android app can still keep the screen awake and display the port after the receiver stops.
