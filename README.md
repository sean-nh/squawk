# Squawk

Push-to-talk over the internet for Android 8 and newer. Install `Squawk.apk`
(on GitHub it is attached to the latest release).

<p>
  <img src="screenshots/setup.png" width="230" alt="Setup screen">
  <img src="screenshots/idle.png" width="230" alt="Ready to talk">
  <img src="screenshots/receiving.png" width="230" alt="Receiving">
</p>

## 1. Create the free relay (once)

1. Create an account and log in at https://cloud-intl.emqx.com/console/ (create a project if asked).
2. Click **New Deployment**, choose **Serverless**, and leave **Spend Limit** at **0** so you are not billed.
3. Name it, accept the terms, click **Deploy**, and wait for the status **Running**.
4. Open the deployment. Under **Access Control** > **Authentication**, click **Add**,
   enter a new username and password, and click **Confirm**.
5. On the deployment's **Overview** page, copy the **Address** (the app uses port 8883).

The free allowance is 1 GB of traffic a month, and the service stops when it runs out.
A deployment with no connections for 30 days is stopped, and deleted 30 days after that
if you do not restart it.

## 2. Set up the first phone

1. Send `Squawk.apk` to the phone, open it, and allow installing from that source.
2. Enter a call sign, a channel name, a passphrase (longer is better) and the relay details.
3. Tap **Connect** and allow the microphone and notifications.

## 3. Add everyone else

1. On a connected phone, tap **Invite** and send the message to your friend.
2. They install the app, copy the whole message, tap **Paste invite**, add a call sign and connect.

The invite contains the relay login and passphrase. Anyone who gets it can listen and talk.
To lock someone out, change the relay password and the passphrase, then send new invites.

## Using it

- Hold the round button to talk. Your theme colour means idle, red is you, green is someone else.
- **Replay** plays the latest message again, including one that arrived while you were talking.
- Under **Options** on the setup screen: pick a colour (Amber, Ice or Violet), or let the
  volume-down button talk. The button works only while Squawk is open on screen.
- Everyone needs version 3.0 or newer. **Leave** disconnects. It does not hear version 2.0.
- Messages stamped more than 5 minutes off are ignored, so keep phones on automatic time.
- Volume is the phone's media volume. Music is turned down while someone talks.
- One person is heard at a time. A transmission stops after 60 seconds.
- You only hear messages sent while you are connected.
- A phone uses about 1 MB of data per minute while talking and 0.5 MB while listening.
  With two phones, 1 GB of relay traffic is roughly 10 hours of talking a month.
- If messages stop arriving with the screen off, set the app's battery use to **Unrestricted**.

## Code and tests

- `app/` - the Android app.
- `tests/UnitTests.java` - encryption, audio compression and invite codes.
- `tests/TestRelay.java` - a stand-in relay for one PC (login `tester` / `secret123`). An optional second argument delays messages by up to that many milliseconds.
- `tests/Bot.java` - a simulated friend that talks and listens through the stand-in relay.

The debug build also trusts `app/src/debug/res/raw/test_ca.pem`, the stand-in relay's throwaway
certificate, which expires 7 days after 2026-12-10. The release build does not trust it.

## Rebuild after changing the code

```powershell
$env:JAVA_HOME = 'C:\Program Files\Microsoft\jdk-21.0.13.103-hotspot'
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
& "$env:LOCALAPPDATA\Android\gradle-9.9.4\bin\gradle.bat" -p . assembleRelease --project-cache-dir "$env:LOCALAPPDATA\Android\build\WalkieTalkie\.gradle"
```

The APK is written to `%LOCALAPPDATA%\Android\build\WalkieTalkie\app\outputs\apk\release\`.

It is signed with this PC's debug key (`%USERPROFILE%\.android\debug.keystore`). Keep that file:
an APK signed with a different key cannot update an installed copy.
