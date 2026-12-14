"""Select only managed draft APKs. Historical LFS objects are never rewritten."""
import json, os, re, subprocess, sys
from rolling import number

LEGACY = {801890243: '48.0.2', 822736714: '48.0.4', 832425754: '48.1.3',
          863898150: '48.2.3', 880719893: '48.2.4'}
LFS = '48.2.1'
REPO = 'repos/H811566880/tok'


def select(window, releases):
    if len(window) != 6 or not all(re.fullmatch('[0-9a-f]{64}', x) for x in window.values()):
        raise ValueError('Invalid support window')
    floor = min(map(number, window))
    keep, expired = {}, []
    for release in releases:
        if not release['draft']:
            continue
        for a in release['assets']:
            digest = a.get('digest') or ''
            if a['state'] != 'uploaded' or not re.fullmatch('sha256:[a-f0-9]{64}', digest):
                continue
            ident, sha = a['id'], digest[7:]
            v = LEGACY.get(ident)
            if not v:
                match = re.fullmatch(r'tiktok-(\d+\.\d+\.\d+)-([a-f0-9]{64})-\d+-\d+\.apk', a['name'])
                if not match or match[2] != sha or release['tag_name'] != 'tiktok-'+match[1]:
                    continue
                v = match[1]
            if v in window:
                keep[v] = max(keep.get(v, (0,'')), (ident, sha))
            elif number(v) < floor:
                expired.append((v, release['id'], ident, digest, a['name']))
    if set(keep) != set(window) - {LFS}:
        raise ValueError('Missing supported sample; cleanup stopped')
    return keep, expired


def api(path):
    return json.loads(subprocess.check_output(['gh','api',REPO+path]))


def main():
    if os.environ['GITHUB_REPOSITORY'] != REPO[6:]:
        raise ValueError('Unexpected repository')
    with open('drafts.json') as f:
        releases = [r for page in json.load(f) for r in page]
    with open('window.json') as f:
        window = json.load(f)
    keep, expired = select(window, releases)
    if sys.argv[1] == 'inventory':
        with open(os.environ['GITHUB_OUTPUT'],'a') as out:
            print('samples='+json.dumps(keep,separators=(',',':')),file=out)
        return
    if sys.argv[1] != 'prune' or os.environ['GITHUB_REF'] != 'refs/heads/main':
        raise ValueError('Cleanup only on main')
    for v, rid, ident, digest, name in expired:
        release = api(f'/releases/{rid}')
        path = f'/releases/assets/{ident}'
        if not release['draft'] or not any(a['id']==ident and a['digest']==digest and a['name']==name
                and a['url']=='https://api.github.com/'+REPO+path for a in release['assets']):
            raise ValueError('Draft changed')
        if api('/contents/.github/toki-window.json?ref=main')['sha'] != os.environ['WINDOW_BLOB']:
            raise ValueError('Support window changed')
        print('Retiring',v,name,flush=True)
        subprocess.run(['gh','api','-X','DELETE',REPO+path],check=True)


if __name__ == '__main__':
    main()
