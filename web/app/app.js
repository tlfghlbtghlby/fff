'use strict';
const root = document.getElementById('app'), nav = document.getElementById('nav'), bar = document.getElementById('bar');
const view = { tab: 'day', date: today(), staff: null, q: '' };
const shop = () => store.meta.shop;
const info = () => store.meta.me || {};
const byId = (t, id) => store.data[t][id];
const sortS = (t) => store.list(t).sort((a, b) => a.sort - b.sort || a.name.localeCompare(b.name, 'ar'));
const bookingLink = () => `${location.origin}/${shop().slug}`;
const writable = () => info().writable && Date.parse(shop().expires_at) > Date.now() && !shop().blocked;
const guard = (fn) => () => (writable() ? fn() : toast('انتهى الاشتراك، يمكنك التصفح فقط'));
const show = (...c) => root.replaceChildren(...c.flat(9).filter(Boolean));
const select = (options, value) => h('select', {}, options.map(([v, l]) => h('option', { value: v, selected: v === value }, l)));
const toggle = (label, checked) => { const i = h('input', { type: 'checkbox', checked }); return [h('label', { class: 'card row' }, h('span', { class: 'grow' }, label), i), i]; };
const active = (b) => ['pending', 'confirmed'].includes(b.status);

/* ===== الدخول ===== */
function authScreen(signup = false) {
  nav.replaceChildren(); bar.replaceChildren();
  const login = h('input', { autocomplete: 'username', class: 'ltr', placeholder: '07XXXXXXXXX' });
  const pass = h('input', { type: 'password', autocomplete: signup ? 'new-password' : 'current-password', class: 'ltr' });
  const sname = h('input', { maxLength: 60 }), owner = h('input', { maxLength: 60 });
  const form = h('form', { onsubmit: async (e) => {
    e.preventDefault(); go.disabled = true;
    try {
      if (signup) await api.signUp({ login: login.value, password: pass.value, shop_name: sname.value, owner_name: owner.value });
      else await api.signIn(login.value, pass.value);
      await start(); return;
    } catch (err) { toast(errText(err)); }
    go.disabled = false;
  } },
    signup && [field('اسم المحل', sname), field('اسمك', owner)],
    field('رقم الهاتف أو البريد', login), field(signup ? 'كلمة المرور (8 أحرف على الأقل)' : 'كلمة المرور', pass));
  const go = h('button', { type: 'submit', class: 'btn' }, signup ? 'إنشاء الحساب' : 'دخول');
  form.append(go);
  show(h('h1', { class: 'center' }, 'حلاقي'), h('p', { class: 'center mut' }, 'مواعيد محلك مرتبة'), form,
    btn(signup ? 'لدي حساب' : 'إنشاء حساب جديد', () => authScreen(!signup), 'ghost'));
}

