"""Pin accepted draft attachments by ID and SHA. Only retire previously accepted IDs."""
import base64
import json
import os
import re
import subprocess
import sys
from pathlib import Path
from rolling import number, select

REPO = 'repos/H811566880/tok'
STATE = '/contents/.github/toki-window.json'
LFS = '48.2.1'


def api(path, *args):
    data = subprocess.check_output(['gh', 'api', REPO + path, *args])
    return json.loads(data) if data else None


def releases():
    pages = api('/releases?per_page=100', '--paginate', '--slurp')
    return [r for page in pages for r in page if r['draft']]


def index(rows):
    return {a['id']: (r, a) for r in rows if r['draft'] for a in r['assets']
            if a['state'] == 'uploaded' and a['name'].lower().endswith('.apk')
            and re.fullmatch('sha256:[a-f0-9]{64}', a.get('digest') or '')}


def validate(state, rows):
    window, pins = state['window'], state['samples']
    if len(window) != 6 or set(pins) != set(window) - {LFS}:
        raise ValueError('支持名单与样本清单不一致')
    if len({x[0] for x in pins.values()}) != len(pins):
        raise ValueError('重复附件编号')
    assets = index(rows)
    for v, dex in window.items():
        number(v)
        if not re.fullmatch('[a-f0-9]{64}', dex):
            raise ValueError('Invalid DEX fingerprint')
    for v, (ident, sha) in pins.items():
        if ident not in assets or assets[ident][1]['digest'] != 'sha256:' + sha:
            raise ValueError('已验收的草稿附件缺失或变化 ' + v)
    return assets


def draft(state, rows):
    assets = validate(state, rows)
    latest = max(state['window'], key=number)
    accepted = state['samples'][latest]
    options = []
    for ident, (release, asset) in assets.items():
        match = re.fullmatch(r'tiktok-([0-9]{1,3}\.[0-9]{1,3}\.[0-9]{1,3})', release['tag_name'] or '')
        if not match or not 0 < asset['size'] <= 850000000:
            continue
        v, sha = match[1], asset['digest'][7:]
        if number(v) < number(latest) or str(ident) in state['retired']:
            continue
        if number(v) == number(latest) and (v != latest or ident <= accepted[0] or sha == accepted[1]):
            continue
        options.append((number(v), ident, v, sha))
    if options:
        _, ident, v, sha = max(options)
        return [v, sha, ident]
    return None


def advance(state, rows, window, version, sha, ident):
    assets = validate(state, rows)
    if number(version) < max(map(number, state['window'])) or window != select(state['window'], version, window[version]):
        raise ValueError('过期或不一致的候选名单')
    release, asset = assets[ident]
    if release['tag_name'] != 'tiktok-' + version or asset['digest'] != 'sha256:' + sha:
        raise ValueError('候选附件发生变化')
    pins = {v: pair for v, pair in state['samples'].items() if v in window}
    pins[version] = [ident, sha]
    retired = {}
    for v, pair in state['samples'].items():
        if pins.get(v) != pair:
            old, digest = pair
            retired[str(old)] = [assets[old][0]['id'], digest, v]
    result = dict(window=window, samples=pins, retired=retired)
    validate(result, rows)
    return result


def prune(state, blob, rows):
    assets = validate(state, rows)
    for key, (rid, sha, v) in state['retired'].items():
        ident = int(key)
        if ident in {pair[0] for pair in state['samples'].values()}:
            raise ValueError('拒绝清理在用附件')
        if ident not in assets:
            continue
        path = f'/releases/assets/{ident}'
        release = api(f'/releases/{int(rid)}')
        if not release['draft'] or not any(a['id'] == ident and a['digest'] == 'sha256:' + sha
                and a['url'] == 'https://api.github.com/' + REPO + path for a in release['assets']):
            raise ValueError('草稿变化，停止清理')
        if api(STATE + '?ref=main')['sha'] != blob:
            raise ValueError('支持名单变化，停止清理')
        print('移除已退出支持的附件', v, ident)
        api(path, '-X', 'DELETE')


def main():
    if os.environ['GITHUB_REPOSITORY'] != REPO[6:] or os.environ['GITHUB_REF'] != 'refs/heads/main':
        raise ValueError('Only main may manage samples')
    current = api(STATE + '?ref=main')
    local = Path('.github/toki-window.json').read_bytes()
    if base64.b64decode(current['content']) != local:
        raise ValueError('名单已变化，请用最新 main 重新运行')
    state = json.loads(local)
    rows = releases()
    candidate = draft(state, rows)
    if sys.argv[1] == 'inventory':
        with open(os.environ['GITHUB_OUTPUT'], 'a') as out:
            print('samples=' + json.dumps(state['samples']), file=out)
            print('candidate=' + json.dumps(candidate), file=out)
        if os.getenv('CLEAN') == 'true':
            prune(state, current['sha'], rows)
        return
    if sys.argv[1] != 'commit':
        raise ValueError('Unknown operation')
    v = os.environ['VERSION']
    result = advance(state, rows, json.loads(os.environ['WINDOW']), v, os.environ['SHA'], int(os.environ['IDENT']))
    content = base64.b64encode((json.dumps(result, indent=2) + '\n').encode()).decode()
    saved = api(STATE, '-X', 'PUT', '-f', 'branch=main', '-f', 'sha=' + current['sha'],
                '-f', 'message=ci: accept verified TikTok ' + v, '-f', 'content=' + content)
    prune(result, saved['content']['sha'], releases())


if __name__ == '__main__':
    main()
