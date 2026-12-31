'use strict';
const $ = id => document.getElementById(id);
let chain = Promise.resolve(), timer, pending = false;
const names = {home:'Home',shelf:'Shelf',playback:'Now playing',settings:'Settings',bluetooth:'Bluetooth',detail:'Tracks'};
const clock = ms => [Math.floor(ms / 60000), Math.floor(ms / 1000) % 60]
  .map(n => String(n).padStart(2, '0')).join(':') + '.' + Math.floor(ms % 1000 / 100);

const mixerRoutes = ['wired', 'bt', 'speaker'];
for (const route of mixerRoutes) {
  const menu = $('mix-' + route);
  menu.add(new Option('Unknown', 'unknown'));
  for (let step = 0; step <= 15; step++) menu.add(new Option(step + '/15'));
  menu.onchange = () => send('mixer ' + route + ' ' + menu.value);
}

function render({frame, ...s}) {
  $('capture').href = $('frame').src = 'data:image/png;base64,' + frame;
  $('frame').alt = 'Mixtape · ' + names[s.screen] + (s.title ? ' · ' + s.title : '');
  $('profile').value = s.profile;
  $('screen').textContent = names[s.screen];
  $('time').textContent = clock(s.now);
  $('activity').textContent = s.headphonesRequired && s.screen === 'playback' ? 'Output required'
    : s.audio === 'clip' ? 'Spoken clip' : s.title || 'Silent fixtures';
  $('position').textContent = s.title ? (s.paused ? 'Paused · ' : '') + clock(s.positionMs) : '480 × 360';
  for (const k of ['wired','bt','charging']) $(k).checked = s[k];
  if (document.activeElement !== $('battery')) $('battery').value = s.battery;
  $('percent').textContent = s.battery + '%';
  $('mute').textContent = s.muteReason || '';
  for (const route of mixerRoutes) {
    const menu = $('mix-' + route);
    const value = s.mixer[route].toLowerCase();
    if (menu.value === value) continue;
    // The CLI can supply a different step count. Preserve it until an explicit edit.
    menu.querySelector('option:disabled')?.remove();
    menu.value = value;
    if (!menu.value) {
      const custom = new Option(value, value, false, true);
      custom.disabled = true;
      menu.add(custom);
    }
  }
  $('state').textContent = JSON.stringify(s, null, 2);
  $('current').textContent = s.api + ' · current';
  const remaining = Math.ceil(s.remainingMs / 1000) + ' s left';
  $('phase').textContent = ({
    idle:'The timing, dialog and −19 error are scripted. Start replay restarts the simulator and opens Settings.',
    checking:(s.updateStatus || 'Silent availability check') + ' · ' + remaining + '. Advance the clock to reveal Update player.',
    ready:'Turn to Update player and press Center to validate.',
    validating:(s.updateStatus || 'Silent validation') + ' · ' + remaining + ' (assumed timing). Turn the wheel to cancel.',
    dialog:s.replay === 'picker'
      ? 'Selected ' + s.location + '. Turn to focus a row, Center to choose. Confirm on OK.'
      : 'Blank destination · Center confirms OK. Menu cancels.',
    progress:'Simulated Android installer · ' + remaining,
    failed:'Injected result ' + s.code + ' · Invalid install location. The device path is unconfirmed.',
    unverified:'Phone selected. No installation or success is simulated.',
    canceled:'Canceled · Staged copy removed.',
    unavailable:'No matching update.'
  })[s.phase];
}
function send(event) {
  chain = chain.then(async () => {
    const res = await fetch('/event', {method:'POST', headers:{'X-Twin':'1'}, body:event});
    if (!res.ok) throw Error(String(res.status));
    render(await res.json());
    $('problem').textContent = '';
  }).catch(error => {
    stop();
    $('problem').textContent = 'Could not run ' + event + ' (' + error.message + '). Check the local server.';
  });
  return chain;
}
function stop() {
  clearInterval(timer);
  timer = undefined;
  $('run').textContent = 'Run clock';
}
$('run').onclick = () => {
  if (timer) return stop();
  $('run').textContent = 'Freeze';
  timer = setInterval(async () => {
    if (pending || document.hidden) return;
    pending = true;
    await send('tick 250');
    pending = false;
  }, 250);
};
$('profile').onchange = e => { e.target.blur(); send('profile ' + e.target.value); };
$('export').onclick = () => {
  stop();
  chain = chain.then(async () => {
    const res = await fetch('/session', {method:'POST', headers:{'X-Twin':'1'}});
    if (!res.ok) throw Error(String(res.status));
    const link = document.createElement('a');
    link.download = 'session.txt';
    link.href = URL.createObjectURL(await res.blob());
    link.click();
    setTimeout(() => URL.revokeObjectURL(link.href), 1000);
    $('problem').textContent = '';
  }).catch(() => { $('problem').textContent = 'Could not export session. Check the local server.'; });
};
$('reset').onclick = () => { stop(); send('reset'); };
$('replay').onclick = () => { stop(); send('replay ' + $('mode').value); };
for (const id of ['wired','bt','charging'])
  $(id).onchange = () => send(id + ($(id).checked ? ' on' : ' off'));
