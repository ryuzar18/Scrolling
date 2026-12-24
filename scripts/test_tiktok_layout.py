#!/usr/bin/env python3
"""Run the app's real injected JavaScript against scoped, offline DOM fixtures.

Requires an installed Chromium/Chrome binary; no third-party Python dependencies.
This complements, and does not replace, Android WebView instrumentation tests.
"""
import argparse
import html
import json
import pathlib
import re
import shutil
import subprocess
import tempfile
import textwrap

ROOT = pathlib.Path(__file__).resolve().parents[1]
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--source', type=pathlib.Path, default=ROOT / 'app/src/main/java/com/ishar/scrolling/TikTokPageAutomation.kt')
args = parser.parse_args()
source = args.source.read_text()
automation = textwrap.dedent(re.search(r'val KEEP_ACTIVE_VIDEO_UNMUTED = """(.*?)"""\.trimIndent\(\)', source, re.S).group(1))
test_source = (ROOT / 'app/src/androidTest/java/com/ishar/scrolling/TikTokPageAutomationTest.kt').read_text()
fixture = textwrap.dedent(re.search(r'private fun feedLayoutFixture\(\): String = """(.*?)"""\.trimIndent\(\)', test_source, re.S).group(1))
browser = shutil.which('chromium') or shutil.which('google-chrome')
if not browser:
    raise SystemExit('Chromium/Chrome not installed; DOM checks skipped')