/* ===== حجز ===== */
function bookingForm(b) {
  const staff = sortS('staff').filter((f) => f.active);
  if (!staff.length) return toast('أضف حلاقاً أولاً من الإعدادات');
  const svcs = sortS('services').filter((s) => s.active);
  const chosen = new Set(b?.service_ids || []);
  const name = h('input', { value: b?.customer_name || '', maxLength: 60, list: 'customers' });
  const phone = h('input', { value: showPhone(b?.customer_phone), type: 'tel', class: 'ltr', maxLength: 16 });
  const who = select(staff.map((f) => [f.id, f.name]), b?.staff_id || view.staff || staff[0].id);
  const now = Math.ceil((Date.now() + 1) / 300e3) * 300e3;
  const date = h('input', { type: 'date', value: b ? dayKey(b.start_at) : view.date });
  const time = h('input', { type: 'time', value: clock24(b ? b.start_at : now) });
  const price = h('input', { type: 'number', inputMode: 'numeric', min: 0, value: b ? Number(b.price) : 0 });
  const dur = h('input', { type: 'number', inputMode: 'numeric', min: 5, max: 480, value: b ? Math.round((Date.parse(b.end_at) - Date.parse(b.start_at)) / 60e3) : 30 });
  const note = h('input', { value: b?.note || '', maxLength: 300 });
  const chips = h('div', { class: 'chips' });
  const paint = () => chips.replaceChildren(...svcs.map((s) => h('button', { type: 'button', class: 'chip' + (chosen.has(s.id) ? ' on' : ''), onclick: () => {
    chosen.has(s.id) ? chosen.delete(s.id) : chosen.add(s.id);
    const c = svcs.filter((v) => chosen.has(v.id));
    price.value = c.reduce((a, v) => a + Number(v.price), 0); dur.value = c.reduce((a, v) => a + v.duration_min, 0) || 30; paint();
  } }, s.name)));
  paint();
  const save = (force) => {
    if (!name.value.trim()) return toast('اكتب اسم الزبون');
    if (!date.value || !time.value) return toast('حدد اليوم والوقت');
    const start = toIso(date.value, time.value), mins = Math.min(480, Math.max(5, +dur.value || 30));
    const end = new Date(Date.parse(start) + mins * 60e3).toISOString();
    const clash = store.list('bookings').find((x) => x.id !== b?.id && x.staff_id === who.value && ['pending', 'confirmed', 'done'].includes(x.status)
      && Date.parse(x.start_at) < Date.parse(end) && Date.parse(x.end_at) > Date.parse(start));
    if (clash && !force) return ask(`الوقت يتعارض مع حجز ${clash.customer_name} (${clock(clash.start_at)})`, 'احفظ رغم ذلك', () => save(true));
    const data = { staff_id: who.value, customer_name: name.value.trim(), customer_phone: phone.value ? intlPhone(phone.value) : '',
      start_at: start, end_at: end, service_ids: [...chosen], service_names: svcs.filter((s) => chosen.has(s.id)).map((s) => s.name).join('، '),
      price: Math.max(0, +price.value || 0), note: note.value.trim() };
    b ? store.patch('bookings', b.id, data) : store.insert('bookings', { ...data, status: 'confirmed', source: 'manual', created_at: new Date().toISOString() });
    view.date = date.value; close(); render(); toast('حُفظ الحجز');
  };
  const customers = h('datalist', { id: 'customers' }, [...new Set(store.list('bookings').map((x) => x.customer_name))].slice(0, 300).map((n) => h('option', { value: n })));
  name.addEventListener('change', () => {
    const last = store.list('bookings').find((x) => x.customer_name === name.value && x.customer_phone);
    if (last && !phone.value) phone.value = showPhone(last.customer_phone);
  });
  const close = sheet(b ? 'تعديل الحجز' : 'حجز جديد', field('اسم الزبون', name), customers, field('الهاتف (اختياري)', phone),
    h('div', { class: 'field' }, h('span', {}, 'الخدمات'), chips), field('الحلاق', who),
    h('div', { class: 'row' }, field('اليوم', date), field('الوقت', time)),
    h('div', { class: 'row' }, field('المدة بالدقائق', dur), field('السعر', price)), field('ملاحظة', note), btn('حفظ', () => save(false)));
}

function bookingSheet(b) {
  const set = (status) => guard(() => { store.patch('bookings', b.id, { status }); close(); render(); });
  const when = `${dateLabel(dayKey(b.start_at))} الساعة ${clock(b.start_at)}`;
  const msg = b.status === 'cancelled' ? `مرحباً ${b.customer_name}، نعتذر عن موعد ${when} في ${shop().name}. يمكنك الحجز من جديد: ${bookingLink()}`
    : `مرحباً ${b.customer_name}، موعدك في ${shop().name} ${when}${b.status === 'confirmed' ? ' مؤكد' : ''}.`;
  const close = sheet(b.customer_name,
    h('p', {}, h('span', { class: 'badge ' + b.status }, STATUS[b.status]), ' ', b.source === 'web' && h('span', { class: 'badge' }, 'من الموقع')),
    h('p', {}, when, h('br'), [b.service_names, money(b.price), byId('staff', b.staff_id)?.name].filter(Boolean).join(' · ')),
    b.note && h('p', { class: 'mut' }, b.note),
    b.status === 'pending' && btn('قبول الحجز', set('confirmed')),
    b.status === 'confirmed' && btn('تم الحلاقة', set('done')),
    b.customer_phone && h('a', { class: 'btn ghost', href: waLink(b.customer_phone, msg), target: '_blank', rel: 'noopener' }, 'واتساب'),
    b.customer_phone && h('a', { class: 'btn ghost', href: 'tel:' + showPhone(b.customer_phone) }, 'اتصال'),
    btn('تعديل', guard(() => { close(); bookingForm(b); }), 'ghost'),
    b.status === 'confirmed' && btn('لم يحضر', set('no_show'), 'ghost'),
    active(b) && btn(b.status === 'pending' ? 'رفض الحجز' : 'إلغاء الحجز', set('cancelled'), 'danger'),
    !active(b) && b.status !== 'done' && btn('إرجاعه مؤكداً', set('confirmed'), 'ghost'),
    btn('حذف إلى المحذوفات', guard(() => ask('نقل الحجز إلى المحذوفات؟', 'احذف', () => { store.remove('bookings', b.id); close(); render(); })), 'danger'));
}

