'use strict';
const root = document.getElementById('app');
const show = (...c) => root.replaceChildren(...c.flat(9).filter(Boolean));
function login() {
  const email = h('input', { type: 'email', class: 'ltr', autocomplete: 'username' });
  const pass = h('input', { type: 'password', class: 'ltr', autocomplete: 'current-password' });
  show(h('h1', {}, 'إدارة حلاقي'), h('form', { onsubmit: async (e) => { e.preventDefault(); try { await api.signIn(email.value, pass.value); load(); } catch (err) { toast(errText(err)); } } },
    field('البريد', email), field('كلمة المرور', pass), h('button', { class: 'btn' }, 'دخول')));
}
async function act(fn) { try { await fn(); toast('تم'); document.querySelectorAll('.back').forEach((e) => e.remove()); load(); } catch (e) { toast(errText(e)); } }
function shopSheet(s) {
  const pass = h('input', { class: 'ltr', autocomplete: 'off', maxLength: 72 });
  const set = (args) => act(() => api.rpc('admin_set_shop', { p_shop: s.id, ...args }));
  sheet(s.name,
    h('p', {}, `${s.owner_name} · ${s.phone} · ${s.city}`, h('br'), h('span', { class: 'ltr' }, `/${s.slug}`), h('br'), `${s.bookings} حجز، منها ${s.web_bookings} من الموقع`, h('br'), `الاشتراك لغاية ${dayKey(s.expires_at)}`),
    h('div', { class: 'row' }, btn('+30 يوماً', () => set({ p_add_days: 30 })), btn('+90', () => set({ p_add_days: 90 })), btn('+سنة', () => set({ p_add_days: 365 }))),
    btn('إنهاء الاشتراك الآن', () => ask('إنهاء اشتراك هذا المحل؟', 'إنهاء', () => set({ p_expires: new Date().toISOString() })), 'danger'),
    btn(s.blocked ? 'رفع الإيقاف' : 'إيقاف المحل', () => set({ p_blocked: !s.blocked }), 'danger'),
    s.phone && h('a', { class: 'btn ghost', href: waLink(s.phone), target: '_blank', rel: 'noopener' }, 'واتساب'),
    field('كلمة مرور جديدة لصاحب المحل', pass), btn('تغيير كلمة المرور', () => act(() => api.call('/functions/v1/account', { method: 'POST', body: { action: 'admin_reset', shop_id: s.id, password: pass.value } })), 'ghost'));
}
async function load() {
  if (!api.session) return login();
  try {
    if (!(await api.rpc('is_admin'))) return show(h('p', {}, 'هذا الحساب ليس حساب الإدارة.'), btn('خروج', async () => { await api.signOut(); login(); }));
    const [shops, cfg] = await Promise.all([api.rpc('admin_shops'), api.rpc('admin_config')]);
    const live = shops.filter((s) => !s.blocked && Date.parse(s.expires_at) > Date.now()).length;
    const wa = h('input', { class: 'ltr', value: cfg.whatsapp, placeholder: '9647XXXXXXXXX' });
    const tg = h('input', { class: 'ltr', value: cfg.telegram, placeholder: 'https://t.me/...' });
    const trial = h('input', { type: 'number', value: cfg.trial_days, min: 0, max: 365 });
    const q = h('input', { placeholder: 'بحث بالاسم أو الرقم' }), box = h('div');
    const paint = () => box.replaceChildren(...shops.filter((s) => `${s.name} ${s.owner_name} ${s.phone} ${s.email}`.includes(q.value)).map((s) => {
      const left = Math.ceil((Date.parse(s.expires_at) - Date.now()) / 864e5);
      return h('button', { type: 'button', class: 'card row', onclick: () => shopSheet(s) }, h('span', { class: 'grow' }, h('b', {}, s.name), h('div', { class: 'small mut' }, `${s.owner_name} · ${s.phone}`)),
        h('span', { class: 'badge ' + (s.blocked || left <= 0 ? 'cancelled' : 'done') }, s.blocked ? 'موقوف' : left <= 0 ? 'منتهٍ' : `${left} يوم`));
    }));
    q.addEventListener('input', paint); paint();
    show(h('h1', {}, 'إدارة حلاقي'), h('div', { class: 'stats' }, h('div', { class: 'card' }, 'المحلات', h('b', {}, shops.length)), h('div', { class: 'card' }, 'الفعالة', h('b', {}, live))),
      h('h3', {}, 'المحلات'), q, box, h('h3', {}, 'إعدادات البرنامج'), field('واتساب التجديد', wa), field('رابط قناة تيليغرام', tg), field('أيام التجربة المجانية', trial),
      btn('حفظ الإعدادات', () => act(() => api.rpc('admin_config', { p_whatsapp: wa.value.trim(), p_telegram: tg.value.trim(), p_trial_days: +trial.value }))),
      btn('خروج', async () => { await api.signOut(); login(); }, 'ghost'));
  } catch (e) { show(h('p', {}, errText(e)), btn('إعادة المحاولة', load)); }
}
load();
