import io
from pathlib import Path
from typing import Optional

import arabic_reshaper
from bidi.algorithm import get_display
from reportlab.lib import colors
from reportlab.lib.pagesizes import A4
from reportlab.lib.units import mm
from reportlab.lib.utils import ImageReader
from reportlab.pdfbase import pdfmetrics
from reportlab.pdfbase.ttfonts import TTFont
from reportlab.pdfgen import canvas

from app.core.config import settings
from app.models.entities import Invoice, StoreSetting
from app.services.invoice_service import generate_invoice_qr_png

_FONT_READY = False
FONT_REG = "OnyxSans"
FONT_BOLD = "OnyxSansBold"


def _ensure_fonts() -> None:
    global _FONT_READY
    if _FONT_READY:
        return
    candidates_reg = [
        settings.ASSETS_DIR / "Vazirmatn-Regular.ttf",
        Path("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"),
        Path("/usr/share/fonts/truetype/noto/NotoSansArabic-Regular.ttf"),
        Path("C:/Windows/Fonts/tahoma.ttf"),
        Path("C:/Windows/Fonts/arial.ttf"),
    ]
    candidates_bold = [
        settings.ASSETS_DIR / "Vazirmatn-Bold.ttf",
        Path("/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"),
        Path("/usr/share/fonts/truetype/noto/NotoSansArabic-Bold.ttf"),
        Path("C:/Windows/Fonts/tahomabd.ttf"),
        Path("C:/Windows/Fonts/arialbd.ttf"),
    ]
    reg_path = next((p for p in candidates_reg if p.exists()), None)
    bold_path = next((p for p in candidates_bold if p.exists()), reg_path)
    if reg_path:
        pdfmetrics.registerFont(TTFont(FONT_REG, str(reg_path)))
        pdfmetrics.registerFont(TTFont(FONT_BOLD, str(bold_path)))
        _FONT_READY = True


def _fa(text: str) -> str:
    if not text:
        return ""
    reshaped = arabic_reshaper.reshape(str(text))
    return get_display(reshaped)


def _fmt_toman(val: int) -> str:
    return f"{int(val):,}"


