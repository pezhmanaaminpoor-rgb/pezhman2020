import React, { useEffect, useState } from 'react';
import {
  TrendingUp, Package, FileText, Users, AlertTriangle, Smartphone,
  UploadCloud, Download, Printer, QrCode, Ban, CheckCircle2, Plus, Search,
} from 'lucide-react';
import { api, fmtNum, fmtToman, getToken } from '../../lib/api';

/* ── 1. Dashboard ─────────────────────────────────────────────────────────── */
export function DashboardView({ toast }: { toast: (m: string) => void }) {
  const [data, setData] = useState<any>(null);
  const [rate18k, setRate18k] = useState('');

  const load = () => {
    api('/dashboard/summary')
      .then((d) => {
        setData(d);
        if (d.gold?.gold_rate_18k) setRate18k(String(d.gold.gold_rate_18k));
      })
      .catch((e) => toast(e.message));
  };

  useEffect(() => {
    load();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  if (!data) return <div className="empty-state">در حال بارگذاری داشبورد مدیریت...</div>;

  const maxChart = Math.max(1, ...(data.sales_chart || []).map((c: any) => c.amount));

  const saveGoldRate = async (e: React.FormEvent) => {
    e.preventDefault();
    try {
      await api('/gold/rates', { method: 'PATCH', body: JSON.stringify({ gold_rate_18k: Number(rate18k) }) });
      toast('نرخ لحظه‌ای طلای ۱۸ عیار در سرور و تمام دستگاه‌ها به‌روز شد ✓');
      load();
    } catch (err: any) {
      toast(err.message);
    }
  };

  return (
    <div>
      <form className="card" onSubmit={saveGoldRate} style={{ marginBottom: '1rem', display: 'flex', flexWrap: 'wrap', gap: '1rem', alignItems: 'center', justifyContent: 'space-between', borderColor: 'var(--border-strong)' }}>
        <div>
          <div style={{ fontSize: '0.8rem', color: 'var(--text-muted)' }}>نرخ لحظه‌ای تابلو (۱۸ عیار / مظنه مثقال)</div>
          <div style={{ fontSize: '1.15rem', fontWeight: 800, color: 'var(--light-gold)' }}>
            گرم ۱۸ عیار: {fmtToman(data.gold?.gold_rate_18k || 5500000)} · مظنه: {fmtToman(data.gold?.mazaneh_rate || 23824900)}
          </div>
        </div>
        <div style={{ display: 'flex', gap: '0.5rem', alignItems: 'center' }}>
          <input className="input" type="number" style={{ width: 170 }} value={rate18k} onChange={(e) => setRate18k(e.target.value)} placeholder="نرخ گرم ۱۸ عیار" />
          <button className="btn btn-gold btn-sm" type="submit">به‌روزرسانی نرخ</button>
        </div>
      </form>

      <div className="kpi-grid">
        <div className="kpi-card">
          <div className="kpi-label"><span>فروش امروز</span><TrendingUp size={16} color="var(--gold)" /></div>
          <div className="kpi-value">{fmtToman(data.sales.daily)}</div>
          <div className="kpi-sub">هفتگی: {fmtToman(data.sales.weekly)}</div>
        </div>
        <div className="kpi-card">
          <div className="kpi-label"><span>فروش ماهانه</span><TrendingUp size={16} color="var(--gold)" /></div>
          <div className="kpi-value">{fmtToman(data.sales.monthly)}</div>
          <div className="kpi-sub">تعداد فاکتورهای معتبر: {fmtNum(data.invoice_count)}</div>
        </div>
        <div className="kpi-card">
          <div className="kpi-label"><span>سود / زیان خالص</span><TrendingUp size={16} color={data.finance.net_profit >= 0 ? 'var(--success)' : 'var(--danger)'} /></div>
          <div className="kpi-value" style={{ color: data.finance.net_profit >= 0 ? '#69e0a6' : '#f48787' }}>{fmtToman(data.finance.net_profit)}</div>
          <div className="kpi-sub">درآمد: {fmtToman(data.finance.total_revenue)} | هزینه: {fmtToman(data.finance.total_expense)}</div>
        </div>
        <div className="kpi-card">
          <div className="kpi-label"><span>موجودی طلا و کالا</span><Package size={16} color="var(--gold)" /></div>
          <div className="kpi-value">{Number(data.inventory.total_gold_weight_gram || 0).toFixed(2)} گرم</div>
          <div className="kpi-sub">{fmtNum(data.inventory.product_count)} قلم · گاوصندوق: {Number(data.gold?.vault_18k_balance_gram || 0).toFixed(2)}g</div>
        </div>
        <div className="kpi-card">
          <div className="kpi-label"><span>بدهکاران / بستانکاران</span><Users size={16} color="var(--gold)" /></div>
          <div className="kpi-value">{fmtToman(data.finance.total_debtors)}</div>
          <div className="kpi-sub">بستانکاران: {fmtToman(data.finance.total_creditors)}</div>
        </div>
        <div className="kpi-card">
          <div className="kpi-label"><span>وضعیت دستگاه‌ها</span><Smartphone size={16} color="var(--success)" /></div>
          <div className="kpi-value">{fmtNum(data.devices.authorized)} مجاز</div>
          <div className="kpi-sub">متصل لحظه‌ای (WS): {fmtNum(data.devices.ws_connected)}</div>
        </div>
      </div>

      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(320px, 1fr))', gap: '1.1rem' }}>
        <div className="card">
          <h3 className="card-title"><TrendingUp size={18} /> نمودار فروش ۷ روز گذشته</h3>
          <div style={{ display: 'flex', alignItems: 'flex-end', gap: '0.6rem', height: 190, padding: '1rem 0.5rem 0.3rem' }}>
            {(data.sales_chart || []).map((bar: any) => (
              <div key={bar.date} style={{ flex: 1, display: 'flex', flexDirection: 'column', alignItems: 'center', gap: '0.35rem', height: '100%', justifyContent: 'flex-end' }}>
                <div style={{ fontSize: '0.68rem', color: 'var(--text-dim)' }}>{bar.amount > 0 ? Math.round(bar.amount / 1_000_000) + 'M' : '0'}</div>
                <div
                  style={{
                    width: '100%',
                    height: `${Math.max(4, (bar.amount / maxChart) * 100)}%`,
                    background: 'linear-gradient(180deg, var(--light-gold), var(--dark-gold))',
                    borderRadius: '6px 6px 2px 2px',
                    transition: 'height 0.3s ease',
                  }}
                />
                <div style={{ fontSize: '0.68rem', color: 'var(--text-muted)' }}>{bar.date.slice(5)}</div>
              </div>
            ))}
          </div>
        </div>

        <div className="card">
          <h3 className="card-title"><AlertTriangle size={18} color="var(--warning)" /> هشدار موجودی کم ({data.inventory.low_stock_count})</h3>
          {data.inventory.low_stock_items.length === 0 ? (
            <div className="empty-state" style={{ padding: '1.5rem' }}>همه کالاها موجودی کافی دارند.</div>
          ) : (
            <div className="table-wrap">
              <table className="table">
                <thead><tr><th>محصول</th><th>کد</th><th>موجودی</th><th>حداقل</th></tr></thead>
                <tbody>
                  {data.inventory.low_stock_items.map((it: any) => (
                    <tr key={it.id}>
                      <td>{it.name}</td>
                      <td dir="ltr">{it.sku}</td>
                      <td><span className="badge badge-danger">{it.total_stock}</span></td>
                      <td>{it.min_stock}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>

        <div className="card">
          <h3 className="card-title"><Package size={18} /> پرفروش‌ترین محصولات</h3>
          {data.top_products.length === 0 ? (
            <div className="empty-state" style={{ padding: '1.5rem' }}>هنوز فروشی ثبت نشده است.</div>
          ) : (
            <div className="table-wrap">
              <table className="table">
                <thead><tr><th>محصول</th><th>تعداد</th><th>درآمد</th></tr></thead>
                <tbody>
                  {data.top_products.map((p: any) => (
                    <tr key={p.sku}><td>{p.name}</td><td>{p.qty}</td><td style={{ color: 'var(--light-gold)' }}>{fmtToman(p.revenue)}</td></tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>

        <div className="card">
          <h3 className="card-title"><FileText size={18} /> آخرین فعالیت کاربران</h3>
          <div className="table-wrap">
            <table className="table">
              <thead><tr><th>کاربر</th><th>عملیات</th><th>موجودیت</th></tr></thead>
              <tbody>
                {(data.recent_activity || []).map((l: any) => (
                  <tr key={l.id}>
                    <td>{l.username || '-'}</td>
                    <td><span className="badge badge-gold">{l.action}</span></td>
                    <td>{l.entity_type || '-'}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>
      </div>
    </div>
  );
}

/* ── 2. Inventory & Products ──────────────────────────────────────────────── */
export function InventoryView({ toast }: { toast: (m: string) => void }) {
  const [products, setProducts] = useState<any[]>([]);
  const [categories, setCategories] = useState<any[]>([]);
  const [q, setQ] = useState('');
  const [form, setForm] = useState({
    sku: '', barcode: '', name: '', category_id: '', purity: '18K', weight_gram: '0',
    purchase_price: '0', sale_price: '0', initial_stock: '1', min_stock: '1',
    description: '', show_in_storefront: true,
  });

  const load = async () => {
    try {
      const [p, c] = await Promise.all([
        api<any[]>(`/products?q=${encodeURIComponent(q)}`),
        api<any[]>('/categories'),
      ]);
      setProducts(p);
      setCategories(c);
    } catch (e: any) {
      toast(e.message);
    }
  };

  useEffect(() => { load(); /* eslint-disable-next-line */ }, []);

  const createProduct = async (e: React.FormEvent) => {
    e.preventDefault();
    try {
      await api('/products', {
        method: 'POST',
        body: JSON.stringify({
          ...form,
          category_id: form.category_id ? Number(form.category_id) : null,
          weight_gram: Number(form.weight_gram),
          purchase_price: Number(form.purchase_price),
          sale_price: Number(form.sale_price),
          initial_stock: Number(form.initial_stock),
          min_stock: Number(form.min_stock),
        }),
      });
      toast('محصول با موفقیت در انبار ثبت شد.');
      setForm({ sku: '', barcode: '', name: '', category_id: '', purity: '18K', weight_gram: '0', purchase_price: '0', sale_price: '0', initial_stock: '1', min_stock: '1', description: '', show_in_storefront: true });
      load();
    } catch (err: any) {
      toast(err.message);
    }
  };

  const uploadImage = async (productId: number, file: File) => {
    const fd = new FormData();
    fd.append('file', file);
    fd.append('is_primary', 'true');
    try {
      await api(`/products/${productId}/image`, { method: 'POST', body: fd });
      toast('تصویر محصول با موفقیت آپلود شد.');
      load();
    } catch (err: any) {
      toast(err.message);
    }
  };

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: '1.2rem' }}>
      <form className="card" onSubmit={createProduct}>
        <h3 className="card-title"><Plus size={18} /> ثبت محصول جدید</h3>
        <div className="form-grid">
          <div className="field"><label>نام محصول *</label><input className="input" required value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} /></div>
          <div className="field"><label>کد محصول (SKU) *</label><input className="input" dir="ltr" required value={form.sku} onChange={(e) => setForm({ ...form, sku: e.target.value })} /></div>
          <div className="field"><label>بارکد</label><input className="input" dir="ltr" value={form.barcode} onChange={(e) => setForm({ ...form, barcode: e.target.value })} /></div>
          <div className="field">
            <label>دسته‌بندی</label>
            <select className="select" value={form.category_id} onChange={(e) => setForm({ ...form, category_id: e.target.value })}>
              <option value="">انتخاب کنید...</option>
              {categories.map((c) => <option key={c.id} value={c.id}>{c.name}</option>)}
            </select>
          </div>
          <div className="field"><label>عیار</label><input className="input" value={form.purity} onChange={(e) => setForm({ ...form, purity: e.target.value })} /></div>
          <div className="field"><label>وزن (گرم)</label><input className="input" type="number" step="0.01" value={form.weight_gram} onChange={(e) => setForm({ ...form, weight_gram: e.target.value })} /></div>
          <div className="field"><label>قیمت خرید (تومان)</label><input className="input" type="number" value={form.purchase_price} onChange={(e) => setForm({ ...form, purchase_price: e.target.value })} /></div>
          <div className="field"><label>قیمت فروش (تومان)</label><input className="input" type="number" value={form.sale_price} onChange={(e) => setForm({ ...form, sale_price: e.target.value })} /></div>
          <div className="field"><label>موجودی اولیه</label><input className="input" type="number" step="0.1" value={form.initial_stock} onChange={(e) => setForm({ ...form, initial_stock: e.target.value })} /></div>
          <div className="field"><label>حداقل موجودی مجاز</label><input className="input" type="number" step="0.1" value={form.min_stock} onChange={(e) => setForm({ ...form, min_stock: e.target.value })} /></div>
        </div>
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginTop: '1rem', flexWrap: 'wrap', gap: '0.6rem' }}>
          <label style={{ display: 'flex', alignItems: 'center', gap: '0.4rem', fontSize: '0.85rem', color: 'var(--text-muted)' }}>
            <input type="checkbox" checked={form.show_in_storefront} onChange={(e) => setForm({ ...form, show_in_storefront: e.target.checked })} />
            نمایش خودکار در ویترین آنلاین
          </label>
          <button className="btn btn-gold" type="submit">ثبت محصول در انبار مرکزی</button>
        </div>
      </form>

      <div className="card">
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: '0.8rem', marginBottom: '1rem' }}>
          <h3 className="card-title" style={{ margin: 0 }}><Package size={18} /> لیست محصولات و موجودی ({products.length})</h3>
          <div style={{ display: 'flex', gap: '0.5rem' }}>
            <input className="input" placeholder="جستجو نام / کد / بارکد..." value={q} onChange={(e) => setQ(e.target.value)} />
            <button className="btn btn-gold btn-icon" onClick={load}><Search size={16} /></button>
          </div>
        </div>
        {products.length === 0 ? (
          <div className="empty-state">محصولی ثبت نشده است. از فرم بالا یا بخش ورود هوشمند Excel استفاده کنید.</div>
        ) : (
          <div className="table-wrap">
            <table className="table">
              <thead><tr><th>تصویر</th><th>نام محصول</th><th>کد / بارکد</th><th>وزن/عیار</th><th>قیمت فروش</th><th>موجودی</th><th>آپلود تصویر</th></tr></thead>
              <tbody>
                {products.map((p) => (
                  <tr key={p.id}>
                    <td><img src={p.image_url || '/assets/onyx_emblem.png'} alt={p.name} style={{ width: 42, height: 42, borderRadius: 8, objectFit: 'cover', border: '1px solid var(--border)' }} /></td>
                    <td><strong>{p.name}</strong><div style={{ fontSize: '0.75rem', color: 'var(--text-dim)' }}>{p.category_name}</div></td>
                    <td dir="ltr">{p.sku}<div style={{ fontSize: '0.73rem', color: 'var(--text-dim)' }}>{p.barcode || '-'}</div></td>
                    <td>{p.weight_gram}g · {p.purity}</td>
                    <td style={{ color: 'var(--light-gold)' }}>{fmtToman(p.sale_price)}</td>
                    <td><span className={`badge ${p.low_stock ? 'badge-danger' : 'badge-success'}`}>{p.total_stock}</span></td>
                    <td>
                      <label className="btn btn-ghost btn-sm" style={{ cursor: 'pointer' }}>
                        تصویر
                        <input type="file" accept="image/*" hidden onChange={(e) => e.target.files?.[0] && uploadImage(p.id, e.target.files[0])} />
                      </label>
                    </td>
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

/* ── 3. Smart Excel Import Wizard ─────────────────────────────────────────── */
export function ExcelImportView({ toast }: { toast: (m: string) => void }) {
  const [preview, setPreview] = useState<any>(null);
  const [rows, setRows] = useState<any[]>([]);
  const [uploading, setUploading] = useState(false);
  const [committing, setCommitting] = useState(false);
  const [commitResult, setCommitResult] = useState<any>(null);

  const handleUpload = async (file: File) => {
    setUploading(true);
    setCommitResult(null);
    const fd = new FormData();
    fd.append('file', file);
    try {
      const res = await api('/excel/upload', { method: 'POST', body: fd });
      setPreview(res);
      setRows(res.rows || []);
      toast(`فایل تحلیل شد: ${res.summary.total_rows} ردیف و ${res.summary.images_matched} تصویر متصل.`);
    } catch (err: any) {
      toast(err.message);
    } finally {
      setUploading(false);
    }
  };

  const commitImport = async () => {
    if (!preview) return;
    setCommitting(true);
    try {
      const res = await api(`/excel/jobs/${preview.job_id}/commit`, {
        method: 'POST',
        body: JSON.stringify({ rows }),
      });
      setCommitResult(res);
      setPreview(null);
      setRows([]);
      toast(`ورود گروهی تکمیل شد: ${res.created} جدید، ${res.updated} به‌روزرسانی.`);
    } catch (err: any) {
      toast(err.message);
    } finally {
      setCommitting(false);
    }
  };

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: '1.2rem' }}>
      <div className="card">
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: '1rem' }}>
          <div>
            <h3 className="card-title" style={{ marginBottom: '0.35rem' }}><UploadCloud size={20} /> ورود هوشمند موجودی و تصاویر از Excel</h3>
            <p style={{ margin: 0, fontSize: '0.86rem', color: 'var(--text-muted)' }}>
              پشتیبانی از XLSX و XLS، تشخیص خودکار ستون‌های فارسی، استخراج تصاویر داخل سلول‌ها و تصاویر شناور، تشخیص کالاهای تکراری و بررسی قبل از ثبت نهایی.
            </p>
          </div>
          <a href="/api/v1/excel/template" className="btn btn-ghost btn-sm" download>
            <Download size={16} /> دانلود قالب استاندارد اکسل
          </a>
        </div>

        <label
          style={{
            marginTop: '1.2rem',
            display: 'flex',
            flexDirection: 'column',
            alignItems: 'center',
            gap: '0.6rem',
            padding: '2.2rem 1rem',
            borderRadius: 12,
            border: '2px dashed var(--border-strong)',
            background: '#0e0d0a',
            cursor: 'pointer',
          }}
        >
          <UploadCloud size={36} color="var(--gold)" />
          <strong>{uploading ? 'در حال تحلیل ساختار فایل و استخراج تصاویر...' : 'برای انتخاب فایل Excel کلیک کنید (.xlsx / .xls)'}</strong>
          <span style={{ fontSize: '0.78rem', color: 'var(--text-dim)' }}>تصاویر نامشخص به‌صورت ایمن برای بررسی مدیر جدا می‌شوند و هرگز به کالای اشتباه متصل نمی‌گردند.</span>
          <input type="file" accept=".xlsx,.xls" hidden onChange={(e) => e.target.files?.[0] && handleUpload(e.target.files[0])} />
        </label>
      </div>

      {commitResult && (
        <div className="card" style={{ borderColor: 'var(--success)' }}>
          <h3 className="card-title" style={{ color: '#69e0a6' }}><CheckCircle2 size={20} /> گزارش عملیات ورود گروهی</h3>
          <div className="kpi-grid" style={{ marginBottom: 0 }}>
            <div className="kpi-card"><div className="kpi-label">محصول جدید</div><div className="kpi-value">{commitResult.created}</div></div>
            <div className="kpi-card"><div className="kpi-label">به‌روزرسانی شده</div><div className="kpi-value">{commitResult.updated}</div></div>
            <div className="kpi-card"><div className="kpi-label">تصویر متصل‌شده</div><div className="kpi-value">{commitResult.images_linked}</div></div>
            <div className="kpi-card"><div className="kpi-label">رد شده</div><div className="kpi-value">{commitResult.skipped}</div></div>
          </div>
        </div>
      )}

      {preview && (
        <div className="card">
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: '0.8rem', marginBottom: '1rem' }}>
            <div>
              <h3 className="card-title" style={{ margin: 0 }}>پیش‌نمایش فایل: {preview.filename}</h3>
              <div style={{ fontSize: '0.8rem', color: 'var(--text-muted)', marginTop: '0.25rem' }}>
                کل: {preview.summary.total_rows} | جدید: {preview.summary.new_products} | به‌روزرسانی: {preview.summary.updates} | تصویر متصل: {preview.summary.images_matched} | نیازمند بررسی: {preview.summary.needs_review}
              </div>
            </div>
            <button className="btn btn-gold" disabled={committing} onClick={commitImport}>
              {committing ? 'در حال ثبت...' : 'تأیید نهایی و ورود گروهی به انبار'}
            </button>
          </div>

          <div className="table-wrap">
            <table className="table">
              <thead><tr><th>ردیف</th><th>تصویر</th><th>نام محصول</th><th>کد کالا</th><th>قیمت فروش</th><th>موجودی</th><th>وضعیت / اقدام</th></tr></thead>
              <tbody>
                {rows.map((r, idx) => (
                  <tr key={r.row_number}>
                    <td>{r.row_number}</td>
                    <td>
                      {r.image_url ? (
                        <img src={r.image_url} alt={r.name} style={{ width: 42, height: 42, borderRadius: 6, objectFit: 'cover', border: '1px solid var(--gold)' }} />
                      ) : (
                        <span className="badge badge-warn">بدون تصویر</span>
                      )}
                    </td>
                    <td><input className="input" value={r.name} onChange={(e) => setRows((prev) => prev.map((x, i) => (i === idx ? { ...x, name: e.target.value } : x)))} /></td>
                    <td dir="ltr">{r.sku}</td>
                    <td><input className="input" type="number" style={{ width: 120 }} value={r.sale_price} onChange={(e) => setRows((prev) => prev.map((x, i) => (i === idx ? { ...x, sale_price: Number(e.target.value) } : x)))} /></td>
                    <td><input className="input" type="number" style={{ width: 80 }} value={r.stock} onChange={(e) => setRows((prev) => prev.map((x, i) => (i === idx ? { ...x, stock: Number(e.target.value) } : x)))} /></td>
                    <td>
                      <select className="select" value={r.action} onChange={(e) => setRows((prev) => prev.map((x, i) => (i === idx ? { ...x, action: e.target.value } : x)))}>
                        <option value="CREATE">افزودن جدید</option>
                        <option value="UPDATE">به‌روزرسانی</option>
                        <option value="SKIP">صرف‌نظر</option>
                      </select>
                      {r.warnings?.length > 0 && <div style={{ fontSize: '0.7rem', color: 'var(--warning)', marginTop: 2 }}>{r.warnings.join(' · ')}</div>}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>
      )}
    </div>
  );
}

/* ── 4. Smart Anti-Fraud Invoices ─────────────────────────────────────────── */
export function InvoicesView({ toast, onVerify }: { toast: (m: string) => void; onVerify: (code: string) => void }) {
  const [invoices, setInvoices] = useState<any[]>([]);
  const [products, setProducts] = useState<any[]>([]);
  const [customers, setCustomers] = useState<any[]>([]);
  const [barcodeInput, setBarcodeInput] = useState('');
  const [invoiceType, setInvoiceType] = useState('SALE');
  const [customerId, setCustomerId] = useState('');
  const [applyTax, setApplyTax] = useState(false);
  const [discount, setDiscount] = useState('0');
  const [paidAmount, setPaidAmount] = useState('');
  const [draftItems, setDraftItems] = useState<any[]>([]);
  const [qrModal, setQrModal] = useState<any>(null);

  const load = async () => {
    try {
      const [inv, prods, custs] = await Promise.all([
        api<any[]>('/invoices'),
        api<any[]>('/products'),
        api<any[]>('/customers'),
      ]);
      setInvoices(inv);
      setProducts(prods);
      setCustomers(custs);
    } catch (e: any) {
      toast(e.message);
    }
  };
  useEffect(() => { load(); /* eslint-disable-next-line */ }, []);

  const addByBarcode = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!barcodeInput.trim()) return;
    try {
      const p = await api<any>(`/products/barcode/${encodeURIComponent(barcodeInput.trim())}`);
      setDraftItems((prev) => [...prev, { product_id: p.id, product_name: p.name, sku: p.sku, quantity: 1, unit_price: p.sale_price }]);
      setBarcodeInput('');
    } catch (err: any) {
      toast(err.message);
    }
  };

  const subtotal = draftItems.reduce((s, i) => s + Number(i.quantity) * Number(i.unit_price), 0);
  const taxable = Math.max(0, subtotal - Number(discount || 0));
  const tax = applyTax ? Math.round(taxable * 0.09) : 0;
  const total = taxable + tax;

  const issueInvoice = async () => {
    if (!draftItems.length) return toast('حداقل یک کالا به فاکتور اضافه کنید.');
    try {
      const res = await api<any>('/invoices', {
        method: 'POST',
        body: JSON.stringify({
          invoice_type: invoiceType,
          customer_id: customerId ? Number(customerId) : null,
          discount_amount: Number(discount || 0),
          apply_tax: applyTax,
          paid_amount: paidAmount === '' ? total : Number(paidAmount),
          idempotency_key: `web-inv-${Date.now()}-${Math.random().toString(36).slice(2, 8)}`,
          items: draftItems.map((i) => ({ product_id: i.product_id, quantity: Number(i.quantity), unit_price: Number(i.unit_price) })),
        }),
      });
      toast(`فاکتور ${res.invoice_number} با امضای دیجیتال صادر شد.`);
      setDraftItems([]);
      setPaidAmount('');
      setDiscount('0');
      load();
    } catch (err: any) {
      toast(err.message);
    }
  };

  const openPdf = async (inv: any) => {
    try {
      const res = await fetch(`/api/v1/invoices/${inv.id}/pdf`, {
        headers: { Authorization: `Bearer ${getToken()}` },
      });
      if (!res.ok) throw new Error('خطا در تولید PDF فاکتور');
      const blob = await res.blob();
      window.open(URL.createObjectURL(blob), '_blank');
    } catch (err: any) {
      toast(err.message);
    }
  };

  const voidInv = async (inv: any) => {
    const reason = window.prompt(`دلیل رسمی ابطال فاکتور ${inv.invoice_number}:`);
    if (!reason || reason.trim().length < 3) return;
    try {
      await api(`/invoices/${inv.id}/void`, { method: 'POST', body: JSON.stringify({ reason }) });
      toast('فاکتور به‌صورت رسمی ابطال شد و موجودی بازگشت خورد.');
      load();
    } catch (err: any) {
      toast(err.message);
    }
  };

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: '1.2rem' }}>
      <div className="card">
        <h3 className="card-title"><FileText size={18} /> صدور فاکتور هوشمند و ضدجعل</h3>
        <div className="form-grid" style={{ marginBottom: '1rem' }}>
          <div className="field">
            <label>نوع سند</label>
            <select className="select" value={invoiceType} onChange={(e) => setInvoiceType(e.target.value)}>
              <option value="SALE">فاکتور فروش</option>
              <option value="PROFORMA">پیش‌فاکتور</option>
              <option value="PURCHASE">فاکتور خرید</option>
              <option value="RETURN">فاکتور مرجوعی</option>
            </select>
          </div>
          <div className="field">
            <label>مشتری</label>
            <select className="select" value={customerId} onChange={(e) => setCustomerId(e.target.value)}>
              <option value="">مشتری حضوری</option>
              {customers.map((c) => <option key={c.id} value={c.id}>{c.full_name} ({c.mobile})</option>)}
            </select>
          </div>
          <div className="field">
            <label>افزودن از لیست محصولات</label>
            <select
              className="select"
              value=""
              onChange={(e) => {
                const p = products.find((x) => String(x.id) === e.target.value);
                if (p) setDraftItems((prev) => [...prev, { product_id: p.id, product_name: p.name, sku: p.sku, quantity: 1, unit_price: p.sale_price }]);
              }}
            >
              <option value="">انتخاب محصول...</option>
              {products.map((p) => <option key={p.id} value={p.id}>{p.name} — {fmtToman(p.sale_price)}</option>)}
            </select>
          </div>
          <form className="field" onSubmit={addByBarcode}>
            <label>اسکن بارکد / کد کالا (Enter)</label>
            <input className="input" dir="ltr" placeholder="Barcode / SKU..." value={barcodeInput} onChange={(e) => setBarcodeInput(e.target.value)} />
          </form>
        </div>

        {draftItems.length > 0 && (
          <div className="table-wrap" style={{ marginBottom: '1rem' }}>
            <table className="table">
              <thead><tr><th>کالا</th><th>کد</th><th>تعداد</th><th>قیمت واحد</th><th>جمع</th><th></th></tr></thead>
              <tbody>
                {draftItems.map((it, idx) => (
                  <tr key={idx}>
                    <td>{it.product_name}</td>
                    <td dir="ltr">{it.sku}</td>
                    <td><input className="input" type="number" step="0.1" style={{ width: 80 }} value={it.quantity} onChange={(e) => setDraftItems((p) => p.map((x, i) => (i === idx ? { ...x, quantity: e.target.value } : x)))} /></td>
                    <td><input className="input" type="number" style={{ width: 140 }} value={it.unit_price} onChange={(e) => setDraftItems((p) => p.map((x, i) => (i === idx ? { ...x, unit_price: e.target.value } : x)))} /></td>
                    <td style={{ color: 'var(--light-gold)' }}>{fmtToman(Number(it.quantity) * Number(it.unit_price))}</td>
                    <td><button className="btn btn-danger btn-sm" onClick={() => setDraftItems((p) => p.filter((_, i) => i !== idx))}>حذف</button></td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}

        <div className="form-grid" style={{ alignItems: 'end' }}>
          <div className="field"><label>تخفیف (تومان)</label><input className="input" type="number" value={discount} onChange={(e) => setDiscount(e.target.value)} /></div>
          <div className="field"><label>مبلغ پرداخت‌شده (خالی = تسویه کامل)</label><input className="input" type="number" placeholder={String(total)} value={paidAmount} onChange={(e) => setPaidAmount(e.target.value)} /></div>
          <label style={{ display: 'flex', alignItems: 'center', gap: '0.4rem', fontSize: '0.86rem', color: 'var(--text-muted)' }}>
            <input type="checkbox" checked={applyTax} onChange={(e) => setApplyTax(e.target.checked)} /> اعمال مالیات بر ارزش افزوده (۹٪)
          </label>
          <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: '0.8rem' }}>
            <div>
              <div style={{ fontSize: '0.75rem', color: 'var(--text-dim)' }}>مبلغ نهایی</div>
              <div style={{ fontWeight: 800, color: 'var(--light-gold)', fontSize: '1.1rem' }}>{fmtToman(total)}</div>
            </div>
            <button className="btn btn-gold" onClick={issueInvoice}>صدور و امضای دیجیتال</button>
          </div>
        </div>
      </div>

      <div className="card">
        <h3 className="card-title">لیست فاکتورهای صادرشده ({invoices.length})</h3>
        {invoices.length === 0 ? (
          <div className="empty-state">هنوز فاکتوری صادر نشده است.</div>
        ) : (
          <div className="table-wrap">
            <table className="table">
              <thead><tr><th>شماره فاکتور</th><th>نوع / وضعیت</th><th>تاریخ شمسی</th><th>مشتری</th><th>مبلغ کل</th><th>کد اصالت</th><th>عملیات</th></tr></thead>
              <tbody>
                {invoices.map((inv) => (
                  <tr key={inv.id}>
                    <td dir="ltr"><strong>{inv.invoice_number}</strong></td>
                    <td>
                      <span className="badge badge-gold">{inv.invoice_type}</span>{' '}
                      <span className={`badge ${inv.status === 'VOIDED' ? 'badge-danger' : 'badge-success'}`}>{inv.status}</span>
                    </td>
                    <td>{inv.jalali_datetime}</td>
                    <td>{inv.customer_snapshot?.full_name || 'حضوری'}</td>
                    <td style={{ color: 'var(--light-gold)' }}>{fmtToman(inv.total_amount)}</td>
                    <td dir="ltr" style={{ fontSize: '0.78rem' }}>{inv.verification_code}</td>
                    <td>
                      <div style={{ display: 'flex', gap: '0.35rem' }}>
                        <button className="btn btn-ghost btn-sm" onClick={() => openPdf(inv)}><Printer size={14} /> PDF</button>
                        <button className="btn btn-ghost btn-sm" onClick={() => setQrModal(inv)}><QrCode size={14} /> QR</button>
                        <button className="btn btn-ghost btn-sm" onClick={() => onVerify(inv.verification_code)}>استعلام</button>
                        {inv.status !== 'VOIDED' && <button className="btn btn-danger btn-sm" onClick={() => voidInv(inv)}><Ban size={14} /></button>}
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>

      {qrModal && (
        <div className="modal-backdrop" onClick={() => setQrModal(null)}>
          <div className="modal-box" style={{ maxWidth: 420, textAlign: 'center' }} onClick={(e) => e.stopPropagation()}>
            <h3 style={{ color: 'var(--light-gold)', marginTop: 0 }}>QR Code اعتبارسنجی فاکتور</h3>
            <div dir="ltr" style={{ marginBottom: '0.8rem', fontSize: '0.88rem' }}>{qrModal.invoice_number}</div>
            <img src={`/api/v1/invoices/${qrModal.id}/qr`} alt="QR" style={{ width: 220, height: 220, borderRadius: 12, border: '2px solid var(--gold)' }} />
            <div dir="ltr" style={{ fontSize: '0.76rem', color: 'var(--text-muted)', margin: '0.8rem 0' }}>
              Code: {qrModal.verification_code}<br />
              SHA-256: {qrModal.payload_hash?.slice(0, 24)}...
            </div>
            <div style={{ display: 'flex', gap: '0.6rem', justifyContent: 'center' }}>
              <button className="btn btn-gold btn-sm" onClick={() => { onVerify(qrModal.verification_code); setQrModal(null); }}>استعلام زنده سمت سرور</button>
              <button className="btn btn-ghost btn-sm" onClick={() => setQrModal(null)}>بستن</button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
