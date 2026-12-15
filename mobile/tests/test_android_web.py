"""Manual browser check. Run as a script with local Chrome and Playwright on NODE_PATH."""
import base64
import io
import os
from pathlib import Path
import subprocess
import sys
from tempfile import TemporaryDirectory
from threading import Thread

from PIL import Image
from werkzeug.serving import make_server

sys.path.insert(0,str(Path(__file__).resolve().parents[1]/'app'))
from relay import create_app


def main():
    with TemporaryDirectory() as folder:
        server=make_server('127.0.0.1',0,lambda env,start: [], threaded=True)
        origin=f'http://127.0.0.1:{server.server_port}'
        app=server.app=create_app(Path(folder)/'trial.sqlite','fake-secret','fixture-only',origin)
        c=app.test_client()
        def post(path,body):
            response=c.post('/api/'+path,base_url=origin,headers={'Origin':origin},json=body)
            assert response.status_code in (200,201)
            return response.json
        def get(path):
            return c.get('/api/'+path,base_url=origin).json
        post('login',dict(username='maker',password='sample-password',invite='fixture-only'))
        data=io.BytesIO()
        Image.new('RGB',(240,160),'gold').save(data,'JPEG')
        photo='data:image/jpeg;base64,'+base64.b64encode(data.getvalue()).decode()
        number=post('homes',dict(title='大榕树下',area='测试小区',op='a',placed=True,photo=photo,
                                 directions='fixture-precise',cats='花花，三花猫'))['number']
        url=get('homes/'+number+'/tag')['url']
        server_thread=Thread(target=server.serve_forever,daemon=True)
        server_thread.start()
        try:
            subprocess.run(['node','-e',CHECK],check=True,env=dict(os.environ,LOCAL_TAG=url))
            rows=get('state')['actions']
            assert len(rows)==1 and rows[0]['note']=='刚换好水' and not rows[0]['mine']
            assert rows[0]['points']==5
        finally:
            server.shutdown()
            server_thread.join()
            server.server_close()


CHECK="""
const {chromium}=require('playwright')
const assert=require('node:assert/strict')
const url=new URL(process.env.LOCAL_TAG)
assert.equal(url.hostname,'127.0.0.1')
async function run(){
 const browser=await chromium.launch({channel:'chrome',headless:true})
 try{
  const ctx=await browser.newContext({viewport:{width:360,height:800}})
  const p=await ctx.newPage()
  p.setDefaultTimeout(6000)
  const errors=[]
  p.on('pageerror',e=>{errors.push(e.message);console.log('Error:',e.message)})
  const button=name=>p.getByRole('button',{name,exact:true}).click()
  await p.goto(url.href)
  assert(!(await p.content()).includes('测试小区'))
  await p.getByRole('link',{name:'账号登录'}).click()
  await p.fill('#username','helper')
  await p.fill('#password','sample-password')
  await p.fill('#join-code','fixture-only')
  await button('登录或注册')
  await p.getByText('花花，三花猫').waitFor().catch(async e=>{console.log('Error:',await p.locator('body').innerText());throw e})
  assert(!(await p.content()).includes('fixture-precise'))
  assert.equal(await p.locator('.note').count(),0)
  await button('邀请朋友做猫窝')
  const share=await p.getByLabel('制作邀请').inputValue()
  assert(share.includes('/create?guide=placement')&&!share.includes('测试小区')&&!share.includes('fixture-'))
  await button('关闭')
  await button('我来接力')
  await p.fill('#memo','刚换好水')
  await button('保存接力记录')
  await button('查看新便签')
  await p.getByText('刚换好水').waitFor()
  await p.goto(url.origin)
  await button('退出账号')
  await p.getByRole('link',{name:'用安卓 App 的账号登录'}).waitFor()
  await p.goto(url.href)
  await p.getByRole('link',{name:'账号登录'}).click()
  await p.fill('#username','helper')
  await p.fill('#password','sample-password')
  await button('登录或注册')
  await p.getByText('刚换好水').waitFor()
  assert.equal(await p.locator('.bar .chip').textContent(),'5 积分')
  assert.deepEqual(errors,[])
  console.log('PASS: API account -> tag URL -> desktop Chrome registration -> care -> logout -> re-login -> server receipt')
 }finally{await browser.close()}
}
run().catch(e=>{console.error(e);process.exitCode=1})
"""

if __name__=='__main__':
    main()
