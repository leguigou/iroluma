"""python3 -m unittest server/test_app.py — service lancé sur un port libre, données temporaires."""
import contextlib
import http.client
import io
import json
import os
import re
import sqlite3
import sys
import tempfile
import threading
import time
import unittest
import zlib
from datetime import date, datetime, timedelta, timezone
from http.server import ThreadingHTTPServer
from urllib.parse import urlencode

os.environ.update(DATA_DIR=tempfile.mkdtemp(), ADMIN_TOKEN="jeton-de-test", APK_PUBLIC="1", UNLOCK_CODE="",
                  SITE_DIR=os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "site"))
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import app  # noqa: E402
import beta  # noqa: E402
import config  # noqa: E402
import routes_admin  # noqa: E402
import store  # noqa: E402
from film_doc import files_of  # noqa: E402
from films import Films  # noqa: E402
from journal import Journal  # noqa: E402
from referral import view_of  # noqa: E402


class Visits(unittest.TestCase):
    def test_addresses_last_thirty_days(self):
        with tempfile.TemporaryDirectory() as folder:
            j, start = Journal(folder), date(2027, 1, 1)
            for n in range(40):
                j.write(f"visite {n}", start + timedelta(days=n))
            with open(os.path.join(folder, "note.txt"), "w"):
                pass
            j.write("encore", start + timedelta(days=40))
            kept = sorted(os.listdir(folder))
            self.assertEqual("note.txt", kept.pop())
            self.assertEqual([f"{start + timedelta(days=n)}.log" for n in range(11, 41)], kept)

    def test_full_disk_stays_quiet(self):
        with tempfile.NamedTemporaryFile() as f:
            Journal(os.path.join(f.name, "x")).write("visite")


