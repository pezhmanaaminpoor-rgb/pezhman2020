import React, { useEffect, useState } from 'react';
import { Calculator, Users, ShoppingBag, Shield, Database, Download, CheckCircle2, Ban, Info } from 'lucide-react';
import { api, fmtToman } from '../../lib/api';

/* ── 5. Double-Entry Accounting & Financial Reports ──────────────────────── */
export function AccountingView({ toast }: { toast: (m: string) => void }) {
  const [accounts, setAccounts] = useState<any[]>([]);
  const [journal, setJournal] = useState<any[]>([]);
  const [checks, setChecks] = useState<any[]>([]);
  const [pnl, setPnl] = useState<any>(null);
  const [bs, setBs] = useState<any>(null);
  const [goldLedger, setGoldLedger] = useState<any>(null);
  const [goldForm, setGoldForm] = useState({ movement_type: 'IN', gross_weight_gram: '', purity: '18K', note: '' });
  const [payForm, setPayForm] = useState({ direction: 'RECEIPT', method: 'CASH', amount: '', note: '' });
  const [chkForm, setChkForm] = useState({ check_no: '', sayyad_id: '', direction: 'RECEIVED', bank_name: '', amount: '', due_date_jalali: '1405/11/15' });

  const load = async () => {
    try {
      const [a, j, ch, p, b, gl] = await Promise.all([
        api<any[]>('/accounting/accounts'),
        api<any[]>('/accounting/journal'),
        api<any[]>('/accounting/checks'),
        api<any>('/reports/profit-loss'),
        api<any>('/reports/balance-sheet'),
        api<any>('/gold/ledger'),
      ]);
      setAccounts(a); setJournal(j); setChecks(ch); setPnl(p); setBs(b); setGoldLedger(gl);
    } catch (e: any) { toast(e.message); }
  };
  useEffect(() => { load(); /* eslint-disable-next-line */ }, []);

  const submitGoldMove = async (e: React.FormEvent) => {
    e.preventDefault();
    try {
      await api('/gold/ledger', { method: 'POST', body: JSON.stringify({ ...goldForm, gross_weight_gram: Number(goldForm.gross_weight_gram) }) });
      toast('گردش وزنی طلا در دفتر گاوصندوق ثبت شد ✓');
      setGoldForm({ movement_type: 'IN', gross_weight_gram: '', purity: '18K', note: '' });
      load();
    } catch (err: any) { toast(err.message); }
  };

  const submitPay = async (e: React.FormEvent) => {
    e.preventDefault();
    try {
      await api('/accounting/payments', { method: 'POST', body: JSON.stringify({ ...payForm, amount: Number(payForm.amount) }) });
      toast('تراکنش مالی و سند حسابداری دوطرفه ثبت شد.');
      setPayForm({ direction: 'RECEIPT', method: 'CASH', amount: '', note: '' });
      load();
    } catch (err: any) { toast(err.message); }
  };

  const submitCheck = async (e: React.FormEvent) => {
    e.preventDefault();
    try {
      await api('/accounting/checks', { method: 'POST', body: JSON.stringify({ ...chkForm, amount: Number(chkForm.amount) }) });
      toast('چک ثبت شد.');
      setChkForm({ check_no: '', sayyad_id: '', direction: 'RECEIVED', bank_name: '', amount: '', due_date_jalali: '1405/11/15' });
      load();
    } catch (err: any) { toast(err.message); }
  };

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: '1.2rem' }}>
      <div className="kpi-grid">
        <div className="kpi-card"><div className="kpi-label">جمع درآمد</div><div className="kpi-value">{fmtToman(pnl?.total_revenue)}</div></div>
        <div className="kpi-card"><div className="kpi-label">جمع هزینه</div><div className="kpi-value">{fmtToman(pnl?.total_expense)}</div></div>
        <div className="kpi-card"><div className="kpi-label">سود خالص</div><div className="kpi-value">{fmtToman(pnl?.net_profit)}</div></div>
        <div className="kpi-card">
          <div className="kpi-label">وضعیت ترازنامه</div>
          <div className="kpi-value" style={{ fontSize: '1.05rem', color: bs?.balanced ? '#69e0a6' : '#f48787' }}>
            {bs?.balanced ? 'تراز کامل ✓' : 'عدم تراز'}
          </div>
          <div className="kpi-sub">دارایی‌ها: {fmtToman(bs?.total_assets)}</div>
        </div>
      </div>

      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(320px, 1fr))', gap: '1.1rem' }}>
        <form className="card" onSubmit={submitPay}>
          <h3 className="card-title"><Calculator size={18} /> ثبت دریافت / پرداخت / هزینه</h3>
          <div className="form-grid">
            <div className="field">
              <label>نوع عملیات</label>
              <select className="select" value={payForm.direction} onChange={(e) => setPayForm({ ...payForm, direction: e.target.value })}>
                <option value="RECEIPT">دریافت وجه</option>
                <option value="PAYMENT">پرداخت وجه</option>
                <option value="EXPENSE">ثبت هزینه</option>
                <option value="INCOME">سایر درآمدها</option>
              </select>
            </div>
            <div className="field">
              <label>صندوق / بانک</label>
              <select className="select" value={payForm.method} onChange={(e) => setPayForm({ ...payForm, method: e.target.value })}>
                <option value="CASH">صندوق نقدی</option>
                <option value="BANK">حساب بانکی</option>
                <option value="CARD">کارتخوان</option>
              </select>
            </div>
            <div className="field"><label>مبلغ (تومان) *</label><input className="input" type="number" required value={payForm.amount} onChange={(e) => setPayForm({ ...payForm, amount: e.target.value })} /></div>
            <div className="field"><label>شرح</label><input className="input" value={payForm.note} onChange={(e) => setPayForm({ ...payForm, note: e.target.value })} /></div>
          </div>
          <button className="btn btn-gold" style={{ marginTop: '0.9rem' }} type="submit">ثبت سند مالی</button>
        </form>

        <form className="card" onSubmit={submitCheck}>
          <h3 className="card-title">ثبت چک دریافتی / پرداختی</h3>
          <div className="form-grid">
            <div className="field"><label>شماره چک *</label><input className="input" dir="ltr" required value={chkForm.check_no} onChange={(e) => setChkForm({ ...chkForm, check_no: e.target.value })} /></div>
            <div className="field"><label>شناسه صیاد</label><input className="input" dir="ltr" value={chkForm.sayyad_id} onChange={(e) => setChkForm({ ...chkForm, sayyad_id: e.target.value })} /></div>
            <div className="field"><label>نام بانک *</label><input className="input" required value={chkForm.bank_name} onChange={(e) => setChkForm({ ...chkForm, bank_name: e.target.value })} /></div>
            <div className="field"><label>مبلغ (تومان) *</label><input className="input" type="number" required value={chkForm.amount} onChange={(e) => setChkForm({ ...chkForm, amount: e.target.value })} /></div>
            <div className="field"><label>سررسید شمسی</label><input className="input" dir="ltr" value={chkForm.due_date_jalali} onChange={(e) => setChkForm({ ...chkForm, due_date_jalali: e.target.value })} /></div>
            <div className="field">
              <label>نوع چک</label>
              <select className="select" value={chkForm.direction} onChange={(e) => setChkForm({ ...chkForm, direction: e.target.value })}>
                <option value="RECEIVED">دریافتی</option>
                <option value="ISSUED">پرداختی</option>
              </select>
            </div>
          </div>
          <button className="btn btn-gold" style={{ marginTop: '0.9rem' }} type="submit">ثبت چک</button>
        </form>
      </div>

      <div className="card">
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: '0.6rem', marginBottom: '0.9rem' }}>
          <h3 className="card-title" style={{ margin: 0 }}>دفتر حساب وزنی طلا (معادل ۱۸ عیار)</h3>
          <span className="badge badge-gold">موجودی گاوصندوق: {Number(goldLedger?.vault_18k_balance_gram || 0).toFixed(3)} گرم</span>
        </div>
        <form onSubmit={submitGoldMove} className="form-grid" style={{ alignItems: 'end', marginBottom: '1rem' }}>
          <div className="field">
            <label>نوع عملیات</label>
            <select className="select" value={goldForm.movement_type} onChange={(e) => setGoldForm({ ...goldForm, movement_type: e.target.value })}>
              <option value="IN">ورود (+)</option>
              <option value="OUT">خروج (-)</option>
              <option value="PURCHASE">خرید آبشده/شمش</option>
              <option value="SETTLEMENT">تسویه وزنی</option>
            </select>
          </div>
          <div className="field"><label>وزن (گرم) *</label><input className="input" type="number" step="0.001" required value={goldForm.gross_weight_gram} onChange={(e) => setGoldForm({ ...goldForm, gross_weight_gram: e.target.value })} /></div>
          <div className="field"><label>عیار</label><input className="input" value={goldForm.purity} onChange={(e) => setGoldForm({ ...goldForm, purity: e.target.value })} /></div>
          <div className="field"><label>شرح</label><input className="input" value={goldForm.note} onChange={(e) => setGoldForm({ ...goldForm, note: e.target.value })} /></div>
          <button className="btn btn-gold" type="submit">ثبت در دفتر وزنی</button>
        </form>
        {(goldLedger?.movements?.length || 0) > 0 && (
          <div className="table-wrap">
            <table className="table">
              <thead><tr><th>تاریخ</th><th>نوع</th><th>وزن ناخالص</th><th>عیار</th><th>معادل ۱۸ عیار</th><th>شرح</th></tr></thead>
              <tbody>
                {goldLedger.movements.slice(0, 15).map((m: any) => (
                  <tr key={m.id}>
                    <td>{m.jalali_date}</td><td><span className="badge badge-gold">{m.movement_type}</span></td>
                    <td>{m.gross_weight_gram}g</td><td>{m.purity}</td>
                    <td style={{ color: m.equivalent_18k_gram >= 0 ? '#69e0a6' : '#f48787' }}>{m.equivalent_18k_gram > 0 ? '+' : ''}{m.equivalent_18k_gram}g</td>
                    <td>{m.note || '-'}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>

      <div className="card">
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: '0.6rem', marginBottom: '0.8rem' }}>
          <h3 className="card-title" style={{ margin: 0 }}>کدینگ حسابداری و مانده حساب‌ها (دفتر کل و معین)</h3>
          <div style={{ display: 'flex', gap: '0.4rem', flexWrap: 'wrap' }}>
            <a className="btn btn-ghost btn-sm" href="/api/v1/reports/export/excel?report=sales"><Download size={14} /> اکسل فروش</a>
            <a className="btn btn-ghost btn-sm" href="/api/v1/reports/export/excel?report=inventory"><Download size={14} /> اکسل موجودی</a>
            <a className="btn btn-ghost btn-sm" href="/api/v1/reports/export/excel?report=debtors"><Download size={14} /> اکسل بدهکاران</a>
          </div>
        </div>
        <div className="table-wrap">
          <table className="table">
            <thead><tr><th>کد</th><th>نام حساب</th><th>ماهیت</th><th>سطح</th><th>مانده</th></tr></thead>
            <tbody>
              {accounts.map((a) => (
                <tr key={a.id}>
                  <td dir="ltr">{a.code}</td>
                  <td>{a.name}</td>
                  <td><span className="badge badge-gold">{a.account_type}</span></td>
                  <td>{a.level === 1 ? 'کل' : 'معین'}</td>
                  <td style={{ color: 'var(--light-gold)' }}>{fmtToman(a.balance)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>

      {checks.length > 0 && (
        <div className="card">
          <h3 className="card-title">مدیریت چک‌ها</h3>
          <div className="table-wrap">
            <table className="table">
              <thead><tr><th>شماره</th><th>نوع</th><th>بانک</th><th>سررسید</th><th>مبلغ</th><th>وضعیت</th><th>عملیات</th></tr></thead>
              <tbody>
                {checks.map((ch) => (
                  <tr key={ch.id}>
                    <td dir="ltr">{ch.check_no}</td><td>{ch.direction}</td><td>{ch.bank_name}</td><td>{ch.due_date_jalali}</td>
                    <td>{fmtToman(ch.amount)}</td><td><span className="badge badge-gold">{ch.status}</span></td>
                    <td>
                      {ch.status === 'PENDING' && (
                        <button className="btn btn-gold btn-sm" onClick={async () => { await api(`/accounting/checks/${ch.id}`, { method: 'PATCH', body: JSON.stringify({ status: 'CLEARED' }) }); toast('چک وصول/پاس شد.'); load(); }}>
                          تسویه / وصول
                        </button>
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>
      )}

      <div className="card">
        <h3 className="card-title">دفتر روزنامه ({journal.length} سند)</h3>
        {journal.length === 0 ? <div className="empty-state">سندی ثبت نشده است.</div> : (
          <div className="table-wrap">
            <table className="table">
              <thead><tr><th>شماره سند</th><th>تاریخ</th><th>شرح</th><th>منبع</th><th>بدهکار</th><th>بستانکار</th></tr></thead>
              <tbody>
                {journal.map((e) => (
                  <tr key={e.id}>
                    <td dir="ltr">{e.entry_no}</td><td>{e.jalali_date}</td><td>{e.description}</td>
                    <td><span className="badge badge-gold">{e.source_type}</span></td>
                    <td>{fmtToman(e.total_debit)}</td><td>{fmtToman(e.total_credit)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>
    </div>
  );
}

/* ── 6. Customers CRM ─────────────────────────────────────────────────────── */
export function CustomersView({ toast }: { toast: (m: string) => void }) {
  const [customers, setCustomers] = useState<any[]>([]);
  const [form, setForm] = useState({ full_name: '', mobile: '', national_id: '', customer_group: 'عادی', credit_limit: '0', address: '' });
  const load = () => api<any[]>('/customers').then(setCustomers).catch((e) => toast(e.message));
  useEffect(() => { load(); /* eslint-disable-next-line */ }, []);

  const add = async (e: React.FormEvent) => {
    e.preventDefault();
    try {
      await api('/customers', { method: 'POST', body: JSON.stringify({ ...form, credit_limit: Number(form.credit_limit) }) });
      toast('مشتری ثبت شد.');
      setForm({ full_name: '', mobile: '', national_id: '', customer_group: 'عادی', credit_limit: '0', address: '' });
      load();
    } catch (err: any) { toast(err.message); }
  };

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: '1.2rem' }}>
      <form className="card" onSubmit={add}>
        <h3 className="card-title"><Users size={18} /> ثبت مشتری جدید</h3>
        <div className="form-grid">
          <div className="field"><label>نام و نام خانوادگی *</label><input className="input" required value={form.full_name} onChange={(e) => setForm({ ...form, full_name: e.target.value })} /></div>
          <div className="field"><label>موبایل</label><input className="input" dir="ltr" value={form.mobile} onChange={(e) => setForm({ ...form, mobile: e.target.value })} /></div>
          <div className="field"><label>کد ملی</label><input className="input" dir="ltr" value={form.national_id} onChange={(e) => setForm({ ...form, national_id: e.target.value })} /></div>
          <div className="field"><label>گروه مشتری</label><select className="select" value={form.customer_group} onChange={(e) => setForm({ ...form, customer_group: e.target.value })}><option value="عادی">عادی</option><option value="VIP">VIP / وفادار</option><option value="همکار">همکار</option></select></div>
          <div className="field"><label>سقف اعتبار (تومان)</label><input className="input" type="number" value={form.credit_limit} onChange={(e) => setForm({ ...form, credit_limit: e.target.value })} /></div>
          <div className="field"><label>آدرس</label><input className="input" value={form.address} onChange={(e) => setForm({ ...form, address: e.target.value })} /></div>
        </div>
        <button className="btn btn-gold" style={{ marginTop: '0.9rem' }} type="submit">ذخیره مشتری</button>
      </form>
      <div className="card">
        <h3 className="card-title">لیست مشتریان ({customers.length})</h3>
        {customers.length === 0 ? <div className="empty-state">مشتری ثبت نشده است.</div> : (
          <div className="table-wrap">
            <table className="table">
              <thead><tr><th>کد</th><th>نام</th><th>موبایل</th><th>گروه</th><th>مانده حساب</th></tr></thead>
              <tbody>
                {customers.map((c) => (
                  <tr key={c.id}>
                    <td dir="ltr">{c.code}</td><td><strong>{c.full_name}</strong></td><td dir="ltr">{c.mobile || '-'}</td>
                    <td><span className="badge badge-gold">{c.customer_group}</span></td>
                    <td style={{ color: c.balance > 0 ? '#f48787' : '#69e0a6' }}>{fmtToman(c.balance)} {c.balance > 0 ? '(بدهکار)' : ''}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>
    </div>
  );
}

/* ── 7. Online Storefront Orders ──────────────────────────────────────────── */
export function OrdersView({ toast }: { toast: (m: string) => void }) {
  const [orders, setOrders] = useState<any[]>([]);
  const load = () => api<any[]>('/orders').then(setOrders).catch((e) => toast(e.message));
  useEffect(() => { load(); /* eslint-disable-next-line */ }, []);

  return (
    <div className="card">
      <h3 className="card-title"><ShoppingBag size={18} /> سفارش‌های ثبت‌شده از ویترین آنلاین</h3>
      {orders.length === 0 ? <div className="empty-state">سفارش آنلاینی ثبت نشده است.</div> : (
        <div className="table-wrap">
          <table className="table">
            <thead><tr><th>شماره</th><th>مشتری</th><th>تلفن</th><th>مبلغ کل</th><th>وضعیت</th><th>عملیات</th></tr></thead>
            <tbody>
              {orders.map((o) => (
                <tr key={o.id}>
                  <td dir="ltr">{o.order_number}</td><td>{o.customer_name}</td><td dir="ltr">{o.customer_phone}</td>
                  <td style={{ color: 'var(--light-gold)' }}>{fmtToman(o.total_amount)}</td>
                  <td><span className="badge badge-gold">{o.status}</span></td>
                  <td>
                    {!o.linked_invoice_id && o.status !== 'CANCELLED' && (
                      <button className="btn btn-gold btn-sm" onClick={async () => { const r = await api(`/orders/${o.id}/convert-invoice`, { method: 'POST' }); toast(`به فاکتور ${r.invoice_number} تبدیل شد.`); load(); }}>
                        تبدیل به فاکتور رسمی
                      </button>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </div>
  );
}

/* ── 8. Users, Roles, Devices & Audit ─────────────────────────────────────── */
export function SecurityDevicesView({ toast }: { toast: (m: string) => void }) {
  const [users, setUsers] = useState<any[]>([]);
  const [roles, setRoles] = useState<any[]>([]);
  const [devices, setDevices] = useState<any[]>([]);
  const [form, setForm] = useState({ username: '', full_name: '', password: '', role_code: 'SELLER' });

  const load = async () => {
    try {
      const [u, r, d] = await Promise.all([api<any[]>('/users'), api<any[]>('/roles'), api<any[]>('/devices')]);
      setUsers(u); setRoles(r); setDevices(d);
    } catch (e: any) { toast(e.message); }
  };
  useEffect(() => { load(); /* eslint-disable-next-line */ }, []);

  const addUser = async (e: React.FormEvent) => {
    e.preventDefault();
    try {
      await api('/users', { method: 'POST', body: JSON.stringify(form) });
      toast('کاربر جدید با سطح دسترسی مشخص ثبت شد.');
      setForm({ username: '', full_name: '', password: '', role_code: 'SELLER' });
      load();
    } catch (err: any) { toast(err.message); }
  };

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: '1.2rem' }}>
      <form className="card" onSubmit={addUser}>
        <h3 className="card-title"><Shield size={18} /> تعریف کاربر و سطح دسترسی (RBAC)</h3>
        <div className="form-grid">
          <div className="field"><label>نام کاربری *</label><input className="input" dir="ltr" required value={form.username} onChange={(e) => setForm({ ...form, username: e.target.value })} /></div>
          <div className="field"><label>نام کامل *</label><input className="input" required value={form.full_name} onChange={(e) => setForm({ ...form, full_name: e.target.value })} /></div>
          <div className="field"><label>رمز عبور *</label><input className="input" type="password" required minLength={6} value={form.password} onChange={(e) => setForm({ ...form, password: e.target.value })} /></div>
          <div className="field">
            <label>نقش</label>
            <select className="select" value={form.role_code} onChange={(e) => setForm({ ...form, role_code: e.target.value })}>
              {roles.map((r) => <option key={r.code} value={r.code}>{r.title_fa}</option>)}
            </select>
          </div>
        </div>
        <button className="btn btn-gold" style={{ marginTop: '0.9rem' }} type="submit">ایجاد کاربر</button>
      </form>

      <div className="card">
        <h3 className="card-title">کاربران سیستم</h3>
        <div className="table-wrap">
          <table className="table">
            <thead><tr><th>نام کاربری</th><th>نام</th><th>نقش</th><th>وضعیت</th></tr></thead>
            <tbody>{users.map((u) => <tr key={u.id}><td dir="ltr">{u.username}</td><td>{u.full_name}</td><td><span className="badge badge-gold">{u.role_title}</span></td><td><span className={`badge ${u.is_active ? 'badge-success' : 'badge-danger'}`}>{u.is_active ? 'فعال' : 'غیرفعال'}</span></td></tr>)}</tbody>
          </table>
        </div>
      </div>

      <div className="card">
        <h3 className="card-title">دستگاه‌های متصل و ابطال نشست دستگاه گم‌شده</h3>
        <div className="table-wrap">
          <table className="table">
            <thead><tr><th>نام دستگاه</th><th>پلتفرم</th><th>کاربر</th><th>آخرین Sync</th><th>وضعیت</th><th>عملیات</th></tr></thead>
            <tbody>
              {devices.map((d) => (
                <tr key={d.id}>
                  <td>{d.device_name}<div dir="ltr" style={{ fontSize: '0.7rem', color: 'var(--text-dim)' }}>{d.device_uuid}</div></td>
                  <td>{d.platform}</td><td>{d.user_name}</td><td>#{d.last_sync_seq}</td>
                  <td><span className={`badge ${d.is_revoked ? 'badge-danger' : 'badge-success'}`}>{d.is_revoked ? 'مسدود' : 'مجاز'}</span></td>
                  <td>
                    {!d.is_revoked && (
                      <button className="btn btn-danger btn-sm" onClick={async () => { await api(`/devices/${d.id}`, { method: 'PATCH', body: JSON.stringify({ is_revoked: true }) }); toast('نشست دستگاه فوراً ابطال شد.'); load(); }}>
                        <Ban size={14} /> ابطال دسترسی
                      </button>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  );
}

/* ── 9. Encrypted Backups, Settings & About (Pezhman Aminpour) ───────────── */
export function BackupsAboutView({ toast }: { toast: (m: string) => void }) {
  const [backups, setBackups] = useState<any[]>([]);
  const [about, setAbout] = useState<any>(null);
  const load = async () => {
    try {
      const [b, a] = await Promise.all([api<any[]>('/backups'), api<any>('/about', {}, false)]);
      setBackups(b); setAbout(a);
    } catch (e: any) { toast(e.message); }
  };
  useEffect(() => { load(); /* eslint-disable-next-line */ }, []);

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: '1.2rem' }}>
      <div className="card">
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: '0.8rem', marginBottom: '1rem' }}>
          <h3 className="card-title" style={{ margin: 0 }}><Database size={18} /> پشتیبان‌گیری رمزنگاری‌شده (Fernet / SHA-256)</h3>
          <button className="btn btn-gold" onClick={async () => { const r = await api('/backups', { method: 'POST' }); toast(`نسخه پشتیبان ${r.filename} ایجاد شد.`); load(); }}>
            تهیه نسخه پشتیبان جدید
          </button>
        </div>
        {backups.length === 0 ? <div className="empty-state">هنوز نسخه پشتیبانی ایجاد نشده است.</div> : (
          <div className="table-wrap">
            <table className="table">
              <thead><tr><th>نام فایل</th><th>حجم</th><th>SHA-256</th><th>عملیات</th></tr></thead>
              <tbody>
                {backups.map((b) => (
                  <tr key={b.id}>
                    <td dir="ltr">{b.filename}</td><td>{Math.round(b.size_bytes / 1024)} KB</td>
                    <td dir="ltr" style={{ fontSize: '0.75rem' }}>{b.sha256.slice(0, 18)}...</td>
                    <td>
                      <button className="btn btn-ghost btn-sm" onClick={async () => { const res = await api(`/backups/${b.id}/restore-verify`, { method: 'POST' }); toast(`یکپارچگی تأیید شد ✓ (${res.table_row_counts.products || 0} محصول)`); }}>
                        <CheckCircle2 size={14} /> راستی‌آزمایی بازیابی
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>

      {about && (
        <div className="card" style={{ display: 'flex', alignItems: 'center', gap: '1.5rem', flexWrap: 'wrap' }}>
          <img src="/assets/onyx_logo.jpg" alt="ONYX" style={{ width: 120, borderRadius: 14, border: '1px solid var(--border-strong)' }} />
          <div>
            <h3 className="card-title"><Info size={18} /> درباره نرم‌افزار</h3>
            <div style={{ fontWeight: 700, color: 'var(--light-gold)', fontSize: '1.1rem' }}>{about.name}</div>
            <div style={{ color: 'var(--text-muted)', marginTop: '0.35rem' }}>نسخه: {about.version} · تقویم: {about.calendar} · ارز: {about.currency}</div>
            <div style={{ color: 'var(--text-muted)', marginTop: '0.25rem' }}>امنیت ضدجعل فاکتور: {about.anti_fraud_algorithm} (KeyID: <span dir="ltr">{about.anti_fraud_key_id}</span>)</div>
            <div style={{ marginTop: '0.7rem', color: 'var(--gold)', fontWeight: 700 }}>{about.developer_credit}</div>
          </div>
        </div>
      )}
    </div>
  );
}
