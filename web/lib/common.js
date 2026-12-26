'use strict';
const TZ = 3 * 3600e3; // بغداد: ثابت +3 بلا توقيت صيفي
const DAYS = ['الأحد','الإثنين','الثلاثاء','الأربعاء','الخميس','الجمعة','السبت'];
const STATUS = { pending: 'بانتظار الموافقة', confirmed: 'مؤكد', done: 'تم', cancelled: 'ملغى', no_show: 'لم يحضر' };

const local = (ms) => new Date(+new Date(ms) + TZ);
const pad = (n) => String(n).padStart(2, '0');
const dayKey = (ms) => local(ms).toISOString().slice(0, 10);
const today = () => dayKey(Date.now());
const addDays = (key, n) => new Date(Date.parse(key + 'T00:00:00Z') + n * 864e5).toISOString().slice(0, 10);
const toIso = (date, time) => new Date(Date.parse(date + 'T' + time + ':00Z') - TZ).toISOString();
const clock24 = (ms) => local(ms).toISOString().slice(11, 16);
const time12 = (hm) => { let [h, m] = hm.split(':').map(Number); return `${h % 12 || 12}:${pad(m)} ${h < 12 ? 'ص' : 'م'}`; };
const clock = (ms) => time12(clock24(ms));
const dayName = (key) => DAYS[new Date(key + 'T00:00:00Z').getUTCDay()];
const dateLabel = (key) => `${dayName(key)} ${+key.slice(8)}/${+key.slice(5, 7)}`;
const money = (n) => Number(n || 0).toLocaleString('en-US') + ' د.ع';
const enDigits = (s) => String(s || '').replace(/[٠-٩]/g, (d) => '٠١٢٣٤٥٦٧٨٩'.indexOf(d));
function intlPhone(s) {
  const d = enDigits(s).replace(/\D/g, '');
  if (/^07\d{9}$/.test(d)) return '964' + d.slice(1);
  if (/^7\d{9}$/.test(d)) return '964' + d;
  if (/^009647\d{9}$/.test(d)) return d.slice(2);
  return d;
}
const showPhone = (p) => (/^9647\d{9}$/.test(p) ? '0' + p.slice(3) : p || '');
const waLink = (phone, text) => `https://wa.me/${intlPhone(phone)}${text ? '?text=' + encodeURIComponent(text) : ''}`;

// بناء عناصر الصفحة بلا innerHTML حتى لا يُنفَّذ أي نص يكتبه الزبون
function h(tag, props, ...kids) {
  const el = document.createElement(tag);
  for (const [k, v] of Object.entries(props || {})) {
    if (v == null || v === false) continue;
    if (k.startsWith('on')) el.addEventListener(k.slice(2), v);
    else if (k === 'class') el.className = v;
    else if (k in el && k !== 'list') el[k] = v;
    else el.setAttribute(k, v);
  }
  el.append(...kids.flat(9).filter((c) => c != null && c !== false && c !== ''));
  return el;
}
function toast(msg) {
  document.querySelector('.toast')?.remove();
  const t = h('div', { class: 'toast', role: 'status' }, msg);
  document.body.append(t);
  setTimeout(() => t.remove(), 3500);
}
function sheet(title, ...body) {
  const close = () => back.remove();
  const back = h('div', { class: 'back', onclick: (e) => e.target === back && close() },
    h('div', { class: 'sheet', role: 'dialog', 'aria-label': title },
      h('div', { class: 'grab' }), h('h2', {}, title), ...body));
  document.body.append(back);
  return close;
}
const field = (label, input) => h('label', { class: 'field' }, h('span', {}, label), input);
const btn = (text, onclick, cls = '') => h('button', { type: 'button', class: 'btn ' + cls, onclick }, text);
function ask(text, yes, fn) {
  const close = sheet(text, btn(yes, () => { close(); fn(); }, 'danger'), btn('رجوع', () => close(), 'ghost'));
}
function applyTheme(t) {
  try { if (t) localStorage.theme = t; t = localStorage.theme; } catch {}
  if (t === 'light' || t === 'dark') document.documentElement.dataset.theme = t;
  else delete document.documentElement.dataset.theme;
}
applyTheme();
