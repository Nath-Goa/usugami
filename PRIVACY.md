# Usugami Privacy Policy

Effective date: 29 December 2026

Usugami is an Android app that turns images, Word documents, PowerPoint presentations, Excel
workbooks and EPUB e-books into PDFs; opens, annotates, prints, splits, merges, reorganizes,
compresses, signs, password-protects, redacts and translates PDFs, fills in PDF forms, and turns
PDFs into images, text, EPUB e-books or Word documents. It works on your phone. It has no ads, no
analytics of its own, no tracking, no accounts and no in-app purchases, and it does not collect,
share or sell any data about you. In Usugami (the main edition, which is not the one on Google
Play), Google's libraries inside the app hand records of their use to Google Play services on your
phone, which may send them to Google (see below).

This policy covers all three editions of Usugami: "Usugami" (the main edition, Usugami.apk, from
GitHub and Obtainium only), "Usugami Lite" and "Usugami OCR". The app called "Usugami" on Google
Play is Usugami OCR, and so is the one in Usugami's F-Droid repository: they have no Translate PDF,
no internet permission and no Google code. The differences that matter for privacy are text
recognition (OCR) and, in the main edition only, Translate PDF and the internet permission its
language packs need, explained below.

## Who is responsible

Usugami is made by Nathan Kumtakar, an independent developer. It is free and open-source software:
https://github.com/Nath-Goa/usugami

Questions or concerns: open an issue at https://github.com/Nath-Goa/usugami/issues. Issues are
public, so please don't include personal details. To report a security problem privately, use
"Report a vulnerability" on the repository's Security tab.

## What Usugami can access

- Only the images, PDFs, Word, PowerPoint and Excel files, and EPUB books you choose. You pick them
  with Android's photo picker or file picker, you share them to Usugami from another app, or you
  open them with Usugami from another app ("Open with"). Android then gives Usugami access to those
  files only, and to a folder you pick to save into (see
  Recent files below). Usugami cannot browse your photos or any other files or folders.
- Usugami asks for no permissions: no storage, camera, location, contacts or microphone access.
  Usugami (the main edition) declares two permissions that Android grants when it installs an app,
  without asking: internet access, and seeing whether the phone is online. They are there only for
  Translate PDF's language packs (see below). Usugami Lite and Usugami OCR declare neither.
- **Take photo** opens your phone's own camera app, which saves just that one photo for Usugami.
  Usugami never uses the camera itself, and the photo stays in Usugami's private working copies
  until you make it into a PDF or remove it.
- Usugami Lite and Usugami OCR have no internet permission, so Android does not let them connect
  to the internet, and they cannot upload your files. Usugami (the main edition) has it only so
  that Android's download manager can download Translate PDF's language packs. Usugami's own code
  opens no connection, and it does not upload your files (see "Translate PDF" below).
- When you save a file, it goes where you choose: the Downloads folder or a folder you pick with
  the system file picker. When you tap Share or Open with another app, the file goes to the app you
  pick, and that app's own privacy policy applies. When you tap Print, the PDF goes to Android's
  print screen and then to the printer or print service you choose there.
- **Tell us what's missing** and **Ask for this tool** let you open an email draft addressed to
  support@usugami.com in your email app or a GitHub Discussions page in your browser. Usugami
  provides an editable prompt and sends nothing automatically. It leaves out your search, file
  names, files, form answers and device details. You decide what to write and whether to send the
  email or post a public discussion. The email app's or GitHub's privacy policy applies there.
