'use strict';
const root = document.getElementById('app');
const parts = location.pathname.split('/').filter(Boolean);
const saved = (slug) => { try { return JSON.parse(localStorage['mine:' + slug] || '[]'); } catch { return []; } };
const show = (...c) => root.replaceChildren(...c.flat().filter(Boolean));
const fail = (msg) => show(h('h1', { class: 'center' }, msg), btn('إعادة المحاولة', () => location.reload(), 'ghost'));

async function statusPage(token) {
  const b = await api.rpc('public_booking', { p_token: token });
  if (!b) return fail('لم نجد هذا الحجز');
  document.title = 'حجزك في ' + b.shop;
  const active = ['pending', 'confirmed'].includes(b.status) && Date.parse(b.start_at) > Date.now();
  show(
    h('h1', {}, b.shop),
    h('div', { class: 'hero' }, h('span', { class: 'badge ' + b.status }, STATUS[b.status]),
      h('b', {}, `${dateLabel(dayKey(b.start_at))}، ${clock(b.start_at)}`),
      h('div', {}, `${b.customer_name} · ${b.services}`), h('div', { class: 'mut' }, `${money(b.price)} · الحلاق: ${b.staff}`)),
    b.status === 'pending' && h('p', { class: 'mut' }, 'وصل طلبك إلى الحلاق. احتفظ برابط هذه الصفحة لمعرفة الموافقة.'),
    b.address && h('p', { class: 'mut' }, b.address),
    b.phone && h('a', { class: 'btn ghost', href: waLink(b.phone, `مرحباً، بخصوص حجزي يوم ${dateLabel(dayKey(b.start_at))} الساعة ${clock(b.start_at)}`) }, 'مراسلة المحل على واتساب'),
    btn('نسخ رابط الحجز', () => navigator.clipboard.writeText(location.href).then(() => toast('نُسخ الرابط')), 'ghost'),
    active && btn('إلغاء الحجز', () => ask('هل تريد إلغاء الحجز؟', 'نعم، ألغِ الحجز', async () => {
      try { await api.rpc('public_cancel', { p_token: token }); await statusPage(token); } catch (e) { toast(errText(e)); }
    }), 'danger'),
    h('a', { class: 'btn', href: '/' + b.slug }, 'حجز موعد آخر'));
}

