'use strict';
class ApiError extends Error { constructor(status, msg) { super(msg); this.status = status; } }
const api = {
  session: (() => { try { return JSON.parse(localStorage.session || 'null'); } catch { return null; } })(),
  save(s) {
    this.session = s;
    try { if (s) localStorage.session = JSON.stringify(s); else delete localStorage.session; } catch {}
  },
  async raw(path, { method = 'GET', body, headers = {}, token } = {}) {
    const res = await fetch(CFG.url + path, {
      method,
      headers: { apikey: CFG.key, Authorization: 'Bearer ' + (token || CFG.key), 'Content-Type': 'application/json', ...headers },
      body: body === undefined ? undefined : JSON.stringify(body),
    });
    const text = await res.text();
    let data = null;
    try { data = text ? JSON.parse(text) : null; } catch {}
    if (!res.ok) throw new ApiError(res.status, data?.error || data?.message || data?.msg || 'تعذر الاتصال');
    return data;
  },
  async token() {
    const s = this.session;
    if (!s) return null;
    if (s.expires_at * 1000 - Date.now() > 60e3) return s.access_token;
    this.refreshing ||= this.raw('/auth/v1/token?grant_type=refresh_token', { method: 'POST', body: { refresh_token: s.refresh_token } })
      .then((n) => this.save(n))
      .catch((e) => { if (e.status === 400 || e.status === 401 || e.status === 403) { this.save(null); location.reload(); } throw e; })
      .finally(() => { this.refreshing = null; });
    await this.refreshing;
    return this.session?.access_token;
  },
  async call(path, opt = {}) { return this.raw(path, { ...opt, token: await this.token() }); },
  rpc(name, args = {}) { return this.call('/rest/v1/rpc/' + name, { method: 'POST', body: args }); },
  emailOf(login) {
    login = login.trim().toLowerCase();
    return login.includes('@') ? login : intlPhone(login) + '@phone.halaqi.app';
  },
  async signIn(login, password) {
    try {
      this.save(await this.raw('/auth/v1/token?grant_type=password', { method: 'POST', body: { email: this.emailOf(login), password } }));
    } catch (e) {
      throw e.status === 400 ? new ApiError(400, 'الرقم أو كلمة المرور غير صحيحة') : e;
    }
  },
  async signUp(data) {
    await this.raw('/functions/v1/account', { method: 'POST', body: { action: 'signup', ...data } });
    await this.signIn(data.login, data.password);
  },
  async signOut() {
    try { await this.call('/auth/v1/logout?scope=local', { method: 'POST' }); } catch {}
    this.save(null);
  },
};
const errText = (e) => (e instanceof ApiError ? e.message : 'لا يوجد اتصال بالإنترنت');
