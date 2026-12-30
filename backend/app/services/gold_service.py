import re
from typing import Dict

MITHQAL_TO_GRAM_18K = 4.3318


def parse_purity_ayar(purity: str | None) -> float:
    """Converts purity labels like '18K', '750', '21K', '24K', '995', '999.9' into millesimal fineness (e.g., 750.0)."""
    if not purity:
        return 750.0
    p = str(purity).strip().upper()
    presets = {
        "18K": 750.0,
        "18": 750.0,
        "750": 750.0,
        "17K": 705.0,
        "705": 705.0,
        "21K": 875.0,
        "21": 875.0,
        "875": 875.0,
        "21.6K": 900.0,
        "900": 900.0,
        "22K": 916.0,
        "22": 916.0,
        "916": 916.0,
        "24K": 995.0,
        "24": 995.0,
        "995": 995.0,
        "999": 999.0,
        "999.9": 999.9,
    }
    if p in presets:
        return presets[p]
    m = re.search(r"(\d+(?:\.\d+)?)", p)
    if not m:
        return 750.0
    val = float(m.group(1))
    if val <= 24.0:
        return round((val / 24.0) * 1000.0, 2)
    return val


def purity_factor_to_18k(purity: str | None) -> float:
    return parse_purity_ayar(purity) / 750.0


def to_18k_equivalent(weight_gram: float, purity: str | None) -> float:
    return round(float(weight_gram) * purity_factor_to_18k(purity), 4)


def mazaneh_to_gram_18k(mazaneh: int) -> int:
    return int(round(int(mazaneh) / MITHQAL_TO_GRAM_18K))


def gram_18k_to_mazaneh(gram_18k: int) -> int:
    return int(round(int(gram_18k) * MITHQAL_TO_GRAM_18K))


def calculate_jewelry_pricing(
    weight_gram: float,
    stone_weight_gram: float,
    purity: str,
    gold_rate_18k: int,
    ojrat_type: str = "PERCENT",
    ojrat_value: float = 0.0,
    profit_percent: float = 7.0,
    tax_rate_percent: float = 9.0,
    apply_tax: bool = False,
    vat_on_ojrat_only: bool = True,
) -> Dict[str, int | float]:
    net_gram = max(0.0, float(weight_gram) - float(stone_weight_gram))
    factor = purity_factor_to_18k(purity)
    gold_base = int(round(net_gram * factor * int(gold_rate_18k)))

    otype = (ojrat_type or "PERCENT").upper()
    if otype == "PER_GRAM":
        ojrat = int(round(net_gram * float(ojrat_value)))
    elif otype == "FIXED":
        ojrat = int(round(float(ojrat_value)))
    else:
        ojrat = int(round(gold_base * (float(ojrat_value) / 100.0)))

    profit = int(round((gold_base + ojrat) * (float(profit_percent) / 100.0)))
    unit_subtotal = gold_base + ojrat + profit
    if apply_tax and tax_rate_percent > 0:
        tax_base = (ojrat + profit) if vat_on_ojrat_only else unit_subtotal
        vat = int(round(tax_base * (float(tax_rate_percent) / 100.0)))
    else:
        vat = 0

    return {
        "net_gram": round(net_gram, 3),
        "equivalent_18k_gram": round(net_gram * factor, 3),
        "gold_base_amount": gold_base,
        "ojrat_amount": ojrat,
        "profit_amount": profit,
        "unit_price": unit_subtotal,
        "tax_amount": vat,
        "total_with_tax": unit_subtotal + vat,
    }
