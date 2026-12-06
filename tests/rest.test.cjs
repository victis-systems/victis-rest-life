// The computer page's logic, checked against the same rules as the phone app.
const test = require('node:test');
const assert = require('node:assert/strict');
const R = require('../web/rest.js');

const H = 3600000;
const now = new Date(2026, 11, 6, 12, 0).getTime();
const at = (day, hour, minute = 0) => new Date(2026, 11, day, hour, minute).getTime();

// The same text the phone's Backup.kt writes (sorted keys, escaped new lines).
const phoneBackup =
  'victis-restlife-backup 1\n' +
  'i\tgoal_minutes\t450\n' +
  's\tnights\t' + at(5, 23) + ' 0012211\\n' + at(4, 23) + ' 000\n' +
  's\trests\t' + at(4, 23) + ' ' + at(5, 6) + ' 0\\n' + at(5, 23) + ' ' + at(6, 7) + ' 1\n' +
  'b\tsmart_alarm\ttrue\n';

test('reads a backup from the phone', () => {
  const v = R.parseBackup(phoneBackup);
  assert.equal(v.goal_minutes.v, 450);
  assert.equal(v.smart_alarm.v, true);
  const rests = R.rests(v);
  assert.equal(rests.length, 2);
  assert.deepEqual(rests[1], { startMs: at(5, 23), endMs: at(6, 7), edited: true });
  const nights = R.nights(v);
  assert.equal(nights.length, 2);
  assert.equal(nights[1].total, 7);
  assert.equal(nights[1].restless, 2);
});

test('writes back exactly what the phone wrote', () => {
  assert.equal(R.writeBackup(R.parseBackup(phoneBackup)), phoneBackup);
});

test('refuses what is not a whole Rest Life backup', () => {
  assert.equal(R.parseBackup('hello\n'), null);
  assert.equal(R.parseBackup(''), null);
  assert.equal(R.parseBackup(phoneBackup.slice(0, -5)), null);
  assert.equal(R.parseBackup('victis-launcher-backup 1\ni\tgoal\t8000\n'), null);
  assert.equal(R.parseBackup('x'.repeat(R.MAX_BYTES + 1)), null);
});

test('a byte order mark and Windows line endings are fine', () => {
  const v = R.parseBackup('﻿victis-restlife-backup 1\r\ni\tgoal_minutes\t450\r\n');
  assert.equal(v.goal_minutes.v, 450);
});

test('wrong types and bad numbers are left out, and step readings never come in', () => {
  const v = R.parseBackup('victis-restlife-backup 1\ns\tgoal_minutes\tlots\ni\trests\t5\ni\tmin_rest_hours\t99999999999\nl\tbed_start\tsoon\nb\tasked_steps\tmaybe\ns\tsteps\t1 2 3\ni\tsomething_new\t3\n');
  assert.deepEqual(Object.keys(v), ['something_new']);
  assert.equal(R.goalMinutes(v), 480);
});

test('step readings and debug settings stay out of a saved backup', () => {
  const out = R.writeBackup({ steps: { t: 's', v: '1 2 3' }, debug_auto_delay: { t: 'i', v: 8 }, goal_minutes: { t: 'i', v: 420 } });
  assert.equal(out, 'victis-restlife-backup 1\ni\tgoal_minutes\t420\n');
});

test('a rest you set replaces what it overlaps; a deleted one is remembered', () => {
  const v = R.parseBackup(phoneBackup);
  R.setRest(v, at(4, 22), at(5, 5));
  let rests = R.rests(v);
  assert.equal(rests.length, 2);
  assert.deepEqual(rests[0], { startMs: at(4, 22), endMs: at(5, 5), edited: true });
  R.deleteRest(v, at(5, 23));
  rests = R.rests(v);
  assert.equal(rests.length, 1);
  assert.deepEqual(R.notRests(v), [[at(5, 23), at(6, 7)]]);
  assert.equal(R.setRest(v, at(6, 3), at(6, 2)), false);
});

test('the week matches the phone: average, short of goal, bedtime spread', () => {
  const hours = [7, 8, 6, 7, 8, 6];
  const list = hours.map((h, i) => ({ startMs: at(i + 1, 23), endMs: at(i + 1, 23) + h * H, edited: false }));
  const w = R.week(list, at(7, 12), 480);
  assert.equal(w.daysWithRest, 6);
  assert.equal(w.averageMinutes, 420);
  assert.equal(w.shortMinutes, 360);
  assert.equal(w.bedtimeSpreadMinutes, 0);
  assert.equal(w.byDay.length, 7);
  // 11 PM, 1 AM and midnight are about 49 minutes apart either way, as on the phone.
  assert.equal(R.spreadMinutes([at(1, 23), at(3, 1), at(4, 0)]), 49);
});

test('the spreadsheet has the same columns as the phone', () => {
  const text = R.csv([{ startMs: at(5, 23, 15), endMs: at(6, 6, 45), edited: false }, { startMs: at(6, 14), endMs: at(6, 15, 30), edited: true }]);
  assert.equal(text, 'start,end,hours,set_by\n2026-12-05 23:15,2026-12-06 06:45,7.50,screen\n2026-12-06 14:00,2026-12-06 15:30,1.50,you\n');
});
