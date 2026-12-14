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

## 2. Pick the family password (once)

The app already has this family's relay address and the relay username `radio` built in
(change them under **Advanced settings** if you run your own).

1. On the first phone, enter a call sign and a **Family password** of at least 12 characters
   (or tap **Make a strong one**). Write it down.
2. Tap **Advanced settings** > **Copy relay password**.
3. In the relay console, under **Access Control** > **Authentication**, edit the `radio` login
   (or add it) and paste that as its password.
4. Back in Squawk, tap **Connect** and allow the microphone and notifications.

The relay is only given a password made from the family one, so it cannot work out the
password that encrypts the voices.

## 3. Add everyone else

They install the app, enter a call sign and the family password, and tap **Connect**.
Capitals, spaces and dashes in the password don't matter. **Invite** sends them the download
link; tell them the password yourself.

To lock someone out, pick a new family password, update the relay login, and tell everyone else.
## Using it

- Hold the round button to talk. Your theme colour means idle, red is you, green is someone else.
- **Replay** plays the latest message again, including one that arrived while you were talking.
- **Send location** sends where you are, once, to everyone. They tap it to drive there in Waze or
  open another maps app. See [PRIVACY.md](PRIVACY.md).
- Tap a person's badge to silence just them on your phone.
- **Mute** silences incoming voices (also from the notification). **Replay** plays the latest
  message; long-press it to pick one of the last five.
- **Options** can make Talk a tap-on, tap-off button, boosts quiet voices (on by default) and has
  **Get the latest version**.
- **Invite** gives a tap-to-join link. A friend taps it, Squawk asks Join this channel, and the family password is filled in; they only type their name once. The page behind the link is docs/join/index.html, served by GitHub Pages, and the password stays after the #, which is never sent to a server.
- **Funny sounds** sends one to everyone: air horn, sad trombone, a duck, and a whole fart collection (squeaky, machine-gun, whoopee cushion, trumpet and more). They
  are made by the app itself. Switch the button or just the rude ones off under **Options**.
- The phone vibrates as someone starts talking. Turn that off under **Options**. Silent and
  do-not-disturb modes stop it too.
- Under **Options** on the setup screen: pick a colour (Amber, Ice or Violet), or let the
  volume-down button talk. The button works only while Squawk is open on screen.
- Phones that can hear each other show the same four-character **CODE** at the top. If the codes
  differ, retype the family password. Capitals in the channel name don't matter.
- **Simple mode** (Options, or ticked when joining by a link) shows just the big talk button, a Mute
  button and a More menu, with a big "Name is talking" banner. It can also tap to talk, talk from
  anywhere around the button, and connect by itself when the app opens.
- **New password for everyone** (More menu, or Invite) makes a fresh password and link; only people who
  tap the new link stay. Everyone needs version 6.5 or newer for that.
- **Nicknames and pictures** are private to your phone: tap a person's badge.
- **My voice** (Options) changes how others hear you: Robot, Chipmunk, Deep voice, Cave echo or Old radio.
- **My clips** (Funny sounds > My clips) keeps up to six three-second recordings of your own to send
  like a voice. Name them, listen back, delete them one by one.
- **Quiet hours** (Options) keep voices from playing or buzzing at night; they wait for Replay.
- With **Tap to start and stop talking**, Squawk stops by itself if you go quiet for about six seconds
  (switch off under Options). The first time you connect it asks once, with one tap, to keep running
  with the screen off. **Keep the screen on** is an Options choice for a phone propped on a table.
- **Missed calls.** If you talk when nobody else is connected, Squawk leaves a small encrypted note on the
  relay. The next person to connect gets a notification ("Missed: Isaias tried to talk at 3:12 PM") and a
  line on the radio screen. Once they have it on screen, you get "Seen: Isaias saw you tried to talk" back.
  Both phones need 7.0 or newer (6.9 can leave and receive notes but not send the reply), and the phone must open Squawk to find the note: an app that is closed
  cannot be reached.
- **Voice messages.** Talk when nobody is on and what you said (up to 20 seconds) is kept on the relay, encrypted, as a
  voice message. It plays when the other person opens Squawk, and is removed from the relay as soon as it has played.
  A second message left before the first is heard is added to it. Switch off under **Options > Leave a voice message
  when nobody is on**. Both phones need 7.2 or newer.
- **Check my sound** (Options, or More in Simple mode) shows a live microphone meter, plays a test tone and
  shows the volume and connection, so a bad microphone, speaker or volume is easy to spot.
- When nobody is on, the screen says when a friend was last on. Updating is a short step-by-step guide, and
  after an update a **What's new** note shows once.
- The invite page switches to Spanish on Spanish phones.
- **Radio clicks** play when a voice starts and ends. **Volume-down or the headset button** can talk.
- **Joke of the day**, a **random call sign** button, a day streak, and a banner when a newer Squawk is ready.
- The app is in English and Spanish (Options > Language / Idioma).
- Put version 6.5 or newer on every phone for the newest features. Voices, sounds, clips and voice effects
  also work with older versions.
- **Leave** disconnects. Nothing plays or records during a phone call.
- Messages stamped more than 5 minutes off are ignored, so keep phones on automatic time.
- Volume is the phone's media volume. Music is turned down while someone talks.
- One person is heard at a time. A transmission stops after 60 seconds.
- You only hear voices sent while you are connected (a missed-call note is the one thing left waiting).
- A phone uses about 1 MB of data per minute while talking and 0.5 MB while listening.
  With two phones, 1 GB of relay traffic is roughly 10 hours of talking a month.
- If messages stop arriving with the screen off, tap **Battery settings** on the setup screen and
  let Squawk run unrestricted.

## Security

- Voice and call signs are encrypted on the phone (AES-256-GCM, key from the channel name and
  password). The relay cannot read them, and the connection to it uses TLS.
- The passphrase and relay password are stored encrypted with a key held by the Android Keystore.
- Everyone on a channel shares one key. Anyone holding it can listen, talk and use any call sign.
- The family password is the only secret, and this app and the relay address are public, so make
  it long and random. With your own relay settings, the invite carries the passwords unencrypted.
- The relay provider can still see IP addresses, and when and how much you talk.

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

It is signed with the release key in `%USERPROFILE%\.squawk-signing\`. Back up that whole folder and
keep it private: without it no new version can update an installed copy. On a PC without the key,
the release APK is built unsigned.

Versions up to 5.3 used a different key, so moving to 5.4 means uninstalling Squawk once first.
