# Original APK / TikTok 48.0.2 adaptation

Baseline of behavior is the user-supplied Toki_1.0.14.apk (SHA-256 694778d5744571455113ea7a3cda7b2277789711cce79bb867e74fc7fb13b4a8), not the previous tok repository feature set. Its rules hash is c401c3021a97fbbc72ae712ab3678ccf496756858faaa05a8cc128e318913024; its nine original profiles and 41 symbols are retained.

Recovered DM behavior: two boolean read gates; scoped message binding with try/finally restoration; self check overridden only when enabled, received-only is off, and inside binding. No setter or server-setting writes were introduced. Original comment bulk translation keeps all three gates, and subtitles keep the blocked/caption/ACL gates.

48.0.2 input SHA-256 b307a0767dbcde335aaa70a09832e888c24212b0541f222d7b5af0743cd27222, 59 DEX. New alternatives appended for COMMENT_TRANSLATION X.07nj; TRANSLATION_REVERSE X.07EQ; DM_TRANSLATE CaptionKevaServiceImpl.LJJLIIIJJIZ; DM_AUTO_TRANSLATE IMTranslationServiceImpl.LJI; DM_TRANSLATE_BIND TextTranslateAssem.zr; DM_SELF_CHECK X.0I8x.LJI. Fingerprints include normalized structure, instruction semantics and static initialization dependencies. Old matching rows remain unchanged. Old profile result maps are preserved; rule fingerprints and integrity metadata are migrated. This metadata migration is not a rescan of old APKs or a runtime certification.

Layout restoration uses the original MainTabStrip HorizontalScrollView field contract, rather than the repository's obsolete LLJJJIL FrameLayout assumption. Photo/video immersive layout supports both the original fourteen-argument result and the observed eleven-argument result in 48.0.2 without skipping the feature.

Validation must run through GitHub Actions. Added tests cover DM scope restoration, configuration isolation and compact photo-result geometry. GitHub unit tests and APK compilation do not establish TikTok runtime behavior; five-feature on-device acceptance remains separate. Do not publish a release/tag until all target fixes are accepted.
