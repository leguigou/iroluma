"""Tailles, dates et durées écrites en français."""
from datetime import datetime, timezone

from unlocks import LIFETIME

MONTHS = ["janv.", "févr.", "mars", "avr.", "mai", "juin", "juil.", "août", "sept.", "oct.", "nov.", "déc."]


def human(size):
    value = float(size)
    for unit in ("o", "Ko", "Mo"):
        if value < 1024:
            text = f"{value:.0f} {unit}" if unit == "o" else f"{value:.1f} {unit}"
            return text.replace(".", ",")
        value /= 1024.0
    return f"{value:.1f} Go".replace(".", ",")


def fr_when(iso_str):
    try:
        moment = datetime.strptime(iso_str, "%Y-%m-%dT%H:%M:%SZ").replace(tzinfo=timezone.utc)
        local = moment.astimezone()
        return f"{local.day} {MONTHS[local.month - 1]} {local.year} à {local:%H:%M}"
    except (TypeError, ValueError):
        return iso_str or ""


def film_day(text):
    y, m, d = map(int, text.split("-"))
    return f"{d} {MONTHS[m - 1]} {y}"


def duration(months):
    return "à vie" if months == LIFETIME else "1 an" if months == 12 else f"{months} mois"
