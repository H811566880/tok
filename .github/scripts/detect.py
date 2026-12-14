"""Compare the newest unaccepted draft with a verified downloadable channel build."""
import hashlib
import json
import os
import re
import subprocess
from pathlib import Path
from rolling import number


def channel():
    package = os.environ['PACKAGE']
    path = Path('latest.apk')
    subprocess.run(['curl', '-fsSL', '--proto', '=https', '--max-time', '240', '--retry', '1',
                    '--max-filesize', '850000000', f'https://d.apkpure.com/b/APK/{package}?version=latest',
                    '-o', str(path)], check=True)
    sdk = sorted(Path(os.environ['ANDROID_HOME'], 'build-tools').glob('*/aapt'))[-1]
    meta = subprocess.check_output([sdk, 'dump', 'badging', path], timeout=45, text=True)
    match = re.search(r"^package: name='([^']+)' .*?versionName='([^']+)'", meta, re.M)
    if not match or match[1] != package:
        raise ValueError('APKPure 包名或格式不匹配')
    number(match[2])
    with path.open('rb') as f:
        sha = hashlib.file_digest(f, 'sha256').hexdigest()
    return [match[2], sha, '']


def choose(pins, draft, remote):
    latest = max(pins, key=number)
    # Only an explicit draft may replace an already accepted version.
    if remote and number(remote[0]) <= number(latest):
        remote = None
    if draft and (not remote or number(draft[0]) >= number(remote[0])):
        return draft
    return remote


def summary(text):
    print(text)
    with open(os.environ['GITHUB_STEP_SUMMARY'], 'a') as f:
        print(text, file=f)


def main():
    pins = json.loads(os.environ['SAMPLES'])
    draft = json.loads(os.environ['CANDIDATE'])
    latest = max(pins, key=number)
    ident, sha = pins[latest]
    baseline = [latest, sha, ident]
    self_test = os.getenv('BASELINE') == 'true'
    only = os.getenv('DRAFT_ONLY') == 'true'
    remote = None
    if not self_test and not only:
        try:
            remote = channel()
            summary('APKPure 可下载版本 ' + remote[0])
        except (OSError, ValueError, subprocess.SubprocessError, IndexError) as error:
            summary('⚠️ APKPure 下载或识别失败，外部版本未知。')
            print('::warning::APKPure unavailable: ' + type(error).__name__)
            if not draft and os.getenv('FORCE') != 'true':
                raise SystemExit('没有新草稿，无法确认渠道是否更新。')
    candidate = None if self_test else choose(pins, draft, remote)
    if not candidate and not self_test and os.getenv('FORCE') != 'true':
        summary('没有可处理的新草稿。' if only else '无更高版本或新草稿。')
        return
    v, digest, asset = candidate or baseline
    source = '自检' if not candidate else ('草稿' if asset else 'APKPure')
    summary(f'{source} · TikTok {v} · SHA-256 `{digest}`')
    with open(os.environ['GITHUB_OUTPUT'], 'a') as out:
        print(f'version={v}\nsha={digest}\nasset={asset}\nrun=yes\naccept={"yes" if candidate else "no"}', file=out)


if __name__ == '__main__':
    main()
