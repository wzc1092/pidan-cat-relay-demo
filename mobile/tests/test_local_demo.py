import secrets
import sys
import unittest
from pathlib import Path
from tempfile import TemporaryDirectory

sys.path.insert(0,str(Path(__file__).resolve().parents[1]))
from demo import demo_account, demo_app
from relay import create_app

class DemoTest(unittest.TestCase):
    origin = "http://127.0.0.1:45111"

    def login(self, app, account):
        client=app.test_client()
        r=client.post("/api/login",json=account,headers={"Origin":self.origin},base_url=self.origin)
        return client,r

    def test_disposable_demo(self):
        with TemporaryDirectory() as tmp:
            app=demo_app(tmp,self.origin)
            page=app.test_client().get("/login",base_url=self.origin).text
            self.assertIn('value="catrelay"',page)
            self.assertNotIn('name="invite"',page)
            c,r=self.login(app,demo_account())
            self.assertEqual(r.status_code,200)
            self.assertFalse(r.json["created"])
            self.assertEqual(c.get("/api/state",base_url=self.origin).json["username"],"demo")
            self.assertEqual(self.login(app,dict(demo_account(),password="not-the-password"))[1].status_code,401)
            with self.assertRaises(FileExistsError):
                demo_app(tmp,self.origin)

    def test_unseeded_server_rejects_demo_account(self):
        with TemporaryDirectory() as tmp:
            app=create_app(Path(tmp)/"real.sqlite",secrets.token_hex(),secrets.token_hex(),self.origin)
            c,r=self.login(app,demo_account())
            page=app.test_client().get("/login",base_url=self.origin).text
            self.assertNotIn('value="catrelay"',page)
            self.assertIn('name="invite"',page)
            self.assertEqual(r.status_code,401)
            self.assertEqual(c.get("/api/state",base_url=self.origin).status_code,401)
