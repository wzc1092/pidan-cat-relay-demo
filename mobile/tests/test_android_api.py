"""Mobile contract, using only fake data and a disposable SQLite file."""
import base64
from concurrent.futures import ThreadPoolExecutor
from contextlib import closing
import io
from pathlib import Path
import sqlite3
import tempfile
import unittest
from unittest.mock import patch
from urllib.parse import urlsplit

from PIL import Image
from test_pilot import call, client, create_app, host, state


class AndroidContract(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.db = Path(tmp.name)/'sample.sqlite'
        self.app = create_app(self.db, 'test-signing-key', 'sample', host)
        self.owner, self.helper = client(self.app), client(self.app)
        self.guest = self.app.test_client()
        image = io.BytesIO()
        Image.new('RGB', (64, 36), 'green').save(image,'JPEG')
        self.home = dict(title='云杉下',area='测试校园',cats='小白，白猫\n阿花，三花',
                         description='猫门朝南',directions='private-directions',
                         point=dict(lat=21.15236,lng=115.12455,accuracy=12),
                         placed=True,op='create-photo',
                         photo='data:image/jpeg;base64,'+base64.b64encode(image.getvalue()).decode())
        self.account = dict(username='测试成员',password='fixture-password')

    def get(self, c, url):
        return c.get(url,base_url=host)

    def create(self):
        r = call(self.owner,'homes',self.home)
        self.assertEqual(r.status_code,201)
        self.number = r.json['number']
        self.path = 'homes/'+self.number+'/'
        self.action = dict(nest=self.number,type='water',by='乙',note='水碗已洗',
                           photo=self.home['photo'],op='one')
        self.url = self.get(self.owner,'/api/'+self.path+'tag').json['url']
        self.resolve = '/api/resolve/'+self.url.rsplit('/',1)[1]


    def test_draft_then_map_placement_then_remove_exact_location(self):
        self.home['point'].update(crs='GCJ02',accuracy=0)
        first=call(self.owner,'homes',dict(self.home,placed=False))
        self.assertEqual(first.status_code,201)
        num=first.json['number']
        self.assertEqual(state(self.helper)['homes'],[])
        self.assertEqual(self.get(self.owner,'/api/homes/'+num+'/tag').status_code,404)
        update=dict(self.home,number=num,photo='',revision=1)
        self.assertEqual(call(self.owner,'homes',update).status_code,200)
        mine,=state(self.owner)['homes']
        theirs,=state(self.helper)['homes']
        self.assertEqual(mine['point'],self.home['point'])
        self.assertTrue(mine['placed'])
        self.assertNotIn('point',theirs)
        self.assertNotIn('directions',theirs)
        self.assertEqual(call(self.helper,'homes',dict(update,revision=2)).status_code,404)
        self.assertEqual(call(self.owner,'homes',dict(update,revision=2,point=None)).status_code,200)
        self.assertIsNone(state(self.owner)['homes'][0]['point'])
        self.assertNotIn('point',state(self.helper)['homes'][0])
        self.assertEqual(self.get(self.owner,'/api/homes/'+num+'/tag').status_code,200)

    def test_ack_then_failed_read_retry_cannot_duplicate_points(self):
        self.create()
        receipt=call(self.helper,'action',self.action)
        self.assertEqual(receipt.status_code,201)
        self.assertGreater(receipt.json['points'],0)
        # Simulate a single failed GET at the Flask boundary, not a real phone outage.
        with patch.dict(self.app.view_functions,{'state':lambda:('',503)}):
            self.assertEqual(self.get(self.helper,'/api/state').status_code,503)
        for c in (self.owner,self.helper,self.helper):
            r,=state(c)['actions']
            self.assertEqual(r['id'],receipt.json['id'])
            self.assertEqual(r['nest'],self.number)
            self.assertEqual(r['points'],receipt.json['points'])
        self.assertEqual(call(self.helper,'action',self.action).json,
                         dict(duplicate=True,id=receipt.json['id'],points=0))
        self.assertEqual(len(state(self.helper)['actions']),1)

    def test_two_homes_distinct_records_and_private_points(self):
        self.create()
        second=call(self.owner,'homes',dict(self.home,op='another-home',title='紫藤下',
            point=dict(crs='GCJ02',lat=22.0,lng=110.0,accuracy=0)))
        self.assertEqual(second.status_code,201)
        other=second.json['number']
        self.assertNotEqual(self.number,other)
        self.assertEqual(call(self.helper,'action',self.action).json['points'],5)
        self.assertEqual(call(self.helper,'action',dict(self.action,nest=other,op='second-action',
            note='换了另一个水碗')).json['points'],5)
        by_home={r['nest']:r['note'] for r in state(self.owner)['actions']}
        self.assertEqual(by_home,{self.number:self.action['note'],other:'换了另一个水碗'})
        for h in state(self.helper)['homes']:
            self.assertNotIn('directions',h)
            self.assertNotIn('point',h)
        self.assertEqual(call(self.owner,self.path+'archive',dict(revision=1)).status_code,200)
        visible=state(self.helper)
        self.assertEqual([h['number'] for h in visible['homes']],[other])
        self.assertEqual([r['nest'] for r in visible['actions']],[other])
        self.assertEqual(visible['archivedPoints'],5)
        self.assertEqual(call(self.helper,'action',dict(self.action,op='after-archive')).status_code,400)
        self.assertEqual(self.get(self.helper,self.resolve).status_code,404)

    def test_map_coordinates_are_private_and_keep_their_reference(self):
        self.home['point'].update(crs='GCJ02',accuracy=0)
        self.create()
        self.assertEqual(state(self.owner)['homes'][0]['point'], self.home['point'])
        self.assertNotIn('point', state(self.helper)['homes'][0])
        bad=dict(self.home,op='wrong-crs',point=dict(self.home['point'],crs='unknown'))
        self.assertEqual(call(self.owner,'homes',bad).status_code,400)

    def test_android_tag_round_trip_two_accounts_and_reopen(self):
        helper_account=dict(self.account,username='共同照料')
        for c,account in ((self.owner,self.account),(self.helper,helper_account)):
            self.assertTrue(call(c,'login',dict(account,invite='sample')).json['created'])
        self.home['point'].update(crs='GCJ02',accuracy=0)
        self.create()
        tag='/api/'+self.path+'tag'
        self.assertRegex(self.url,r'^https://pilot\.test/n/[0-9a-f]{18}$')
        self.assertEqual(self.get(self.guest,tag).status_code,401)
        self.assertEqual(self.get(self.helper,tag).status_code,404)
        for c in (self.owner,self.helper):
            self.assertEqual(self.get(c,self.resolve).json,dict(number=self.number))
            self.assertEqual(state(c)['actions'],[])
        self.assertEqual(call(self.helper,'action',self.action).json['points'],5)
        self.assertTrue(call(self.helper,'action',self.action).json['duplicate'])
        reopened=create_app(self.db,'test-signing-key','sample',host)
        for account in (self.account,helper_account):
            c=reopened.test_client()
            self.assertFalse(call(c,'login',account).json['created'])
            self.assertEqual(self.get(c,self.resolve).json,dict(number=self.number))
            body=state(c)
            self.assertEqual(len(body['actions']),1)
            h,=body['homes']
            if account==self.account:
                self.assertEqual(h['point'],self.home['point'])
                self.assertEqual(self.get(c,tag).json,dict(url=self.url))
            else:
                self.assertNotIn('point',h)
                self.assertNotIn('directions',h)
                self.assertEqual(self.get(c,tag).status_code,404)

    def test_verify_after_replace_and_archive_during_pairing(self):
        self.create()
        current=self.get(self.owner,'/api/'+self.path+'tag').json['url']
        self.assertEqual(current,self.url)
        fresh=call(self.owner,self.path+'replace-tag',dict(revision=1)).json['url']
        self.assertNotEqual(fresh,current)
        self.assertEqual(self.get(self.owner,self.resolve).status_code,404)
        path='/api/resolve/'+fresh.rsplit('/',1)[1]
        self.assertEqual(self.get(self.owner,path).json['number'],self.number)
        self.assertTrue(call(self.owner,self.path+'archive',dict(revision=2)).json['archived'])
        self.assertEqual(self.get(self.owner,path).status_code,404)
        self.assertEqual(self.get(self.owner,'/api/'+self.path+'tag').status_code,404)
        self.assertEqual(state(self.owner)['actions'],[])

    def test_draft_has_no_tag_and_another_home_cannot_claim_it(self):
        self.create()
        another=call(self.owner,'homes',dict(self.home,op='other-home',title='另一个窝',placed=False)).json
        self.assertNotEqual(another['number'],self.number)
        self.assertEqual(self.get(self.owner,'/api/homes/'+another['number']+'/tag').status_code,404)
        self.assertEqual(self.get(self.owner,self.resolve).json['number'],self.number)
        self.assertNotIn(another['number'],[h['number'] for h in state(self.helper)['homes']])

    def test_password_relogin_and_local_history(self):
        self.create()
        self.assertEqual(call(self.guest,'login',self.account).status_code,401)
        self.assertEqual(call(self.guest,'login',dict(self.account,invite='other')).status_code,403)
        self.assertEqual(self.guest.post('/api/login',json=self.account,base_url=host).status_code,403)
        self.assertEqual(call(self.guest,'login',dict(self.account,password='short')).status_code,400)
        r = call(self.owner,'login',dict(self.account,invite='sample'))
        self.assertTrue(r.json['created'])
        with closing(sqlite3.connect(self.db)) as con:
            stored = con.execute('SELECT password_hash FROM accounts').fetchone()[0]
        self.assertNotIn(self.account['password'],stored)
        self.assertTrue(stored.startswith('scrypt:'))
        second = create_app(self.db,'test-signing-key','sample',host).test_client()
        self.assertEqual(call(second,'login',dict(self.account,password='wrong-value',invite='sample')).status_code,401)
        self.assertFalse(call(second,'login',self.account).json['created'])
        mine, = state(second)['homes']
        self.assertTrue(mine['mine'])
        self.assertEqual(mine['directions'],self.home['directions'])
        self.assertEqual(mine['point']['crs'],'WGS84')
        self.assertEqual(call(second,'logout',{}).status_code,200)
        self.assertEqual(self.get(second,'/api/state').status_code,401)

    def test_form_login_and_deep_link(self):
        self.create()
        self.assertEqual(self.get(self.guest,self.resolve).status_code,401)
        self.assertEqual(self.get(self.helper,self.resolve).json,dict(number=self.number))
        self.assertNotIn('Set-Cookie',self.get(self.guest,self.url).headers)
        guest_page=self.get(self.guest,'/nest/'+self.number)
        self.assertIn('账号登录',guest_page.text)
        self.assertNotIn(self.home['title'],guest_page.text)
        form='/login?nest='+self.number
        create=dict(self.account,invite='sample')
        self.assertEqual(self.guest.post(form,data=create,base_url=host).status_code,403)
        r=self.guest.post(form,data=create,headers={'Origin':host},base_url=host)
        self.assertEqual((r.status_code,r.location),(303,'/nest/'+self.number))
        self.assertEqual(state(self.guest)['actions'],[])
        self.assertFalse(state(self.guest)['homes'][0]['mine'])
        self.assertNotIn('point',state(self.guest)['homes'][0])
        self.assertEqual(call(self.guest,'action',self.action).status_code,201)
        self.assertEqual(call(self.helper,'login',self.account).status_code,200)
        self.assertTrue(state(self.helper)['actions'][0]['mine'])
        self.assertEqual(self.guest.post('/leave',data={'submit':'true'},headers={'Origin':host},
                                        base_url=host).status_code,303)
        self.assertEqual(self.get(self.guest,'/api/state').status_code,401)

    def test_cats_preserved_for_older_edit_clients(self):
        self.assertEqual(call(self.owner,'homes',dict(self.home,cats='猫'*121)).status_code,400)
        self.create()
        old=dict(self.home,number=self.number,revision=1,photo='',area='新校园',point=None)
        old.pop('cats')
        self.assertEqual(call(self.owner,'homes',old).status_code,200)
        public,=state(self.helper)['homes']
        self.assertEqual(public['area'],'新校园')
        self.assertEqual(public['cats'],self.home['cats'])
        self.assertGreater(public['created'],1000000000000)
        self.assertFalse(public['archived'])
        self.assertNotIn('directions',public)
        self.assertEqual(self.get(self.helper,self.resolve).json['number'],self.number)
        self.assertEqual(call(self.owner,'homes',dict(old,revision=2,cats='')).status_code,200)
        self.assertEqual(state(self.owner)['homes'][0]['cats'],'')

    def test_replacement_once_and_owner_only(self):
        self.create()
        replace=self.path+'replace-tag'
        self.assertEqual(call(self.helper,replace,dict(revision=1)).status_code,404)
        self.assertEqual(call(self.owner,replace,dict(revision=True)).status_code,409)
        # Distinct sessions with the same owner race to replace a tag.
        call(self.owner,'login',dict(self.account,invite='sample'))
        other=self.app.test_client()
        call(other,'login',self.account)
        with ThreadPoolExecutor(max_workers=2) as pool:
            results=list(pool.map(lambda c:call(c,replace,dict(revision=1)),[self.owner,other]))
        self.assertEqual(sorted(r.status_code for r in results),[200,409])
        fresh=next(r.json for r in results if r.status_code==200)
        self.assertEqual(fresh['revision'],2)
        self.assertEqual(self.get(self.guest,self.url).status_code,404)
        self.assertEqual(self.get(self.helper,self.resolve).status_code,404)
        self.assertRegex(urlsplit(fresh['url']).path,r'^/n/[0-9a-f]{18}$')
        self.assertEqual(self.get(self.guest,fresh['url']).location,'/nest/'+self.number)
        self.assertEqual(self.get(self.owner,'/api/'+self.path+'tag').json['url'],fresh['url'])

    def test_archive_redacts_feed_and_images_but_keeps_total(self):
        self.create()
        self.assertEqual(call(self.helper,'claim',dict(nest=self.number,by='乙')).status_code,200)
        self.assertEqual(call(self.helper,'action',self.action).status_code,201)
        previous=state(self.helper)
        action_pic=previous['actions'][0]['photo']
        home_pic=previous['homes'][0]['photo']
        archive=self.path+'archive'
        self.assertEqual(call(self.helper,archive,dict(revision=1)).status_code,404)
        self.assertEqual(call(self.owner,archive,dict(revision=99)).status_code,409)
        self.assertTrue(call(self.owner,archive,dict(revision=1)).json['archived'])
        for url in [self.url,self.resolve,action_pic,home_pic,'/nest/'+self.number]:
            self.assertEqual(self.get(self.helper,url).status_code,404)
        self.assertEqual(self.get(self.owner,action_pic).status_code,200)
        self.assertEqual(self.get(self.owner,'/create?edit='+self.number).status_code,404)
        mine=state(self.owner)
        self.assertEqual(len(mine['actions']),1)
        self.assertTrue(mine['homes'][0]['archived'])
        self.assertFalse(mine['homes'][0]['placed'])
        self.assertEqual(mine['homes'][0]['cats'],self.home['cats'])
        hidden=state(self.helper)
        self.assertEqual((hidden['homes'],hidden['actions'],hidden['claims'],hidden['archivedPoints']),([],[],{},5))
        self.assertEqual(call(self.owner,'homes',dict(self.home,number=self.number,revision=2)).status_code,409)
        self.assertEqual(call(self.owner,self.path+'replace-tag',dict(revision=2)).status_code,409)
        self.assertEqual(call(self.owner,'action',self.action).status_code,400)
        self.assertEqual(call(self.owner,'claim',dict(nest=self.number,by='甲')).status_code,400)

    def test_repeat_points(self):
        self.create()
        self.assertEqual(call(self.helper,'action',self.action).json['points'],5)
        self.assertTrue(call(self.helper,'action',self.action).json['duplicate'])
        self.assertTrue(call(self.helper,'action',dict(self.action,op='other')).json['duplicate'])
        r=call(self.helper,'action',dict(self.action,op='other',note='补充一条留言'))
        self.assertEqual((r.status_code,r.json['points']),(201,0))
        self.assertEqual(sum(r['points'] for r in state(self.helper)['actions']),5)
        self.assertEqual(call(self.owner,'action',self.action).json['points'],5)
        with closing(sqlite3.connect(self.db)) as c, c:
            c.execute('UPDATE actions SET at=at-610000')
        self.assertEqual(call(self.helper,'action',dict(self.action,op='later')).json['points'],5)

    def test_association_is_not_an_app_session(self):
        # Use the temporary fixture only, never read or overwrite a signing record.
        url='/.well-known/assetlinks.json'
        with patch('relay.ROOT',self.db.parent):
            self.assertEqual(self.get(self.guest,url).status_code,404)
            (self.db.parent/'static').mkdir()
            (self.db.parent/'static'/'assetlinks.json').write_text('[]',encoding='utf-8')
            with self.get(self.guest,url) as reply:
                self.assertEqual(reply.status_code,200)
                self.assertEqual(reply.mimetype,'application/json')
                self.assertEqual(reply.json,[])
                self.assertNotIn('Set-Cookie',reply.headers)
        self.assertEqual(self.get(self.guest,'/api/state').status_code,401)


if __name__ == '__main__':
    unittest.main()
