# Squawk privacy

- Voices, call signs and shared locations are encrypted on the phone. Only phones with the same
  channel name and password can read them.
- The relay that passes messages on can see IP addresses and when and how much you send, not what.
- The microphone is used only while you hold or tap **Talk**, while you record a clip in **My clips**, or while **Check my sound** is open (it shows a level meter and records nothing).
- Your location is read and sent only when you tap **Send location** and confirm. There is no
  background tracking. Received locations are forgotten after 30 minutes or when you leave.
- Opening a received location hands those coordinates to the maps app you choose, such as Waze,
  which has its own privacy policy.
- Squawk has no accounts, ads or analytics. Nothing you hear is recorded to storage; the last few
  messages stay in memory until you leave.
- **My clips** (Funny sounds > My clips) are short recordings you make yourself, at most six of three
  seconds each. They are kept on the phone only, in Squawk's private storage, and are sent to the
  channel (encrypted like any voice) only when you tap one. You can delete them in the same place.
- If you talk while nobody else is connected, Squawk leaves one small note on the relay, encrypted with the
  channel key like everything else (it holds your call sign and the time, no voice). The next person to
  connect is told you tried, and the next note replaces it. The relay cannot read it. Notes older than three
  days are ignored. When that person has seen it on screen, a note with their call sign and the time goes back
  to you the same way, so you know.
- **Voice messages.** In the same situation Squawk also keeps what you said, at most 20 seconds, on the relay,
  encrypted with the channel key (the relay cannot play it). It is removed as soon as the other person's phone has
  played it; one that nobody plays is ignored after three days. Turn it off under **Options > Leave a voice message when nobody is on**.
- Now and then Squawk asks GitHub which version is newest, so it can tell you when an update is ready.
  The request carries no account, name, channel or password; GitHub, like any website, can see the
  phone's IP address. Turn it off under **Options > Tell me when a newer Squawk is ready**.
- Call signs you meet, the emoji pictures you give them and any channels you save are kept on the phone
  only (saved passwords are encrypted). **Options > Forget the people I have met** clears the list.
  Emoji reactions are sent encrypted like everything else and are never stored.
- **Send a report** (Options, or tap the status line on the radio screen) shares the app version, phone
  model, connection status and a short event log, plus a screenshot if you choose. It has no passwords,
  voices or locations. It goes only where you send it, through the phone's share sheet.
- Anyone who has the password can listen, talk and use any name. Share it only with people you trust.
