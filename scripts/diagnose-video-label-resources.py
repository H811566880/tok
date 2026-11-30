#!/usr/bin/env python3
"""Bounded aapt2 evidence on the runner. Never copies or uploads the host APK."""
import argparse, collections, json, pathlib, re, subprocess, tempfile

MAX_MATCHES, MAX_IDS, MAX_LAYOUTS = 180, 512, 28
QUOTAS = {"string": 80, "layout": 60, "other": 40}
MAX_BLOCK, MAX_XML, MAX_TOTAL = 3600, 48000, 2 * 1024 * 1024
KEY = re.compile(r"effect|sticker|anchor|tag|特效|贴纸|锚点|dog[ _-]?star", re.I)
HEADER = re.compile(r"\bresource (0x[0-9a-fA-F]{8})\s+(\S+)")
XML = re.compile(r"res/[^\s\x22\x27<>]+\.xml")
HEX = re.compile(r"0x7f[0-9a-fA-F]{6}")
parser = argparse.ArgumentParser()
parser.add_argument("--apk", required=True)
parser.add_argument("--aapt2", required=True)
parser.add_argument("--out", required=True)
args = parser.parse_args()
out = pathlib.Path(args.out)
out.mkdir(parents=True, exist_ok=True)
ids = list(dict.fromkeys(HEX.findall((out / "resource-ids.txt").read_text())))
wanted, overflow_ids = set(ids[:MAX_IDS]), max(0, len(ids) - MAX_IDS)
blocks, matched, layouts, total = {}, 0, [], 0
omitted = collections.Counter()
cohorts = collections.Counter()
# Full resources dump stays ephemeral on the runner; upload only the whitelist below.
with tempfile.TemporaryFile(mode="w+", encoding="utf-8") as dump:
    subprocess.run([args.aapt2, "dump", "resources", args.apk], stdout=dump, check=True)
    dump.seek(0)
    current, text, length = None, [], 0
    def consume():
        global matched
        if current is None:
            return
        ident, name = current
        body = "".join(text)
        keyword = KEY.search(name) or KEY.search(body)
        if ident in wanted or keyword:
            cohort = "string" if re.search(r"(?:^|[:/])string/", name) else "layout" if re.search(r"(?:^|[:/])layout/", name) else "other"
            if ident not in wanted and cohorts[cohort] >= QUOTAS[cohort]:
                omitted["keywordBlocks"] += 1
                return
            if ident not in wanted:
                matched += 1
                cohorts[cohort] += 1
            blocks[ident] = {"id": ident, "name": name, "dexReference": ident in wanted,
                             "keyword": bool(keyword), "block": body,
                             "truncated": length > MAX_BLOCK}
    for line in dump:
        h = HEADER.search(line)
        if h:
            consume()
            current, text, length = (h.group(1).lower(), h.group(2)), [], 0
        if current:
            length += len(line)
            if KEY.search(line) and not any(KEY.search(t) for t in text):
                text.append("\n[keyword context] " + line[:600])
            if sum(map(len, text)) < MAX_BLOCK:
                text.append(line[:max(0, MAX_BLOCK - sum(map(len, text)))])
    consume()
id_rank = {v: k for k, v in enumerate(ids)}
ordered = sorted(blocks.values(), key=lambda b: (not b["dexReference"], id_rank.get(b["id"], MAX_IDS), b["id"]))
with (out / "resources.jsonl").open("w", encoding="utf-8") as f:
    for block in ordered:
        encoded = json.dumps(block, ensure_ascii=False) + "\n"
        if total + len(encoded.encode()) > MAX_TOTAL:
            omitted["resourceBytes"] += 1
            continue
        f.write(encoded)
        total += len(encoded.encode())
        if re.search(r"(?:^|[:/])layout/", block["name"]):
            layouts.extend(sorted(set(XML.findall(block["block"]))))
missing = sorted(wanted - blocks.keys())
layout_queue = collections.deque(dict.fromkeys(layouts))
seen, manifest = set(), []
layout_dir = out / "layouts"
layout_dir.mkdir(exist_ok=True)
while layout_queue and len(seen) < MAX_LAYOUTS:
    path = layout_queue.popleft()
    if path in seen:
        continue
    seen.add(path)
    with tempfile.TemporaryFile() as xml:
        subprocess.run([args.aapt2, "dump", "xmltree", args.apk, "--file", path], stdout=xml, check=True)
        size = xml.tell()
        xml.seek(0)
        data = xml.read(MAX_XML)
    name = "%02d-%s.txt" % (len(manifest), pathlib.PurePosixPath(path).name)
    (layout_dir / name).write_bytes(data)
    refs = sorted(set(HEX.findall(data.decode("utf-8", errors="replace"))))
    manifest.append({"path": path, "file": "layouts/" + name, "truncated": size > MAX_XML, "resourceRefs": refs})
    for ident in refs:
        block = blocks.get(ident)
        if block and re.search(r"(?:^|[:/])layout/", block["name"]):
            layout_queue.extend(sorted(set(XML.findall(block["block"])) - seen))
omitted["dexIds"] = overflow_ids
omitted["layouts"] = len(set(layout_queue) - seen)
report = {"resourceBlocks": len(blocks), "layoutFiles": manifest, "missingDexIds": missing,
          "omitted": dict(omitted), "keywordCohorts": dict(cohorts), "limits": {"dexIds": MAX_IDS, "keywordBlocks": MAX_MATCHES,
          "resourceBytes": MAX_TOTAL, "layouts": MAX_LAYOUTS, "xmlBytesEach": MAX_XML},
          "warning": "Old Trill names are hints only. No effect/root coverage asserted. Truncated evidence is incomplete."}
(out / "resource-summary.json").write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n")
print("VIDEO_LABEL_RESOURCES blocks=%d layouts=%d missingIds=%d omitted=%s" %
      (len(blocks), len(manifest), len(missing), dict(omitted)))
