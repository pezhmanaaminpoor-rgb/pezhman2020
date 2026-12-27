import React, { useEffect, useState } from 'react';
import { ShieldCheck, ShieldAlert, ArrowRight, Search, CheckCircle2, XCircle } from 'lucide-react';
import { api, fmtToman } from '../../lib/api';

interface VerifyResult {
  found: boolean;
  authentic: boolean;
  tampered?: boolean;
  invoice_number?: string;
  invoice_type?: string;
  status?: string;
  status_fa?: string;
  void_reason?: string;
  jalali_datetime?: string;
  total_amount?: number;
  paid_amount?: number;
  remaining_amount?: number;
  issuer_name?: string;
  customer_name?: string;
  version_no?: number;
  payload_hash?: string;
  hash_matches?: boolean;
  signature_valid?: boolean;
  key_id?: string;
  brand?: string;
  developer?: string;
  versions?: { version_no: number; action: string; reason: string; payload_hash: string; created_at: string }[];
}

export function VerifyInvoicePage({ initialCode = '', onBack }: { initialCode?: string; onBack: () => void }) {
  const [code, setCode] = useState(initialCode);
  const [result, setResult] = useState<VerifyResult | null>(null);
  const [loading, setLoading] = useState(false);

  const runVerify = async (target: string) => {
    const clean = target.trim();
    if (!clean) return;
    setLoading(true);
    try {
      const res = await api<VerifyResult>(`/verify/${encodeURIComponent(clean)}`, {}, false);
      setResult(res);
    } catch {
      setResult({ found: false, authentic: false, status_fa: 'خطا در ارتباط با سرور استعلام اصالت.' });
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    if (initialCode) runVerify(initialCode);
  }, [initialCode]);

  return (
    <div style={{ minHeight: '100vh', display: 'flex', flexDirection: 'column' }}>
      <header className="top-nav">
        <div className="nav-brand" onClick={onBack}>
          <img src="/assets/onyx_emblem.png" alt="ONYX" />
          <div>
            <div className="brand-wordmark">ONYX</div>
            <div className="brand-sub">ANTI-FRAUD VERIFICATION</div>
          </div>
        </div>
        <button className="btn btn-ghost btn-sm" onClick={onBack}>
          <ArrowRight size={16} /> بازگشت به ویترین
        </button>
      </header>

      <main style={{ maxWidth: 760, width: '100%', margin: '2.5rem auto', padding: '0 1.2rem', flex: 1 }}>
        <div className="card" style={{ textAlign: 'center', padding: '2rem' }}>
          <ShieldCheck size={42} color="var(--gold)" style={{ marginBottom: '0.6rem' }} />
          <h1 style={{ margin: '0 0 0.5rem', color: 'var(--light-gold)', fontSize: '1.55rem' }}>
            سامانه استعلام اصالت فاکتور ONYX
          </h1>
          <p style={{ color: 'var(--text-muted)', fontSize: '0.92rem', marginBottom: '1.4rem' }}>
            اعتبارسنجی فاکتور مستقیماً در سمت سرور با بررسی هش رمزنگاری‌شده (SHA-256) و امضای دیجیتال (Ed25519) انجام می‌شود.
          </p>
          <form
            onSubmit={(e) => {
              e.preventDefault();
              runVerify(code);
            }}
            style={{ display: 'flex', gap: '0.6rem', maxWidth: 500, margin: '0 auto' }}
          >
            <input
              id="input-verify-code"
              className="input"
              dir="ltr"
              placeholder="مثال: ONX-A1B2C3D4E5F6G7H8"
              value={code}
              onChange={(e) => setCode(e.target.value)}
            />
            <button id="btn-verify-submit" className="btn btn-gold" type="submit" disabled={loading}>
              <Search size={16} /> {loading ? 'بررسی...' : 'استعلام'}
            </button>
          </form>
        </div>

        {result && (
          <div className="card" style={{ marginTop: '1.4rem' }}>
            {!result.found ? (
              <div style={{ textAlign: 'center', padding: '1.5rem' }}>
                <XCircle size={44} color="var(--danger)" />
                <h3 style={{ color: '#f48787' }}>{result.status_fa}</h3>
              </div>
            ) : (
              <div>
                <div
                  style={{
                    display: 'flex',
                    alignItems: 'center',
                    gap: '0.75rem',
                    padding: '1rem',
                    borderRadius: 10,
                    marginBottom: '1.2rem',
                    background: result.authentic ? 'rgba(56,184,124,0.12)' : 'rgba(224,82,82,0.14)',
                    border: `1px solid ${result.authentic ? 'rgba(56,184,124,0.4)' : 'rgba(224,82,82,0.45)'}`,
                  }}
                >
                  {result.authentic ? (
                    <CheckCircle2 size={32} color="var(--success)" />
                  ) : (
                    <ShieldAlert size={32} color="var(--danger)" />
                  )}
                  <div>
                    <div style={{ fontWeight: 700, fontSize: '1.05rem', color: result.authentic ? '#69e0a6' : '#f48787' }}>
                      {result.authentic ? 'اصالت فاکتور و امضای دیجیتال تأیید شد' : 'هشدار! عدم تطابق امضای دیجیتال یا دستکاری در فاکتور'}
                    </div>
                    <div style={{ fontSize: '0.84rem', color: 'var(--text-muted)' }}>
                      وضعیت رسمی سند: <strong>{result.status_fa}</strong>
                      {result.void_reason ? ` — دلیل ابطال: ${result.void_reason}` : ''}
                    </div>
                  </div>
                </div>

                <div className="form-grid" style={{ marginBottom: '1.2rem' }}>
                  <div><span style={{ color: 'var(--text-dim)', fontSize: '0.8rem' }}>شماره فاکتور</span><div dir="ltr" style={{ fontWeight: 700 }}>{result.invoice_number}</div></div>
                  <div><span style={{ color: 'var(--text-dim)', fontSize: '0.8rem' }}>تاریخ صدور (شمسی)</span><div>{result.jalali_datetime}</div></div>
                  <div><span style={{ color: 'var(--text-dim)', fontSize: '0.8rem' }}>مبلغ کل</span><div style={{ color: 'var(--light-gold)', fontWeight: 700 }}>{fmtToman(result.total_amount)}</div></div>
                  <div><span style={{ color: 'var(--text-dim)', fontSize: '0.8rem' }}>مشتری</span><div>{result.customer_name}</div></div>
                  <div><span style={{ color: 'var(--text-dim)', fontSize: '0.8rem' }}>صادرکننده</span><div>{result.issuer_name}</div></div>
                  <div><span style={{ color: 'var(--text-dim)', fontSize: '0.8rem' }}>نسخه ثبت‌شده</span><div>نسخه {result.version_no}</div></div>
                </div>

                <div style={{ background: '#0c0c0c', padding: '0.9rem', borderRadius: 8, border: '1px solid var(--border)', fontSize: '0.78rem', direction: 'ltr', color: 'var(--text-muted)', wordBreak: 'break-all' }}>
                  <div>SHA-256: {result.payload_hash} ({result.hash_matches ? 'OK' : 'MISMATCH'})</div>
                  <div>Ed25519 Signature: {result.signature_valid ? 'VALID' : 'INVALID'} | KeyID: {result.key_id}</div>
                </div>

                {result.versions && result.versions.length > 0 && (
                  <div style={{ marginTop: '1.2rem' }}>
                    <h4 style={{ color: 'var(--light-gold)', marginBottom: '0.5rem' }}>تاریخچه نسخه‌ها و امضاهای فاکتور</h4>
                    <div className="table-wrap">
                      <table className="table">
                        <thead><tr><th>نسخه</th><th>عملیات</th><th>دلیل</th><th>اثر انگشت هش</th></tr></thead>
                        <tbody>
                          {result.versions.map((v) => (
                            <tr key={v.version_no}>
                              <td>v{v.version_no}</td>
                              <td><span className="badge badge-gold">{v.action}</span></td>
                              <td>{v.reason || '-'}</td>
                              <td dir="ltr">{v.payload_hash}</td>
                            </tr>
                          ))}
                        </tbody>
                      </table>
                    </div>
                  </div>
                )}
              </div>
            )}
          </div>
        )}
      </main>

      <footer className="footer">
        <div>ONYX - OMID GOLD &amp; JEWELRY · Designed &amp; Developed by Pezhman Aminpour</div>
      </footer>
    </div>
  );
}
