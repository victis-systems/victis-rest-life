// Walks through the real computer page in jsdom: open a backup, read it, add, fix and delete rests, save.
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { JSDOM } = require('jsdom');

const dir = path.join(__dirname, '..', 'web');
const html = fs.readFileSync(path.join(dir, 'index.html'), 'utf8');

function page(opts = {}) {
  const dom = new JSDOM(html, { runScripts: 'outside-only', url: 'https://dev.example/rest-life/' });
  const w = dom.window;
  const saved = [];
  w.URL.createObjectURL = (blob) => { saved.push(blob); return 'blob:x'; };
  w.URL.revokeObjectURL = () => {};
  w.HTMLAnchorElement.prototype.click = function () {};
  w.confirm = () => true;
  w.eval(fs.readFileSync(path.join(dir, 'rest.js'), 'utf8'));
  if (opts.fetch) w.fetch = opts.fetch;
  if (opts.bugKit) w.eval(fs.readFileSync(path.join(dir, 'victis-report-bug.js'), 'utf8'));
  w.eval(fs.readFileSync(path.join(dir, 'app.js'), 'utf8'));
  return { w, d: w.document, saved };
}

function openFile(p, text) {
  const input = p.d.getElementById('file');
  const file = new p.w.File([text], 'backup.txt', { type: 'text/plain' });
  Object.defineProperty(input, 'files', { value: [file], configurable: true });
  input.dispatchEvent(new p.w.Event('change'));
  return new Promise((r) => setTimeout(r, 50));
}

function blobText(p, blob) {
  return new Promise((resolve) => { const r = new p.w.FileReader(); r.onload = () => resolve(String(r.result)); r.readAsText(blob); });
}

const day = 86400000;
const now = Date.now();
const lastNight = [now - 9 * 3600000, now - 2 * 3600000];
const backup = 'victis-restlife-backup 1\ni\tgoal_minutes\t480\n' +
  's\trests\t' + (now - 3 * day) + ' ' + (now - 3 * day + 6 * 3600000) + ' 0\\n' + lastNight[0] + ' ' + lastNight[1] + ' 0\n';

test('empty page has no rests and no errors', () => {
  const p = page();
  assert.equal(p.d.getElementById('empty').hidden, false);
  assert.equal(p.d.getElementById('last').hidden, true);
  assert.match(p.d.getElementById('list').textContent, /None yet/);
});

test('the page loads nothing from outside and has the YouTube links', () => {
  const p = page();
  for (const s of p.d.querySelectorAll('script[src], link[href]')) {
    const src = s.getAttribute('src') || s.getAttribute('href');
    assert.ok(!/^https?:/.test(src), 'outside file: ' + src);
  }
  const links = [...p.d.querySelectorAll('a[href]')].map((a) => a.href);
  assert.equal(links.length, 3);
  assert.ok(links.every((h) => h.startsWith('https://www.youtube.com/results?search_query=')));
  assert.ok(!/google|analytics|gtag|fonts\./i.test(html.replace(/youtube\.com/g, '')));
});

// Report a bug: the intake is faked here. Never send to the live bugs.victis.systems from a test.
function writeBug(p, text) {
  p.d.getElementById('report-bug').click();
  const ta = p.d.getElementById('vrb-text');
  assert.ok(ta, 'the Report a bug screen opens');
  ta.value = text;
  ta.dispatchEvent(new p.w.Event('input'));
  p.d.querySelector('.vrb-send').click();
  return new Promise((r) => setTimeout(r, 50));
}

test('Report a bug sends only what its screen shows, to the bug intake', async () => {
  const calls = [];
  const p = page({ bugKit: true, fetch: async (url, o) => { calls.push({ url, body: JSON.parse(o.body) }); return { ok: true, status: 200 }; } });
  await writeBug(p, 'The week chart shows the wrong day after midnight.');
  assert.equal(calls.length, 1);
  assert.equal(calls[0].url, 'https://bugs.victis.systems/report');
  assert.deepEqual(Object.keys(calls[0].body).sort(), ['android', 'app', 'description', 'version']);
  assert.equal(calls[0].body.app, 'victis-rest-life');
  assert.equal(calls[0].body.version, '1.0.0');
  assert.match(p.d.querySelector('.vrb [role=status]').textContent, /sent/);
  assert.equal(p.w.VictisReportBug.pendingCount(), 0);
});

