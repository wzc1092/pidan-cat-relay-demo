import base64,io,tempfile,sys,unittest
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
sys.path.insert(0,str(Path(__file__).resolve().parents[1]/'app'))
from relay import create_app,SCORES
from PIL import Image

host='https://pilot.test'
def call(c,path,body):
    return c.post('/api/'+path,json=body,headers={'Origin':host},base_url=host)
def state(c):
    return c.get('/api/state',base_url=host).get_json()
def client(app):
    c=app.test_client()
    assert call(c,'join',{'invite':'sample'}).status_code==200
    return c

class Trial(unittest.TestCase):
    def setUp(self):
        self.tmp=tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.db=Path(self.tmp.name)/'test.sqlite3'
        self.app=create_app(self.db,'key','sample',host)
        self.a=client(self.app)
        self.b=client(self.app)
        self.payload=dict(op='once',nest='10364',type='water',by='小林',note='洗好了',points=999,mine=False)

    def test_shared(self):
        pic=io.BytesIO()
        exif=Image.Exif()
        exif[270]='sensitive'
        Image.new('RGB',(60,100),'gold').save(pic,'JPEG',exif=exif)
        p=dict(self.payload,photo='data:image/jpeg;base64,'+base64.b64encode(pic.getvalue()).decode())
        self.assertEqual(call(self.a,'action',p).status_code,201)
        self.assertTrue(call(self.a,'action',p).json['duplicate'])
        self.assertEqual(call(self.a,'action',dict(p,note='new')).status_code,409)
        self.assertTrue(state(self.a)['actions'][0]['mine'])
        row,=state(self.b)['actions']
        self.assertEqual((row['mine'],row['points'],row['note']),(False,5,'洗好了'))
        self.assertNotIn('owner',row)
        image=self.b.get(row['photo'],base_url=host)
        self.assertEqual(image.status_code,200)
        self.assertFalse(Image.open(io.BytesIO(image.data)).getexif())
        self.assertEqual(self.app.test_client().get(row['photo'],base_url=host).status_code,401)
        restarted=create_app(self.db,'key','sample',host)
        self.assertEqual(state(client(restarted))['actions'][0]['note'],'洗好了')
    def test_guard(self):
        outsider=self.app.test_client()
        self.assertEqual(call(outsider,'join',dict(invite='wrong')).status_code,403)
        self.assertEqual(call(outsider,'action',self.payload).status_code,401)
        self.assertEqual(self.a.post('/api/action',base_url=host,json=self.payload).status_code,403)
        for change in [dict(type='no'),dict(nest='00000'),dict(photo='data:image/jpeg;base64,Zm9v'),dict(note='x'*101),dict(note=['bad'])]:
            self.assertEqual(call(self.a,'action',dict(self.payload,**change)).status_code,400)
        self.assertEqual(state(self.b)['actions'],[])
    def test_claim(self):
        payload={'nest':'10365','by':'A'}
        self.assertEqual(call(self.a,'claim',payload).status_code,200)
        self.assertEqual(call(self.b,'claim',payload).status_code,409)
        self.assertEqual(call(self.b,'claim',dict(payload,withdraw=True)).status_code,409)
        self.assertEqual(call(self.a,'claim',dict(payload,withdraw=True)).status_code,200)
        self.assertEqual(state(self.b)['claims'],{})
    def test_simultaneous(self):
        with ThreadPoolExecutor(max_workers=2) as pool:
            self.assertEqual(sorted(pool.map(lambda c:call(c,'action',self.payload).status_code,[self.a,self.b])),[201,201])
        self.assertEqual(sum(r['mine'] for r in state(self.a)['actions']),1)
    def test_scoring(self):
        for kind,points in SCORES.items():
            self.assertEqual(call(self.a,'action',dict(self.payload,type=kind,op=kind)).status_code,201)
            self.assertEqual(state(self.a)['actions'][0]['points'],points)
        self.assertEqual(len(state(self.b)['actions']),8)
if __name__=='__main__':
    unittest.main(verbosity=2)
