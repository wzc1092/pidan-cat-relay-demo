 static Tag factory(boolean formatter){
   Tag t=new Tag();t.classic=true;t.ndef=false;t.format=formatter;t.id=new byte[]{7,21,16,91};
   t.spool=new FakeSpool(t.id,BambuKeys.derive(t.id,true),BambuKeys.derive(t.id,false));
   return t;
 }
 // Read the simulated RF memory again, not the cached discovery object.
 static void rediscover(Tag t){
    byte[][] m=t.spool.memory;
    check(m[1][0]==0x14 && m[1][1]==1 && m[3][9]==(byte)0xc1,"expected MAD");
    for(int s=1;s<16;s++)check(m[4*s+3][9]==0x40,"missing mapped sector "+s);
    byte[] tlv=new byte[720];
    for(int s=1;s<16;s++)for(int i=0;i<3;i++)
        System.arraycopy(m[s*4+i],0,tlv,((s-1)*3+i)*16,16);
    int size=tlv[1]&255;
    check(tlv[0]==3 && size>0 && tlv[2+size]==(byte)0xfe,"missing terminator");
    byte[] n=Arrays.copyOfRange(tlv,2,2+size);
    if(n[3]=='T')t.record=NdefRecord.createTextRecord("en","");
    else{
        check(n[3]=='U'&&n[4]==4,"not a standard HTTPS link");
        t.record=NdefRecord.createUri("https://"+new String(n,5,n.length-5,StandardCharsets.US_ASCII));
    }
    check(Arrays.equals(n,t.record.bytes),"serialized record mismatch");
    t.ndef=true;t.format=false;t.capacity=716;
 }
 static void rawScenario(String mode){
   Run r=new Run();Tag t=r.t=factory(!mode.equals("noFormatter"));
   FakeSpool chip=t.spool;
   if(mode.equals("foreign"))chip.memory[1][8]='X';
   if(mode.equals("badSector"))chip.unreadable=62;
   if(mode.equals("alreadyCleared"))for(int i=1;i<64;i++)if(i%4!=3)Arrays.fill(chip.memory[i],(byte)0);
   int before=Arrays.deepHashCode(chip.memory);
   r.inspect();r.notBound();check(chip.writes+t.writes+t.attempts==0,"first read changed chip");
   if(mode.equals("foreign")||mode.equals("badSector")){
     check(!r.a.actions.containsKey("为 10367 号准备贴片"),"unknown card routed to formatter");r.done("raw "+mode);return;
   }
   if(mode.equals("cancel")){
     r.a.tap("为 10367 号准备贴片");NfcPanel.confirm();r.screen.pause();
     check(chip.writes==0&&before==Arrays.deepHashCode(chip.memory)&&r.a.hints.isEmpty(),"cancel changed memory");
     restart(r);r.inspect();check(chip.writes==0&&Arrays.deepHashCode(chip.memory)==before,"cancel persisted");r.done("raw "+mode);return;
   }
   if(mode.equals("member")){
     r.a.state.mine=false;r.a.tap("为 10367 号准备贴片");
     check(chip.writes==0&&r.hw.active==null&&NfcPanel.yes==null,"member can prepare");r.done("raw "+mode);return;
   }
   r.request();r.notBound();
   if(mode.equals("switch"))t.id[0]++;
   if(mode.equals("stale"))chip.memory[6][10]++;
   if(mode.equals("storage"))r.a.storage=false;
   if(mode.equals("cutErase"))chip.loseAfter=10;
   if(mode.equals("cutMapping")||mode.equals("cutTwice"))chip.loseAfter=87;
   if(mode.equals("formatFlagChanged"))t.format=false;
   r.hw.reader.tap(t);r.notBound();
   check(t.formats+t.attempts+t.writes==0,"generic format or URL too early");
   if(Arrays.asList("switch","stale","storage").contains(mode)){
     check(chip.writes==0&&r.hw.active==null,"stale approvals may not write");r.done("raw "+mode);return;
   }
   if(mode.startsWith("cut")){
     int locked=chip.writes;check(locked==chip.loseAfter&&r.hw.active==null,"cut point");
     chip.reconnect();restart(r);r.inspect();check(chip.writes==locked,"restart rewrote");
     if(mode.equals("cutTwice")){
       chip.loseAfter=101;r.request();r.hw.reader.tap(t);r.notBound();
       check(chip.writes==101,"second interruption");chip.reconnect();restart(r);r.inspect();
     }
     r.request();r.hw.reader.tap(t);r.notBound();check(chip.writes==114,"duplicate data write");
   }
   check(!chip.history.contains(0)&&chip.writes>0&&t.writes==0,"manufacturer changed or no setup");
   if(mode.equals("noNdef")){
     r.rescan();r.notBound();int count=chip.writes;
     r.a.tap("只读检查同一张");r.hw.reader.tap(t);r.notBound();
     check(chip.writes==count&&!r.a.actions.containsKey("为 10367 号准备贴片"),"no NDEF is not success");r.done("raw "+mode);return;
   }
   rediscover(t);
   if(mode.equals("sameIdDifferentFamily"))t.classic=false;
   if(mode.equals("restartSwap")||mode.equals("restartMarker")){
     restart(r);
     if(mode.equals("restartSwap"))t.classic=false;
     else t.record=NdefRecord.createTextRecord("en","unrelated note");
     r.inspect();r.notBound();r.a.tap("查看本次检查结果");
     check(!android.app.AlertDialog.report.contains("读到了可写空贴片"),"previous report applied to different media");
     check(!r.a.actions.containsKey("写入 10367 号猫窝")&&t.writes==0,"foreign after restart");r.done("raw "+mode);return;
   }
   if(mode.equals("wrongMarker"))t.record=NdefRecord.createTextRecord("en","unexpected");
   if(mode.equals("wrongVerifyTag"))t.id[0]++;
   if(mode.equals("small"))t.capacity=7;
   if(mode.equals("readOnly"))t.writable=false;
   if(mode.equals("afterPrepare")){
     restart(r);r.inspect();check(NfcPanel.yes==null,"resume carried approval");r.write();
   }else{
     r.rescan();r.notBound();
     if(Arrays.asList("sameIdDifferentFamily","wrongMarker","wrongVerifyTag","small","readOnly").contains(mode)){
       check(t.writes==0&&NfcPanel.yes==null&&!r.a.actions.containsKey("写入 10367 号猫窝"),"premature write");r.done("raw "+mode);return;
     }
     check(t.writes==0,"must confirm URL");NfcPanel.confirm();
   }
   int prepared=chip.writes;
   r.hw.reader.tap(t);check(t.writes==1,"URL exactly once");r.notBound();
   rediscover(t);
   if(mode.equals("offline"))r.a.online=false;
   if(mode.equals("afterWrite")){
     restart(r);r.inspect();
   }else r.rescan();
   if(mode.equals("offline")){r.notBound();r.a.online=true;r.a.tap("只重查服务器");}
   check(t.writes==1&&chip.writes==prepared,"write replay");
   r.a.tap("查看本次检查结果");
   String receipt=android.app.AlertDialog.report;
   check(receipt.contains("47 个数据块全部清空") && receipt.contains("网址与猫窝编号相符"),"incorrect evidence "+receipt);
   if(!mode.equals("afterWrite"))check(receipt.contains("写入后两次读回一致"),"no dual readback");
   r.a.tap("查看猫窝");check("10367".equals(r.a.opened),"wrong nest");r.done("raw "+mode);
 }
 static void earlyReturn(){
   Run r=new Run();Tag t=r.t;t.ndef=false;t.format=true;r.inspect();r.request();r.hw.cancelScan();
   restart(r);r.inspect();r.request();r.hw.reader.tap(t);
   check(t.formats==1,"waiting for tap must not block later init");r.done("cancel before contact");
   Run v=new Run();v.t.ndef=false;v.t.format=true;v.t.unknownData=true;v.inspect();
   check(!v.a.actions.containsKey("为 10367 号准备贴片")&&v.t.formats==0,"unknown Type 2");v.done("retain unknown Type 2");
   Run x=new Run();x.inspect();x.write();x.hw.reader.tap(x.t);
   check(NfcPanel.yes==null,"cannot bypass removal");x.hw.reader.tap(x.t);x.notBound();
   x.rescan();x.a.tap("查看猫窝");x.done("physical removal callback required");
 }
