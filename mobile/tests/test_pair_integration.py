"""Offline cross-language integration using this release's compiled Java classes & test SQLite."""
import os,sys,subprocess,base64,io,shutil,unittest,tempfile
from urllib.parse import urlsplit
from pathlib import Path
from PIL import Image
from test_pilot import host,create_app,call,state,client
class PairIntegration(unittest.TestCase):
    def test_old_spool_to_bound_address_then_revisit_local(self):
        java=Path(os.environ['JAVA_HOME'])/'bin/java.exe' if os.environ.get('JAVA_HOME') else shutil.which('java')
        cp=Path(__file__).resolve().parents[1]/'android/hardware-tests/out'
        if not java or not (cp/'cn/catrelay/pilot/TestPairPath.class').is_file():
            self.skipTest('Run Android policy tests and set JAVA_HOME to exercise cross-language integration')
        with tempfile.TemporaryDirectory() as tmp:
            db=Path(tmp)/'round.sqlite'
            app=create_app(db,'anonymous-cross-test','sample',host)
            owner,helper=client(app),client(app)
            person=dict(username='复核样例',password='fixture-only-demo')
            self.assertTrue(call(owner,'login',dict(person,invite='sample')).json['created'])
            buf=io.BytesIO()
            Image.new('RGB',(90,72),'gold').save(buf,'JPEG')
            body=dict(placed=True,photo='data:image/jpeg;base64,'+base64.b64encode(buf.getvalue()).decode(),
                title='虚构样例',area='测试校园',op='case-pair-a',directions='本地示例',point=None)
            created=call(owner,'homes',body)
            self.assertEqual(created.status_code,201)
            number=created.json['number']
            tag='/api/homes/'+number+'/tag'
            self.assertEqual(helper.get(tag,base_url=host).status_code,404)
            address=owner.get(tag,base_url=host).json['url']
            self.assertRegex(address,r'^https://pilot\.test/n/[a-f0-9]{18}$')
            slug=address.rsplit('/',1)[1]
            reverse='/api/resolve/'+slug
            number_back=owner.get(reverse,base_url=host).json['number']
            self.assertEqual(number_back,number)
            ret=subprocess.run([str(java),'-cp',str(cp),'cn.catrelay.pilot.TestPairPath',number,address,number_back],
                capture_output=True,text=True,timeout=18,check=True)
            self.assertIn('independent policy checks',ret.stdout)
            self.assertEqual(helper.get(reverse,base_url=host).json['number'],number)
            self.assertEqual(state(helper)['actions'],[])
            self.assertNotIn('directions',state(helper)['homes'][0])
            event=dict(nest=number,type='water',note='清洗水碗',by='测试乙',op='case-water')
            self.assertEqual(call(helper,'action',event).json['points'],5)
            self.assertTrue(call(helper,'action',event).json['duplicate'])
            self.assertEqual(len(state(owner)['actions']),1)
            app=create_app(db,'anonymous-cross-test','sample',host)
            again=app.test_client()
            self.assertEqual(call(again,'login',person).status_code,200)
            self.assertEqual(again.get(reverse,base_url=host).json['number'],number)
            self.assertEqual(again.get(tag,base_url=host).json['url'],address)
            self.assertEqual(state(again)['actions'][0]['note'],event['note'])
            self.assertEqual(call(again,'homes/'+number+'/replace-tag',dict(revision=1)).status_code,200)
            self.assertEqual(again.get(reverse,base_url=host).status_code,404)
            self.assertEqual(again.get(urlsplit(address).path,base_url=host).status_code,404)
            self.assertNotEqual(again.get(tag,base_url=host).json['url'],address)