const card = (b, showDate) => h('button', { type: 'button', class: 'card row', onclick: () => bookingSheet(b) },
  h('span', { class: 'time' }, clock(b.start_at)),
  h('span', { class: 'grow' }, h('b', {}, b.customer_name),
    h('div', { class: 'small mut' }, [showDate && dateLabel(dayKey(b.start_at)), b.service_names, store.list('staff').length > 1 && byId('staff', b.staff_id)?.name].filter(Boolean).join(' · '))),
  h('span', { class: 'badge ' + b.status }, b.status === 'pending' ? 'جديد' : STATUS[b.status]));

/* ===== الشاشات ===== */
function dayScreen() {
  const staff = sortS('staff').filter((f) => f.active);
  const all = store.list('bookings');
  const mine = (b) => !view.staff || b.staff_id === view.staff;
  const list = all.filter((b) => dayKey(b.start_at) === view.date && mine(b)).sort((a, b) => a.start_at.localeCompare(b.start_at));
  const next = all.filter((b) => mine(b) && b.status === 'confirmed' && Date.parse(b.end_at) > Date.now()).sort((a, b) => a.start_at.localeCompare(b.start_at))[0];
  const mins = next && Math.round((Date.parse(next.start_at) - Date.now()) / 60e3);
  const wait = mins <= 0 ? 'الآن' : mins < 60 ? `بعد ${mins} دقيقة` : `${dateLabel(dayKey(next?.start_at || Date.now()))} ${next && clock(next.start_at)}`;
  const rows = [];
  let end = 0;
  for (const b of list) {
    const s = Date.parse(b.start_at);
    if ((view.staff || staff.length < 2) && active(b) && end && s - end >= 15 * 60e3) {
      const at = end;
      rows.push(h('button', { type: 'button', class: 'gap', onclick: guard(() => { bookingForm(); const t = document.querySelector('.sheet input[type=time]'); t.value = clock24(at); }) }, `فراغ ${Math.round((s - end) / 60e3)} دقيقة من ${clock(end)}`));
    }
    if (b.status !== 'cancelled' && b.status !== 'no_show') end = Math.max(end, Date.parse(b.end_at));
    rows.push(card(b));
  }
  const days = Array.from({ length: 16 }, (_, i) => addDays(today(), i - 1));
  if (!days.includes(view.date)) days.unshift(view.date);
  const picker = h('input', { type: 'date', value: view.date, 'aria-label': 'يوم آخر', onchange: (e) => { if (e.target.value) { view.date = e.target.value; render(); } } });
  show(h('h1', {}, shop().name),
    next && h('button', { type: 'button', class: 'card hero', onclick: () => bookingSheet(next) }, h('span', { class: 'mut' }, `الزبون التالي · ${wait}`), h('b', {}, next.customer_name), h('span', {}, next.service_names)),
    h('div', { class: 'chips scroll' }, days.map((d) => h('button', { type: 'button', class: 'chip' + (d === view.date ? ' on' : ''), onclick: () => { view.date = d; render(); } },
      d === today() ? 'اليوم' : d === addDays(today(), 1) ? 'غداً' : dateLabel(d)))),
    staff.length > 1 && h('div', { class: 'chips scroll' }, [{ id: null, name: 'الكل' }, ...staff].map((f) =>
      h('button', { type: 'button', class: 'chip' + (view.staff === f.id ? ' on' : ''), onclick: () => { view.staff = f.id; render(); } }, f.name))),
    h('p', { class: 'mut small' }, `${list.filter((b) => active(b) || b.status === 'done').length} حجز · المنجز ${money(list.filter((b) => b.status === 'done').reduce((a, b) => a + Number(b.price), 0))}`),
    rows.length ? rows : h('p', { class: 'center mut' }, 'لا توجد حجوزات في هذا اليوم.'),
    picker, h('button', { type: 'button', class: 'btn fab', onclick: guard(() => bookingForm()) }, '+ حجز'));
}