checks = r"""
const check = (ok, name) => { if (!ok) throw new Error(name); };
const el = id => document.getElementById(id);
const shown = id => el(id).getBoundingClientRect().width > 0;
const expanded = () => el('main-content-homepage_hot').getAttribute('data-xvideotv-feed') === 'expanded';
const tick = async () => { await Promise.resolve(); await Promise.resolve(); };
"""
success_checks = r"""
check(!shown('sidebar'), 'sidebar hidden');
check(expanded() && el('main-content-homepage_hot').getBoundingClientRect().width >= 799, 'feed reclaimed sidebar width');
check(!shown('seek'), 'seek hidden');
check(!shown('caption'), 'caption still hidden');
check(!el('video').muted, 'video still unmuted');
for (const id of ['toolbar','pause','speed','subtitles','volume','like','comments','share','next','progress-slot','volume-slider','decoy-progress']) check(shown(id), id + ' remains visible');
check(el('video').style.width === '100px' && el('video').style.height === '100px', 'video dimensions untouched');
check(el('video').volume === 1, 'video volume untouched');
"""
unchanged = "check(shown('sidebar') && !expanded(), 'unknown layout left unchanged'); check(!shown('seek') && shown('toolbar') && shown('volume-slider'), 'seek scope remains narrow');"
cases = [
    ('approved layout and all unrelated controls', fixture, success_checks),
    ('non-flex parent fails closed', fixture.replace('display:flex', 'display:block'), unchanged),
    ('sidebar child suffix decoy fails closed', fixture.replace('--DivSideNavContainer', '--DivSideNavContainerExtra'), unchanged),
    ('sidebar placeholder suffix decoy fails closed', fixture.replace('--DivSideNavPlaceholderContainer', '--DivSideNavPlaceholderContainerExtra'), unchanged),
    ('non-adjacent feed fails closed', fixture.replace('<main id=', '<aside>unrelated</aside><main id='), unchanged),
    ('dynamic insertion and structure invalidation', fixture.replace('test--BaseBodyContainer', 'unrecognized'), r"""
        check(shown('sidebar') && !expanded(), 'initially unknown layout untouched');
        const replacement = el('layout').cloneNode(true);
        replacement.className = 'newhash--BaseBodyContainer';
        el('layout').replaceWith(replacement);
        await tick();
        check(!shown('sidebar') && expanded(), 'late layout recognized');
        el('sidebar').after(document.createElement('aside'));
        await tick();
        check(shown('sidebar') && !expanded(), 'invalidated layout restored');
    """),
    ('class and style mutations invalidate the approved layout', fixture, r"""
        el('layout').className = 'changed-layout';
        await tick();
        check(shown('sidebar') && !expanded(), 'class change restores sidebar');
        el('layout').className = 'newhash--BaseBodyContainer';
        el('layout').style.display = 'block';
        await tick();
        check(shown('sidebar') && !expanded(), 'display change restores sidebar');
        el('layout').style.cssText = 'display:flex;flex-direction:column;width:800px';
        await tick();
        check(shown('sidebar') && !expanded(), 'column flex fails closed');
        el('layout').style.flexDirection = 'row';
        await tick();
        check(!shown('sidebar') && expanded(), 'valid flex row reclaims area');
    """),
    ('captions, unmute, idempotence and keyboard preserved', fixture, r"""
        const next = document.createElement('div');
        next.innerHTML = '<div id="late-caption" data-e2e="browse-video-desc">caption</div><video id="late-video" muted></video>';
        document.body.append(next);
        el('late-video').dispatchEvent(new Event('play'));
        await tick();
        check(!shown('late-caption') && !el('late-video').muted, 'dynamic caption and playing video behavior retained');
        window.__xvideotvAudioUnmute();
        AUTOMATION_AGAIN
        check(document.querySelectorAll('#__xvideotvFeedLayout').length === 1, 'one layout style only');
        check(document.querySelectorAll('#__xvideotvHideVideoDescription').length === 1, 'one caption style only');
        const event = new KeyboardEvent('keydown', {key:'ArrowLeft',bubbles:true,cancelable:true});
        document.dispatchEvent(event);
        check(!event.defaultPrevented, 'remote key propagation unchanged');
    """.replace('AUTOMATION_AGAIN', automation)),
    ('only the active video is audible', fixture, r"""
        const hidden = document.createElement('video');
        hidden.id = 'preload';
        hidden.style.cssText = 'width:100px;height:100px;position:absolute;left:-5000px';
        document.body.append(hidden);
        hidden.muted = false;
        hidden.dispatchEvent(new Event('play'));
        await tick();
        check(hidden.muted, 'off-screen video stays muted');
        check(!el('video').muted, 'active video audible');
        const big = document.createElement('video');
        big.id = 'big';
        big.muted = true;
        big.style.cssText = 'width:700px;height:700px';
        document.body.append(big);
        Object.defineProperty(el('video'), 'paused', {value:false});
        Object.defineProperty(big, 'paused', {value:false});
        el('video').muted = false;
        big.dispatchEvent(new Event('play'));
        await tick();
        check(!big.muted && el('video').muted, 'only one video audible after switch');
    """),
]
failures = []
with tempfile.TemporaryDirectory(prefix='scrolling-dom-') as directory:
    for index, (name, page, assertions) in enumerate(cases):
        script = automation + '\n(async () => { try {\n' + checks + '\n' + assertions + "\ndocument.getElementById('test-result').textContent = JSON.stringify({ok:true});\n} catch(error) { document.getElementById('test-result').textContent = JSON.stringify({ok:false,error:String(error)}); } })();"
        page = page.replace('</body>', '<pre id="test-result">PENDING</pre><script>' + script + '</script></body>')
        path = pathlib.Path(directory) / f'case-{index}.html'
        path.write_text(page)
        result = subprocess.run([browser, '--headless', '--no-sandbox', '--disable-gpu', '--no-first-run', '--disable-background-networking', '--virtual-time-budget=1500', '--dump-dom', path.as_uri()], capture_output=True, text=True, timeout=30)
        match = re.search(r'<pre id="test-result">(.*?)</pre>', result.stdout, re.S)
        try:
            outcome = json.loads(html.unescape(match.group(1))) if match else {'ok':False, 'error':'No test result; Chromium exit ' + str(result.returncode)}
        except json.JSONDecodeError:
            outcome = {'ok':False, 'error':'Test did not finish'}
        print(('PASS' if outcome['ok'] else 'FAIL') + ': ' + name, flush=True)
        if not outcome['ok']:
            print('  ' + outcome.get('error', 'unknown error'), flush=True)
            failures.append(name)
print(f'{len(cases)-len(failures)}/{len(cases)} DOM scenarios passed', flush=True)
raise SystemExit(bool(failures))
