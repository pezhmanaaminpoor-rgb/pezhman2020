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
    """Renders a luxury black & gold ONYX branded RTL Persian invoice PDF with embedded QR & signature."""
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

    # Background & outer gold border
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

    # Logo
    logo_path = settings.ASSETS_DIR / "onyx_emblem.png"
    if logo_path.exists():
        try:
            c.drawImage(ImageReader(str(logo_path)), w - 44 * mm, header_y + 3 * mm, width=24 * mm, height=24 * mm, mask="auto")
        except Exception:
            pass

    # Brand text
    c.setFillColor(light_gold)
    c.setFont(FONT_BOLD, 16)
    c.drawRightString(w - 48 * mm, header_y + 18 * mm, store.store_name if store else "ONYX")
    c.setFillColor(gold)
    c.setFont(FONT_REG, 8)
    c.drawRightString(w - 48 * mm, header_y + 12 * mm, store.subtitle if store else "OMID GOLD & JEWELRY")
    if store and store.phone:
        c.setFillColor(muted)
        c.setFont(FONT_REG, 8)
        c.drawRightString(w - 48 * mm, header_y + 6 * mm, _fa(f"تلفن: {store.phone}"))

    # Invoice Title & Meta (Left)
    type_labels = {
        "SALE": "فاکتور فروش رسمی",
        "PROFORMA": "پیش‌فاکتور فروش",
        "PURCHASE": "فاکتور خرید",
        "RETURN": "فاکتور مرجوعی",
    }
    c.setFillColor(light_gold)
    c.setFont(FONT_BOLD, 12)
    c.drawString(20 * mm, header_y + 20 * mm, _fa(type_labels.get(inv.invoice_type, "فاکتور")))
    c.setFillColor(white)
    c.setFont(FONT_REG, 8.5)
    c.drawString(20 * mm, header_y + 13 * mm, f"No: {inv.invoice_number}")
    c.setFillColor(muted)
    c.drawString(20 * mm, header_y + 7 * mm, _fa(f"تاریخ شمسی: {inv.jalali_datetime}"))

    # Void watermark
    if inv.status == "VOIDED":
        c.saveState()
        c.setFillColor(danger)
        c.setFont(FONT_BOLD, 34)
        c.translate(w / 2, h / 2)
        c.rotate(30)
        c.drawCentredString(0, 0, _fa("ابطال شده"))
        c.restoreState()

    # Customer & Issuer info block
    info_y = header_y - 24 * mm
    c.setFillColor(surface)
    c.roundRect(16 * mm, info_y, w - 32 * mm, 20 * mm, 2 * mm, stroke=1, fill=1)
    cust = inv.customer_snapshot or {}
    c.setFillColor(gold)
    c.setFont(FONT_BOLD, 8.5)
    c.drawRightString(w - 20 * mm, info_y + 13 * mm, _fa(f"مشتری: {cust.get('full_name') or 'مشتری حضوری'}"))
    c.setFillColor(muted)
    c.setFont(FONT_REG, 8)
    c.drawRightString(w - 20 * mm, info_y + 6 * mm, _fa(f"تلفن: {cust.get('mobile') or '-'}  |  کد ملی: {cust.get('national_id') or '-'}"))
    c.setFillColor(white)
    c.drawString(20 * mm, info_y + 13 * mm, _fa(f"صادرکننده: {inv.issuer_name}"))
    c.setFillColor(muted)
    c.drawString(20 * mm, info_y + 6 * mm, _fa(f"شناسه اعتبارسنجی: {inv.verification_code}"))

    # Items Table Header
    tbl_y = info_y - 12 * mm
    c.setFillColor(dark_gold)
    c.rect(16 * mm, tbl_y, w - 32 * mm, 8 * mm, stroke=0, fill=1)
    c.setFillColor(bg_black)
    c.setFont(FONT_BOLD, 8.5)
    cols = {
        "row": w - 20 * mm,
        "name": w - 30 * mm,
        "weight": 108 * mm,
        "qty": 88 * mm,
        "unit": 68 * mm,
        "total": 20 * mm,
    }
    c.drawRightString(cols["row"], tbl_y + 2.5 * mm, _fa("#"))
    c.drawRightString(cols["name"], tbl_y + 2.5 * mm, _fa("شرح محصول / کد"))
    c.drawCentredString(cols["weight"], tbl_y + 2.5 * mm, _fa("وزن (گرم)"))
    c.drawCentredString(cols["qty"], tbl_y + 2.5 * mm, _fa("تعداد"))
    c.drawCentredString(cols["unit"], tbl_y + 2.5 * mm, _fa("قیمت واحد"))
    c.drawString(cols["total"], tbl_y + 2.5 * mm, _fa("مبلغ کل (تومان)"))

    # Table Rows
    y = tbl_y - 8 * mm
    for idx, it in enumerate(inv.items, start=1):
        if y < 65 * mm:
            c.showPage()
            c.setFillColor(bg_black)
            c.rect(0, 0, w, h, stroke=0, fill=1)
            y = h - 30 * mm
        c.setFillColor(surface if idx % 2 == 1 else bg_black)
        c.rect(16 * mm, y, w - 32 * mm, 8 * mm, stroke=0, fill=1)
        c.setFillColor(white)
        c.setFont(FONT_REG, 8)
        c.drawRightString(cols["row"], y + 2.5 * mm, str(idx))
        c.drawRightString(cols["name"], y + 2.5 * mm, _fa(f"{it.product_name} ({it.sku})"))
        c.drawCentredString(cols["weight"], y + 2.5 * mm, f"{it.weight_gram:.2f}")
        c.drawCentredString(cols["qty"], y + 2.5 * mm, f"{it.quantity:g}")
        c.drawCentredString(cols["unit"], y + 2.5 * mm, _fmt_toman(it.unit_price))
        c.setFillColor(light_gold)
        c.drawString(cols["total"], y + 2.5 * mm, _fmt_toman(it.line_total))
        y -= 8 * mm

    # Summary + QR Verification section
    sum_y = max(32 * mm, y - 34 * mm)
    c.setFillColor(surface)
    c.roundRect(w - 102 * mm, sum_y, 86 * mm, 32 * mm, 2 * mm, stroke=1, fill=1)
    rows_sum = [
        ("جمع اقلام:", _fmt_toman(inv.subtotal), white),
        ("تخفیف:", _fmt_toman(inv.discount_amount), muted),
        ("مالیات:", _fmt_toman(inv.tax_amount), muted),
        ("مبلغ قابل پرداخت:", _fmt_toman(inv.total_amount), light_gold),
        ("پرداخت‌شده:", _fmt_toman(inv.paid_amount), gold),
        ("مانده حساب:", _fmt_toman(inv.remaining_amount), white),
    ]
    sy = sum_y + 26 * mm
    for lbl, val, clr in rows_sum:
        c.setFillColor(muted)
        c.setFont(FONT_REG, 7.8)
        c.drawRightString(w - 20 * mm, sy, _fa(lbl))
        c.setFillColor(clr)
        c.setFont(FONT_BOLD if "قابل" in lbl else FONT_REG, 8.2)
        c.drawString(w - 98 * mm, sy, f"{val}")
        sy -= 4.7 * mm

    # Anti-fraud QR box
    c.setFillColor(surface)
    c.roundRect(16 * mm, sum_y, 82 * mm, 32 * mm, 2 * mm, stroke=1, fill=1)
    qr_png = generate_invoice_qr_png(inv.verification_code, base_url=base_url)
    c.drawImage(ImageReader(io.BytesIO(qr_png)), 20 * mm, sum_y + 3 * mm, width=26 * mm, height=26 * mm)
    c.setFillColor(gold)
    c.setFont(FONT_BOLD, 8)
    c.drawString(49 * mm, sum_y + 23 * mm, _fa("تأیید اصالت آنلاین"))
    c.setFillColor(muted)
    c.setFont(FONT_REG, 6.5)
    c.drawString(49 * mm, sum_y + 17 * mm, f"Code: {inv.verification_code}")
    c.drawString(49 * mm, sum_y + 12 * mm, f"Hash: {inv.payload_hash[:18]}...")
    c.drawString(49 * mm, sum_y + 7 * mm, f"Sig(Ed25519): {inv.digital_signature[:14]}...")
    c.drawString(49 * mm, sum_y + 2.5 * mm, f"KeyID: {inv.key_id}")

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
