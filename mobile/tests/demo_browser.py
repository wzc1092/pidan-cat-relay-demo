"""Use a fresh local demo and a real Chromium session. No live group is involved."""
import os
from pathlib import Path
import subprocess
import sys
from tempfile import TemporaryDirectory
from threading import Thread

from werkzeug.serving import make_server
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from demo import demo_app

SCRIPT = """
const {chromium}=require('playwright')
const assert=require('node:assert/strict')
;(async()=>{
  const browser=await chromium.launch({channel:'chrome',headless:true})
  try {
    const p=await browser.newPage({viewport:{width:390,height:844}})
    p.setDefaultTimeout(8000)
    const origin=process.env.DEMO_ORIGIN
    assert.equal(new URL(origin).hostname,'127.0.0.1')
    await p.goto(origin+'/login?nest=10364')
    assert.equal(await p.locator('#username').inputValue(),'demo')
    assert.equal(await p.locator('#password').inputValue(),'catrelay')
    assert.equal(await p.locator('#join-code').count(),0)
    await p.getByRole('button',{name:'进入体验'}).click()
    await p.waitForURL(origin+'/nest/10364')
    const state=await p.evaluate(async()=> (await fetch('/api/state')).json())
    assert.equal(state.username,'demo')
    console.log('PASS local demo: prefilled credentials, no invite, login and sample 10364')
  } finally { await browser.close() }
})().catch(e=>{console.error(e);process.exitCode=1})
"""

if __name__ == "__main__":
    with TemporaryDirectory() as folder, make_server('127.0.0.1',0,lambda e,s:[]) as server:
        origin=f"http://127.0.0.1:{server.server_port}"
        server.app=demo_app(folder,origin)
        thread=Thread(target=server.serve_forever,daemon=True)
        thread.start()
        try:
            subprocess.run(["node","-e",SCRIPT],env=dict(os.environ,DEMO_ORIGIN=origin),check=True)
        finally:
            server.shutdown()
            thread.join()
