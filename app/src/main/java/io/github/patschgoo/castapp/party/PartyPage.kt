package io.github.patschgoo.castapp.party

/**
 * The guests' page: what plays now, the play list with who added what, a remote (when the host
 * allows it), "Add a link" and "Send a video". Plain HTML and script, no outside files, so it loads on any
 * phone's browser without the internet. English like every text CastApp sends to other devices.
 */
object PartyPage {
    fun html(): String = """<!doctype html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>CastApp party</title>
<style>
:root{--bg:#faf8ff;--card:#fff;--text:#1c1b22;--muted:#625f6e;--accent:#6b4fd8;--on:#fff;--line:#e4e0f0}
@media (prefers-color-scheme:dark){:root{--bg:#141218;--card:#1f1c26;--text:#ece8f5;--muted:#a9a4b8;--accent:#b8a6ff;--on:#1c1430;--line:#34303f}}
*{box-sizing:border-box}body{margin:0;background:var(--bg);color:var(--text);font:16px/1.4 system-ui,sans-serif}
main{max-width:560px;margin:0 auto;padding:16px}h1{font-size:22px;margin:4px 0 12px}h2{font-size:17px;margin:0 0 8px}
.card{background:var(--card);border:1px solid var(--line);border-radius:16px;padding:14px;margin-bottom:12px}
.muted{color:var(--muted);font-size:14px}.row{display:flex;gap:8px;align-items:center;flex-wrap:wrap}
button{font:inherit;border:0;border-radius:999px;padding:10px 16px;min-height:44px;background:var(--accent);color:var(--on);cursor:pointer}
button.flat{background:transparent;color:var(--accent);border:1px solid var(--line)}button:disabled{opacity:.5}
input{font:inherit;width:100%;padding:10px 12px;min-height:44px;border-radius:12px;border:1px solid var(--line);background:var(--bg);color:var(--text)}
label{display:block;margin:8px 0 4px;font-size:14px;color:var(--muted)}
ol{margin:0;padding-left:22px}li{padding:6px 0;border-bottom:1px solid var(--line)}li:last-child{border:0}
li.now{font-weight:600}.by{color:var(--muted);font-size:13px}.bar{height:6px;background:var(--line);border-radius:3px;overflow:hidden;margin:8px 0}
.bar div{height:100%;background:var(--accent);width:0}#msg{min-height:20px}
</style></head><body><main>
<h1>&#127916; Party queue</h1>
<div class="card"><label for="name">Your name</label><input id="name" maxlength="40" placeholder="Guest"></div>
<div class="card" id="now"><h2>Playing now</h2><div id="title" class="muted">Nothing is playing yet.</div>
<div class="bar"><div id="pos"></div></div>
<div class="row" id="remote" hidden>
<button class="flat" data-a="previous" aria-label="Previous">&#9198;</button>
<button class="flat" data-a="back" aria-label="Back 10 seconds">-10 s</button>
<button data-a="toggle" id="toggle">Pause</button>
<button class="flat" data-a="forward" aria-label="Forward 30 seconds">+30 s</button>
<button class="flat" data-a="next" aria-label="Next">&#9197;</button></div>
<div class="row" id="turnrow" hidden style="margin-top:8px"><button class="flat" id="turn">My turn</button></div>
<p class="muted" id="turnhint" hidden>My turn hands the TV to this phone. Open CastApp on it first; you then say yes there.</p></div>
<div class="card"><h2>Up next</h2><ol id="queue"></ol></div>
<div class="card"><h2>Add a video</h2>
<label for="url">Link to a video file (mp4, mkv, m3u8 …)</label><input id="url" type="url" placeholder="https://">
<div class="row" style="margin-top:8px"><button id="addLink">Add link</button></div>
<label for="file">Or send a video from this phone</label><input id="file" type="file" accept="video/*,audio/*,image/*">
<div class="bar" id="upbar" hidden><div id="up"></div></div>
<div class="row" style="margin-top:8px"><button id="send">Send video</button></div>
<p id="msg" class="muted" role="status"></p></div>
</main><script>
const ${'$'}=id=>document.getElementById(id);let control=false;
try{${'$'}('name').value=localStorage.getItem('name')||''}catch(e){}
${'$'}('name').onchange=()=>{try{localStorage.setItem('name',${'$'}('name').value)}catch(e){}};
const errors={not_casting:'Nothing is being cast right now.',youtube:'YouTube links can\'t go in the list. Ask the host to cast them.',bad_link:'That doesn\'t look like a video link.',local_link:'Links to devices at home can\'t go in the list. Send the file instead.',one_at_a_time:'One file at a time, please. Wait until the last one is sent.',too_many:'You added a lot already. Wait a bit.',too_big:'That file is too big for the phone.',not_media:'That isn\'t a video, song or photo.',upload_failed:'Sending stopped. Try again.',not_allowed:'The host turned the remote off.',no_castapp:'CastApp isn\'t open on this phone. Open it, then tap My turn again.',busy:'Someone else is asking already. Try again in a minute.'};
const turnSaid={handing:'Look at CastApp on this phone and say yes.',asked:'The host was asked. If they say yes, CastApp on this phone asks you.'};
function say(t){${'$'}('msg').textContent=t}
function post(path,body){return fetch(path,{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify(body)}).then(r=>r.json())}
function fmt(ms){const s=Math.floor(ms/1000);return Math.floor(s/60)+':'+String(s%60).padStart(2,'0')}
function render(s){control=s.control;${'$'}('remote').hidden=!(s.casting&&control);${'$'}('turnrow').hidden=${'$'}('turnhint').hidden=!s.casting;
 if(!s.casting){${'$'}('title').textContent='Nothing is playing yet.';${'$'}('queue').innerHTML='';${'$'}('pos').style.width='0';return}
 ${'$'}('title').textContent=s.title+' · on '+s.device+(s.duration>0?' · '+fmt(s.position)+' / '+fmt(s.duration):'')+(s.paused?' · paused':'');
 ${'$'}('pos').style.width=(s.duration>0?Math.min(100,100*s.position/s.duration):0)+'%';
 ${'$'}('toggle').textContent=s.paused?'Play':'Pause';const q=${'$'}('queue');q.innerHTML='';
 (s.queue||[]).forEach(e=>{const li=document.createElement('li');if(e.id===s.current)li.className='now';
  const t=document.createElement('span');t.textContent=(e.id===s.current?'▶ ':'')+e.title;li.appendChild(t);
  if(e.by){const b=document.createElement('div');b.className='by';b.textContent='added by '+e.by;li.appendChild(b)}
  if(control&&e.id!==s.current){const p=document.createElement('button');p.className='flat';p.textContent='Play now';p.style.marginLeft='8px';p.onclick=()=>post('control',{action:'jump',id:e.id}).then(r=>{if(!r.ok)say(errors[r.error]||'Didn\'t work.');poll()});li.appendChild(p)}
  q.appendChild(li)})}
function poll(){fetch('state').then(r=>r.json()).then(render).catch(()=>say('The phone with the party can\'t be reached.'))}
document.querySelectorAll('#remote button').forEach(b=>b.onclick=()=>post('control',{action:b.dataset.a}).then(r=>{if(!r.ok)say(errors[r.error]||'Didn\'t work.');poll()}));
${'$'}('turn').onclick=()=>post('turn',{name:${'$'}('name').value}).then(r=>say(r.ok?turnSaid[r.result]:(errors[r.error]||'Didn\'t work.')));
${'$'}('addLink').onclick=()=>{const url=${'$'}('url').value.trim();if(!url)return;
 post('add',{url,name:${'$'}('name').value}).then(r=>{say(r.ok?(r.waiting?'Sent to the host. It goes in the list once they say OK.':'Added.'):(errors[r.error]||'Didn\'t work.'));if(r.ok)${'$'}('url').value='';poll()})};
${'$'}('send').onclick=()=>{const f=${'$'}('file').files[0];if(!f)return;const x=new XMLHttpRequest();x.open('POST','upload');
 x.setRequestHeader('X-File-Name',encodeURIComponent(f.name));x.setRequestHeader('X-Guest',encodeURIComponent(${'$'}('name').value));
 ${'$'}('upbar').hidden=false;${'$'}('send').disabled=true;say('Sending …');
 x.upload.onprogress=e=>{if(e.lengthComputable)${'$'}('up').style.width=(100*e.loaded/e.total)+'%'};
 x.onloadend=()=>{${'$'}('send').disabled=false;${'$'}('upbar').hidden=true;let r={};try{r=JSON.parse(x.responseText)}catch(e){}
  say(r.ok?'Added.':(errors[r.error]||'Sending didn\'t work.'));if(r.ok)${'$'}('file').value='';poll()};x.send(f)};
poll();setInterval(poll,2000);
</script></body></html>"""
}
