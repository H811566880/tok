#!/usr/bin/env python3
"""Bounded aapt2 evidence on the runner. Never copies or uploads the host APK."""
import argparse, collections, json, pathlib, re, subprocess, tempfile, zipfile

MAX_MATCHES, MAX_IDS, MAX_LAYOUTS = 180, 768, 40
QUOTAS = {"string": 80, "layout": 60, "other": 40}
MAX_BLOCK, MAX_XML, MAX_TOTAL = 8000, 131072, 4 * 1024 * 1024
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
        keyword = False
        if ident in wanted or re.search(r"(?:^|[:/])layout/", name):
            cohort = "string" if re.search(r"(?:^|[:/])string/", name) else "layout" if re.search(r"(?:^|[:/])layout/", name) else "other"
            if False:
                omitted["keywordBlocks"] += 1
                return
            if ident not in wanted and keyword:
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
ordered = sorted([b for b in blocks.values() if b["id"] in wanted], key=lambda b: (not b["dexReference"], id_rank.get(b["id"], MAX_IDS), b["id"]))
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
# Search runner-owned binary layout XML for exact resource references first.
# This is only a cheap prefilter; aapt2 text is the evidence and may reject hits.
focus = {0x7f0a2d20,0x7f0a89bc,0x7f0a9592,0x7f0a1aee,0x7f0a1af3,
         0x7f0a3d7f,0x7f0a0a09,0x7f0a2fac,0x7f0a1553,0x7f0a1698,
         0x7f0aa139,0x7f0aa138,0x7f0a1711,0x7f0a1710,0x7f0a3d87,0x7f0a2f35}
story_focus = {0x7f0aa139,0x7f0aa138,0x7f0a1711,0x7f0a1710,0x7f0a3d87,0x7f0a2f35}
layout_paths = sorted(set(p for b in blocks.values() if re.search(r'(?:^|[:/])layout/', b['name']) for p in XML.findall(b['block'])))
layout_seed_matches = []
with zipfile.ZipFile(args.apk) as archive:
    available = set(archive.namelist())
    for path in layout_paths:
        if path not in available: continue
        raw = archive.read(path)
        hits = {v for v in focus if v.to_bytes(4,'little') in raw}
        if hits:
            layout_seed_matches.append({'path':path,'prefilterIds':['0x%08x'%v for v in sorted(hits)],'story':bool(hits & story_focus)})
layout_seed_matches.sort(key=lambda item:(not item['story'],-len(item['prefilterIds']),item['path']))
layouts = [item['path'] for item in layout_seed_matches] + layouts
(out / 'layout-prefilter.json').write_text(json.dumps({'candidateCount':len(layout_seed_matches),'layouts':layout_seed_matches,'note':'Binary exact-word candidates only; inspect aapt2 output to confirm.'},indent=2))
missing = sorted(wanted - blocks.keys())
priority_paths = ['res/b/f2e.xml','res/b/f1a.xml','res/b/f23.xml','res/b/c48.xml','res/b/cvs.xml','res/b/b65.xml','res/b/b5t.xml']
layout_queue = collections.deque(dict.fromkeys(priority_paths + layouts))
seen, manifest = set(), []
xml_total = 0
MAX_XML_TOTAL = 4 * 1024 * 1024
layout_dir = out / "layouts"
layout_dir.mkdir(exist_ok=True)
while layout_queue and len(seen) < MAX_LAYOUTS and xml_total < MAX_XML_TOTAL:
    path = layout_queue.popleft()
    if path in seen:
        continue
    seen.add(path)
    with tempfile.TemporaryFile() as xml:
        subprocess.run([args.aapt2, "dump", "xmltree", args.apk, "--file", path], stdout=xml, check=True)
        size = xml.tell()
        xml.seek(0)
        data = xml.read(min(MAX_XML, MAX_XML_TOTAL - xml_total))
        xml_total += len(data)
    name = "%02d-%s.txt" % (len(manifest), pathlib.PurePosixPath(path).name)
    (layout_dir / name).write_bytes(data)
    refs = sorted(set(HEX.findall(data.decode("utf-8", errors="replace"))))
    manifest.append({"path": path, "file": "layouts/" + name, "truncated": size > len(data), "resourceRefs": refs})
    for ident in refs:
        block = blocks.get(ident)
        if block and re.search(r"(?:^|[:/])layout/", block["name"]):
            layout_queue.extend(sorted(set(XML.findall(block["block"])) - seen))
omitted["xmlTotalBytes"] = int(xml_total >= MAX_XML_TOTAL)
omitted["dexIds"] = overflow_ids
omitted["layouts"] = len(set(layout_queue) - seen)
report = {"resourceBlocks": len(blocks), "layoutFiles": manifest, "missingDexIds": missing,
          "omitted": dict(omitted), "keywordCohorts": dict(cohorts), "limits": {"dexIds": MAX_IDS, "keywordBlocks": MAX_MATCHES,
          "resourceBytes": MAX_TOTAL, "layouts": MAX_LAYOUTS, "xmlBytesEach": MAX_XML},
          "warning": "Targeted author User Story resource evidence only. Truncation never proves absence."}
(out / "resource-summary.json").write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n")
print("VIDEO_LABEL_RESOURCES blocks=%d layouts=%d missingIds=%d omitted=%s" %
      (len(blocks), len(manifest), len(missing), dict(omitted)))
