CoolReader 3 - original project notes
=====================================

(c) Vadim Lopatin and contributors, 1998-2020

Rovka Reader is based on CoolReader 3. The original project, with its desktop
frontends (Qt, wxWidgets, e-ink) and their build instructions, is at:

        https://github.com/buggins/coolreader

This repository contains only the Android app and the parts of CoolReader it
needs (the CREngine rendering library and the third-party libraries). The
desktop frontends, the Debian packages and the RTF / DOC / CHM format support
(with the antiword and chmlib libraries) have been removed.

This program is free software; you can redistribute it and/or modify it under
the terms of the GNU General Public License as published by the Free Software
Foundation; either version 2 of the License, or (at your option) any later
version. Rovka Reader as a whole is distributed under version 3 - see
NOTICE.md and LICENSE.


Directories
-----------

        crengine         - CREngine (DOM/XML/CSS ebook rendering library) sources
        thirdparty_repo  - third-party library deployment metadata and patches
        thirdparty_tmp   - third-party source packages
        thirdparty_unman - unmanaged third-party libraries
        android          - Android frontend

External dependencies
---------------------

        zlib, libpng, libjpeg, freetype, harfbuzz, fribidi, libunibreak, utf8proc, zstd

The sources are unpacked into thirdparty/ by thirdparty-deploy.sh; see
README.md for the Android build.


Embedded Third Party Components
-------------------------------
* nanosvg (ZLib)
* qimagescale (imlib2, GPLv2, LGPLv3+)
* xxhash (BSD-2)
* coffeecatch (BSD-2)
* Some hyphenation patterns from http://www.hyphenation.org (only patterns under Unlicense, MIT, BSD, MPL, GPLv2, LGPLv2.1)
* Russian hyphenation patterns - https://github.com/laboratory50/russian-spellpack (LGPL)
