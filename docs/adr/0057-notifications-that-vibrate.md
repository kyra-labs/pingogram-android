# 0057. Messages vibrate while the phone's sound is on

- Status: accepted (2026-12-31, owner decision)
- Concerns `core:notifications` (`PingogramChannel`, `NotificationChannels`, `FormerChannels`) and `feature:settings`
  (the "Sound and vibration" rows)

## Context

Android lets a notification vibrate while the phone's sound is on only if its channel asks for it. Of Pingogram's
channels only incoming calls did, so messages rang without vibrating. In vibrate mode Android vibrates for every channel
with a sound, so there nothing was missing.

A channel's vibration cannot change once the channel exists, not even by deleting it and creating it again: Android then
brings back the old settings. It takes a channel with a new id, and that one knows nothing of what the user had set.

## Decision

1. **Which vibrate.** Private chats, groups, reminders and keyword alerts, with the phone's own pattern. Channels,
   other, ongoing calls, transfers and the daily digest stay as they were.
2. **New ids.** `private_chats`, `groups`, `reminders` and `keyword_alerts` become `private_messages`, `group_messages`,
   `reminder_alerts` and `keyword_matches`; a second account's end in its slot as before (`private_messages_1`). An old
   id is never used again.
3. **What the user set moves along**, for each account, before anything is posted: the importance (also "off" and
   "silent"), sound, lights, badge, and a vibration already on, with its pattern. So does what was set for a single chat
   (Android 11's conversations, channels under the old one). Then the old channel goes, so this happens once. If it is
   cut short, the next start does the rest and leaves the new channel's settings alone.
   - A channel whose sound the user took away gets no vibration: it was made quiet.
   - Android takes a deleted channel's notifications away, and with a bundle's summary also those of the bundle that
     wait to show. So what showed is posted in the new channel after that. To Android it is new then and would alert
     again, whatever `setOnlyAlertOnce` says; its group keeps it silent, as `NotificationCompat`'s `setSilent` does.
4. **What an app cannot copy keeps its channel.** Android drops some settings from a channel that an app creates, as
   only the user may make them: what shows on the lock screen, "Override Do Not Disturb", and a chat's "Priority" or
   "Not a conversation". It also puts the phone's notification sound in place of one that the app cannot read, such as a
   file the user picked. A channel with one of these, or with a chat that has one, is not moved. It stays in use with
   everything the user set (`PingogramChannel.idInUse`), and vibrates once the user turns that on under "Sound and
   vibration". When the setting is gone, the next start moves the channel. Whether Pingogram can open the sound is
   checked before the new channel is made: one made and deleted again would come back later with the wrong sound.

## Consequences

- Because of the update, nobody's messages show on the lock screen, stay silent in Do Not Disturb or ring with another
  sound. In return, a phone with such a setting does not vibrate by itself for that kind of chat.
- Code that posts to one of the four channels, or opens it in Android's settings, asks `idInUse` for the id.
- A channel that was off or silent has that as its first importance for Android. Turned on again in Android's settings,
  it may start as silent, where it was made to pop up before.
- The old ids stay in `PingogramChannel.formerId` for as long as people may update from 2.10.0 or earlier.
