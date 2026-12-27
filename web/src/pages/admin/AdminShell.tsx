import React, { useEffect, useState } from 'react';
import {
  LayoutDashboard, FileText, Package, UploadCloud, Calculator, Users,
  ShoppingBag, Shield, Database, LogOut, Store, Wifi, WifiOff,
} from 'lucide-react';
import { api, clearTokens, getDeviceUuid, getToken, setTokens } from '../../lib/api';
import { DashboardView, ExcelImportView, InventoryView, InvoicesView } from './AdminModules';
import { AccountingView, BackupsAboutView, CustomersView, OrdersView, SecurityDevicesView } from './AdminAccounting';

type Tab = 'dashboard' | 'invoices' | 'inventory' | 'excel' | 'accounting' | 'customers' | 'orders' | 'security' | 'backups';

export function AdminShell({
  onGoShop,
  onVerify,
  toast,
}: {
  onGoShop: () => void;
  onVerify: (code: string) => void;
  toast: (m: string) => void;
}) {
  const [user, setUser] = useState<any>(() => {
    try { return JSON.parse(localStorage.getItem('onyx_user') || 'null'); } catch { return null; }
  });
  const [loginForm, setLoginForm] = useState({ username: 'admin', password: '' });
  const [loginErr, setLoginErr] = useState('');
  const [tab, setTab] = useState<Tab>('dashboard');
  const [wsOnline, setWsOnline] = useState(false);

  useEffect(() => {
    if (!getToken()) { setUser(null); return; }
    api('/auth/me').then((u) => {
      setUser(u);
      localStorage.setItem('onyx_user', JSON.stringify(u));
    }).catch(() => {
      clearTokens();
      setUser(null);
    });
  }, []);

  useEffect(() => {
    if (!user) return;
    const proto = window.location.protocol === 'https:' ? 'wss' : 'ws';
    const wsUrl = `${proto}://${window.location.host}/api/v1/ws?device_uuid=${encodeURIComponent(getDeviceUuid())}`;
    let ws: WebSocket | null = null;
    try {
      ws = new WebSocket(wsUrl);
      ws.onopen = () => setWsOnline(true);
      ws.onclose = () => setWsOnline(false);
      ws.onerror = () => setWsOnline(false);
    } catch {
      setWsOnline(false);
    }
    return () => { ws?.close(); };
  }, [user]);

  const handleLogin = async (e: React.FormEvent) => {
    e.preventDefault();
    setLoginErr('');
    try {
      const res = await api<any>('/auth/login', {
        method: 'POST',
        body: JSON.stringify({
          username: loginForm.username,
          password: loginForm.password,
          device_uuid: getDeviceUuid(),
          device_name: 'پنل مدیریت وب ONYX',
          platform: 'web',
        }),
      }, false);
      setTokens(res.access_token, res.refresh_token);
      localStorage.setItem('onyx_user', JSON.stringify(res.user));
      setUser(res.user);
      toast(`خوش آمدید، ${res.user.full_name}`);
    } catch (err: any) {
      setLoginErr(err.message);
    }
  };

  const handleLogout = async () => {
    try { await api('/auth/logout', { method: 'POST' }); } catch { /* ignore */ }
    clearTokens();
    setUser(null);
  };

  if (!user) {
    return (
      <div style={{ minHeight: '100vh', display: 'flex', alignItems: 'center', justifyContent: 'center', padding: '1.5rem' }}>
        <form className="card" style={{ width: 'min(420px, 100%)', textAlign: 'center', padding: '2rem' }} onSubmit={handleLogin}>
          <img src="/assets/onyx_logo.jpg" alt="ONYX" style={{ width: 120, borderRadius: 16, border: '1px solid var(--border-strong)', marginBottom: '1rem' }} />
          <h1 style={{ margin: '0 0 0.3rem', color: 'var(--light-gold)', fontSize: '1.3rem' }}>ورود به پنل مدیریت ONYX</h1>
          <p style={{ margin: '0 0 1.4rem', color: 'var(--text-muted)', fontSize: '0.84rem' }}>سامانه حسابداری، انبارداری و فاکتور هوشمند</p>
          {loginErr && <div className="badge badge-danger" style={{ width: '100%', justifyContent: 'center', padding: '0.5rem', marginBottom: '0.9rem' }}>{loginErr}</div>}
          <div style={{ display: 'flex', flexDirection: 'column', gap: '0.85rem', textAlign: 'right' }}>
            <div className="field"><label>نام کاربری</label><input id="login-username" className="input" dir="ltr" required value={loginForm.username} onChange={(e) => setLoginForm({ ...loginForm, username: e.target.value })} /></div>
            <div className="field"><label>رمز عبور</label><input id="login-password" className="input" dir="ltr" type="password" required value={loginForm.password} onChange={(e) => setLoginForm({ ...loginForm, password: e.target.value })} /></div>
            <button id="btn-login-submit" className="btn btn-gold" type="submit" style={{ marginTop: '0.4rem' }}>ورود امن</button>
            <button className="btn btn-ghost btn-sm" type="button" onClick={onGoShop}>بازگشت به ویترین آنلاین</button>
          </div>
          <div style={{ marginTop: '1.3rem', fontSize: '0.75rem', color: 'var(--text-dim)' }}>Designed &amp; Developed by Pezhman Aminpour</div>
        </form>
      </div>
    );
  }

  const navItems: { id: Tab; label: string; icon: React.ReactNode }[] = [
    { id: 'dashboard', label: 'داشبورد مدیریت', icon: <LayoutDashboard size={18} /> },
    { id: 'invoices', label: 'فاکتور هوشمند و ضدجعل', icon: <FileText size={18} /> },
    { id: 'inventory', label: 'انبار و محصولات', icon: <Package size={18} /> },
    { id: 'excel', label: 'ورود هوشمند Excel', icon: <UploadCloud size={18} /> },
    { id: 'accounting', label: 'حسابداری و گزارش‌ها', icon: <Calculator size={18} /> },
    { id: 'customers', label: 'مشتریان و CRM', icon: <Users size={18} /> },
    { id: 'orders', label: 'سفارش‌های ویترین', icon: <ShoppingBag size={18} /> },
    { id: 'security', label: 'کاربران و دستگاه‌ها', icon: <Shield size={18} /> },
    { id: 'backups', label: 'پشتیبان و درباره ما', icon: <Database size={18} /> },
  ];

  const activeLabel = navItems.find((n) => n.id === tab)?.label;

  return (
    <div className="admin-shell">
      <aside className="sidebar">
        <div className="sidebar-header">
          <img src="/assets/onyx_emblem.png" alt="ONYX" />
          <div>
            <div className="brand-wordmark" style={{ fontSize: '1.05rem' }}>ONYX</div>
            <div className="brand-sub">OMID GOLD &amp; JEWELRY</div>
          </div>
        </div>
        <nav style={{ flex: 1 }}>
          {navItems.map((it) => (
            <button
              key={it.id}
              id={`tab-${it.id}`}
              className={`side-item ${tab === it.id ? 'active' : ''}`}
              onClick={() => setTab(it.id)}
            >
              {it.icon} <span>{it.label}</span>
            </button>
          ))}
        </nav>
        <div style={{ borderTop: '1px solid var(--border)', paddingTop: '0.8rem', display: 'flex', flexDirection: 'column', gap: '0.4rem' }}>
          <button className="side-item" onClick={onGoShop}><Store size={17} /> مشاهده ویترین آنلاین</button>
          <button className="side-item" onClick={handleLogout} style={{ color: '#f48787' }}><LogOut size={17} /> خروج ({user.full_name})</button>
          <div style={{ fontSize: '0.68rem', color: 'var(--text-dim)', textAlign: 'center', marginTop: '0.3rem' }}>
            Designed &amp; Developed by<br />Pezhman Aminpour
          </div>
        </div>
      </aside>

      <main className="admin-main">
        <div className="admin-topbar">
          <div>
            <h1 style={{ margin: 0, fontSize: '1.3rem', color: 'var(--light-gold)' }}>{activeLabel}</h1>
            <div style={{ fontSize: '0.78rem', color: 'var(--text-dim)', marginTop: '0.2rem' }}>
              {user.full_name} · نقش: {user.role_title}
            </div>
          </div>
          <span className={`badge ${wsOnline ? 'badge-success' : 'badge-warn'}`}>
            {wsOnline ? <Wifi size={13} /> : <WifiOff size={13} />}
            {wsOnline ? 'همگام‌سازی لحظه‌ای فعال' : 'اتصال REST فعال'}
          </span>
        </div>

        {tab === 'dashboard' && <DashboardView toast={toast} />}
        {tab === 'invoices' && <InvoicesView toast={toast} onVerify={onVerify} />}
        {tab === 'inventory' && <InventoryView toast={toast} />}
        {tab === 'excel' && <ExcelImportView toast={toast} />}
        {tab === 'accounting' && <AccountingView toast={toast} />}
        {tab === 'customers' && <CustomersView toast={toast} />}
        {tab === 'orders' && <OrdersView toast={toast} />}
        {tab === 'security' && <SecurityDevicesView toast={toast} />}
        {tab === 'backups' && <BackupsAboutView toast={toast} />}
      </main>
    </div>
  );
}
