"""Generate a six-host candidate in the disposable Actions checkout."""
import json, os, re
from pathlib import Path


def number(v):
    if not re.fullmatch(r'[0-9]{1,3}\.[0-9]{1,3}\.[0-9]{1,3}', v):
        raise ValueError(v)
    return tuple(map(int, v.split('.')))


def select(current, version, fingerprint):
    if len(current) != 6 or not all(re.fullmatch('[a-f0-9]{64}', x) for x in [*current.values(), fingerprint]):
        raise ValueError('Invalid host manifest')
    merged = {**current, version: fingerprint}
    return {v: merged[v] for v in sorted(merged, key=number)[-6:]}


def test_rollover():
    original = dict.fromkeys('48.0.2 48.0.4 48.1.3 48.2.1 48.2.3 48.2.4'.split(), '0'*64)
    first = select(original, '48.2.5', '1'*64)
    assert list(first) == '48.0.4 48.1.3 48.2.1 48.2.3 48.2.4 48.2.5'.split()
    second = select(first, '48.2.10', '2'*64)
    assert list(second) == '48.1.3 48.2.1 48.2.3 48.2.4 48.2.5 48.2.10'.split()
    assert select(second, '48.2.10', '3'*64) == {**second, '48.2.10':'3'*64}
    assert select(second, '48.0.2', '4'*64) == second
    print('PASS rollover, numeric ordering, same-version replacement and stale versions')


def generate():
    current = json.loads(Path('window.json').read_text())
    version = os.environ['VERSION']
    dex = Path('candidate.id').read_text().strip()
    window = select(current, version, dex)
    if version not in window or number(version) < number(max(current, key=number)):
        raise ValueError('Stale channel version')
    root = Path('app/src/main/java/io/github/meiyongai/toki/hook')
    file = root / 'HostSymbols.kt'
    src = file.read_text()
    codes = dict(re.findall(r'HOST_(\d{4})_IDENTITY\s*=\s*"([a-f0-9]{64})"',src))
    if len(codes) != 6: raise ValueError('Review baseline')
    allowed = ', '.join(json.dumps(v) for v in sorted(set(window.values())))
    aliases = ', '.join(json.dumps(x) for v,x in window.items() if number(v)>=(48,2,4))
    start = src.index('    internal val supportedIdentities')
    end = src.index('    internal fun isSupportedHost',start)
    src = src[:start] + f"""    internal val supportedIdentities = setOf({allowed})
    private val rollingProfiles = setOf({aliases})
    internal fun profile(id: String?): String? = if (id in rollingProfiles) HOST_4824_IDENTITY else id

""" + src[end:]
    src = src.replace('identity == HOST_4824_IDENTITY','profile(identity) == HOST_4824_IDENTITY')
    src = src.replace('finalRulesForIdentity(identity: String): String = when (identity)', 'finalRulesForIdentity(identity: String): String = when (profile(identity))')
    marker = 'val identity = HostDexIndex.identity(paths)'
    assert src.count(marker)==1
    src = src.replace(marker, marker+'\n        if (!isSupportedHost(identity)) return false')
    file.write_text(src)
    for item in root.glob('*.kt'):
        if item == file: continue
        text = item.read_text()
        if 'HOST_4824_IDENTITY' in text:
            item.write_text(text.replace('when (identity)', 'when (HostSymbols.profile(identity))').replace('identity == HostSymbols.HOST_4824_IDENTITY','HostSymbols.profile(identity) == HostSymbols.HOST_4824_IDENTITY'))
    tests = Path(str(root).replace('/main/', '/test/'))
    for name in ['Host4824CatalogTest','ProgressTimeSettingsDexContractTest','QuadrantGestureDexContractTest']:
        item = tests / (name+'.kt')
        text = item.read_text().replace('HostSymbols.HOST_4824_IDENTITY',json.dumps(dex))
        item.write_text(text)
    (tests/'RollingWindowTest.kt').write_text(f"""package io.github.meiyongai.toki.hook
import org.junit.Test
import org.junit.Assert.*
class RollingWindowTest {{
    @Test fun exactWindow() {{
        assertEquals(setOf({allowed}), HostSymbols.supportedIdentities)
        for (id in setOf({aliases})) {{
            assertTrue(HostSymbols.isSupportedHost(id))
            assertTrue(HostSymbols.is482x(id))
            assertNotNull(ProgressClockAbi.forIdentity(id))
            assertEquals("Yt", QuadrantGestureHook.panelMethod(id))
        }}
    }}
}}
""")
    Path('supported.json').write_text(json.dumps(window,indent=2)+'\n')
    with open(os.environ['GITHUB_OUTPUT'],'a') as out:
        print('window='+json.dumps(window,separators=(',',':')),file=out)
        print('versions='+', '.join(window),file=out)
    with open(os.environ['GITHUB_STEP_SUMMARY'],'a') as summary:
        print('候选支持版本 ' + ', '.join(window),file=summary)
        print('本次移出 ' + (', '.join(set(current)-set(window)) or '无'),file=summary)


if __name__ == '__main__':
    test_rollover()
    generate()