class Unlocks(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.server = ThreadingHTTPServer(("127.0.0.1", 0), app.Handler)
        threading.Thread(target=cls.server.serve_forever, daemon=True).start()

    @classmethod
    def tearDownClass(cls):
        cls.server.shutdown()
        cls.server.server_close()

    def setUp(self):
        routes_admin.ADMIN_TRIES.clear()
        for f in (config.UNLOCKS_FILE, store.UNLOCKS.path):
            if os.path.exists(f):
                os.unlink(f)

    def call(self, method, path, form=None, cookie=None):
        c = http.client.HTTPConnection("127.0.0.1", self.server.server_port, timeout=5)
        headers = {"Content-Type": "application/x-www-form-urlencoded"}
        if cookie:
            headers["Cookie"] = cookie
        c.request(method, path, urlencode(form) if form else None, headers)
        r = c.getresponse()
        body = r.read().decode()
        c.close()
        return r.status, body, r.headers

    def login(self):
        status, _, headers = self.call("POST", "/adminluma/login", {"code": "jeton-de-test"})
        self.assertEqual(303, status)
        for flag in ("HttpOnly", "Secure", "SameSite=Strict", "Path=/adminluma;"):
            self.assertIn(flag, headers["Set-Cookie"])
        return headers["Set-Cookie"].split(";")[0]

    def test_site_pages_and_a_new_domain(self):
        for path in ("/", "/debloquer/", "/atelier/", "/atelier/incrustations/", "/o/", "/b/", "/r/", "/p/", "/i/", "/t/", "/beta/"):
            status, body, _ = self.call("GET", path)
            self.assertEqual(200, status, path)
            # Chaque fichier cité par la page existe.
            for link in re.findall(r'(?:src|href)="([^"#]+?)(?:[?#][^"]*)?"', body):
                if not link.startswith(("http", "/apk/")):
                    self.assertEqual(200, self.call_status(link if link.startswith("/") else path + link), (path, link))
        self.assertEqual("/debloquer/", self.call("GET", "/debloquer")[2]["Location"])
        config.BASE_URL = "https://exemple.test"
        try:
            for path in ("/", "/sitemap.xml", "/robots.txt"):
                body = self.call("GET", path)[1]
                self.assertIn("https://exemple.test/", body)
                self.assertNotIn("deloffre", body, path)
        finally:
            config.BASE_URL = ""

    def call_status(self, path):
        c = http.client.HTTPConnection("127.0.0.1", self.server.server_port, timeout=5)
        c.request("GET", path)
        status = c.getresponse().status
        c.close()
        return status

    def test_old_address_is_gone(self):
        self.assertEqual(404, self.call("GET", "/admin/")[0])
        self.assertEqual(404, self.call("POST", "/admin/login", {"code": "jeton-de-test"})[0])

    def create(self, months=3, name=""):
        status, body, _ = self.call("POST", "/adminluma/create", {"months": months, "name": name}, self.login())
        self.assertEqual(200, status)
        self.assertIn("data:image/png;base64,", body)
        return body

    def redeem(self, token, device="a" * 32):
        c = http.client.HTTPConnection("127.0.0.1", self.server.server_port, timeout=5)
        c.request("POST", "/apk/redeem", json.dumps({"code": token, "device": device}))
        r = c.getresponse()
        answer = json.loads(r.read())
        c.close()
        return r.status, answer

    def test_code_works_once(self):
        token = store.create_unlock(3, "x")
        status, first = self.redeem(token)
        self.assertEqual(200, status)
        expected = store.add_months(store.now(), 3).timestamp()
        self.assertAlmostEqual(expected, first["until"], delta=5)
        self.assertEqual((409, {"error": "code deja utilise"}), self.redeem(token, "b" * 32))
        # Réponse perdue en route : le même téléphone la retrouve, sans gagner de temps.
        self.assertEqual((200, first), self.redeem(token))

    def test_lifetime_code(self):
        self.assertIn("Premium à vie", self.create(0, "cadeau"))
        token = store.create_unlock(0, "x")
        self.assertEqual((200, {"until": 4102444800}), self.redeem(token))
        self.assertEqual((409, {"error": "code deja utilise"}), self.redeem(token, "b" * 32))
        self.assertIn("actif à vie", self.call("GET", "/adminluma/", cookie=self.login())[1])
        # Un code ordinaire filmé ensuite ne raccourcit rien.
        self.assertGreaterEqual(self.redeem(store.create_unlock(1, "y"))[1]["until"], 4102444800)

    def test_only_one_phone_wins_a_race(self):
        token = store.create_unlock(1, "")
        results = []
        threads = [threading.Thread(target=lambda i=i: results.append(self.redeem(token, f"{i:032x}")[0])) for i in range(12)]
        for x in threads:
            x.start()
        for x in threads:
            x.join()
        self.assertEqual([200] + [409] * 11, sorted(results))

    def test_second_code_extends(self):
        first = self.redeem(store.create_unlock(1, ""))[1]["until"]
        second = self.redeem(store.create_unlock(12, ""))[1]["until"]
        self.assertGreater(second - first, 364 * 86400)
        self.assertLess(self.redeem(store.create_unlock(1, ""), "c" * 32)[1]["until"], first + 60)

    def test_page_shows_code_once_and_cancels(self):
        body = self.create(6, "<b>Test</b>")
        self.assertIn("&lt;b&gt;Test", body)
        self.assertNotIn("<b>Test", body)
        cookie = self.login()
        again = self.call("GET", "/adminluma/", cookie=cookie)[1]
        self.assertNotIn("data:image", again)
        key = re.search(r'name="id" value="([0-9a-f]{64})"', again).group(1)
        self.assertEqual(200, self.call("POST", "/adminluma/cancel", {"id": key}, cookie)[0])
        token = store.create_unlock(1, "")
        self.redeem(token)
        self.assertEqual(409, self.call("POST", "/adminluma/cancel", {"id": store.digest_of(token)}, cookie)[0])

    def test_address_stays_out_of_the_service_output(self):
        said = io.StringIO()
        with contextlib.redirect_stdout(said):
            c = http.client.HTTPConnection("127.0.0.1", self.server.server_port, timeout=5)
            c.request("GET", "/confidentialite/", headers={"X-Forwarded-For": "203.0.113.7"})
            self.assertEqual(200, c.getresponse().status)
            c.close()
        self.assertIn("GET /confidentialite/", said.getvalue())
        self.assertNotIn("203.0.113.7", said.getvalue())
        with open(os.path.join(store.JOURNAL.folder, f"{date.today()}.log")) as f:
            self.assertIn("203.0.113.7", f.read())

    def test_used_code_forgets_its_person(self):
        token, cookie = store.create_unlock(6, "Camille"), self.login()
        key = {"id": store.digest_of(token)}
        self.assertEqual(403, self.call("POST", "/adminluma/forget", key)[0])
        self.assertEqual(409, self.call("POST", "/adminluma/forget", key, cookie)[0], "pas encore utilisé : il s'annule")
        self.redeem(token)
        self.assertIn("Camille", self.call("GET", "/adminluma/", cookie=cookie)[1])
        page = self.call("POST", "/adminluma/forget", key, cookie)
        self.assertEqual(200, page[0]); self.assertNotIn("Camille", page[1]); self.assertNotIn("Effacer le nom", page[1])
        self.assertEqual(409, self.redeem(token)[0], "le code ne sert pas deux fois")

    def test_secret_is_never_stored(self):
        token = store.create_unlock(1, "")
        with open(store.UNLOCKS.path, "rb") as f:
            data = f.read()
        self.assertIn(store.digest_of(token).encode(), data)
        self.assertNotIn(token.encode(), data)

    def test_refuses_invalid_requests(self):
        self.assertEqual(404, self.redeem("A" * 27)[0])
        for token, device in (("court", "a" * 32), ("A" * 27, "x"), (None, "a" * 32), (["A"], {})):
            self.assertEqual(400, self.redeem(token, device)[0])
        self.assertEqual(400, self.call("POST", "/apk/redeem", {"code": "x"})[0])
        cookie = self.login()
        for months in ("-1", "2", "120", "abc", ""):
            self.assertEqual(400, self.call("POST", "/adminluma/create", {"months": months}, cookie)[0])

    def test_months_end_on_real_days(self):
        d = lambda *a: datetime(*a, tzinfo=timezone.utc)
        self.assertEqual(d(2027, 2, 28), store.add_months(d(2026, 11, 30), 3))
        self.assertEqual(d(2028, 2, 29), store.add_months(d(2028, 1, 31), 1))
        self.assertEqual(d(2027, 12, 30), store.add_months(d(2026, 12, 30), 12))

    def test_nothing_without_login(self):
        visitor = app.Handler.make_cookie(None)
        for cookie in (None, "iroluma_admin=9999999999.faux", f"iroluma_admin={visitor}", "iroluma_admin=\u00b2.x".encode().decode("latin-1")):
            self.assertEqual(403, self.call("POST", "/adminluma/create", {"months": 1}, cookie)[0])
            self.assertNotIn("/adminluma/create", self.call("GET", "/adminluma/", cookie=cookie)[1])
        self.assertFalse(os.path.exists(store.UNLOCKS.path))

    def test_wrong_password_is_limited(self):
        for _ in range(config.LOGIN_MAX_TRIES):
            self.assertEqual(403, self.call("POST", "/adminluma/login", {"code": "non"})[0])
        self.assertEqual(429, self.call("POST", "/adminluma/login", {"code": "jeton-de-test"})[0])

    def test_closed_without_password(self):
        saved, config.UNLOCK_CODE = config.UNLOCK_CODE, ""
        try:
            self.assertEqual(503, self.call("POST", "/adminluma/login", {"code": ""})[0])
            self.assertEqual(403, self.call("POST", "/adminluma/create", {"months": 1})[0])
        finally:
            config.UNLOCK_CODE = saved

    def test_damaged_file_is_left_alone(self):
        cookie = self.login()
        with open(config.UNLOCKS_FILE, "w") as f:
            f.write("{abime")
        self.assertEqual(503, self.redeem("A" * 27)[0])
        self.assertEqual(503, self.call("POST", "/adminluma/create", {"months": 1}, cookie)[0])
        self.assertEqual(503, self.call("GET", "/adminluma/", cookie=cookie)[0])
        with open(config.UNLOCKS_FILE) as f:
            self.assertEqual("{abime", f.read())

        # Réparé, il est repris : aucun code distribué n'est perdu.
        with open(config.UNLOCKS_FILE, "w") as f:
            json.dump({store.digest_of("A" * 27): {"months": 1, "name": "", "at": "2026-12-01T00:00:00Z"}}, f)
        self.assertEqual(200, self.redeem("A" * 27)[0])

    def test_old_file_is_taken_over_once(self):
        until = int(store.now().timestamp()) + 40 * 86400
        old = {store.digest_of("A" * 27): {"months": 3, "name": "Marché", "at": "2026-12-01T10:00:00Z"},
               store.digest_of("B" * 27): {"months": 1, "name": "", "at": "2026-12-02T10:00:00Z", "until": until, "device": store.digest_of("b" * 32), "usedAt": "2026-12-03T10:00:00Z"}}
        with open(config.UNLOCKS_FILE, "w") as f:
            json.dump(old, f)
        # Le code déjà utilisé le reste : même réponse à la même installation, refus aux autres.
        self.assertEqual((200, {"until": until}), self.redeem("B" * 27, "b" * 32))
        self.assertEqual(409, self.redeem("B" * 27, "c" * 32)[0])
        self.assertEqual(200, self.redeem("A" * 27, "b" * 32)[0])
        self.assertGreater(store.unlocked_until("b" * 32), until + 80 * 86400)
        self.assertFalse(os.path.exists(config.UNLOCKS_FILE), "le fichier doit disparaître une fois repris")
        self.assertEqual(409, self.redeem("A" * 27, "c" * 32)[0])

    def test_file_already_taken_over_is_only_deleted(self):
        """Le site a déjà repris le fichier sans le supprimer : un code annulé depuis ne doit pas revenir."""
        key = store.digest_of("A" * 27)
        self.assertEqual(404, self.redeem("A" * 27)[0])
        with contextlib.closing(sqlite3.connect(store.UNLOCKS.path)) as c, c:
            c.execute("INSERT INTO facts VALUES('json','1')")
        with open(config.UNLOCKS_FILE, "w") as f:
            json.dump({key: {"months": 1, "name": "", "at": "2026-12-01T00:00:00Z"}}, f)
        self.assertEqual(404, self.redeem("A" * 27)[0])
        self.assertFalse(os.path.exists(config.UNLOCKS_FILE))
        # Un fichier écrit plus tard par une ancienne version est repris, sans rendre un code utilisé.
        token = store.create_unlock(1, "")
        self.redeem(token)
        with open(config.UNLOCKS_FILE, "w") as f:
            json.dump({k: {"months": 1, "name": "", "at": "2026-12-01T00:00:00Z"} for k in (key, store.digest_of(token))}, f)
        self.assertEqual(200, self.redeem("A" * 27)[0])
        self.assertEqual(409, self.redeem(token, "c" * 32)[0])

    def test_fifty_thousand_codes(self):
        entries = {store.digest_of(f"{i:027d}"): {"months": 1, "name": f"lot {i}", "at": f"2026-01-01T{i // 3600:02d}:{i // 60 % 60:02d}:{i % 60:02d}Z", **({"until": 1_700_000_000 + i, "device": store.digest_of(f"{i:032x}")} if i % 2 else {})} for i in range(50_000)}
        with open(config.UNLOCKS_FILE, "w") as f:
            json.dump(entries, f)
        cookie = self.login()
        page = self.call("GET", "/adminluma/", cookie=cookie)[1]
        self.assertIn("25000 en attente · 0 en cours · 25000 terminés", page)
        self.assertEqual(50, page.count("<li>"))
        self.assertIn("lot 49999<", page)
        self.assertIn("lot 0<", self.call("GET", "/adminluma/?page=1000", cookie=cookie)[1])
        self.assertIn("1000 / 1000", self.call("GET", "/adminluma/?page=999999", cookie=cookie)[1])
        found = self.call("GET", "/adminluma/?" + urlencode({"q": "lot 12345"}), cookie=cookie)[1]
        self.assertEqual(1, found.count("<li>"))
        for q in ("%", "_", "<script>", "\\"):
            page = self.call("GET", "/adminluma/?" + urlencode({"q": q, "page": "x"}), cookie=cookie)[1]
            self.assertEqual(0, page.count("<li>"), q)
            self.assertNotIn("<script>", page)
        begin = time.perf_counter()
        for i in range(0, 200, 2):
            self.assertEqual(200, store.redeem(f"{i:027d}", f"{i:032x}")[0])
        self.assertLess((time.perf_counter() - begin) / 100, .1, "un code validé doit rester immédiat")

    def test_existing_pages_still_answer(self):
        self.assertEqual(200, self.call("GET", "/health")[0])
        self.assertEqual(200, self.call("GET", "/apk/")[0])
        self.assertEqual(404, self.call("GET", "/apk/latest.json")[0])


class Sponsoring(unittest.TestCase):
    """Le parrainage, à travers le vrai service. Le temps avance à la demande."""
    setUpClass, tearDownClass = classmethod(Unlocks.setUpClass.__func__), classmethod(Unlocks.tearDownClass.__func__)
    call, login = Unlocks.call, Unlocks.login

    def setUp(self):
        routes_admin.ADMIN_TRIES.clear()
        store.REFERRAL_TRIES.clear()
        for f in (config.UNLOCKS_FILE, store.UNLOCKS.path, store.REFERRALS.path):
            if os.path.exists(f):
                os.unlink(f)
        self.time = 1_800_000_000
        store.REFERRALS.clock = lambda: self.time
        self.rules()

    def rules(self, tiers=((5, 1), (10, 6), (15, 12)), days=7, is_open=True):
        store.REFERRALS.set_rules(tiers, days, is_open)

    def ask(self, action, **data):
        c = http.client.HTTPConnection("127.0.0.1", self.server.server_port, timeout=5)
        c.request("POST", f"/apk/referral/{action}", json.dumps(data))
        r = c.getresponse()
        answer = json.loads(r.read())
        c.close()
        return r.status, answer

    KEY, PHONE = "K" * 27, "a" * 32

    def sponsor(self, key=KEY, phone=PHONE):
        status, answer = self.ask("open", key=key, device=phone)
        self.assertEqual(200, status)
        return answer

    def bring(self, invite, count, start=0, valid=True):
        for i in range(start, start + count):
            store.REFERRAL_TRIES.clear()
            self.assertEqual(200, self.ask("join", invite=invite, device=f"{i:032x}")[0])
            if valid:
                self.assertEqual(200, self.ask("valid", device=f"{i:032x}")[0])

    def after(self, months, start=None):
        return store.add_months_ts(start or self.time, months)

    def test_tiers_open_premium_up_to_one_year(self):
        me = self.sponsor()
        self.assertEqual((0, 0, 0), (me["guests"], me["months"], me["until"]))
        self.bring(me["invite"], 4)
        self.assertEqual((4, 0), (self.sponsor()["guests"], self.sponsor()["until"]))
        self.bring(me["invite"], 1, 4)
        first = self.sponsor()
        self.assertEqual((5, 1, self.after(1)), (first["guests"], first["months"], first["until"]))
        self.assertEqual(first, self.sponsor(), "relire ne donne rien de plus")
        self.bring(me["invite"], 5, 5)
        self.assertEqual(self.after(5, first["until"]), self.sponsor()["until"])
        self.bring(me["invite"], 15, 10)
        end = self.sponsor()
        self.assertEqual((25, 12), (end["guests"], end["months"]))
        self.assertAlmostEqual(self.after(12), end["until"], delta=3 * 86400)

    def test_reward_waits_for_the_sponsor(self):
        me = self.sponsor()
        self.bring(me["invite"], 5)
        self.time += 40 * 86400
        self.assertEqual(self.after(1), self.sponsor()["until"])

    def test_guest_counts_and_gets_the_gift_together_and_once(self):
        me = self.sponsor()
        self.bring(me["invite"], 3, valid=False)
        self.assertEqual((0, 3), (self.sponsor()["guests"], self.sponsor()["pending"]))
        for _ in range(3):
            self.ask("valid", device=f"{0:032x}")
        self.assertEqual((1, 2), (self.sponsor()["guests"], self.sponsor()["pending"]))
        self.assertEqual({"until": 0, "valid": False}, self.ask("join", invite=me["invite"], device=f"{1:032x}")[1], "rien avant les 5 prises")
        status, gift = self.ask("join", invite=me["invite"], device=f"{0:032x}")
        self.assertEqual((200, self.time + 7 * 86400, True), (status, gift["until"], gift["valid"]))
        self.time += 30 * 86400
        self.assertEqual(gift, self.ask("join", invite=me["invite"], device=f"{0:032x}")[1], "réinstaller ne redonne pas de semaine")
        other = self.sponsor("L" * 27, "b" * 32)
        self.assertEqual(409, self.ask("join", invite=other["invite"], device=f"{0:032x}")[0])
        self.assertEqual(404, self.ask("valid", device="9" * 32)[0])

    def test_sponsors_cannot_be_guests(self):
        me, other = self.sponsor(), self.sponsor("L" * 27, "b" * 32)
        self.assertEqual(410, self.ask("join", invite=me["invite"], device=self.PHONE)[0])
        self.assertEqual(410, self.ask("join", invite=other["invite"], device=self.PHONE)[0])
        self.bring(me["invite"], 1)
        # Un filleul, lui, peut devenir parrain à son tour.
        self.assertNotEqual(me["invite"], self.sponsor("M" * 27, f"{0:032x}")["invite"])

    def test_lower_tier_rewards_and_higher_takes_nothing_back(self):
        me = self.sponsor()
        self.bring(me["invite"], 4)
        self.rules(((3, 1), (10, 6)))
        self.assertEqual(1, self.sponsor()["months"])
        other = self.sponsor("L" * 27, "b" * 32)
        self.bring(other["invite"], 3, 100)
        self.rules(((8, 1), (10, 6)))
        self.assertEqual(1, self.sponsor("L" * 27, "b" * 32)["months"], "gagné avant le changement, pas encore reçu")
        self.assertGreater(self.sponsor()["until"], self.time)

    def test_reinstalled_phone_finds_its_guests(self):
        me = self.sponsor()
        self.bring(me["invite"], 2)
        again = self.sponsor("N" * 27)
        self.assertEqual((me["invite"], 2), (again["invite"], again["guests"]))
        self.assertEqual(200, self.ask("state", view=view_of(self.KEY))[0], "l'ancien lien de suivi sert toujours")

    def test_gift_starts_with_the_fifth_take(self):
        me = self.sponsor()
        self.bring(me["invite"], 1, valid=False)
        self.time += 10 * 86400
        status, gift = self.ask("valid", device=f"{0:032x}")
        self.assertEqual((200, {"until": self.time + 7 * 86400, "valid": True}), (status, gift))
        self.time += 86400
        self.assertEqual(gift, self.ask("valid", device=f"{0:032x}")[1], "réponse perdue : le même cadeau")
        self.rules(days=0)
        self.bring(me["invite"], 1, 1, valid=False)
        self.assertEqual({"until": 0, "valid": True}, self.ask("valid", device=f"{1:032x}")[1])

    def test_gift_follows_premium_already_there(self):
        store.REFERRALS.clock = lambda: int(time.time())
        end = store.redeem(store.create_unlock(3, ""), "f" * 32)[1]["until"]
        self.bring(self.sponsor()["invite"], 1, valid=False)
        self.assertEqual(end + 7 * 86400, self.ask("valid", device=f"{0:032x}", install="f" * 32)[1]["until"])

    def test_follow_up_link_only_reads(self):
        me, view = self.sponsor(), view_of(self.KEY)
        # Même calcul que dans l'application (SponsorViewTest).
        self.assertEqual("L6RzLrlgjRiSiL_WhI5_xzJAo1w", view)
        self.assertEqual(me, self.ask("state", view=view)[1])
        self.assertEqual(404, self.ask("state", view=self.KEY)[0], "la clé secrète n'est pas un lien de suivi")
        self.assertEqual(404, self.ask("move", key=view, device="b" * 32)[0], "le lien de suivi ne déplace rien")
        self.assertEqual(409, self.ask("open", key=self.KEY, device="b" * 32)[0])

    def test_find_never_creates_a_sponsor(self):
        self.assertEqual(404, self.ask("find", key=self.KEY, device=self.PHONE)[0])
        self.assertEqual(404, self.ask("find", key=self.KEY, device=self.PHONE)[0])
        me = self.sponsor()
        self.bring(me["invite"], 5)
        status, found = self.ask("find", key="N" * 27, device=self.PHONE)
        self.assertEqual((200, me["invite"], 5, 1), (status, found["invite"], found["guests"], found["months"]))
        self.assertGreater(found["until"], self.time)
        self.assertEqual(200, self.ask("open", key="N" * 27, device=self.PHONE)[0])

    def test_rescue_code_moves_everything_once(self):
        me = self.sponsor()
        self.bring(me["invite"], 5)
        until = self.sponsor()["until"]
        self.sponsor("L" * 27, "b" * 32)
        status, moved = self.ask("move", key=self.KEY, device="b" * 32)
        self.assertEqual((200, until, me["invite"]), (status, moved["until"], moved["invite"]))
        self.assertEqual(409, self.ask("open", key=self.KEY, device=self.PHONE)[0])
        self.assertEqual(429, self.ask("move", key=self.KEY, device="c" * 32)[0])
        self.time += 31 * 86400
        self.assertEqual(200, self.ask("move", key=self.KEY, device="c" * 32)[0])
        self.assertEqual(404, self.ask("move", key="Z" * 27, device="d" * 32)[0])
        busy = self.sponsor("P" * 27, "e" * 32)
        self.bring(busy["invite"], 1, 50)
        self.time += 31 * 86400
        self.assertEqual(409, self.ask("move", key=self.KEY, device="e" * 32)[0], "ses propres filleuls seraient perdus")

    def test_time_adds_to_a_site_code_both_ways(self):
        store.REFERRALS.clock = lambda: int(time.time())
        install = "f" * 32
        code_end = store.redeem(store.create_unlock(3, ""), install)[1]["until"]
        me = self.sponsor()
        self.bring(me["invite"], 5)
        until = self.ask("open", key=self.KEY, device=self.PHONE, install=install)[1]["until"]
        self.assertEqual(self.after(1, code_end), until)
        self.assertEqual(self.after(1, until), store.redeem(store.create_unlock(1, ""), "1" * 32, self.PHONE)[1]["until"])

    def test_closed_by_default(self):
        os.unlink(store.REFERRALS.path)
        self.assertEqual(403, self.ask("open", key=self.KEY, device=self.PHONE)[0])
        self.assertFalse(json.loads(self.call("GET", "/apk/referral/rules")[1])["open"])
        self.rules()
        me = self.sponsor()
        self.rules(is_open=False)
        self.assertEqual(200, self.ask("open", key=self.KEY, device=self.PHONE)[0], "les inscrits continuent")
        self.bring(me["invite"], 1)

    def test_blocked_sponsor_loses_it_all(self):
        me = self.sponsor()
        self.bring(me["invite"], 5)
        self.sponsor()
        cookie = self.login()
        self.assertEqual(200, self.call("POST", "/adminluma/parrains/block", {"id": me["invite"]}, cookie)[0])
        s = self.sponsor()
        self.assertEqual((True, 0), (s["blocked"], s["until"]))
        self.assertEqual(404, self.ask("join", invite=me["invite"], device="9" * 32)[0])
        self.assertTrue(self.sponsor("N" * 27)["blocked"], "réinstaller ne débloque pas")
        self.call("POST", "/adminluma/parrains/unblock", {"id": me["invite"]}, cookie)
        self.assertGreater(self.sponsor()["until"], self.time)
        self.assertEqual(400, self.call("POST", "/adminluma/parrains/block", {"id": "x"}, cookie)[0])

    def test_a_sponsor_can_be_forgotten(self):
        me = self.sponsor()
        self.bring(me["invite"], 5)
        cookie = self.login()
        self.assertEqual(400, self.call("POST", "/adminluma/parrains/forget", {"id": "x" * 12}, cookie)[0])
        self.assertEqual(200, self.call("POST", "/adminluma/parrains/forget", {"id": "https://iroluma.deloffre.fr/i/#" + me["invite"]}, cookie)[0])
        self.assertEqual(404, self.ask("find", key=self.KEY, device=self.PHONE)[0])
        self.assertEqual(404, self.ask("join", invite=me["invite"], device="9" * 32)[0])
        with store.REFERRALS.db() as c:
            self.assertEqual([0, 0, 0], [c.execute(f"SELECT COUNT(*) FROM {t}").fetchone()[0] for t in ("sponsors", "keys", "views")])
        self.assertEqual(0, self.sponsor()["guests"], "on peut recommencer, à zéro")

    def test_one_network_cannot_bring_a_crowd(self):
        me = self.sponsor()
        answers = [self.ask("join", invite=me["invite"], device=f"{i:032x}")[0] for i in range(7)]
        self.assertEqual([200] * 5 + [429] * 2, answers)
        self.assertEqual(200, self.ask("join", invite=self.sponsor("L" * 27, "b" * 32)["invite"], device="9" * 32)[0])

    def test_refuses_invalid_requests(self):
        for action, data in (("open", {}), ("open", {"key": "x", "device": self.PHONE}), ("open", {"key": self.KEY, "device": 3}), ("join", {"invite": "' OR 1=1 --", "device": self.PHONE}),
                             ("valid", {"device": None}), ("state", {"view": ["K"]}), ("state", {"key": self.KEY}), ("find", {"key": self.KEY}), ("open", {"key": self.KEY, "device": self.PHONE, "install": "x"})):
            self.assertEqual(400, self.ask(action, **data)[0], (action, data))
        self.assertEqual(404, self.ask("nothing", key=self.KEY)[0])
        self.assertEqual(404, self.ask("state", view="Z" * 27)[0])
        self.assertEqual(404, self.ask("join", invite="A" * 12, device=self.PHONE)[0])

    def test_nothing_readable_is_stored(self):
        me = self.sponsor()
        self.bring(me["invite"], 1)
        with open(store.REFERRALS.path, "rb") as f:
            data = f.read()
        for secret in (self.KEY, view_of(self.KEY), self.PHONE, f"{0:032x}", "127.0.0.1"):
            self.assertNotIn(secret.encode(), data)

    def test_admin_changes_the_rules(self):
        cookie = self.login()
        form = {"g0": 4, "m0": 2, "g1": 20, "m1": 12, "days": 10}
        self.assertEqual(200, self.call("POST", "/adminluma/parrains/rules", form, cookie)[0])
        self.assertEqual({"open": False, "tiers": [[4, 2], [20, 12]], "guestDays": 10}, json.loads(self.call("GET", "/apk/referral/rules")[1]))
        for wrong in ({"g1": 3}, {"m1": 1}, {"m1": 13}, {"days": 99}, {"g0": "abc"}, {"m0": ""}):
            self.assertEqual(400, self.call("POST", "/adminluma/parrains/rules", {**form, **wrong}, cookie)[0], wrong)
        self.assertEqual([[4, 2], [20, 12]], json.loads(self.call("GET", "/apk/referral/rules")[1])["tiers"])
        page = self.call("GET", "/adminluma/parrains/", cookie=cookie)
        self.assertEqual(200, page[0])
        self.assertIn('value="20"', page[1])

    def test_admin_needs_a_login(self):
        self.assertEqual(303, self.call("GET", "/adminluma/parrains/")[0])
        for action in ("rules", "block", "unblock", "forget"):
            self.assertEqual(403, self.call("POST", f"/adminluma/parrains/{action}", {"id": "x"})[0])

    def test_damaged_file_is_left_alone(self):
        with open(store.REFERRALS.path, "w") as f:
            f.write("ceci n'est pas une base, " * 50)
        self.assertEqual(503, self.ask("open", key=self.KEY, device=self.PHONE)[0])
        self.assertEqual(503, self.call("GET", "/apk/referral/rules")[0])
        self.assertEqual(503, self.call("GET", "/adminluma/parrains/", cookie=self.login())[0])

    def test_simultaneous_requests_count_once(self):
        me = self.sponsor()
        self.bring(me["invite"], 1, valid=False)
        threads = [threading.Thread(target=lambda: self.ask("valid", device=f"{0:032x}")) for _ in range(10)]
        for x in threads:
            x.start()
        for x in threads:
            x.join()
        self.assertEqual((1, 0), (self.sponsor()["guests"], self.sponsor()["pending"]))


def png(width, height, tail=b""):
    """Une vraie image PNG, transparente. [tail] change son contenu, donc son nom."""
    def chunk(kind, data):
        return len(data).to_bytes(4, "big") + kind + data + zlib.crc32(kind + data).to_bytes(4, "big")
    head = width.to_bytes(4, "big") + height.to_bytes(4, "big") + b"\x08\x06\x00\x00\x00"
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", head) + chunk(b"IDAT", zlib.compress((b"\0" + b"\0" * width * 4) * height)) + chunk(b"tEXt", b"n\0" + tail) + chunk(b"IEND", b"")


class SeasonFilms(Unlocks):
    """Pellicules du moment. Hérite des outils d'appel, pas des essais déjà faits."""
    def setUp(self):
        super().setUp()
        for f in (store.FILMS.path,):
            if os.path.exists(f):
                os.unlink(f)
        self.cookie = self.login()

    def send(self, action, body, cookie=True):
        c = http.client.HTTPConnection("127.0.0.1", self.server.server_port, timeout=5)
        c.request("POST", f"/adminluma/pellicules/{action}", body, {"Cookie": self.cookie} if cookie else {})
        r = c.getresponse()
        answer = json.loads(r.read())
        c.close()
        return r.status, answer

    def catalog(self):
        status, body, _ = self.call("GET", "/apk/films.json")
        self.assertEqual(200, status)
        return json.loads(body)

    def film(self, begin=0, end=10, **more):
        day = date.today()
        doc = json.loads(json.dumps(store.FILMS.model_list()[0]["doc"]))
        name = self.send("image", png(300, 400))[1]["file"]
        doc["cartridge"].update(images={"en": name}, art={"en": name}, texts=[])
        doc["cards"] = [{"shape": "R3_4", "width": 300, "height": 400, "cells": [{"x": 10, "y": 10, "w": 200, "h": 260}], "shots": 1, "images": {"en": name}, "art": {"en": name}}]
        doc.update({"from": (day + timedelta(days=begin)).isoformat(), "until": (day + timedelta(days=end)).isoformat()}, **more)
        return doc

    def test_a_film_goes_from_the_editor_to_the_phones(self):
        doc = self.film()
        status, answer = self.send("save", json.dumps({"id": "", "doc": doc, "state": "draft"}))
        self.assertEqual(200, status, answer)
        key = answer["id"]
        self.assertRegex(key, r"^ev-christmas-20\d\d$")
        self.assertEqual([], self.catalog()["films"])  # un brouillon ne sort jamais
        self.assertEqual(200, self.call("POST", "/adminluma/pellicules/state", {"id": key, "state": "on"}, self.cookie)[0])
        got = self.catalog()
        self.assertEqual([key], [f["film"]["id"] for f in got["films"]])
        card = got["films"][0]["film"]["cards"][0]
        self.assertEqual("R3_4", card["shape"])
        name = card["art"]["values"]["en"]
        self.assertEqual(len(png(300, 400)), got["files"][name])
        c = http.client.HTTPConnection("127.0.0.1", self.server.server_port, timeout=5)
        c.request("GET", f"/apk/films/{name}")
        r = c.getresponse()
        self.assertEqual((200, "image/png", png(300, 400)), (r.status, r.headers["Content-Type"], r.read()))
        self.assertIn("immutable", r.headers["Cache-Control"])
        c.close()
        self.call("POST", "/adminluma/pellicules/state", {"id": key, "state": "off"}, self.cookie)
        self.assertEqual([], self.catalog()["films"])

    def trial(self, code):
        c = http.client.HTTPConnection("127.0.0.1", self.server.server_port, timeout=5)
        c.request("GET", "/apk/trial.json", headers={"X-Iroluma-Trial": code} if code is not None else {})
        r = c.getresponse()
        out = r.status, json.loads(r.read())
        c.close()
        return out

    def test_trial_phones_see_everything_the_latest_first(self):
        keys = []
        for name, state, begin, end in (("Vieille", "off", -400, -300), ("Loin", "draft", 300, 310), ("Active", "on", 0, 5)):
            status, answer = self.send("save", json.dumps({"id": "", "doc": self.film(begin, end, names={"en": name}), "state": state}))
            self.assertEqual(200, status, answer)
            keys.append(answer["id"])
        page = self.call("GET", "/adminluma/pellicules/", cookie=self.cookie)[1]
        self.assertIn("QR Code du mode essai", page)
        code = store.FILMS.trial_code()
        self.assertRegex(code, r"^[A-Za-z0-9_-]{27}$")
        for bad in (None, "", "faux", code[:-1]):
            self.assertEqual(403, self.trial(bad)[0], bad)
        with store.FILMS.db() as c:  # la première enregistrée est la dernière modifiée
            for key, at in zip(keys, (300, 100, 200)):
                c.execute("UPDATE films SET at=? WHERE id=?", (at, key))
        status, got = self.trial(code)
        ids = [f["film"]["id"] for f in got["films"]]
        self.assertEqual((200, [keys[0], keys[2], keys[1]]), (status, ids[:3]))
        self.assertEqual(3 + len(store.FILMS.model_list()) - len(store.FILMS.beta_models()), len(ids))  # puis les modèles, sans les cadres de testeurs
        self.assertEqual({("2020-01-01", "2099-12-31", False)}, {(f["from"], f["until"], f["showEnd"]) for f in got["films"]})
        for f in got["files"]:
            self.assertEqual(200, self.call_status(f"/apk/films/{f}"))
        self.assertEqual([keys[2]], [f["film"]["id"] for f in self.catalog()["films"]])  # les autres téléphones n'y gagnent rien
        # Un modèle déjà repris ne se montre pas deux fois.
        self.call("POST", "/adminluma/pellicules/model", {"id": "football"}, self.cookie)
        self.assertEqual(len(ids), len(self.trial(code)[1]["films"]))
        self.assertEqual(403, self.call("POST", "/adminluma/pellicules/trial", {})[0])
        self.assertEqual(200, self.call("POST", "/adminluma/pellicules/trial", {}, self.cookie)[0])
        self.assertEqual(403, self.trial(code)[0])

    def test_dates_and_days_ahead(self):
        for begin, end, seen in ((0, 0, True), (5, 9, True), (20, 30, False), (-9, -3, False), (-9, -1, True)):
            status, answer = self.send("save", json.dumps({"id": "", "doc": self.film(begin, end), "state": "on"}))
            self.assertEqual(200, status, answer)
            self.assertEqual(seen, answer["id"] in [f["film"]["id"] for f in self.catalog()["films"]], (begin, end))
        self.call("POST", "/adminluma/pellicules/settings", {"lead": 30, "hide_jade-400": 1, "hide_original": 1, "hide_inconnue": 1}, self.cookie)
        self.assertEqual(4, len(self.catalog()["films"]))
        self.assertEqual(["jade-400"], self.catalog()["hidden"])

    def test_what_is_wrong_is_refused_with_a_sentence(self):
        good = self.film()
        for change in ({"until": "2020-01-01"}, {"from": "bientôt"}, {"names": {"fr": "Noël"}}, {"look": {"grain": {"amount": 9}}}, {"sound": "PAF"}, {"countdown": True},
                       {"cards": [{**good["cards"][0], "cells": []}]}, {"cards": [{**good["cards"][0], "cells": [{"x": 200, "y": 0, "w": 200, "h": 90}]}]},
                       {"cards": [{**good["cards"][0], "art": {"fr": good["cartridge"]["art"]["en"]}}]}, {"cards": good["cards"] * 2}, {"cards": [{**good["cards"][0], "art": {"en": "../../app.py"}}]},
                       {"cards": [{**good["cards"][0], "art": {"en": "0" * 64 + ".png"}}]}):
            status, answer = self.send("save", json.dumps({"id": "", "doc": {**good, **change}, "state": "on"}))
            self.assertEqual(400, status, change)
            self.assertTrue(answer["error"].endswith("."), answer)
        for bad in (b"<svg/>", b"[]", png(8, 8), png(5000, 20)):
            self.assertEqual(400, self.send("image", bad)[0])
        self.assertEqual(400, self.send("save", "[1]")[0])
        self.assertEqual([], self.catalog()["films"])

    def test_only_the_administrator(self):
        self.assertEqual(403, self.send("image", png(300, 400), cookie=False)[0])
        self.assertEqual(403, self.send("save", "{}", cookie=False)[0])
        self.assertEqual(303, self.call("GET", "/adminluma/pellicules/")[0])
        self.assertEqual(303, self.call("GET", "/adminluma/pellicules/editer")[0])
        self.assertEqual(403, self.call("POST", "/adminluma/pellicules/delete", {"id": "x"})[0])
        self.assertEqual(404, self.call_status("/apk/films/../films.db"))
        self.assertEqual(404, self.call_status("/apk/films/films.db"))

    def test_a_model_starts_once_and_stays_where_it_is_put(self):
        """« Ocean Drive » s'active seul à sa mise en ligne, puis obéit à l'administration, redémarrages compris."""
        with tempfile.TemporaryDirectory() as folder:
            films = Films(os.path.join(folder, "films.db"), os.path.join(folder, "films"), store.FILMS.models)
            films.start()
            it, = films.every()
            self.assertEqual(("ev-ocean-drive-2027", "on"), (it["id"], it["state"]))
            sent = [f["film"]["id"] for f in films.catalog(date(2027, 1, 2))["films"]]
            self.assertEqual(["ev-ocean-drive-2027"], sent)
            self.assertEqual(2, len(it["doc"]["cards"][0]["cells"]))
            films.set_state(it["id"], "off")
            films.start()
            self.assertEqual(["off"], [f["state"] for f in films.every()])
            self.assertEqual([], films.catalog(date(2027, 1, 2))["films"])
            films.delete(it["id"])
            films.start()
            self.assertEqual([], films.every())

    def test_models_copy_and_cleaning(self):
        for m in store.FILMS.model_list():
            self.assertEqual(200, self.call("POST", "/adminluma/pellicules/model", {"id": m["id"]}, self.cookie)[0])
        films = store.FILMS.every()
        self.assertEqual({"draft"}, {f["state"] for f in films})
        self.assertEqual(17, len(films))
        page = self.call("GET", "/adminluma/pellicules/", cookie=self.cookie)[1]
        self.assertIn("Minuit", page)
        key = films[0]["id"]
        self.assertEqual(200, self.call("GET", f"/adminluma/pellicules/editer?id={key}", cookie=self.cookie)[0])
        self.assertEqual(200, self.call("POST", "/adminluma/pellicules/duplicate", {"id": key}, self.cookie)[0])
        self.assertEqual(18, len(store.FILMS.every()))
        old = time.time() - 2 * 86400
        for name in os.listdir(store.FILMS.folder):
            os.utime(os.path.join(store.FILMS.folder, name), (old, old))
        for f in store.FILMS.every()[1:]:
            self.call("POST", "/adminluma/pellicules/delete", {"id": f["id"]}, self.cookie)
        left = store.FILMS.every()
        self.assertEqual(files_of(left[0]["doc"]), set(os.listdir(store.FILMS.folder)))

    def test_the_editor_never_closes_its_own_script(self):
        key = store.FILMS.save("", {**self.film(), "names": {"en": "</script><b>"}}, "draft")
        page = self.call("GET", f"/adminluma/pellicules/editer?id={key}", cookie=self.cookie)[1]
        self.assertNotIn("</script><b>", page)

    def test_the_shipped_films_are_up_to_date(self):
        sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "tools"))
        import gen_site_films
        with open(gen_site_films.OUT, encoding="utf-8") as f:
            self.assertEqual(gen_site_films.build(), f.read(), "python3 tools/gen_site_films.py")
        # Le même fichier est lu par les essais de l'application : les deux côtés parlent bien la même langue.
        with open(gen_site_films.SAMPLE, encoding="utf-8") as f:
            self.assertEqual(gen_site_films.sample(), f.read(), "python3 tools/gen_site_films.py")


