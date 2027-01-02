/**
 * Money V1 to the money sheet. One way: the app sends everything it holds each time, and this works
 * out the day rows again from that. So an edit or a delete in the app corrects the sheet, and
 * sending twice changes nothing.
 *
 * From the day the app was set up, a day that is over, or that has an entry, shows only what was
 * typed in the app. An ended day with no entry says so, since it may only have been forgotten. Every other day keeps its plan. The plan under a replaced day is kept in a
 * hidden tab, and comes back if the day's entries are deleted, or from the Money V1 menu.
 */
var FIRST_ROW = 7;       // the 1st of the month; the day number is added to the row before it
var FIRST_COL = 4;       // D, "SBI in"
var NOTE_COL = 20;       // T
var HEADERS = ['SBI in', 'Slice in', 'SBI → Slice', 'Card payment', 'Saved (SIP, chit fund)', 'Loans repaid',
  'Daily', 'Fun', 'Bills', 'One-off', 'Pass-through', 'Card', 'SBI'];
var COLS = ['sbiIn', 'sliceIn', 'toSlice', 'toCard', 'saved', 'loans', 'DAILY', 'FUN', 'BILLS', 'ONE_OFF', 'pass', 'byCard', 'bySbi'];
var MONTHS = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];
var PLAN_TAB = 'App plan';
var APP_TAB = 'App';

function onOpen() {
  SpreadsheetApp.getUi().createMenu('Money V1').addItem('Put the plan back in every day', 'putPlanBack').addToUi();
}

function doGet() { return reply({ ok: true }); }

function doPost(e) {
  var lock = LockService.getScriptLock();
  try {
    lock.waitLock(20000);
    return reply(update(SpreadsheetApp.getActiveSpreadsheet(), JSON.parse(e.postData.contents)));
  } catch (err) {
    return reply({ ok: false, error: String(err && err.message || err) });
  } finally {
    lock.releaseLock();
  }
}

function reply(o) {
  return ContentService.createTextOutput(JSON.stringify(o)).setMimeType(ContentService.MimeType.JSON);
}

// Working out the rows. Nothing here touches the sheet.

/** Which of the sheet's accounts this is, or '' when the sheet has no place for it. */
function roleOf(account) {
  if (account.kind === 'CARD') return 'card';
  if (account.kind === 'INVESTMENT') return 'inv';
  if (/slice/i.test(account.name)) return 'slice';
  if (/sbi|state bank/i.test(account.name)) return 'sbi';
  return '';
}

function tell(role) { return { sbi: 'SBI', slice: 'Slice', card: 'card', inv: 'investment' }[role]; }

/** day -> { cells, notes }, and the entries the month tabs have no place for. Amounts stay in paise. */
function dayRows(data) {
  var accounts = {}, days = {}, skipped = [];
  data.accounts.forEach(function (a) { accounts[a.id] = { name: a.name, role: roleOf(a) }; });

  function day(date) {
    if (!days[date]) {
      days[date] = { cells: {}, notes: [] };
      COLS.forEach(function (c) { days[date].cells[c] = 0; });
    }
    return days[date];
  }
  // The sheet has columns only for moves out of SBI, so every other move goes through SBI on paper.
  function out(c, role, n) {
    if (role === 'slice') c.toSlice -= n; else if (role === 'card') c.toCard -= n; else if (role === 'inv') c.saved -= n;
  }
  function into(c, role, n) {
    if (role === 'slice') c.toSlice += n; else if (role === 'card') c.toCard += n; else if (role === 'inv') c.saved += n;
  }

  data.entries.forEach(function (e) {
    if (e.type === 'VALUE') return;
    var from = accounts[e.from], to = accounts[e.to], n = e.amount, rs = ' - ' + n / 100;
    if ((from && !from.role) || (to && !to.role)) {
      skipped.push(e.date + ': ' + (e.note || 'no note') + rs + ', ' + [from, to].filter(Boolean).map(function (a) { return a.name; }).join(' to '));
      day(e.date);
      return;
    }
    var d = day(e.date), c = d.cells;
    if (e.type === 'IN') {
      if (to.role === 'sbi') c.sbiIn += n;
      else if (to.role === 'slice') c.sliceIn += n;
      else { c.ONE_OFF -= n; c.byCard -= n; }
      d.notes.push((e.note || 'Came in') + rs + ' (into ' + tell(to.role) + ')');
    } else if (e.type === 'OUT') {
      c[e.group] += n;
      if (from.role === 'sbi') c.bySbi += n;
      if (from.role === 'card') c.byCard += n;
      d.notes.push((e.note || 'Spent') + rs + ' (' + tell(from.role) + ')');
    } else if (e.type === 'LOAN') {
      c.loans += n;
      out(c, from.role, n);
      // The Loans tab finds a person's payments by these words.
      d.notes.push('Loan: ' + e.loan + rs + ' (' + tell(from.role) + ')');
    } else {
      out(c, from.role, n);
      into(c, to.role, n);
      d.notes.push((e.note ? e.note + ': ' : '') + from.name + ' to ' + to.name + rs);
    }
  });
  data.borrowed.forEach(function (b) {
    var to = accounts[b.to], d = day(b.date);
    if (!to.role) { skipped.push(b.date + ': borrowed from ' + b.name + ' - ' + b.amount / 100 + ', into ' + to.name); return; }
    d.cells.pass -= b.amount;
    if (to.role === 'sbi') d.cells.bySbi -= b.amount;
    d.notes.push('Borrowed from ' + b.name + ' - ' + b.amount / 100 + ' (into ' + tell(to.role) + ')');
  });

  // No money is made up for a day with nothing typed, but it isn't called a day nothing was spent either.
  (data.quiet || []).forEach(function (date) { if (!days[date]) day(date).notes.push('Spent nothing'); });
  for (var t = at(data.since); t < at(data.today); t += 864e5) {
    var date = new Date(t).toISOString().slice(0, 10);
    if (!days[date]) day(date).notes.push('Nothing entered');
  }
  return { days: days, skipped: skipped };
}

