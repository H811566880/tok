# Third-party notices

Toki uses the following open-source projects. Their respective licenses remain
in effect for their code and binary distributions.

- AndroidX and Jetpack Compose, licensed under the Apache License 2.0.
  <https://github.com/androidx/androidx>
- Kotlin and the Compose compiler plugin, licensed under the Apache License 2.0.
  <https://github.com/JetBrains/kotlin>
- libxposed API and service libraries, licensed under the Apache License 2.0.
  <https://github.com/libxposed/api>
- Gradle Wrapper, licensed under the Apache License 2.0.
  <https://github.com/gradle/gradle>
- Guava, licensed under the Apache License 2.0.
  <https://github.com/google/guava>
- dexlib2 (smali), licensed under the BSD 3-Clause License.
  <https://github.com/JesusFreke/smali>
- DexKit 2.0.7, distributed under LGPL-3.0 and Apache-2.0 as declared in its Maven metadata.
  Source for the unmodified dependency: <https://github.com/LuckyPray/DexKit/tree/2.0.7>.
  License texts: <https://www.gnu.org/licenses/lgpl-3.0.html> and
  <https://www.apache.org/licenses/LICENSE-2.0>.
- FlatBuffers Java, licensed under the Apache License 2.0.
  <https://github.com/google/flatbuffers>
- Rikka cxx 1.2.0 (Android C++ runtime packaging).
  <https://github.com/RikkaW/ndk-cxx>

Test-only dependencies include JUnit 4 (Eclipse Public License 1.0),
Robolectric (MIT), AndroidX Compose test libraries (Apache License 2.0),
and JSON-java (public domain). They are not packaged as test frameworks in
the release APK.

Toki is an independent project. Its source code is original work by MeiYongAI
and is licensed under the MIT License; it contains no third-party source code.
The 0.x `com.seepd.toki` module predates the 1.0.0 rewrite. See the changelog
for details.

The Apache License 2.0 text is available at
<https://www.apache.org/licenses/LICENSE-2.0>.


## Offline Twemoji country/region flags

- Component: Twemoji (Twitter Emoji) graphics, by Twitter, Inc., Jason Sofonia,
  Justine De Caires, and the Twemoji contributors.
- Source: <https://github.com/jdecked/twemoji>, pinned commit
  `b6b55fef1e8636b540a6d016a4729ca8cdf2e60b`.
- Included: all 259 regional-indicator-pair country/region PNGs from
  `assets/72x72/1f1??-1f1??.png`, packaged offline as
  `app/src/main/assets/toki-flags/{UPPERCASE_CODE}.png` (72 x 72).
- Graphics license: **Creative Commons Attribution 4.0 International
  (CC-BY-4.0)**, <https://creativecommons.org/licenses/by/4.0/>. The upstream
  README and `LICENSE-GRAPHICS` explicitly apply this license to graphics;
  the upstream code's MIT license does not replace the graphics license.
- Upstream copyright notices: Copyright (c) 2022–present Jason Sofonia &
  Justine De Caires; Copyright (c) 2014–2021 Twitter.
- Attribution and full license texts are bundled under
  `app/src/main/assets/toki-flags/`: `ATTRIBUTION.txt`,
  `LICENSE-TWEMOJI-GRAPHICS-CC-BY-4.0.txt`, and
  `LICENSE-TWEMOJI-CODE-MIT.txt` (upstream copyright/code-license reference;
  no Twemoji code is included). `manifest.json` records every code's exact
  source path, pinned revision, original Git blob SHA, SHA-256, and size.
- Changes: selection and filename/path mapping only; all PNG bytes and flag
  designs are unmodified upstream originals. No runtime download or generic
  replacement flag is part of this bundle.
- Provided AS IS without warranties. Twemoji does not guarantee the latest
  legally prescribed flag design or authoritative political descriptions for
  every country/region. Inclusion and codes do not express recognition,
  sovereignty, territorial status, or endorsement. No designs were changed
  to impose a political classification. Other laws and rights may apply.
