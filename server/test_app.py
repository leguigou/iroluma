"""python3 -m unittest server/test_app.py — service lancé sur un port libre, données temporaires."""
import http.client
import json
import os
import re
import sys
import tempfile
import threading
import unittest
from urllib.parse import urlencode

os.environ.update(DATA_DIR=tempfile.mkdtemp(), ADMIN_TOKEN="jeton-de-test", APK_PUBLIC="1", UNLOCK_CODE="")
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import app  # noqa: E402


class Unlocks(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.server = app.ThreadingHTTPServer(("127.0.0.1", 0), app.Handler)
        threading.Thread(target=cls.server.serve_forever, daemon=True).start()

    @classmethod
    def tearDownClass(cls):
        cls.server.shutdown()
        cls.server.server_close()

    def setUp(self):
        app.ADMIN_TRIES.clear()
        if os.path.exists(app.UNLOCKS_FILE):
            os.unlink(app.UNLOCKS_FILE)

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
        token = app.create_unlock(3, "x")
        status, first = self.redeem(token)
        self.assertEqual(200, status)
        expected = app.add_months(app.now(), 3).timestamp()
        self.assertAlmostEqual(expected, first["until"], delta=5)
        self.assertEqual((409, {"error": "code deja utilise"}), self.redeem(token, "b" * 32))
        # Réponse perdue en route : le même téléphone la retrouve, sans gagner de temps.
        self.assertEqual((200, first), self.redeem(token))

    def test_only_one_phone_wins_a_race(self):
        token = app.create_unlock(1, "")
        results = []
        threads = [threading.Thread(target=lambda i=i: results.append(self.redeem(token, f"{i:032x}")[0])) for i in range(12)]
        for x in threads:
            x.start()
        for x in threads:
            x.join()
        self.assertEqual([200] + [409] * 11, sorted(results))

    def test_second_code_extends(self):
        first = self.redeem(app.create_unlock(1, ""))[1]["until"]
        second = self.redeem(app.create_unlock(12, ""))[1]["until"]
        self.assertGreater(second - first, 364 * 86400)
        self.assertLess(self.redeem(app.create_unlock(1, ""), "c" * 32)[1]["until"], first + 60)

    def test_page_shows_code_once_and_cancels(self):
        body = self.create(6, "<b>Test</b>")
        self.assertIn("&lt;b&gt;Test", body)
        self.assertNotIn("<b>Test", body)
        cookie = self.login()
        again = self.call("GET", "/adminluma/", cookie=cookie)[1]
        self.assertNotIn("data:image", again)
        key = re.search(r'name="id" value="([0-9a-f]{64})"', again).group(1)
        self.assertEqual(200, self.call("POST", "/adminluma/cancel", {"id": key}, cookie)[0])
        token = app.create_unlock(1, "")
        self.redeem(token)
        self.assertEqual(409, self.call("POST", "/adminluma/cancel", {"id": app.digest_of(token)}, cookie)[0])

    def test_secret_is_never_stored(self):
        token = app.create_unlock(1, "")
        with open(app.UNLOCKS_FILE) as f:
            self.assertNotIn(token, f.read())

    def test_refuses_invalid_requests(self):
        self.assertEqual(404, self.redeem("A" * 27)[0])
        for token, device in (("court", "a" * 32), ("A" * 27, "x"), (None, "a" * 32), (["A"], {})):
            self.assertEqual(400, self.redeem(token, device)[0])
        self.assertEqual(400, self.call("POST", "/apk/redeem", {"code": "x"})[0])
        cookie = self.login()
        for months in ("0", "2", "120", "abc"):
            self.assertEqual(400, self.call("POST", "/adminluma/create", {"months": months}, cookie)[0])

    def test_months_end_on_real_days(self):
        d = lambda *a: app.datetime(*a, tzinfo=app.timezone.utc)
        self.assertEqual(d(2027, 2, 28), app.add_months(d(2026, 11, 30), 3))
        self.assertEqual(d(2028, 2, 29), app.add_months(d(2028, 1, 31), 1))
        self.assertEqual(d(2027, 12, 30), app.add_months(d(2026, 12, 30), 12))

    def test_nothing_without_login(self):
        visitor = app.Handler.make_cookie(None)
        for cookie in (None, "iroluma_admin=9999999999.faux", f"iroluma_admin={visitor}", "iroluma_admin=\u00b2.x".encode().decode("latin-1")):
            self.assertEqual(403, self.call("POST", "/adminluma/create", {"months": 1}, cookie)[0])
            self.assertNotIn("/adminluma/create", self.call("GET", "/adminluma/", cookie=cookie)[1])
        self.assertFalse(os.path.exists(app.UNLOCKS_FILE))

    def test_wrong_password_is_limited(self):
        for _ in range(app.LOGIN_MAX_TRIES):
            self.assertEqual(403, self.call("POST", "/adminluma/login", {"code": "non"})[0])
        self.assertEqual(429, self.call("POST", "/adminluma/login", {"code": "jeton-de-test"})[0])

    def test_closed_without_password(self):
        saved, app.UNLOCK_CODE = app.UNLOCK_CODE, ""
        try:
            self.assertEqual(503, self.call("POST", "/adminluma/login", {"code": ""})[0])
            self.assertEqual(403, self.call("POST", "/adminluma/create", {"months": 1})[0])
        finally:
            app.UNLOCK_CODE = saved

    def test_damaged_file_is_left_alone(self):
        cookie = self.login()
        with open(app.UNLOCKS_FILE, "w") as f:
            f.write("{abime")
        self.assertEqual(503, self.redeem("A" * 27)[0])
        self.assertEqual(503, self.call("POST", "/adminluma/create", {"months": 1}, cookie)[0])
        self.assertEqual(503, self.call("GET", "/adminluma/", cookie=cookie)[0])
        with open(app.UNLOCKS_FILE) as f:
            self.assertEqual("{abime", f.read())

    def test_existing_pages_still_answer(self):
        self.assertEqual(200, self.call("GET", "/health")[0])
        self.assertEqual(200, self.call("GET", "/apk/")[0])
        self.assertEqual(404, self.call("GET", "/apk/latest.json")[0])


if __name__ == "__main__":
    unittest.main()