- Usugami sometimes asks you to rate it, in a dialog of its own. To know where, it asks Android
  which app installed it: a copy that Google Play installed asks for a rating on Google Play, and
  every other copy for a star on GitHub. Usugami uses the answer for that only and doesn't store
  it, and it stays on your phone. **Rate on Google Play** opens Usugami's page in the Play Store
  app, and **Star on GitHub** opens its repository in your browser or the GitHub app. Usugami sends
  nothing about you along: Google's Privacy Policy (https://policies.google.com/privacy) or GitHub's
  (https://docs.github.com/en/site-policy/privacy-policies/github-general-privacy-statement)
  applies to what you do there. A star on GitHub is public, under your GitHub account, as a rating
  on Google Play is under your Google account (see "Data collection and sharing" below).

## What Usugami stores on your phone

- Working copies: while you work, Usugami keeps copies of the files you picked or opened and the
  files it makes in its private cache on your phone, where other apps can't read them. Usugami
  deletes them automatically once they are no longer needed (for example, when you start over), and
  Android may also clear the cache when storage runs low.
- Signatures: a signature you draw for "Sign PDF" is kept while Usugami is open, in its memory
  and in the screen state Android keeps for it, so you can use it again. It isn't saved in a file
  of its own unless you turn on "Keep my signature on this phone", which is off at first. Usugami
  then keeps the drawing and its ink colour in one file in its private storage on your phone, where
  other apps can't read it. Android's cloud backup and device-to-device transfer don't carry it.
  Usugami doesn't encrypt the file itself (Android's protection of app storage is what covers it)
  or lock it with a password: anyone who can open Usugami on your phone can use the signature. The
  file is deleted when you turn the switch off, when you use "Delete saved signature" in Settings,
  and when you clear Usugami's storage or uninstall it. Turning the switch off leaves the signature
  you are using in place while Usugami is open; "Delete saved signature" forgets that too. PDFs you
  already signed keep their signature.
- Annotate: the text, drawings and shapes you add to a PDF in the reader are kept the same way,
  until you close it, and only end up in the PDF you save. Pictures you add are working copies, as
  above. The file you opened is never changed.
- In **Fill PDF form**, your answers stay on your device, in memory and in the screen state
  Android keeps for Usugami while you work. The PDF you save includes those answers. The
  original stays as it was.
- In **Redact PDF**, the words you look for with Find text, the ID numbers you box with Find ID
  numbers and the boxes stay on your device, in memory and in the screen state Android keeps for
  Usugami, until you put the PDF away. The original stays as it was.
- Passwords you type to open a PDF: from when you type it, and while that PDF is open in a tool or
  the reader, the password is kept in Usugami's memory and in the screen state Android keeps for
  Usugami, which Android may hold on your phone while Usugami is in the background. To show the
  pages, Usugami may also keep a working copy without the password in its private cache. It forgets
  the password when you put the PDF away (for example, by starting over or going back to Home), and
  Android discards the screen state when you close Usugami from the recent apps. It is not saved in
  Recent files.
- **Protect PDF**: the password you type for the new copy is held only in Usugami's memory, until
  the copy is made or you leave the tool. Usugami does not write it to storage, to the screen state
  Android keeps, to a log or to Recent files, and empties both fields when the copy starts. While
  you choose to show the password, Usugami tells Android not to allow screenshots or screen
  recording of Usugami, and only then. A password you show can be selected and copied, which puts
  it on the clipboard. When you tap **Open** on the result to preview the protected copy, Usugami
  asks for the password. What you type there is held only in Usugami's memory, until the pages show
  or you cancel. Usugami does not write it to storage, to the screen state Android keeps or to a
  log, and asks again each time. To show the pages, it keeps a working copy without the password in
  its private cache while the preview is open, and deletes it when you close the preview or, if
  Usugami was stopped first, the next time it starts. If you later open the saved copy in a tool or
  the reader, the password you type then is kept as described above.
- Settings: your last choices (such as page size, margins and compression level), stored
  privately on your phone.
- The request to rate Usugami: whether you answered it for good, by opening the page to rate or
  star Usugami or by choosing "Don't ask again", so that Usugami doesn't ask again. It is one yes
  or no, stored privately on your phone: not which of the two you chose, and not whether you rated
  or starred, which Usugami can't see.
- Recent files: the name, type, size and place of the last 50 files you saved with Usugami, and
  when you saved them, stored privately on your phone so you can open and share them again from
  Home. For a copy made with Protect PDF, and for a PDF with a password that you save to Downloads
  from the reader, it also remembers that the file has a password, never the password, so that
  Print is not offered. Usugami can read the files it saved to Downloads without any permission.
  For a file saved with "Save as", Usugami keeps Android's permission to read that file while it
  is on the list. For files saved into a folder you picked, it keeps Android's permission to read
  that folder, and what is in it, while one of them is on the list, and uses it only to open,
  share and check on those files. Usugami gives each permission back once no file on the list
  needs it.
- Language packs (Usugami, the main edition): the packs Translate PDF has downloaded, about 45 MB
  each once unpacked, in Usugami's private storage. Beside them, Google's libraries keep a random
  identifier ML Kit makes for this installation, the packs' checksums and a database of usage
  events. Google's ML Kit data disclosure lists identifiers of this kind among what ML Kit collects
  with its usage records (see "Translate PDF" below). They keep no Firebase identifier, token or
  settings.