const pendingList = () => store.list('bookings').filter((b) => b.status === 'pending' && Date.parse(b.end_at) > Date.now()).sort((a, b) => a.start_at.localeCompare(b.start_at));
function requestsScreen() {
  const list = pendingList();
  show(h('h1', {}, 'طلبات الحجز'), list.length ? list.map((b) => h('div', {}, card(b, true), h('div', { class: 'row' },
    btn('قبول', guard(() => { store.patch('bookings', b.id, { status: 'confirmed' }); render(); })),
    btn('رفض', guard(() => ask('رفض هذا الحجز؟', 'رفض', () => { store.patch('bookings', b.id, { status: 'cancelled' }); render(); })), 'danger'))))
    : h('p', { class: 'center mut' }, 'لا توجد طلبات جديدة.'),
    'Notification' in window && Notification.permission === 'default' && btn('تفعيل تنبيه الحجوزات الجديدة', () => Notification.requestPermission().then(render), 'ghost'));
}

function reportsScreen() {
  const all = store.list('bookings');
  const month = today().slice(0, 7);
  const stat = (title, list) => h('div', { class: 'card' }, h('span', { class: 'mut small' }, title),
    h('b', {}, money(list.filter((b) => b.status === 'done').reduce((a, b) => a + Number(b.price), 0))),
    h('span', { class: 'small' }, `${list.filter((b) => b.status === 'done').length} منجز · ${list.filter((b) => b.status === 'no_show').length} لم يحضر`));
  const inMonth = all.filter((b) => dayKey(b.start_at).startsWith(month));
  const clients = new Map();
  for (const b of all.filter((b) => b.status !== 'cancelled')) {
    const k = b.customer_phone || b.customer_name;
    const c = clients.get(k) || { name: b.customer_name, phone: b.customer_phone, n: 0, last: '' };
    c.n += b.status === 'done' ? 1 : 0; if (b.start_at > c.last) { c.last = b.start_at; c.name = b.customer_name; }
    clients.set(k, c);
  }
  const box = h('div');
  const paint = () => box.replaceChildren(...[...clients.values()].filter((c) => (c.name + showPhone(c.phone)).includes(view.q)).sort((a, b) => b.n - a.n).slice(0, 100).map((c) =>
    h('div', { class: 'card row' }, h('span', { class: 'grow' }, h('b', {}, c.name), h('div', { class: 'small mut' }, `${c.n} زيارة · آخر موعد ${dateLabel(dayKey(c.last))}`)),
      c.phone && h('a', { class: 'chip', href: waLink(c.phone), target: '_blank', rel: 'noopener' }, 'واتساب'))));
  paint();
  show(h('h1', {}, 'التقارير'), h('div', { class: 'stats' }, stat('اليوم', all.filter((b) => dayKey(b.start_at) === today())), stat('هذا الشهر', inMonth)),
    h('h3', {}, 'حسب الحلاق (هذا الشهر)'), sortS('staff').map((f) => stat(f.name, inMonth.filter((b) => b.staff_id === f.id))),
    h('h3', {}, 'الزبائن'), h('input', { placeholder: 'بحث بالاسم أو الرقم', value: view.q, oninput: (e) => { view.q = e.target.value; paint(); } }), box);
}

