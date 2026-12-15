"""Exercise create/edit and visibility on a disposable copy of the pilot schema."""
import base64
import io
import sqlite3
from contextlib import closing
from concurrent.futures import ThreadPoolExecutor
from PIL import Image
from test_pilot import call, client, create_app, host, state
import tempfile
from pathlib import Path
import unittest


class HomeTests(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.db = Path(tmp.name)/'homes.sqlite'
        self.app = create_app(self.db,'key','sample',host)
        self.a, self.b = client(self.app), client(self.app)
        self.payload = dict(op='once',type='water',by='甲',note='换水')
        image = io.BytesIO()
        exif = Image.Exif()
        exif[270] = 'private metadata'
        Image.new('RGB', (100, 60), 'teal').save(image, 'JPEG', exif=exif)
        self.data = dict(title='小橘的家', area='青禾校园', placed=True, op='create',
                         photo='data:image/jpeg;base64,'+base64.b64encode(image.getvalue()).decode(),
                         point=dict(lat=30.12345, lng=120.12345, accuracy=13),
                         directions='only-for-the-maker', description='水碗请放回原处')

    def get(self, browser, path):
        return browser.get(path, base_url=host)

    def test_roles_and_restart(self):
        outsider = self.app.test_client()
        self.assertEqual(call(outsider, 'homes', self.data).status_code, 401)
        number = call(self.a, 'homes', self.data).json['number']
        record, = state(self.b)['homes']
        self.assertFalse(record['mine'])
        self.assertNotIn('point', record)
        self.assertNotIn('directions', record)
        self.assertNotIn('owner', record)
        page = '/create?edit='+number
        self.assertEqual(self.get(self.b, page).status_code, 404)
        self.assertIn('only-for-the-maker',self.get(self.a, page).text)
        self.assertNotIn('青禾校园',self.get(outsider, '/nest/'+number).text)
        self.assertEqual(self.get(outsider,record['photo']).status_code,401)
        jpeg = self.get(self.b,record['photo'])
        self.assertEqual(jpeg.status_code,200)
        self.assertFalse(Image.open(io.BytesIO(jpeg.data)).getexif())
        tag = '/api/homes/'+number+'/tag'
        self.assertEqual(self.get(self.b,tag).status_code,404)
        url = self.get(self.a,tag).json['url']
        self.assertRegex(url,r'^https://pilot\.test/n/[a-f0-9]{18}$')
        self.assertEqual(self.get(outsider, url).location, '/nest/'+number)
        self.assertEqual(self.get(self.b, '/?code='+number).location, '/nest/'+number)
        action = dict(self.payload, nest=number)
        self.assertEqual(call(self.b,'action',action).status_code,201)
        self.assertTrue(call(self.b,'action',action).json['duplicate'])
        updated = dict(self.data,number=number,title='桂花树下',revision=1,point=None,photo='')
        self.assertEqual(call(self.b,'homes',updated).status_code,404)
        self.assertEqual(call(self.a,'homes',updated).status_code,200)
        self.assertEqual(call(self.a,'homes',updated).status_code,409)
        self.assertEqual(self.get(self.a,tag).json['url'],url)
        self.assertNotIn('30.12345',self.get(self.a,page).text)
        again = client(create_app(self.db,'key','sample',host))
        self.assertEqual(state(again)['homes'][0]['title'],'桂花树下')
        self.assertEqual(state(again)['actions'][0]['nest'],number)
        self.assertEqual(self.get(again,record['photo']).data,jpeg.data)

    def test_draft_visibility(self):
        draft = dict(self.data,area='',placed=False)
        number = call(self.a,'homes',draft).json['number']
        self.assertEqual(state(self.b)['homes'],[])
        self.assertEqual(self.get(self.b,'/nest/'+number).status_code,404)
        self.assertEqual(self.get(self.b,'/api/homes/'+number+'/photo').status_code,404)
        self.assertEqual(self.get(self.a,'/api/homes/'+number+'/tag').status_code,404)
        self.assertEqual(call(self.a,'action',dict(self.payload,nest=number)).status_code,400)
        self.assertEqual(call(self.b,'claim',dict(nest=number,by='乙')).status_code,400)
        with closing(sqlite3.connect(self.db)) as con:
            self.assertEqual(con.execute('SELECT count(*) FROM tags WHERE nest=?',(number,)).fetchone()[0],0)
        published=call(self.a,'homes',dict(self.data,number=number,revision=1,photo=''))
        self.assertEqual(published.json['number'],number)
        self.assertTrue(state(self.b)['homes'][0]['placed'])

    def test_retry_and_simultaneous_creation(self):
        with ThreadPoolExecutor(max_workers=2) as pool:
            results=list(pool.map(lambda c: call(c,'homes',self.data),[self.a,self.b]))
        self.assertEqual(len({r.json['number'] for r in results}),2)
        self.assertTrue(call(self.a,'homes',self.data).json['duplicate'])
        self.assertEqual(call(self.a,'homes',dict(self.data,title='different')).status_code,409)
        self.assertEqual(len(state(self.b)['homes']),2)

    def test_validation(self):
        for bad in [dict(photo=''),dict(placed='true'),dict(title=' '),dict(area=''),
                    dict(point={'lat':91}),dict(point={'lat':35,'lng':181,'accuracy':1}),
                    dict(point={'lat':30,'lng':120,'accuracy':-1})]:
            self.assertEqual(call(self.a,'homes',dict(self.data,**bad)).status_code,400)
        self.assertEqual(state(self.a)['homes'],[])
