// إنشاء حساب محل (برقم الهاتف أو البريد) وتغيير كلمة مرور من الإدارة
import { createClient } from "npm:@supabase/supabase-js@2";

const url = Deno.env.get("SUPABASE_URL")!;
const service = createClient(url, Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!, { auth: { persistSession: false } });

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};
const reply = (body: unknown, status = 200) =>
  new Response(JSON.stringify(body), { status, headers: { ...cors, "Content-Type": "application/json" } });

const digits = (s: string) => s.replace(/[٠-٩]/g, (d) => String("٠١٢٣٤٥٦٧٨٩".indexOf(d))).replace(/\D/g, "");
function phoneOf(s: string): string | null {
  const d = digits(s);
  const p = /^07\d{9}$/.test(d) ? "964" + d.slice(1) : /^009647\d{9}$/.test(d) ? d.slice(2) : /^7\d{9}$/.test(d) ? "964" + d : d;
  return /^9647\d{9}$/.test(p) ? p : null;
}

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (req.method !== "POST") return reply({ error: "طلب غير صحيح" }, 405);
  const body = await req.json().catch(() => null);
  if (!body) return reply({ error: "طلب غير صحيح" }, 400);
  const password = String(body.password ?? "");
  if (password.length < 8 || password.length > 72) return reply({ error: "كلمة المرور 8 أحرف على الأقل" }, 400);

  if (body.action === "admin_reset") {
    const token = (req.headers.get("authorization") ?? "").replace(/^Bearer /i, "");
    const caller = createClient(url, Deno.env.get("SUPABASE_ANON_KEY")!, {
      auth: { persistSession: false }, global: { headers: { Authorization: `Bearer ${token}` } },
    });
    const { data: admin } = await caller.rpc("is_admin");
    if (admin !== true) return reply({ error: "غير مسموح" }, 403);
    const { data: shop } = await service.from("shops").select("owner_id").eq("id", body.shop_id).maybeSingle();
    if (!shop) return reply({ error: "المحل غير موجود" }, 404);
    const { error } = await service.auth.admin.updateUserById(shop.owner_id, { password });
    return error ? reply({ error: "تعذر تغيير كلمة المرور" }, 400) : reply({ ok: true });
  }

  if (body.action !== "signup") return reply({ error: "طلب غير صحيح" }, 400);
  const login = String(body.login ?? "").trim().toLowerCase();
  const name = String(body.shop_name ?? "").trim();
  const owner = String(body.owner_name ?? "").trim();
  if (!name || name.length > 60 || owner.length > 60) return reply({ error: "اكتب اسم المحل" }, 400);
  const phone = login.includes("@") ? null : phoneOf(login);
  const email = phone ? `${phone}@phone.halaqi.app` : login;
  if (!phone && (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(login) || login.endsWith("@phone.halaqi.app"))) {
    return reply({ error: "اكتب رقم هاتف صحيح (07XXXXXXXXX) أو بريداً إلكترونياً" }, 400);
  }
  const ip = (req.headers.get("x-forwarded-for") ?? "unknown").split(",")[0].trim();
  const { data: limited, error: le } = await service.rpc("hit_limit", { p_kind: "signup", p_key: ip, p_max: 5, p_window: "1 hour" });
  if (le || limited) return reply({ error: "محاولات كثيرة، حاول بعد ساعة" }, 429);

  const { data, error } = await service.auth.admin.createUser({ email, password, email_confirm: true });
  if (error || !data.user) return reply({ error: "هذا الرقم أو البريد مسجل مسبقاً، جرّب تسجيل الدخول" }, 409);
  const { error: se } = await service.rpc("create_shop", {
    p_user: data.user.id, p_name: name, p_owner: owner, p_phone: phone ? "0" + phone.slice(3) : "",
  });
  if (se) {
    await service.auth.admin.deleteUser(data.user.id);
    return reply({ error: "تعذر إنشاء الحساب، حاول مرة أخرى" }, 500);
  }
  return reply({ ok: true, email });
});
