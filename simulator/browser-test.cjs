// Optional check with a local Playwright installation and a disposable twin server.
const {chromium} = require('playwright');
const assert = require('node:assert/strict');
const {execFileSync} = require('node:child_process');
const fs = require('node:fs');
const path = require('node:path');
process.chdir(__dirname);
process.env.TMPDIR = path.resolve('.build');
const origin = 'http://127.0.0.1:' + Number(process.env.TWIN_PORT || 49187) + '/';
(async () => {
  const browser = await chromium.launch({channel:'chrome', headless:true,
    args:['--disable-background-networking', '--disable-component-update', '--no-first-run']});
  try {
    const page = await browser.newPage({viewport:{width:1240,height:900}});
    const errors = [];
    page.on('pageerror', e => errors.push(e.message));
    await page.route('**/*', r => r.request().url().startsWith(origin)
      ? r.continue() : r.abort());
    await page.goto(origin);
    const expect = async fields => page.waitForFunction(fields => {
      const s = JSON.parse(document.querySelector('#state').textContent || '{}');
      return Object.entries(fields).every(([k,v]) => s[k] === v);
    }, fields, {timeout:4000});
    await expect({screen:'home'});
    await page.locator('#frame').evaluate(el => el.decode());
    assert.equal(await page.locator('#frame').evaluate(el => el.naturalWidth),480);
    fs.mkdirSync('shots',{recursive:true});
    await page.screenshot({path:'shots/desk.png', fullPage:true});
    const wheel = await page.locator('#wheel').boundingBox();
    const point = t => [wheel.x+wheel.width*(.5+Math.cos(t)*.36),wheel.y+wheel.height*(.5+Math.sin(t)*.36)];
    // Sweep over Next without pressing it, then reverse. Check the actual input stream.
    const events = [];
    page.on('request', r => { if (r.url() === origin+'event') events.push(r.postData()); });
    const hover = (t, steps=1) => page.mouse.move(...point(t), {steps});
    await hover(-.35);
    await hover(.35,12);
    await expect({home:1});
    await hover(-.35,12);
    await expect({home:0});
    // A pass across the hub, leaving and reentering, and a direct jump
    // between opposite sides must not accumulate extra wheel turns.
    await hover(Math.PI-.35,16);
    await page.mouse.move(wheel.x-20,wheel.y);
    await hover(0);
    await hover(Math.PI);
    await hover(Math.PI+.7,12);
    await expect({home:1});
    assert.deepEqual(events, ['wheel 1','wheel -1','wheel 1']);
    await page.mouse.wheel(0,-100);
    await expect({home:0});
    await page.click('#mixer summary');
    const setStep = async (route, value) => {
      await page.selectOption('#mix-' + route, value);
      await page.evaluate(() => chain);
      assert.equal(events.at(-1), 'mixer ' + route + ' ' + value);
    };
    await setStep('wired', '0/15');
    await expect({muteReason:'Device muted'});
    assert.equal(await page.textContent('#mute'), 'Device muted');
    await page.evaluate(() => send('mixer bt 4/10'));
    await setStep('speaker', '0/15');
    await setStep('wired', 'unknown');
    await expect({muteReason:null});
    assert.equal(await page.inputValue('#mix-bt'), '4/10');
    assert.equal(await page.inputValue('#mix-speaker'), '0/15');
    await setStep('bt', '11/15');
    await page.click('#mixer summary');
    await page.mouse.move(wheel.x-20,wheel.y);
    await page.mouse.move(...point(0));
    await page.mouse.down();
    await page.mouse.move(...point(.7),{steps:12});
    await page.mouse.up();
    await expect({home:1});
    await page.locator('#menu').hover();
    await page.mouse.down();
    await page.waitForTimeout(3100);
    await page.mouse.up();
    await expect({screen:'settings'});
    await page.keyboard.press('Escape');
    await expect({screen:'home',home:1});
    await page.click('[data-event="wheel -1"]');
    await expect({home:0});
    await page.keyboard.press('Enter');
    await expect({screen:'shelf'});
    await page.click('[data-event=center]');
    await expect({screen:'playback',track:0});
    await hover(-.35);
    await hover(.35,12);
    await page.evaluate(() => chain);
    assert.equal(events.at(-1),'wheel 1');
    assert.equal(await page.locator('#state').evaluate(el => JSON.parse(el.textContent).track),0);
    await page.click('[data-event=next]');
    await expect({track:1});
    await page.click('[data-event=prev]');
    await expect({track:0});
    await page.click('[data-event="wheel 1"]');
    await page.keyboard.press('ArrowRight');
    await expect({track:1});
    await page.click('#run');
    await page.waitForFunction(() => JSON.parse(document.querySelector('#state').textContent).now >= 1250);
    await page.click('#run');
    const jump = () => page.click('[data-event="tick 10000"]');
    await jump(); await jump();
    await page.waitForFunction(() => {
      const s = JSON.parse(document.querySelector('#state').textContent);
      return s.positionMs >= 20000 && Number(s.saved['bookmark.story.position']) === 15000;
    }, null, {timeout:4000});
    await page.click('#wired');
    await expect({headphonesRequired:true,paused:true});
    await page.click('#bt');
    await expect({bt:true,outputChoice:'aux',selectedOutput:'',paused:true});
    await page.click('[data-event="wheel 1"]');
    await page.click('[data-event=center]');
    await expect({selectedOutput:'bt:test',headphonesRequired:false,paused:true});
    await page.click('[data-event=restart]');
    await expect({screen:'home'});
    await page.click('#replay');
    await expect({phase:'checking'});
    const chooseUpdate = async () => {
      await jump(); await jump();
      await expect({phase:'ready'});
      for(let n=0;n<3;n++) await page.keyboard.press('ArrowDown');
      await page.keyboard.press('Enter');
      await page.keyboard.press('ArrowDown');
      await expect({phase:'ready',setting:1,updateAvailable:true});
      await page.keyboard.press('Enter');
      await expect({phase:'validating'});
    };
    await chooseUpdate();
    await jump(); await expect({phase:'dialog',staged:true});
    await page.keyboard.press('Enter');
    await jump(); await expect({phase:'failed',code:-19,staged:false});
    const exportSession = async () => {
      const [download] = await Promise.all([
        page.waitForEvent('download',{timeout:4000}), page.click('#export',{timeout:3000})
      ]);
      return fs.readFileSync(await download.path(),'utf8');
    };
    const session = await exportSession();
    const [header, ...lines] = session.trimEnd().split('\n');
    assert.match(header, /^# source-sha256 [a-f0-9]{64}$/);
    let elapsed = 0;
    assert.deepEqual(lines, events.flatMap(command => {
      if (command.startsWith('tick ')) elapsed += Number(command.slice(5));
      return ['# elapsed-ms '+elapsed, command];
    }));
    const replay = execFileSync('./twin',['run'],{encoding:'utf8',input:session+'shot browser-replay\n'});
    const state = JSON.parse(await page.textContent('#state'));
    assert.deepEqual(JSON.parse(replay.trimEnd().split('\n').at(-1)),state);
    const image = await page.getAttribute('#frame','src');
    assert.equal(image,'data:image/png;base64,' + fs.readFileSync('shots/browser-replay.png','base64'));
    for (const data of ['shot private', 'center\nshot private', 'candidate /private/input']) {
      const response = await page.request.post(origin+'event',{headers:{'X-Twin':'1'},data});
      assert.equal(response.status(),400);
    }
    await page.reload();
    await expect({phase:'failed',code:-19});
    assert.equal(await exportSession(),session);
    await page.selectOption('#mode', 'picker');
    await page.click('#replay');
    await expect({phase:'checking',replay:'picker'});
    await chooseUpdate();
    await jump();
    await expect({phase:'dialog',location:'Storage card'});
    await page.keyboard.press('ArrowUp');
    await page.keyboard.press('ArrowUp');
    await page.keyboard.press('Enter');
    await expect({focus:0,location:'Phone'});
    await page.click('#reset');
    await expect({screen:'home',now:0,bt:false});
    for (const route of ['wired', 'bt', 'speaker'])
      assert.equal(await page.inputValue('#mix-' + route), 'unknown');
    assert.equal(await exportSession(),header+'\n');
    await page.setViewportSize({width:390,height:844});
    await page.click('#mixer summary');
    await page.screenshot({path:'shots/mobile.png',fullPage:true});
    assert(await page.evaluate(() => document.documentElement.scrollWidth <= 390));
    assert.deepEqual(errors,[]);
    console.log('Browser controls, replay and layout PASS');
  } finally { await browser.close(); }
})().catch(e => {console.error(e);process.exitCode=1;});
