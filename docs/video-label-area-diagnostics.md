# 48.0.2 video label area: opt-in runner diagnostics

This is candidate evidence, not a production hook or proof of a labels-only root.
The requested Chinese 视频页面 is LayoutCleanupSection / LayoutGroup.SIDE
(layout_side), not the immersive VideoDisplayCard. This change adds no UI.

## Authorized invocation (runner only)

Use Build workflow_dispatch with diagnostics=true at the exact diagnostics commit.
The existing private sample download remains unchanged. This patch does not dispatch
Actions. The ordinary verification/build step still runs unchanged after diagnostics.

Equivalent commands on that runner after the existing sample retrieval:

```sh
OUT="$RUNNER_TEMP/video-label-area"
./gradlew :app:diagnoseVideoLabelArea -PvideoLabelDiagnostics=true -PvideoLabelOut="$OUT" --console=plain
python3 scripts/diagnose-video-label-resources.py --apk validation/feed/tiktok-global-48.0.2.apk --aapt2 "$ANDROID_HOME/build-tools/37.0.0/aapt2" --out "$OUT"
```

Optional Gradle property: `-PvideoLabelApk=/runner/path/sample.apk`.
Without videoLabelOut, output is root `build/diagnostics/video-label-area`.
The helper is a main class in the test source set, not a JUnit test. Normal test
selection is untouched; no new test identity, skip, exclusion or sample assumption.
The explicit task fails on missing sample or the wrong expected DEX identity.

## Evidence

- `dex-evidence.jsonl`: exact unnormalized class/field/method refs, superclass,
  seed presence, discovered owner list, bounded supporting maker/binding owners,
  inherited getContentView/getContainerView/rootView declaration resolution,
  instruction index/code-unit address, opcode, registers, invoke registers,
  branch target, string/numeric literals and resource IDs. Instruction gaps and
  method-truncated records are not a complete CFG or an inferred binding contract.
- `resource-ids.txt`: critical tag/maker IDs first, then remaining selected IDs.
- `resources.jsonl`: ID -> resource name/config/value/path blocks, effect/sticker/
  anchor/tag string and layout discovery (including Chinese keywords).
- `resource-summary.json`: missing IDs, limits, truncation and layout manifest;
  `layouts/*.txt`: bounded aapt2 xmltree output; original res/...xml path in manifest.

Workflow artifact `tok-video-label-area-diagnostics` retains only these files for
7 days. Full aapt2 resources dump is an ephemeral runner tempfile. Neither host APK,
DEX buffers, full resource table nor module source tree is part of this artifact.
Log summaries: VIDEO_LABEL_AREA_DIAGNOSTICS and VIDEO_LABEL_RESOURCES.

## Discovery, safety and output limits

Seeds: VideoInfoGenreTagContainerAssem, FcpHighTagAssem, FcpMetaTagAssem,
FcpBottomTagContainerAssem, VideoFeedMultiTagAssem, UpvoteVideoAssemNew.
Also discover feed/cell/anchor/multi effect, sticker, anchor Assem/maker/binder/view,
AboveAnchor boundary, direct dependencies/constructors/fields, derived owners and
a bounded second maker hop. StickerAnchorMaker/EffectAnchorMaker are explicit
hints; old November 25 Trill reports are not 48.0.2 global contracts. Author,
description/caption, music and shared AboveAnchor nodes are marked protected
comparison boundaries, never approved hiding targets.

Only primitive/string snapshots survive visits. No ClassDef/Method/Instruction
or DexBacked buffer is retained across a HostDexIndex.visit callback. Temporary
method/instruction lists exist only while emitting one current class/method.
This deliberately trades bounded repeated sequential DEX passes for low retention.

Limits: 224 name hints (+ forced seeds/controls and derived owners capped at 272),
256 support owners, 1600 methods, 28 methods/type, 96 fields/type; 20 prioritized
instruction windows/method (findViewById gets -8/+18), at most 400 instructions.
DEX JSONL <=22000 rows/12 MiB plus one summary, string snippets <=1800 chars;
resource IDs <=2048 rows, resource mapper uses first 512. Resource keyword quotas
80 string/60 layout/40 other; resources JSONL <=2 MiB; <=28 layouts x 48000 bytes.
Omitted counts and truncated records are explicit: absence is not proof of absence.
Do not hide author/caption/music/shared roots based on a name or inheritance.
Review const -> invoke findViewById argument -> move-result -> cast -> iput and
getContentView/root/layout composition before proposing any production contract.

No host sample was processed and no Java/Gradle/CI execution was performed when
this diagnostic patch was authored. Existing tests and 259 flag assets are untouched.