$('battery').oninput = e => $('percent').textContent = e.target.value + '%';
$('battery').onchange = e => send('battery ' + e.target.value);
for (const b of document.querySelectorAll('[data-event]')) b.onclick = () => send(b.dataset.event);

const keys = {ArrowUp:'wheel -1',ArrowDown:'wheel 1',ArrowLeft:'prev',ArrowRight:'next',
  Enter:'center',' ':'play',Escape:'menu',m:'hold'};
document.addEventListener('keydown', e => {
  if (e.target.matches('select') || e.altKey || e.ctrlKey || e.metaKey || !keys[e.key]) return;
  if (e.target.matches('input[type=range]') && e.key.startsWith('Arrow')) return;
  if (e.target.matches('button,a,input,summary') && ['Enter',' '].includes(e.key)) return;
  e.preventDefault();
  if (!e.repeat || keys[e.key].startsWith('wheel')) send(keys[e.key]);
});
// Keep pointer clicks from trapping subsequent transport shortcuts on buttons.
document.addEventListener('click', e => {
  if (e.detail && e.target.closest('button,input')) e.target.closest('button,input').blur();
});
const wheel = $('wheel');
const center = wheel.querySelector('[data-event=center]');
const wheelStep = Math.PI / 6;
let drag, hover, holdTimer, suppressClick = false;
function wheelPoint(e) {
  const r = wheel.getBoundingClientRect();
  const x = e.clientX - r.left - r.width/2, y = e.clientY - r.top - r.height/2;
  return {angle:Math.atan2(y, x), radius:Math.hypot(x, y), outer:r.width/2};
}
wheel.onpointerleave = () => { hover = null; };
wheel.onpointerdown = e => {
  hover = null;
  suppressClick = false;
  if (!e.isPrimary || e.button || e.target.closest('[data-event=center]')) return;
  drag = {angle:wheelPoint(e).angle,sum:0,id:e.pointerId};
  e.target.setPointerCapture(e.pointerId);
  if (e.target.closest('#menu')) holdTimer = setTimeout(() => {
    suppressClick = true;
    send('hold');
  }, 3000);
  if (e.target.closest('[data-event=play]')) holdTimer = setTimeout(() => {
    suppressClick = true;
    send('holdplay');
  }, 1500);
};
wheel.onpointermove = e => {
  if (drag && drag.id !== e.pointerId) return;
  if (!drag && (e.pointerType !== 'mouse' || e.buttons)) {
    hover = null;
    return;
  }
  const {angle, radius, outer} = wheelPoint(e);
  const turn = drag || hover;
  const d = angle - (turn?.angle ?? angle);
  const delta = Math.atan2(Math.sin(d), Math.cos(d));
  if (!drag) {
    const inner = center.getBoundingClientRect().width/2;
    if (radius <= inner || radius > outer) {
      hover = null;
      return;
    }
    // Restart on a quarter-turn jump or a chord that crosses the center
    // between samples (the two tangent angles bound a clear chord).
    const tangent = Math.acos(inner / radius);
    if (!hover || Math.abs(delta) >= Math.min(Math.PI/2, hover.tangent + tangent)) {
      hover = {angle, tangent, sum:0};
      return;
    }
    hover.tangent = tangent;
  }
  turn.angle = angle;
  turn.sum += delta;
  const steps = Math.trunc(turn.sum / wheelStep);
  if (!steps) return;
  turn.sum -= steps * wheelStep;
  if (drag) {
    suppressClick = true;
    clearTimeout(holdTimer);
  }
  send('wheel ' + steps);
};
wheel.onpointercancel = wheel.onpointerup = () => { drag = null; clearTimeout(holdTimer); };
wheel.addEventListener('click', e => {
  if (suppressClick && e.detail) { e.stopPropagation(); suppressClick = false; }
}, true);
$('menu').onclick = () => send('menu');
let lastScroll = -Infinity;
wheel.addEventListener('wheel', e => {
  e.preventDefault();
  hover = null;
  const delta = e.deltaY || e.deltaX;
  if (delta && e.timeStamp - lastScroll >= 90) {
    lastScroll = e.timeStamp;
    send('wheel ' + Math.sign(delta));
  }
}, {passive:false});
send('state');
