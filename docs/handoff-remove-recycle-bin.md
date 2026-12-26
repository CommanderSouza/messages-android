# Handoff: the recycle bin removed

Branch `duet/remove-recycle-bin`, from `main` at 0.2.1. For Claude Code to review, try on the phone and merge.

## What Ricardo asked

> remove recycle bin in messages app since it is deprecated

## Finished

- Gone: the recycle bin screen and its menu entry, the settings group, "Restore" in a conversation, the "Skip the
  Recycle Bin" tick when deleting, the daily clean-up, the strings in every language and the table in the database.
- Deleting a message now always asks once and deletes it for good, from Android's messages too. That is what already
  happened with the recycle bin off, which was the default.
- The README no longer mentions it.

## Chosen on the way

- **Messages that are in the bin come back to their conversations.** The bin never moved a message: it kept a list of the
  ones to hide. Without that list they show again, so nothing is lost. Deleting them on the update could not be undone.
  Only people who had turned the bin on notice it, with at most the last month of deleted messages (older ones were
  already deleted for good). **Say it in the release notes**, and empty the bin before updating to avoid it.
- The database goes from version 11 to 12 with a real migration (`MIGRATION_11_12`). Without one, Room would empty the
  whole database, drafts and the archive included.

## Checked

- `:app:recordRoborazziDebug`: all 28 screen tests pass. The new pictures differ from the ones in the repository only in
  their dates, so they are not committed. The end of the settings was looked at too: Archive, then Security.
- `RecycleBinMigrationTest`, new: a database of version 11 with one message in the bin opens at version 12 with that
  message back in its conversation, the conversation still archived, and the table gone.
- `:app:assembleDebug` builds. **Not done:** a release build (minified), an update over the installed app, any run on a
  phone or emulator, and the question asked when deleting, which was not looked at as a picture.

## Ricardo has to test, on the phone, over 0.2.1 with his data

Android's messages are shared by every SMS app on the phone, so a message deleted here is deleted everywhere.

1. Update over the installed version, as a **release build**: conversations, archive, drafts, pinned conversations and
   scheduled messages are all still there.
2. If the bin was in use: its messages are back in their conversations, and in the right order.
3. Delete one message, then a whole conversation: one question each, and they stay deleted after the app is reopened.
4. Settings: no recycle bin group between "Archive" and "Security".
5. Escale's message widget and search still show conversations and find messages.

## Next step

Merge after the test, raise the version, and publish with the note about messages coming back.
