# Galaxy Dev Helper

An Android development helper tested on the Galaxy S26 Ultra. Open it to keep the screen on and discover the phone’s wireless ADB port. **Security and privacy** opens the settings section that contains **Auto Blocker**. **Developer options** opens the section that contains **Wireless debugging**.

The helper sends the port to a Python receiver on the Mac **over Tailscale**. The receiver checks the phone’s Tailscale IP and a shared token, then saves its address, port, and receipt time in `.local/latest-port.json`.

## Use it with your coding agent

Already set up? Ask your agent:

> Use Galaxy Dev Helper to install this Android build on my Galaxy.

The agent tries the saved port first. If it has changed, the agent starts the receiver if needed and asks you to open Galaxy Dev Helper. The phone sends the current port over Tailscale so the agent can reconnect to the paired phone without asking you to read the port from Settings.

### Set it up once

Clone this repo on the Mac that will run ADB, then point your agent to [the Galaxy Dev Helper skill](skills/galaxy-dev-helper/SKILL.md). You can give the agent that file directly or import it through your agent’s skill installer.

> Use this skill to set up Galaxy Dev Helper on my Mac and Galaxy over Tailscale.

The agent helps you build and install the helper from this repo, or verify an installation you already have. You’ll handle any phone-side pairing or trust prompts. The agent will ask whether to start the Mac receiver **on demand** for installs or **at login** for the signed-in Mac user. In either mode, the helper sends a fresh port while its window is visible and Wireless debugging is on.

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