function at(date) { return Date.parse(date + 'T00:00:00Z'); }

/** A text cell that can never be read as a formula. */
function text(s) { return /^[=+\-@]/.test(s) ? "'" + s : s; }

function place(date) {
  var p = date.split('-');
  return { tab: MONTHS[Number(p[1]) - 1] + ' ' + p[0], row: FIRST_ROW - 1 + Number(p[2]) };
}

// Writing them

function update(book, data) {
  if (data.v !== 1) throw new Error('The app and the sheet script are different versions. Update the script.');
  var made = dayRows(data), dates = Object.keys(made.days).sort(), tabs = {};

  // Look at every tab first, so that a surprise stops this before anything is changed.
  dates.forEach(function (date) {
    var p = place(date);
    if (tabs[p.tab]) return;
    var tab = book.getSheetByName(p.tab);
    if (!tab) throw new Error('The sheet has no tab called ' + p.tab + '.');
    var heads = tab.getRange(FIRST_ROW - 2, FIRST_COL, 1, HEADERS.length).getValues()[0];
    HEADERS.forEach(function (h, i) {
      if (heads[i] !== h) throw new Error(p.tab + ': expected the column "' + h + '" but found "' + heads[i] + '". Nothing was changed.');
    });
    tabs[p.tab] = tab;
  });

  var plan = openPlan(book), changed = 0;
  dates.forEach(function (date) {
    var p = place(date), tab = tabs[p.tab], d = made.days[date];
    var cells = tab.getRange(p.row, FIRST_COL, 1, COLS.length), note = tab.getRange(p.row, NOTE_COL);
    if (!plan.rows[date]) plan.keep(date, asTyped(cells), asTyped(note)[0]);
    var want = COLS.map(function (c) { return d.cells[c] ? d.cells[c] / 100 : ''; }), words = d.notes.join('\n');
    var same = cells.getFormulas()[0].every(function (f) { return !f; }) &&
      JSON.stringify(cells.getValues()[0]) === JSON.stringify(want) && note.getValue() === words;
    if (same) return;
    cells.setValues([want]);
    note.setValue(text(words));
    changed++;
  });
  // A day whose entries were all deleted, and that isn't over, goes back to its plan.
  Object.keys(plan.rows).forEach(function (date) {
    if (made.days[date] || date < data.since) return;
    plan.restore(date);
    changed++;
  });
  plan.save();
  SpreadsheetApp.flush();

  var checks = compare(book, data, made.days);
  writeAppTab(book, data, checks, made.skipped);
  return { ok: true, changed: changed, checks: checks, skipped: made.skipped };
}

function asTyped(range) {
  var values = range.getValues()[0];
  return range.getFormulas()[0].map(function (f, i) { return f || values[i]; });
}

