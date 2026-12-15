"""Offline acceptance of the nest link. No device, NFC radio or live site."""
import base64
import io
import tempfile
import unittest
from pathlib import Path
from urllib.parse import urlsplit

from PIL import Image
from test_pilot import call, create_app, host, state


def picture(color):
    image = io.BytesIO()
    Image.new("RGB", (80, 54), color).save(image, "JPEG")
    return "data:image/jpeg;base64," + base64.b64encode(image.getvalue()).decode("ascii")


class PairMembers(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.db = Path(tmp.name) / "members.sqlite"
        self.app = create_app(self.db, "local-fixture-only", "sample", host)
        self.owner = self.app.test_client()
        self.member = self.app.test_client()
        self.guest = self.app.test_client()
        for who, name in [(self.owner, "建窝甲"), (self.member, "照护乙")]:
            login = call(who, "login", dict(username=name, password="local-test-only", invite="sample"))
            self.assertEqual(login.status_code, 200)
            self.assertTrue(login.json["created"])
        self.home = dict(title="离线猫窝 A", area="测试校园", placed=True, photo=picture("green"),
                         directions="仅创建人可见", op="create-a",
                         point=dict(lat=22.11321, lng=114.23212, accuracy=8, crs="GCJ02"))
        created = call(self.owner, "homes", self.home)
        self.assertEqual(created.status_code, 201)
        self.number = created.json["number"]
        self.path = "homes/" + self.number + "/"
        self.tag = "/api/" + self.path + "tag"
        self.url = self.get(self.owner, self.tag).json["url"]
        self.assertRegex(self.url, r"^https://pilot\.test/n/[0-9a-f]{18}$")
        self.link = urlsplit(self.url).path
        self.resolve = "/api/resolve/" + self.link.rsplit("/", 1)[1]

    def get(self, who, path):
        return who.get(path, base_url=host)

    def test_guest_and_member_repeated_open_never_join_score_or_gain_access(self):
        before = state(self.owner)
        self.assertEqual(before["actions"], [])
        for _ in range(2):
            for who in (self.guest, self.member):
                start = self.get(who, self.link)
                self.assertEqual((start.status_code, start.location), (302, "/nest/" + self.number))
                self.assertNotIn("Set-Cookie", start.headers)
                with self.get(who, start.location) as page:
                    self.assertEqual(page.status_code, 200)
                    self.assertNotIn("Set-Cookie", page.headers)
                    if who is self.guest:
                        self.assertIn('data-view="guest"', page.text)
                        self.assertIn('data-nest="' + self.number + '"', page.text)
                        self.assertNotIn(self.home["title"], page.text)
                        self.assertNotIn(self.home["directions"], page.text)
            for path in ("/api/state", self.resolve, self.tag, before["homes"][0]["photo"]):
                self.assertEqual(self.get(self.guest, path).status_code, 401)
            self.assertEqual(self.get(self.member, self.resolve).json, dict(number=self.number))
        for who, denied in [(self.guest, 401), (self.member, 404)]:
            self.assertEqual(self.get(who, self.tag).status_code, denied)
            self.assertEqual(call(who, self.path + "replace-tag", dict(revision=1)).status_code, denied)
        self.assertEqual(state(self.owner), before)
        self.assertEqual(self.get(self.owner, self.tag).json, dict(url=self.url))
        self.assertEqual(state(self.member)["actions"], [])
        self.assertFalse(state(self.member)["homes"][0]["mine"])

    def test_same_link_after_photo_map_change_and_cross_member_care(self):
        initial, = state(self.member)["homes"]
        initial_photo = self.get(self.member, initial["photo"]).data
        update = dict(self.home, number=self.number, revision=1, title="离线猫窝 A 新名",
                      photo=picture("red"), point=dict(self.home["point"], lat=22.55432))
        self.assertEqual(call(self.owner, "homes", update).status_code, 200)
        home, = state(self.member)["homes"]
        self.assertEqual((home["number"], home["title"]), (self.number, update["title"]))
        self.assertNotIn("directions", home)
        self.assertNotIn("point", home)
        self.assertEqual(state(self.owner)["homes"][0]["point"], update["point"])
        self.assertNotEqual(self.get(self.member, home["photo"]).data, initial_photo)
        self.assertEqual(self.get(self.member, self.resolve).json, dict(number=self.number))
        self.assertEqual(self.get(self.owner, self.tag).json, dict(url=self.url))
        event = dict(op="test-care", nest=self.number, type="water", by="照护乙",
                     note="离线换水记录", photo=picture("blue"))
        saved = call(self.member, "action", event)
        self.assertEqual(saved.status_code, 201)
        self.assertTrue(call(self.member, "action", event).json["duplicate"])
        for who in (self.owner, self.member):
            self.assertEqual(self.get(who, self.link).location, "/nest/" + self.number)
            self.assertEqual(self.get(who, self.resolve).json, dict(number=self.number))
            action, = state(who)["actions"]
            self.assertEqual((action["id"], action["nest"], action["note"], action["points"]),
                             (saved.json["id"], self.number, event["note"], 5))
            self.assertEqual(action["mine"], who is self.member)
            self.assertEqual(self.get(who, action["photo"]).mimetype, "image/jpeg")
        self.assertEqual(self.get(self.owner, self.tag).json, dict(url=self.url))
        self.assertEqual(self.get(self.guest, action["photo"]).status_code, 401)

    def test_owner_of_another_home_cannot_change_or_claim_a(self):
        second = call(self.member, "homes", dict(self.home, op="create-b", title="离线猫窝 B"))
        self.assertEqual(second.status_code, 201)
        other = second.json["number"]
        tag_b = "/api/homes/" + other + "/tag"
        url_b = self.get(self.member, tag_b).json["url"]
        self.assertNotEqual(url_b, self.url)
        self.assertEqual(self.get(self.owner, tag_b).status_code, 404)
        self.assertEqual(self.get(self.member, self.tag).status_code, 404)
        attempt = dict(number=self.number, revision=1, title="不能改为 B")
        self.assertEqual(call(self.member, "homes", dict(self.home, **attempt)).status_code, 404)
        self.assertEqual(call(self.member, self.path + "replace-tag", attempt).status_code, 404)
        self.assertEqual(self.get(self.owner, self.tag).json, dict(url=self.url))
        self.assertEqual(self.get(self.member, tag_b).json, dict(url=url_b))
        for who in (self.owner, self.member):
            for link, number in [(self.url, self.number), (url_b, other)]:
                self.assertEqual(self.get(who, "/api/resolve/" + link.rsplit("/", 1)[1]).json,
                                 dict(number=number))
                self.assertEqual(self.get(who, urlsplit(link).path).location, "/nest/" + number)


if __name__ == "__main__":
    unittest.main(verbosity=2)
