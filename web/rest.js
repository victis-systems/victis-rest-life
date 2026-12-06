/*
 * Rest Life on a computer: the same backup file as the phone, read and written here.
 * No network, no build step. Works in a browser (window.RestLife) and in Node (require) for tests.
 *
 * Backup format (shared with the phone app's Backup.kt):
 *   line 1: "victis-restlife-backup 1"
 *   then one line per value: "<type>\t<key>\t<value>", type i (whole number), l (long number),
 *   b (true/false) or s (text). In text, "\" is written "\\" and a new line "\n".
 *   Every line ends with a new line; a file that doesn't was cut short and is refused.
 */
(function (root) {
  'use strict';

  var HEADER = 'victis-restlife-backup 1';
  var MAX_BYTES = 1000000;
  var MIN = 60000;
  var HOUR = 60 * MIN;
  var DAY = 24 * HOUR;
  var KEEP_RESTS = 120;

  // The same list as Store.TYPES on the phone: a damaged file can't put a word where a number belongs.
  var TYPES = {
    goal_minutes: 'i', min_rest_hours: 'i', bed_start: 'l', asked_steps: 'b', welcomed: 'b',
    smart_alarm: 'b', wake_hour: 'i', wake_minute: 'i', alarm_window: 'i', alarm_at: 'l',
    alarm_sound: 'b', snooze_until: 'l', woke_at: 'l', woke_early: 'i',
    auto_bed: 'b', auto_from: 'i', auto_to: 'i', bed_auto: 'b', auto_armed: 'l',
    debug_auto_delay: 'i',
    'screen.log': 's', steps: 's', rests: 's', nights: 's', not_rests: 's'
  };

  function unescapeText(s) {
    var out = '';
    for (var i = 0; i < s.length; i++) {
      var c = s[i];
      if (c === '\\' && i + 1 < s.length) { out += s[i + 1] === 'n' ? '\n' : s[i + 1]; i++; }
      else out += c;
    }
    return out;
  }
  function escapeText(s) { return String(s).replace(/\\/g, '\\\\').replace(/\n/g, '\\n'); }

  /** The values in a backup as { key: { t, v } }, or null if the text isn't a whole Rest Life backup. */
  function parseBackup(text) {
    if (typeof text !== 'string' || text.length > MAX_BYTES) return null;
    if (text.charCodeAt(0) === 0xFEFF) text = text.slice(1);
    if (!text.endsWith('\n')) return null;
    var lines = text.split('\n').map(function (l) { return l.replace(/\r$/, ''); });
    if ((lines[0] || '').trim() !== HEADER) return null;
    var out = {};
    for (var i = 1; i < lines.length; i++) {
      var line = lines[i];
      var a = line.indexOf('\t');
      if (a < 0) continue;
      var b = line.indexOf('\t', a + 1);
      if (b < 0) continue;
      var type = line.slice(0, a), key = line.slice(a + 1, b), raw = line.slice(b + 1);
      if (type.length !== 1 || !key) continue;
      if (TYPES[key] && TYPES[key] !== type) continue;
      var v = unescapeText(raw), value;
      if (type === 'i') {
        if (!/^-?\d+$/.test(v)) continue;
        value = Number(v);
        if (value > 2147483647 || value < -2147483648) continue;
      } else if (type === 'l') {
        if (!/^-?\d+$/.test(v)) continue;
        value = Number(v);
        if (!Number.isSafeInteger(value)) continue;
      } else if (type === 'b') {
        if (/^true$/i.test(v)) value = true; else if (/^false$/i.test(v)) value = false; else continue;
      } else if (type === 's') value = v;
      else continue;
      out[key] = { t: type, v: value };
    }
    // Step readings belong to the phone they came from.
    delete out.steps;
    return out;
  }

  /** A backup file's text from { key: { t, v } }, keys sorted like the phone writes them. */
  function writeBackup(values) {
    var keys = Object.keys(values).filter(function (k) { return k !== 'steps' && k.indexOf('debug_') !== 0; }).sort();
    var out = HEADER + '\n';
    keys.forEach(function (k) {
      var e = values[k];
      if (!e || 'ilbs'.indexOf(e.t) < 0) return;
      out += e.t + '\t' + k + '\t' + escapeText(e.v) + '\n';
    });
    return out;
  }

  // ---- Rests: "start end edited" per line ----
  function rests(values) {
    var s = values.rests && values.rests.t === 's' ? values.rests.v : '';
    return s.split('\n').map(function (line) {
      var p = line.trim().split(' ');
      if (p.length < 2) return null;
      var a = Number(p[0]), b = Number(p[1]);
      if (!Number.isSafeInteger(a) || !Number.isSafeInteger(b) || b <= a || p[0] === '' || p[1] === '') return null;
      return { startMs: a, endMs: b, edited: p[2] === '1' };
    }).filter(Boolean).sort(function (x, y) { return x.startMs - y.startMs; });
  }

  function notRests(values) {
    var s = values.not_rests && values.not_rests.t === 's' ? values.not_rests.v : '';
    return s.split('\n').map(function (line) {
      var p = line.trim().split(' ');
      var a = Number(p[0]), b = Number(p[1]);
      return p.length >= 2 && Number.isSafeInteger(a) && Number.isSafeInteger(b) && b > a ? [a, b] : null;
    }).filter(Boolean);
  }

  function putRests(values, list) {
    list = list.slice().sort(function (x, y) { return x.startMs - y.startMs; }).slice(-KEEP_RESTS);
    values.rests = { t: 's', v: list.map(function (r) { return r.startMs + ' ' + r.endMs + ' ' + (r.edited ? 1 : 0); }).join('\n') };
  }

  /** A rest the person set: replaces anything it overlaps, like on the phone. */
  function setRest(values, startMs, endMs) {
    if (!(endMs > startMs)) return false;
    var keep = rests(values).filter(function (r) { return !(r.startMs < endMs && r.endMs > startMs); });
    keep.push({ startMs: startMs, endMs: endMs, edited: true });
    putRests(values, keep);
    return true;
  }

  /** Removes a rest and remembers it wasn't one, so the phone won't find it again. */
  function deleteRest(values, startMs) {
    var all = rests(values);
    var gone = all.filter(function (r) { return r.startMs === startMs; });
    putRests(values, all.filter(function (r) { return r.startMs !== startMs; }));
    if (gone.length) {
      var not = notRests(values).concat(gone.map(function (r) { return [r.startMs, r.endMs]; })).slice(-KEEP_RESTS);
      values.not_rests = { t: 's', v: not.map(function (p) { return p[0] + ' ' + p[1]; }).join('\n') };
    }
  }

  // ---- Bed mode nights: "start minutes" per line; one digit a minute: 0 still, 1 light, 2 restless ----
  function nights(values) {
    var s = values.nights && values.nights.t === 's' ? values.nights.v : '';
    return s.split('\n').map(function (line) {
      var p = line.trim().split(' ');
      var start = Number(p[0]);
      if (p.length < 2 || !Number.isSafeInteger(start) || !/^[012]+$/.test(p[1])) return null;
      var m = p[1], still = 0, light = 0, restless = 0;
      for (var i = 0; i < m.length; i++) { if (m[i] === '0') still++; else if (m[i] === '1') light++; else restless++; }
      return { startMs: start, total: m.length, still: still, light: light, restless: restless, minutes: m };
    }).filter(Boolean).sort(function (x, y) { return x.startMs - y.startMs; });
  }

  function goalMinutes(values) {
    var g = values.goal_minutes && values.goal_minutes.t === 'i' ? values.goal_minutes.v : 480;
    return Math.min(720, Math.max(240, g));
  }

  // ---- The week, worked out like Week.kt ----
  function dayKey(ms) {
    var d = new Date(ms);
    return d.getFullYear() + '-' + String(d.getMonth() + 1).padStart(2, '0') + '-' + String(d.getDate()).padStart(2, '0');
  }
  function lastDays(nowMs, n) {
    var out = [], d = new Date(nowMs);
    for (var i = 0; i < n; i++) { out.push(dayKey(new Date(d.getFullYear(), d.getMonth(), d.getDate() - i, 12).getTime())); }
    return out;
  }
  function minuteFromNoon(ms) { var d = new Date(ms); return ((d.getHours() * 60 + d.getMinutes()) - 720 + 1440) % 1440; }
  function spreadMinutes(starts) {
    if (starts.length < 3) return -1;
    var angles = starts.map(function (s) { return minuteFromNoon(s) / 1440 * 2 * Math.PI; });
    var sx = 0, sy = 0;
    angles.forEach(function (a) { sx += Math.cos(a); sy += Math.sin(a); });
    var mean = Math.atan2(sy, sx), sum = 0;
    angles.forEach(function (a) {
      var d = Math.abs(a - mean) % (2 * Math.PI);
      if (d > Math.PI) d = 2 * Math.PI - d;
      var m = d / (2 * Math.PI) * 1440;
      sum += m * m;
    });
    return Math.round(Math.sqrt(sum / angles.length));
  }
  function minutesOf(r) { return Math.floor((r.endMs - r.startMs) / MIN); }

  function week(list, nowMs, goal) {
    var days = lastDays(nowMs, 7);
    var inWeek = list.filter(function (r) { return days.indexOf(dayKey(r.endMs)) >= 0 && r.endMs > r.startMs; });
    var byDay = {}, mains = {};
    inWeek.forEach(function (r) {
      var k = dayKey(r.endMs);
      byDay[k] = (byDay[k] || 0) + minutesOf(r);
      if (!mains[k] || minutesOf(r) > minutesOf(mains[k])) mains[k] = r;
    });
    var keys = Object.keys(byDay), total = 0, short = 0;
    keys.forEach(function (k) { total += byDay[k]; short += Math.max(0, goal - byDay[k]); });
    return {
      daysWithRest: keys.length,
      averageMinutes: keys.length ? Math.floor(total / keys.length) : 0,
      bedtimeSpreadMinutes: spreadMinutes(keys.map(function (k) { return mains[k].startMs; })),
      shortMinutes: short,
      byDay: days.slice().reverse().map(function (k) { return { day: k, minutes: byDay[k] || 0 }; })
    };
  }

  function hm(minutes) { minutes = Math.max(0, Math.round(minutes)); return Math.floor(minutes / 60) + 'h ' + String(minutes % 60).padStart(2, '0') + 'm'; }

  function pad(n) { return String(n).padStart(2, '0'); }
  function stamp(ms) { var d = new Date(ms); return dayKey(ms) + ' ' + pad(d.getHours()) + ':' + pad(d.getMinutes()); }

  /** The rests as a spreadsheet, the same columns as the phone's Csv.kt. */
  function csv(list) {
    return 'start,end,hours,set_by\n' + list.map(function (r) {
      return stamp(r.startMs) + ',' + stamp(r.endMs) + ',' + (minutesOf(r) / 60).toFixed(2) + ',' + (r.edited ? 'you' : 'screen');
    }).join('\n') + (list.length ? '\n' : '');
  }

  var api = {
    HEADER: HEADER, TYPES: TYPES, MAX_BYTES: MAX_BYTES,
    parseBackup: parseBackup, writeBackup: writeBackup,
    rests: rests, notRests: notRests, setRest: setRest, deleteRest: deleteRest,
    nights: nights, goalMinutes: goalMinutes, week: week, spreadMinutes: spreadMinutes,
    hm: hm, csv: csv, dayKey: dayKey, minutesOf: minutesOf, HOUR: HOUR, DAY: DAY
  };
  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  else root.RestLife = api;
})(this);
