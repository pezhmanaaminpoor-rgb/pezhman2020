import React, { useCallback, useEffect, useState } from 'react';
import { StorefrontPage } from './pages/shop/StorefrontPage';
import { VerifyInvoicePage } from './pages/verify/VerifyInvoicePage';
import { AdminShell } from './pages/admin/AdminShell';

type Route = { view: 'shop' | 'admin' | 'verify'; code?: string };

function parseLocation(): Route {
  const path = window.location.pathname;
  if (path.startsWith('/admin')) return { view: 'admin' };
  if (path.startsWith('/verify/')) return { view: 'verify', code: decodeURIComponent(path.replace('/verify/', '')) };
  if (path.startsWith('/verify')) return { view: 'verify', code: '' };
  return { view: 'shop' };
}

export function App() {
  const [route, setRoute] = useState<Route>(parseLocation);
  const [toastMsg, setToastMsg] = useState<string | null>(null);

  const navigate = useCallback((next: Route) => {
    const url = next.view === 'admin' ? '/admin' : next.view === 'verify' ? (next.code ? `/verify/${encodeURIComponent(next.code)}` : '/verify') : '/';
    window.history.pushState({}, '', url);
    setRoute(next);
  }, []);

  useEffect(() => {
    const onPop = () => setRoute(parseLocation());
    window.addEventListener('popstate', onPop);
    return () => window.removeEventListener('popstate', onPop);
  }, []);

  const toast = useCallback((msg: string) => {
    setToastMsg(msg);
    setTimeout(() => setToastMsg((cur) => (cur === msg ? null : cur)), 3800);
  }, []);

  return (
    <>
      {route.view === 'shop' && (
        <StorefrontPage
          onGoAdmin={() => navigate({ view: 'admin' })}
          onGoVerify={() => navigate({ view: 'verify', code: '' })}
          toast={toast}
        />
      )}
      {route.view === 'verify' && (
        <VerifyInvoicePage
          initialCode={route.code || ''}
          onBack={() => navigate({ view: 'shop' })}
        />
      )}
      {route.view === 'admin' && (
        <AdminShell
          onGoShop={() => navigate({ view: 'shop' })}
          onVerify={(code) => navigate({ view: 'verify', code })}
          toast={toast}
        />
      )}
      {toastMsg && <div className="toast">{toastMsg}</div>}
    </>
  );
}
export default App;
