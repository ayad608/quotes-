#!/usr/bin/env node
/*
 * اختبار: الاسترجاع من نسخة لازم يرجّع كل الأقسام، مش الأقسام القديمة بس.
 *
 * بيشتغل على index.html نفسه: بيستخرج الدوال المسؤولة عن الاسترجاع (normalize + pushAll)
 * ويشغّلها على نسخة احتياطية فيها سجل واحد من كل قسم، وبيتأكد إن كل قسم اتكتب على meta
 * بالبادئة الصح اللي شاشة المزامنة بتقراها.
 *
 * التشغيل:  node tests/restore-sections.test.js
 */
'use strict';

const fs = require('fs');
const path = require('path');
const vm = require('vm');

const FILE = path.join(__dirname, '..', 'index.html');
const lines = fs.readFileSync(FILE, 'utf8').split('\n');

function extract(name) {
  const re = new RegExp('^((async\\s+)?function\\s+' + name + '\\s*\\(|const\\s+' + name + '\\s*=)');
  const start = lines.findIndex(l => re.test(l));
  // اسم مش موجود = النسخة القديمة من البرنامج (ده بالظبط اللي الاختبار بيكشفه)
  if (start < 0) return '';
  const buf = [];
  let depth = 0, opened = false;
  for (let i = start; i < lines.length; i++) {
    buf.push(lines[i]);
    for (const ch of lines[i]) {
      if (ch === '{') { depth++; opened = true; }
      else if (ch === '}') depth--;
    }
    if (opened && depth <= 0) break;
    if (!opened && /;\s*$/.test(lines[i])) break;
  }
  return buf.join('\n');
}

const names = [
  'DEFAULTS', 'AR', 'today', 'toNum', 'h32', 'autoId', 'clean',
  'COLS', 'cashKey', 'custodyKey', 'supKey', 'purKey', 'conKey', 'visKey', 'PERIODS', 'addMonthsISO',
  'normCash', 'normCustody', 'normSup', 'normPur', 'normCon', 'normVis', 'normBank', 'normTr', 'normChq',
  'normalize', 'pushRecord', 'pushAll'
];

const written = [];
const ctx = {
  console, JSON, Date, Math, String, Number, Array, Object, isFinite, parseFloat, RegExp, Promise,
  uid: () => 'uid-test',
  toast: () => {},
  meName: () => 'أحمد',
  FB: {
    uid: 'uid-owner',
    db: {},
    api: {
      doc: (db, col, id) => ({ col, id }),
      setDoc: async (ref, data) => { written.push({ col: ref.col, id: ref.id, data }); },
      serverTimestamp: () => 'ts'
    }
  }
};
vm.createContext(ctx);
vm.runInContext(names.map(extract).join('\n') + '\nglobalThis.__normalize=normalize;globalThis.__pushAll=pushAll;', ctx);

// نسخة احتياطية فيها سجل واحد من كل قسم (زي ملف data.json اللي بيطلع من النسخة اليومية)
const backup = {
  v: 3,
  settings: { company: 'الوطنية', phones: '0100', terms: ['شروط'] },
  customers: [{ id: 'c1', name: 'عميل' }],
  quotes: [{ id: 'q1', no: 1, customerName: 'عميل', items: [] }],
  ledger: [{ id: 'l1', customerId: 'c1', amount: 100, type: 'payment' }],
  warehouses: [{ id: 'w1', name: 'مخزن' }],
  items: [{ id: 'i1', name: 'صنف' }],
  moves: [{ id: 'm1', itemId: 'i1', qty: 1 }],
  cash: [{ id: '1', date: '2026-12-01', type: 'in', amount: 300 }],
  custody: [{ id: '1', emp: 'محمد', name: 'عدة', qty: 1 }],
  suppliers: [{ id: '1', name: 'مورد', balance: 1200 }],
  purchases: [{ id: '1', no: 9, total: 5000, items: [] }],
  contracts: [{ id: '1', title: 'عقد صيانة', total: 20000 }],
  visits: [{ id: '1', date: '2026-12-10', customerId: 'c1' }],
  banks: [{ id: '1', name: 'بنك مصر', opening: 15000 }],
  transfers: [{ id: '1', date: '2026-12-02', amount: 5000, fromType: 'cash', toType: 'bank', toId: '1' }],
  cheques: [{ id: '1', no: '1234', amount: 3000, status: 'pending' }]
};

const normalized = ctx.__normalize(backup);

const failures = [];
const sections = ['customers', 'quotes', 'ledger', 'warehouses', 'items', 'moves',
  'cash', 'custody', 'suppliers', 'purchases', 'contracts', 'visits', 'banks', 'transfers', 'cheques'];
sections.forEach(k => {
  const n = (normalized[k] || []).length;
  if (n !== 1) failures.push('normalize ضيّع قسم "' + k + '" (العدد ' + n + ' بدل 1)');
});

(async () => {
  try { await ctx.__pushAll(normalized); }
  catch (e) { failures.push('pushAll وقع: ' + (e && e.message)); }
  const metaIds = written.filter(w => w.col === 'meta').map(w => w.id);
  const expectedMeta = ['settings', 'cash_1', 'custody_1', 'sup_1', 'pur_1', 'con_1', 'vis_1', 'bank_1', 'tr_1', 'chq_1'];
  expectedMeta.forEach(id => {
    if (!metaIds.includes(id)) failures.push('الاسترجاع مرفعش "' + id + '" — القسم ده هيرجع فاضي بعد أي استرجاع');
  });
  const expectedCols = [['customers', 'c1'], ['quotes', 'q1'], ['ledger', 'l1'], ['warehouses', 'w1'], ['items', 'i1'], ['moves', 'm1']];
  expectedCols.forEach(([col, id]) => {
    if (!written.some(w => w.col === col && w.id === id)) failures.push('الاسترجاع مرفعش ' + col + '/' + id);
  });

  if (failures.length) {
    console.error('فشل الاختبار (' + failures.length + '):');
    failures.forEach(f => console.error(' - ' + f));
    process.exit(1);
  }
  console.log('نجح: كل الأقسام الـ 15 رجعت، و' + expectedMeta.length + ' مستند meta اتكتبوا: ' + metaIds.join(', '));
})();
