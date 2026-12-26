# OpenPhoneUse privacy policy

Effective December 20, 2026. Applies to the OpenPhoneUse Android app (package `com.phoneuse`), version 1.0.0-beta.1 and later.

OpenPhoneUse is a free, open-source app that lets an AI you choose operate your phone for tasks you ask for. This page says what the app collects, where it goes, and how to remove it. [한국어](ko/PRIVACY.md)

## The short version

- **We have no server.** The OpenPhoneUse developer receives nothing from the app: no account, no analytics, no crash reports, no advertising.
- **What a task needs goes from your phone straight to the AI provider you connected**, such as OpenAI, Anthropic, Google, xAI or a server you set up yourself. That provider handles it under its own privacy policy.
- **Everything else stays on your phone.** Chats, memories, routines and settings are stored in the app's private storage. Android backup is turned off for the app, so they are not copied to a cloud backup.

## What leaves your phone, and to whom

| Who receives it | What | When |
|---|---|---|
| **The AI provider you connected** | Your messages; the text and a screenshot of the screens the agent works on; and what the task needs, such as photos or files you attach, file names, contacts, calendar events, texts, notifications, your location or saved memories | Only while it works on a request from you or a routine you set up |
| **OpenAI, if you use Skydive** | Live video of the screen of your other apps, and microphone audio while you talk | Only during a Skydive session you start. Nothing is sent while OpenPhoneUse itself is on screen. See [SKYDIVE.md](SKYDIVE.md) |
| **Google, if you turn on Gemini Live** (experimental, off by default) | Images of the screen and microphone audio | Only during a Gemini Live session you start |
| **OpenStreetMap** | Place searches and the map areas you view | When a place or map is shown |
| **Your phone's speech service** | What you say when you use voice input. Depending on the phone, it may be an online service | When you use the microphone in the app |
| **Services you connect yourself** (connectors such as Google or Notion) | What a task sends to them | When a task uses that connector |
| **The OpenPhoneUse developer** | Nothing | Never |

The AI provider is the one you pick: a ChatGPT plan sign-in or OpenAI API key (OpenAI), Claude (Anthropic), Gemini (Google), Grok (xAI), or an OpenAI-compatible service or server whose address you enter. Read that provider's privacy policy for how it uses and keeps what it receives. With a ChatGPT plan, the app also asks OpenAI for your plan's usage so it can show the 5-hour and weekly bars.

When you tap **추천 받기** (Suggest) in Routines, the app sends the connected model only your confirmed memories, your routine names and recent chat titles.

## The accessibility permission

OpenPhoneUse uses Android's accessibility service to read what is on the screen and to tap, type and scroll in apps. It does this only to carry out tasks you ask for, or routines you set up. The screen content of a task is sent to the AI provider you connected, as described above. The app does not use the accessibility service to collect data for any other purpose.

You can stop a task at any time with **Stop**. The app always asks before payments and security changes it recognises, and asks before sending or deleting unless you asked for exactly that. It never types passwords: it hands that step to you.

## What is stored on your phone

- Chats, attachments you add, memories, routines and settings, in the app's private storage.
- Sign-ins, API keys and connector tokens, encrypted with a key kept in the Android Keystore. They are never written to logs.
- A log of what the app did in the last week, 2 MB at most: steps, times, voice input and errors. Your messages, screen text and keys are not in it, though an error can quote a few words. It leaves the phone only when you share it under **Settings → Advanced → App log**, and you can delete it there. Test builds made from the source code also log screen text and what you asked for; that page says so.

## Your choices

- **Turn off the accessibility service** at any time in Android's **Settings → Accessibility → OpenPhoneUse**.
- **Revoke permissions and sign-ins** in the app under **Settings → Permissions**. It lists the phone permissions the app has and the accounts and keys you connected, and removes each one, or all sign-ins and keys at once.
- **Memory:** see, edit and delete memories in the **Memory** tab, and turn off **Use memory** or **Remember from chats automatically** there.
- **Chat history:** under **Settings → Privacy and data**, choose how long chats are kept, export them, or delete all chats and memory.
- **Delete everything:** uninstalling the app removes everything it stored on the phone. What was already sent to an AI provider or a connected service is kept or deleted under that provider's policy; contact them to remove it.

## Children

OpenPhoneUse is not directed at children.

## Changes

Changes to this policy are made in this file and can be seen in its history on GitHub.

## Contact

Ask questions or report problems by opening an issue at <https://github.com/joungminsung/OpenPhoneUse/issues>. Report security problems privately as described in [SECURITY.md](../SECURITY.md).
