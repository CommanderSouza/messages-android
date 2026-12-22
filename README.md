# Messages

Messages sends and receives the SMS and MMS of an Android phone. It is a fork of
[Fossify Messages](https://github.com/FossifyOrg/Messages), made to look and work as one with
[Escale](https://git.disroot.org/souzaricardo/escale), a launcher,
[Contacts](https://git.disroot.org/souzaricardo/contacts-android) and
[Phone](https://git.disroot.org/souzaricardo/phone-android). It has no internet permission: Android itself carries MMS.

<img src="docs/screenshot.png" alt="Messages: the conversations, and one of them in the dark theme" width="620">

## Features

- **SMS and MMS**, alone or in groups, with photos, videos, audio, files and contacts, and two SIM cards.
- **Scheduled messages**, sent at the time you pick, with their attachments.
- **Notifications** with the sender's name and picture, a reply field and "Mark as Read". The conversation on the
  screen sends none.
- **Archive, recycle bin, pinned conversations** and search.
- **Blocked numbers and words**, and a PIN, pattern or fingerprint for the app.
- **Export and import** of all messages.
- **Private contacts** from Contacts, by name, if you allow it there.
- **Colours and corners** from Escale when it is the launcher, else the phone's dynamic colours. Notifications have
  them too.
- **In Escale**: a widget with the latest conversations, and conversations and messages in the search. What is
  archived, blocked or in the recycle bin is never shared, and nothing is while the whole app has a lock.

What differs from Fossify Messages: the look above, Material Symbols icons, a new icon and name, and no colour
settings, donation pages or rating prompts. The rest follows its releases.

## Set up

Open it once and make it the default SMS app when it asks. Scheduled messages also need Android's "Alarms &
reminders" permission, which it asks for with the first one. Install Contacts too for private contacts.

## Build

```sh
git clone --recurse-submodules https://git.disroot.org/souzaricardo/messages-android.git
cd messages-android
mise exec -- gradle assembleDebug
```

`commons/` is [escale-commons](https://git.disroot.org/souzaricardo/escale-commons), a fork of Fossify's shared
library, built together with the app. `fish tools/release.fish` publishes the version in `gradle.properties`,
signed with the key in `~/.secrets/`.

## License

GPL-3.0-or-later. See [LICENSE](LICENSE).

## Credits

- [Fossify Messages and Commons](https://github.com/FossifyOrg) (GPL-3.0) by Naveen Singh and everyone who
  helps: nearly all of this app.
- [Simple SMS Messenger](https://github.com/SimpleMobileTools/Simple-SMS-Messenger) (GPL-3.0) by Tibor Kaputa: where
  Fossify's began.
- [Material Symbols](https://github.com/google/material-design-icons) (Apache-2.0): the icons.
- The libraries both use are listed in the app, under About, Third-party licences.
