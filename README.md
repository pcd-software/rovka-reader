# Rovka Reader

An e-book reader for Android, based on **CoolReader 3**.

**Get it on Google Play:** <https://play.google.com/store/apps/details?id=ro.pcd.rovka>

Rovka Reader keeps the CoolReader rendering engine (crengine) and gives it a new,
simplified interface: a personal library (books are copied into the app with the
system file picker – no storage permission needed), favorites, series and
authors, reading states, a library search, online OPDS catalogs, text-to-speech,
bookmarks and notes, reading statistics, backup and restore, and a built-in help
screen. The app is available in English and Hungarian.

Supported formats: EPUB, FB2 / FB3, MOBI / AZW / PRC, DOCX, ODT, HTML, TXT,
PDB, PML, TCR, and zipped books.

## License

Rovka Reader is free software: **GNU General Public License, version 3**
(see `LICENSE`). It is a modified version of CoolReader 3, © 1998–2020
Vadim Lopatin and contributors (GPLv2 or later); the modifications are
© 2026 pcd. Details: `NOTICE.md`.

The name "Rovka Reader" and the logo are not covered by the GPL – see
`TRADEMARKS.md` before publishing a fork.

Third-party components keep their own licenses: see the "Embedded Third Party
Components" section of `README.coolreader.md`, the `thirdparty_repo/` metadata,
and the license files inside the third-party source packages.

## Building (Android)

Requirements: Android Studio (recent), Android SDK 36, NDK 23.1.7779620,
CMake, JDK 17, and a bash shell (on Windows: Git Bash).

1. Unpack the third-party library sources (freetype, harfbuzz, fribidi,
   libpng, libjpeg, zlib, zstd, libunibreak, utf8proc) into `thirdparty/`:

       ./thirdparty-deploy.sh

   The source packages are in `thirdparty_tmp/`; versions, checksums and
   patches are in `thirdparty_repo/`.

2. Open the `android` directory as a project in Android Studio.

3. Build the `app` module (`debug` or `release`). The version comes from
   `android/version.properties`.

The application ID is `ro.pcd.rovka`. If you publish your own build, please
change it and use your own name and icon (see `TRADEMARKS.md`).

## Repository layout

    android/          Android app (Java sources, resources, JNI, Gradle build)
    crengine/         CREngine: the document rendering library (C++)
    thirdparty_repo/  third-party library metadata and patches
    thirdparty_tmp/   third-party source packages
    thirdparty_unman/ unmanaged third-party sources (nanosvg, qimagescale)
    icons_src/        icon sources (SVG)
    branding/         Rovka Reader logo and store icon (see TRADEMARKS.md)

Notes on the original CoolReader project (its authors, the parts removed
from this repository, and the embedded third-party components) are in
`README.coolreader.md`.
