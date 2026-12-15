import json
import os
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

import detect
import rolling
import samples


class WatchTests(unittest.TestCase):
    def setUp(self):
        self.state = json.loads((Path(__file__).parent.parent / 'toki-window.json').read_text())
        self.rows = []
        self.pins = self.state['samples']
        for version, (ident, digest) in self.pins.items():
            self.upload(version, ident, digest)
        self.latest = max(self.pins, key=rolling.number)
        self.ident = max(x[0] for x in self.pins.values()) + 1
        self.v = '.'.join(str(n) for n in (*rolling.number(self.latest)[:2], rolling.number(self.latest)[2]+1))

    def upload(self, version, ident, sha):
        self.rows.append(dict(id=ident, draft=True, tag_name='tiktok-'+version, assets=[dict(
            id=ident, name='原始名称.APK', digest='sha256:'+sha, state='uploaded', size=490000000,
            url=f'https://api.github.com/{samples.REPO}/releases/assets/{ident}')]))
        return [version, sha, ident]

    def accept(self, candidate):
        new = rolling.select(self.state['window'], candidate[0], '1'*64)
        return samples.advance(self.state, self.rows, new, *candidate)

    def test_manual_filename_and_equal_priority(self):
        a = self.upload(self.v, self.ident, 'a'*64)
        self.assertEqual(samples.draft(self.state, self.rows), a)
        for remote in [None, [self.latest, 'b'*64, ''], [self.v, 'b'*64, '']]:
            self.assertEqual(detect.choose(self.pins, a, remote), a)
        state = self.accept(a)
        self.assertIsNone(samples.draft(state, self.rows))
        self.assertEqual(len(state['window']), 6)
        self.assertNotIn(min(self.state['window'], key=rolling.number), state['window'])

    def test_same_version_replacement(self):
        a = self.upload(self.latest, self.ident, 'c'*64)
        new = self.accept(a)
        self.assertEqual(set(new['window']), set(self.state['window']))
        self.assertEqual(list(new['retired']), [str(self.pins[self.latest][0])])
        self.assertIsNone(samples.draft(new, self.rows))

    def test_changed_or_missing_assets_block_commit(self):
        a = self.upload(self.v, self.ident, 'a'*64)
        self.rows[-1]['assets'][0]['digest'] = 'sha256:'+'b'*64
        with self.assertRaises(ValueError):
            self.accept(a)
        self.rows.pop(0)
        with self.assertRaises(ValueError):
            samples.validate(self.state, self.rows)

    def test_pruning_rechecks_window_and_only_deletes_exact_id(self):
        state = self.accept(self.upload(self.latest, self.ident, 'a'*64))
        old = self.pins[self.latest][0]
        release = next(r for r in self.rows if r['id'] == old)
        with patch.object(samples, 'api', side_effect=[release, {'sha':'moved'}]) as api:
            with self.assertRaises(ValueError):
                samples.prune(state, 'original', self.rows)
            self.assertEqual(api.call_count, 2)
        with patch.object(samples, 'api', side_effect=[release, {'sha':'original'}, None]) as api:
            samples.prune(state, 'original', self.rows)
            api.assert_called_with(f'/releases/assets/{old}', '-X', 'DELETE')

    def test_numeric_order(self):
        remote = ['48.2.10', 'a'*64, '']
        self.assertEqual(detect.choose({'48.2.4':[]}, ['48.2.9','b'*64,1], remote), remote)

    def test_channel_unavailable(self):
        with tempfile.TemporaryDirectory() as d, patch.dict(os.environ, {
            'CANDIDATE':'null', 'SAMPLES':json.dumps(self.pins), 'GITHUB_OUTPUT':d+'/out',
            'GITHUB_STEP_SUMMARY':d+'/summary', 'BASELINE':'false', 'DRAFT_ONLY':'false', 'FORCE':'false'
        }), patch.object(detect, 'channel', side_effect=OSError('403')) as channel:
            detect.main()
            self.assertFalse(Path(d+'/out').exists())
            os.environ['CANDIDATE'] = json.dumps([self.v, 'a'*64, self.ident])
            detect.main()
            self.assertIn('accept=yes', Path(d+'/out').read_text())
            os.environ['DRAFT_ONLY'] = 'true'
            detect.main()
            os.environ['BASELINE'] = 'true'
            detect.main()
            self.assertIn('accept=no', Path(d+'/out').read_text())
            self.assertEqual(channel.call_count, 2)


if __name__ == '__main__':
    unittest.main()
