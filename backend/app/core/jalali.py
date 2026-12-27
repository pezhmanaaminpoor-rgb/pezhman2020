from datetime import datetime, date, timezone
import jdatetime

PERSIAN_MONTHS = [
    "",
    "فروردین",
    "اردیبهشت",
    "خرداد",
    "تیر",
    "مرداد",
    "شهریور",
    "مهر",
    "آبان",
    "آذر",
    "دی",
    "بهمن",
    "اسفند",
]


def utcnow() -> datetime:
    return datetime.now(timezone.utc)


def to_jalali_date(dt: datetime | date | None = None) -> str:
    if dt is None:
        dt = utcnow()
    if isinstance(dt, datetime):
        if dt.tzinfo is not None:
            dt = dt.astimezone(timezone.utc).replace(tzinfo=None)
        jdt = jdatetime.datetime.fromgregorian(datetime=dt)
        return jdt.strftime("%Y/%m/%d")
    jdt = jdatetime.date.fromgregorian(date=dt)
    return jdt.strftime("%Y/%m/%d")


def to_jalali_datetime(dt: datetime | None = None) -> str:
    if dt is None:
        dt = utcnow()
    if dt.tzinfo is not None:
        dt = dt.astimezone(timezone.utc).replace(tzinfo=None)
    jdt = jdatetime.datetime.fromgregorian(datetime=dt)
    return jdt.strftime("%Y/%m/%d %H:%M:%S")


def jalali_to_gregorian_date(jalali_str: str) -> date:
    cleaned = jalali_str.strip().replace("-", "/")
    parts = [int(p) for p in cleaned.split("/")[:3]]
    return jdatetime.date(parts[0], parts[1], parts[2]).togregorian()
