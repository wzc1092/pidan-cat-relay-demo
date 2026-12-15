package cn.catrelay.pilot;
public class CheckpointTest {
  static int c = 0;
  static void ck(boolean v) { if (!v) throw new AssertionError("fail#" + c); c++; }
  public static void main(String[] args) {
    byte[] id = {1,2,3,4,5,6,7}, id2 = {4,5,6,7};
    ck(PairCheckpoint.start("123","INITIALIZE",1000,new byte[]{1,2,3}) == null);
    String[] steps = {"INITIALIZE","CLEAR","WRITE","READY","VERIFY"};
    PairCheckpoint cp = null;
    for (String s : steps) {
      if (cp == null) cp = PairCheckpoint.start("123",s,1000,id);
      else cp = cp.advance(s);
      ck(cp != null && s.equals(cp.step) && cp.at == 1000);
      ck(cp.matches(id));
      PairCheckpoint restored=PairCheckpoint.parse(cp.encode(),"123",1000);
      ck(restored!=null && restored.matches(id) && restored.step.equals(s) && !restored.matches(id2));
    }
    ck(PairCheckpoint.start("123","BAD",1000,id) == null);
    ck(!cp.matches(id2));
    ck(cp.advance("BAD") == null);
    PairCheckpoint p2 = PairCheckpoint.parse(cp.encode(),"123",86401000L);
    ck(p2 != null);
    ck(PairCheckpoint.parse(cp.encode(),"123",86401001L)==null);
    PairCheckpoint p3 = PairCheckpoint.parse(cp.encode(),"456",2000L);
    ck(p3 == null);
    ck(PairCheckpoint.parse(cp.encode(),"123",999L) == null);
    ck(PairCheckpoint.parse(cp.encode()+"x","123",2000L) == null);
    String e = cp.encode(); PairCheckpoint r = PairCheckpoint.parse(e,"123",2000L);
    ck(r != null && r.number.equals("123") && r.step.equals("VERIFY") && r.at == 1000 && r.matches(id));
    ck(PairCheckpoint.parse("C1:0123:WRITE:1000::","123",2000L) == null);
    PairCheckpoint cp1 = PairCheckpoint.start("123","INITIALIZE",1000,id);
    PairCheckpoint cp2 = PairCheckpoint.start("123","INITIALIZE",1000,id);
    ck(!cp1.encode().equals(cp2.encode()));
    ck(e.split(":").length==6 && e.split(":")[4].length()==32 && e.split(":")[5].length()==64);
    ck(!cp.matches(null)); ck(!cp.matches(new byte[4]));
    ck(PairCheckpoint.parse(e.replace(":1000:",":99999999999999999999:"),"123",2000)==null);
    ck(PairCheckpoint.parse(e.replace(":1000:",":01000:"),"123",2000)==null);
    ck(PairCheckpoint.parse(e.replace("VERIFY","NONE"),"123",2000)==null);
    ck(PairCheckpoint.parse(e.replace("C1:","C2:"),"123",2000)==null);
    ck(PairCheckpoint.start("A1","WRITE",1000,id)==null);
    ck(!RelayTagPolicy.reusableText(null));
    ck(!RelayTagPolicy.reusableText(new byte[]{2,'e','n',(byte)0x80}));
    ck(!RelayTagPolicy.reusableText(new byte[]{2,'1','n','a'}));
    ck(!RelayTagPolicy.reusableText(new byte[]{2,'e','n',0,'A'}));
    ck(!RelayTagPolicy.reusableText(new byte[]{(byte)0x82,'e','n',65}));
    ck(!RelayTagPolicy.reusableText(new byte[]{2,'e','n'}));
    ck(RelayTagPolicy.reusableText(new byte[]{5,'z','h','-','C','N','A'}));
    ck(!RelayTagPolicy.reusableText(new byte[]{5,'z','-','-','C','N','A'}));
    for(String input:new String[]{"   ","https://example.invalid","TEL:123","custom+app:abc","[1]","{}","www.example.invalid"})
        ck(!RelayTagPolicy.reusableText(((char)2+"en"+input).getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    ck(RelayTagPolicy.reusableText(((char)2+"zh旧线盘，黄色").getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    for(String input:new String[]{
            "PLA 1.75 mm", "old spool", "PLA Basic 1.75mm", "A", "PLA 1.75mm 250g",
            "1.75", "1.75mm", "(PLA) 黄", "(PLA) yellow spool", "my_host.com", "example.c"})
        ck(RelayTagPolicy.reusableText(((char)2+"en"+input).getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    for(String input:new String[]{
            "example.invalid", "example.invalid/n/abc", "www.example.invalid/path",
            "//example.invalid/path", "name@example.invalid", "12345678901",
            "/n/abcdefabcdefabcdef", "   name@example.invalid ", "  \uFEFF//example.invalid/path",
            "BEGIN:VCARD\nFN:Example\nEND:VCARD", "example.invalid:8888/path", "host.io?q=1",
            "host.io#frag", "192.0.2.7/n/sample", "(123) 456-7890"})
        ck(!RelayTagPolicy.reusableText(((char)2+"en"+input).getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    System.out.println("PASS "+c+" checkpoint checks");
  }
}
