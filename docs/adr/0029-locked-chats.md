# 0029 · Locked chats

Date: 2026-10-24 · Status: accepted by the owner 2026-10-25, as proposed except decision 2, where (b) was chosen
(`docs/audit/feature-gaps-octogram.md`, P1); Counts decided 2026-12-07. Extends
`docs/adr/0005-passcode-lock.md`.

## Context

The passcode lock (ADR 0005) covers the whole app. Users also ask to keep a few chats behind it while the rest of the
app stays open, as Octogram and other clients offer: a chat shared with a partner, a work chat on a family tablet.

What Telegram and TDLib give:

- Nothing. td_api.tl has no "locked" or "hidden" chat: the lock would be Pingogram's alone, kept on this device and
  not synced to the user's other apps, where the chats stay as they are.
- The chat list, search, folders, notifications, the home screen widget, conversation shortcuts and Direct Share all
  name chats today, each through its own repository or builder.

## Proposal

- **Needs the app's passcode.** "Lock chat" is offered only once Settings → Privacy and security → Passcode lock is
  on; the same passcode (and biometrics, where turned on) unlocks them. Turning the passcode off asks first and
  unlocks every chat.
- **Storage:** the locked chats' ids in the settings file (`DataStore`), never backed up (`android:allowBackup` is
  false), cleared at logout.
- **Locking:** a chat's actions ("Lock chat" in the chat list's selection toolbar overflow and on its profile or info
  page), and Settings → Privacy and security → "Locked chats" listing them, with "Unlock" per chat.
- **One unlock for all:** unlocking opens every locked chat until the app locks again (the auto-lock delay of ADR
  0005, or leaving the app), not one chat at a time.
- **Everything outside the open chat follows the decisions below**, through one `LockedChats` repository that the
  chat list, search, notifications, the widget and the share targets read, so no place forgets one.

## Decisions for the owner

1. **Where locked chats show while locked.**
   - (a) Hidden from the chat list, folders, search and the archive, reached only through a "Locked chats" row at the
     end of the chat list that asks for the passcode. Proposed: someone holding the phone sees no trace beyond that
     row.
   - (b) Shown in the list with their name and avatar, the preview replaced by "Locked", opening behind the passcode.
2. **Notifications of locked chats.**
   - (a) None at all. Proposed, since Android shows notifications on the lock screen and in the shade, outside the
     app's lock.
   - (b) One summary "New message" without the chat's name, sender or text, opening the passcode.
   - (c) As other chats (only the app's UI is locked).
3. **The home screen widget, conversation shortcuts and Direct Share:** leave locked chats out of all three.
   Proposed: yes.
4. **Sync:** locks stay on this device, and other devices show the chats as usual. The setting's summary says so.
   Proposed: yes; there is no Telegram API for it.
5. **Lock the archive, secret chats, call history or Settings** (P2 in the audit): the same mechanism later, each its
   own switch. Proposed: not in the first pull request.

## Decision

The owner's answers (2026-10-25): 1 (a), 2 **(b)**, 3 yes, 4 yes, 5 not now.

- **Where they show:** nowhere in the chat list, its folders or the archive, open or not; a "Locked chats" row at the
  end of the main list, and Settings → Privacy and security → "Locked chats", open their own list behind the passcode.
  Search, the sheets that pick a chat (sharing, forwarding, "Reply in another chat", a bot's button) or people, and the
  lists and pickers of chats in Settings leave them out until they are opened.
- **Notifications:** one "New message" notification for all of them, in the Private chats channel, without the chat's
  name, sender, text or avatar, without conversation shortcut, reply or mark-as-read actions; it alerts only for a new
  message and opens Locked chats, which ask for the passcode first (as WhatsApp's Chat Lock does).
- **Widget, conversation shortcuts, Direct Share:** locked chats are left out of all three; locking a chat removes its
  conversation shortcut.
- **Opening one:** the conversation shows the passcode entry (or the biometric prompt) in its place; one unlock opens all
  of them. They lock again when the app lock locks, or after the app was out of sight for a minute (long enough for the
  photo picker, the camera or a call).
- **Locking:** from the Locked chats page ("Lock a chat", a picker of the chat list's and the archive's chats). Locking
  from a chat's own actions and profile comes later.
- **Turning the passcode off or logging out** unlocks every chat for good.

## Counts

The owner's decisions (2026-12-07): a locked chat counts nowhere, open or not, as the chat list leaves it out
(`lockedChatIds`).

- **How:** each count stays TDLib's number, less the locked chats that belong to that list and meet the count's rule,
  never below 0. Not a recount of the chats on hand: a list holds only the chats loaded so far, while TDLib's counts
  cover all of it.
- **Which lists a locked chat belongs to:** `chat.chat_lists` ("Chat lists to which the chat belongs"), kept current by
  `updateChatAddedToList` and `updateChatRemovedFromList`. Not `chat.positions`: td_api.tl says a chat can have a
  position in a list it doesn't belong to, and none in one it does. Each locked chat is read once with `getChat` (an
  offline method) when the locks change, so that a chat no list has loaded is known too. td_api.tl doesn't say in words
  that `chat_lists` covers folders the app never loaded; a folder it missed would count the chat, as it does without
  this rule, and nothing else.
- **The rules:** "unread" is TDLib's (unread messages, or marked as unread); "muted" is the chat's own setting or, where
  it has none, the default for its kind of chat.

  - **Chats header:** `unreadChatCount(Main).unread_unmuted_count`, less the locked chats there that are unread and
    not muted.
  - **A folder tab's badge** (All chats too): `unreadChatCount(list).unread_unmuted_count`, less those that are
    unread and not muted. Its "Mark as read" shows while `unread_count`, less those that are unread, is above 0.
  - **Archive row:** its chats are `total_count` less the locked chats there, and the row goes at 0; its unread are
    `unread_count` less those that are unread.
  - **Account switcher:** each account's `unreadChatCount(Main).unread_count`, less its own locked chats there that
    are unread.
  - **Recent chats widget** (messages, not chats): `unreadMessageCount(Main).unread_unmuted_count`, less the unread
    messages of the locked chats there that are not muted.

- **A folder's "Mark as read"** still marks its locked chats as read: that shows nothing of them.
- **The launcher badge** is not a count the app sets: launchers draw it from the notifications shown. Locked chats add
  only their one "New message" notification, which sets no number, so there is nothing to subtract.
- **The notifications' summary** ("N new messages", shown where the conversations don't fit, such as a watch) counts
  the locked chats as the one message their notification says, not their real number.
- **Differs from TDLib only for a moment:** TDLib sends a count and the chat's own change (read, marked as unread,
  muted) as separate updates, so between the two a count can be off by one.
- **Cost:** per update of a count, a pass over the locked chats (a handful); a chat list's own updates cost nothing
  more. An account with no locked chat does no extra work.

## Consequences

- No new permission, dependency or network request: a list of ids in the settings file.
- It protects the UI only, as the app lock does (ADR 0005). TDLib's database still holds the chats, encrypted with
  the Keystore key.
- Touches Session A's modules (`feature:chats` for the list and search, `feature:chat` for opening a chat) in small
  commits, and `core:notifications`, the widget and `ShareTargetShortcuts` in `:app` and `core`.