- Usugami excludes its data from Android's cloud backup and device-to-device transfer.

Usugami stores nothing anywhere else, and it has no servers. Outside Usugami's own storage, two
things on your phone hold traces of its use in Usugami (the main edition): the phone's system log
holds, for a while, the text Translate PDF translated and the translation (see "Translate PDF"
below), and Google Play services keeps the text-recognition models and receives the usage records
Google's libraries hand it (see "Text recognition" and "Translate PDF" below).

## Text recognition (OCR)

Text recognition is optional. It only runs when you turn on "Make text searchable (OCR)" while
converting images, or "Read pages without text" in PDF to images or text, PDF to EPUB or PDF to
Word, or, in the main edition, when Translate PDF comes to a scanned page. The recognition itself happens on your phone. Your
images and the recognized text are never sent to Google or anyone else. How it works depends on
the edition.

### Usugami (the main edition)

- Text recognition uses Google ML Kit, a library made by Google, and runs through Google Play
  services, a separate app from Google that is installed on most Android phones.
- The first time you use a text language, Google Play services downloads Google's text-recognition
  model for it (one model covers English, French, Spanish, German, Portuguese, Indonesian and
  Italian; Hindi has its own). This needs an internet connection at that time. Google Play
  services then keeps the model for later use; if it removes a model, it downloads it again the
  next time you use that language. Google Play services does these downloads, not Usugami, and
  Google's Privacy Policy applies to them: https://policies.google.com/privacy
- To download and run text recognition, Google's libraries inside Usugami talk to Google Play
  services on your phone. Google Play services may report to Google how these Google APIs were
  used (for example, whether a call succeeded).
- According to Google's ML Kit data disclosure, ML Kit may also collect diagnostic and usage
  information about the ML Kit feature, such as device and app information and performance
  metrics, and send it to Google:
  https://developers.google.com/ml-kit/android-data-disclosure
- Your images and the recognized text are not part of any of this.
- Usugami disables (unregisters) the part of Google's library that would upload ML Kit's metrics
  from inside Usugami, so those metrics are dropped. Google Play services is a separate app, and
  what it sends is covered by Google's policies, not by Usugami.
- Everything else in Usugami (the reader, images, Word, PowerPoint, Excel and EPUB to PDF, and all
  the PDF tools but Translate PDF) works without Google Play services and without internet.

### Usugami OCR

- Text recognition is open source and built into the app, models included: PaddleOCR's PP-OCRv5
  models, run on your phone's processor by Tencent's ncnn. It works with no internet connection and
  doesn't need Google Play services.
- The page images are read in the app's memory and only the recognized text is kept, as the PDF's
  invisible text layer, in the text file PDF to images or text makes, or in the e-book or Word
  document PDF to EPUB or PDF to Word makes. Nothing is sent anywhere or stored anywhere else.
- Usugami OCR contains no Google libraries and makes no network connections at all.

### Usugami Lite

- Usugami Lite has no text recognition. It contains no Google libraries and makes no network
  connections at all.

## Translate PDF (Usugami, the main edition, only)

Translate PDF makes a copy of a PDF in another language. It is only in Usugami, the main edition;
Usugami Lite and Usugami OCR don't have it, its permission or its Google code.

- **On your phone.** The translating is done on your phone, by Google ML Kit's translation library
  inside Usugami. The PDF, its text and the translation are not sent to Google or anyone else. The
  PDF's language is also worked out on the phone, by a library whose model is built into the app.
- **Language packs.** Translating from or into a language needs that language's pack; English is
  built in. The first time a translation needs a pack, Usugami asks you first. If you agree,
  Android's download manager, a part of Android outside Usugami, downloads it from Google's
  servers: about 40 MB, once per language. As with any download, Google's servers receive the
  request, which comes from your phone's internet address and names the language pack being
  downloaded, and Google's Privacy Policy applies to it: https://policies.google.com/privacy. Android counts the download as Usugami's in its data
  usage. If you cancel, the download stops and a pack that hadn't finished is removed. A pack then
  stays on your phone, and translating needs no internet, until you delete it under Language packs
  on Translate PDF's screen.
- **Why the internet permission.** Android's download manager only downloads for an app that has
  the internet permission, so Usugami has it. Seeing whether the phone is online lets Usugami tell
  you, before and during a download, when there is no connection.
