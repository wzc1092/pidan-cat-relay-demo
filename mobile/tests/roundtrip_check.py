"""Run compiled Android session against Flask test_client + on-disk, temporary SQLite.
Only the phone / radio and transport are replaced. No live endpoint, identity, location or physical tag.
Run session_check.py first. Every case uses its own freshly created home and synthetic tag.
"""
import base64,io,os,re,subprocess as sp,tempfile,hashlib,sys
from pathlib import Path
from PIL import Image
from test_pilot import host,client,call,state,create_app
src=Path(__file__).resolve().parents[1]
j=src/'android/src/cn/catrelay/pilot'
proof=src/'offline-results'
jdk=Path(os.environ['JAVA_HOME'])/'bin'
cps=[src/'android/hardware-tests/out',proof/'session/out']
original=(proof/'session/cn/catrelay/pilot/SessionChecks.java').read_text('utf8')
act=(j/'MainActivity.java').read_text('utf8')
fetch=act[act.index('    void fetchSpoolAddress('):act.index('    void share(String number)')]
hardware=(j/'Hardware.java').read_text('utf8')
parts=hardware[hardware.index('    void scan(Consumer<String>'):hardware.index('    private boolean available(){')]+hardware[hardware.index('    private enum Step {'):]
assert parts in original and hashlib.sha256(parts.encode()).hexdigest()==(proof/'compiled-session-sha256.txt').read_text('utf8')
bridge=r'''
 static final java.io.BufferedReader in=new java.io.BufferedReader(new java.io.InputStreamReader(System.in,StandardCharsets.UTF_8));
 static class Bridge {
    void json(String path,Object body,Consumer<JSONObject> ok,Consumer<String> fail){
       try{
          if(body!=null)throw new AssertionError("unexpected post");
          System.out.println("GET "+path);
          String val=in.readLine();
          if(val==null||val.equals("REFUSED")){fail.accept("server refused");return;}
          JSONObject row=new JSONObject();
          if(path.endsWith("/tag"))row.url=val;else row.number=val;
          ok.accept(row);
       }catch(IOException e){throw new AssertionError(e);}
    }
 }
 final Bridge api=new Bridge();
'''
run=r'''
 public static void main(String[] args){
    Run r=new Run(); Tag t=r.t;String mode=args[0];t.classic=true;
    if(mode.equals("raw"))t=r.t=factory(true);
    if(mode.equals("format")){t.classic=false;t.ndef=false;t.format=true;}
    if(mode.equals("oldtext"))t.record=NdefRecord.createTextRecord("en","used spool");
    r.inspect();r.notBound();
    check(t.formats+t.writes==0,"inspection changed tag");
    if(mode.equals("raw")){
       r.request();r.hw.reader.tap(t);
       check(t.spool.writes==114 && t.formats+t.writes==0,"raw preparation");rediscover(t);
       r.rescan();r.notBound();NfcPanel.confirm();
    }else if(mode.equals("format")||mode.equals("oldtext")){
       r.request();r.hw.reader.tap(t);r.rescan();
       check(t.blankFormat || t.record.getTnf()==NdefRecord.TNF_EMPTY,"preparation did not verify empty");
       r.notBound();NfcPanel.confirm();
    }else if(mode.equals("member")){
       r.a.tap("写入 10367 号猫窝");r.notBound();check(t.writes==0 && r.hw.active==null,"non-owner changed tag");
       System.out.println("MEMBER_DENIED");return;
    }else r.write();
    r.hw.reader.tap(t);r.notBound();
    check(t.writes==(mode.equals("oldtext")?2:1),"write count");
    if(mode.equals("raw"))rediscover(t);
    int changes=t.writes+t.formats;
    System.out.println("AFTER_WRITE");
    r.rescan();
    if(mode.equals("rotate")){
       r.notBound();check(changes==t.writes+t.formats,"rewrote after replace");System.out.println("ROTATION_DETECTED");return;
    }
    if(mode.equals("retry")){
       r.notBound();r.a.tap("只重查服务器");
    }
    r.a.tap("查看猫窝");check("10367".equals(r.a.opened),"wrong home");
    final String[] slug={null};
    r.hw.scan(v->slug[0]=v);r.hw.reader.tap(t);
    check(slug[0]!=null && changes==t.writes+t.formats,"tap mutated tag");
    check(Arrays.equals(t.record.bytes,TestPairPath.message("https://pilot.test/n/"+slug[0])),"unexpected bytes");
    System.out.println("VISIT "+slug[0]);
 }
}
'''
original=original[:original.index(' void fetchSpoolAddress(')]+bridge+fetch+original[original.index(' void tap(String title)'):]
original=original[:original.index(' public static void main(String[] args){')]+run
results=[]
def case(mode,cp,tmp):
    db=tmp/(mode+'.sqlite');app=create_app(db,'local-acceptance','sample',host)
    owner,peer=client(app),client(app)
    identity=dict(username='甲同学',password='test-only-user')
    assert call(owner,'login',dict(identity,invite='sample')).status_code==200
    image=io.BytesIO();Image.new('RGB',(68,70),'orange').save(image,'JPEG')
    photo='data:image/jpeg;base64,'+base64.b64encode(image.getvalue()).decode('ascii')
    obj=dict(placed=True,photo=photo,title='校内样例',area='测试区域',op='owner-create-'+mode,directions='仅创建者可见',point=None)
    saved=call(owner,'homes',obj);assert saved.status_code==201
    number=saved.json['number'];assert number=='10367',number
    endpoint='/api/homes/'+number+'/tag'
    url=owner.get(endpoint,base_url=host).json['url']
    assert re.fullmatch(r'https://pilot\.test/n/[a-f0-9]{18}',url)
    after=False;retried=False;done=False;lookups=0
    proc=sp.Popen([str(jdk/'java.exe'),'-Dfile.encoding=UTF-8','-cp',cp,'cn.catrelay.pilot.SessionChecks',mode],
        stdin=sp.PIPE,stdout=sp.PIPE,stderr=sp.PIPE,text=True,encoding='utf8')
    try:
        for line in proc.stdout:
            line=line.strip()
            if line.startswith('GET '):
                route=line[4:]
                assert route==endpoint or re.fullmatch('/api/resolve/[a-f0-9]{18}',route)
                reply=(peer if mode=='member' else owner).get(route,base_url=host)
                if mode=='retry' and after and not retried:
                    answer='REFUSED';retried=True
                elif mode=='member':
                    assert reply.status_code==404
                    answer='REFUSED'
                else:
                    assert reply.status_code==200,(mode,reply.status_code)
                    answer=reply.json['url' if route==endpoint else 'number']
                lookups+=1;proc.stdin.write(answer+'\n');proc.stdin.flush()
            elif line=='AFTER_WRITE':
                after=True
                if mode=='rotate':
                    assert call(owner,'homes/'+number+'/replace-tag',dict(revision=1)).status_code==200
            elif line in ('MEMBER_DENIED','ROTATION_DETECTED'):
                assert (mode,line) in [('member','MEMBER_DENIED'),('rotate','ROTATION_DETECTED')]
                if mode=='rotate':assert peer.get('/api/resolve/'+url.split('/')[-1],base_url=host).status_code==404
                done=True
            elif line.startswith('VISIT '):
                slug=line[6:];assert after and url==host+'/n/'+slug
                assert mode!='retry' or retried
                assert peer.get('/api/resolve/'+slug,base_url=host).json['number']==number
                assert state(peer)['actions']==[]
                assert 'directions' not in state(peer)['homes'][0]
                event=dict(nest=number,type='water',note='已换清水',by='乙同学',op='water-'+mode)
                assert call(peer,'action',event).json['points']==5 and call(peer,'action',event).json['duplicate']
                assert len(state(owner)['actions'])==1 and state(owner)['actions'][0]['note']=='已换清水'
                again=client(create_app(db,'local-acceptance','sample',host))
                assert call(again,'login',identity).status_code==200
                assert again.get(endpoint,base_url=host).json['url']==url
                assert len(state(again)['actions'])==1
                done=True
            else:raise AssertionError('unexpected output')
        assert proc.wait(timeout=10)==0,proc.stderr.read()[-700:]
        assert done
    finally:
        if proc.poll() is None: proc.kill();proc.wait()
    results.append('PASS %s (%d API reads)' % (mode,lookups))
with tempfile.TemporaryDirectory() as td:
    tmp=Path(td);file=tmp/'SessionChecks.java';file.write_text(original,encoding='utf8')
    cp=os.pathsep.join(map(str,[tmp]+cps))
    sp.run([str(jdk/'javac.exe'),'-Xlint:-options','--release','17','-encoding','UTF-8','-d',str(tmp),'-cp',cp,str(file),str(j/'SpoolSetup.java')],check=True)
    for mode in ['raw','blank','oldtext','format','retry','member','rotate']:case(mode,cp,tmp)
results.append('PASS 7 controller-to-server cases. Real Flask/SQLite and Java workflow. Synthetic RF and test-only transport.')
report='\n'.join(results)+'\n';print(report,end='')
(proof/'roundtrip.log').write_text(report,encoding='utf8')
