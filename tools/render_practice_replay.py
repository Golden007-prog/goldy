"""Build a local replay from the successful synthetic lesson test. No recording or device required."""
from html import escape
from pathlib import Path
import sys
import xml.etree.ElementTree as ET

xml, = Path('shared/build/test-results/testDebugUnitTest').glob('TEST-*CursorPracticeReplayTest.xml')
run = ET.parse(xml).getroot()
if not all(run.get(k) == '0' for k in ('errors', 'failures', 'skipped')):
    raise SystemExit('Requires a passing CursorPracticeReplayTest')
steps = [line.split('|') for line in run.findtext('system-out', '').splitlines() if line.startswith('practice-v1|')]
if len(steps) != 13:
    raise SystemExit('Incomplete practice log')
output = Path(sys.argv[1] if len(sys.argv) > 1 else 'build/cursor-practice.html')
cards = []
for row in steps:
    _, n, words, message, target, numbered, draft, page, one, two, opened, paused, effects = map(escape, row)
    def item(name, title, action, badge=''):
        focus = ' class="focus"' if target == name else ''
        number = f'<strong>{badge}</strong>' if badge and numbered == 'true' else ''
        return f'<li{focus}>{number}<span>{title}</span><b>{action}</b></li>'
    cards.append(f'''<article hidden>
    <div class="label">STEP {int(n):02} / 13</div><h1>“{words}”</h1><section>
    <ul>{item('Library','Library','Search','1')}{item('Notes','Notes','Search','2')}</ul>
    {'<div class="center">◉</div>' if target=='Center' else ''}
    <p>Unsent draft</p><div class="draft">{draft or '—'}</div>
    <p>Sample results · {int(page)+1} / 2</p>
    <ul>{item('FirstResult',one,'')}{item('SecondResult',two,'')}</ul>
    {'<h2>'+opened+'</h2>' if opened else ''}
    </section><h3>{message}</h3>
    <small>{'Paused' if paused == 'true' else 'Practice'} · {effects} local changes · 0 external actions</small>
    </article>''')
output.write_text('''<!doctype html><html lang="en"><meta charset="utf-8"><meta name="viewport" content="width=device-width">
<title>Goldy · Cursor practice replay</title>
<style>
:root{color-scheme:light dark;--bg:#fafafa;--text:#09090b;--soft:#ededf0;--low:#51515c}
:root.dark{--bg:#09090b;--text:#fafafa;--soft:#1b1b1f;--low:#b8b8c0}
*{box-sizing:border-box}body{margin:auto;padding:22px;max-width:535px;background:var(--bg);color:var(--text);font:16px system-ui}
header,nav,li{display:flex;align-items:center;justify-content:space-between;gap:12px}header{font-size:20px;font-weight:680}
p,small,.label{color:var(--low)}.label{margin-top:16px;font-size:13px;letter-spacing:.15em;font-weight:bold}
h1{margin:8px 0 16px;letter-spacing:-.03em;font-size:26px}h3{font-size:18px;min-height:46px;margin:16px 0 4px}
section{padding:12px;border:1px solid var(--low);border-radius:22px}ul{padding:0;margin:0}li{padding:12px;min-height:49px;border:2px solid transparent;border-radius:12px}
.focus{border-color:currentColor}.focus:before{content:"◉";font-size:20px}strong{background:var(--text);color:var(--bg);padding:3px 8px;border-radius:50%}
span{flex:1}.center{text-align:center}section p{padding:0 12px;font-size:14px}.draft{padding:12px;background:var(--soft);border-radius:10px}
button{border:0;border-radius:40px;min-height:48px;padding:0 18px;font:inherit;font-weight:600;cursor:pointer;color:var(--text);background:var(--soft)}
#next{background:var(--text);color:var(--bg)}nav{margin-top:20px}button:disabled{opacity:.5}
</style><header>Goldy Cursor<button id="theme">Dark mode</button></header>
<p>Simulated lesson from JVM tests. The controls below replay the tested states.</p>
<main aria-live="polite">''' + ''.join(cards) + '''</main>
<nav><button id="prev">Previous</button><button id="next">Next step →</button></nav>
<script>
let index=0;const steps=[...document.querySelectorAll("article")],by=id=>document.getElementById(id);
function show(i){index=(i+steps.length)%steps.length;steps.forEach((s,n)=>s.hidden=n!==index);
by("prev").disabled=!index;by("next").textContent=index===steps.length-1?"Restart":"Next step →"}
by("theme").onclick=()=>{by("theme").textContent=document.documentElement.classList.toggle("dark")?"Light mode":"Dark mode"};
by("next").onclick=()=>show(index+1);by("prev").onclick=()=>show(index-1);show(0);
</script></html>''', encoding='utf-8')
print(output, len(cards), 'steps')
