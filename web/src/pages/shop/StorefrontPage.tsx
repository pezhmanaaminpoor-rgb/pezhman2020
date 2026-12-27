import React, { useEffect, useState } from 'react';
import { ShoppingBag, Search, ShieldCheck, Share2, Sparkles, X, Plus, Minus, CheckCircle2, Trash2 } from 'lucide-react';
import { api, fmtToman } from '../../lib/api';

interface Product {
  id: number;
  sku: string;
  name: string;
  category_id: number | null;
  category_name: string;
  brand_name: string;
  purity: string;
  weight_gram: number;
  sale_price: number;
  discount_percent: number;
  final_price: number;
  special_offer: boolean;
  in_stock: boolean;
  stock_qty: number;
  description: string;
  image_url: string | null;
  images: { url: string; is_primary: boolean }[];
}

interface CartItem {
  product: Product;
  quantity: number;
}

export function StorefrontPage({
  onGoAdmin,
  onGoVerify,
  toast,
}: {
  onGoAdmin: () => void;
  onGoVerify: () => void;
  toast: (m: string) => void;
}) {
  const [products, setProducts] = useState<Product[]>([]);
  const [categories, setCategories] = useState<{ id: number; name: string }[]>([]);
  const [activeCat, setActiveCat] = useState<number | null>(null);
  const [search, setSearch] = useState('');
  const [specialOnly, setSpecialOnly] = useState(false);
  const [loading, setLoading] = useState(true);
  const [selected, setSelected] = useState<Product | null>(null);
  const [cart, setCart] = useState<CartItem[]>([]);
  const [cartOpen, setCartOpen] = useState(false);
  const [orderForm, setOrderForm] = useState({ customer_name: '', customer_phone: '', customer_address: '', note: '' });
  const [orderSuccess, setOrderSuccess] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);

  const loadCatalog = async () => {
    setLoading(true);
    try {
      const qs = new URLSearchParams();
      if (search.trim()) qs.set('q', search.trim());
      if (activeCat) qs.set('category_id', String(activeCat));
      if (specialOnly) qs.set('special_only', 'true');
      const [prods, cats] = await Promise.all([
        api<Product[]>(`/storefront/products?${qs.toString()}`, {}, false),
        api<{ id: number; name: string }[]>('/storefront/categories', {}, false),
      ]);
      setProducts(prods);
      setCategories(cats);
    } catch (e: any) {
      toast(e.message);
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    loadCatalog();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [activeCat, specialOnly]);

  const addToCart = (product: Product) => {
    setCart((prev) => {
      const found = prev.find((i) => i.product.id === product.id);
      if (found) return prev.map((i) => (i.product.id === product.id ? { ...i, quantity: i.quantity + 1 } : i));
      return [...prev, { product, quantity: 1 }];
    });
    toast(`${product.name} به سبد خرید اضافه شد.`);
  };

  const cartTotal = cart.reduce((s, i) => s + i.product.final_price * i.quantity, 0);

  const submitOrder = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!cart.length) return;
    setSubmitting(true);
    try {
      const res = await api<{ order_number: string }>('/storefront/orders', {
        method: 'POST',
        body: JSON.stringify({
          ...orderForm,
          items: cart.map((i) => ({ product_id: i.product.id, quantity: i.quantity })),
        }),
      }, false);
      setOrderSuccess(res.order_number);
      setCart([]);
      setOrderForm({ customer_name: '', customer_phone: '', customer_address: '', note: '' });
      toast('سفارش شما با موفقیت ثبت شد.');
    } catch (err: any) {
      toast(err.message);
    } finally {
      setSubmitting(false);
    }
  };

  const shareProduct = (p: Product) => {
    const text = `${p.name} (${p.purity}) — ${fmtToman(p.final_price)} | گالری طلا و جواهرات ONYX`;
    if (navigator.share) {
      navigator.share({ title: p.name, text }).catch(() => {});
    } else if (navigator.clipboard) {
      navigator.clipboard.writeText(text).then(() => toast('مشخصات محصول کپی شد.'));
    }
  };

  return (
    <div>
      <header className="top-nav">
        <div className="nav-brand" onClick={() => window.scrollTo({ top: 0, behavior: 'smooth' })}>
          <img src="/assets/onyx_emblem.png" alt="ONYX Logo" />
          <div>
            <div className="brand-wordmark" style={{ fontSize: '1.15rem' }}>ONYX</div>
            <div className="brand-sub">OMID GOLD &amp; JEWELRY</div>
          </div>
        </div>
        <div className="nav-links">
          <button id="btn-nav-verify" className="btn btn-ghost btn-sm" onClick={onGoVerify}>
            <ShieldCheck size={16} /> استعلام فاکتور
          </button>
          <button id="btn-nav-cart" className="btn btn-ghost btn-sm" onClick={() => setCartOpen(true)}>
            <ShoppingBag size={16} /> سبد ({cart.reduce((a, b) => a + b.quantity, 0)})
          </button>
          <button id="btn-nav-admin" className="btn btn-gold btn-sm" onClick={onGoAdmin}>
            ورود به پنل مدیریت
          </button>
        </div>
      </header>

      <section className="hero">
        <div>
          <span className="badge badge-gold">
            <Sparkles size={13} /> کلکسیون رسمی طلا و جواهرات
          </span>
          <h1>اصالت در طراحی، درخشش در هر جزئیات</h1>
          <p>
            ویترین آنلاین گالری <strong style={{ color: 'var(--light-gold)' }}>ONYX - OMID GOLD &amp; JEWELRY</strong>
            {' '}مستقیماً به سیستم حسابداری و موجودی انبار مرکزی متصل است؛ تمام قیمت‌ها، موجودی و سفارش‌ها به‌صورت لحظه‌ای همگام‌سازی می‌شوند.
          </p>
          <div style={{ display: 'flex', gap: '0.8rem', flexWrap: 'wrap', marginTop: '1.5rem' }}>
            <a href="#catalog" className="btn btn-gold">مشاهده محصولات</a>
            <button className="btn btn-ghost" onClick={onGoVerify}>
              <ShieldCheck size={16} /> بررسی اصالت فاکتور
            </button>
          </div>
        </div>
        <div className="hero-logo-box">
          <img src="/assets/onyx_logo.jpg" alt="ONYX - Omid Gold & Jewelry" />
        </div>
      </section>

      <section id="catalog" className="catalog-section">
        <div className="card" style={{ marginBottom: '1.4rem', display: 'flex', gap: '0.8rem', flexWrap: 'wrap', alignItems: 'center', justifyContent: 'space-between' }}>
          <div style={{ display: 'flex', gap: '0.45rem', flexWrap: 'wrap', alignItems: 'center' }}>
            <button className={`btn btn-sm ${activeCat === null ? 'btn-gold' : 'btn-ghost'}`} onClick={() => setActiveCat(null)}>
              همه دسته‌ها
            </button>
            {categories.map((c) => (
              <button
                key={c.id}
                className={`btn btn-sm ${activeCat === c.id ? 'btn-gold' : 'btn-ghost'}`}
                onClick={() => setActiveCat(c.id)}
              >
                {c.name}
              </button>
            ))}
            <button
              className={`btn btn-sm ${specialOnly ? 'btn-gold' : 'btn-ghost'}`}
              onClick={() => setSpecialOnly((v) => !v)}
            >
              پیشنهاد ویژه
            </button>
          </div>
          <form
            onSubmit={(e) => {
              e.preventDefault();
              loadCatalog();
            }}
            style={{ display: 'flex', gap: '0.5rem', minWidth: '250px' }}
          >
            <input
              id="input-shop-search"
              className="input"
              placeholder="جست‌وجو نام یا کد محصول..."
              value={search}
              onChange={(e) => setSearch(e.target.value)}
            />
            <button className="btn btn-gold btn-icon" type="submit" aria-label="جستجو">
              <Search size={18} />
            </button>
          </form>
        </div>

        {loading ? (
          <div className="empty-state">در حال بارگذاری ویترین محصولات...</div>
        ) : products.length === 0 ? (
          <div className="empty-state">
            <img src="/assets/onyx_emblem.png" alt="ONYX" style={{ width: 64, height: 64, borderRadius: 12, opacity: 0.7, marginBottom: '0.8rem' }} />
            <h3 style={{ color: 'var(--light-gold)', margin: '0.2rem 0 0.5rem' }}>هنوز محصولی در ویترین ثبت نشده است</h3>
            <p style={{ margin: '0 0 1.2rem' }}>محصولات ثبت‌شده یا واردشده از Excel در پنل مدیریت به‌صورت خودکار در اینجا نمایش داده می‌شوند.</p>
            <button className="btn btn-gold btn-sm" onClick={onGoAdmin}>افزودن محصول یا ورود اکسل</button>
          </div>
        ) : (
          <div className="product-grid">
            {products.map((p) => (
              <article key={p.id} className="product-card">
                <img
                  className="product-img"
                  src={p.image_url || '/assets/onyx_logo.jpg'}
                  alt={p.name}
                  style={{ cursor: 'pointer' }}
                  onClick={() => setSelected(p)}
                />
                <div className="product-body">
                  <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: '0.4rem' }}>
                    <span className="badge badge-gold">{p.category_name || p.purity}</span>
                    <span className={`badge ${p.in_stock ? 'badge-success' : 'badge-danger'}`}>
                      {p.in_stock ? 'موجود' : 'ناموجود'}
                    </span>
                  </div>
                  <h3 style={{ margin: '0.3rem 0', fontSize: '0.98rem', cursor: 'pointer' }} onClick={() => setSelected(p)}>
                    {p.name}
                  </h3>
                  <div style={{ fontSize: '0.78rem', color: 'var(--text-dim)' }}>
                    کد: {p.sku} · عیار: {p.purity} · وزن: {p.weight_gram} گرم
                  </div>
                  <div style={{ marginTop: 'auto', paddingTop: '0.7rem', display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: '0.4rem' }}>
                    <div>
                      {p.discount_percent > 0 && (
                        <div style={{ fontSize: '0.75rem', color: 'var(--text-dim)', textDecoration: 'line-through' }}>
                          {fmtToman(p.sale_price)}
                        </div>
                      )}
                      <div className="product-price">{fmtToman(p.final_price)}</div>
                    </div>
                    <button
                      className="btn btn-gold btn-sm"
                      disabled={!p.in_stock}
                      onClick={() => addToCart(p)}
                    >
                      افزودن
                    </button>
                  </div>
                </div>
              </article>
            ))}
          </div>
        )}
      </section>

      {selected && (
        <div className="modal-backdrop" onClick={() => setSelected(null)}>
          <div className="modal-box" onClick={(e) => e.stopPropagation()}>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '1rem' }}>
              <h2 style={{ margin: 0, color: 'var(--light-gold)' }}>{selected.name}</h2>
              <button className="btn btn-ghost btn-icon" onClick={() => setSelected(null)}><X size={18} /></button>
            </div>
            <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(240px, 1fr))', gap: '1.2rem' }}>
              <img
                src={selected.image_url || '/assets/onyx_logo.jpg'}
                alt={selected.name}
                style={{ width: '100%', borderRadius: 12, border: '1px solid var(--border)', aspectRatio: '1/1', objectFit: 'cover' }}
              />
              <div style={{ display: 'flex', flexDirection: 'column', gap: '0.7rem' }}>
                <div className="badge badge-gold" style={{ alignSelf: 'flex-start' }}>{selected.brand_name} · {selected.category_name}</div>
                <div style={{ fontSize: '0.9rem', color: 'var(--text-muted)' }}>کد اختصاصی: {selected.sku}</div>
                <div style={{ fontSize: '0.9rem', color: 'var(--text-muted)' }}>عیار: {selected.purity} · وزن: {selected.weight_gram} گرم</div>
                <div style={{ fontSize: '0.9rem', color: 'var(--text-muted)' }}>وضعیت موجودی: {selected.in_stock ? `${selected.stock_qty} عدد موجود` : 'ناموجود'}</div>
                {selected.description && <p style={{ fontSize: '0.9rem', color: 'var(--text-muted)', lineHeight: 1.7 }}>{selected.description}</p>}
                <div className="product-price" style={{ fontSize: '1.35rem', marginTop: 'auto' }}>{fmtToman(selected.final_price)}</div>
                <div style={{ display: 'flex', gap: '0.6rem' }}>
                  <button className="btn btn-gold" style={{ flex: 1 }} disabled={!selected.in_stock} onClick={() => { addToCart(selected); setSelected(null); }}>
                    افزودن به سبد خرید
                  </button>
                  <button className="btn btn-ghost" onClick={() => shareProduct(selected)}>
                    <Share2 size={16} /> اشتراک
                  </button>
                </div>
              </div>
            </div>
          </div>
        </div>
      )}

      {cartOpen && (
        <div className="modal-backdrop" onClick={() => setCartOpen(false)}>
          <div className="modal-box" onClick={(e) => e.stopPropagation()}>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '1rem' }}>
              <h2 style={{ margin: 0, color: 'var(--light-gold)' }}>سبد خرید و ثبت سفارش آنلاین</h2>
              <button className="btn btn-ghost btn-icon" onClick={() => setCartOpen(false)}><X size={18} /></button>
            </div>
            {orderSuccess ? (
              <div className="empty-state">
                <CheckCircle2 size={46} color="var(--success)" style={{ marginBottom: '0.6rem' }} />
                <h3 style={{ color: 'var(--light-gold)' }}>سفارش شما با موفقیت ثبت شد</h3>
                <p>شماره پیگیری سفارش: <strong dir="ltr">{orderSuccess}</strong></p>
                <button className="btn btn-gold btn-sm" onClick={() => { setOrderSuccess(null); setCartOpen(false); }}>بستن</button>
              </div>
            ) : cart.length === 0 ? (
              <div className="empty-state">سبد خرید شما خالی است.</div>
            ) : (
              <>
                <div className="table-wrap" style={{ marginBottom: '1rem' }}>
                  <table className="table">
                    <thead><tr><th>محصول</th><th>تعداد</th><th>قیمت</th><th></th></tr></thead>
                    <tbody>
                      {cart.map((ci) => (
                        <tr key={ci.product.id}>
                          <td>{ci.product.name}</td>
                          <td>
                            <div style={{ display: 'flex', alignItems: 'center', gap: '0.35rem' }}>
                              <button className="btn btn-ghost btn-icon" onClick={() => setCart((p) => p.map((x) => x.product.id === ci.product.id ? { ...x, quantity: Math.max(1, x.quantity - 1) } : x))}><Minus size={14} /></button>
                              <span>{ci.quantity}</span>
                              <button className="btn btn-ghost btn-icon" onClick={() => setCart((p) => p.map((x) => x.product.id === ci.product.id ? { ...x, quantity: x.quantity + 1 } : x))}><Plus size={14} /></button>
                            </div>
                          </td>
                          <td>{fmtToman(ci.product.final_price * ci.quantity)}</td>
                          <td><button className="btn btn-danger btn-icon" onClick={() => setCart((p) => p.filter((x) => x.product.id !== ci.product.id))}><Trash2 size={14} /></button></td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
                <div style={{ textAlign: 'left', marginBottom: '1rem', fontWeight: 700, color: 'var(--light-gold)' }}>
                  جمع کل: {fmtToman(cartTotal)}
                </div>
                <form onSubmit={submitOrder} style={{ display: 'flex', flexDirection: 'column', gap: '0.8rem' }}>
                  <div className="form-grid">
                    <div className="field">
                      <label>نام و نام خانوادگی *</label>
                      <input className="input" required value={orderForm.customer_name} onChange={(e) => setOrderForm({ ...orderForm, customer_name: e.target.value })} />
                    </div>
                    <div className="field">
                      <label>شماره تماس *</label>
                      <input className="input" required dir="ltr" value={orderForm.customer_phone} onChange={(e) => setOrderForm({ ...orderForm, customer_phone: e.target.value })} />
                    </div>
                  </div>
                  <div className="field">
                    <label>آدرس تحویل</label>
                    <input className="input" value={orderForm.customer_address} onChange={(e) => setOrderForm({ ...orderForm, customer_address: e.target.value })} />
                  </div>
                  <button className="btn btn-gold" type="submit" disabled={submitting}>
                    {submitting ? 'در حال ثبت...' : 'ثبت نهایی سفارش آنلاین'}
                  </button>
                </form>
              </>
            )}
          </div>
        </div>
      )}

      <footer className="footer">
        <div className="brand-wordmark" style={{ marginBottom: '0.3rem' }}>ONYX — OMID GOLD &amp; JEWELRY</div>
        <div>Designed &amp; Developed by Pezhman Aminpour · Version 1.0.0</div>
      </footer>
    </div>
  );
}
