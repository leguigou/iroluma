"""Bases ouvertes une fois pour tout le service, et opérations qui en croisent deux.

Chaque base a son module, sans HTTP ni HTML : unlocks.py (codes Premium), referral.py (parrainage), films.py (pellicules du moment),
beta.py (bêta-test), tickets.py (messages des testeurs).
Toute lecture ou écriture se fait sous `LOCK`.
"""
import hashlib
import os
import secrets
import threading
import time
from datetime import datetime, timedelta, timezone

import config
from beta import Beta
from films import Films
from journal import Journal
from referral import DAY, Referrals
from tickets import Tickets
from unlocks import Unlocks

REFERRAL_TRIES = {}
LOCK = threading.Lock()


def now():
    return datetime.now(timezone.utc).replace(microsecond=0)


def iso(dt):
    return dt.strftime("%Y-%m-%dT%H:%M:%SZ")


def add_months(moment, months):
    """Même jour, N mois plus tard ; le 31 devient le dernier jour du mois."""
    total = moment.month - 1 + months
    year, month = moment.year + total // 12, total % 12 + 1
    following = datetime(year + month // 12, month % 12 + 1, 1, tzinfo=timezone.utc)
    last = (following - timedelta(days=1)).day
    return moment.replace(year=year, month=month, day=min(moment.day, last))


def add_months_ts(start, months):
    return int(add_months(datetime.fromtimestamp(start, timezone.utc), months).timestamp())


def digest_of(text):
    return hashlib.sha256(text.encode()).hexdigest()


# L'ancien fichier est repris dans la base au démarrage, puis supprimé.
JOURNAL = Journal(os.path.join(config.DATA_DIR, "journal"))
UNLOCKS = Unlocks(os.path.join(config.DATA_DIR, "unlocks.db"), config.UNLOCKS_FILE)
FILMS = Films(os.path.join(config.DATA_DIR, "films.db"), os.path.join(config.DATA_DIR, "films"), os.path.join(config.SITE_DIR, "assets", "modeles"))
REFERRALS = Referrals(os.path.join(config.DATA_DIR, "referral.db"), add_months_ts, lambda: int(time.time()))
BETA = Beta(os.path.join(config.DATA_DIR, "beta.db"), lambda: int(time.time()))
TICKETS = Tickets(os.path.join(config.DATA_DIR, "tickets.db"), lambda: int(time.time()))


def create_unlock(months, name):
    """Nouveau secret de 160 bits, rendu une seule fois : seule son empreinte est gardée."""
    token = secrets.token_urlsafe(20)
    with LOCK:
        UNLOCKS.create(digest_of(token), months, name[:40], iso(now()))
    return token


def unlocked_until(install):
    """Fin du Premium ouvert par QR Code pour cette installation, 0 sinon."""
    return UNLOCKS.until_of(digest_of(install)) if install else 0


def too_many(key, limit):
    """Compte une demande et dit si elle dépasse [limit] sur 24 h. Sous LOCK."""
    moment = time.time()
    if len(REFERRAL_TRIES) > 20000:
        for old in [k for k, v in REFERRAL_TRIES.items() if moment - v[1] > DAY]:
            del REFERRAL_TRIES[old]
    record = REFERRAL_TRIES.get(key)
    if not record or moment - record[1] > DAY:
        record = REFERRAL_TRIES[key] = [0, moment]
    record[0] += 1
    return record[0] > limit


def redeem(token, device, phone=None):
    """(statut HTTP, réponse). Un même téléphone peut redemander sa réponse : si le
    réseau a coupé juste après la validation, son code n'est pas perdu."""
    with LOCK:
        begin = int(now().timestamp())
        # Le temps gagné par parrainage compte aussi, pour les téléphones qui y participent.
        if phone:
            begin = max(begin, REFERRALS.until_of(phone))
        return UNLOCKS.redeem(digest_of(token), digest_of(device), begin, add_months_ts, iso(now()))
