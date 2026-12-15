import base64
import hashlib
import io
import json
import os
import tempfile
import unittest
import zipfile
from contextlib import chdir
from pathlib import Path
from unittest.mock import patch
import publish as pub


class PublishTests(unittest.TestCase):
    def setUp(self):
        latest = {'tag_name':'v1.1'}
        window = dict.fromkeys(pub.BASE[1:]+['48.2.5'], 'a'*64)
        self.plan = pub.plan(latest, window, 10)
        self.event = dict(action='created', comment=dict(user=dict(id=130330596), body='app'),
            issue=dict(number=5, state='open', user=dict(login='github-actions[bot]'),
                title='[Toki] 待验收 TikTok 48.2.5 · 15',
                body=f'[下载 Toki 候选包]({pub.URL}/actions/runs/15/artifacts/30)\n'+self.plan['notes']))
        data = io.BytesIO()
        with zipfile.ZipFile(data,'w') as archive:
            archive.writestr('Toki.apk', b'approved')
            archive.writestr('supported.json', json.dumps(window))
            archive.writestr('release.json', json.dumps(dict(self.plan, host='48.2.5', run='15', sha='abc')))
        self.meta = dict(workflow_run=dict(id=15), expired=False, name='Toki-1.1.1-RC-TikTok-48.2.5-run-10',
                         digest='sha256:'+hashlib.sha256(data.getvalue()).hexdigest())
        state = dict(window=window, samples={'48.2.5':[1,'abc']})
        self.responses = {'actions/runs/15':dict(path='.github/workflows/apkpure-watch.yml', head_branch='main',
            head_repository=dict(full_name=pub.REPO), conclusion='success', event='schedule', run_number=10,head_sha='xyz'),
            'actions/artifacts/30':self.meta, 'actions/artifacts/30/zip':data.getvalue(),
            'contents/.github/toki-window.json?ref=main':dict(content=base64.b64encode(json.dumps(state).encode())),
            'releases/latest':latest, 'issues/5':self.event['issue']}
        self.enterContext(patch.object(pub,'api',side_effect=lambda path,**kw:self.responses[path]))
        self.run_cmd = self.enterContext(patch.object(pub.subprocess,'run'))
        self.enterContext(chdir(self.enterContext(tempfile.TemporaryDirectory())))

    def test_success(self):
        pub.approve(self.event)
        self.assertEqual(Path('Toki-1.1.1.apk').read_bytes(), b'approved')
        self.assertEqual(self.run_cmd.call_count,2)
        self.assertIn('停止支持 TikTok 48.0.2', self.plan['notes'])
        self.assertIn('Dropped support for TikTok 48.0.2', self.plan['notes'])
        self.assertIn('Added support for TikTok 48.2.5', self.plan['notes'])
        args = self.run_cmd.call_args_list[0].args[0]
        self.assertTrue(args[args.index('--notes')+1].startswith(self.plan['notes']+'\n\n'))

    def test_bilingual_followup(self):
        versions = pub.BASE[1:] + ['48.2.5']
        for body in (self.plan['notes'], self.plan['notes'].split('---')[0]):
            latest = dict(tag_name='v1.1.1',body=body.replace('\n','\r\n'))
            notes = pub.plan(latest,versions,11)['notes']
            self.assertIn('支持版本不变',notes)
            self.assertIn('Supported versions are unchanged',notes)
            self.assertIn('支持 TikTok 版本：'+'、'.join(reversed(versions)),notes)
            self.assertIn('Supported TikTok versions: '+', '.join(reversed(versions)),notes)

    def test_prepare(self):
        Path('app').mkdir()
        Path('app/build.gradle.kts').write_text('    versionCode = 62\n    versionName = "1.1"\n')
        Path('supported.json').write_text(json.dumps(dict.fromkeys(pub.BASE)))
        with patch.dict(os.environ, GITHUB_RUN_NUMBER='10',VERSION='48.2.4',SHA='abc',GITHUB_RUN_ID='15',GITHUB_OUTPUT='out'):
            pub.prepare()
        self.assertIn('versionCode = 72',Path('app/build.gradle.kts').read_text())
        self.assertIn('version=1.1.1',Path('out').read_text())
        self.assertIn('Toki 1.1.1 Release Notes', Path('out').read_text())

    def test_unauthorized(self):
        for user,text in [(1,'app'),(130330596,'APP'),(130330596,'app now')]:
            self.event['comment'] = dict(user=dict(id=user),body=text)
            with self.assertRaises(ValueError): pub.approve(self.event)
        self.run_cmd.assert_not_called()

    def test_expired_or_changed(self):
        for expired in [True,False]:
            self.meta.update(expired=expired,digest='invalid')
            with self.assertRaises(ValueError): pub.approve(self.event)
        self.run_cmd.assert_not_called()

    def test_repeat(self):
        self.responses['releases/latest'] = dict(tag_name='v1.1.1',body=self.plan['notes'])
        with self.assertRaises(ValueError): pub.approve(self.event)
        self.run_cmd.assert_not_called()
