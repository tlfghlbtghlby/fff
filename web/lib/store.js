'use strict';
// القاعدة المحلية أولاً: الشاشات تقرأ من الجهاز، والتعديلات تدخل طابور الإرسال
const TABLES = ['staff', 'services', 'time_off', 'bookings'];
const store = {
  data: { staff: {}, services: {}, time_off: {}, bookings: {} },
  outbox: [], meta: {}, db: null, busy: null, onchange: () => {},

  async open() {
    this.db = await new Promise((ok, no) => {
      const r = indexedDB.open('halaqi', 1);
      r.onupgradeneeded = () => { r.result.createObjectStore('kv'); };
      r.onsuccess = () => ok(r.result); r.onerror = () => no(r.error);
    });
    const tx = this.db.transaction('kv').objectStore('kv');
    const [keys, vals] = await Promise.all([tx.getAllKeys(), tx.getAll()].map((r) => new Promise((ok) => { r.onsuccess = () => ok(r.result); })));
    keys.forEach((k, i) => {
      if (k.startsWith('row:')) { const [, t, id] = k.split(':'); this.data[t][id] = vals[i]; }
      else if (k.startsWith('out:')) this.outbox.push(vals[i]);
      else this.meta[k] = vals[i];
    });
    this.outbox.sort((a, b) => a.seq - b.seq);
  },
  put(k, v) { const s = this.db.transaction('kv', 'readwrite').objectStore('kv'); if (v === undefined) s.delete(k); else s.put(v, k); },
  setMeta(k, v) { this.meta[k] = v; this.put(k, v); },
  async wipe() {
    await new Promise((ok) => { const r = this.db.transaction('kv', 'readwrite').objectStore('kv').clear(); r.onsuccess = ok; });
    for (const t of TABLES) this.data[t] = {};
    this.outbox = []; this.meta = {};
  },

  list(t) { return Object.values(this.data[t]).filter((r) => !r.deleted_at); },
  trash(t) { return Object.values(this.data[t]).filter((r) => r.deleted_at); },
  setRow(t, row) { this.data[t][row.id] = row; this.put(`row:${t}:${row.id}`, row); },
  queue(op) {
    op.seq = Math.max(Date.now(), (this.outbox.at(-1)?.seq || 0) + 1);
    this.outbox.push(op); this.put('out:' + op.seq, op);
  },
  insert(t, row) {
    const full = { id: crypto.randomUUID(), shop_id: this.meta.shop.id, deleted_at: null, ...row };
    this.setRow(t, full); this.queue({ table: t, op: 'insert', id: full.id, data: full });
    this.changed(); return full;
  },
  patch(t, id, data) {
    this.setRow(t, { ...this.data[t][id], ...data }); this.queue({ table: t, op: 'patch', id, data });
    this.changed();
  },
  remove(t, id) { this.patch(t, id, { deleted_at: new Date().toISOString() }); },
  restore(t, id) { this.patch(t, id, { deleted_at: null }); },
  changed() { this.onchange(); this.sync().catch(() => {}); },
  get pending() { return this.outbox.filter((o) => !o.failed).length; },
  get failed() { return this.outbox.filter((o) => o.failed).length; },

  async push() {
    for (const op of [...this.outbox]) {
      if (op.failed) continue;
      try {
        if (op.op === 'insert') {
          await api.call(`/rest/v1/${op.table}?on_conflict=id`, { method: 'POST', body: op.data, headers: { Prefer: 'resolution=ignore-duplicates,return=minimal' } });
        } else {
          const res = await api.call(`/rest/v1/${op.table}?id=eq.${op.id}&select=id`, { method: 'PATCH', body: op.data, headers: { Prefer: 'return=representation' } });
          if (!res?.length) throw new ApiError(403, 'رفض الحفظ');
        }
      } catch (e) {
        if (e instanceof ApiError && e.status >= 400 && e.status < 500 && ![401, 408, 429].includes(e.status)) {
          op.failed = true; this.put('out:' + op.seq, op); continue;
        }
        throw e;
      }
      this.outbox.splice(this.outbox.indexOf(op), 1); this.put('out:' + op.seq, undefined);
    }
  },
  async pull(t) {
    const saved = this.meta['cur:' + t];
    let filter = saved ? `&updated_at=gt.${encodeURIComponent(new Date(Date.parse(saved) - 10e3).toISOString())}` : '';
    let changed = false;
    for (;;) {
      const rows = await api.call(`/rest/v1/${t}?select=*&order=updated_at.asc,id.asc&limit=500${filter}`);
      const held = new Set(this.outbox.filter((o) => o.table === t).map((o) => o.id));
      for (const r of rows) {
        if (held.has(r.id)) continue;
        if (this.data[t][r.id]?.updated_at !== r.updated_at) { this.setRow(t, r); changed = true; }
      }
      const last = rows.at(-1);
      if (last) this.setMeta('cur:' + t, last.updated_at);
      if (rows.length < 500) return changed;
      const u = encodeURIComponent(last.updated_at);
      filter = `&or=(updated_at.gt.${u},and(updated_at.eq.${u},id.gt.${last.id}))`;
    }
  },
  async refreshShop() {
    const me = await api.rpc('me');
    this.setMeta('shop', me.shop); this.setMeta('me', { is_admin: me.is_admin, writable: me.writable, contact: me.contact });
  },
  // مزامنة واحدة في كل وقت؛ force تعيد محاولة ما فشل سابقاً
  sync({ force = false, only = null } = {}) {
    if (this.busy) return this.busy.then(() => this.sync({ force, only }));
    this.busy = (async () => {
      if (force) this.outbox.forEach((o) => { delete o.failed; });
      await this.push();
      if (!only) await this.refreshShop();
      let changed = !only;
      for (const t of only || TABLES) changed = (await this.pull(t)) || changed;
      this.setMeta('syncedAt', Date.now());
      if (changed) this.onchange();
    })().finally(() => { this.busy = null; });
    return this.busy;
  },
};
