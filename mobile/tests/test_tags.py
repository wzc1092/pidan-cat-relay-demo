import sqlite3
import subprocess
import sys
import tempfile
import unittest
from contextlib import closing
from pathlib import Path

from test_pilot import call, client, host, create_app, state
from tags import FIRST_TAGS, uri_record


class TagTests(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.db = Path(tmp.name) / 'fixture.sqlite'
        self.app = create_app(self.db, 'fixture', 'sample', host)
        self.guest = self.app.test_client()
        self.tag = '/n/' + FIRST_TAGS['10364']

    def test_one_uri_no_secrets(self):
        url = host + self.tag
        data = uri_record(url)
        self.assertEqual((data[:2], data[2], data[3:5]), (b'\xd1\x01', len(data)-4, b'U\x04'))
        self.assertEqual('https://' + data[5:].decode(), url)
        for suffix in ('#sample', '?write=1'):
            with self.assertRaises(ValueError):
                uri_record(url + suffix)

    def test_guest_and_manual(self):
        for path in [self.tag, '/?code=10364', '/nest/10364?write=1']:
            page = self.guest.get(path, base_url=host, follow_redirects=True)
            self.assertIn('猫屋 10364', page.text)
            self.assertNotIn('Set-Cookie', page.headers)
        self.assertIn('没有找到', self.guest.get('/?code=12300', base_url=host).text)
        self.assertEqual(self.guest.get('/n/missing', base_url=host).status_code, 404)
        for end in ['claim', 'action']:
            self.assertEqual(call(self.guest, end, {}).status_code, 401)
        self.assertEqual(self.guest.get('/api/state', base_url=host).status_code, 401)
        with closing(sqlite3.connect(self.db)) as con:
            self.assertEqual(con.execute('SELECT count(*) FROM members').fetchone()[0], 0)

    def test_replace_and_restart(self):
        c = client(self.app)
        self.assertEqual(call(c, 'action', dict(op='1', type='water', by='甲', note='换水', nest='10364')).status_code, 201)
        cmd = [sys.executable, str(Path(__file__).resolve().parents[1]/'app'/'tags.py')]
        def run(*args):
            return subprocess.run(cmd+list(args)+['--db', str(self.db)], capture_output=True, text=True)
        self.assertNotEqual(run('replace','10364','--expect-current','wrong').returncode,0)
        old = run('show','10364').stdout.strip()
        new = run('replace','10364','--expect-current',old).stdout.strip()
        self.assertTrue(new and new != old)
        restarted = create_app(self.db,'fixture','sample',host)
        guest = restarted.test_client()
        self.assertEqual(guest.get(self.tag,base_url=host).status_code,404)
        self.assertIn('猫屋 10364', guest.get('/n/'+new,base_url=host,follow_redirects=True).text)
        self.assertEqual(state(client(restarted))['actions'][0]['note'],'换水')
        self.assertNotIn('/api/tags', [rule.rule for rule in restarted.url_map.iter_rules()])

    def test_old_cookie_rejoin_preserves_owner(self):
        c = client(self.app)
        call(c, 'action', dict(op='1', type='water', by='甲', note='换水', nest='10364'))
        with closing(sqlite3.connect(self.db)) as con, con:
            con.execute('DELETE FROM members')
        self.assertEqual(c.get('/api/state',base_url=host).status_code,401)
        self.assertEqual(call(c,'join',dict(invite='sample')).status_code,200)
        self.assertTrue(state(c)['actions'][0]['mine'])
