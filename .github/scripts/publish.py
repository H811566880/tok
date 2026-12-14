"""Prepare a candidate, or promote the exact artifact linked in its review issue."""
import base64
import hashlib
import io
import json
import os
import re
import subprocess
import sys
import zipfile
from pathlib import Path

REPO = 'H811566880/tok'
URL = 'https://github.com/' + REPO
BASE = '48.0.2 48.0.4 48.1.3 48.2.1 48.2.3 48.2.4'.split()


def check(ok, reason):
    if not ok:
        raise ValueError(reason)


def api(path, raw=False):
    args = ['gh', 'api', 'repos/' + REPO + '/' + path]
    data = subprocess.check_output(args)
    return data if raw else json.loads(data)


def ordered(values):
    check(len(set(values)) == len(values) == 6 and all(re.fullmatch(r'\d+\.\d+\.\d+', v) for v in values), '版本清单异常')
    return sorted(values, key=lambda v: tuple(map(int, v.split('.'))), reverse=True)


def plan(latest, window, run_number):
    tag = latest['tag_name']
    if tag == 'v1.1':
        previous, patch = BASE, 0
    else:
        match = re.fullmatch(r'v1\.1\.(\d+)', tag)
        check(match, '正式版基线已改变，请复核版本配置')
        patch = int(match[1])
        previous = re.search(r'^支持 TikTok 版本：(.+)$', latest['body'], re.M)[1].strip().split('、')
    old, new = ordered(previous), ordered(window)
    added = [v for v in new if v not in old]
    removed = [v for v in old if v not in new]
    version = f'1.1.{patch+1}'
    lines = [f'## Toki {version} 更新说明', '']
    english = [f'## Toki {version} Release Notes', '']
    if added:
        lines.append('- 新增 TikTok ' + '、'.join(added) + ' 适配。')
        english.append('- Added support for TikTok ' + ', '.join(added) + '.')
    if removed:
        lines.append('- 停止支持 TikTok ' + '、'.join(removed) + '。')
        english.append('- Dropped support for TikTok ' + ', '.join(removed) + '.')
    if new == old:
        lines.append(f'- 更新 TikTok {new[0]} 的适配样本，支持版本不变。')
        english.append(f'- Updated the TikTok {new[0]} build used for compatibility testing. Supported versions are unchanged.')
    lines += ['', '支持 TikTok 版本：' + '、'.join(new), '', '安装后请强行停止并重新打开 TikTok。',
              '本包沿用公开的 AOSP 测试证书，请从本仓库下载并核对 SHA-256。']
    english += ['', 'Supported TikTok versions: ' + ', '.join(new), '',
                'After installation, force stop TikTok and reopen it.', '',
                'This APK uses the public AOSP test key. Download it from this repository and verify its SHA-256 checksum.']
    notes = '\n'.join(lines + ['', '---', ''] + english)
    return dict(base=tag, version=version, code=62+int(run_number), notes=notes)


def prepare():
    env = os.environ
    window = json.loads(Path('supported.json').read_text())
    info = plan(api('releases/latest'), window, env['GITHUB_RUN_NUMBER'])
    gradle = Path('app/build.gradle.kts')
    text = gradle.read_text()
    for key, old, value in [('versionCode', '62', info['code']), ('versionName', '"1.1"', json.dumps(info['version']))]:
        text, count = re.subn(r'(?m)^(\s*'+key+r' = )'+re.escape(old)+'$', rf'\g<1>{value}', text)
        check(count == 1, '版本配置已改变')
    gradle.write_text(text)
    Path('release.json').write_text(json.dumps(dict(info, host=env['VERSION'], sha=env['SHA'], run=env['GITHUB_RUN_ID'])))
    with open(env['GITHUB_OUTPUT'], 'a') as out:
        print(f"version={info['version']}\npreview<<END_NOTES\n{info['notes']}\nEND_NOTES", file=out)


def review(event):
    issue = event['issue']
    comment = event['comment']
    check(event['action'] == 'created' and comment['user']['id'] == 130330596 and comment['body'] == 'app', '未授权')
    check(issue['state'] == 'open' and 'pull_request' not in issue and issue['user']['login'] == 'github-actions[bot]', '非待验收 Issue')
    title = re.fullmatch(r'\[Toki\] 待验收 TikTok (\d+\.\d+\.\d+) · (\d+)', issue['title'])
    check(title, '标题不匹配')
    host, run = title.groups()
    link = re.match(r'\[下载 Toki 候选包\]\('+re.escape(URL+f'/actions/runs/{run}/artifacts/')+r'(\d+)\)', issue['body'])
    check(link, '候选包链接不匹配')
    return host, run, link[1]


def approve(event):
    host, run, artifact = review(event)
    issue = event['issue']
    number = str(issue['number'])
    job = api('actions/runs/'+run)
    check(job['path'] == '.github/workflows/apkpure-watch.yml' and job['head_branch'] == 'main'
          and job['head_repository']['full_name'] == REPO and job['conclusion'] == 'success'
          and job['event'] in ('schedule', 'workflow_dispatch'), '原始构建未成功')
    path = 'actions/artifacts/'+artifact
    meta = api(path)
    check(str(meta['workflow_run']['id']) == run and not meta['expired'], '产物已过期或不匹配')
    data = api(path+'/zip', raw=True)
    check('sha256:'+hashlib.sha256(data).hexdigest() == meta['digest'], '产物校验失败')
    with zipfile.ZipFile(io.BytesIO(data)) as z:
        window = json.loads(z.read('supported.json'))
        info = json.loads(z.read('release.json'))
        apk = z.read('Toki.apk')
    state = json.loads(base64.b64decode(api('contents/.github/toki-window.json?ref=main')['content']))
    check(window == state['window'] and ordered(window)[0] == host, '已有更新的候选版本')
    expected = plan(api('releases/latest'), window, job['run_number'])
    check(info == dict(expected, host=host, run=run, sha=state['samples'][host][1]), '候选包已被替代')
    version = info['version']
    check(meta['name'] == f"Toki-{version}-RC-TikTok-{host}-run-{job['run_number']}", '构建名称不匹配')
    live = api('issues/'+number)
    check(live['state'] == 'open' and live['body'] == issue['body'] and live['title'] == issue['title'], 'Issue 已变更')
    check(info['notes'] in issue['body'], '更新说明不匹配')
    name = f'Toki-{version}.apk'
    digest = hashlib.sha256(apk).hexdigest()
    Path(name).write_bytes(apk)
    Path('SHA256SUMS.txt').write_text(f'{digest}  {name}\n')
    notes = info['notes'] + f'\n\n[构建记录 / Build]({URL}/actions/runs/{run}) · [真机验收 / Device testing]({URL}/issues/{number})\n\nSHA-256 `{digest}`'
    subprocess.run(['gh','release','create','v'+version,name,'SHA256SUMS.txt','--repo',REPO,
                    '--target',job['head_sha'],'--title',f'Toki {version} · TikTok {host} 适配 / Support','--notes',notes], check=True)
    subprocess.run(['gh','issue','close',number,'--repo',REPO,'--comment',f'已发布 {URL}/releases/tag/v{version}'],check=True)


if __name__ == '__main__':
    check(os.environ['GITHUB_REPOSITORY'] == REPO, '仓库不匹配')
    if sys.argv[1] == 'prepare':
        prepare()
    elif sys.argv[1] == 'approve':
        approve(json.loads(Path(os.environ['GITHUB_EVENT_PATH']).read_text()))