- **Usugami itself opens no connection.** From the moment Usugami starts, its own process refuses
  to open any web address, to any server. Google's translation library would otherwise register
  itself with Google's Firebase service and fetch settings from it; those attempts are refused
  inside the app before any connection is made, and the network library the registration would
  use is left out of Usugami. A recording of the network traffic of Usugami's release build, made
  on an emulator, showed traffic only while a pack downloaded, from Google's download servers, and
  none when translating again, hours or days later, offline or left idle.
- **Usage records.** As with text recognition, using the translation library hands a record of its
  use to Google Play services on your phone, which may send it to Google. According to Google's ML
  Kit data disclosure (above), such records can hold, among other things, the phone's maker, model
  and Android version, the app's name and version, identifiers for the device and for this
  installation, how much text went in and out and how long it took, and, for Translate PDF, the
  languages chosen and the language detected. What Google Play services sends is covered by
  Google's policies, not by Usugami.
- **The system log.** Google's translation library writes the text it translates, and the
  translation, into the phone's system log. Other apps you install can't read the system log, but
  a computer connected to the phone for USB debugging can, and so can a bug report made on the
  phone, which you might send to someone. Android keeps the log in memory, where newer lines
  replace older ones, and on most phones a restart clears it. Usugami keeps the Java code of
  Google's libraries from writing debug and info messages (their warnings and errors, which hold no
  text, stay), but not these lines, which come from the library's native code: silencing them would
  take native code of Usugami's own, and only Android 11 and newer allow it.
- **Scanned pages** are read with text recognition first, as described above for the main edition,
  including its own first download through Google Play services.

If you want no network use of any kind, install Usugami OCR or Usugami Lite.

## Data collection and sharing

Usugami does not collect personal data. It has no analytics or crash reporting of its own, no
advertising IDs and no accounts; in Usugami (the main edition), what Google's libraries hand to
Google Play services is described above. The developer receives nothing from the app and cannot
see what you do with it.

If you install Usugami from Google Play, Google Play shows the developer figures and reports that
Google collects itself, not through any code in Usugami:

- How many people install and uninstall the app, counted by country, language, mobile network,
  kind of phone, Android version and version of Usugami, and how people found its page on Google
  Play. These are totals.
- From phones set to share usage and diagnostics with Google: reports of crashes and freezes,
  grouped by cause, and figures on how the app runs, such as how fast it starts and how much memory
  and battery it uses. A crash report gives technical details, such as the name of the error, where
  in the code it happened, the version of Usugami and the phone's model and Android version. The
  contents of your files are not part of it, but an error message can sometimes include a file's
  name.
- A rating or review you leave on Google Play is public, under the name and picture of your Google
  account. With it, Google Play can show the developer the kind of phone and the versions of
  Android and Usugami it came from.

None of this tells the developer who you are, apart from the name on a rating or review you choose
to leave. Google's Privacy Policy covers what Google Play collects:
https://policies.google.com/privacy

## Children

Usugami does not collect personal information from anyone, including children.

## Keeping and deleting your data

- Working copies are deleted automatically (see above).
- To take a file off the Recent files list, or clear the list, use the Recent files screen (See
  all on Home). The files themselves stay where you saved them.
- To delete everything Usugami stores on your phone, go to Settings > Apps > Usugami > Storage and
  tap "Clear storage", or uninstall Usugami.
- In Usugami (the main edition), clearing its storage doesn't remove the lines Translate PDF's
  library wrote to the phone's system log; on most phones, restarting the phone does.
- PDFs you saved to Downloads or another folder are your files. They stay until you delete them,
  even if you uninstall Usugami.
- In Usugami (the main edition), the text-recognition models are kept and managed by Google Play
  services. In Usugami OCR they are part of the app and go when you uninstall it.
- In Usugami (the main edition), Translate PDF's language packs stay until you delete them under
  Language packs on its screen, clear Usugami's storage or uninstall it. Installing Usugami OCR
  over Usugami keeps them, and Usugami OCR can't show or delete them: delete them before you
  switch, or clear its storage.

## Changes to this policy

Any change to this policy is made in the file PRIVACY.md in Usugami's public repository, so every
version and change is visible in its history:
https://github.com/Nath-Goa/usugami/commits/main/PRIVACY.md

The effective date at the top changes with each update, and app releases include the version of
the policy that applies to them.
