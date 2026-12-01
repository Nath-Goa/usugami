# Security policy

## Supported versions

Only the latest release of Usugami gets security fixes. All three editions (Usugami, Usugami Lite
and Usugami OCR) are covered. Please update before reporting: in Google Play if you got Usugami
there (a release can reach Google Play a little later; the newest version there is fine), or from
https://github.com/Nath-Goa/usugami/releases/latest

## Reporting a vulnerability

Please report security problems privately, not in a public issue:

1. Open the repository's [Security tab](https://github.com/Nath-Goa/usugami/security).
2. Click **Report a vulnerability**, describe the problem and how to reproduce it, and attach a
   sample file if one is needed.

You'll get a reply as soon as possible. Usugami is maintained by one person, so please allow a few
days. Fixes ship in a new release, and you'll be credited in the advisory unless you'd rather not
be.

## Scope

In scope:

- The Usugami app (all three editions) and its source code in this repository: for example, a crafted
  image or PDF that makes Usugami crash in a way another app can exploit, read files it shouldn't,
  or leak data from one file into another.
- Anything that lets another app on the phone read Usugami's private files or the files you work on.
- The release process: the GitHub Actions workflows, signing and published APKs.

Out of scope (please report these to their own projects):

- Bugs in Google ML Kit, Google Play services, Android itself or the PDF viewer you open files
  with.
- Problems that need a rooted or already compromised phone.
- Copies of Usugami from anywhere other than this repository's releases, Usugami's own F-Droid
  repository (which serves the same APKs) and
  [Usugami on Google Play](https://play.google.com/store/apps/details?id=io.github.nath_goa.usugami).
  For an APK, check the signing certificate (see the README) to make sure you have the real app.