# Les essais hérités ont déjà tourné dans leur propre classe.
for _name in [n for n in dir(Unlocks) if n.startswith("test_")]:
    setattr(SeasonFilms, _name, None)


class BetaTests(Unlocks):
    """Bêta-test : inscription, suivi, tickets et pannes."""
    KEY, PHONE = "K" * 27, "a" * 32

    def setUp(self):
        super().setUp()
        store.REFERRAL_TRIES.clear()
        for f in (store.BETA.path, store.TICKETS.path):
            if os.path.exists(f):
                os.unlink(f)
        self.time = int(time.time())
        store.BETA.clock = store.TICKETS.clock = lambda: self.time
        self.cookie = self.login()

    def tearDown(self):
        store.BETA.clock = store.TICKETS.clock = lambda: int(time.time())

    def day(self, after=0):
        return (datetime.fromtimestamp(self.time).date() + timedelta(days=after)).isoformat()

    def ask(self, action, **data):
        c = http.client.HTTPConnection("127.0.0.1", self.server.server_port, timeout=5)
        c.request("POST", f"/apk/beta/{action}", json.dumps(data))
        r = c.getresponse()
        answer = json.loads(r.read())
        c.close()
        return r.status, answer

    def admin(self, action, **form):
        return self.call("POST", f"/adminluma/beta/{action}", form or {"id": ""}, self.cookie)[:2]

    def see(self, path=""):
        status, body, _ = self.call("GET", f"/adminluma/beta/{path}", cookie=self.cookie)
        return status, body

    def start(self, first=0, last=30, **more):
        status, body = self.admin("open", name="Mars", first=self.day(first), last=self.day(last), **more)
        self.assertEqual(200, status)
        return re.search(r"/beta/#([A-Za-z0-9_-]{27})", body)[1]

    def join(self, code, key=KEY, phone=PHONE, name="Camille"):
        return self.ask("join", code=code, key=key, device=phone, name=name, about={"version": "0.1.0 (90)", "model": "Pixel 9", "system": "Android 16", "language": "fr"})

    @staticmethod
    def error(n, title="IllegalStateException", detail="at com.iroluma.app.X.run(X.kt:12)", **more):
        return {"id": f"{n:032x}", "at": 1, "kind": "crash", "title": title, "detail": detail, "journal": "écran Settings", "version": "90", **more}

    @staticmethod
    def ticket(n, subject="Le zoom saute", message="Entre 1x et 2x", **more):
        return {"id": f"{n:032x}", "at": 1, "kind": "bug", "subject": subject, "message": message, "version": "0.1.0 (90)", **more}

    def test_a_phone_joins_reports_and_leaves(self):
        code = self.start(premium="1")
        self.assertEqual(404, self.join("x" * 27)[0])
        status, card = self.join(code)
        self.assertEqual((200, "Mars", True), (status, card["name"], card["premium"]))
        self.assertEqual(self.day(31), datetime.fromtimestamp(card["until"]).date().isoformat())
        day = {"day": self.day(), "opens": 2, "seconds": 300, "photos": 4, "videos": 1}
        for _ in range(2):
            # Réponse perdue en route : le même envoi ne compte pas deux fois.
            status, answer = self.ask("sync", key=self.KEY, about={"version": "0.1.0 (91)", "model": "Pixel 9", "system": "Android 16", "language": "fr"}, days=[day], errors=[self.error(1)], tickets=[self.ticket(1)])
            self.assertEqual((200, [f"{1:032x}"]), (status, answer["tickets"]))
        phone = store.BETA.phones(1)[0]
        self.assertEqual((2, 300, 4, 1, 1, "0.1.0 (91)"), tuple(phone[n] for n in ("opens", "seconds", "photos", "videos", "errors", "version")))
        self.assertEqual(1, len(store.TICKETS.listing()))
        # Réinstallée, l'application a une autre clé et repart de zéro : c'est le même téléphone, ses totaux s'ajoutent.
        self.assertEqual(200, self.join(code, key="R" * 27)[0])
        self.assertEqual(410, self.ask("sync", key=self.KEY)[0])
        self.ask("sync", key="R" * 27, days=[{**day, "opens": 1}])
        self.assertEqual([3], [p["opens"] for p in store.BETA.phones(1)])
        self.assertEqual(200, self.ask("leave", key="R" * 27)[0])
        self.assertEqual([], store.BETA.phones(1))
        self.assertEqual([], store.BETA.troubles())
        left = store.TICKETS.listing()[0]
        self.assertEqual(("Le zoom saute", "", ""), (left["subject"], left["name"], left["phone"]))

    def test_one_period_at_a_time_and_everyone_starts_again(self):
        code = self.start()
        self.join(code)
        self.assertIn("déjà ouverte", self.admin("open", name="Avril", first=self.day(), last=self.day(5))[1])
        self.assertEqual(200, self.admin("renew")[0])
        self.assertEqual(404, self.join(code, key="B" * 27, phone="b" * 32)[0], "l'ancien QR Code n'inscrit plus personne")
        self.assertEqual(200, self.ask("sync", key=self.KEY)[0], "les inscrits restent")
        self.admin("change", name="Mars", first=self.day(), last=self.day(2))
        self.assertEqual(self.day(3), datetime.fromtimestamp(self.ask("sync", key=self.KEY)[1]["until"]).date().isoformat())
        self.assertEqual(200, self.admin("close")[0])
        self.assertEqual(410, self.ask("sync", key=self.KEY, tickets=[self.ticket(1)])[0])
        self.assertEqual([], store.TICKETS.listing())
        following = self.start()
        self.assertEqual(410, self.ask("sync", key=self.KEY)[0], "un ancien testeur doit filmer le nouveau code")
        self.assertEqual(200, self.join(following)[0])
        # La date passée, la période se ferme seule.
        self.time += 32 * 86400
        self.assertEqual(410, self.ask("sync", key=self.KEY)[0])
        self.assertIn("Ouvrir une période", self.see()[1])
        self.assertIn("Camille", self.see("?periode=2")[1])

    def test_a_planned_period_waits_for_its_day(self):
        code = self.start(first=2, last=5)
        self.assertEqual(409, self.join(code)[0])
        self.time += 2 * 86400
        self.assertEqual(200, self.join(code)[0])
        for form in ({"name": ""}, {"first": "hier"}, {"first": self.day(4), "last": self.day(3)}, {"last": self.day(500)}):
            self.assertEqual(400, self.admin("change", **{"name": "Mars", "first": self.day(), "last": self.day(3), **form})[0], form)

    def test_an_excluded_phone_cannot_come_back(self):
        code = self.start()
        self.join(code)
        key = store.BETA.phones(1)[0]["id"]
        self.assertIn("Exclu", self.admin("exclude", id=key)[1])
        self.assertEqual(410, self.ask("sync", key=self.KEY)[0])
        self.assertEqual(403, self.join(code, key="B" * 27)[0], "même réinstallée")
        self.admin("readmit", id=key)
        self.assertEqual(200, self.join(code, key="B" * 27)[0])
        self.admin("forget", id=key)
        self.assertEqual(410, self.ask("sync", key="B" * 27)[0])
        self.assertEqual(400, self.admin("exclude", id=key)[0])

    def use(self, key, days, messages, first=1):
        self.ask("sync", key=key, days=[{"day": self.day(-d), "opens": 1, "seconds": 60, "photos": 0, "videos": 0} for d in range(days)], tickets=[self.ticket(first + n) for n in range(messages)])

    def test_the_frame_goes_to_those_who_really_tested(self):
        """Trois jours d'usage et un message, pas l'un ou l'autre ; et seulement la période finie, le cadre activé."""
        code, keys = self.start(), ["A" * 27, "B" * 27, "C" * 27, "D" * 27]
        for i, (key, days, messages) in enumerate(zip(keys, (3, 3, 2, 4), (1, 0, 2, 1))):
            self.assertEqual(200, self.join(code, key=key, phone=f"{i:032x}", name=f"Testeur {i}")[0])
            self.use(key, days, messages, 10 * i)
        self.admin("exclude", id=next(p["id"] for p in store.BETA.phones(1) if p["name"] == "Testeur 3"))
        page = self.see()[1]
        for said in ("Mérite le cadre", "Il manque 1 message pour le cadre", "Il manque 1 jour pour le cadre", "Cuir noir"):
            self.assertIn(said, page)
        status, _, headers = self.call("POST", "/adminluma/beta/frame", {"id": "beta-noir", "period": "1"}, self.cookie)
        self.assertEqual((303, "/adminluma/pellicules/editer?id=ev-vip-mars"), (status, dict(headers)["Location"]))
        self.assertEqual(400, self.admin("frame", id="christmas", period="1")[0], "un cadre de tout le monde n'est pas un cadeau")
        doc = store.FILMS.get("ev-vip-mars")["doc"]
        self.assertEqual(["Mars", self.day()[:4]], [t["words"]["en"] for t in doc["cards"][0]["texts"][1:3]])
        self.assertEqual(202, self.ask("gift", key=keys[0])[0], "la période court encore")
        self.assertIn("Pas encore prêt", self.see()[1])
        self.admin("close")
        self.assertEqual(202, self.ask("gift", key=keys[0])[0], "cadre en brouillon")
        store.FILMS.set_state("ev-vip-mars", "on")
        status, answer = self.ask("gift", key=keys[0])
        self.assertEqual((200, "VIP Mars"), (status, answer["film"]["name"]))
        name = answer["film"]["cards"][0]["art"]["values"]["en"]
        self.assertIn(name, answer["files"])
        self.assertEqual(200, self.call_status(f"/apk/films/{name}"))
        self.assertEqual([404, 404, 404, 404], [self.ask("gift", key=k)[0] for k in (*keys[1:], "Z" * 27)])
        self.assertIn("Cadre reçu", self.see("?periode=1")[1])
        # Ni dans la liste publique, ni au retour d'une nouvelle période ; il reste dû à l'ancienne clé.
        self.assertNotIn("ev-vip-mars", [f["film"]["id"] for f in store.FILMS.catalog(date.today())["films"]])
        self.start()
        self.assertEqual(200, self.ask("gift", key=keys[0])[0])
        self.assertIn("Réservés aux bêta-testeurs", self.call("GET", "/adminluma/pellicules/", cookie=self.cookie)[1])
        store.FILMS.delete("ev-vip-mars")
        self.assertEqual(202, self.ask("gift", key=keys[0])[0])

    def test_the_first_beta_base_is_completed(self):
        """La base mise en ligne avant les cadres s'ouvre et se complète seule."""
        with tempfile.TemporaryDirectory() as folder:
            path = os.path.join(folder, "beta.db")
            old = beta.SCHEMA
            for cut in (", frame TEXT NOT NULL DEFAULT ''", " given INTEGER NOT NULL DEFAULT 0,"):
                self.assertIn(cut, old)
                old = old.replace(cut, "")
            with contextlib.closing(sqlite3.connect(path)) as c:
                c.executescript(old)
            b = beta.Beta(path, lambda: self.time)
            b.open("Mars", self.day(), self.day(3), False)
            self.assertEqual(200, b.join(b.period()["code"], self.KEY, self.PHONE, "Lou", {})[0])
            self.assertEqual(0, b.phones(1)[0]["given"])

    def test_tickets_are_followed_to_the_end(self):
        self.join(self.start())
        self.ask("sync", key=self.KEY, tickets=[self.ticket(1), self.ticket(2, "", "Un fond <b>vert</b>\nSVP", kind="magie"), self.ticket(3, "", " "), {"id": "x"}])
        body = self.see("messages")[1]
        self.assertIn("Messages (2)", body)
        self.assertIn("&lt;b&gt;vert", body)
        self.assertNotIn("<b>vert", body)
        self.assertIn("Camille", self.see("ticket?id=1")[1])
        status, body = self.admin("update", id="1", state="doing", kind="change", fixed="", note="Vu aussi <ici>")
        self.assertEqual(200, status)
        for said in ("Nouveau → En cours", "Type : Bug → Évolution", "Vu aussi &lt;ici&gt;"):
            self.assertIn(said, body)
        self.admin("update", id="1", state="done", kind="change", fixed="92", note="")
        self.assertNotIn("Le zoom saute", self.see("messages")[1], "résolu : hors de la liste à traiter")
        self.assertIn("corrigé en 92", self.see("messages?etat=done")[1])
        self.assertIn("Le zoom saute", self.see("messages?etat=tous&type=change")[1])
        self.admin("update", id="2", state="closed", kind="other", fixed="", note="")
        self.assertEqual(400, self.admin("update", id="2", state="ailleurs", kind="bug")[0])
        status, body = self.admin("create", kind="idea", subject="Mode pluie", message="é" * 2000)
        self.assertEqual(200, status)
        self.assertIn("é" * 2000, body)
        text = self.see("a-traiter.txt")[1]
        self.assertIn("Mode pluie", text)
        self.assertNotIn("Camille", text)
        self.assertNotIn("Le zoom saute", text)
        self.admin("delete", id="1")
        self.assertEqual(404, self.see("ticket?id=1")[0])

    def test_the_same_breakdown_is_listed_once(self):
        code = self.start()
        self.join(code)
        self.join(code, key="B" * 27, phone="b" * 32, name="Lou")
        self.ask("sync", key=self.KEY, errors=[self.error(1), self.error(2, detail="at com.iroluma.app.X.run(X.kt:14)"), self.error(3, title="<script>"), self.error(4, kind="autre")])
        self.ask("sync", key="B" * 27, errors=[self.error(5)])
        found = store.BETA.troubles()
        self.assertEqual([(3, 2), (1, 1)], sorted(((t["times"], t["phones"]) for t in found), reverse=True))
        self.assertNotIn("<script>", self.see("pannes")[1])
        sign = next(t["sign"] for t in found if t["times"] == 3)
        self.assertIn("écran Settings", self.see(f"panne?id={sign}")[1])
        self.admin("from-trouble", id=sign)
        self.admin("from-trouble", id=sign)
        self.assertEqual(["IllegalStateException"], [t["subject"] for t in store.TICKETS.listing("todo")], "un seul ticket par panne")
        self.assertIn("Voir le ticket", self.see(f"panne?id={sign}")[1])

    def test_old_figures_disappear(self):
        self.join(self.start(last=1))
        self.ask("sync", key=self.KEY, errors=[self.error(1)], tickets=[self.ticket(1)])
        self.time += 80 * 86400
        store.BETA.clean_up()
        self.assertEqual(1, len(store.BETA.phones(1)))
        self.time += 20 * 86400
        store.BETA.clean_up()
        self.assertEqual(([], []), (store.BETA.phones(1), store.BETA.troubles()))
        self.assertEqual(1, len(store.TICKETS.listing()))

    def test_beta_refuses_what_it_cannot_read(self):
        code = self.start()
        for action, data in (("join", {}), ("join", {"code": code, "key": self.KEY}), ("join", {"code": code, "key": 3, "device": self.PHONE}), ("sync", {"key": "court"}), ("leave", {})):
            self.assertEqual(400, self.ask(action, **data)[0], data)
        self.join(code)
        for odd in ("texte", 3, [1, None, {"id": 5}, {"day": "x"}], {"a": 1}):
            self.assertEqual(200, self.ask("sync", key=self.KEY, about=odd, days=odd, errors=odd, tickets=odd)[0], odd)
        self.assertEqual(404, self.call("GET", "/apk/beta/join")[0])
        with open(store.BETA.path, "rb") as f:
            kept = f.read()
        for secret in (self.KEY, self.PHONE):
            self.assertNotIn(secret.encode(), kept)

    def test_beta_belongs_to_the_administrator(self):
        self.start()
        for path in ("", "messages", "a-traiter.txt", "pannes"):
            self.assertEqual(303, self.call("GET", f"/adminluma/beta/{path}")[0])
        for action in ("open", "close", "update", "delete"):
            self.assertEqual(403, self.call("POST", f"/adminluma/beta/{action}", {"id": "1"})[0])
        self.assertIsNotNone(store.BETA.period())


if __name__ == "__main__":
    unittest.main()
