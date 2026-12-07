/* Rest Life computer page. Everything stays in this browser (localStorage); nothing is sent anywhere, except a bug
 * report the person writes and sends with Report a bug (victis-report-bug.js, to bugs.victis.systems). */
(function () {
  'use strict';
  var R = window.RestLife;
  var KEY = 'restlife.web.v1';
  var values = load();
  var fixing = null; // start time of the rest being fixed

  function $(id) { return document.getElementById(id); }
  function load() {
    try { var v = JSON.parse(localStorage.getItem(KEY) || '{}'); return v && typeof v === 'object' ? v : {}; } catch (e) { return {}; }
  }
  function keep() { try { localStorage.setItem(KEY, JSON.stringify(values)); } catch (e) { say('This browser would not keep the changes.', true); } }
  function say(text, bad) { var m = $('msg'); m.textContent = text; m.className = 'msg' + (bad ? ' bad' : ''); }

  var timeFmt = new Intl.DateTimeFormat(undefined, { hour: 'numeric', minute: '2-digit' });
  var dayFmt = new Intl.DateTimeFormat(undefined, { weekday: 'short', day: 'numeric', month: 'short' });
  function t(ms) { return timeFmt.format(new Date(ms)); }
  function d(ms) { return dayFmt.format(new Date(ms)); }
  function localInput(ms) {
    var x = new Date(ms - new Date(ms).getTimezoneOffset() * 60000);
    return x.toISOString().slice(0, 16);
  }
  function fromInput(s) { var ms = new Date(s).getTime(); return isNaN(ms) ? NaN : ms; }

  function el(tag, text, cls) { var e = document.createElement(tag); if (text != null) e.textContent = text; if (cls) e.className = cls; return e; }

  function render() {
    var now = Date.now();
    var list = R.rests(values);
    var goal = R.goalMinutes(values);
    $('empty').hidden = list.length > 0;

    var recent = list.filter(function (r) { return r.endMs <= now && r.endMs >= now - R.DAY; });
    var newest = recent.length ? recent[recent.length - 1] : null;
    $('last').hidden = !newest;
    if (newest) {
      $('last-len').textContent = R.hm(R.minutesOf(newest));
      $('last-when').textContent = t(newest.startMs) + ' to ' + t(newest.endMs);
      $('last-how').textContent = newest.edited ? 'You set this one.' : 'Worked out from your screen times.';
    }

    var w = R.week(list, now, goal);
    $('weekbox').hidden = w.daysWithRest === 0;
    var bars = $('bars'), days = $('days');
    bars.textContent = ''; days.textContent = '';
    var top = Math.max(goal, 60, Math.max.apply(null, w.byDay.map(function (x) { return x.minutes; })));
    w.byDay.forEach(function (x) {
      var b = el('div', null, 'bar' + (x.minutes ? '' : ' empty'));
      b.style.height = Math.max(2, Math.round(x.minutes / top * 150)) + 'px';
      b.title = x.day + ': ' + R.hm(x.minutes);
      bars.appendChild(b);
      days.appendChild(el('div', new Intl.DateTimeFormat(undefined, { weekday: 'short' }).format(new Date(x.day + 'T12:00'))));
    });
    var g = el('div', null, 'goal'); g.style.bottom = Math.round(goal / top * 150) + 'px'; bars.appendChild(g);
    bars.setAttribute('aria-label', 'Hours of rest each day this week: ' + w.byDay.map(function (x) { return x.day + ' ' + R.hm(x.minutes); }).join(', '));
    $('week-avg').textContent = 'Average ' + R.hm(w.averageMinutes) + ' a day over ' + w.daysWithRest + ' days';
    $('week-steady').textContent = w.bedtimeSpreadMinutes >= 0 ? 'Bedtime moves about ' + R.hm(w.bedtimeSpreadMinutes) + ' from night to night.' : '';
    $('week-goal').textContent = w.shortMinutes > 0 ? R.hm(w.shortMinutes) + ' short of your ' + R.hm(goal) + ' goal this week.' : 'You met your ' + R.hm(goal) + ' goal every day this week.';

    var ul = $('list'); ul.textContent = '';
    if (!list.length) ul.appendChild(el('li', 'None yet.', 'faint'));
    list.slice().reverse().slice(0, 60).forEach(function (r) {
      var li = el('li');
      li.appendChild(el('span', d(r.endMs) + ', ' + t(r.startMs) + ' to ' + t(r.endMs) + ', ' + R.hm(R.minutesOf(r)) + (r.edited ? ' (you set)' : '')));
      var row = el('span', null, 'row');
      var fix = el('button', 'Fix', 'btn small'); fix.type = 'button';
      fix.addEventListener('click', function () { startFix(r); });
      var del = el('button', 'Delete', 'btn small danger'); del.type = 'button';
      del.addEventListener('click', function () {
        if (!window.confirm('Delete this rest? Your phone won\'t find it again once you load this backup there.')) return;
        R.deleteRest(values, r.startMs); keep(); say('Deleted.'); render();
      });
      row.appendChild(fix); row.appendChild(del); li.appendChild(row); ul.appendChild(li);
    });

    var ns = R.nights(values);
    $('nightsbox').hidden = ns.length === 0;
    var nl = $('nights'); nl.textContent = '';
    ns.slice().reverse().slice(0, 30).forEach(function (n) {
      nl.appendChild(el('li', d(n.startMs) + ': ' + R.hm(n.total) + ' in bed. Still ' + R.hm(n.still) + ', light ' + R.hm(n.light) + ', restless ' + R.hm(n.restless)));
    });

    var sel = $('goal');
    if (!sel.options.length) {
      for (var m = 240; m <= 720; m += 30) { var o = el('option', R.hm(m)); o.value = String(m); sel.appendChild(o); }
    }
    sel.value = String(goal);
  }

  function startFix(r) {
    fixing = r.startMs;
    $('start').value = localInput(r.startMs);
    $('end').value = localInput(r.endMs);
    $('add-btn').textContent = 'Save times';
    $('cancel-fix').hidden = false;
    $('start').focus();
  }
  function endFix() { fixing = null; $('add-btn').textContent = 'Add a rest'; $('cancel-fix').hidden = true; $('add').reset(); }

  $('add').addEventListener('submit', function (e) {
    e.preventDefault();
    var s = fromInput($('start').value), en = fromInput($('end').value);
    if (isNaN(s) || isNaN(en)) { say('Pick both times.', true); return; }
    if (en <= s) { say('Getting up has to come after lying down.', true); return; }
    if (en - s > 24 * R.HOUR) { say('A rest can be at most 24 hours.', true); return; }
    if (en > Date.now() + 60000) { say('That time hasn\'t happened yet.', true); return; }
    if (fixing != null) { var all = R.rests(values).filter(function (r) { return r.startMs !== fixing; }); values.rests = { t: 's', v: all.map(function (r) { return r.startMs + ' ' + r.endMs + ' ' + (r.edited ? 1 : 0); }).join('\n') }; }
    R.setRest(values, s, en);
    keep(); say(fixing != null ? 'Times saved.' : 'Rest added.'); endFix(); render();
  });
  $('cancel-fix').addEventListener('click', endFix);

  $('goal').addEventListener('change', function () {
    values.goal_minutes = { t: 'i', v: Number($('goal').value) }; keep(); render();
  });

  $('file').addEventListener('change', function () {
    var f = $('file').files[0];
    if (!f) return;
    if (f.size > R.MAX_BYTES) { say('That file is too big to be a Rest Life backup.', true); $('file').value = ''; return; }
    var reader = new FileReader();
    reader.onload = function () {
      var parsed = R.parseBackup(String(reader.result));
      $('file').value = '';
      if (!parsed) { say('That file isn\'t a Rest Life backup.', true); return; }
      values = parsed; keep(); say('Backup opened: ' + R.rests(values).length + ' rests.'); render();
    };
    reader.onerror = function () { say('That file could not be read.', true); };
    reader.readAsText(f);
  });

  function download(name, text, type) {
    var url = URL.createObjectURL(new Blob([text], { type: type }));
    var a = el('a'); a.href = url; a.download = name; document.body.appendChild(a); a.click(); a.remove();
    setTimeout(function () { URL.revokeObjectURL(url); }, 1000);
  }
  function today() { return R.dayKey(Date.now()); }
  $('save').addEventListener('click', function () { download('rest-life-backup-' + today() + '.txt', R.writeBackup(values), 'text/plain'); say('Backup saved.'); });
  $('csv').addEventListener('click', function () { download('rest-life-' + today() + '.csv', R.csv(R.rests(values)), 'text/csv'); say('Spreadsheet saved.'); });

  // Report a bug (victis-report-bug.js): sends only what its screen shows, only on Send. Version matches the app's versionName.
  var bugs = window.VictisReportBug;
  if (bugs) bugs.init({ app: 'victis-rest-life', name: 'Rest Life', version: '1.0.0' });
  $('report-bug').addEventListener('click', function () { if (bugs) bugs.open(); else say('Report a bug could not load. Reload the page and try again.', true); });

  render();
})();