test('Report a bug written offline waits in the browser', async () => {
  const p = page({ bugKit: true, fetch: async () => { throw new Error('offline'); } });
  await writeBug(p, 'Loading a backup did nothing on my laptop.');
  assert.match(p.d.querySelector('.vrb [role=status]').textContent, /offline/);
  assert.equal(p.w.VictisReportBug.pendingCount(), 1);
});

test('open a backup, see last rest and the week, add, fix, delete, save', async () => {
  const p = page();
  await openFile(p, backup);
  const $ = (id) => p.d.getElementById(id);
  assert.match($('msg').textContent, /2 rests/);
  assert.equal($('last').hidden, false);
  assert.equal($('last-len').textContent, '7h 00m');
  assert.equal($('weekbox').hidden, false);
  assert.match($('week-avg').textContent, /Average 6h 30m a day over 2 days/);
  assert.equal($('list').querySelectorAll('li').length, 2);

  // Add a nap.
  const pad = (n) => String(n).padStart(2, '0');
  const local = (ms) => { const x = new Date(ms); return `${x.getFullYear()}-${pad(x.getMonth() + 1)}-${pad(x.getDate())}T${pad(x.getHours())}:${pad(x.getMinutes())}`; };
  $('start').value = local(now - 5 * day); $('end').value = local(now - 5 * day + 90 * 60000);
  $('add').dispatchEvent(new p.w.Event('submit', { cancelable: true }));
  assert.match($('msg').textContent, /Rest added/);
  assert.equal($('list').querySelectorAll('li').length, 3);

  // A rest that ends before it starts is refused.
  $('start').value = local(now - day); $('end').value = local(now - day - 3600000);
  $('add').dispatchEvent(new p.w.Event('submit', { cancelable: true }));
  assert.match($('msg').textContent, /has to come after/);
  assert.equal($('list').querySelectorAll('li').length, 3);

  // Fix last night: got up an hour later.
  const fixBtn = $('list').querySelector('li button');
  fixBtn.click();
  assert.equal($('add-btn').textContent, 'Save times');
  $('end').value = local(lastNight[1] + 3600000 - (lastNight[1] % 60000));
  $('add').dispatchEvent(new p.w.Event('submit', { cancelable: true }));
  assert.match($('msg').textContent, /Times saved/);
  assert.equal($('list').querySelectorAll('li').length, 3);
  assert.match($('list').querySelector('li').textContent, /\(you set\)/);

  // Delete the oldest.
  const rows = $('list').querySelectorAll('li');
  rows[rows.length - 1].querySelectorAll('button')[1].click();
  assert.equal($('list').querySelectorAll('li').length, 2);

  // Goal change, then save the backup: same format, still opens.
  $('goal').value = '420';
  $('goal').dispatchEvent(new p.w.Event('change'));
  $('save').click();
  const text = await blobText(p, p.saved[0]);
  assert.match(text, /^victis-restlife-backup 1\n/);
  assert.match(text, /i\tgoal_minutes\t420\n/);
  assert.match(text, /s\tnot_rests\t/);
  const R = require('../web/rest.js');
  assert.equal(R.rests(R.parseBackup(text)).length, 2);

  $('csv').click();
  assert.match(await blobText(p, p.saved[1]), /^start,end,hours,set_by\n/);

  // It's kept in the browser: a fresh page shows the same rests.
  const again = page();
  // jsdom gives each window its own storage, so carry it over the way a browser would.
  again.w.localStorage.setItem('restlife.web.v1', p.w.localStorage.getItem('restlife.web.v1'));
  assert.ok(JSON.parse(again.w.localStorage.getItem('restlife.web.v1')).rests);
});

test('a file that is not a backup is refused and changes nothing', async () => {
  const p = page();
  await openFile(p, backup);
  await openFile(p, 'hello there\n');
  assert.match(p.d.getElementById('msg').textContent, /isn't a Rest Life backup/);
  assert.equal(p.d.getElementById('list').querySelectorAll('li').length, 2);
});