/** The plan under each replaced day, in a hidden tab: date, the thirteen cells, the note. */
function openPlan(book) {
  var tab = book.getSheetByName(PLAN_TAB);
  if (!tab) { tab = book.insertSheet(PLAN_TAB, book.getSheets().length); tab.hideSheet(); }
  var rows = {}, used = tab.getLastRow(), dirty = false;
  if (used) tab.getRange(1, 1, used, 1).getValues().forEach(function (r) { var kept = JSON.parse(r[0]); rows[kept.date] = kept; });
  return {
    rows: rows,
    keep: function (date, cells, note) { rows[date] = { date: date, cells: cells, note: note }; this.save(); },
    restore: function (date) {
      var p = place(date), tab = book.getSheetByName(p.tab);
      tab.getRange(p.row, FIRST_COL, 1, COLS.length).setValues([rows[date].cells]);
      tab.getRange(p.row, NOTE_COL).setValue(text(rows[date].note));
      delete rows[date];
      dirty = true;
    },
    // Written before the day itself is, so the plan can't be lost half way.
    save: function () {
      var lines = Object.keys(rows).sort().map(function (k) { return [JSON.stringify(rows[k])]; });
      if (dirty) tab.clearContents();
      if (lines.length) tab.getRange(1, 1, lines.length, 1).setValues(lines);
      dirty = false;
    },
  };
}

function putPlanBack() {
  var plan = openPlan(SpreadsheetApp.getActiveSpreadsheet());
  Object.keys(plan.rows).forEach(function (date) { plan.restore(date); });
  plan.save();
}

/** The app's figures beside the sheet's own, which its formulas worked out from the rows above. */
function compare(book, data, days) {
  // Today still shows its plan until something is typed, so then yesterday is the day to compare.
  var date = days[data.today] ? data.today : new Date(at(data.today) - 864e5).toISOString().slice(0, 10);
  var p = place(date), tab = book.getSheetByName(p.tab);
  if (!tab) return [];
  var app = { slice: 0, sbi: 0, card: 0 }, has = {};
  data.accounts.forEach(function (a) { var r = roleOf(a); if (r in app) { app[r] += a.balance; has[r] = true; } });
  var ends = tab.getRange(p.row, 17, 1, 3).getValues()[0], out = [];
  if (has.sbi) out.push({ name: 'SBI', app: app.sbi, sheet: paise(ends[1]) });
  if (has.slice) out.push({ name: 'Slice', app: app.slice, sheet: paise(ends[0]) });
  if (has.card) out.push({ name: 'Card owed', app: -app.card, sheet: paise(ends[2]) });

  var later = tab.getRange(p.row, 9, 38 - p.row, 1).getValues().slice(1)
    .reduce(function (s, r) { return s + (Number(r[0]) || 0); }, 0);
  out.push({ name: 'Loans left', app: data.loansLeft, sheet: paise(Number(tab.getRange(67, 4).getValue()) + later) });
  return out;
}

function paise(n) { return Math.round(Number(n) * 100); }

/** A plain list of what the app holds, for the daily check. It is written again each time. */
function writeAppTab(book, data, checks, skipped) {
  var tab = book.getSheetByName(APP_TAB) || book.insertSheet(APP_TAB, book.getSheets().length);
  var names = {}, lines = [['FROM THE APP', '', '', '', ''], ['Sent ' + data.sent, '', '', '', ''], ['', '', '', '', ''],
    ['Check', 'App', 'Sheet', 'Difference', '']];
  data.accounts.forEach(function (a) { names[a.id] = a.name; });
  checks.forEach(function (c) {
    lines.push([c.name, c.app / 100, c.sheet / 100, (c.app - c.sheet) / 100, c.app === c.sheet ? 'Match' : 'Look at this']);
  });
  if (skipped.length) {
    lines.push(['', '', '', '', ''], ['No place for these in the month tabs', '', '', '', '']);
    skipped.forEach(function (s) { lines.push([text(s), '', '', '', '']); });
  }
  lines.push(['', '', '', '', ''], ['Date', 'What', 'Amount', 'From', 'To']);
  var what = { IN: 'Came in', OUT: 'Went out', LOAN: 'Loan repaid', MOVE: 'Moved', VALUE: 'Value changed' };
  data.entries.slice().sort(function (a, b) { return a.date < b.date ? 1 : a.date > b.date ? -1 : b.id - a.id; }).forEach(function (e) {
    lines.push([e.date, text(what[e.type] + (e.note ? ': ' + e.note : '')), e.amount / 100, text(names[e.from] || ''), text(e.loan || names[e.to] || '')]);
  });
  tab.clearContents();
  tab.getRange(1, 1, lines.length, 5).setValues(lines);
}