def render_invoice_pdf(inv: Invoice, store: Optional[StoreSetting] = None, base_url: Optional[str] = None) -> bytes:
    """Renders a luxury black & gold ONYX branded RTL Persian goldsmith invoice PDF with QR & digital signature."""
    _ensure_fonts()
    buf = io.BytesIO()
    w, h = A4
    c = canvas.Canvas(buf, pagesize=A4)

    bg_black = colors.HexColor("#080808")
    surface = colors.HexColor("#151515")
    gold = colors.HexColor("#D4AF52")
    light_gold = colors.HexColor("#F5D98A")
    dark_gold = colors.HexColor("#967126")
    white = colors.HexColor("#FFFFFF")
    muted = colors.HexColor("#B8B8B8")
    danger = colors.HexColor("#E05252")

    # Background & outer gold frame
    c.setFillColor(bg_black)
    c.rect(0, 0, w, h, stroke=0, fill=1)
    c.setStrokeColor(dark_gold)
    c.setLineWidth(1.2)
    c.rect(10 * mm, 10 * mm, w - 20 * mm, h - 20 * mm, stroke=1, fill=0)
    c.setStrokeColor(gold)
    c.setLineWidth(0.5)
    c.rect(12 * mm, 12 * mm, w - 24 * mm, h - 24 * mm, stroke=1, fill=0)

    # Header band
    header_y = h - 46 * mm
    c.setFillColor(surface)
    c.roundRect(16 * mm, header_y, w - 32 * mm, 30 * mm, 3 * mm, stroke=0, fill=1)

    logo_path = settings.ASSETS_DIR / "onyx_emblem.png"
    if logo_path.exists():
        try:
            c.drawImage(ImageReader(str(logo_path)), w - 44 * mm, header_y + 3 * mm, width=24 * mm, height=24 * mm, mask="auto")
        except Exception:
            pass

    c.setFillColor(light_gold)
    c.setFont(FONT_BOLD, 16)
    c.drawRightString(w - 48 * mm, header_y + 18 * mm, store.store_name if store else "ONYX")
    c.setFillColor(gold)
    c.setFont(FONT_REG, 8)
    c.drawRightString(w - 48 * mm, header_y + 12 * mm, store.subtitle if store else "OMID GOLD & JEWELRY")
    if store and (store.phone or store.address):
        c.setFillColor(muted)
        c.setFont(FONT_REG, 7.5)
        c.drawRightString(w - 48 * mm, header_y + 6 * mm, _fa(f"تلفن: {store.phone or '-'}"))

    type_labels = {
        "SALE": "فاکتور فروش رسمی طلا و جواهرات",
        "PROFORMA": "پیش‌فاکتور فروش",
        "PURCHASE": "فاکتور خرید طلا",
        "RETURN": "فاکتور مرجوعی",
    }
    c.setFillColor(light_gold)
    c.setFont(FONT_BOLD, 11)
    c.drawString(20 * mm, header_y + 20 * mm, _fa(type_labels.get(inv.invoice_type, "فاکتور")))
    c.setFillColor(white)
    c.setFont(FONT_REG, 8.2)
    c.drawString(20 * mm, header_y + 14 * mm, f"No: {inv.invoice_number}")
    c.setFillColor(muted)
    c.drawString(20 * mm, header_y + 8.5 * mm, _fa(f"تاریخ شمسی: {inv.jalali_datetime}"))
    if inv.gold_rate_18k > 0:
        c.setFillColor(gold)
        c.drawString(20 * mm, header_y + 3.5 * mm, _fa(f"نرخ طلای ۱۸ عیار: {_fmt_toman(inv.gold_rate_18k)} تومان"))

    if inv.status == "VOIDED":
        c.saveState()
        c.setFillColor(danger)
        c.setFont(FONT_BOLD, 34)
        c.translate(w / 2, h / 2)
        c.rotate(30)
        c.drawCentredString(0, 0, _fa("ابطال شده"))
        c.restoreState()

    # Customer & Issuer box
    info_y = header_y - 23 * mm
    c.setFillColor(surface)
    c.roundRect(16 * mm, info_y, w - 32 * mm, 19 * mm, 2 * mm, stroke=1, fill=1)
    cust = inv.customer_snapshot or {}
    c.setFillColor(gold)
    c.setFont(FONT_BOLD, 8.5)
    c.drawRightString(w - 20 * mm, info_y + 12.5 * mm, _fa(f"مشتری: {cust.get('full_name') or 'مشتری حضوری'}"))
    c.setFillColor(muted)
    c.setFont(FONT_REG, 7.8)
    c.drawRightString(w - 20 * mm, info_y + 5.5 * mm, _fa(f"تلفن: {cust.get('mobile') or '-'}  |  کد ملی: {cust.get('national_id') or '-'}"))
    c.setFillColor(white)
    c.drawString(20 * mm, info_y + 12.5 * mm, _fa(f"صادرکننده: {inv.issuer_name}"))
    c.setFillColor(muted)
    c.drawString(20 * mm, info_y + 5.5 * mm, f"Verify: {inv.verification_code}")

    # Items Table Header
    tbl_y = info_y - 11 * mm
    c.setFillColor(dark_gold)
    c.rect(16 * mm, tbl_y, w - 32 * mm, 8 * mm, stroke=0, fill=1)
    c.setFillColor(bg_black)
    c.setFont(FONT_BOLD, 7.8)
    cols = {
        "row": w - 19 * mm,
        "name": w - 27 * mm,
        "weight": 124 * mm,
        "ojrat": 100 * mm,
        "profit": 79 * mm,
        "qty": 60 * mm,
        "total": 20 * mm,
    }
    c.drawRightString(cols["row"], tbl_y + 2.5 * mm, "#")
    c.drawRightString(cols["name"], tbl_y + 2.5 * mm, _fa("شرح کالا / عیار"))
    c.drawCentredString(cols["weight"], tbl_y + 2.5 * mm, _fa("وزن (گرم)"))
    c.drawCentredString(cols["ojrat"], tbl_y + 2.5 * mm, _fa("اجرت"))
    c.drawCentredString(cols["profit"], tbl_y + 2.5 * mm, _fa("سود"))
    c.drawCentredString(cols["qty"], tbl_y + 2.5 * mm, _fa("تعداد"))
    c.drawString(cols["total"], tbl_y + 2.5 * mm, _fa("جمع (تومان)"))

    y = tbl_y - 8 * mm
    for idx, it in enumerate(inv.items, start=1):
        if y < 74 * mm:
            c.showPage()
            c.setFillColor(bg_black)
            c.rect(0, 0, w, h, stroke=0, fill=1)
            y = h - 30 * mm
        c.setFillColor(surface if idx % 2 == 1 else bg_black)
        c.rect(16 * mm, y, w - 32 * mm, 8 * mm, stroke=0, fill=1)
        c.setFillColor(white)
        c.setFont(FONT_REG, 7.6)
        c.drawRightString(cols["row"], y + 2.5 * mm, str(idx))
        c.drawRightString(cols["name"], y + 2.5 * mm, _fa(f"{it.product_name} ({it.purity})"))
        c.drawCentredString(cols["weight"], y + 2.5 * mm, f"{it.weight_gram:.3f}")
        c.drawCentredString(cols["ojrat"], y + 2.5 * mm, _fmt_toman(it.ojrat_amount) if it.ojrat_amount else "-")
        c.drawCentredString(cols["profit"], y + 2.5 * mm, _fmt_toman(it.profit_amount) if it.profit_amount else "-")
        c.drawCentredString(cols["qty"], y + 2.5 * mm, f"{it.quantity:g}")
        c.setFillColor(light_gold)
        c.drawString(cols["total"], y + 2.5 * mm, _fmt_toman(it.line_total))
        y -= 8 * mm

    # Summary + QR section
    sum_h = 40 * mm
    sum_y = max(29 * mm, y - (sum_h + 4 * mm))
    c.setFillColor(surface)
    c.roundRect(w - 104 * mm, sum_y, 88 * mm, sum_h, 2 * mm, stroke=1, fill=1)

    rows_sum = [
        ("جمع اقلام:", _fmt_toman(inv.subtotal), white),
        ("تخفیف:", _fmt_toman(inv.discount_amount), muted),
        ("مالیات بر ارزش افزوده:", _fmt_toman(inv.tax_amount), muted),
    ]
    if inv.trade_in_amount > 0 or inv.trade_in_weight_gram > 0:
        rows_sum.append((f"کسر طلای تعویضی ({inv.trade_in_weight_gram:.2f}g):", f"-{_fmt_toman(inv.trade_in_amount)}", gold))
    rows_sum.extend([
        ("مبلغ قابل پرداخت:", _fmt_toman(inv.total_amount), light_gold),
        ("پرداخت (نقد/کارت):", f"{_fmt_toman(inv.paid_amount)} ({_fmt_toman(inv.cash_paid)} / {_fmt_toman(inv.card_paid)})", gold),
        ("مانده حساب:", _fmt_toman(inv.remaining_amount), danger if inv.remaining_amount > 0 else white),
    ])

    sy = sum_y + sum_h - 6 * mm
    step_y = (sum_h - 8 * mm) / max(1, len(rows_sum) - 1)
    for lbl, val, clr in rows_sum:
        c.setFillColor(muted)
        c.setFont(FONT_REG, 7.2)
        c.drawRightString(w - 19 * mm, sy, _fa(lbl))
        c.setFillColor(clr)
        c.setFont(FONT_BOLD if "قابل" in lbl else FONT_REG, 7.5)
        c.drawString(w - 100 * mm, sy, val)
        sy -= step_y

    # QR Verification Box
    c.setFillColor(surface)
    c.roundRect(16 * mm, sum_y, 84 * mm, sum_h, 2 * mm, stroke=1, fill=1)
    qr_png = generate_invoice_qr_png(inv.verification_code, base_url=base_url)
    c.drawImage(ImageReader(io.BytesIO(qr_png)), 19 * mm, sum_y + 5 * mm, width=28 * mm, height=28 * mm)
    c.setFillColor(gold)
    c.setFont(FONT_BOLD, 8)
    c.drawString(50 * mm, sum_y + sum_h - 9 * mm, _fa("تأیید اصالت آنلاین"))
    c.setFillColor(muted)
    c.setFont(FONT_REG, 6.4)
    c.drawString(50 * mm, sum_y + sum_h - 15 * mm, f"Code: {inv.verification_code}")
    c.drawString(50 * mm, sum_y + sum_h - 20 * mm, f"Hash: {inv.payload_hash[:18]}...")
    c.drawString(50 * mm, sum_y + sum_h - 25 * mm, f"Sig: {inv.digital_signature[:14]}...")
    c.drawString(50 * mm, sum_y + sum_h - 30 * mm, f"KeyID: {inv.key_id}")

    # Footer
    c.setStrokeColor(dark_gold)
    c.line(16 * mm, 22 * mm, w - 16 * mm, 22 * mm)
    c.setFillColor(gold)
    c.setFont(FONT_REG, 7.5)
    c.drawRightString(w - 16 * mm, 16 * mm, f"{settings.BRAND_NAME} - {settings.BRAND_SUBTITLE}")
    c.setFillColor(muted)
    c.drawString(16 * mm, 16 * mm, settings.DEVELOPER_CREDIT)

    c.showPage()
    c.save()
    return buf.getvalue()