/* ===== الإعدادات ===== */
async function saveShop(data) {
  try {
    const res = await api.call(`/rest/v1/shops?id=eq.${shop().id}`, { method: 'PATCH', body: data, headers: { Prefer: 'return=representation' } });
    if (!res?.length) return toast('تعذر الحفظ، تحقق من الاشتراك');
    store.setMeta('shop', res[0]); toast('حُفظ'); render(); return true;
  } catch (e) { toast(e.status === 409 ? 'هذا الرابط مستخدم، اختر غيره' : e.status === 400 ? 'تحقق من القيم (الرابط: حروف إنكليزية وأرقام وشرطة، 3 أحرف على الأقل)' : errText(e)); }
}
function linkSheet() {
  const link = bookingLink();
  const qr = qrcode(0, 'M'); qr.addData(link); qr.make();
  const slug = h('input', { value: shop().slug, class: 'ltr', maxLength: 30 });
  sheet('موقع الحجز', h('p', { class: 'ltr center' }, link), h('img', { class: 'qr', src: qr.createDataURL(6, 0), alt: 'رمز موقع الحجز' }),
    btn('نسخ الرابط', () => navigator.clipboard.writeText(link).then(() => toast('نُسخ الرابط'))),
    h('a', { class: 'btn ghost', href: 'https://wa.me/?text=' + encodeURIComponent(`احجز موعدك في ${shop().name}: ${link}`), target: '_blank', rel: 'noopener' }, 'مشاركة على واتساب'),
    h('a', { class: 'btn ghost', href: link, target: '_blank', rel: 'noopener' }, 'فتح الموقع'),
    field('اسم الرابط (بالإنكليزي)', slug), btn('تغيير الرابط', guard(async () => { if (await saveShop({ slug: slug.value.trim().toLowerCase() })) document.querySelector('.back')?.remove(); }), 'ghost'));
}
function shopSheet() {
  const s = shop();
  const f = { name: s.name, owner_name: s.owner_name, phone: s.phone, city: s.city, address: s.address, about: s.about };
  const labels = { name: 'اسم المحل', owner_name: 'اسم صاحب المحل', phone: 'هاتف المحل', city: 'المدينة', address: 'العنوان', about: 'نبذة تظهر للزبون' };
  const inputs = Object.fromEntries(Object.entries(f).map(([k, v]) => [k, h('input', { value: v, maxLength: k === 'about' ? 500 : k === 'address' ? 200 : k === 'phone' ? 30 : 60 })]));
  sheet('معلومات المحل', Object.entries(inputs).map(([k, i]) => field(labels[k], i)),
    btn('حفظ', guard(async () => { if (await saveShop(Object.fromEntries(Object.entries(inputs).map(([k, i]) => [k, i.value.trim()])))) document.querySelector('.back')?.remove(); })));
}
function hoursSheet() {
  const s = shop();
  const rows = [6, 0, 1, 2, 3, 4, 5].map((d) => {
    const v = s.hours[d] || { on: false, from: '10:00', to: '22:00' };
    const on = h('input', { type: 'checkbox', checked: v.on, 'aria-label': DAYS[d] });
    const [from, to, bfrom, bto] = ['from', 'to', 'bfrom', 'bto'].map((k) => h('input', { type: 'time', value: v[k] || '' }));
    return { d, on, from, to, bfrom, bto, el: h('div', { class: 'card' }, h('label', { class: 'row' }, h('b', { class: 'grow' }, DAYS[d]), on),
      h('div', { class: 'row' }, field('من', from), field('إلى', to)), h('div', { class: 'row' }, field('استراحة من', bfrom), field('إلى', bto))) };
  });
  const [autoEl, auto] = toggle('قبول حجوزات الموقع تلقائياً', s.auto_confirm);
  const [openEl, open] = toggle('الحجز من الموقع مفتوح', s.booking_open);
  const slot = select([10, 15, 20, 30, 45, 60].map((n) => [String(n), `كل ${n} دقيقة`]), String(s.slot_min));
  const notice = select([[0, 'بلا مهلة'], [15, 'ربع ساعة'], [30, 'نصف ساعة'], [60, 'ساعة'], [180, '3 ساعات'], [1440, 'يوم']].map(([v, l]) => [String(v), l]), String(s.min_notice_min));
  const days = select([0, 1, 3, 7, 14, 30, 60].map((n) => [String(n), n ? `${n} يوماً قادماً` : 'اليوم فقط']), String(s.max_days_ahead));
  sheet('أوقات الدوام والحجز', openEl, autoEl, field('المواعيد المعروضة للزبون', slot), field('أقل مهلة قبل الموعد', notice), field('يمكن الحجز لغاية', days),
    rows.map((r) => r.el), btn('حفظ', guard(async () => {
      if (rows.some((r) => r.on.checked && (!r.from.value || !r.to.value))) return toast('حدد وقت البداية والنهاية لكل يوم عمل');
      const hours = Object.fromEntries(rows.map((r) => [r.d, { on: r.on.checked, from: r.from.value || '10:00', to: r.to.value || '22:00', bfrom: r.bfrom.value, bto: r.bto.value }]));
      if (await saveShop({ hours, auto_confirm: auto.checked, booking_open: open.checked, slot_min: +slot.value, min_notice_min: +notice.value, max_days_ahead: +days.value })) document.querySelector('.back')?.remove();
    })));
}
function itemsSheet(table, title, fields, label) {
  const close = sheet(title,
    sortS(table).map((r) => h('button', { type: 'button', class: 'card row', onclick: () => { close(); edit(r); } },
      h('span', { class: 'grow' }, label(r)), !r.active && h('span', { class: 'badge' }, 'موقوف'))),
    btn('+ إضافة', guard(() => { close(); edit(); })));
  function edit(r) {
    const inputs = fields.map(([k, l, type, def]) => [k, l, type, h('input', { type, value: r ? r[k] : def, inputMode: type === 'number' ? 'numeric' : 'text', maxLength: 60, min: 0 })]);
    const [onEl, on] = toggle('ظاهر في الحجز', r ? r.active : true);
    const done = () => { c(); render(); itemsSheet(table, title, fields, label); };
    const c = sheet(r ? 'تعديل' : 'إضافة', inputs.map(([, l, , i]) => field(l, i)), onEl, btn('حفظ', () => {
      const data = Object.fromEntries(inputs.map(([k, , type, i]) => [k, type === 'number' ? Number(i.value) : i.value.trim()]));
      if (!data.name) return toast('اكتب الاسم');
      if (table === 'services' && !(data.price >= 0 && Number.isInteger(data.duration_min) && data.duration_min >= 5 && data.duration_min <= 480)) return toast('المدة من 5 إلى 480 دقيقة والسعر رقم موجب');
      r ? store.patch(table, r.id, { ...data, active: on.checked }) : store.insert(table, { ...data, active: on.checked, sort: store.list(table).length + 1 });
      done();
    }), r && btn('حذف', () => ask('نقله إلى المحذوفات؟', 'احذف', () => { store.remove(table, r.id); done(); }), 'danger'));
  }
}
const servicesSheet = () => itemsSheet('services', 'الخدمات والأسعار', [['name', 'اسم الخدمة', 'text', ''], ['price', 'السعر بالدينار', 'number', 0], ['duration_min', 'المدة بالدقائق', 'number', 30]], (r) => `${r.name} · ${money(r.price)} · ${r.duration_min} د`);
const staffSheet = () => itemsSheet('staff', 'الحلاقون', [['name', 'اسم الحلاق', 'text', '']], (r) => r.name);
function offSheet() {
  const staff = sortS('staff');
  const who = select([['', 'المحل كله'], ...staff.map((f) => [f.id, f.name])], '');
  const d1 = h('input', { type: 'date', value: today() }), t1 = h('input', { type: 'time', value: '00:00' });
  const d2 = h('input', { type: 'date', value: today() }), t2 = h('input', { type: 'time', value: '23:59' });
  const note = h('input', { maxLength: 200 });
  const close = sheet('الإجازات وإيقاف الحجز',
    store.list('time_off').filter((x) => Date.parse(x.end_at) > Date.now()).sort((a, b) => a.start_at.localeCompare(b.start_at)).map((x) => h('div', { class: 'card row' },
      h('span', { class: 'grow' }, `${byId('staff', x.staff_id)?.name || 'المحل كله'}: ${dateLabel(dayKey(x.start_at))} ${clock(x.start_at)} ← ${dateLabel(dayKey(x.end_at))} ${clock(x.end_at)}`, x.note && h('div', { class: 'small mut' }, x.note)),
      h('button', { type: 'button', class: 'chip', onclick: guard(() => { store.remove('time_off', x.id); close(); offSheet(); }) }, 'حذف'))),
    field('لمن', who), h('div', { class: 'row' }, field('من يوم', d1), field('الساعة', t1)), h('div', { class: 'row' }, field('إلى يوم', d2), field('الساعة', t2)), field('السبب (اختياري)', note),
    btn('إضافة', guard(() => {
      if (![d1, t1, d2, t2].every((i) => i.value)) return toast('حدد الوقت');
      const start_at = toIso(d1.value, t1.value), end_at = toIso(d2.value, t2.value);
      if (end_at <= start_at) return toast('وقت النهاية قبل البداية');
      store.insert('time_off', { staff_id: who.value || null, start_at, end_at, note: note.value.trim() }); close(); offSheet();
    })));
}
function trashSheet() {
  const names = { bookings: 'حجز', services: 'خدمة', staff: 'حلاق', time_off: 'إجازة' };
  const items = TABLES.flatMap((t) => store.trash(t).map((r) => ({ t, r }))).sort((a, b) => b.r.deleted_at.localeCompare(a.r.deleted_at));
  const close = sheet('المحذوفات', h('p', { class: 'mut small' }, 'تُحذف نهائياً بعد 30 يوماً.'),
    items.length ? items.map(({ t, r }) => h('div', { class: 'card row' }, h('span', { class: 'grow' }, `${names[t]}: ${r.customer_name || r.name || r.note || ''}`),
      h('button', { type: 'button', class: 'chip', onclick: guard(() => { store.restore(t, r.id); close(); render(); trashSheet(); }) }, 'استرجاع'))) : h('p', { class: 'center mut' }, 'فارغة'));
}
function contactButtons() {
  const c = info().contact || {};
  const text = `مرحباً، أريد تجديد اشتراك برنامج حلاقي لمحل ${shop().name} (${shop().phone})`;
  return [c.whatsapp && h('a', { class: 'btn ghost', href: waLink(c.whatsapp, text), target: '_blank', rel: 'noopener' }, 'تواصل واتساب'),
    /^https:\/\/t\.me\//.test(c.telegram) && h('a', { class: 'btn ghost', href: c.telegram, target: '_blank', rel: 'noopener' }, 'قناة تيليغرام')];
}
async function manualSync() {
  toast('جارٍ المزامنة…');
  try { await store.sync({ force: true }); toast(store.failed ? `تعذر حفظ ${store.failed} تعديل` : 'تمت المزامنة'); }
  catch (e) { toast(errText(e)); }
  render();
}
async function logout() {
  const run = async () => { await api.signOut(); await store.wipe(); location.reload(); };
  if (store.pending || store.failed) ask('توجد تعديلات لم تُرفع وستضيع عند الخروج', 'خروج رغم ذلك', run);
  else ask('تسجيل الخروج؟', 'خروج', run);
}
function settingsScreen() {
  const s = shop();
  const item = (label, fn, extra) => h('button', { type: 'button', class: 'card row', onclick: fn }, h('span', { class: 'grow' }, label), extra && h('span', { class: 'small mut' }, extra));
  let theme = ''; try { theme = localStorage.theme || ''; } catch {}
  const themeSel = select([['auto', 'حسب الجهاز'], ['light', 'فاتح'], ['dark', 'داكن']], theme || 'auto');
  themeSel.addEventListener('change', () => applyTheme(themeSel.value));
  show(h('h1', {}, 'الإعدادات'),
    item('موقع الحجز الخاص بك', linkSheet, '/' + s.slug), item('معلومات المحل', shopSheet), item('الخدمات والأسعار', servicesSheet),
    item('الحلاقون', staffSheet), item('الدوام والحجز', hoursSheet), item('الإجازات وإيقاف الحجز', offSheet), item('المحذوفات', trashSheet),
    field('المظهر', themeSel),
    h('div', { class: 'card' }, h('div', {}, `الاشتراك لغاية ${dayKey(s.expires_at)}`),
      h('div', { class: 'small mut' }, store.meta.syncedAt ? `آخر مزامنة ${clock(store.meta.syncedAt)}` : '', store.pending ? ` · بانتظار الرفع ${store.pending}` : '', store.failed ? ` · تعذر حفظ ${store.failed}` : ''),
      btn('مزامنة الآن', manualSync)),
    contactButtons(), info().is_admin && h('a', { class: 'btn ghost', href: '/admin/' }, 'الإدارة'), btn('تسجيل الخروج', logout, 'danger'));
}

const screens = { day: ['المواعيد', dayScreen], req: ['الطلبات', requestsScreen], rep: ['التقارير', reportsScreen], set: ['الإعدادات', settingsScreen] };
function render() {
  if (!shop()) return;
  const n = pendingList().length;
  nav.replaceChildren(h('nav', { class: 'tabs' }, Object.entries(screens).map(([k, [l]]) =>
    h('button', { type: 'button', class: view.tab === k ? 'on' : '', onclick: () => { view.tab = k; render(); scrollTo(0, 0); } }, k === 'req' && n ? `${l} (${n})` : l))));
  const days = Math.ceil((Date.parse(shop().expires_at) - Date.now()) / 864e5);
  const c = info().contact || {};
  const renew = c.whatsapp && h('a', { href: waLink(c.whatsapp, `مرحباً، أريد تجديد اشتراك حلاقي لمحل ${shop().name}`), target: '_blank', rel: 'noopener' }, ' جدد عبر واتساب');
  bar.replaceChildren(...[!writable() ? h('div', { class: 'bar' }, 'انتهى الاشتراك: التصفح فقط.', renew)
    : days <= 10 && h('div', { class: 'bar' }, `ينتهي الاشتراك بعد ${days} يوم. تواصل معنا للتجديد.`, renew)].filter(Boolean));
  screens[view.tab][1]();
}

let known = null;
function announce() {
  const ids = pendingList().map((b) => b.id);
  const fresh = known ? pendingList().filter((b) => !known.has(b.id)) : [];
  known = new Set(ids);
  if (!fresh.length) return;
  const text = `${fresh[0].customer_name} · ${dateLabel(dayKey(fresh[0].start_at))} ${clock(fresh[0].start_at)}`;
  toast('حجز جديد: ' + text); navigator.vibrate?.(200);
  if (window.Notification?.permission === 'granted') navigator.serviceWorker?.ready.then((r) => r.showNotification('حجز جديد', { body: text, icon: '/app/icon-192.png', dir: 'rtl' }));
}
const busyTyping = () => document.querySelector('.back') || /INPUT|TEXTAREA|SELECT/.test(document.activeElement?.tagName);

let started = false;
async function start() {
  await store.open();
  if (store.meta.owner && store.meta.owner !== api.session.user.id) await store.wipe();
  store.setMeta('owner', api.session.user.id);
  store.onchange = () => { announce(); if (!busyTyping()) render(); };
  if (shop()) { announce(); render(); }
  try {
    await store.sync();
    if (!shop()) return show(h('p', { class: 'center' }, info().is_admin ? 'هذا حساب إدارة.' : 'هذا الحساب بلا محل.'),
      info().is_admin && h('a', { class: 'btn', href: '/admin/' }, 'فتح الإدارة'), btn('خروج', async () => { await api.signOut(); await store.wipe(); location.reload(); }, 'ghost'));
    api.rpc('purge_trash').catch(() => {});
  } catch (e) {
    if (!shop()) return show(h('p', { class: 'center' }, errText(e)), btn('إعادة المحاولة', () => location.reload()));
  }
  announce(); render();
  if (started) return;
  started = true;
  const quiet = (opt) => store.sync(opt).catch(() => {});
  addEventListener('online', () => quiet());
  document.addEventListener('visibilitychange', () => { if (!document.hidden) quiet(); });
  setInterval(() => { if (!document.hidden) quiet({ only: ['bookings'] }); }, 30e3);
  setInterval(() => { if (!document.hidden && view.tab === 'day' && !busyTyping()) render(); }, 60e3);
}
if ('serviceWorker' in navigator) navigator.serviceWorker.register('/sw.js').catch(() => {});
if (api.session) start(); else authScreen();