async function bookPage(slug) {
  const s = await api.rpc('public_shop', { p_slug: slug });
  if (!s) return fail('هذا المحل غير موجود');
  document.title = 'احجز في ' + s.name;
  const sel = { services: new Set(), staff: null, date: s.today, time: null };
  const head = [h('h1', {}, s.name), h('p', { class: 'mut' }, [s.city, s.address].filter(Boolean).join('، ')), s.about && h('p', {}, s.about)];
  if (!s.open) return show(head, h('div', { class: 'hero' }, h('b', {}, 'الحجز عبر الموقع متوقف حالياً'), 'تواصل مع المحل مباشرة.'),
    s.phone && h('a', { class: 'btn', href: 'tel:' + s.phone }, 'اتصال بالمحل'));

  const svcBox = h('div'), staffBox = h('div'), dayBox = h('div', { class: 'chips scroll' }), slotBox = h('div'), sumBox = h('p', { class: 'center' });
  const name = h('input', { autocomplete: 'name', maxLength: 60 });
  const phone = h('input', { type: 'tel', autocomplete: 'tel', inputMode: 'tel', placeholder: '07XXXXXXXXX', class: 'ltr', maxLength: 16 });
  const go = btn('تأكيد الحجز', submit);
  const chosen = () => s.services.filter((v) => sel.services.has(v.id));
  let seq = 0;

  function draw() {
    svcBox.replaceChildren(...s.services.map((v) => h('button', { type: 'button', class: 'card row', 'aria-pressed': sel.services.has(v.id),
      onclick: () => { sel.services.has(v.id) ? sel.services.delete(v.id) : sel.services.add(v.id); draw(); loadSlots(); } },
      h('input', { type: 'checkbox', checked: sel.services.has(v.id), tabIndex: -1 }),
      h('span', { class: 'grow' }, v.name, h('span', { class: 'small mut' }, `  ${v.duration_min} دقيقة`)), h('b', {}, money(v.price)))));
    staffBox.replaceChildren(...(s.staff.length > 1 ? [h('h3', {}, 'الحلاق'), h('div', { class: 'chips' },
      [{ id: null, name: 'أي حلاق' }, ...s.staff].map((f) => h('button', { type: 'button', class: 'chip' + (sel.staff === f.id ? ' on' : ''),
        onclick: () => { sel.staff = f.id; draw(); loadSlots(); } }, f.name)))] : []));
    dayBox.replaceChildren(...Array.from({ length: s.max_days_ahead + 1 }, (_, i) => addDays(s.today, i)).map((d) =>
      h('button', { type: 'button', class: 'chip' + (sel.date === d ? ' on' : ''), onclick: () => { sel.date = d; draw(); loadSlots(); } },
        d === s.today ? 'اليوم' : dateLabel(d))));
    const c = chosen();
    sumBox.textContent = c.length ? `${money(c.reduce((a, v) => a + Number(v.price), 0))} · ${c.reduce((a, v) => a + v.duration_min, 0)} دقيقة` +
      (sel.time ? ` · ${dateLabel(sel.date)} ${time12(sel.time)}` : '') : '';
  }
  async function loadSlots() {
    const my = ++seq;
    sel.time = null; draw();
    if (!sel.services.size) return slotBox.replaceChildren(h('p', { class: 'mut' }, 'اختر الخدمة أولاً لتظهر الأوقات المتاحة.'));
    slotBox.replaceChildren(h('p', { class: 'mut' }, 'نبحث عن الأوقات…'));
    try {
      const slots = await api.rpc('public_slots', { p_slug: slug, p_date: sel.date, p_services: [...sel.services], p_staff: sel.staff });
      if (my !== seq) return;
      const paint = () => slotBox.replaceChildren(slots.length ? h('div', { class: 'grid' }, slots.map((t) =>
        h('button', { type: 'button', class: 'chip' + (sel.time === t ? ' on' : ''), onclick: () => { sel.time = t; paint(); draw(); } }, time12(t))))
        : h('p', { class: 'mut' }, 'لا توجد أوقات متاحة في هذا اليوم، جرّب يوماً آخر.'));
      paint();
    } catch (e) { if (my === seq) slotBox.replaceChildren(h('p', { class: 'mut' }, errText(e))); }
  }
  async function submit() {
    if (!sel.services.size) return toast('اختر خدمة');
    if (!sel.time) return toast('اختر الوقت');
    if (name.value.trim().length < 2) return toast('اكتب اسمك');
    if (!/^9647\d{9}$/.test(intlPhone(phone.value))) return toast('اكتب رقم الهاتف بصيغة 07XXXXXXXXX');
    go.disabled = true;
    try {
      const r = await api.rpc('public_book', { p_slug: slug, p_date: sel.date, p_time: sel.time, p_services: [...sel.services],
        p_staff: sel.staff, p_name: name.value, p_phone: phone.value });
      if (r.error) { toast(r.error); await loadSlots(); }
      else {
        try { localStorage['mine:' + slug] = JSON.stringify([r.token, ...saved(slug)].slice(0, 5)); } catch {}
        location.href = '/b/' + r.token;
      }
    } catch (e) { toast(errText(e)); }
    go.disabled = false;
  }
  show(head, saved(slug)[0] && h('a', { class: 'btn ghost', href: '/b/' + saved(slug)[0] }, 'عرض حجزي السابق'),
    h('h3', {}, 'الخدمة'), svcBox, staffBox, h('h3', {}, 'اليوم'), dayBox, h('h3', {}, 'الوقت'), slotBox,
    h('h3', {}, 'معلوماتك'), field('الاسم', name), field('رقم الهاتف', phone), sumBox, go);
  draw(); loadSlots();
}

(async () => {
  try {
    if (parts[0] === 'b' && parts[1]) await statusPage(parts[1]);
    else if (parts[0] && !parts[0].includes('.')) await bookPage(parts[0].toLowerCase());
    else location.replace('/app/');
  } catch (e) { fail(e instanceof ApiError ? 'تعذر فتح الصفحة' : 'لا يوجد اتصال بالإنترنت'); }
})();
